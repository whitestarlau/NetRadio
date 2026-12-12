package com.netradio.app.asr

import com.netradio.app.i18n.AppLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.exp
import kotlin.time.TimeSource

/** How many decode passes to run after one audio frame before yielding to the next frame. */
internal const val SUBTITLE_MAX_DECODE_ITERATIONS = 64

/** Two int8 threads is the sweet spot on phones; desktops simply have headroom to spare. */
internal const val SUBTITLE_NUM_THREADS = 2

/** One recognizer stream. Opaque to the shared loop; each platform wraps its native handle. */
interface StreamingRecognizerStream {
    fun acceptWaveform(samples: FloatArray, sampleRate: Int)

    fun release()
}

/** A decoder snapshot: the current hypothesis plus the per-token log probabilities. */
class RecognitionSnapshot(
    val text: String,
    val tokenLogProbs: FloatArray,
)

/**
 * The narrow slice of a streaming recognizer the subtitle loop actually needs.
 *
 * sherpa-onnx deliberately looks different per platform (the Android AAR exposes Kotlin data
 * classes, the desktop JAR exposes Java builders), but after construction both are the same
 * state machine. This interface keeps that difference in a ~60-line adapter and lets the
 * session, endpointing, filtering and UI state live in one place.
 */
interface StreamingRecognizer {
    fun createStream(): StreamingRecognizerStream

    fun isReady(stream: StreamingRecognizerStream): Boolean

    fun decode(stream: StreamingRecognizerStream)

    fun isEndpoint(stream: StreamingRecognizerStream): Boolean

    fun reset(stream: StreamingRecognizerStream)

    fun result(stream: StreamingRecognizerStream): RecognitionSnapshot

    fun release()
}

/**
 * Platform-independent subtitle engine: model lifecycle, the PCM consumer, endpoint handling
 * and the "is this actually speech or just music?" gate.
 *
 * Subclasses only create the recognizer ([createRecognizer]) and decide where log lines go.
 * Threading is unchanged from the original Android implementation: one dedicated coroutine
 * owns the recognizer, audio never waits for inference, and start/stop is a desired-state flow
 * driven by `collectLatest`, so rapid pause/play/station changes cannot race two decoders.
 */
