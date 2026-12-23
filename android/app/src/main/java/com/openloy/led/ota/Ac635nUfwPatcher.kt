package com.openloy.led.ota

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * On-device AC635N (.ufw) patcher with Dual-Bank GF(2) CRC16 tail compensation.
 * Allows any user to customize the BLE advertising name before OTA flashing
 * while preserving the original Dual-Bank headers (0x00..0x40).
 */
object Ac635nUfwPatcher {
    private const val DEFAULT_KEY = 0xDB62
    private const val APP_AREA_FLASH_OFF = 0x2220
    private const val APP_AREA_SIZE = 0x2BD80
    private const val BLE_NAME_OFF = 0x2B8EA
    private const val BLE_NAME_SLOT_LEN = 32
    private const val BT_MARKER_OFF = 0x2B8CC
    private const val GIF0_OFF = 0x1FF1C
    private const val GIF0_CAP = 4138

    data class FirmwareBuildConfig(
        val bleName: String = "",
        val includeMacSuffix: Boolean = false,
        val bootBrightness: Int = 15,
        val customVersion: Boolean = true,
        val enableBatteryMod: Boolean = true,
        val enableMemTools: Boolean = true,
        val enableButtonSlots: Boolean = true,
        val bootLogoGif: ByteArray? = null
    )

    fun crc16(data: ByteArray, offset: Int = 0, len: Int = data.size - offset): Int {
        var crc = 0
        for (i in offset until offset + len) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF
                else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }

    private fun xorStream(data: ByteArray, offset: Int, len: Int, key: Int): ByteArray {
        val out = ByteArray(len)
        var rng = key and 0xFFFF
        for (i in 0 until len) {
            out[i] = ((data[offset + i].toInt() and 0xFF) xor (rng and 0xFF)).toByte()
            rng = ((rng shl 1) xor (if ((rng and 0x8000) != 0) 0x1021 else 0)) and 0xFFFF
        }
        return out
    }

    private fun encBlocks(data: ByteArray, offset: Int, len: Int, chipKey: Int, addr: Int): ByteArray {
        val start = addr - (addr % 32)
        val pad = addr % 32
        val buf = ByteArray(pad + len)
        System.arraycopy(data, offset, buf, pad, len)
        val out = ByteArray(buf.size)
        var o = 0
        while (o < buf.size) {
            val a = start + o
            val blkLen = minOf(32, buf.size - o)
            val enc = xorStream(buf, o, blkLen, chipKey xor ((a ushr 2) and 0xFFFF))
            System.arraycopy(enc, 0, out, o, blkLen)
            o += 32
        }
        return out.copyOfRange(pad, pad + len)
    }

    private fun compensateCrc16(buf: ByteArray, start: Int, end: Int, compOff: Int, targetCrc: Int) {
        buf[compOff] = 0
        buf[compOff + 1] = 0
        val base = crc16(buf, start, end - start)
        val diff = base xor targetCrc
        val cols = IntArray(16)
        for (b in 0 until 16) {
            val t = buf.copyOfRange(start, end)
            val idx = compOff - start + (b / 8)
            t[idx] = (t[idx].toInt() xor (1 shl (b % 8))).toByte()
            cols[b] = crc16(t) xor base
        }
        val pivots = sortedMapOf<Int, Pair<Int, Int>>()
        for (bit in 0 until 16) {
            var eq = 0
            for (b in 0 until 16) {
                if (((cols[b] ushr bit) and 1) != 0) eq = eq or (1 shl b)
            }
            var rhs = (diff ushr bit) and 1
            for ((p, pr) in pivots) {
                if (((eq ushr p) and 1) != 0) {
                    eq = eq xor pr.first
                    rhs = rhs xor pr.second
                }
            }
            val lsb = Integer.numberOfTrailingZeros(eq)
            if (lsb < 16) pivots[lsb] = eq to rhs
        }
        var sol = 0
        for (p in pivots.keys.reversed()) {
            val (eq, rhs) = pivots[p]!!
            val masked = (eq xor (1 shl p)) and sol
            val parity = Integer.bitCount(masked) and 1
            if ((rhs xor parity) != 0) {
                sol = sol or (1 shl p)
            }
        }
        buf[compOff] = (sol and 0xFF).toByte()
        buf[compOff + 1] = ((sol ushr 8) and 0xFF).toByte()
    }

