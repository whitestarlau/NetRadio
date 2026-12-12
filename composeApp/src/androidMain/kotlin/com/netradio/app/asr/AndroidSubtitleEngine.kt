package com.netradio.app.asr

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * Android subtitles: sherpa-onnx + X-ASR streaming zipformer, fed by [PcmFeed] (which the
 * player fills through [com.netradio.app.asr.PcmTeeProcessor]).
 *
 * The session loop, endpointing and speech/music gate live in [StreamingSubtitleEngine]; this
 * class only binds the Android AAR's Kotlin API and gives log lines somewhere to go.
 */
class AndroidSubtitleEngine(
    context: Context,
    models: AndroidAsrModelStore = AndroidAsrModelStore(context),
    spec: AsrModelSpec = AndroidAsrModels.default,
) : StreamingSubtitleEngine(models, spec) {

    override fun createRecognizer(files: AsrModelFiles): StreamingRecognizer =
        AndroidStreamingRecognizer(files)

    override fun logInfo(message: String) {
        Log.i(TAG, message)
    }

    override fun logWarning(message: String, failure: Throwable?) {
        if (failure == null) Log.w(TAG, message) else Log.w(TAG, message, failure)
    }

    override fun logDebug(message: String) {
        Log.d(TAG, message)
    }
}

private const val TAG = "NetRadioAsr"

/** Adapts the Android AAR's API to the shared [StreamingRecognizer] contract. */
private class AndroidStreamingRecognizer(files: AsrModelFiles) : StreamingRecognizer {

    private val delegate: OnlineRecognizer = createRecognizer(files)

    override fun createStream(): StreamingRecognizerStream =
        AndroidRecognizerStream(delegate.createStream())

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
        // `modelType` only skips sherpa-onnx's auto-detection pass (that pass loads the whole
        // model a second time, which is seconds of extra I/O on a phone). If the hint is wrong
        // the constructor throws, so fall back to detection.
        val started = SystemClock.elapsedRealtime()
        return runCatching { buildRecognizer(files, "zipformer2") }
            .getOrElse { failure ->
                Log.w(TAG, "zipformer2 hint failed (${failure.message}); falling back to detection")
                buildRecognizer(files, "")
            }
            .also { Log.i(TAG, "model loaded in ${SystemClock.elapsedRealtime() - started} ms") }
    }

    private fun buildRecognizer(files: AsrModelFiles, modelType: String): OnlineRecognizer {
        val config = OnlineRecognizerConfig(
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = files.encoder,
                    decoder = files.decoder,
                    joiner = files.joiner,
                ),
                tokens = files.tokens,
                numThreads = SUBTITLE_NUM_THREADS,
                debug = false,
                modelType = modelType,
            ),
            decodingMethod = "greedy_search",
            enableEndpoint = true,
            endpointConfig = EndpointConfig(
                // Tuned for subtitles: commit quickly, never let one line run away.
                rule1 = EndpointRule(mustContainNonSilence = false, minTrailingSilence = 1.2f, minUtteranceLength = 0f),
                rule2 = EndpointRule(mustContainNonSilence = true, minTrailingSilence = 0.8f, minUtteranceLength = 0f),
                rule3 = EndpointRule(mustContainNonSilence = false, minTrailingSilence = 0f, minUtteranceLength = 6f),
            ),
        )
        return OnlineRecognizer(assetManager = null, config = config)
    }
}

private class AndroidRecognizerStream(val delegate: OnlineStream) : StreamingRecognizerStream {
    override fun acceptWaveform(samples: FloatArray, sampleRate: Int) =
        delegate.acceptWaveform(samples, sampleRate)

    override fun release() = delegate.release()
}

private fun StreamingRecognizerStream.unwrap(): OnlineStream =
    (this as AndroidRecognizerStream).delegate
