package com.openloy.led.protocol

import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Constructores de tramas RHXPlus (`com.rhxled.led_cp`), compresión RLE y fragmentación.
 *
 * Estructura base (Big-Endian vía RHXPublicTools::insertVal):
 *   [AA 55 AA 55] [00 00] [CMD] [PAYLOAD...] [04]
 */
object RhxProtocol {

    const val TCP_PORT = 25622
    const val DEFAULT_AP_IP = "192.168.4.1"
    const val ESCAPE_BYTE: Byte = 0xA5.toByte()

    private fun ByteArrayOutputStream.writeBe(value: Int, byteCount: Int) {
        for (shift in (byteCount - 1) * 8 downTo 0 step 8) {
            write((value ushr shift) and 0xFF)
        }
    }

    private fun header(b4: Int = 0x00, b5: Int = 0x00): ByteArrayOutputStream =
        ByteArrayOutputStream().apply {
            write(0xAA)
            write(0x55)
            write(0xAA)
            write(0x55)
            write(b4 and 0xFF)
            write(b5 and 0xFF)
        }

    /** `AA 55 AA 55 00 00 AE 01 <chunkSize:u16_BE> <chunkSize:u16_BE>` (sin terminador 0x04). */
    fun mtuHandshake(chunkSize: Int): ByteArray {
        val safe = chunkSize.coerceIn(20, 500)
        return header().apply {
            write(0xAE)
            write(0x01)
            writeBe(safe, 2)
            writeBe(safe, 2)
        }.toByteArray()
    }

    /** `AA 55 AA 55 02 24 <localPort:u16_BE> 02 00 04` */
    fun udpSearch(localPort: Int): ByteArray = header(0x02, 0x24).apply {
        writeBe(localPort and 0xFFFF, 2)
        write(0x02)
        write(0x00)
        write(0x04)
    }.toByteArray()

    /** `RHXCommand::powerOn` (cmd_powerOn(false)): `0D` + 9×FF. */
    fun powerOn(): ByteArray = header().apply {
        write(0x0D)
        repeat(9) { write(0xFF) }
        write(0x04)
    }.toByteArray()

    /** `RHXCommand::powerOff` (cmd_powerDown(false)). */
    fun powerOff(): ByteArray = header().apply {
        write(0x0D)
        repeat(4) { write(0x00) }
        repeat(4) { write(0xFF) }
        write(0x00)
        write(0x04)
    }.toByteArray()

    /** `powerOnImmediately` / `powerOffImmediately`. */
    fun powerOnImmediately(): ByteArray = header().apply { write(0x08); write(0x04) }.toByteArray()
    fun powerOffImmediately(): ByteArray = header().apply { write(0x09); write(0x04) }.toByteArray()

    /** Nivel 1..16 → byte `0xEF + nivel` (`cmd_setBright(0xFF - index)`). */
    fun setBrightness(percent: Int): ByteArray {
        val level = ((percent.coerceIn(1, 100) * 16 + 50) / 100).coerceIn(1, 16)
        return header().apply {
            write(0x0A)
            write(0xEF + level)
            write(0x04)
        }.toByteArray()
    }

