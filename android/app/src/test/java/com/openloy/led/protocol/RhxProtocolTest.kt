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
        assertEquals("AA 55 AA 55 00 00 0D FF FF FF FF FF FF FF FF FF 04", hex(RhxProtocol.powerOn()))
        assertEquals("AA 55 AA 55 00 00 0D 00 00 00 00 FF FF FF FF 00 04", hex(RhxProtocol.powerOff()))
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
        val prog = ByteArray(40) { it.toByte() }
        assertEquals("AA 55 AA 55 00 00 78 E1 00 00 00 00 0F 10 11 12", hex(RhxProtocol.clean(prog)))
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
        val req = p.feed(bytes("A5 00 A5 00 81 DC 02 00 00 00 10 00 00 01 F4 04")).single()
        assertEquals(RhxRxEvent.FragmentRequest(16, 500), req)
        val fin = p.feed(bytes("A5 00 A5 00 81 DC 04 00 00 00 88 04")).single()
        assertEquals(RhxRxEvent.UploadFinished(true, 0x88), fin)
    }
}
