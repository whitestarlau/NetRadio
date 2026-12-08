package com.netradio.app.asr

/**
 * Streaming downmix-to-mono + sample-rate conversion, pure Kotlin so all three platforms
 * behave identically.
 *
 * Radio streams are usually 44.1 kHz stereo, while every model here expects 16 kHz mono
 * float. The converter is stateful on purpose: the read position and one sample of history
 * carry over between chunks, so chunk boundaries do not click and no sample is dropped.
 *
 * Interpolation is Catmull-Rom (cubic Hermite): cheap, no filter design needed, and a much
 * better high-frequency roll-off than linear interpolation when decimating 44.1 -> 16 kHz.
 * Speech recognition is not audiophile material — this is the right point on the curve.
 */
class MonoResampler(private val targetRate: Int = SubtitleEngine.SAMPLE_RATE) {

    private var buffer = FloatArray(16_384)
    private var size = 0

    /**
     * Fractional read position inside [buffer]. Starts at 1.0 because cubic interpolation
     * reads one sample *before* the current one: with position 0 the first tap would be
     * buffer[-1].
     */
    private var position = 1.0

    fun reset() {
        size = 0
        position = 1.0
    }

    fun resample(samples: ShortArray, channels: Int, sampleRate: Int): FloatArray =
        feed(downmixShort(samples, channels), sampleRate)

    fun resample(samples: FloatArray, channels: Int, sampleRate: Int): FloatArray =
        feed(downmixFloat(samples, channels), sampleRate)

    private fun feed(mono: FloatArray, sampleRate: Int): FloatArray {
        if (mono.isEmpty() || sampleRate <= 0) return FloatArray(0)
        append(mono)

        // Hermite needs y[i-1] .. y[i+2], so we can only emit while p <= size - 3.
        val step = sampleRate.toDouble() / targetRate
        val capacity = ((size - position) / step).toInt().coerceAtLeast(0) + 4
        val out = FloatArray(capacity)
        var count = 0
        var p = position
        while (p <= size - 3 && count < capacity) {
            val i = p.toInt()
            out[count++] = hermite(buffer[i - 1], buffer[i], buffer[i + 1], buffer[i + 2], (p - i).toFloat())
            p += step
        }

        // Keep one sample of history so the next chunk interpolates seamlessly.
        val drop = (p.toInt() - 1).coerceIn(0, size)
        if (drop > 0) {
            buffer.copyInto(buffer, 0, drop, size)
            size -= drop
            p -= drop
        }
        position = p.coerceAtLeast(1.0)

        return if (count == out.size) out else out.copyOf(count)
    }

    private fun append(mono: FloatArray) {
        if (size + mono.size > buffer.size) {
            val grown = FloatArray(maxOf(buffer.size * 2, size + mono.size))
            buffer.copyInto(grown, 0, 0, size)
            buffer = grown
        }
        mono.copyInto(buffer, size)
        size += mono.size
    }

    private fun downmixShort(samples: ShortArray, channels: Int): FloatArray {
        val frames = samples.size / channels.coerceAtLeast(1)
        val mono = FloatArray(frames)
        when (channels) {
            1 -> for (i in 0 until frames) mono[i] = samples[i] / 32_768f
            2 -> for (i in 0 until frames) mono[i] = (samples[2 * i].toInt() + samples[2 * i + 1]) / 65_536f
            else -> for (i in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += samples[i * channels + c].toInt()
                mono[i] = sum / (32_768f * channels)
            }
        }
        return mono
    }

    private fun downmixFloat(samples: FloatArray, channels: Int): FloatArray {
        val frames = samples.size / channels.coerceAtLeast(1)
        val mono = FloatArray(frames)
        when (channels) {
            1 -> samples.copyInto(mono, 0, 0, frames)
            else -> for (i in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) sum += samples[i * channels + c]
                mono[i] = sum / channels
            }
        }
        return mono
    }

    private fun hermite(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val a = -0.5f * p0 + 1.5f * p1 - 1.5f * p2 + 0.5f * p3
        val b = p0 - 2.5f * p1 + 2f * p2 - 0.5f * p3
        val c = -0.5f * p0 + 0.5f * p2
        return ((a * t + b) * t + c) * t + p1
    }
}
