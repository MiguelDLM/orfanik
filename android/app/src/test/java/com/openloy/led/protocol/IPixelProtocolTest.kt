package com.openloy.led.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class IPixelProtocolTest {

    @Test
    fun setPower_encodesExactBytes() {
        assertArrayEquals(
            byteArrayOf(5, 0, 0x07, 0x01, 0x01),
            IPixelProtocol.setPower(true)
        )
        assertArrayEquals(
            byteArrayOf(5, 0, 0x07, 0x01, 0x00),
            IPixelProtocol.setPower(false)
        )
    }

    @Test
    fun setBrightness_clampsAndEncodes() {
        assertArrayEquals(
            byteArrayOf(5, 0, 0x04, 0x80.toByte(), 50),
            IPixelProtocol.setBrightness(50)
        )
        assertArrayEquals(
            byteArrayOf(5, 0, 0x04, 0x80.toByte(), 100),
            IPixelProtocol.setBrightness(150)
        )
    }

    @Test
    fun setUpsideDown_encodes0And1() {
        assertArrayEquals(
            byteArrayOf(5, 0, 0x06, 0x80.toByte(), 0),
            IPixelProtocol.setUpsideDown(false)
        )
        assertArrayEquals(
            byteArrayOf(5, 0, 0x06, 0x80.toByte(), 1),
            IPixelProtocol.setUpsideDown(true)
        )
    }

    @Test
    fun setPixelsBatch_packsMultipleCoordinatesIntoSinglePacket() {
        val pkts = IPixelProtocol.setPixelsBatch(0x112233, listOf(3 to 7, 10 to 12))
        assertEquals(1, pkts.size)
        assertArrayEquals(
            byteArrayOf(12, 0, 0x05, 0x01, 0x00, 0x11, 0x22, 0x33, 3, 7, 10, 12),
            pkts[0]
        )
    }

    @Test
    fun buildFrameBatchPackets_groupsByColorAndSkipsBlack() {
        val pixels = intArrayOf(
            0xFF0000, 0x000000,
            0xFF0000, 0x00FF00
        )
        val pkts = IPixelProtocol.buildFrameBatchPackets(
            pixels,
            width = 2,
            height = 2,
            enterAndClearFirst = true
        )
        // 1 DIY_ENTER_CLEAR + 1 red batch (2 coords) + 1 green batch (1 coord) = 3 packets
        assertEquals(3, pkts.size)
        assertArrayEquals(byteArrayOf(5, 0, 0x04, 0x01, 0x01), pkts[0])
    }

    @Test
    fun buildMediaFrames_uses15ByteChannelHeader() {
        val fakeGif = ByteArray(100) { it.toByte() }
        val frames = IPixelProtocol.buildMediaFrames(fakeGif, isGif = true, maxChunkBytes = 60)
        assertEquals(2, frames.size)
        assertEquals(15 + 60, LoyProtocol.readU16LE(frames[0], 0))
        assertEquals(0x03, frames[0][2].toInt() and 0xFF) // GIF cmd
        assertEquals(0x00, frames[0][4].toInt() and 0xFF) // first chunk
        assertEquals(0x02, frames[0][13].toInt() and 0xFF) // GIF tail flag = 2
        assertEquals(0x65, frames[0][14].toInt() and 0xFF) // preview no-save slot
        assertEquals(0x02, frames[1][4].toInt() and 0xFF) // continuation chunk
    }

    @Test
    fun buildNativeTextData_encodesHeaderAndLsbGlyphs() {
        // 2x2 glyph: top-left and bottom-right lit -> row0 = 0x01, row1 = 0x02
        val glyph = IPixelProtocol.NativeTextGlyph(
            width = 2,
            height = 2,
            colorRgb = 0x112233,
            pixels = intArrayOf(
                0x112233, 0x000000,
                0x000000, 0x112233
            )
        )
        val payload = IPixelProtocol.buildNativeTextData(
            glyphs = listOf(glyph),
            textColorRgb = 0x112233,
            bgColorRgb = 0x000000,
            alignH = 1,
            alignV = 1,
            effect = 1,
            speed = 65,
            reverseDirection = false
        )
        // 14B header + 6B glyph header + 2B bitmap = 22 bytes
        assertEquals(22, payload.size)
        assertEquals(1, payload[0].toInt() and 0xFF) // nCharsLo
        assertEquals(0, payload[1].toInt() and 0xFF) // nCharsHi
        assertEquals(1, payload[4].toInt() and 0xFF) // effect
        assertEquals(65, payload[5].toInt() and 0xFF) // speed
        assertEquals(0x80, payload[14].toInt() and 0xFF) // glyph marker
        assertEquals(0x01, payload[20].toInt() and 0xFF) // row 0 LSB
        assertEquals(0x02, payload[21].toInt() and 0xFF) // row 1 LSB
    }

    @Test
    fun rhythmAndChannelCommands_encodeExpectedBytes() {
        assertArrayEquals(
            byteArrayOf(6, 0, 0x00, 0x01, 1, 2),
            IPixelProtocol.setRhythmMode(1, 2)
        )
        val chart = IPixelProtocol.setRhythmChart(0, intArrayOf(0, 5, 15, 20))
        assertEquals(16, chart.size)
        assertEquals(0x01, chart[2].toInt() and 0xFF)
        assertEquals(0x02, chart[3].toInt() and 0xFF)
        assertEquals(15, chart[8].toInt() and 0xFF) // clamped to 15

        assertArrayEquals(
            byteArrayOf(7, 0, 0x08, 0x80.toByte(), 1, 0, 3),
            IPixelProtocol.selectChannelSlot(3)
        )
        assertArrayEquals(
            byteArrayOf(8, 0, 0x02, 0x01, 2, 0, 1, 4),
            IPixelProtocol.deleteChannelSlots(listOf(1, 4))
        )
    }

    @Test
    fun gif89Encoder_producesValidLoopingGif() {
        val f1 = Gif89Encoder.Frame(IntArray(4 * 4) { 0xFF0000 }, delayMs = 100)
        val f2 = Gif89Encoder.Frame(IntArray(4 * 4) { 0x00FF00 }, delayMs = 100)
        val gif = Gif89Encoder.encode(4, 4, listOf(f1, f2), loopForever = true)
        assertEquals("GIF89a", String(gif, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B, gif.last().toInt() and 0xFF)
    }

    @Test
    fun eyePresets_renderAndEncodeToGifWithoutCrashing() {
        val dims = listOf(16 to 16, 32 to 16, 16 to 32, 32 to 32, 64 to 64)
        for ((w, h) in dims) {
            for (preset in com.openloy.led.ui.PixelLibrary.EYE_PRESETS) {
                val frames = (0 until preset.frameCount).map { idx ->
                    val base = preset.renderFrame(idx, w, h)
                    val withFx = com.openloy.led.ui.PixelLibrary.applyEffectModifier(base, w, h, com.openloy.led.ui.LedEffectModifier.NONE, idx)
                    val withBorder = com.openloy.led.ui.PixelLibrary.applyBorderFrame(withFx, w, h, com.openloy.led.ui.LedBorderStyle.NONE, idx)
                    Gif89Encoder.Frame(withBorder, delayMs = 100)
                }
                val gif = Gif89Encoder.encode(w, h, frames, loopForever = true)
                val packets = IPixelProtocol.buildChannelMediaFrames(gif, IPixelProtocol.TYPE_GIF, 1, false)
                org.junit.Assert.assertTrue(packets.isNotEmpty())
            }
        }
    }

    @Test
    fun renderFittedText_keepsTimerDigitsUnclippedOn32x16() {
        val pixels = com.openloy.led.ui.PixelLibrary.renderFittedText("00:00", 32, 16, 0x00E5FF)
        assertEquals(32 * 16, pixels.size)
        // Leftmost and rightmost columns must remain unlit (centered 28px strip in 32px -> 2px margin each side)
        for (y in 0 until 16) {
            assertEquals(0, pixels[y * 32 + 0])
            assertEquals(0, pixels[y * 32 + 31])
        }
        // First digit starts at x=2 and last digit ends at x=29
        val col2Lit = (0 until 16).any { y -> pixels[y * 32 + 2] != 0 }
        val col29Lit = (0 until 16).any { y -> pixels[y * 32 + 29] != 0 }
        org.junit.Assert.assertTrue(col2Lit)
        org.junit.Assert.assertTrue(col29Lit)
    }

    @Test
    fun parseDeviceInfoResponse_extractsSizeMcuBleAndBoardModel() {
        val initPkt = byteArrayOf(0x09, 0x00, 0x01, 0x80.toByte(), 0x82.toByte(), 5, 8, 1, 2)
        val initInfo = IPixelProtocol.parseDeviceInfoResponse(initPkt)
        org.junit.Assert.assertNotNull(initInfo)
        assertEquals(32, initInfo!!.width)
        assertEquals(16, initInfo.height)

        val verPkt = byteArrayOf(0x08, 0x00, 0x05, 0x80.toByte(), 5, 8, 1, 2)
        val verInfo = IPixelProtocol.parseDeviceInfoResponse(verPkt)
        org.junit.Assert.assertNotNull(verInfo)
        assertEquals(508, verInfo!!.mcuVersionCode)
        assertEquals("5.08", verInfo.mcuVersionLabel)
        assertEquals("1.02", verInfo.bleVersionLabel)
        assertEquals("TR2304R004-16", verInfo.boardModel)
    }
}
