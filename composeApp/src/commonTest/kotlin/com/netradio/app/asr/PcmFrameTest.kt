package com.netradio.app.asr

import kotlin.test.Test
import kotlin.test.assertEquals

class PcmFrameTest {

    @Test
    fun decodesInterleavedLittleEndianPcm16() {
        val frame = PcmFrame(
            bytes = byteArrayOf(
                0x34, 0x12, // 0x1234
                0xFF.toByte(), 0xFF.toByte(), // -1
                0x00, 0x80.toByte(), // -32768
            ),
            format = PcmFormat(16_000, 1, PcmEncoding.PCM_16BIT),
        )

        val samples = frame.shorts()

        assertEquals(3, samples.size)
        assertEquals(0x1234.toShort(), samples[0])
        assertEquals((-1).toShort(), samples[1])
        assertEquals(Short.MIN_VALUE, samples[2])
    }

    @Test
    fun decodesInterleavedLittleEndianFloatPcm() {
        val frame = PcmFrame(
            bytes = byteArrayOf(
                0x00, 0x00, 0x80.toByte(), 0x3F, // 1.0f
                0x00, 0x00, 0x00, 0x00, // 0.0f
                0x00, 0x00, 0x00, 0xBF.toByte(), // -0.5f
            ),
            format = PcmFormat(48_000, 1, PcmEncoding.PCM_FLOAT),
        )

        val samples = frame.floats()

        assertEquals(3, samples.size)
        assertEquals(1f, samples[0])
        assertEquals(0f, samples[1])
        assertEquals(-0.5f, samples[2])
    }
}
