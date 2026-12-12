package com.netradio.app.asr

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopAsrModelStoreTest {

    private val tempDir: File = Files.createTempDirectory("netradio-asr-test").toFile()
    private var server: HttpServer? = null

    @AfterTest
    fun tearDown() {
        server?.stop(0)
        tempDir.deleteRecursively()
    }

    @Test
    fun downloadsUnpacksAndVerifiesArchive() = runBlocking {
        val files = AsrModelFiles(
            encoder = "encoder.onnx",
            decoder = "decoder.onnx",
            joiner = "joiner.onnx",
            tokens = "tokens.txt",
        )
        val contents = mapOf(
            files.encoder to "encoder-bytes".toByteArray(),
            files.decoder to "decoder-bytes".toByteArray(),
            files.joiner to "joiner-bytes".toByteArray(),
            files.tokens to "tokens\n".toByteArray(),
        )
        val spec = AsrModelSpec(
            id = "store-test-model",
            title = "store test",
            approxBytes = 0,
            url = "http://127.0.0.1:0/placeholder", // replaced below
            archive = ModelArchive.TAR_BZ2,
            files = files,
        )

        val archive = File(tempDir, "model.tar.bz2")
        writeTarBz2(archive, spec.id, contents)
        startServer(archive)
        val port = server!!.address.port
        val remoteSpec = spec.copy(url = "http://127.0.0.1:$port/model.tar.bz2")

        val store = DesktopAsrModelStore(tempDir)
        assertNull(store.installedFiles(remoteSpec))

        val progress = mutableListOf<Float>()
        store.install(remoteSpec) { progress += it }

        val installed = assertNotNull(store.installedFiles(remoteSpec))
        assertEquals(
            "encoder-bytes",
            File(installed.encoder).readText(),
        )
        assertEquals("tokens\n", File(installed.tokens).readText())
        assertTrue(progress.isNotEmpty())
        assertEquals(1f, progress.last())
        assertTrue(File(tempDir, "cache/${spec.id}.download").let { !it.exists() })

        store.delete(remoteSpec)
        assertNull(store.installedFiles(remoteSpec))
    }

    private fun writeTarBz2(archive: File, modelId: String, contents: Map<String, ByteArray>) {
        BZip2CompressorOutputStream(archive.outputStream()).use { bzip ->
            TarArchiveOutputStream(bzip).use { tar ->
                for ((name, bytes) in contents) {
                    val entry = TarArchiveEntry("$modelId/$name")
                    entry.size = bytes.size.toLong()
                    tar.putArchiveEntry(entry)
                    tar.write(bytes)
                    tar.closeArchiveEntry()
                }
            }
        }
    }

    private fun startServer(archive: File) {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/model.tar.bz2") { exchange ->
            val bytes = archive.readBytes()
            exchange.responseHeaders.add("Content-Length", bytes.size.toString())
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        server = http
    }
}
