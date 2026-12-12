package com.netradio.app.asr

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Opt-in end-to-end check: feeds a 16 kHz mono WAV through the real PcmFeed + DesktopSubtitleEngine.
 * Skipped unless NETRADIO_ASR_TEST_DATA points at a data dir containing the installed model and
 * `test.wav`.
 */
class DesktopSubtitleEngineManualTest {

    @Test
    fun transcribesWavThroughPcmFeed() = runBlocking {
        val dataDir = System.getenv("NETRADIO_ASR_TEST_DATA")?.let(::File) ?: return@runBlocking
        val wav = File(dataDir, "test.wav")
        val store = DesktopAsrModelStore(dataDir)
        if (!wav.isFile || store.installedFiles(AsrModels.Default) == null) return@runBlocking
        val engine = DesktopSubtitleEngine(store)
        try {
            engine.start()
            val ready = withTimeout(30_000) {
                engine.state.first { it.status == SubtitleStatus.RUNNING || it.status == SubtitleStatus.FAILED }
            }
            assertTrue(ready.status == SubtitleStatus.RUNNING, "engine did not start: ${ready.error}")
            val pcm = wav.readBytes()
            val chunk = 8_000 * 2 // 0.5 s of 16-bit mono at 16 kHz
            var offset = 0
            while (offset < pcm.size) {
                val end = minOf(offset + chunk, pcm.size)
                PcmFeed.publish(
                    PcmFrame(pcm.copyOfRange(offset, end), PcmFormat(16_000, 1, PcmEncoding.PCM_16BIT)),
                )
                offset = end
                delay(250)
            }
            repeat(8) {
                PcmFeed.publish(
                    PcmFrame(ByteArray(chunk), PcmFormat(16_000, 1, PcmEncoding.PCM_16BIT)),
                )
                delay(250)
            }
            val final = withTimeout(30_000) {
                engine.state.first { state ->
                    state.lines.any { it.isFinal && it.text.isNotBlank() }
                }
            }
            val text = final.lines.joinToString(" | ") { it.text }
            println("[asr-test] $text")
            assertTrue(final.lines.any { it.isFinal && it.text.isNotBlank() }, "no final subtitle line: $text")
        } finally {
            engine.release()
        }
    }
}
