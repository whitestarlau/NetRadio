package com.netradio.app.asr

/** Absolute paths of the four files sherpa-onnx needs for a transducer model. */
data class AsrModelFiles(
    val encoder: String,
    val decoder: String,
    val joiner: String,
    val tokens: String,
)

enum class ModelArchive { TAR_BZ2, ZIP }

/**
 * One download-and-run combination of "which model" + "where it lives".
 *
 * Swapping models is meant to be a data change, not a code change: add an entry here and the
 * UI/downloader/engine all follow. The archive layout is the upstream sherpa-onnx one, i.e.
 * a single top-level directory containing the four files below.
 */
data class AsrModelSpec(
    val id: String,
    val title: String,
    val approxBytes: Long,
    val url: String,
    val archive: ModelArchive,
    val files: AsrModelFiles,
    /**
     * When set, this build ships the archive inside the APK (assets) and the store unpacks it
     * instead of downloading: the "bundled" flavour has no first-run download at all.
     */
    val bundledAsset: String? = null,
)

object AsrModels {

    /**
     * X-ASR-zh-en, 480 ms streaming chunk, int8, with punctuation and casing.
     *
     * Chosen because it is one model for Chinese *and* English (mixed speech included), it
     * emits true streaming partials, and it punctuates its own output. 160 ms / 960 ms chunk
     * variants exist with the same file layout if latency or stability needs tuning.
     *
     * The URL points at the upstream release; for production this is the one constant to
     * repoint at your own CDN (GitHub is slow from mainland China).
     */
    val XAsrZhEn480 = AsrModelSpec(
        id = "x-asr-480ms-zh-en-punct-int8-2026-06-05",
        title = "X-ASR 中英流式模型（480 ms）",
        approxBytes = 168_000_000L,
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
            "sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2",
        archive = ModelArchive.TAR_BZ2,
        files = AsrModelFiles(
            encoder = "encoder.int8.onnx",
            decoder = "decoder.onnx",
            joiner = "joiner.int8.onnx",
            tokens = "tokens.txt",
        ),
    )

    val Default: AsrModelSpec = XAsrZhEn480
}

/** Platform storage for the on-device model files. */
interface AsrModelStore {

    /** Absolute file paths when the model is fully installed, otherwise null. */
    fun installedFiles(spec: AsrModelSpec): AsrModelFiles?

    /** Download + unpack. Implementations report through [onProgress] (0f..1f). */
    suspend fun install(spec: AsrModelSpec, onProgress: (Float) -> Unit)

    fun delete(spec: AsrModelSpec)

    /**
     * True when this build ships the archive locally (the Android `bundled` flavour), so the
     * engine can unpack it without asking the user to download anything.
     */
    fun hasBundledArchive(spec: AsrModelSpec): Boolean = false
}
