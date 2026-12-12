package com.netradio.app.asr

import com.netradio.app.i18n.AppLocale
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import android.util.Log
import java.util.zip.ZipInputStream

/**
 * Model files live under `filesDir/asr/<model-id>/`.
 *
 * Two sources, one code path: the `online` flavour downloads the archive (first use), the
 * `bundled` flavour copies it out of the APK's assets. Either way it lands in `cacheDir`
 * first and only moves into `filesDir` after a successful unpack, so an interrupted install
 * can never leave a half-written model behind.
 */
class AndroidAsrModelStore(context: Context) : AsrModelStore {

    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "asr")
    private val installLock = Mutex()

    override fun installedFiles(spec: AsrModelSpec): AsrModelFiles? {
        val dir = modelDir(spec)
        if (!dir.isDirectory) return null
        val files = spec.files
        return AsrModelFiles(
            encoder = File(dir, files.encoder).absolutePath,
            decoder = File(dir, files.decoder).absolutePath,
            joiner = File(dir, files.joiner).absolutePath,
            tokens = File(dir, files.tokens).absolutePath,
        ).takeIf { model ->
            listOf(model.encoder, model.decoder, model.joiner, model.tokens)
                .all { File(it).let { file -> file.isFile && file.length() > 0 } }
        }
    }

    override suspend fun install(spec: AsrModelSpec, onProgress: (Float) -> Unit) {
        installLock.withLock {
            withContext(Dispatchers.IO) {
                val archive = File(appContext.cacheDir, "${spec.id}.download")
                try {
                    val bundled = spec.bundledAsset?.takeIf { assetExists(it) }
                    if (bundled != null) {
                        copyAsset(bundled, archive, onProgress)
                    } else {
                        download(spec, archive, onProgress)
                    }
                    onProgress(1f)
                    unpack(spec, archive)
                } finally {
                    archive.delete()
                }
            }
        }
    }

    /** True when this APK actually carries the model (the "bundled" flavour). */
    override fun hasBundledArchive(spec: AsrModelSpec): Boolean =
        spec.bundledAsset?.let { assetExists(it) } == true

    private fun assetExists(path: String): Boolean {
        return runCatching { appContext.assets.open(path).close() }
            .onFailure { Log.w(TAG, "asset " + path + " unavailable", it) }
            .isSuccess
    }

    private suspend fun copyAsset(path: String, target: File, onProgress: (Float) -> Unit) {
        val total = runCatching { appContext.assets.openFd(path).length }.getOrDefault(-1L)
        appContext.assets.open(path).use { input ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(256 * 1024)
                var copied = 0L
                var lastReported = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    if (total > 0) {
                        val percent = ((copied * 100) / total).toInt().coerceIn(0, 100)
                        if (percent != lastReported) {
                            lastReported = percent
                            onProgress(percent / 100f)
                        }
                    }
                }
            }
        }
    }

    override fun delete(spec: AsrModelSpec) {
        modelDir(spec).deleteRecursively()
    }

    private fun modelDir(spec: AsrModelSpec) = File(root, spec.id)

    private companion object {
        const val TAG = "NetRadioAsr"
    }

    private suspend fun download(spec: AsrModelSpec, target: File, onProgress: (Float) -> Unit) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "NetRadio/0.1 (Android)")
            }
            val response = connection.responseCode
            if (response !in 200..299) {
                throw IllegalStateException(
                    AppLocale.tr("下载失败：HTTP $response", "Download failed: HTTP $response"),
                )
            }

            val total = connection.contentLengthLong
                .takeIf { it > 0 }
                ?: spec.approxBytes
            val buffer = ByteArray(64 * 1024)
            var copied = 0L
            var lastReported = -1

            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        val percent = ((copied * 100) / total).toInt().coerceIn(0, 100)
                        if (percent != lastReported) {
                            lastReported = percent
                            onProgress(percent / 100f)
                        }
                    }
                }
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun unpack(spec: AsrModelSpec, archive: File) {
        val staging = File(root, "${spec.id}.staging")
        staging.deleteRecursively()
        staging.mkdirs()

        BufferedInputStream(archive.inputStream(), 64 * 1024).use { buffered ->
            when (spec.archive) {
                ModelArchive.TAR_BZ2 ->
                    TarArchiveInputStream(BZip2CompressorInputStream(buffered)).use { tar ->
                        while (true) {
                            val entry = tar.nextEntry ?: break
                            if (entry.isDirectory) continue
                            writeEntry(staging, entry.name, tar)
                        }
                    }

                ModelArchive.ZIP ->
                    ZipInputStream(buffered).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.isDirectory) continue
                            writeEntry(staging, entry.name, zip)
                        }
                    }
            }
        }

        // Archives carry a single top-level directory; lift its contents up.
        val top = staging.listFiles()?.singleOrNull()?.takeIf { it.isDirectory } ?: staging
        val target = modelDir(spec)
        target.deleteRecursively()
        target.parentFile?.mkdirs()
        if (!top.renameTo(target)) {
            top.copyRecursively(target, overwrite = true)
        }
        staging.deleteRecursively()

        if (installedFiles(spec) == null) {
            target.deleteRecursively()
            throw IllegalStateException(
                AppLocale.tr("模型文件不完整，请重试", "The model files are incomplete. Try again."),
            )
        }
    }

    /** Writes one archive entry, ignoring absolute paths and `..` traversal. */
    private fun writeEntry(root: File, name: String, input: InputStream) {
        val relative = name.replace('\\', '/').trimStart('/')
        if (relative.isEmpty() || relative.contains("../")) return
        val file = File(root, relative)
        if (!file.canonicalPath.startsWith(root.canonicalPath + File.separator)) return
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { output -> input.copyTo(output, 64 * 1024) }
    }
}
