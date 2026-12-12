package com.netradio.app.asr

import com.netradio.app.i18n.AppLocale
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
 * Desktop model store: the same layout as Android (`<app-data>/asr/<model-id>/`) and the same
 * two-step install (download to cache, unpack into a staging directory, then move into place),
 * so an interrupted download can never leave a half-written model behind.
 *
 * The archive comes from the upstream sherpa-onnx release. On macOS the data directory is
 * `~/Library/Application Support/NetRadio`; nothing is written next to the .app bundle, so the
 * installation stays valid after an update.
 */
class DesktopAsrModelStore(
    dataDir: File = defaultDesktopDataDir(),
) : AsrModelStore {

    private val root = File(dataDir, "asr")
    private val cacheDir = File(dataDir, "cache")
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
                cacheDir.mkdirs()
                if (!cacheDir.isDirectory) {
                    throw IllegalStateException(
                        AppLocale.tr(
                            "无法创建模型缓存目录：${cacheDir.absolutePath}",
                            "Could not create the model cache directory: ${cacheDir.absolutePath}",
                        ),
                    )
                }
                val archive = File(cacheDir, "${spec.id}.download")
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
        target.parentFile?.mkdirs()
        try {
            connection = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                // Per-read timeout: a stalled CDN fails the install instead of hanging forever.
                readTimeout = 30_000
                setRequestProperty("User-Agent", "NetRadio/0.2 (Desktop)")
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

/**
 * Per-user application data, matching the conventions of each desktop OS. Kept independent of
 * the working directory so `./gradlew run` and a packaged .app see the same installed model.
 */
fun defaultDesktopDataDir(): File {
    // Explicit override wins, useful when the home directory is read-only or managed by IT.
    System.getenv("NETRADIO_DATA_DIR")?.takeIf { it.isNotBlank() }?.let { return File(it) }

    val os = System.getProperty("os.name").lowercase()
    val home = System.getProperty("user.home")
    val base = when {
        os.contains("mac") -> File(home, "Library/Application Support")
        os.contains("win") -> File(
            System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: File(home, "AppData/Roaming").path,
        )
        else -> File(
            System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: File(home, ".local/share").path,
        )
    }
    val preferred = File(base, "NetRadio")
    if (preferred.isWritableDirectory()) return preferred

    // Sandboxed/CI homes often deny writes below ~/Library. Keep the app usable by falling
    // back to the working directory, then the system temp directory.
    val projectLocal = File(System.getProperty("user.dir"), ".netradio")
    if (projectLocal.isWritableDirectory()) return projectLocal
    val temp = File(System.getProperty("java.io.tmpdir"), "NetRadio")
    if (temp.isWritableDirectory()) return temp
    return preferred
}

private fun File.isWritableDirectory(): Boolean {
    if (!isDirectory && !mkdirs()) return false
    return runCatching {
        val probe = File(this, ".netradio-write-test-${System.nanoTime()}")
        probe.writeText("")
        probe.delete()
    }.isSuccess
}
