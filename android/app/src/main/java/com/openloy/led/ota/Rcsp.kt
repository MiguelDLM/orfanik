package com.openloy.led.ota

import java.io.ByteArrayOutputStream

/**
 * JieLi RCSP framing: FE DC BA | flag | op | length (BE, 2) | payload | EF
 */
class RcspPacket(
    val flag: Int,
    val op: Int,
    val sn: Int,
    val status: Int,
    val data: ByteArray
) {
    val isCommand: Boolean get() = (flag and FLAG_COMMAND) != 0
    val wantsAnswer: Boolean get() = (flag and FLAG_WANTS_ANSWER) != 0

    class Reader {
        private val buf = ByteArrayOutputStream()

        fun feed(chunk: ByteArray): List<RcspPacket> {
            buf.write(chunk, 0, chunk.size)
            val b = buf.toByteArray()
            val out = mutableListOf<RcspPacket>()
            var i = 0
            while (true) {
                while (i + 3 <= b.size &&
                    !((b[i].toInt() and 0xFF) == 0xFE &&
                        (b[i + 1].toInt() and 0xFF) == 0xDC &&
                        (b[i + 2].toInt() and 0xFF) == 0xBA)
                ) {
                    i++
                }
                if (i + 7 > b.size) break
                val len = ((b[i + 5].toInt() and 0xFF) shl 8) or (b[i + 6].toInt() and 0xFF)
                if (i + 8 + len > b.size) break
                if ((b[i + 7 + len].toInt() and 0xFF) == 0xEF && len >= 1) {
                    out.add(parse(b, i, len))
                    i += 8 + len
                } else {
                    i += 1
                }
            }
            buf.reset()
            buf.write(b, i, b.size - i)
            return out
        }

        fun clear() = buf.reset()
    }

    companion object {
        const val FLAG_COMMAND = 0x80
        const val FLAG_WANTS_ANSWER = 0x40

        fun command(op: Int, sn: Int, params: ByteArray): ByteArray {
            val payload = ByteArray(1 + params.size)
            payload[0] = sn.toByte()
            params.copyInto(payload, 1)
            return frame(FLAG_COMMAND or FLAG_WANTS_ANSWER, op, payload)
        }

        fun response(op: Int, sn: Int, status: Int, data: ByteArray): ByteArray {
            val payload = ByteArray(2 + data.size)
            payload[0] = status.toByte()
            payload[1] = sn.toByte()
            data.copyInto(payload, 2)
            return frame(0, op, payload)
        }

        private fun frame(flag: Int, op: Int, payload: ByteArray): ByteArray {
            val f = ByteArray(payload.size + 8)
            f[0] = 0xFE.toByte()
            f[1] = 0xDC.toByte()
            f[2] = 0xBA.toByte()
            f[3] = flag.toByte()
            f[4] = op.toByte()
            f[5] = (payload.size ushr 8).toByte()
            f[6] = payload.size.toByte()
            payload.copyInto(f, 7)
            f[f.lastIndex] = 0xEF.toByte()
            return f
        }

        private fun parse(b: ByteArray, at: Int, len: Int): RcspPacket {
            val flag = b[at + 3].toInt() and 0xFF
            val op = b[at + 4].toInt() and 0xFF
            val p = at + 7
            return if ((flag and FLAG_COMMAND) != 0) {
                val d = b.copyOfRange(p + 1, p + len)
                RcspPacket(flag, op, b[p].toInt() and 0xFF, 0, d)
            } else {
                val status = b[p].toInt() and 0xFF
                val sn = if (len >= 2) b[p + 1].toInt() and 0xFF else -1
                val d = if (len > 2) b.copyOfRange(p + 2, p + len) else ByteArray(0)
                RcspPacket(flag, op, sn, status, d)
            }
        }
    }
}
