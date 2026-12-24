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
        val frag = RhxProtocol.packageDataFragment(byteArrayOf(1, 2, 3), offset = 0, total = 3)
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
}
