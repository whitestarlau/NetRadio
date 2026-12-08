package com.netradio.app.asr

/**
 * One line of live subtitles. A line starts as a *partial* hypothesis (the recognizer is
 * still revising it) and becomes final once the decoder hits an endpoint.
 */
data class SubtitleLine(
    val id: Long,
    val text: String,
    val isFinal: Boolean,
)

enum class SubtitleStatus {
    /** The user has not switched subtitles on. */
    OFF,

    /** Switched on, but the on-device model has not been downloaded yet. */
    NEEDS_MODEL,

    /** Model archive is downloading / unpacking. */
    DOWNLOADING,

    /** Model weights are being loaded into memory. */
    LOADING,

    /** Receiving audio and decoding. */
    RUNNING,

    /** Something went wrong (load failure, unsupported platform, ...). */
    FAILED,
}

data class SubtitleState(
    /** The user's preference. Independent of [status]: subtitles stay "on" while paused. */
    val enabled: Boolean = false,
    val status: SubtitleStatus = SubtitleStatus.OFF,
    /** Newest last; at most [SubtitleEngine.MAX_LINES] entries. */
    val lines: List<SubtitleLine> = emptyList(),
    /** 0f..1f while [SubtitleStatus.DOWNLOADING], otherwise null. */
    val downloadProgress: Float? = null,
    /** True when the model is being unpacked from the APK rather than downloaded. */
    val installingFromBundle: Boolean = false,
    val error: String? = null,
) {
    val isBusy: Boolean
        get() = status == SubtitleStatus.DOWNLOADING || status == SubtitleStatus.LOADING
}
