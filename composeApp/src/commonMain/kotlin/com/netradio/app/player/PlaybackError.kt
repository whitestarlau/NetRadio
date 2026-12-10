package com.netradio.app.player

/**
 * Why playback failed. Kept as a code rather than a message so the UI can render it in the
 * language the user has selected, even when the failure happened before a language switch.
 */
enum class PlaybackError {
    /** The directory entry has neither a stream URL nor a resolved URL. */
    NO_STREAM,

    /** Android's playback service could not be reached. */
    SERVICE_UNAVAILABLE,

    /** Network connection failed or timed out. */
    CONNECTION_TIMEOUT,

    /** The station returned an HTTP/connection error and is probably offline. */
    SOURCE_UNAVAILABLE,

    /** The stream's container/codec is not supported by this platform. */
    UNSUPPORTED_FORMAT,

    /** iOS App Transport Security blocked the stream. */
    BLOCKED_BY_POLICY,

    /** Desktop build without the FFmpeg native bundle. */
    AUDIO_BACKEND_MISSING,

    /** Anything else. */
    UNPLAYABLE,
}
