package com.openloy.led.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoyProgramBuilderTest {

    @Test
    fun ystpEncoder_encodes1bppPaletteAndHeader() {
        // 4x2 checkerboard (2 colors -> 1 bpp)
        val w = 4
        val h = 2
        val black = 0x000000
        val red = 0xFF0000
        val pixels = intArrayOf(
            black, red, black, red,
            red, black, red, black
        )
        val encoded = YstpEncoder.encodeRgbFrame(w, h, pixels, gamma = 1.0f)
        assertEquals("YSTP01", encoded.copyOfRange(0, 6).toString(Charsets.US_ASCII))
        assertEquals(w, LoyProtocol.readU16LE(encoded, 6))
        assertEquals(h, LoyProtocol.readU16LE(encoded, 8))
        assertEquals(1, LoyProtocol.readU16LE(encoded, 10)) // frames
        assertEquals(1, encoded[14].toInt() and 0xFF) // 1 bpp
        // Palette has 2 entries (6 bytes) + 2 rows * 1 byte = 15 + 6 + 2 = 23 bytes
        assertEquals(23, encoded.size)
        // Bottom row [red(1), black(0), red(1), black(0)] LSB-first -> 0b0101 = 0x05
        assertEquals(0x05, encoded[21].toInt() and 0xFF)
    }

    @Test
    fun ystpEncoder_detectsGifMagic() {
        assertTrue(YstpEncoder.isGif("GIF89a...".toByteArray(Charsets.US_ASCII)))
        assertFalse(YstpEncoder.isGif("YSTP01".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun programBuilder_buildsValidTextFramesWithChecksum() {
        val protocol = LoyProtocol(initialSno = 1)
        val builder = LoyProgramBuilder(protocol)
        val frames = builder.buildTextProgram("HOLA", width = 32, height = 32, colorRgb = 0x00FF00)
        assertTrue(frames.isNotEmpty())
        for (frame in frames) {
            assertEquals(0xAA, frame[0].toInt() and 0xFF)
            assertEquals(0x55, frame[1].toInt() and 0xFF)
            val expectedCs = LoyProtocol.computeChecksum(frame, frame.size - 2)
            val actualCs = LoyProtocol.readU16LE(frame, frame.size - 2)
            assertEquals(expectedCs, actualCs)
        }
    }

    @Test
    fun programBuilder_splitsLargeResourceIntoMultipleFrames() {
        val protocol = LoyProtocol(initialSno = 1)
        val builder = LoyProgramBuilder(protocol, chunkSize = 100)
        val largeGif = ByteArray(350).apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'I'.code.toByte()
            this[2] = 'F'.code.toByte()
        }
        val frames = builder.buildImageProgram(largeGif, width = 32, height = 32)
        // header + itemHdr + 4 chunks + showNow = 7 frames
        assertTrue(frames.size >= 6)
    }

    @Test
    fun programBuilder_encodesSetPgmPlayTag54() {
        val protocol = LoyProtocol(initialSno = 1)
        val builder = LoyProgramBuilder(protocol)
        val frame = builder.setPgmPlay(model = 1, index = 0, idsPro = listOf(1, 2))
        assertEquals(54, frame[10].toInt() and 0xFF)
        assertEquals(4, frame[11].toInt() and 0xFF)
        assertEquals(1, frame[12].toInt() and 0xFF) // model
        assertEquals(0, frame[13].toInt() and 0xFF) // index
        assertEquals(0, frame[14].toInt() and 0xFF) // id 1 -> 0
        assertEquals(1, frame[15].toInt() and 0xFF) // id 2 -> 1
    }
}
