package com.netradio.app.asr

import com.netradio.app.BuildConfig

/**
 * Which model this particular APK knows about.
 *
 * The `bundled` flavour carries the archive in assets, so the same code path unpacks instead of
 * downloading. Keeping the choice here (and not inside the engine) makes it obvious that the
 * two flavours are otherwise identical.
 */
object AndroidAsrModels {

    /** Must match `sourceSets["bundled"].assets.srcDir("models-asset")` in build.gradle.kts. */
    private const val BUNDLED_ASSET =
        "asr/sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2"

    val default: AsrModelSpec = AsrModels.XAsrZhEn480.copy(
        bundledAsset = if (BuildConfig.BUNDLED_MODEL) BUNDLED_ASSET else null,
    )
}
