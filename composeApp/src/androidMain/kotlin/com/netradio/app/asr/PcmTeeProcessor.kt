package com.netradio.app.asr

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A pure pass-through [AudioProcessor] that hands a copy of every decoded PCM block to
 * [PcmFeed] on its way to the speaker.
 *
 * Why this shape:
 *  - the player's audio format is left untouched, so playback quality is identical;
 *  - `queueInput` runs on the audio thread, so publishing must be a cheap non-blocking send;
 *  - [PcmFeed] converts/downsamples on a worker coroutine, never here.
 *
 * Inserted through [com.netradio.app.playback.TeeRenderersFactory].
 */
@OptIn(UnstableApi::class)
class PcmTeeProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        inputAudioFormat

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size <= 0) return

        val copy = ByteArray(size)
        inputBuffer.get(copy)

        if (PcmFeed.enabled) {
            val format = toPcmFormat()
            if (format != null) {
                PcmFeed.publish(PcmFrame(copy, format))
            }
        }

        val output = replaceOutputBuffer(size)
        output.put(copy)
        output.flip()
    }

    private fun toPcmFormat(): PcmFormat? {
        val current = inputAudioFormat
        if (current.sampleRate <= 0 || current.channelCount <= 0) return null
        val encoding = when (current.encoding) {
            C.ENCODING_PCM_16BIT -> PcmEncoding.PCM_16BIT
            C.ENCODING_PCM_FLOAT -> PcmEncoding.PCM_FLOAT
            else -> return null // 8/24/32-bit int are not produced by the streams we play
        }
        return PcmFormat(current.sampleRate, current.channelCount, encoding)
    }
}

/** Interleaved 16-bit little-endian (Android's native PCM layout) -> [ShortArray]. */
internal fun PcmFrame.shorts(): ShortArray {
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return ShortArray(bytes.size / 2) { buffer.short }
}

/** Interleaved 32-bit float little-endian -> [FloatArray]. */
internal fun PcmFrame.floats(): FloatArray {
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(bytes.size / 4) { buffer.float }
}
