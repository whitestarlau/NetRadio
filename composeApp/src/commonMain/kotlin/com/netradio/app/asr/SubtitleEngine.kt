package com.netradio.app.asr

import com.netradio.app.i18n.AppLocale

import kotlinx.coroutines.flow.StateFlow

/**
 * Live subtitles for whatever is currently playing.
 *
 * The audio itself never passes through this interface: the platform player tees its decoded
 * PCM into [PcmFeed] and the engine consumes it on its own coroutine. That keeps the audio
 * thread free of inference work and lets each platform pick a completely different recognizer
 * (sherpa-onnx on Android/desktop, Apple Speech or a rewritten AVAudioEngine pipeline on iOS).
 */
interface SubtitleEngine {

    val state: StateFlow<SubtitleState>

    /** Begin consuming [PcmFeed] and emitting lines. Safe to call repeatedly. */
    fun start()

    /** Stop decoding, drop queued audio and keep the loaded model (cheap restart). */
    fun stop()

    /** A different station was selected: forget the current sentence. */
    fun resetSession()

    /** True when the recognizer can run on this device without downloading anything else. */
    fun isModelInstalled(): Boolean

    /** Download/unpack the on-device model. Progress is reported through [state]. */
    fun installModel()

    fun release()

    companion object {
        /**
         * Sentences kept in [state]. The compact now-playing card renders only the tail of this
         * history; the fullscreen caption view uses all of it, so it has to be deep enough to
         * fill a tall screen instead of showing four rows and stopping.
         */
        const val MAX_LINES = 24
        const val SAMPLE_RATE = 16_000
    }
}

/**
 * Used where subtitles are not implemented yet (or not supported). The UI stays honest:
 * it shows the stored favourite state instead of pretending to listen.
 */
class UnsupportedSubtitleEngine(
    private val reasonZh: String,
    private val reasonEn: String,
) : SubtitleEngine {

    private fun reason(): String = AppLocale.tr(reasonZh, reasonEn)

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(SubtitleState())
    override val state: StateFlow<SubtitleState> = _state

    override fun start() {
        _state.value = SubtitleState(status = SubtitleStatus.FAILED, error = reason())
    }

    override fun stop() {
        _state.value = SubtitleState()
    }

    override fun resetSession() = Unit

    override fun isModelInstalled(): Boolean = false

    override fun installModel() {
        _state.value = SubtitleState(status = SubtitleStatus.FAILED, error = reason())
    }

    override fun release() {
        _state.value = SubtitleState()
    }
}
