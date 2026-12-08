package com.netradio.app.asr

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlin.concurrent.Volatile

enum class PcmEncoding { PCM_16BIT, PCM_FLOAT }

data class PcmFormat(
    val sampleRate: Int,
    val channelCount: Int,
    val encoding: PcmEncoding,
)

/** A chunk of decoded, still-interleaved PCM straight from the player. */
class PcmFrame(
    val bytes: ByteArray,
    val format: PcmFormat,
)

/**
 * The hand-off point between "player that just decoded some audio" and "engine that wants to
 * read it". Deliberately dumb:
 *
 *  - the producer runs on the audio thread, so publishing is a non-blocking `trySend`;
 *  - the queue is small and drops the oldest frames when the recognizer falls behind —
 *    subtitles may skip a word, but playback must never stutter;
 *  - nothing is copied at all while [enabled] is false.
 */
object PcmFeed {

    private const val CAPACITY = 24

    private val channel = Channel<PcmFrame>(
        capacity = CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Set by the engine while it is decoding; keeps the audio thread copy-free otherwise. */
    @Volatile
    var enabled: Boolean = false

    val frames: ReceiveChannel<PcmFrame> get() = channel

    fun publish(frame: PcmFrame) {
        if (!enabled) return
        channel.trySend(frame)
    }

    /** Drop everything queued (pause, station change, engine restart). */
    fun clear() {
        while (channel.tryReceive().isSuccess) {
            // drain
        }
    }
}
