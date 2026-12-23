package com.openloy.led.ota

import com.openloy.led.store.FirmwareStoreRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JlOtaAndFirmwareStoreTest {

    @Test
    fun `JlAuth challenge reply and proves roundtrip`() {
        val rand = ByteArray(16) { it.toByte() }
        val challenge = byteArrayOf(0) + rand
        val ans = JlAuth.answer(rand)
        val reply = byteArrayOf(1) + ans
        assertTrue(JlAuth.proves(challenge, reply))
        assertFalse(JlAuth.proves(challenge, ByteArray(17)))
    }

    @Test
    fun `RcspPacket command and Reader roundtrip`() {
        val pkt = RcspPacket.command(0xE1, 7, byteArrayOf(0x01, 0x02))
        val reader = RcspPacket.Reader()
        val parsed = reader.feed(pkt.copyOfRange(0, 4)) + reader.feed(pkt.copyOfRange(4, pkt.size))
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].isCommand)
        assertEquals(0xE1, parsed[0].op)
        assertEquals(7, parsed[0].sn)
        assertEquals(listOf<Byte>(0x01, 0x02), parsed[0].data.toList())
    }

    @Test
    fun `FirmwareStoreRepository sha256Hex and verifyUfwBytes`() {
        val data = ByteArray(1024) { (it and 0xFF).toByte() }
        val sha = FirmwareStoreRepository.sha256Hex(data)
        assertEquals(64, sha.length)
        assertTrue(FirmwareStoreRepository.verifyUfwBytes(data, sha))
        assertFalse(FirmwareStoreRepository.verifyUfwBytes(data, "0".repeat(64)))
        assertFalse(FirmwareStoreRepository.verifyUfwBytes(ByteArray(100), null))
    }

    @Test
    fun `Ac635nUfwPatcher buildCustomUfw works on real custom ufw`() {
        val ufwFile = java.io.File("../../store/firmware/packages/TR2403R005_17_06_000110_custom.ufw")
        assertTrue(ufwFile.absolutePath, ufwFile.exists())
        val raw = ufwFile.readBytes()
        val patched = Ac635nUfwPatcher.buildCustomUfw(
            raw,
            Ac635nUfwPatcher.FirmwareBuildConfig(
                bleName = "OrfanikCap",
                includeMacSuffix = false,
                bootBrightness = 15,
                customVersion = true,
                enableBatteryMod = true,
                enableMemTools = true,
                enableButtonSlots = true
            )
        )
        assertEquals(raw.size, patched.size)
    }
}
