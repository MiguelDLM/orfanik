package com.openloy.led.protocol

/**
 * Streaming RX reassembler and parser for notifications received on FFF1.
 */
class LoyAckParser {

    private var residual: ByteArray = ByteArray(0)

    fun reset() {
        residual = ByteArray(0)
    }

    fun feed(chunk: ByteArray): List<LoyRxEvent> {
        if (chunk.isEmpty()) return emptyList()

        // Ignore raw AT responses as the original app does.
        if (residual.isEmpty() && chunk.size >= 2 && chunk[0] == 'A'.code.toByte() && chunk[1] == 'T'.code.toByte()) {
            return emptyList()
        }

        val data = if (residual.isNotEmpty() && residual.size < 256) {
            residual + chunk
        } else {
            chunk
        }

        val events = mutableListOf<LoyRxEvent>()
        var offset = 0

        while (offset < data.size) {
            val headerPos = findHeader(data, offset)
            if (headerPos < 0) {
                residual = if (data.last() == 0xAA.toByte()) byteArrayOf(0xAA.toByte()) else ByteArray(0)
                break
            }

            if (data.size - headerPos < 10) {
                residual = data.copyOfRange(headerPos, data.size)
                break
            }

            val pktLen = LoyProtocol.readU16LE(data, headerPos + 4) + 6
            if (pktLen < 10 || pktLen > 4096) {
                offset = headerPos + 2
                continue
            }

            if (headerPos + pktLen > data.size) {
                residual = data.copyOfRange(headerPos, data.size)
                break
            }

            val frame = data.copyOfRange(headerPos, headerPos + pktLen)
            val hasCrc = (frame[8].toInt() and 0x80) != 0
            if (hasCrc) {
                val expected = LoyProtocol.readU16LE(frame, pktLen - 2)
                val actual = LoyProtocol.computeChecksum(frame, pktLen - 2)
                if (expected != actual) {
                    offset = headerPos + 2
                    continue
                }
            }

            events.addAll(parseFrame(frame))
            offset = headerPos + pktLen
            if (offset >= data.size) {
                residual = ByteArray(0)
            }
        }

        return events
    }

    private fun findHeader(data: ByteArray, start: Int): Int {
        for (i in start until data.size - 1) {
            if (data[i] == 0xAA.toByte() && data[i + 1] == 0x55.toByte()) {
                return i
            }
        }
        return -1
    }

    private fun parseFrame(frame: ByteArray): List<LoyRxEvent> {
        val sno = LoyProtocol.readU16LE(frame, 6)
        val hasCrc = (frame[8].toInt() and 0x80) != 0
        val crcSize = if (hasCrc) 2 else 0
        val opcode = frame[9].toInt() and 0xFF
        val payloadEnd = frame.size - crcSize

        if (frame.size == 10) {
            return listOf(LoyRxEvent.Error(sno, 255))
        }

        return when (opcode) {
            LoyOpcodes.ACK_OK_ERR, LoyOpcodes.ACK_OK_ERR_ALT -> {
                val code = frame[10].toInt() and 0xFF
                if (code == 0) listOf(LoyRxEvent.Ok(sno)) else listOf(LoyRxEvent.Error(sno, code))
            }
            LoyOpcodes.ACK_GET -> parseTlvList(sno, frame, 10, payloadEnd)
            LoyOpcodes.UPLOAD -> {
                if (payloadEnd >= 17 && (frame[10].toInt() and 0xFF) == 10 && (frame[11].toInt() and 0xFF) == 5) {
                    val gameId = (frame[12].toInt() and 0xFF) - 128
                    val score = LoyProtocol.readU32LE(frame, 13)
                    listOf(LoyRxEvent.GameScoreUpload(sno, GameScore(gameId, score)))
                } else {
                    parseTlvList(sno, frame, 10, payloadEnd)
                }
            }
            else -> listOf(LoyRxEvent.UnknownTlv(sno, opcode, frame.copyOfRange(10, payloadEnd)))
        }
    }

    private fun parseTlvList(sno: Int, frame: ByteArray, start: Int, end: Int): List<LoyRxEvent> {
        val events = mutableListOf<LoyRxEvent>()
        var i = start
        while (i + 1 < end) {
            val tag = frame[i].toInt() and 0xFF
            i++
            val lenInfo = readTlvLength(frame, i, end) ?: break
            val len = lenInfo.first
            i += lenInfo.second
            if (i + len > end) break
            val value = frame.copyOfRange(i, i + len)
            i += len

            val event = decodeTag(sno, tag, value)
            if (event != null) {
                events.add(event)
            }
        }
        return events
    }

    private fun readTlvLength(frame: ByteArray, offset: Int, end: Int): Pair<Int, Int>? {
        if (offset >= end) return null
        return when (val b = frame[offset].toInt() and 0xFF) {
            129 -> if (offset + 1 < end) (frame[offset + 1].toInt() and 0xFF) to 2 else null
            130 -> if (offset + 2 < end) LoyProtocol.readU16LE(frame, offset + 1) to 3 else null
            else -> b to 1
        }
    }

    private fun decodeTag(sno: Int, tag: Int, value: ByteArray): LoyRxEvent? = when (tag) {
        LoyTags.DEV_INFO -> {
            val text = value.toString(Charsets.US_ASCII)
            val parts = text.split(",")
            if (parts.size >= 4) {
                val isModelFirstFormat = parts[1].contains("#") ||
                    parts[2].startsWith("V", ignoreCase = true) ||
                    parts[3] in setOf("server", "tc", "pwd", "remote", "car_linkage", "power")
                val info = if (isModelFirstFormat) {
                    DevInfo(
                        idDev = parts[0],
                        version = parts[2],
                        model = parts[1],
                        expend = parts.drop(3).joinToString(","),
                        cid = parts.getOrElse(5) { "" }
                    )
                } else {
                    DevInfo(
                        idDev = parts[0],
                        version = "${parts[1]}_${parts[2]}",
                        model = parts[3],
                        expend = parts.getOrElse(4) { "" },
                        cid = parts.getOrElse(5) { "" }
                    )
                }
                LoyRxEvent.DeviceInfoAck(sno, info)
            } else null
        }
        LoyTags.PARAM_DEV -> {
            if (value.size >= 5) {
                val width = LoyProtocol.readU16LE(value, 1)
                val height = LoyProtocol.readU16LE(value, 3)
                val typeColor = if (value.size >= 8) (value[7].toInt() and 0xFF).coerceAtLeast(1) else 1
                val gray = if (value.size >= 9) (value[8].toInt() and 0xFF) - 1 else 0
                LoyRxEvent.ParamDevAck(sno, ParamDev(width, height, typeColor, gray))
            } else null
        }
        LoyTags.POWER -> {
            if (value.size >= 2 && (value[0].toInt() and 0xFF) < 128) {
                LoyRxEvent.PowerAck(sno, (value[1].toInt() and 0xFF) != 0)
            } else null
        }
        LoyTags.LIGHT -> {
            if (value.size >= 2 && (value[0].toInt() and 0xFF) == 0) {
                LoyRxEvent.LightAck(sno, value[1].toInt() and 0xFF)
            } else null
        }
        LoyTags.ROTATE -> {
            if (value.isNotEmpty()) {
                LoyRxEvent.RotateAck(sno, (value[0].toInt() and 0xFF) * 90)
            } else null
        }
        LoyTags.MIRROR -> {
            if (value.isNotEmpty()) {
                LoyRxEvent.MirrorAck(sno, (value[0].toInt() and 0xFF) != 0)
            } else null
        }
        else -> LoyRxEvent.UnknownTlv(sno, tag, value)
    }
}
