package com.netradio.app.player

import com.netradio.app.data.Station
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusUnknown
import platform.AVFoundation.AVPlayerTimeControlStatusPaused
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.timeControlStatus
import platform.Foundation.NSURL
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess

/**
 * iOS playback with the system stack: AVPlayer for the stream, AVAudioSession so the audio
 * keeps playing in the background / with the silent switch on, and Now Playing + remote
 * commands for the lock screen and AirPods controls.
 *
 * AVPlayer exposes no "player events" like Media3, so the state is derived by sampling
 * `timeControlStatus` / `AVPlayerItem.status` on the main queue.
 */
@OptIn(ExperimentalForeignApi::class)
class IosAudioPlayer : AudioPlayer {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val remoteTargets = mutableListOf<Any>()

    private var player: AVPlayer? = null
    private var item: AVPlayerItem? = null
    private var monitorJob: Job? = null

    init {
        configureAudioSession()
        registerRemoteCommands()
    }

    override fun toggle(station: Station) {
        if (station.streamUrl.isBlank()) {
            _state.value = PlaybackState(station = station, error = PlaybackError.NO_STREAM)
            return
        }

        val isSameStation = _state.value.station?.stationuuid == station.stationuuid
        if (isSameStation && player != null) {
            togglePlayPause()
            return
        }

        play(station)
    }

    override fun togglePlayPause() {
        val current = _state.value
        val station = current.station ?: return
        val currentPlayer = player

        if (currentPlayer == null || current.error != null) {
            play(station)
            return
        }

        if (current.isPlaying) {
            currentPlayer.pause()
            _state.value = current.copy(isPlaying = false, isBuffering = false)
            updatePlaybackRate(0.0)
        } else {
            activateAudioSession()
            currentPlayer.play()
            _state.value = current.copy(isPlaying = true, isBuffering = true, error = null)
            updatePlaybackRate(1.0)
        }
    }

    override fun stop() {
        teardownPlayer()
        _state.value = PlaybackState()
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    override fun release() {
        teardownPlayer()
        deactivateAudioSession()
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        remoteTargets.forEach { target ->
            center.playCommand.removeTarget(target)
            center.pauseCommand.removeTarget(target)
            center.togglePlayPauseCommand.removeTarget(target)
            center.stopCommand.removeTarget(target)
        }
        remoteTargets.clear()
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
        scope.cancel()
    }

    private fun play(station: Station) {
        teardownPlayer()

        val url = NSURL.URLWithString(station.streamUrl)
        if (url == null) {
            _state.value = PlaybackState(station = station, error = PlaybackError.NO_STREAM)
            return
        }

        val newItem = AVPlayerItem(uRL = url)
        val newPlayer = AVPlayer(playerItem = newItem)

        item = newItem
        player = newPlayer

        activateAudioSession()
        _state.value = PlaybackState(
            station = station,
            isPlaying = true,
            isBuffering = true,
            supported = true,
        )
        newPlayer.play()
        updateNowPlaying(station)
        startMonitor()
    }

    private fun startMonitor() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                val currentPlayer = player
                val currentItem = item
                if (currentPlayer == null) break

                val status = currentItem?.status()
                val timeControl = currentPlayer.timeControlStatus()
                val failed = status == AVPlayerItemStatusFailed
                val waiting = timeControl == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate ||
                    (status == AVPlayerItemStatusUnknown &&
                        timeControl != AVPlayerTimeControlStatusPaused &&
                        !failed)

                _state.value = _state.value.copy(
                    isPlaying = timeControl == AVPlayerTimeControlStatusPlaying,
                    isBuffering = waiting,
                    error = if (failed) mapError(currentItem?.error()?.localizedDescription) else _state.value.error,
                )

                if (failed) break
                delay(MONITOR_INTERVAL_MS)
            }
        }
    }

    private fun teardownPlayer() {
        monitorJob?.cancel()
        monitorJob = null

        player?.pause()
        player?.replaceCurrentItemWithPlayerItem(null)
        player = null
        item = null
    }

    private fun configureAudioSession() {
        // Category only: activation happens when playback starts, so the app never grabs
        // the audio session (and interrupts the user's music) just by being open.
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, error = null)
    }

    private fun activateAudioSession() {
        AVAudioSession.sharedInstance().setActive(true, error = null)
    }

    private fun deactivateAudioSession() {
        AVAudioSession.sharedInstance().setActive(false, error = null)
    }

    private fun registerRemoteCommands() {
        val center = MPRemoteCommandCenter.sharedCommandCenter()

        center.playCommand.enabled = true
        center.pauseCommand.enabled = true
        center.togglePlayPauseCommand.enabled = true
        center.stopCommand.enabled = true

        remoteTargets += center.playCommand.addTargetWithHandler {
            togglePlayPause()
            MPRemoteCommandHandlerStatusSuccess
        }
        remoteTargets += center.pauseCommand.addTargetWithHandler {
            togglePlayPause()
            MPRemoteCommandHandlerStatusSuccess
        }
        remoteTargets += center.togglePlayPauseCommand.addTargetWithHandler {
            togglePlayPause()
            MPRemoteCommandHandlerStatusSuccess
        }
        remoteTargets += center.stopCommand.addTargetWithHandler {
            stop()
            MPRemoteCommandHandlerStatusSuccess
        }
    }

    private fun updateNowPlaying(station: Station) {
        val info = mutableMapOf<Any?, Any?>(
            MPMediaItemPropertyTitle to station.displayName,
            MPNowPlayingInfoPropertyPlaybackRate to 1.0,
        )
        if (station.country.isNotBlank()) {
            info[MPMediaItemPropertyArtist] = station.country
        }
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = info
    }

    private fun updatePlaybackRate(rate: Double) {
        val center = MPNowPlayingInfoCenter.defaultCenter()
        val info = center.nowPlayingInfo?.toMutableMap() ?: return
        info[MPNowPlayingInfoPropertyPlaybackRate] = rate
        center.nowPlayingInfo = info
    }

    private fun mapError(description: String?): PlaybackError {
        val text = description?.lowercase().orEmpty()
        return when {
            text.contains("transport security") || text.contains("secure connection") ->
                PlaybackError.BLOCKED_BY_POLICY

            text.contains("timed out") ||
                text.contains("timeout") ||
                text.contains("network connection") ||
                text.contains("not connected") ->
                PlaybackError.CONNECTION_TIMEOUT

            text.contains("404") ||
                text.contains("403") ||
                text.contains("not found") ||
                text.contains("server") ||
                text.contains("http") ->
                PlaybackError.SOURCE_UNAVAILABLE

            text.contains("format") ||
                text.contains("codec") ||
                text.contains("decode") ||
                text.contains("unsupported") ->
                PlaybackError.UNSUPPORTED_FORMAT

            else -> PlaybackError.UNPLAYABLE
        }
    }

    private companion object {
        const val MONITOR_INTERVAL_MS = 300L
    }
}
