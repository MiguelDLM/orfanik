package com.openloy.led.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoyProtocolTest {

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test
    fun getDevInfoAll_matchesDocumentedExample() {
        val protocol = LoyProtocol(initialSno = 1)
        val frame = protocol.getDevInfoAll(sno = 1)
        assertEquals(
            "AA 55 FF FF 0E 00 01 00 C1 03 0A 00 1B 00 04 00 06 00 FF 03",
            hex(frame)
        )
    }

    @Test
    fun setGameEnterAndOpt_encodeExpectedBytes() {
        val protocol = LoyProtocol(initialSno = 1)
        val enterTetris = protocol.setGameEnter(GameId.TETRIS.id)
        assertEquals(0x30, enterTetris[10].toInt() and 0xFF) // Tag 48
        assertEquals(0x01, enterTetris[11].toInt() and 0xFF) // Len 1
        assertEquals(0x80, enterTetris[12].toInt() and 0xFF) // 0 + 128

        val startOpt = protocol.setGameOpt(GameOpt.START, expectAck = false)
        assertEquals(0x81, startOpt[8].toInt() and 0xFF) // flags without ACK bit
        assertEquals(115, startOpt[12].toInt() and 0xFF) // 's'
    }

    @Test
    fun setRtDrawBitmap_packsMsbFirst() {
        val protocol = LoyProtocol(initialSno = 1)
        // 4x1 row: [1, 0, 1, 0] -> 0b1010_0000 = 0xA0
        val pixels = booleanArrayOf(true, false, true, false)
        val frame = protocol.setRtDrawBitmap(0x00FF00, 0, 0, 3, 0, pixels, expectAck = false)
        assertEquals(50, frame[10].toInt() and 0xFF) // Tag 50 (rt_draw)
        assertEquals(13, frame[11].toInt() and 0xFF) // Len 13 (12 header + 1 bitmap byte)
        assertEquals(0xA0, frame[24].toInt() and 0xFF)
    }

    @Test
    fun ackParser_reassemblesSplitGameScoreNotification() {
        val protocol = LoyProtocol(initialSno = 7)
        val payload = byteArrayOf(
            10, 5, (128 + 1).toByte(), // gameId = 1 (Snake)
            0x2A, 0x00, 0x00, 0x00     // score = 42 (u32 LE)
        )
        val fullFrame = protocol.buildFrame(payload, opcode = LoyOpcodes.UPLOAD, sno = 7, expectAck = false)
        val part1 = fullFrame.copyOfRange(0, 6)
        val part2 = fullFrame.copyOfRange(6, fullFrame.size)

        val parser = LoyAckParser()
        assertTrue(parser.feed(part1).isEmpty())
        val events = parser.feed(part2)
        assertEquals(1, events.size)
        val upload = events[0] as LoyRxEvent.GameScoreUpload
        assertEquals(1, upload.score.gameId)
        assertEquals(42L, upload.score.score)
    }

    @Test
    fun ackParser_decodesDevInfoAndParamDev() {
        val protocol = LoyProtocol(initialSno = 1)
        val infoBytes = "ID123,V1,02,LOY-B3,0".toByteArray(Charsets.US_ASCII)
        val paramBytes = ByteArray(16).apply {
            this[0] = 0
            LoyProtocol.writeU16LE(this, 1, 32)
            LoyProtocol.writeU16LE(this, 3, 32)
            this[7] = 1
            this[8] = 1
        }
        val payload = protocol.encodeTlv(LoyTags.DEV_INFO, infoBytes) +
            protocol.encodeTlv(LoyTags.PARAM_DEV, paramBytes)
        val frame = protocol.buildFrame(payload, opcode = LoyOpcodes.ACK_GET, sno = 1)

        val events = LoyAckParser().feed(frame)
        assertEquals(2, events.size)
        val devInfo = (events[0] as LoyRxEvent.DeviceInfoAck).info
        assertEquals("LOY-B3", devInfo.model)
        assertEquals("V1_02", devInfo.version)
        val param = (events[1] as LoyRxEvent.ParamDevAck).param
        assertEquals(32, param.width)
        assertEquals(32, param.height)
    }

    @Test
    fun setRotate_mapsDegreesToQuarterTurns() {
        val protocol = LoyProtocol(initialSno = 1)
        val f90 = protocol.setRotate(90)
        val f270 = protocol.setRotate(270)
        assertEquals(1, f90[12].toInt() and 0xFF)
        assertEquals(3, f270[12].toInt() and 0xFF)
        assertArrayEquals(
            byteArrayOf(47, 1, 1),
            f90.copyOfRange(10, 13)
        )
    }
}
