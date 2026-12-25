package com.openloy.led.ble

import com.openloy.led.protocol.RhxAckParser
import com.openloy.led.protocol.RhxProtocol
import com.openloy.led.protocol.RhxRxEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

data class DiscoveredWifiPanel(
    val ip: String,
    val label: String
)

/**
 * Cliente Wi-Fi (UDP broadcast + TCP puerto 25622) para mochilas RHXPlus.
 */
class RhxWifiClient {

    private val ioMutex = Mutex()
    private val ackParser = RhxAckParser()

    private var socket: Socket? = null
    private var output: OutputStream? = null
    private var input: InputStream? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _connectedIp = MutableStateFlow<String?>(null)
    val connectedIp: StateFlow<String?> = _connectedIp.asStateFlow()

    suspend fun discoverPanels(timeoutMs: Long = 1800L): List<DiscoveredWifiPanel> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredWifiPanel>()
        try {
            DatagramSocket(0).use { udp ->
                udp.broadcast = true
                udp.soTimeout = 350
                val payload = RhxProtocol.udpSearch(udp.localPort)
                val targets = listOf("255.255.255.255") + RhxProtocol.AP_CANDIDATE_IPS
                for (target in targets) {
                    runCatching {
                        val addr = InetAddress.getByName(target)
                        val pkt = DatagramPacket(payload, payload.size, addr, RhxProtocol.TCP_PORT)
                        udp.send(pkt)
                    }
                }
                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(512)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val recv = DatagramPacket(buf, buf.size)
                        udp.receive(recv)
                        val ip = recv.address.hostAddress ?: continue
                        if (!found.containsKey(ip)) {
                            found[ip] = DiscoveredWifiPanel(ip = ip, label = "Mochila RHXPlus ($ip)")
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continuar hasta agotar timeoutMs
                    }
                }
            }
        } catch (_: Throwable) {
            // Ignorar si no hay red UDP disponible
        }

        // Sonda TCP rápida a los AP directos conocidos (192.168.47.1 / 192.168.4.1 en :25622)
        for (candidateIp in RhxProtocol.AP_CANDIDATE_IPS) {
            if (!found.containsKey(candidateIp)) {
                val reachable = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(candidateIp, RhxProtocol.TCP_PORT), 400)
                    }
                    true
                }.getOrDefault(false)
                if (reachable) {
                    found[candidateIp] = DiscoveredWifiPanel(
                        ip = candidateIp,
                        label = "Mochila RHXPlus AP ($candidateIp)"
                    )
                }
            }
        }

        found.values.toList()
    }

    suspend fun connect(ip: String, port: Int = RhxProtocol.TCP_PORT): Boolean = withContext(Dispatchers.IO) {
        val trimmed = ip.trim()
        if (trimmed.isEmpty()) return@withContext false
        ioMutex.withLock {
            closeInternal()
            val ok = runCatching {
                val s = Socket()
                s.connect(InetSocketAddress(trimmed, port), 3000)
                s.soTimeout = 1200
                s.tcpNoDelay = true
                socket = s
                output = s.getOutputStream()
                input = s.getInputStream()
                ackParser.reset()
                _connectedIp.value = trimmed
                _isConnected.value = true
                true
            }.getOrDefault(false)
            if (!ok) {
                closeInternal()
            }
            ok
        }
    }

    fun disconnect() {
        closeInternal()
    }

    private fun closeInternal() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
        _connectedIp.value = null
        _isConnected.value = false
    }

    suspend fun sendFrame(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val out = output ?: return@withLock false
            runCatching {
                out.write(bytes)
                out.flush()
                true
            }.getOrElse {
                closeInternal()
                false
            }
        }
    }

    suspend fun sendFrameAndAwaitReply(bytes: ByteArray): ByteArray? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val out = output ?: return@withLock null
            val inp = input ?: return@withLock null
            runCatching {
                out.write(bytes)
                out.flush()
                val buf = ByteArray(512)
                val n = inp.read(buf)
                if (n > 0) buf.copyOfRange(0, n) else null
            }.getOrElse {
                if (it !is SocketTimeoutException) closeInternal()
                null
            }
        }
    }

    suspend fun sendFragmentsWithAck(
        fragments: List<ByteArray>,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (fragments.isEmpty()) return@withContext false
        ioMutex.withLock {
            val out = output ?: return@withLock false
            val inp = input ?: return@withLock false
            val buf = ByteArray(256)
            for ((idx, frag) in fragments.withIndex()) {
                val writeOk = runCatching {
                    out.write(frag)
                    out.flush()
                    true
                }.getOrElse {
                    closeInternal()
                    false
                }
                if (!writeOk) return@withLock false

                // Espera suave de ACK (no bloquea indefinidamente si el controlador responde distinto)
                runCatching {
                    val n = inp.read(buf)
                    if (n > 0) {
                        val events = ackParser.feed(buf.copyOfRange(0, n))
                        events.any { it is RhxRxEvent.FragmentAck || it is RhxRxEvent.ShortAck || it is RhxRxEvent.StatusPacket }
                    }
                }
                onProgress?.invoke(idx + 1, fragments.size)
            }
            true
        }
    }
}
