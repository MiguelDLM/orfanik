package com.openloy.led.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.openloy.led.protocol.IPixelProtocol
import com.openloy.led.protocol.IPixelUuids
import com.openloy.led.protocol.LoyAckParser
import com.openloy.led.protocol.LoyRxEvent
import com.openloy.led.protocol.LoyUuids
import com.openloy.led.protocol.RhxAckParser
import com.openloy.led.protocol.RhxProtocol
import com.openloy.led.protocol.RhxRxEvent
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class ScannedLedDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val device: BluetoothDevice
)

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    READY
}

enum class LedProtocolKind(val label: String) {
    UNKNOWN("Desconocido"),
    LOY("LOY (FFF0)"),
    IPIXEL("iPixel (00FA)"),
    RHXPLUS("RHXPlus (BLE/Wi-Fi)")
}

@SuppressLint("MissingPermission")
class LoyBleManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter

    private val ackParser = LoyAckParser()
    private val rhxAckParser = RhxAckParser()
    private val writeMutex = Mutex()
    private val writeGeneration = AtomicInteger(0)
    private var writeJob: Job? = null
    @Volatile
    private var pendingWrite: CompletableDeferred<Int>? = null
    @Volatile
    private var pendingIpAck: CompletableDeferred<Int>? = null
    @Volatile
    private var pendingRhxAck: CompletableDeferred<RhxRxEvent>? = null
    @Volatile
    private var pendingMemRead: CompletableDeferred<ByteArray>? = null

    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var activeNotifyUuid: java.util.UUID? = null
    private var currentMtu: Int = 23

    // --- Sesión RHXPlus ---
    @Volatile private var rhxChunk: Int = 20
    @Volatile private var rhxCmdWithResp: Boolean = false
    @Volatile private var rhxDataWithResp: Boolean = true
    @Volatile private var lastRhxCommand: ByteArray? = null
    private var rhxAuthTry = 0
    @Volatile var rhxPassword: String? = null
        @JvmName("rhxPasswordRaw") set
    private val _rhxAuthFailed = kotlinx.coroutines.flow.MutableStateFlow(false)
    val rhxAuthFailed: kotlinx.coroutines.flow.StateFlow<Boolean> = _rhxAuthFailed
    private fun rhxCandidates() =
        listOfNotNull(rhxPassword, RhxProtocol.DEFAULT_PASSWORD, "88888888", "00000000").distinct()

    /** Guarda la clave del controlador y reintenta el último comando. */
    fun applyRhxPassword(pwd: String?) {
        rhxPassword = pwd?.takeIf { it.isNotBlank() }
        rhxAuthTry = 0
        _rhxAuthFailed.value = false
        lastRhxCommand?.let { cmd -> scope.launch { sendFramesSuspend(listOf(cmd), 0L, false) } }
    }
    private class RhxUpload(val payload: ByteArray, val onProgress: ((Float) -> Unit)?) {
        val done = CompletableDeferred<Boolean>()
    }
    @Volatile private var rhxUpload: RhxUpload? = null

    private val _protocolKind = MutableStateFlow(LedProtocolKind.UNKNOWN)
    val protocolKind: StateFlow<LedProtocolKind> = _protocolKind.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _devices = MutableStateFlow<List<ScannedLedDevice>>(emptyList())
    val devices: StateFlow<List<ScannedLedDevice>> = _devices.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _connectedDeviceAddress = MutableStateFlow<String?>(null)
    val connectedDeviceAddress: StateFlow<String?> = _connectedDeviceAddress.asStateFlow()

    private val _ipixelDeviceInfo = MutableStateFlow<IPixelProtocol.IPixelDeviceInfo?>(null)
    val ipixelDeviceInfo: StateFlow<IPixelProtocol.IPixelDeviceInfo?> = _ipixelDeviceInfo.asStateFlow()

    private val _rxEvents = MutableSharedFlow<LoyRxEvent>(extraBufferCapacity = 64)
    val rxEvents: SharedFlow<LoyRxEvent> = _rxEvents.asSharedFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val deviceMap = linkedMapOf<String, ScannedLedDevice>()

    private fun log(msg: String) {
        Log.i("OpenLoyBle", msg)
        val current = _logs.value
        _logs.value = (listOf(msg) + current).take(80)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = try {
                device.name ?: result.scanRecord?.deviceName ?: "Dispositivo BLE"
            } catch (_: SecurityException) {
                "Dispositivo BLE"
            }
            val addr = device.address
            val hasKnownService = result.scanRecord?.serviceUuids?.any {
                it.uuid == LoyUuids.SERVICE || it.uuid == IPixelUuids.SERVICE
            } == true
            val hasKnownMfr = result.scanRecord?.getManufacturerSpecificData(0x5254) != null ||
                result.scanRecord?.getManufacturerSpecificData(0x5452) != null
            val looksLikeLoy = hasKnownService ||
                hasKnownMfr ||
                name.startsWith("LOY", ignoreCase = true) ||
                name.startsWith("YS", ignoreCase = true) ||
                name.startsWith("LED", ignoreCase = true) ||
                name.startsWith("PIXEL", ignoreCase = true) ||
                name.startsWith("RHX", ignoreCase = true) ||
                name.startsWith("ORFANIK", ignoreCase = true) ||
                name.contains("JLOTA", ignoreCase = true)

            if (looksLikeLoy || deviceMap.containsKey(addr)) {
                val isNew = !deviceMap.containsKey(addr)
                deviceMap[addr] = ScannedLedDevice(name, addr, result.rssi, device)
                if (isNew) {
                    val advUuids = result.scanRecord?.serviceUuids?.joinToString(",") { it.uuid.toString() } ?: "none"
                    val rawHex = result.scanRecord?.bytes?.joinToString("") { "%02X".format(it) } ?: ""
                    log("Detectado: $name ($addr) rssi=${result.rssi} adv=[$advUuids] raw=$rawHex")
                }
                _devices.value = deviceMap.values.sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            log("Error de escaneo BLE: $errorCode")
        }
    }

    fun startScan(timeoutMs: Long = 15_000L) {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            log("Bluetooth no disponible o apagado")
            return
        }
        deviceMap.clear()
        _devices.value = emptyList()
        _isScanning.value = true
        log("Escaneando pantallas LOY...")

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner.startScan(null, settings, scanCallback)

        scope.launch {
            delay(timeoutMs)
            stopScan()
        }
    }

    fun stopScan() {
        if (!_isScanning.value) return
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        _isScanning.value = false
        log("Escaneo finalizado (${_devices.value.size} encontrados)")
    }

    fun connect(scanned: ScannedLedDevice) {
        stopScan()
        disconnect()
        ackParser.reset()
        _connectionState.value = ConnectionState.CONNECTING
        _connectedDeviceName.value = scanned.name
        _connectedDeviceAddress.value = scanned.address
        log("Conectando a ${scanned.name} (${scanned.address})...")

        gatt = scanned.device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun connectByAddress(address: String, fallbackName: String? = null): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!adapter.isEnabled || !BluetoothAdapter.checkBluetoothAddress(address)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return false
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            return false
        }
        val safeName = try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        } ?: fallbackName ?: "Orfanik"
        connect(ScannedLedDevice(name = safeName, address = address, rssi = 0, device = device))
        return true
    }

    fun disconnect() {
        writeJob?.cancel()
        pendingWrite?.cancel()
        pendingWrite = null
        writeCharacteristic = null
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        activeNotifyUuid = null
        currentMtu = 23
        ackParser.reset()
        _protocolKind.value = LedProtocolKind.UNKNOWN
        _connectionState.value = ConnectionState.DISCONNECTED
        _connectedDeviceName.value = null
        _connectedDeviceAddress.value = null
        _ipixelDeviceInfo.value = null
    }

    fun cancelPendingWrites() {
        writeGeneration.incrementAndGet()
        writeJob?.cancel()
        writeJob = null
        pendingWrite?.cancel()
        pendingWrite = null
        pendingIpAck?.cancel()
        pendingIpAck = null
        pendingRhxAck?.cancel()
        pendingRhxAck = null
    }

    fun sendFrame(frame: ByteArray, useWriteWithResponse: Boolean = false) {
        sendFrames(listOf(frame), interFrameDelayMs = 0L, useWriteWithResponse = useWriteWithResponse)
    }

    fun sendFrames(
        frames: List<ByteArray>,
        interFrameDelayMs: Long = 10L,
        useWriteWithResponse: Boolean = false,
        replaceQueued: Boolean = false,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null
    ) {
        if (replaceQueued) {
            cancelPendingWrites()
        }
        val gen = writeGeneration.get()
        writeJob = scope.launch {
            sendFramesInternal(frames, interFrameDelayMs, useWriteWithResponse, gen, onProgress)
        }
    }

    suspend fun sendFramesSuspend(
        frames: List<ByteArray>,
        interFrameDelayMs: Long = 4L,
        useWriteWithResponse: Boolean = true,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null
    ): Boolean {
        val gen = writeGeneration.get()
        return sendFramesInternal(frames, interFrameDelayMs, useWriteWithResponse, gen, onProgress)
    }

    /**
     * Upload chunked iPixel media/text blocks, waiting for `FA03` block ACK (status 1 or 3)
     * between blocks, with a 1800ms fallback timeout so uploads never hang indefinitely.
     */
    suspend fun sendIpMediaWithAck(
        frames: List<ByteArray>,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null
    ): Boolean {
        if (frames.isEmpty()) return false
        val gen = writeGeneration.get()
        for ((idx, frame) in frames.withIndex()) {
            if (writeGeneration.get() != gen) return false
            val ackDeferred = CompletableDeferred<Int>()
            pendingIpAck = ackDeferred
            val ok = sendFramesInternal(listOf(frame), interFrameDelayMs = 0L, useWriteWithResponse = true, expectedGen = gen, onProgress = null)
            if (!ok) {
                pendingIpAck = null
                return false
            }
            val ackCode = kotlinx.coroutines.withTimeoutOrNull(1800L) { ackDeferred.await() }
            pendingIpAck = null
            if (ackCode == 0 || ackCode == 2) {
                log("iPixel rechazó bloque ${idx + 1}/${frames.size} (código=$ackCode)")
                return false
            }
            onProgress?.invoke(idx + 1, frames.size)
        }
        return true
    }

    private suspend fun sendFramesInternal(
        frames: List<ByteArray>,
        interFrameDelayMs: Long,
        useWriteWithResponse: Boolean,
        expectedGen: Int,
        onProgress: ((sent: Int, total: Int) -> Unit)?
    ): Boolean {
        val activeGatt = gatt
        val activeChar = writeCharacteristic
        if (activeGatt == null || activeChar == null || _connectionState.value != ConnectionState.READY) {
            log("No conectado: comando ignorado")
            return false
        }

        val supportsWriteWithResp = (activeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
        val effectiveAck = useWriteWithResponse && supportsWriteWithResp
        val isRhx = _protocolKind.value == LedProtocolKind.RHXPLUS
        val chunkSize = if (isRhx) {
            minOf(rhxChunk, (currentMtu - 3).coerceAtLeast(20)).coerceIn(20, 500)
        } else {
            (currentMtu - 3).coerceIn(20, 512)
        }

        return writeMutex.withLock {
            var okAll = true
            for ((idx, frame) in frames.withIndex()) {
                if (writeGeneration.get() != expectedGen) {
                    return@withLock false
                }
                var offset = 0
                var frameAck = effectiveAck
                if (isRhx && frame.size > 8) {
                    val op = frame[6].toInt() and 0xFF
                    val op2 = frame[7].toInt() and 0xFF
                    val isAuthOrMtu = (op == 0x89 && op2 == 0xA1) || (op == 0xAE && op2 == 0x01)
                    if (op == 0xDC) {
                        frameAck = rhxDataWithResp && supportsWriteWithResp
                    } else if (!isAuthOrMtu) {
                        lastRhxCommand = frame
                        frameAck = rhxCmdWithResp && supportsWriteWithResp
                    } else {
                        frameAck = rhxCmdWithResp && supportsWriteWithResp
                    }
                } else if (isRhx) {
                    lastRhxCommand = frame
                    frameAck = rhxCmdWithResp && supportsWriteWithResp
                }
                while (offset < frame.size) {
                    if (writeGeneration.get() != expectedGen) {
                        return@withLock false
                    }
                    val end = (offset + chunkSize).coerceAtMost(frame.size)
                    val slice = frame.copyOfRange(offset, end)
                    val ok = writeChunkAndAwait(activeGatt, activeChar, slice, frameAck)
                    if (!ok) {
                        log("Error escribiendo chunk BLE ($offset..$end)")
                        okAll = false
                        break
                    }
                    offset = end
                    if (offset < frame.size) {
                        delay(if (effectiveAck) 2L else 6L)
                    }
                }
                if (!okAll) break
                onProgress?.invoke(idx + 1, frames.size)
                if (idx < frames.lastIndex && interFrameDelayMs > 0L) {
                    delay(interFrameDelayMs)
                }
            }
            okAll
        }
    }

    private suspend fun writeChunkAndAwait(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray,
        useWriteWithResponse: Boolean
    ): Boolean {
        val deferred = CompletableDeferred<Int>()
        pendingWrite = deferred

        val writeType = if (useWriteWithResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        val started = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val status = gatt.writeCharacteristic(characteristic, data, writeType)
                status == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = data
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
        } catch (e: Exception) {
            pendingWrite = null
            log("Error BLE writeCharacteristic (${data.size}B): ${e.message}")
            return false
        }

        if (!started) {
            pendingWrite = null
            // Brief retry once if stack was momentarily busy
            delay(20L)
            val retryDeferred = CompletableDeferred<Int>()
            pendingWrite = retryDeferred
            val retried = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, data, writeType) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = data
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
            if (!retried) {
                pendingWrite = null
                return false
            }
            val res = withTimeoutOrNull(2000L) { retryDeferred.await() }
            return res == BluetoothGatt.GATT_SUCCESS
        }

        val result = withTimeoutOrNull(2000L) { deferred.await() }
        if (result == null) {
            pendingWrite = null
            return !useWriteWithResponse // don't stall on WNR devices that omit callbacks
        }
        return result == BluetoothGatt.GATT_SUCCESS
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("Conectado. Negociando MTU 512...")
                gatt.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("Desconectado (status=$status)")
                _connectionState.value = ConnectionState.DISCONNECTED
                _connectedDeviceName.value = null
                _connectedDeviceAddress.value = null
                writeCharacteristic = null
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            currentMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            log("MTU=$currentMtu. Descubriendo servicios...")
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                log("Error descubriendo servicios: $status")
                return
            }
            // Always log all discovered services & characteristics for diagnostics
            val allServices = gatt.services
            log("Servicios descubiertos (${allServices.size}):")
            for (svc in allServices) {
                log("  SVC ${svc.uuid}")
                for (ch in svc.characteristics) {
                    val props = buildList {
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("R")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("W")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WNR")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("N")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("I")
                    }.joinToString("|")
                    log("    CHR ${ch.uuid} [$props]")
                }
            }

            val loyService = gatt.getService(LoyUuids.SERVICE)
            val ipixelService = gatt.getService(IPixelUuids.SERVICE)

            val ignoredPrefixes = setOf("00001800", "00001801", "0000180a", "0000ae00")
            val rhxMatch = if (loyService == null && ipixelService == null) {
                allServices.firstNotNullOfOrNull { svc ->
                    val prefix = svc.uuid.toString().lowercase().take(8)
                    if (prefix in ignoredPrefixes) return@firstNotNullOfOrNull null
                    val wChar = svc.characteristics.firstOrNull {
                        (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
                    }
                    val nChar = svc.characteristics.firstOrNull {
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    }
                    if (wChar != null && nChar != null) Triple(svc, wChar.uuid, nChar.uuid) else null
                }
            } else {
                null
            }

            val (detectedKind, service, writeUuid, notifyUuid) = when {
                loyService != null -> Quad(LedProtocolKind.LOY, loyService, LoyUuids.WRITE, LoyUuids.NOTIFY)
                ipixelService != null -> Quad(LedProtocolKind.IPIXEL, ipixelService, IPixelUuids.WRITE, IPixelUuids.NOTIFY)
                rhxMatch != null -> Quad(LedProtocolKind.RHXPLUS, rhxMatch.first, rhxMatch.second, rhxMatch.third)
                else -> {
                    log("Ningún protocolo compatible encontrado (esperado FFF0, 00FA o RHXPlus Write+Notify)")
                    disconnect()
                    return
                }
            }

            _protocolKind.value = detectedKind
            activeNotifyUuid = notifyUuid
            writeCharacteristic = service.getCharacteristic(writeUuid)
            val notifyChar = service.getCharacteristic(notifyUuid)
            if (writeCharacteristic == null || notifyChar == null) {
                log("Características de escritura/notificación no encontradas en ${detectedKind.label}")
                disconnect()
                return
            }
            rhxAckParser.reset()
            rhxChunk = (currentMtu - 3).coerceIn(20, 244)
            rhxCmdWithResp = false
            rhxDataWithResp = true
            rhxAuthTry = 0
            lastRhxCommand = null
            log("Protocolo detectado: ${detectedKind.label}")

            gatt.setCharacteristicNotification(notifyChar, true)
            val cccd = notifyChar.getDescriptor(LoyUuids.CCCD)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                _connectionState.value = ConnectionState.READY
                onProtocolReady()
                log("Listo (${detectedKind.label})")
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _connectionState.value = ConnectionState.READY
                onProtocolReady()
                log("Notificaciones activas (${_protocolKind.value.label}). Listo.")
            } else {
                log("Error activando notificaciones: $status")
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingWrite?.complete(status)
            pendingWrite = null
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotification(characteristic, value)
        }

        @Deprecated("Deprecated in Android 13+")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { handleNotification(characteristic, it) }
            }
        }
    }

    private fun onProtocolReady() {
        if (_protocolKind.value == LedProtocolKind.RHXPLUS) {
            _rxEvents.tryEmit(
                LoyRxEvent.ParamDevAck(0, com.openloy.led.protocol.ParamDev(64, 64))
            )
            val chunk = (currentMtu - 3).coerceIn(20, 500)
            scope.launch {
                delay(120L)
                sendFramesSuspend(
                    frames = listOf(RhxProtocol.mtuHandshake(chunk), RhxProtocol.readVersion()),
                    interFrameDelayMs = 80L,
                    useWriteWithResponse = false
                )
            }
        }
    }

    private fun handleNotification(characteristic: BluetoothGattCharacteristic, data: ByteArray) {
        if (characteristic.uuid != activeNotifyUuid) return
        when (_protocolKind.value) {
            LedProtocolKind.LOY -> {
                val events = ackParser.feed(data)
                events.forEach { event ->
                    _rxEvents.tryEmit(event)
                    log("RX: $event")
                }
            }
            LedProtocolKind.RHXPLUS -> {
                log("RX RHX raw (${data.size}B): " + data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) })
                val events = rhxAckParser.feed(data)
                events.forEach { ev ->
                    handleRhxEvent(ev)
                    pendingRhxAck?.complete(ev)
                    if (ev is RhxRxEvent.StatusPacket && ev.detectedWidth != null && ev.detectedHeight != null) {
                        _rxEvents.tryEmit(
                            LoyRxEvent.ParamDevAck(
                                0,
                                com.openloy.led.protocol.ParamDev(ev.detectedWidth, ev.detectedHeight)
                            )
                        )
                    }
                }
            }
            else -> {
                if (data.size >= 4 && (data[2].toInt() and 0xFF) == 0xF0 &&
                    ((data[3].toInt() and 0xFF) == 0x80 || (data[3].toInt() and 0xFF) == 0x82)
                ) {
                    log("RX 0x${"%02X".format(data[3].toInt() and 0xFF)}F0 (${data.size - 4}B)")
                    pendingMemRead?.complete(data.copyOfRange(4, data.size))
                    return
                }
                val hex = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                log("RX iPixel (${data.size}B): $hex")
                // Parse 5-byte upload/command ACK: [05 00 cmd sub status]
                if (data.size == 5) {
                    val status = data[4].toInt() and 0xFF
                    pendingIpAck?.complete(status)
                }
                // Parse init/time-sync/version reply (0x8001 / 0x8005)
                val parsedInfo = IPixelProtocol.parseDeviceInfoResponse(data)
                if (parsedInfo != null) {
                    val prev = _ipixelDeviceInfo.value
                    val merged = IPixelProtocol.IPixelDeviceInfo(
                        sizeCode = if (parsedInfo.sizeCode != 0) parsedInfo.sizeCode else (prev?.sizeCode ?: 0),
                        width = if (parsedInfo.width > 0) parsedInfo.width else (prev?.width ?: 0),
                        height = if (parsedInfo.height > 0) parsedInfo.height else (prev?.height ?: 0),
                        mcuVersionCode = parsedInfo.mcuVersionCode ?: prev?.mcuVersionCode,
                        mcuVersionLabel = parsedInfo.mcuVersionLabel ?: prev?.mcuVersionLabel,
                        bleVersionLabel = parsedInfo.bleVersionLabel ?: prev?.bleVersionLabel,
                        boardModel = parsedInfo.boardModel ?: prev?.boardModel,
                        rawHex = parsedInfo.rawHex
                    )
                    _ipixelDeviceInfo.value = merged
                    if (parsedInfo.width > 0 && parsedInfo.height > 0) {
                        log("Tamaño iPixel detectado: ${parsedInfo.width}×${parsedInfo.height} (code=0x${parsedInfo.sizeCode.toString(16)})")
                        _rxEvents.tryEmit(
                            LoyRxEvent.ParamDevAck(0, com.openloy.led.protocol.ParamDev(parsedInfo.width, parsedInfo.height))
                        )
                    }
                }
            }
        }
    }

    private fun handleRhxEvent(ev: RhxRxEvent) {
        when (ev) {
            is RhxRxEvent.AuthChallenge -> {
                val candidates = rhxCandidates()
                val pwd = candidates[rhxAuthTry % candidates.size]
                rhxAuthTry++
                log("RHX: reto de autenticación, probando clave #$rhxAuthTry")
                scope.launch {
                    sendFramesSuspend(listOf(RhxProtocol.buildCheckPwd(pwd, ev.frame)), 0L, false)
                }
            }
            is RhxRxEvent.AuthResult -> {
                log("RHX: autenticación ${if (ev.ok) "OK" else "rechazada"} (0x${"%02X".format(ev.code)})")
                if (ev.ok) {
                    rhxAuthTry = 0
                    _rhxAuthFailed.value = false
                    lastRhxCommand?.let { cmd -> scope.launch { sendFramesSuspend(listOf(cmd), 0L, false) } }
                } else if (rhxAuthTry < rhxCandidates().size) {
                    lastRhxCommand?.let { cmd -> scope.launch { sendFramesSuspend(listOf(cmd), 0L, false) } }
                } else {
                    rhxAuthTry = 0
                    _rhxAuthFailed.value = true
                }
            }
            is RhxRxEvent.MtuNegotiated -> {
                rhxChunk = ev.chunkSize.coerceIn(20, 500)
                rhxCmdWithResp = ev.cmdWriteWithResp
                rhxDataWithResp = ev.dataWriteWithResp
                log("RHX: MTU negociado chunk=$rhxChunk cmdResp=$rhxCmdWithResp dataResp=$rhxDataWithResp")
            }
            is RhxRxEvent.FragmentRequest -> {
                val up = rhxUpload
                if (up == null) {
                    log("RHX: fragmento solicitado sin carga activa")
                } else {
                    val end = (ev.offset + ev.length).coerceAtMost(up.payload.size)
                    val start = ev.offset.coerceIn(0, end)
                    val slice = up.payload.copyOfRange(start, end)
                    log("RHX: enviando fragmento offset=$start len=${slice.size} / total=${up.payload.size}")
                    scope.launch {
                        sendFramesSuspend(listOf(RhxProtocol.packageDataFragment(slice, ev.offset, slice.size)), 0L, false)
                    }
                }
            }
            is RhxRxEvent.UploadProgress -> {
                log("RHX: progreso ${ev.current}/${ev.total}")
                if (ev.total > 0) {
                    rhxUpload?.onProgress?.invoke((ev.current.toFloat() / ev.total.toFloat()).coerceIn(0f, 0.99f))
                }
            }
            is RhxRxEvent.UploadFinished -> {
                log("RHX: carga finalizada ok=${ev.success} (0x${"%02X".format(ev.status)})")
                scope.launch { sendFramesSuspend(listOf(RhxProtocol.completeConfirm()), 0L, false) }
                if (ev.success) rhxUpload?.onProgress?.invoke(1f)
                rhxUpload?.done?.complete(ev.success)
            }
            else -> Unit
        }
    }

    /** Carga controlada por el controlador: `78 E1` → `81 DC 02` (pull) → `81 DC 04`. */
    suspend fun uploadRhxProgram(payload: ByteArray, onProgress: ((Float) -> Unit)? = null): Boolean {
        if (rhxUpload != null) {
            log("RHX: ya hay una carga en curso, esperando a que termine")
            return false
        }
        val up = RhxUpload(payload, onProgress)
        rhxUpload = up
        try {
            log("RHX: iniciando carga (78 E1), payload=${payload.size}B")
            val ok = sendFramesSuspend(listOf(RhxProtocol.clean(payload)), 0L, false)
            if (!ok) return false
            return withTimeoutOrNull(90_000L) { up.done.await() } ?: false
        } finally {
            rhxUpload = null
        }
    }

    suspend fun sendRhxFragmentsWithAck(
        fragments: List<ByteArray>,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null
    ): Boolean {
        if (fragments.isEmpty()) return false
        val gen = writeGeneration.get()
        for ((idx, frag) in fragments.withIndex()) {
            if (writeGeneration.get() != gen) return false
            val deferred = CompletableDeferred<RhxRxEvent>()
            pendingRhxAck = deferred
            val ok = sendFramesInternal(
                frames = listOf(frag),
                interFrameDelayMs = 0L,
                useWriteWithResponse = true,
                expectedGen = gen,
                onProgress = null
            )
            if (!ok) {
                pendingRhxAck = null
                return false
            }
            withTimeoutOrNull(1200L) { deferred.await() }
            pendingRhxAck = null
            onProgress?.invoke(idx + 1, fragments.size)
        }
        return true
    }

    suspend fun readMemory0x80F0(address: Long, size: Int): ByteArray? {
        if (_connectionState.value != ConnectionState.READY || _protocolKind.value != LedProtocolKind.IPIXEL) {
            log("0x80F0 omitido: estado=${_connectionState.value} proto=${_protocolKind.value}")
            return null
        }
        val clamped = size.coerceIn(1, 240)
        val pkt = byteArrayOf(
            0x0A, 0x00,
            0xF0.toByte(), 0x80.toByte(),
            (address and 0xFF).toByte(),
            ((address ushr 8) and 0xFF).toByte(),
            ((address ushr 16) and 0xFF).toByte(),
            ((address ushr 24) and 0xFF).toByte(),
            (clamped and 0xFF).toByte(),
            ((clamped ushr 8) and 0xFF).toByte()
        )
        val deferred = CompletableDeferred<ByteArray>()
        pendingMemRead = deferred
        log("TX 0x80F0 addr=0x${address.toString(16)} size=$clamped")
        val ok = sendFramesSuspend(
            frames = listOf(pkt),
            interFrameDelayMs = 0L,
            useWriteWithResponse = true
        )
        if (!ok) {
            pendingMemRead = null
            log("TX 0x80F0 falló al escribir en FA02")
            return null
        }
        val res = withTimeoutOrNull(3_000L) { deferred.await() }
        pendingMemRead = null
        if (res == null) log("Timeout esperando respuesta 0x80F0 en FA03")
        return res
    }

    suspend fun queryModInfo0x82F0(): ByteArray? {
        if (_connectionState.value != ConnectionState.READY || _protocolKind.value != LedProtocolKind.IPIXEL) {
            return null
        }
        val pkt = byteArrayOf(0x04, 0x00, 0xF0.toByte(), 0x82.toByte())
        val deferred = CompletableDeferred<ByteArray>()
        pendingMemRead = deferred
        val ok = sendFramesSuspend(
            frames = listOf(pkt),
            interFrameDelayMs = 0L,
            useWriteWithResponse = true
        )
        if (!ok) {
            pendingMemRead = null
            return null
        }
        val res = withTimeoutOrNull(3_000L) { deferred.await() }
        pendingMemRead = null
        return res
    }

    suspend fun sendMcuEffect0x83F0(fxId: Int): Boolean {
        if (_connectionState.value != ConnectionState.READY || _protocolKind.value != LedProtocolKind.IPIXEL) {
            return false
        }
        val pkt = byteArrayOf(0x05, 0x00, 0xF0.toByte(), 0x83.toByte(), (fxId and 0xFF).toByte())
        return sendFramesSuspend(
            frames = listOf(pkt),
            interFrameDelayMs = 0L,
            useWriteWithResponse = false
        )
    }

    suspend fun dumpMemory0x80F0(
        startAddress: Long,
        totalSize: Int,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ByteArray? {
        val chunk = (currentMtu - 7).coerceIn(16, 200)
        val out = java.io.ByteArrayOutputStream(totalSize)
        var offset = 0
        while (offset < totalSize) {
            val n = minOf(chunk, totalSize - offset)
            var part: ByteArray? = null
            for (attempt in 1..3) {
                part = readMemory0x80F0(startAddress + offset, n)
                if (part != null) break
                delay(150L)
            }
            if (part == null) return null
            out.write(part)
            offset += part.size
            onProgress(offset, totalSize)
        }
        return out.toByteArray()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
