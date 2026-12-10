package com.netradio.app.player

import com.netradio.app.data.Station
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackState(
    val station: Station? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val nowPlaying: String? = null,
    val error: PlaybackError? = null,
    val supported: Boolean = true,
)

interface AudioPlayer {
    val state: StateFlow<PlaybackState>

    fun toggle(station: Station)
    fun togglePlayPause()
    fun stop()
    fun clearError()
    fun release()
}

/**
 * Used by desktop and iOS for now: the UI stays fully usable, but pressing play shows
 * an honest "not supported yet" message instead of pretending a stream started.
 */
class UnsupportedAudioPlayer(private val reason: PlaybackError) : AudioPlayer {

    private val _state = MutableStateFlow(PlaybackState(supported = false))
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    override fun toggle(station: Station) {
        _state.value = PlaybackState(
            station = station,
            isPlaying = false,
            isBuffering = false,
            supported = false,
            error = reason,
        )
    }

    override fun togglePlayPause() {
        val current = _state.value
        if (current.station == null) return
        _state.value = current.copy(isPlaying = false, isBuffering = false, error = reason)
    }

    override fun stop() {
        _state.value = PlaybackState(supported = false)
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    override fun release() {
        _state.value = PlaybackState(supported = false)
    }
}
