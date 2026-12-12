package com.netradio.app.player

import com.netradio.app.asr.PcmEncoding
import com.netradio.app.asr.PcmFeed
import com.netradio.app.asr.PcmFormat
import com.netradio.app.asr.PcmFrame
import com.netradio.app.data.Station
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bytedeco.ffmpeg.global.avutil.AV_SAMPLE_FMT_S16
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.Frame
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * Desktop playback: FFmpeg (through JavaCV) does container/protocol/codec work, Java Sound
 * renders the decoded PCM. There is no streaming audio player in the JDK, which is why this
 * has to be assembled by hand:
 *
 *  - a worker thread pulls samples and writes them into a [SourceDataLine];
 *  - buffering is inferred (nothing written yet), because FFmpeg gives no player events;
 *  - dropped streams reconnect with a short backoff, since radio sources fail all the time;
 *  - `rw_timeout` keeps the blocking read interruptible so pause/stop stay responsive.
 */
class DesktopAudioPlayer : AudioPlayer {

    private class Session(val station: Station) {
        @Volatile var running: Boolean = true
        @Volatile var line: SourceDataLine? = null
        @Volatile var grabber: FFmpegFrameGrabber? = null
    }

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    @Volatile
    private var session: Session? = null

    /**
     * Loading the FFmpeg native library happens on first use. If the platform bundle is
     * missing we degrade honestly instead of throwing UnsatisfiedLinkError at the user.
     */
    private val backendReady: Boolean by lazy {
        runCatching {
            Class.forName("org.bytedeco.javacv.FFmpegFrameGrabber")
            Class.forName("org.bytedeco.ffmpeg.global.avutil")
            true
        }.getOrElse { false }
    }

    override fun toggle(station: Station) {
        if (station.streamUrl.isBlank()) {
            _state.value = PlaybackState(station = station, error = PlaybackError.NO_STREAM)
            return
        }

        val current = _state.value
        if (current.station?.stationuuid == station.stationuuid && session != null) {
            togglePlayPause()
            return
        }

        start(station)
    }

    override fun togglePlayPause() {
        val current = _state.value
        val station = current.station ?: return

        if (current.isPlaying) {
            closeSession()
            _state.value = current.copy(isPlaying = false, isBuffering = false)
        } else {
            start(station)
        }
    }