    /**
     * Patches the BLE name inside `flash.bin` -> `app_area` and preserves Dual-Bank CRCs.
     * Returns `ufwBytes` unchanged if `newName` is blank.
     */
    fun patchBleName(ufwBytes: ByteArray, newName: String): ByteArray {
        val clean = newName.trim()
        if (clean.isEmpty()) return ufwBytes
        return buildCustomUfw(ufwBytes, FirmwareBuildConfig(bleName = clean))
    }

    /**
     * Builds a customized AC635N .ufw on-device from the base custom package according to
     * user-selected features and preserves Dual-Bank CRCs via GF(2) tail compensation.
     */
    fun buildCustomUfw(ufwBytes: ByteArray, config: FirmwareBuildConfig): ByteArray {
        val cleanName = config.bleName.trim().filter { it.code in 0x20..0x7E }.take(20)

        val hdr = xorStream(ufwBytes, 0, 64, 0xFFFF)
        val count = ByteBuffer.wrap(hdr, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int and 0xFFFF

        var flashIdx = -1
        var flashOff = 0
        var flashLen = 0
        var flashEntRaw = ByteArray(0)
        for (i in 0 until count) {
            val entOff = 0x40 + i * 0x50
            val ent = xorStream(ufwBytes, entOff, 0x50, 0xFFFF)
            val name = ent.copyOfRange(0x40, 0x50).takeWhile { it != 0.toByte() }.toByteArray()
                .toString(StandardCharsets.US_ASCII)
            if (name == "flash.bin") {
                val bb = ByteBuffer.wrap(ent).order(ByteOrder.LITTLE_ENDIAN)
                flashIdx = i
                flashOff = bb.getInt(8)
                flashLen = bb.getInt(12)
                flashEntRaw = ent
                break
            }
        }
        require(flashIdx >= 0 && flashOff + flashLen <= ufwBytes.size) { "flash.bin no encontrado en .ufw" }

        val origApp = encBlocks(ufwBytes, flashOff + APP_AREA_FLASH_OFF, APP_AREA_SIZE, DEFAULT_KEY, 0)
        val marker = origApp.copyOfRange(BT_MARKER_OFF, BT_MARKER_OFF + 10).toString(StandardCharsets.US_ASCII)
        require(marker == "JL_BT(BLE)") { "Estructura BLE no compatible con AC635N TR2403R005" }

        val appBuf = origApp.copyOf()

        // 1. BLE name & MAC suffix behavior
        if (cleanName.isNotEmpty()) {
            val nameBytes = cleanName.toByteArray(StandardCharsets.US_ASCII)
            for (i in 0 until BLE_NAME_SLOT_LEN) {
                appBuf[BLE_NAME_OFF + i] = if (i < nameBytes.size) nameBytes[i] else 0
            }
        }
        if (config.includeMacSuffix) {
            appBuf[0x15C18] = 0x21.toByte(); appBuf[0x15C19] = 0x40.toByte()
            appBuf[0x1A7D0] = 0x00.toByte(); appBuf[0x1A7D1] = 0xFC.toByte()
            appBuf[0x1A7D2] = 0x8A.toByte(); appBuf[0x1A7D3] = 0x3A.toByte()
        } else {
            appBuf[0x15C18] = 0x24.toByte(); appBuf[0x15C19] = 0x80.toByte()
            appBuf[0x1A7D0] = 0xC0.toByte(); appBuf[0x1A7D1] = 0xEA.toByte()
            appBuf[0x1A7D2] = 0x8A.toByte(); appBuf[0x1A7D3] = 0x00.toByte()
        }

        // 2. Boot brightness (2-byte immediate for any 1..100%)
        val bVal = config.bootBrightness.coerceIn(1, 100)
        appBuf[0x16D0C] = (0x41 + ((bVal / 32) * 8)).toByte()
        appBuf[0x16D0D] = (0x20 + (bVal % 32)).toByte()

        // 3. Reported version (v20.26 custom vs v17.06 stock)
        if (config.customVersion) {
            appBuf[0x1768A] = 0x40.toByte(); appBuf[0x1768B] = 0x34.toByte()
            appBuf[0x17690] = 0x40.toByte(); appBuf[0x17691] = 0x3A.toByte()
            appBuf[0x17696] = 0x40.toByte(); appBuf[0x17697] = 0x22.toByte()
            appBuf[0x1769C] = 0x40.toByte(); appBuf[0x1769D] = 0x20.toByte()
        } else {
            appBuf[0x1768A] = 0x40.toByte(); appBuf[0x1768B] = 0x31.toByte()
            appBuf[0x17690] = 0x40.toByte(); appBuf[0x17691] = 0x26.toByte()
            appBuf[0x17696] = 0x40.toByte(); appBuf[0x17697] = 0x21.toByte()
            appBuf[0x1769C] = 0x40.toByte(); appBuf[0x1769D] = 0x2A.toByte()
        }

        // 4. Individual BLE mods (0x82F0 battery, 0x80F0/0x81F0 memory tools)
        if (!config.enableBatteryMod && !config.enableMemTools) {
            val orig17432 = byteArrayOf(
                0xC1.toByte(), 0xFF.toByte(), 0x04, 0xF0.toByte(), 0x00, 0x00, 0x40, 0xFF.toByte(), 0x00,
                0x21, 0xDA.toByte(), 0x01, 0xC1.toByte(), 0x21, 0x81.toByte(), 0xE8.toByte(), 0x43, 0x21
            )
            System.arraycopy(orig17432, 0, appBuf, 0x17432, orig17432.size)
        } else {
            // Disable individual opcodes inside hook (0x25120..0x25580) by replacing cmd16 -> 0xFFFF
            for (o in 0x25120 until 0x25580) {
                if (!config.enableMemTools && appBuf[o] == 0xF0.toByte() &&
                    (appBuf[o + 1] == 0x80.toByte() || appBuf[o + 1] == 0x81.toByte())
                ) {
                    appBuf[o] = 0xFF.toByte(); appBuf[o + 1] = 0xFF.toByte()
                }
                if (!config.enableBatteryMod && appBuf[o] == 0xF0.toByte() && appBuf[o + 1] == 0x82.toByte()) {
                    appBuf[o] = 0xFF.toByte(); appBuf[o + 1] = 0xFF.toByte()
                }
            }
        }

        // 5. Optional physical button multi-slot toggle
        if (!config.enableButtonSlots) {
            val orig1ac7a = byteArrayOf(
                0x68, 0x49, 0x00, 0x42, 0x40, 0x20, 0x04, 0x81.toByte(), 0x40,
                0x21, 0xE8.toByte(), 0x49, 0x40, 0x20, 0xBF.toByte(), 0xEA.toByte(), 0x8E.toByte(), 0xB6.toByte()
            )
            System.arraycopy(orig1ac7a, 0, appBuf, 0x1AC7A, orig1ac7a.size)
        }

        // 6. Optional boot logo GIF[0]
        val gif = config.bootLogoGif
        if (gif != null) {
            require(gif.size <= GIF0_CAP && gif.copyOfRange(0, 6).contentEquals("GIF89a".toByteArray())) {
                "El logo debe ser GIF89a (máximo $GIF0_CAP bytes)"
            }
            System.arraycopy(gif, 0, appBuf, GIF0_OFF, gif.size)
            for (i in (GIF0_OFF + gif.size) until (GIF0_OFF + GIF0_CAP)) {
                appBuf[i] = 0xFF.toByte()
            }
        }

        val headBb = ByteBuffer.wrap(origApp).order(ByteOrder.LITTLE_ENDIAN)
        val origAppDcrc = headBb.getShort(32 + 2).toInt() and 0xFFFF
        val appOff = headBb.getInt(32 + 4)
        val appLen = headBb.getInt(32 + 8)
        val compOff = appOff + appLen - 4

        require(compOff >= appOff && compOff + 1 < appOff + appLen) {
            "Offset de compensación CRC16 fuera de rango en app.bin"
        }
        compensateCrc16(appBuf, appOff, appOff + appLen, compOff, origAppDcrc)

        val out = ufwBytes.copyOf()
        val flashBuf = out.copyOfRange(flashOff, flashOff + flashLen)
        val encApp = encBlocks(appBuf, 0, APP_AREA_SIZE, DEFAULT_KEY, 0)
        System.arraycopy(encApp, 0, flashBuf, APP_AREA_FLASH_OFF, APP_AREA_SIZE)
        System.arraycopy(flashBuf, 0, out, flashOff, flashLen)

        val newFlashCrc = crc16(flashBuf)
        ByteBuffer.wrap(flashEntRaw).order(ByteOrder.LITTLE_ENDIAN).putShort(4, newFlashCrc.toShort())
        val encEnt = xorStream(flashEntRaw, 0, 0x50, 0xFFFF)
        System.arraycopy(encEnt, 0, out, 0x40 + flashIdx * 0x50, 0x50)

        val newLcrc = crc16(out, 0x40, count * 0x50)
        ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN).putShort(2, newLcrc.toShort())
        val newHcrc = crc16(hdr, 2, 62)
        ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN).putShort(0, newHcrc.toShort())
        System.arraycopy(xorStream(hdr, 0, 64, 0xFFFF), 0, out, 0, 64)
        return out
    }
}
