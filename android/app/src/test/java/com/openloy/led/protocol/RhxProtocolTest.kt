package com.openloy.led.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RhxProtocolTest {

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test
    fun rhxCrypto_roundTrip_alignedAndUnaligned() {
        val samples = listOf(
            "12345678".toByteArray(Charsets.UTF_8),
            "88888888ABCDEFGH".toByteArray(Charsets.UTF_8),
            byteArrayOf(0xCA.toByte(), 0x06, 'O'.code.toByte(), 'r'.code.toByte(), 'f'.code.toByte(), 'a'.code.toByte(), 'n'.code.toByte(), 'k'.code.toByte(), 0x01)
        )
        for (plain in samples) {
            val enc = RhxCrypto.encrypt(plain)
            assertEquals(0, enc.size % 8)
            val dec = RhxCrypto.decrypt(enc)
            assertArrayEquals(RhxCrypto.padTo8(plain), dec)
        }
    }

    @Test
    fun basicCommands_matchDisassembly() {
        assertEquals("AA 55 AA 55 00 00 08 04", hex(RhxProtocol.powerOn()))
        assertEquals("AA 55 AA 55 00 00 09 04", hex(RhxProtocol.powerOff()))
        assertEquals("AA 55 AA 55 00 00 83 04", hex(RhxProtocol.readVersion()))
        assertEquals("AA 55 AA 55 00 00 82 04", hex(RhxProtocol.readSetting()))
        assertEquals("AA 55 AA 55 00 00 FF 04", hex(RhxProtocol.ask()))
        assertEquals("AA 55 AA 55 00 00 0E 01 04", hex(RhxProtocol.intoSafeMode()))
        assertEquals("AA 55 AA 55 00 00 DC 04 00 00 04", hex(RhxProtocol.completeConfirm()))
        assertEquals("AA 55 AA 55 00 00 AE 01 00 F4 00 F4", hex(RhxProtocol.mtuHandshake(244)))
    }

    @Test
    fun packageDataFragment_encodesBigEndianOffsetsAndChecksum() {
        val frag = RhxProtocol.packageDataFragment(byteArrayOf(1, 2, 3), offset = 0)
        assertEquals(
            "AA 55 AA 55 00 00 DC 02 00 00 00 00 00 00 00 03 00 00 01 02 03 00 00 00 06 00 00 04",
            hex(frag)
        )
    }

    @Test
    fun zipData_escapesA5AndCompressesRuns() {
        val raw = byteArrayOf(
            0xA5.toByte(),
            0x11, 0x11, 0x11, 0x11, 0x11, 0x11,
            0x22, 0x22, 0x22
        )
        val expected = byteArrayOf(
            0xA5.toByte(), 0x00,
            0x11, 0xA5.toByte(), 0x05,
            0x22, 0x22, 0x22
        )
        assertArrayEquals(expected, RhxProtocol.zipData(raw))
    }

    @Test
    fun crc16Modbus_standardVector() {
        assertEquals(0x4B37, RhxProtocol.crc16Modbus("123456789".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun ackParser_recognizesShortAndFragmentAcks() {
        val parser = RhxAckParser()
        val shortEv = parser.feed(byteArrayOf(0xA5.toByte(), 0x00, 0x5A, 0x01, 0x02, 0x00, 0x00, 0x00))
        assertEquals(1, shortEv.size)
        assertTrue(shortEv[0] is RhxRxEvent.ShortAck)

        val fragEv = parser.feed(byteArrayOf(0xA5.toByte(), 0x00, 0xA5.toByte(), 0x01, 0xFF.toByte(), 0x00, 0x00, 0x00))
        assertEquals(1, fragEv.size)
        assertTrue(fragEv[0] is RhxRxEvent.FragmentAck)
    }

    @Test
    fun programBuilder_alignsWidthToMultipleOf8() {
        val frame = IntArray(10 * 2) { 0xFF0000 }
        val encoded = RhxProgramBuilder.encodeRgbFrameAligned8(frame, width = 10, height = 2)
        // Aligned width 16 * 2 rows * 3 bytes = 96 bytes
        assertEquals(96, encoded.size)
        assertEquals(0xFF.toByte(), encoded[0])
        assertEquals(0x00.toByte(), encoded[10 * 3])
    }

    private fun bytes(h: String) = h.trim().split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun brightness_usesF0toFFRange() {
        assertEquals("AA 55 AA 55 00 00 0A FF 04", hex(RhxProtocol.setBrightness(100)))
        assertEquals("AA 55 AA 55 00 00 0A F0 04", hex(RhxProtocol.setBrightness(1)))
    }

    @Test
    fun checkPwd_usesOpcode89A1_andPadsTo16() {
        val challenge = bytes("AA 55 AA 55 00 00 59 A0 08 00 11 22 33 44 55 66 77 04")
        val frame = RhxProtocol.buildCheckPwd("12345678", challenge)
        assertEquals(26, frame.size)
        assertEquals("AA 55 AA 55 00 00 89 A1 10", hex(frame.copyOfRange(0, 9)))
        assertEquals(0x04, frame.last().toInt())
    }

    @Test
    fun clean_is16BytesWithoutTerminator() {
        val prog = ByteArray(1234) { it.toByte() }
        assertEquals("AA 55 AA 55 00 00 78 E1 00 00 00 00 00 00 04 D2", hex(RhxProtocol.clean(prog)))
    }

    @Test
    fun fragment_lengthFieldIsChunkSize() {
        val f = RhxProtocol.packageDataFragment(byteArrayOf(1, 2, 3), offset = 0x100)
        assertEquals("00 00 01 00 00 00 00 03", hex(f.copyOfRange(8, 16)))
    }

    @Test
    fun parser_decodesRealControllerFrames() {
        val p = RhxAckParser()
        val mtu = p.feed(bytes("D8 18 05 A5 00 A5 00 AE 01 88 07 01 F4 01 F4 01 01 00 04")).single()
        assertEquals(RhxRxEvent.MtuNegotiated(500, true, true), mtu)
        val ch = p.feed(bytes("AA 55 AA 55 00 00 59 A0 08 00 11 22 33 44 55 66 77 04")).single()
        assertTrue(ch is RhxRxEvent.AuthChallenge)
        val ok = p.feed(bytes("AA 55 AA 55 00 00 59 A1 04")).single()
        assertEquals(RhxRxEvent.AuthResult(true, 0xA1), ok)
        val req = p.feed(bytes("AA 55 AA 55 81 DC 02 00 00 00 00 00 00 9C 00 00 00 04")).single()
        assertEquals(RhxRxEvent.FragmentRequest(0, 0x9C00), req)
        val reqLegacy = p.feed(bytes("A5 00 A5 00 81 DC 02 00 00 00 10 00 00 01 F4 04")).single()
        assertEquals(RhxRxEvent.FragmentRequest(16, 500), reqLegacy)
        assertEquals(RhxRxEvent.ShortAck, p.feed(bytes("88")).single())
        val fin = p.feed(bytes("A5 00 A5 00 81 DC 04 00 00 00 88 04")).single()
        assertEquals(RhxRxEvent.UploadFinished(true, 0x88), fin)
    }

    @Test
    fun encodeBitplanes_packsMsbFirstPerChannelAndBit() {
        val pixels = IntArray(8 * 2)
        // Pixel (0, 0) = pure red 0xFF0000 -> channel 1 (R in verified BRG order)
        pixels[0] = 0xFF0000
        // Pixel (7, 0) = pure green 0x00FF00 -> channel 2 (G in verified BRG order)
        pixels[7] = 0x00FF00
        val bp = RhxProgramBuilder.encodeBitplanes(pixels, width = 8, height = 2, colorCount = 2, grey = 0)
        assertEquals(3 * 1 * 2 * 1, bp.size)
        assertEquals(0x00.toByte(), bp[0]) // B row 0
        assertEquals(0x80.toByte(), bp[2]) // R row 0
        assertEquals(0x01.toByte(), bp[4]) // G row 0
    }

    @Test
    fun programBuilder_producesRealContainerWithChecksums() {
        val frame = IntArray(64 * 64) { if (it % 2 == 0) 0xFF0000 else 0x000000 }
        val payload = RhxProgramBuilder.buildProgramPayload(listOf(frame), width = 64, height = 64, delayMs = 120)
        assertEquals(0x00, payload[0].toInt() and 0xFF)             // mandatory lead byte
        assertEquals(0xFF, payload[1].toInt() and 0xFF)             // magic
        assertEquals("00 00 00 89", hex(payload.copyOfRange(2, 6))) // progTableOffset = 0x89
        assertEquals("00 40 00 40", hex(payload.copyOfRange(6, 10)))
        assertEquals("03 03 FC FC", hex(payload.copyOfRange(19, 23)))
        assertEquals("00 00 00 2D", hex(payload.copyOfRange(23, 27))) // scrWrite = 0x2D
        assertEquals("00 00 00 0C", hex(payload.copyOfRange(27, 31))) // tblSize = 0x0C
        // totalPlus1 matches exact payload size
        val totalPlus1 = ((payload[15].toInt() and 0xFF) shl 24) or
            ((payload[16].toInt() and 0xFF) shl 16) or
            ((payload[17].toInt() and 0xFF) shl 8) or
            (payload[18].toInt() and 0xFF)
        assertEquals(payload.size, totalPlus1)
        // Verify trailing 4-byte sum of payload[1 .. size-4]
        var expectedSum = 0
        for (i in 1 until payload.size - 4) expectedSum += payload[i].toInt() and 0xFF
        val actualSum = ((payload[payload.size - 4].toInt() and 0xFF) shl 24) or
            ((payload[payload.size - 3].toInt() and 0xFF) shl 16) or
            ((payload[payload.size - 2].toInt() and 0xFF) shl 8) or
            (payload[payload.size - 1].toInt() and 0xFF)
        assertEquals(expectedSum, actualSum)
        assertEquals(0x04, payload[payload.size - 5].toInt() and 0xFF)
        assertEquals(0x01, payload[0xC3].toInt() and 0xFF) // static showStyle = 0x01 (ImageProperty.qml)
        val scrollPayload = RhxProgramBuilder.buildProgramPayload(
            listOf(frame), width = 64, height = 64, delayMs = 400, scrollLeft = true
        )
        assertEquals(0x13, scrollPayload[0xC3].toInt() and 0xFF) // scroll left showStyle = 0x13
        assertEquals(20, scrollPayload[0xC4].toInt() and 0xFF)   // speed = 400 / 20
        val text = String(payload, Charsets.ISO_8859_1)
        assertTrue(text.contains("ProPhoneMsg-R)HPHMSG(X-"))
        assertEquals(16, RhxProtocol.clean(payload).size)
    }

    @Test
    fun nativeTimerPayload_encodesRectType5AndValidChecksum() {
        val target = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 24, 0, 8, 0)
        }
        val payload = RhxProgramBuilder.buildNativeTimerPayload(target, isCountdown = true, colorRgb = 0x00FF00)
        assertEquals(0x00, payload[0].toInt() and 0xFF)
        assertEquals(0xFF, payload[1].toInt() and 0xFF)
        assertEquals(0x05, payload[0xA5].toInt() and 0xFF) // rectType = 5
        assertEquals(0x01, payload[0xF3].toInt() and 0xFF) // always 0x01
        assertEquals(0x01, payload[0xFB].toInt() and 0xFF) // isCountdown = 1
        assertEquals(8, payload[0xF5].toInt() and 0xFF)    // minute = 8
        assertEquals(26, payload[0xFA].toInt() and 0xFF)   // year % 100 = 26
        val upPayload = RhxProgramBuilder.buildNativeTimerPayload(target, isCountdown = false, colorRgb = 0xFF0000)
        assertEquals(0x01, upPayload[0xF3].toInt() and 0xFF)
        assertEquals(0x00, upPayload[0xFB].toInt() and 0xFF) // Sequential (count UP) = 0
        val totalPlus1 = ((payload[15].toInt() and 0xFF) shl 24) or
            ((payload[16].toInt() and 0xFF) shl 16) or
            ((payload[17].toInt() and 0xFF) shl 8) or
            (payload[18].toInt() and 0xFF)
        assertEquals(payload.size, totalPlus1)
        var expectedSum = 0
        for (i in 1 until payload.size - 4) expectedSum += payload[i].toInt() and 0xFF
        val actualSum = ((payload[payload.size - 4].toInt() and 0xFF) shl 24) or
            ((payload[payload.size - 3].toInt() and 0xFF) shl 16) or
            ((payload[payload.size - 2].toInt() and 0xFF) shl 8) or
            (payload[payload.size - 1].toInt() and 0xFF)
        assertEquals(expectedSum, actualSum)

        // With optional label -> rectCount = 2 (no rectBg stripes)
        val label = IntArray(64 * 30) { 0xFF0000 }
        val twoRect = RhxProgramBuilder.buildNativeTimerPayload(
            target, isCountdown = true, colorRgb = 0x00FF00, bgFrame = label, labelOnTop = true
        )
        assertEquals(0x02, twoRect[0x8C].toInt() and 0xFF) // rectCount = 2
        assertEquals(0x05, twoRect[0xA5].toInt() and 0xFF) // rect0 = Timer
        var twoSum = 0
        for (i in 1 until twoRect.size - 4) twoSum += twoRect[i].toInt() and 0xFF
        val twoActual = ((twoRect[twoRect.size - 4].toInt() and 0xFF) shl 24) or
            ((twoRect[twoRect.size - 3].toInt() and 0xFF) shl 16) or
            ((twoRect[twoRect.size - 2].toInt() and 0xFF) shl 8) or
            (twoRect[twoRect.size - 1].toInt() and 0xFF)
        assertEquals(twoSum, twoActual)
    }
}
