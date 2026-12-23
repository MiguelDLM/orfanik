package com.openloy.led.ota

import java.security.SecureRandom

/**
 * JieLi RCSP E1 (SAFER+) challenge-response authentication used on AE01/AE02
 * before any OTA command is accepted by app.bin or ota.bin (JLOTA).
 */
object JlAuth {
    private val KEY = hex("06775f87918dd423005df1d8cf0c142b")
    private val ADDRESS = hex("112233332211")
    val PASS = byteArrayOf(2, 'p'.code.toByte(), 'a'.code.toByte(), 's'.code.toByte(), 's'.code.toByte())

    private val EXP = IntArray(256)
    private val LOG = IntArray(256)
    private val XOR = BooleanArray(16)
    private val SHUFFLE = intArrayOf(8, 11, 12, 15, 2, 1, 6, 5, 10, 9, 14, 13, 0, 7, 4, 3)
    private val OFF = intArrayOf(233, 229, 223, 193, 179, 167, 149, 131, 233, 229, 223, 193, 179, 167, 149, 131)
    private val OFF_ADD = BooleanArray(16)

    init {
        var v = 1
        for (i in 0 until 256) {
            EXP[i] = if (v == 256) 0 else v
            v = (v * 45) % 257
        }
        for (i in 0 until 256) {
            LOG[EXP[i]] = i
        }
        for (i in intArrayOf(0, 3, 4, 7, 8, 11, 12, 15)) XOR[i] = true
        for (i in intArrayOf(0, 2, 4, 6, 9, 11, 13, 15)) OFF_ADD[i] = true
    }

    fun answer(challenge16: ByteArray): ByteArray = e1(KEY, challenge16, ADDRESS)

    fun challenge(random: SecureRandom): ByteArray {
        val r = ByteArray(17)
        random.nextBytes(r)
        r[0] = 0
        return r
    }

    fun proves(challenge17: ByteArray, reply: ByteArray?): Boolean {
        if (reply == null || reply.size != 17 || reply[0].toInt() != 1) return false
        val want = answer(challenge17.copyOfRange(1, 17))
        return want.contentEquals(reply.copyOfRange(1, 17))
    }

    fun reply(fromDevice: ByteArray?): ByteArray? {
        if (fromDevice != null && fromDevice.size == 17 && fromDevice[0].toInt() == 0) {
            val out = ByteArray(17)
            out[0] = 1
            answer(fromDevice.copyOfRange(1, 17)).copyInto(out, 1)
            return out
        }
        return null
    }

    fun isPass(d: ByteArray?): Boolean = d != null && d.contentEquals(PASS)

    private fun e1(key: ByteArray, rand: ByteArray, address: ByteArray): ByteArray {
        val k = IntArray(key.size) { key[it].toInt() and 0xFF }
        val r = IntArray(rand.size) { rand[it].toInt() and 0xFF }
        val kt = IntArray(16) { i ->
            if (OFF_ADD[i]) (k[i] + OFF[i]) and 0xFF else k[i] xor OFF[i]
        }
        val a = ar(k, r, false)
        val t = IntArray(16) { i ->
            ((a[i] xor r[i]) + (address[i % address.size].toInt() and 0xFF)) and 0xFF
        }
        val out = ar(kt, t, true)
        return ByteArray(16) { out[it].toByte() }
    }

    private fun ar(key: IntArray, input: IntArray, prime: Boolean): IntArray {
        val ks = schedule(key)
        var x = input.clone()
        for (round in 0 until 8) {
            if (prime && round == 2) {
                for (i in 0 until 16) {
                    x[i] = if (XOR[i]) x[i] xor input[i] else (x[i] + input[i]) and 0xFF
                }
            }
            x = mix(x, ks[2 * round], true)
            for (i in 0 until 16) {
                x[i] = if (XOR[i]) EXP[x[i]] else LOG[x[i]]
            }
            x = mix(x, ks[2 * round + 1], false)
            x = pht(x)
        }
        return mix(x, ks[16], true)
    }

    private fun mix(x: IntArray, k: IntArray, xorFirst: Boolean): IntArray =
        IntArray(16) { i ->
            if (XOR[i] == xorFirst) x[i] xor k[i] else (x[i] + k[i]) and 0xFF
        }

    private fun pht(x: IntArray): IntArray {
        var y = x.clone()
        for (level in 0 until 4) {
            val z = IntArray(16)
            for (i in 0 until 8) {
                val a = y[2 * i]
                val b = y[2 * i + 1]
                z[2 * i] = (2 * a + b) and 0xFF
                z[2 * i + 1] = (a + b) and 0xFF
            }
            y = z
            if (level < 3) {
                y = IntArray(16) { i -> y[SHUFFLE[i]] }
            }
        }
        return y
    }

    private fun schedule(key: IntArray): Array<IntArray> {
        val k = IntArray(17)
        key.copyInto(k, 0, 0, 16)
        for (i in 0 until 16) k[16] = k[16] xor k[i]
        val out = Array(17) { IntArray(16) }
        out[0] = k.copyOf(16)
        for (p in 2..17) {
            for (i in 0 until 17) {
                k[i] = ((k[i] shl 3) or (k[i] ushr 5)) and 0xFF
            }
            val sub = IntArray(16) { i ->
                val bias = EXP[EXP[(17 * p + i + 1) and 0xFF]]
                (k[(p - 1 + i) % 17] + bias) and 0xFF
            }
            out[p - 1] = sub
        }
        return out
    }

    private fun hex(s: String): ByteArray =
        ByteArray(s.length / 2) { i -> s.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
}
