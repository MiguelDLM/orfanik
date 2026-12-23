package com.openloy.led.ota

import java.security.SecureRandom

/**
 * Two-phase JieLi RCSP OTA state machine (AE01 write / AE02 notify).
 * Phase 1 (app.bin): auth -> info -> upload ota.bin loader -> reboot to JLOTA.
 * Phase 2 (JLOTA):   auth -> info -> upload full .ufw -> reboot.
 */
class JlOta(
    private val ufw: ByteArray,
    private val link: Link,
    private val random: SecureRandom = SecureRandom()
) {
    interface Link {
        fun write(bytes: ByteArray)
        fun progress(stage: Int, done: Long, total: Long)
        fun reconnect(byAdvertisement: Boolean, bleAddress: ByteArray?)
        fun done()
        fun failed(reason: Int, code: Int)
    }

    class Info {
        var version: Int = -1
        var sdkType: Int = -1
        var doubleBackup: Boolean = false
        var needLoader: Boolean = false
        var mandatory: Boolean = false
        var singleBackupWay: Int = 0
        var bleAddress: ByteArray? = null

        companion object {
            fun parse(d: ByteArray): Info {
                val info = Info()
                var i = 0
                while (i + 2 <= d.size) {
                    val len = d[i].toInt() and 0xFF
                    if (len == 0 || i + 1 + len > d.size) break
                    val type = d[i + 1].toInt() and 0xFF
                    val v = d.copyOfRange(i + 2, i + 1 + len)
                    when (type) {
                        5 -> if (v.size >= 2) info.version = ((v[0].toInt() and 0xFF) shl 8) or (v[1].toInt() and 0xFF)
                        6 -> if (v.isNotEmpty()) info.sdkType = v[0].toInt() and 0xFF
                        8 -> {
                            if (v.isNotEmpty()) info.doubleBackup = v[0].toInt() == 1
                            if (v.size >= 2) info.needLoader = v[1].toInt() == 1
                            if (v.size >= 3) info.singleBackupWay = v[2].toInt() and 0xFF
                        }
                        9 -> if (v.isNotEmpty()) info.mandatory = v[0].toInt() == 1
                        0x11 -> if (v.size >= 7) info.bleAddress = v.copyOfRange(1, 7)
                    }
                    i += 1 + len
                }
                return info
            }
        }
    }

    private enum class State { CHALLENGE, PASS, ANSWER, INFO, OFFSET, INQUIRE, ENTER, BLOCKS, RESULT, WAY, OVER }

    private val reader = RcspPacket.Reader()
    private var state = State.CHALLENGE
    private var challenge = ByteArray(0)
    private var sn = 0
    private var info: Info? = null
    private var sent = 0L
    private var total = 0L
    private val readRanges = mutableListOf<Pair<Int, Int>>()

    fun readRangesSummary(): String =
        readRanges.joinToString(",") { "0x${it.first.toString(16)}..0x${it.second.toString(16)}" }

    fun start() {
        challenge = JlAuth.challenge(random)
        state = State.CHALLENGE
        link.progress(STAGE_AUTH, 0, 0)
        link.write(challenge)
    }

    fun received(chunk: ByteArray) {
        when (state) {
            State.CHALLENGE -> {
                if (!JlAuth.proves(challenge, chunk)) {
                    fail(FAIL_AUTH, 0)
                    return
                }
                state = State.PASS
                link.write(JlAuth.PASS)
            }
            State.PASS -> {
                val r = JlAuth.reply(chunk)
                if (r == null) {
                    fail(FAIL_AUTH, 1)
                    return
                }
                state = State.ANSWER
                link.write(r)
            }
            State.ANSWER -> {
                if (!JlAuth.isPass(chunk)) {
                    fail(FAIL_AUTH, 2)
                    return
                }
                state = State.INFO
                command(OP_INFO, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
            }
            State.OVER -> Unit
            else -> {
                for (p in reader.feed(chunk)) {
                    if (state == State.OVER) return
                    if (p.isCommand) fromDevice(p) else answer(p)
                }
            }
        }
    }

    private fun answer(p: RcspPacket) {
        if (p.status != 0) {
            fail(FAIL_STATUS, (p.op shl 8) or p.status)
            return
        }
        when (p.op) {
            OP_INFO -> {
                if (state != State.INFO) return
                info = Info.parse(p.data)
                state = State.OFFSET
                command(OP_OFFSET, ByteArray(0))
            }
            OP_OFFSET -> {
                if (state != State.OFFSET || p.data.size < 6) return
                val off = be(p.data, 0, 4).toInt()
                val len = be(p.data, 4, 2).toInt()
                val marker = when {
                    off == 0 && len == 0 -> byteArrayOf(0)
                    off < 0 || off + len > ufw.size -> {
                        fail(FAIL_RANGE, off)
                        return
                    }
                    else -> ufw.copyOfRange(off, off + len)
                }
                state = State.INQUIRE
                command(OP_INQUIRE, marker)
            }
            OP_INQUIRE -> {
                if (state != State.INQUIRE) return
                val can = if (p.data.isNotEmpty()) p.data[0].toInt() and 0xFF else 0xFF
                if (can != 0) {
                    fail(FAIL_REFUSED, can)
                    return
                }
                val inf = info
                when {
                    inf != null && (inf.doubleBackup || (!inf.needLoader && inf.mandatory)) -> {
                        state = State.ENTER
                        command(OP_ENTER, ByteArray(0))
                    }
                    inf != null && inf.needLoader -> {
                        state = State.BLOCKS
                    }
                    else -> way()
                }
            }
            OP_ENTER -> {
                if (state != State.ENTER) return
                val ok = if (p.data.isNotEmpty()) p.data[0].toInt() and 0xFF else 0xFF
                if (ok != 0) {
                    fail(FAIL_ENTER, ok)
                    return
                }
                state = State.BLOCKS
            }
            OP_RESULT -> {
                if (state != State.RESULT) return
                val r = if (p.data.isNotEmpty()) p.data[0].toInt() and 0xFF else 0xFF
                when (r) {
                    0 -> {
                        state = State.OVER
                        command(OP_REBOOT, byteArrayOf(0))
                        link.done()
                    }
                    0x80 -> {
                        sent = 0
                        total = 0
                        if (info?.doubleBackup == true) {
                            state = State.ENTER
                            command(OP_ENTER, ByteArray(0))
                        } else {
                            way()
                        }
                    }
                    else -> fail(FAIL_RESULT, r)
                }
            }
            OP_WAY -> {
                if (state != State.WAY) return
                state = State.OVER
                val byAdv = p.data.isNotEmpty() && p.data[0].toInt() == 1
                link.reconnect(byAdv, info?.bleAddress)
            }
        }
    }

    private fun fromDevice(p: RcspPacket) {
        when (p.op) {
            OP_SIZE -> {
                if (p.data.size >= 4) {
                    total = be(p.data, 0, 4)
                    sent = if (p.data.size >= 8) be(p.data, 4, 4) else 0L
                    link.progress(stage(), sent, total)
                }
                if (p.wantsAnswer) link.write(RcspPacket.response(p.op, p.sn, 0, ByteArray(0)))
            }
            OP_BLOCK -> {
                if (p.data.size < 6) {
                    link.write(RcspPacket.response(p.op, p.sn, 1, ByteArray(0)))
                    return
                }
                val off = be(p.data, 0, 4).toInt()
                val len = be(p.data, 4, 2).toInt()
                if (off == 0 && len == 0) {
                    link.write(RcspPacket.response(p.op, p.sn, 0, ByteArray(0)))
                    state = State.RESULT
                    command(OP_RESULT, ByteArray(0))
                    return
                }
                if (off < 0 || off + len > ufw.size) {
                    link.write(RcspPacket.response(p.op, p.sn, 1, ByteArray(0)))
                    fail(FAIL_RANGE, off)
                    return
                }
                link.write(RcspPacket.response(p.op, p.sn, 0, ufw.copyOfRange(off, off + len)))
                val last = readRanges.lastOrNull()
                if (last != null && last.second == off) {
                    readRanges[readRanges.lastIndex] = last.first to (off + len)
                } else {
                    readRanges.add(off to (off + len))
                }
                sent += len
                link.progress(stage(), sent, total)
            }
            else -> {
                if (p.wantsAnswer) link.write(RcspPacket.response(p.op, p.sn, 0, ByteArray(0)))
            }
        }
    }

    private fun stage(): Int = if (info?.needLoader == true) STAGE_LOADER else STAGE_FIRMWARE

    private fun way() {
        state = State.WAY
        command(OP_WAY, byteArrayOf(0, 1))
    }

    private fun command(op: Int, params: ByteArray) {
        sn = (sn + 1) and 0xFF
        link.write(RcspPacket.command(op, sn, params))
    }

    private fun fail(reason: Int, code: Int) {
        state = State.OVER
        link.failed(reason, code)
    }

    private fun be(b: ByteArray, at: Int, n: Int): Long {
        var v = 0L
        for (i in 0 until n) v = (v shl 8) or (b[at + i].toLong() and 0xFF)
        return v
    }

    companion object {
        const val STAGE_AUTH = 0
        const val STAGE_LOADER = 1
        const val STAGE_FIRMWARE = 2

        const val FAIL_AUTH = 1
        const val FAIL_STATUS = 2
        const val FAIL_REFUSED = 3
        const val FAIL_RESULT = 4
        const val FAIL_ENTER = 5
        const val FAIL_RANGE = 6

        private const val OP_INFO = 0x03
        private const val OP_WAY = 0x0B
        private const val OP_OFFSET = 0xE1
        private const val OP_INQUIRE = 0xE2
        private const val OP_ENTER = 0xE3
        private const val OP_BLOCK = 0xE5
        private const val OP_RESULT = 0xE6
        private const val OP_REBOOT = 0xE7
        private const val OP_SIZE = 0xE8
    }
}
