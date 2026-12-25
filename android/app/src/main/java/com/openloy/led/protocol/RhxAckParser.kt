package com.openloy.led.protocol

import java.io.ByteArrayOutputStream

sealed class RhxRxEvent {
    object ShortAck : RhxRxEvent()
    object FragmentAck : RhxRxEvent()
    data class StatusPacket(
        val raw: ByteArray,
        val detectedWidth: Int? = null,
        val detectedHeight: Int? = null
    ) : RhxRxEvent()
    data class RawReply(val raw: ByteArray) : RhxRxEvent()
    /** `AA 55 AA 55 00 00 59 A0 08 <8B> 04`: el controlador exige contraseña. */
    data class AuthChallenge(val frame: ByteArray) : RhxRxEvent()
    /** `59 A1`/`59 A2` = autenticado; otro código = rechazo. */
    data class AuthResult(val ok: Boolean, val code: Int) : RhxRxEvent()
    data class MtuNegotiated(val chunkSize: Int, val cmdWriteWithResp: Boolean, val dataWriteWithResp: Boolean) : RhxRxEvent()
    data class FragmentRequest(val offset: Int, val length: Int) : RhxRxEvent()
    data class UploadProgress(val current: Int, val total: Int) : RhxRxEvent()
    data class UploadFinished(val success: Boolean, val status: Int) : RhxRxEvent()
}

/**
 * Reensamblador de notificaciones BLE/TCP de RHXPlus (`LEDManager::processAsynData`, 0x44abee8).
 */
class RhxAckParser {

    private val buffer = ByteArrayOutputStream()

    fun reset() {
        buffer.reset()
    }

    fun feed(bytes: ByteArray): List<RhxRxEvent> {
        if (bytes.isEmpty()) return emptyList()
        val events = mutableListOf<RhxRxEvent>()
        buffer.write(bytes)
        val data = buffer.toByteArray()

        parseTyped(data)?.let { (ev, consumedAll) ->
            if (consumedAll) buffer.reset()
            events.add(ev)
            return events
        }

        // Frame de 8 bytes: A5 00 5A ... (ShortAck) o A5 00 A5 xx FF 00 00 00 (FragmentAck)
        if (data.size == 8 && (data[0].toInt() and 0xFF) == 0xA5 && (data[1].toInt() and 0xFF) == 0x00) {
            val b2 = data[2].toInt() and 0xFF
            if (b2 == 0xA5 &&
                (data[4].toInt() and 0xFF) == 0xFF &&
                data[5].toInt() == 0 && data[6].toInt() == 0 && data[7].toInt() == 0
            ) {
                buffer.reset()
                events.add(RhxRxEvent.FragmentAck)
                return events
            }
            if (b2 == 0x5A) {
                val zeroTail = (5..7).count { data[it].toInt() == 0 }
                if (zeroTail == 3) {
                    buffer.reset()
                    events.add(RhxRxEvent.ShortAck)
                    return events
                }
            }
        }

        // Respuesta completa terminada en A5 00 A5 00 AC xx 88 xx
        if (data.size >= 9) {
            val n = data.size
            val matchesFullTail =
                (data[n - 8].toInt() and 0xFF) == 0xA5 &&
                    (data[n - 7].toInt() and 0xFF) == 0x00 &&
                    (data[n - 6].toInt() and 0xFF) == 0xA5 &&
                    (data[n - 5].toInt() and 0xFF) == 0x00 &&
                    (data[n - 4].toInt() and 0xFF) == 0xAC &&
                    (data[n - 2].toInt() and 0xFF) == 0x88
            if (matchesFullTail) {
                buffer.reset()
                events.add(RhxRxEvent.StatusPacket(raw = data))
                return events
            }
        }

        // Trama de estado/versión: ?? ?? AA 55 00 00 59 ...
        if (data.size >= 7 &&
            (data[2].toInt() and 0xFF) == 0xAA &&
            (data[3].toInt() and 0xFF) == 0x55 &&
            (data[4].toInt() and 0xFF) == 0x00 &&
            (data[5].toInt() and 0xFF) == 0x00 &&
            (data[6].toInt() and 0xFF) == 0x59
        ) {
            buffer.reset()
            events.add(RhxRxEvent.StatusPacket(raw = data))
            return events
        }

        // Evita acumulación indefinida en respuestas cortas no reconocidas (ej. ACK directo en TCP/BLE)
        if (data.size >= 18 || (data.size in 4..17 && data.last() == 0x04.toByte())) {
            buffer.reset()
            events.add(RhxRxEvent.RawReply(raw = data))
        }

        return events
    }

    private fun u(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
    private fun u32(d: ByteArray, i: Int): Int =
        (u(d, i) shl 24) or (u(d, i + 1) shl 16) or (u(d, i + 2) shl 8) or u(d, i + 3)

    private fun indexOf(d: ByteArray, sig: IntArray): Int {
        outer@ for (i in 0..d.size - sig.size) {
            for (j in sig.indices) if (u(d, i + j) != sig[j]) continue@outer
            return i
        }
        return -1
    }

    /** Tramas tipadas del controlador (con o sin prefijo de 3 bytes de modelo/versión). */
    private fun parseTyped(d: ByteArray): Pair<RhxRxEvent, Boolean>? {
        if (d.size == 1 && u(d, 0) == 0x88) {
            return RhxRxEvent.ShortAck to true
        }
        val a = indexOf(d, intArrayOf(0xAA, 0x55, 0xAA, 0x55, 0x00, 0x00, 0x59))
        if (a >= 0 && d.size >= a + 8) {
            val code = u(d, a + 7)
            if (code == 0xA0) {
                if (d.size >= a + 18) return RhxRxEvent.AuthChallenge(d.copyOfRange(a, a + 18)) to true
                return null
            }
            if (code in 0xA1..0xA9) {
                return RhxRxEvent.AuthResult(code == 0xA1 || code == 0xA2, code) to true
            }
        }
        // Solicitudes/estados de carga `81 DC xx`: en hardware real vienen con `AA 55 AA 55` (0x44aed60)
        val dcBase = indexOf(d, intArrayOf(0xAA, 0x55, 0xAA, 0x55, 0x81, 0xDC))
            .takeIf { it >= 0 }
            ?: indexOf(d, intArrayOf(0xA5, 0x00, 0xA5, 0x00, 0x81, 0xDC))
        if (dcBase >= 0 && d.size >= dcBase + 7) {
            when (u(d, dcBase + 6)) {
                0x02 -> if (d.size >= dcBase + 15) {
                    return RhxRxEvent.FragmentRequest(u32(d, dcBase + 7), u32(d, dcBase + 11)) to true
                }
                0x03 -> if (d.size >= dcBase + 19) {
                    return RhxRxEvent.UploadProgress(u32(d, dcBase + 15), u32(d, dcBase + 11)) to true
                }
                0x04 -> if (d.size >= dcBase + 11) {
                    return RhxRxEvent.UploadFinished(u(d, dcBase + 10) == 0x88, u(d, dcBase + 10)) to true
                }
            }
        }
        val s = indexOf(d, intArrayOf(0xA5, 0x00, 0xA5, 0x00))
        if (s < 0 || d.size < s + 7) return null
        val op = (u(d, s + 4) shl 8) or u(d, s + 5)
        if (op == 0xAE01 && d.size >= s + 14) {
            return RhxRxEvent.MtuNegotiated(
                chunkSize = (u(d, s + 8) shl 8) or u(d, s + 9),
                cmdWriteWithResp = u(d, s + 12) == 1,
                dataWriteWithResp = u(d, s + 13) == 1
            ) to true
        }
        return null
    }
}
