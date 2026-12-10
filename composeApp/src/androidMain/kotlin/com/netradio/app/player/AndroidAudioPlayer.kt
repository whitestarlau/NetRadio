package com.netradio.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.netradio.app.data.Station
import com.netradio.app.playback.NowPlayingBus
import com.netradio.app.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Talks to [PlaybackService] through a Media3 [MediaController], so playback survives
 * the Activity, exposes a media notification and reacts to lock screen / bluetooth keys.
 */
class AndroidAudioPlayer(context: Context) : AudioPlayer {

    private val appContext = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controller: MediaController? = null
    private var pendingStation: Station? = null
    private var released = false

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val current = _state.value
            if (current.station == null) return
            val buffering = player.playbackState == Player.STATE_BUFFERING
            val playing = player.playWhenReady &&
                player.playbackState != Player.STATE_IDLE &&
                player.playbackState != Player.STATE_ENDED
            _state.value = current.copy(
                supported = true,
                isPlaying = playing,
                isBuffering = buffering,
            )
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val title = mediaMetadata.title?.toString()?.trim().orEmpty()
            if (title.isEmpty()) return
            val stationName = _state.value.station?.displayName.orEmpty()
            if (!title.equals(stationName, ignoreCase = false)) {
                _state.value = _state.value.copy(nowPlaying = title)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(
                isPlaying = false,
                isBuffering = false,
                error = mapPlaybackError(error.errorCode),
            )
        }
    }

    init {
        connectController()
        // The service strips ICY blocks out of the stream; this mirrors the title it found.
        scope.launch {
            NowPlayingBus.title.collect { title ->
                val current = _state.value
                if (current.station != null && current.nowPlaying != title) {
                    _state.value = current.copy(nowPlaying = title)
                }
            }
        }
    }

    override fun toggle(station: Station) {
        if (station.streamUrl.isBlank()) {
            _state.value = PlaybackState(
                station = station,
                error = PlaybackError.NO_STREAM,
            )
            return
        }

        val currentStation = _state.value.station
        val currentController = controller

        if (currentStation?.stationuuid == station.stationuuid && currentController != null) {
            togglePlayPause()
            return
        }

        if (currentController == null) {
            pendingStation = station
            _state.value = PlaybackState(
                station = station,
                isPlaying = true,
                isBuffering = true,
                supported = true,
            )
            return
        }

        playStation(station)
    }

    override fun togglePlayPause() {
        val currentController = controller
        val current = _state.value

        if (currentController == null) {
            val station = current.station ?: return
            pendingStation = station
            _state.value = current.copy(
                isPlaying = true,
                isBuffering = true,
                error = null,
                supported = true,
            )
            return
        }

        if (current.isPlaying) {
            runCatching { currentController.pause() }
            _state.value = current.copy(isPlaying = false, isBuffering = false)
            return
        }

        if (current.error != null || currentController.playbackState == Player.STATE_IDLE) {
            runCatching { currentController.prepare() }
        }
        if (currentController.playbackState == Player.STATE_ENDED) {
            runCatching { currentController.seekTo(0) }
        }
        runCatching { currentController.play() }
        _state.value = current.copy(
            isPlaying = true,
            isBuffering = true,
            error = null,
            supported = true,
        )
    }

    override fun stop() {
        pendingStation = null
        NowPlayingBus.publish(null)
        controller?.let { currentController ->
            runCatching { currentController.stop() }
            runCatching { currentController.clearMediaItems() }
        }
        _state.value = PlaybackState()
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    override fun release() {
        released = true
        NowPlayingBus.publish(null)
        scope.cancel()
        pendingStation = null
        controller?.let { currentController ->
            runCatching { currentController.removeListener(playerListener) }
            runCatching { currentController.release() }
        }
        controller = null
        _state.value = PlaybackState()
    }

    private fun connectController() {
        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { connected ->
                        if (released) {
                            runCatching { connected.release() }
                            return@onSuccess
                        }
                        controller = connected
                        connected.addListener(playerListener)
                        val queued = pendingStation
                        if (queued != null) {
                            pendingStation = null
                            playStation(queued)
                        } else {
                            syncWithController(connected)
                        }
                    }
                    .onFailure {
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            isBuffering = false,
                            error = PlaybackError.SERVICE_UNAVAILABLE,
                        )
                    }
            },
            mainExecutor,
        )
    }

    private fun syncWithController(connected: MediaController) {
        val current = _state.value
        if (current.station == null) return
        _state.value = current.copy(
            supported = true,
            isPlaying = connected.playWhenReady && connected.playbackState == Player.STATE_READY,
            isBuffering = connected.playbackState == Player.STATE_BUFFERING,
        )
    }

    private fun playStation(station: Station) {
        val uri = station.streamUrl
        if (uri.isBlank()) {
            _state.value = PlaybackState(
                station = station,
                error = PlaybackError.NO_STREAM,
            )
            return
        }

        val currentController = controller
        if (currentController == null) {
            pendingStation = station
            _state.value = PlaybackState(station = station, isPlaying = true, isBuffering = true)
            return
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(station.displayName)
            .setArtist(station.country)
        if (station.favicon.isNotBlank()) {
            runCatching { metadataBuilder.setArtworkUri(Uri.parse(station.favicon)) }
        }

        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(station.stationuuid)
            .setMediaMetadata(metadataBuilder.build())
            .build()

        NowPlayingBus.publish(null)
        _state.value = PlaybackState(
            station = station,
            isPlaying = true,
            isBuffering = true,
            nowPlaying = null,
            supported = true,
        )

        runCatching {
            currentController.setMediaItem(mediaItem)
            currentController.prepare()
            currentController.play()
        }.onFailure {
            _state.value = _state.value.copy(
                isPlaying = false,
                isBuffering = false,
                error = PlaybackError.UNPLAYABLE,
            )
        }
    }

    private fun mapPlaybackError(errorCode: Int): PlaybackError = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> PlaybackError.CONNECTION_TIMEOUT

        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        -> PlaybackError.SOURCE_UNAVAILABLE

        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        -> PlaybackError.UNSUPPORTED_FORMAT

        else -> PlaybackError.UNPLAYABLE
    }
}