    override fun stop() {
        closeSession()
        _state.value = PlaybackState()
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    override fun release() {
        closeSession()
        _state.value = PlaybackState()
    }

    private fun start(station: Station) {
        if (!backendReady) {
            _state.value = PlaybackState(
                station = station,
                supported = false,
                error = PlaybackError.AUDIO_BACKEND_MISSING,
            )
            return
        }

        closeSession()

        val newSession = Session(station)
        session = newSession
        _state.value = PlaybackState(
            station = station,
            isPlaying = true,
            isBuffering = true,
            supported = true,
        )

        Thread({ streamLoop(newSession) }, "netradio-audio").apply {
            isDaemon = true
            start()
        }
    }

    private fun closeSession() {
        val current = session ?: return
        session = null
        current.running = false
        runCatching { current.line?.stop() }
        runCatching { current.line?.close() }
        current.line = null
    }

    private fun streamLoop(active: Session) {
        var attempts = 0
        var lastError: Throwable? = null

        while (active.running && attempts < MAX_ATTEMPTS) {
            attempts++
            try {
                playOnce(active)
                lastError = null
            } catch (failure: Throwable) {
                if (!active.running) return
                lastError = failure
            }
            if (!active.running) return

            if (attempts < MAX_ATTEMPTS) {
                publish(active) { it.copy(isPlaying = false, isBuffering = true) }
                runCatching { Thread.sleep(RETRY_DELAY_MS * attempts) }
            }
        }

        if (active.running) {
            active.running = false
            publish(active) { it.copy(isPlaying = false, isBuffering = false, error = mapError(lastError)) }
        }
    }

    private fun playOnce(active: Session) {
        val grabber = FFmpegFrameGrabber(active.station.streamUrl)
        var line: SourceDataLine? = null

        try {
            grabber.setOption("rw_timeout", "2000000")
            grabber.setOption("timeout", "8000000")
            grabber.setOption("reconnect", "1")
            grabber.setOption("reconnect_streamed", "1")
            grabber.setOption("icy", "1")
            // FFmpeg defaults to a 5s probe window, which makes live radio feel slow to start.
            grabber.setOption("probesize", "1000000")
            grabber.setOption("analyzeduration", "1200000")
            grabber.setAudioChannels(2)
            grabber.setSampleRate(44100)
            grabber.setSampleFormat(AV_SAMPLE_FMT_S16)

            active.grabber = grabber
            grabber.start()

            line = openLine(grabber)
            active.line = line

            publishMetadata(active, grabber)

            var firstFrame = true
            while (active.running) {
                val frame = grabber.grabSamples() ?: break
                val pcm = frame.toPcm16() ?: continue
                if (pcm.isEmpty()) continue

                line.write(pcm, 0, pcm.size)

                // Subtitle tee: hand the exact samples that just went to the speaker to the
                // recognizer. `publish` is a non-blocking bounded send, so a busy decoder can
                // drop words but can never stutter playback.
                if (PcmFeed.enabled) {
                    val output = line.format
                    PcmFeed.publish(
                        PcmFrame(
                            pcm,
                            PcmFormat(
                                sampleRate = output.sampleRate.toInt(),
                                channelCount = output.channels,
                                encoding = PcmEncoding.PCM_16BIT,
                            ),
                        ),
                    )
                }

                if (firstFrame) {
                    firstFrame = false
                    publish(active) { it.copy(isPlaying = true, isBuffering = false, error = null) }
                }
            }
        } finally {
            active.line = null
            active.grabber = null
            runCatching { line?.stop() }
            runCatching { line?.close() }
            runCatching { grabber.stop() }
            runCatching { grabber.release() }
        }
    }

    private fun openLine(grabber: FFmpegFrameGrabber): SourceDataLine {
        val sampleRate = grabber.sampleRate.takeIf { it in 8_000..192_000 } ?: 44_100
        val channels = grabber.audioChannels.takeIf { it in 1..2 } ?: 2
        val format = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
        val info = DataLine.Info(SourceDataLine::class.java, format)
        val line = AudioSystem.getLine(info) as SourceDataLine
        line.open(format)
        line.start()
        return line
    }

    private fun publishMetadata(active: Session, grabber: FFmpegFrameGrabber) {
        val metadata = runCatching { grabber.metadata }.getOrNull() ?: return
        val title = listOf("StreamTitle", "title", "icy-name")
            .firstNotNullOfOrNull { key -> metadata[key]?.trim()?.takeIf { it.isNotEmpty() } }
            ?: return

        if (title != active.station.displayName) {
            publish(active) { it.copy(nowPlaying = title) }
        }
    }

    /** Ignore late updates from a session the user already replaced. */
    private fun publish(active: Session, transform: (PlaybackState) -> PlaybackState) {
        synchronized(this) {
            if (session !== active) return
            _state.value = transform(_state.value)
        }
    }

    private fun mapError(failure: Throwable?): PlaybackError {
        val message = (failure?.message ?: failure?.cause?.message ?: "").lowercase()
        return when {
            message.contains("timed out") ||
                message.contains("timeout") ||
                message.contains("connection refused") ||
                message.contains("connection reset") ->
                PlaybackError.CONNECTION_TIMEOUT

            message.contains("404") ||
                message.contains("403") ||
                message.contains("401") ||
                message.contains("server returned") ||
                message.contains("invalid data") ||
                message.contains("failed to open") ->
                PlaybackError.SOURCE_UNAVAILABLE

            message.contains("protocol") ||
                message.contains("unsupported") ||
                message.contains("decoder") ||
                message.contains("codec") ||
                message.contains("demuxer") ->
                PlaybackError.UNSUPPORTED_FORMAT

            else -> PlaybackError.UNPLAYABLE
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 2
        const val RETRY_DELAY_MS = 700L
    }
}

/** Converts whichever PCM layout FFmpeg hands us into interleaved little-endian 16-bit bytes. */
private fun Frame.toPcm16(): ByteArray? {
    val buffer = samples?.firstOrNull() ?: return null
    return when (buffer) {
        is ShortBuffer -> buffer.asPcm16Bytes()
        is FloatBuffer -> buffer.asPcm16Bytes()
        is ByteBuffer -> buffer.copyRemaining()
        else -> null
    }
}

private fun ShortBuffer.asPcm16Bytes(): ByteArray {
    val source = duplicate()
    val bytes = ByteArray(source.remaining() * 2)
    var index = 0
    while (source.hasRemaining()) {
        val value = source.get().toInt()
        bytes[index++] = (value and 0xFF).toByte()
        bytes[index++] = ((value shr 8) and 0xFF).toByte()
    }
    return bytes
}

private fun FloatBuffer.asPcm16Bytes(): ByteArray {
    val source = duplicate()
    val bytes = ByteArray(source.remaining() * 2)
    var index = 0
    while (source.hasRemaining()) {
        val value = (source.get() * 32_767f).toInt().coerceIn(-32_768, 32_767)
        bytes[index++] = (value and 0xFF).toByte()
        bytes[index++] = ((value shr 8) and 0xFF).toByte()
    }
    return bytes
}

private fun ByteBuffer.copyRemaining(): ByteArray {
    val source: Buffer = duplicate()
    val bytes = ByteArray(source.remaining())
    (source as ByteBuffer).get(bytes)
    return bytes
}