    fun syncTime(cal: Calendar = Calendar.getInstance()): ByteArray {
        val sec = cal.get(Calendar.SECOND)
        val min = cal.get(Calendar.MINUTE)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = cal.get(Calendar.MONTH) + 1
        val dow = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 0
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            else -> 6
        }
        val year = cal.get(Calendar.YEAR) % 100
        return header().apply {
            write(0x07)
            write(sec)
            write(min)
            write(hour)
            write(day)
            write(month)
            write(dow)
            write(year)
            write(0x04)
        }.toByteArray()
    }

    fun readSetting(): ByteArray = header().apply {
        write(0x82)
        write(0x04)
    }.toByteArray()

    fun readVersion(): ByteArray = header().apply {
        write(0x83)
        write(0x04)
    }.toByteArray()

    fun readSupportedFunctions(): ByteArray = header().apply {
        write(0xAC)
        write(0x05)
        repeat(6) { write(0x00) }
        write(0x04)
        write(0x00)
        write(0x04)
    }.toByteArray()

    fun ask(): ByteArray = header().apply {
        write(0xFF)
        write(0x04)
    }.toByteArray()

    fun intoSafeMode(): ByteArray = header().apply {
        write(0x0E)
        write(0x01)
        write(0x04)
    }.toByteArray()

    /** Contraseña de fábrica de los controladores RHX (`LEDManager::loadAllPassword`). */
    const val DEFAULT_PASSWORD = "12345678"

    /**
     * `RHXCommand::checkPwd`: descifra el reto `AA 55 AA 55 00 00 59 A0 08 <8B> 04`,
     * toma 4 bytes `CA n n n`, añade `<len><pwd>`, rellena a 8 y cifra → `89 A1`.
     */
    fun buildCheckPwd(password: String, challengeFrame: ByteArray): ByteArray {
        val pwd = password.toByteArray(Charsets.UTF_8)
        val nonce = if (challengeFrame.size >= 18) {
            RhxCrypto.decrypt(challengeFrame.copyOfRange(9, 17)).copyOfRange(0, 4)
        } else {
            ByteArray(4)
        }
        val inner = ByteArrayOutputStream().apply {
            write(nonce)
            write(pwd.size and 0xFF)
            write(pwd)
        }.toByteArray()
        val cipher = RhxCrypto.encrypt(inner)
        return header().apply {
            write(0x89)
            write(0xA1)
            write(cipher.size and 0xFF)
            write(cipher)
            write(0x04)
        }.toByteArray()
    }

    /**
     * `RHXCommand::clean(generatedData)`: inicia la carga. 16 bytes, SIN `0x04` final.
     * Incluye los bytes 15..18 del programa generado.
     */
    fun clean(program: ByteArray): ByteArray = header().apply {
        write(0x78)
        write(0xE1)
        repeat(4) { write(0x00) }
        for (i in 15..18) write(if (i < program.size) program[i].toInt() and 0xFF else 0)
    }.toByteArray()

    private fun buildWifiConfigFrame(subCmd: Int, value: String): ByteArray {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val inner = ByteArrayOutputStream().apply {
            write(0xCA)
            write(bytes.size and 0xFF)
            write(bytes)
        }.toByteArray()
        val cipher = RhxCrypto.encrypt(inner)
        return header().apply {
            write(0x89)
            write(subCmd and 0xFF)
            write(cipher.size and 0xFF)
            write(cipher)
            write(0x04)
        }.toByteArray()
    }

    fun changeWiFiName(ssid: String): ByteArray = buildWifiConfigFrame(0x80, ssid.trim())

    fun setWiFiAccessPwd(pwd: String): ByteArray = buildWifiConfigFrame(0xC0, pwd)

    /**
     * Compresión RLE exacta de `GenerateData::zipData` (0x43f4164):
     * - Si el byte es 0xA5 → emite `A5 00`.
     * - Si un byte != 0xA5 se repite >= 4 veces (máx 254) → emite `B A5 (count - 1)`.
     */
    fun zipData(raw: ByteArray): ByteArray {
        if (raw.size < 4) return raw.copyOf()
        val out = ByteArrayOutputStream(raw.size)
        var i = 0
        while (i < raw.size) {
            val b = raw[i]
            if (b == ESCAPE_BYTE) {
                out.write(0xA5)
                out.write(0x00)
                i++
                continue
            }
            var run = 1
            while (i + run < raw.size && run < 254 && raw[i + run] == b) {
                run++
            }
            if (run >= 4) {
                out.write(b.toInt() and 0xFF)
                out.write(0xA5)
                out.write((run - 1) and 0xFF)
            } else {
                repeat(run) { out.write(b.toInt() and 0xFF) }
            }
            i += run
        }
        return out.toByteArray()
    }

    /** CRC-16/MODBUS (init=0xFFFF, poly=0xA001 reflejado) de `GenerateData::crc16` (0x440268c). */
    fun crc16Modbus(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xA001 else crc ushr 1
            }
        }
        return crc and 0xFFFF
    }

    /**
     * `RHXCommand::packageDataFragment`:
     * `AA 55 AA 55 00 00 DC 02 <offset:u32> <length:u32> 00 00 <chunk> <sum:u32> 00 00 04`
     */
    fun packageDataFragment(chunk: ByteArray, offset: Int, length: Int = chunk.size): ByteArray {
        var sum = 0L
        for (b in chunk) sum += (b.toInt() and 0xFF)
        return header().apply {
            write(0xDC)
            write(0x02)
            writeBe(offset, 4)
            writeBe(length, 4)
            writeBe(0, 2)
            write(chunk)
            writeBe(sum.toInt(), 4)
            writeBe(0, 2)
            write(0x04)
        }.toByteArray()
    }

    fun completeConfirm(): ByteArray = header().apply {
        write(0xDC)
        write(0x04)
        writeBe(0, 2)
        write(0x04)
    }.toByteArray()

    /** Fragmentación empujada (solo Wi-Fi heredado). */
    fun fragmentPayload(payload: ByteArray, maxFragmentDataBytes: Int = 1024): List<ByteArray> {
        val step = maxFragmentDataBytes.coerceAtLeast(16)
        val out = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < payload.size) {
            val end = (offset + step).coerceAtMost(payload.size)
            out.add(packageDataFragment(payload.copyOfRange(offset, end), offset))
            offset = end
        }
        out.add(completeConfirm())
        return out
    }
}
