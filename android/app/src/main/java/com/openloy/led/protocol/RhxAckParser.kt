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
}
