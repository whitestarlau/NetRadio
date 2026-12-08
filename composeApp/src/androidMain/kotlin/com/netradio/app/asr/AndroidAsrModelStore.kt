package com.netradio.app.asr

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
import java.util.zip.ZipInputStream

/**
 * Model files live under `filesDir/asr/<model-id>/`. Nothing is bundled in the APK: the model
 * is ~160 MB on disk, and most listeners never turn subtitles on.
 *
 * Download goes to `cacheDir` first and is only moved into place after a successful unpack,
 * so a cancelled or broken download can never leave a half-installed model behind.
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
                    download(spec, archive, onProgress)
                    onProgress(1f)
                    unpack(spec, archive)
                } finally {
                    archive.delete()
                }
            }
        }
    }

    override fun delete(spec: AsrModelSpec) {
        modelDir(spec).deleteRecursively()
    }

    private fun modelDir(spec: AsrModelSpec) = File(root, spec.id)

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
                throw IllegalStateException("下载失败：HTTP $response")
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
            throw IllegalStateException("模型文件不完整，请重试")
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
