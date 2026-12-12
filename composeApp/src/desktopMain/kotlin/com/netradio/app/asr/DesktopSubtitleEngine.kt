package com.netradio.app.asr

import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * Desktop subtitles: the same X-ASR streaming model as Android, but through the plain-JVM
 * sherpa-onnx JAR (`sherpa-onnx-jvm` + one `sherpa-onnx-native-lib-<os>-<arch>` bundle).
 *
 * The two APIs differ only in construction: the Android AAR exposes Kotlin data classes while
 * the JVM artifact exposes Java builders. Everything after `OnlineRecognizer` is created —
 * streaming, endpointing, filtering, UI state — is shared in [StreamingSubtitleEngine].
 */
class DesktopSubtitleEngine(
    models: DesktopAsrModelStore = DesktopAsrModelStore(),
    spec: AsrModelSpec = AsrModels.Default,
) : StreamingSubtitleEngine(models, spec) {

    override fun createRecognizer(files: AsrModelFiles): StreamingRecognizer =
        JvmStreamingRecognizer(files)

    override fun logInfo(message: String) = println("[subtitles] $message")

    override fun logWarning(message: String, failure: Throwable?) {
        System.err.println("[subtitles] $message${failure?.let { ": ${it.message}" } ?: ""}")
        failure?.printStackTrace()
    }
}

/** Adapts the desktop JAR's builder-based API to the shared [StreamingRecognizer] contract. */
private class JvmStreamingRecognizer(files: AsrModelFiles) : StreamingRecognizer {

    private val delegate: OnlineRecognizer = createRecognizer(files)

    override fun createStream(): StreamingRecognizerStream =
        JvmRecognizerStream(delegate.createStream())

    override fun isReady(stream: StreamingRecognizerStream): Boolean =
        delegate.isReady(stream.unwrap())

    override fun decode(stream: StreamingRecognizerStream) = delegate.decode(stream.unwrap())

    override fun isEndpoint(stream: StreamingRecognizerStream): Boolean =
        delegate.isEndpoint(stream.unwrap())

    override fun reset(stream: StreamingRecognizerStream) = delegate.reset(stream.unwrap())

    override fun result(stream: StreamingRecognizerStream): RecognitionSnapshot {
        val result = delegate.getResult(stream.unwrap())
        return RecognitionSnapshot(result.text, result.ysProbs)
    }

    override fun release() = delegate.release()

    private fun createRecognizer(files: AsrModelFiles): OnlineRecognizer {
        val started = System.nanoTime()
        return runCatching { buildRecognizer(files, "zipformer2") }
            .getOrElse { failure ->
                System.err.println(
                    "[subtitles] zipformer2 hint failed (${failure.message}); falling back to detection",
                )
                buildRecognizer(files, "")
            }
            .also {
                val elapsed = (System.nanoTime() - started) / 1_000_000
                println("[subtitles] model loaded in $elapsed ms")
            }
    }

    private fun buildRecognizer(files: AsrModelFiles, modelType: String): OnlineRecognizer {
        val config = OnlineRecognizerConfig.builder()
            .setFeatureConfig(
                FeatureConfig.builder()
                    .setSampleRate(SubtitleEngine.SAMPLE_RATE)
                    .setFeatureDim(80)
                    .build(),
            )
            .setOnlineModelConfig(
                OnlineModelConfig.builder()
                    .setTransducer(
                        OnlineTransducerModelConfig.builder()
                            .setEncoder(files.encoder)
                            .setDecoder(files.decoder)
                            .setJoiner(files.joiner)
                            .build(),
                    )
                    .setTokens(files.tokens)
                    .setNumThreads(SUBTITLE_NUM_THREADS)
                    .setDebug(false)
                    .setModelType(modelType)
                    .build(),
            )
            .setDecodingMethod("greedy_search")
            .setEnableEndpoint(true)
            .setEndpointConfig(
                EndpointConfig.builder()
                    // Tuned for subtitles: commit quickly, never let one line run away.
                    .setRule1(rule(mustContainNonSilence = false, minTrailingSilence = 1.2f, minUtteranceLength = 0f))
                    .setRule2(rule(mustContainNonSilence = true, minTrailingSilence = 0.8f, minUtteranceLength = 0f))
                    .setRule3(rule(mustContainNonSilence = false, minTrailingSilence = 0f, minUtteranceLength = 6f))
                    .build(),
            )
            .build()
        return OnlineRecognizer(config)
    }

    private fun rule(
        mustContainNonSilence: Boolean,
        minTrailingSilence: Float,
        minUtteranceLength: Float,
    ): EndpointRule = EndpointRule.builder()
        .setMustContainNonSilence(mustContainNonSilence)
        .setMinTrailingSilence(minTrailingSilence)
        .setMinUtteranceLength(minUtteranceLength)
        .build()
}

private class JvmRecognizerStream(val delegate: OnlineStream) : StreamingRecognizerStream {
    override fun acceptWaveform(samples: FloatArray, sampleRate: Int) =
        delegate.acceptWaveform(samples, sampleRate)

    override fun release() = delegate.release()
}

private fun StreamingRecognizerStream.unwrap(): OnlineStream =
    (this as JvmRecognizerStream).delegate