abstract class StreamingSubtitleEngine(
    protected val models: AsrModelStore,
    protected val spec: AsrModelSpec,
) : SubtitleEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(SubtitleState())
    override val state: StateFlow<SubtitleState> = _state.asStateFlow()

    private val desired = MutableStateFlow(false)

    /** Bumped when the model becomes available so a waiting session can be re-armed. */
    private val modelEpoch = MutableStateFlow(0)

    /** Bumped on station change: the decode loop restarts with a fresh (reset) stream. */
    private val sessionEpoch = MutableStateFlow(0)

    /** Serialises model loading: two 160 MB ORT sessions in parallel is how you OOM a device. */
    private val loadLock = Mutex()
    private var recognizer: StreamingRecognizer? = null
    private var idleRelease: Job? = null
    private var nextLineId = 0L

    init {
        scope.launch {
            combine(desired, modelEpoch, sessionEpoch) { running, _, _ -> running }
                .collectLatest { running ->
                    if (running) {
                        idleRelease?.cancel()
                        idleRelease = null
                        runSession()
                    } else {
                        onSessionStopped()
                    }
                }
        }
    }

    /** Builds the platform recognizer. Called at most once per loaded model. */
    protected abstract fun createRecognizer(files: AsrModelFiles): StreamingRecognizer

    protected open fun logInfo(message: String) = Unit

    protected open fun logWarning(message: String, failure: Throwable? = null) = Unit

    protected open fun logDebug(message: String) = Unit

    override fun start() {
        desired.value = true
    }

    override fun stop() {
        desired.value = false
    }

    override fun resetSession() {
        // Drop the visible sentence and force a fresh decoder stream, so the previous
        // station's tail can never bleed into the next one. The recognizer itself (and the
        // ~160 MB it holds) is reused, so this is cheap.
        _state.update { it.copy(lines = emptyList()) }
        PcmFeed.clear()
        sessionEpoch.value += 1
    }

    override fun isModelInstalled(): Boolean = models.installedFiles(spec) != null

    override fun installModel() {
        if (_state.value.isBusy) return
        val fromBundle = models.hasBundledArchive(spec)
        scope.launch {
            _state.update {
                it.copy(
                    status = SubtitleStatus.DOWNLOADING,
                    downloadProgress = 0f,
                    installingFromBundle = fromBundle,
                    error = null,
                )
            }
            try {
                models.install(spec) { progress ->
                    _state.update { it.copy(downloadProgress = progress) }
                }
                _state.update {
                    it.copy(
                        status = if (desired.value) SubtitleStatus.LOADING else SubtitleStatus.OFF,
                        downloadProgress = null,
                    )
                }
                // Re-arm the waiting session so it picks up the freshly installed files.
                modelEpoch.value += 1
            } catch (failure: Throwable) {
                logWarning("model install failed", failure)
                _state.update {
                    it.copy(
                        status = SubtitleStatus.FAILED,
                        downloadProgress = null,
                        error = AppLocale.tr(
                            "字幕模型安装失败：${failure.message ?: "请检查网络"}",
                            "Failed to install the subtitle model: ${failure.message ?: "check your connection"}",
                        ),
                    )
                }
            }
        }
    }

    override fun release() {
        desired.value = false
        scope.cancel()
        PcmFeed.enabled = false
        PcmFeed.clear()
        // Drop the reference instead of calling release() here: a decode may still be finishing
        // on another thread, and freeing the native recognizer under it is a use-after-free.
        // The native object frees itself once the GC gets to it.
        recognizer = null
        _state.value = SubtitleState()
    }

    private fun onSessionStopped() {
        PcmFeed.enabled = false
        PcmFeed.clear()
        _state.update { current ->
            when (current.status) {
                SubtitleStatus.RUNNING,
                SubtitleStatus.LOADING,
                SubtitleStatus.NEEDS_MODEL,
                -> current.copy(status = SubtitleStatus.OFF, error = null)

                else -> current
            }
        }
        // Keep the model warm briefly: pause -> play should not re-load ~160 MB from disk.
        idleRelease?.cancel()
        idleRelease = scope.launch {
            delay(IDLE_RELEASE_MS)
            releaseRecognizer()
        }
    }

    private suspend fun runSession() {
        val files = models.installedFiles(spec)
        if (files == null) {
            if (models.hasBundledArchive(spec)) {
                // The build already carries the model: unpack it without asking the user.
                installModel()
            } else {
                _state.update {
                    it.copy(status = SubtitleStatus.NEEDS_MODEL, lines = emptyList(), error = null)
                }
            }
            return
        }

        _state.update { it.copy(status = SubtitleStatus.LOADING, error = null) }

        val active = try {
            loadLock.withLock {
                recognizer ?: createRecognizer(files).also { recognizer = it }
            }
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            _state.update {
                it.copy(
                    status = SubtitleStatus.FAILED,
                    error = AppLocale.tr(
                        "字幕模型加载失败：${failure.message ?: failure::class.simpleName}",
                        "Failed to load the subtitle model: ${failure.message ?: failure::class.simpleName}",
                    ),
                )
            }
            return
        }
        // Loading is not cancellable; bail out here instead of starting a second decode loop.
        if (!currentCoroutineContext().isActive) return

        val stream = try {
            active.createStream()
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            fail("字幕识别出错：${failure.message ?: failure::class.simpleName}", "Subtitle recognition failed: ${failure.message ?: failure::class.simpleName}")
            return
        }

        val resampler = MonoResampler()
        val clock = TimeSource.Monotonic
        var audioSamples = 0L
        var decodeNanos = 0L
        var lastReport = clock.markNow()
        PcmFeed.clear()
        PcmFeed.enabled = true
        _state.update { it.copy(status = SubtitleStatus.RUNNING) }

        try {
            for (frame in PcmFeed.frames) {
                currentCoroutineContext().ensureActive()
                // A decoding hiccup must never take the player down with it.
                try {
                    val samples = when (frame.format.encoding) {
                        PcmEncoding.PCM_16BIT ->
                            resampler.resample(frame.shorts(), frame.format.channelCount, frame.format.sampleRate)

                        PcmEncoding.PCM_FLOAT ->
                            resampler.resample(frame.floats(), frame.format.channelCount, frame.format.sampleRate)
                    }
                    if (samples.isEmpty()) continue

                    stream.acceptWaveform(samples, SubtitleEngine.SAMPLE_RATE)
                    var iterations = 0
                    val decodeStarted = clock.markNow()
                    while (active.isReady(stream) && iterations++ < SUBTITLE_MAX_DECODE_ITERATIONS) {
                        active.decode(stream)
                    }
                    decodeNanos += decodeStarted.elapsedNow().inWholeNanoseconds
                    audioSamples += samples.size

                    // Cheap, infrequent telemetry: is the decoder keeping up on this machine?
                    if (lastReport.elapsedNow().inWholeMilliseconds >= RTF_REPORT_INTERVAL_MS && audioSamples > 0) {
                        val audioSeconds = audioSamples / SubtitleEngine.SAMPLE_RATE.toDouble()
                        val decodeSeconds = decodeNanos / 1_000_000_000.0
                        logInfo(
                            "rtf=${(decodeSeconds / audioSeconds).toRtf()} " +
                                "audio=${audioSeconds.toSecondsText()} " +
                                "decode=${decodeSeconds.toSecondsText()} " +
                                "threads=$SUBTITLE_NUM_THREADS",
                        )
                        lastReport = clock.markNow()
                        audioSamples = 0
                        decodeNanos = 0
                    }

                    val result = active.result(stream)
                    val endpoint = active.isEndpoint(stream)
                    publish(result, endpoint)
                    if (endpoint) active.reset(stream)
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    fail(
                        "字幕识别出错：${failure.message ?: failure::class.simpleName}",
                        "Subtitle recognition failed: ${failure.message ?: failure::class.simpleName}",
                    )
                    return
                }
            }
        } finally {
            PcmFeed.enabled = false
            runCatching { stream.release() }
        }
    }

    private fun fail(messageZh: String, messageEn: String) {
        _state.update {
            it.copy(status = SubtitleStatus.FAILED, error = AppLocale.tr(messageZh, messageEn))
        }
    }

    private fun publish(result: RecognitionSnapshot, endpoint: Boolean) {
        val text = result.text.trim()
        // sherpa-onnx reports per-token **log** probabilities. Averaging them and exponentiating
        // gives the geometric mean probability of the sentence, which is the number that is
        // actually comparable between a clean studio voice and a guitar solo.
        val confidence = result.tokenLogProbs.let { probs ->
            if (probs.isEmpty()) 0f else exp(probs.average().toFloat())
        }

        if (endpoint) {
            if (DEBUG_TRANSCRIPTS && text.isNotEmpty()) {
                logDebug("final p=${confidence.toRtf()} chars=${text.length} text=$text")
            }
            if (text.isNotEmpty() && looksLikeSpeech(text, confidence)) {
                commit(text)
            } else {
                dropPartial()
            }
            return
        }
        if (text.isEmpty() || !looksLikeSpeech(text, confidence)) return
        updatePartial(text)
    }

    /**
     * Radio is half music. Asked to transcribe a sung chorus the decoder does produce words, but
     * at notably lower probability than a studio voice. Measured on real stations (emulator,
     * 480 ms model): clean NPR speech lands at p ≈ 0.61–0.73, music segments at p ≈ 0.22–0.38.
     * The thresholds below sit in the gap, so (lyric-free) music stays quiet while speech that
     * is merely a bit noisy still comes through.
     */
    private fun looksLikeSpeech(text: String, confidence: Float): Boolean {
        val meaningful = text.count { it.isLetterOrDigit() }
        if (meaningful == 0) return false
        if (confidence < 0.35f) return false
        if (meaningful <= 6 && confidence < 0.45f) return false
        return true
    }

    private fun updatePartial(text: String) = upsert(text, isFinal = false)

    private fun commit(text: String) = upsert(text, isFinal = true)

    /**
     * Replaces the trailing partial line in place (that is what makes the text "settle" instead
     * of flickering), or appends a new one when the previous line was already final.
     */
    private fun upsert(text: String, isFinal: Boolean) {
        _state.update { current ->
            val lines = current.lines.toMutableList()
            val index = lines.indexOfLast { !it.isFinal }
            val id = if (index >= 0) lines[index].id else ++nextLineId
            val line = SubtitleLine(id = id, text = text, isFinal = isFinal)
            if (index >= 0) lines[index] = line else lines.add(line)
            current.copy(lines = lines.takeLast(SubtitleEngine.MAX_LINES))
        }
    }

    private fun dropPartial() {
        _state.update { current ->
            if (current.lines.none { !it.isFinal }) return@update current
            current.copy(lines = current.lines.filter { it.isFinal })
        }
    }

    private fun releaseRecognizer() {
        val current = recognizer ?: return
        recognizer = null
        runCatching { current.release() }
    }

    private companion object {
        const val RTF_REPORT_INTERVAL_MS = 15_000L
        const val IDLE_RELEASE_MS = 45_000L

        /** Flip to true while tuning thresholds; transcripts are private, so it stays off. */
        const val DEBUG_TRANSCRIPTS = false
    }
}

/** Keeps telemetry readable without dragging JVM-only String.format into common code. */
private fun Double.toRtf(): String = (this * 1000).toLong().let { scaled ->
    "${scaled / 1000}.${(scaled % 1000).toString().padStart(3, '0')}"
}

private fun Float.toRtf(): String = toDouble().toRtf()

private fun Double.toSecondsText(): String = "${toRtf()}s"
