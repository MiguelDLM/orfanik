package com.openloy.led.ota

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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.ArrayDeque
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OtaPhase {
    IDLE,
    DOWNLOADING,
    CONNECTING,
    AUTH,
    LOADER,
    RECONNECTING,
    FIRMWARE,
    DONE,
    ERROR
}

data class OtaUiState(
    val phase: OtaPhase = OtaPhase.IDLE,
    val title: String = "",
    val progress: Float = 0f,
    val statusText: String = "",
    val errorMessage: String? = null
) {
    val isActive: Boolean
        get() = phase != OtaPhase.IDLE && phase != OtaPhase.DONE && phase != OtaPhase.ERROR
}

@SuppressLint("MissingPermission")
class JlOtaManager(private val context: Context) {

    companion object {
        private const val TAG = "JlOtaManager"
        private val UUID_SERVICE_AE00 = UUID.fromString("0000ae00-0000-1000-8000-00805f9b34fb")
        private val UUID_CHAR_AE01 = UUID.fromString("0000ae01-0000-1000-8000-00805f9b34fb")
        private val UUID_CHAR_AE02 = UUID.fromString("0000ae02-0000-1000-8000-00805f9b34fb")
        private val UUID_CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val handler = Handler(Looper.getMainLooper())
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val btAdapter: BluetoothAdapter? = btManager.adapter

    private val _state = MutableStateFlow(OtaUiState())
    val state: StateFlow<OtaUiState> = _state.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var ae01: BluetoothGattCharacteristic? = null
    private var payloadSize = 20
    private var writing = false
    private var ota: JlOta? = null
    private var ufwBytes: ByteArray = ByteArray(0)
    private var targetTitle: String = ""
    private var searching = false
    private var finished = false

    private val txQueue = ArrayDeque<ByteArray>()
    private var activeScanCallback: ScanCallback? = null
    private var timeoutRunnable: Runnable? = null

    fun setDownloadingState(title: String) {
        targetTitle = title
        _state.value = OtaUiState(
            phase = OtaPhase.DOWNLOADING,
            title = title,
            progress = 0f,
            statusText = "Descargando y verificando SHA-256…"
        )
    }

    fun setError(title: String, msg: String) {
        Log.e(TAG, "OTA error [$title]: $msg")
        _state.value = OtaUiState(
            phase = OtaPhase.ERROR,
            title = title,
            progress = 0f,
            statusText = msg,
            errorMessage = msg
        )
    }

    fun reset() {
        handler.post {
            cleanupGatt()
            _state.value = OtaUiState()
        }
    }

    fun startOta(deviceAddress: String, ufw: ByteArray, title: String) {
        handler.post {
            val adapter = btAdapter
            if (adapter == null) {
                setError(title, "Bluetooth no disponible")
                return@post
            }
            cleanupGatt()
            ufwBytes = ufw
            targetTitle = title
            finished = false
            searching = false
            Log.i(TAG, "Starting OTA '$title' (${ufw.size} B) on $deviceAddress")
            _state.value = OtaUiState(
                phase = OtaPhase.CONNECTING,
                title = title,
                progress = 0.02f,
                statusText = "Conectando a canal OTA (AE00)…"
            )
            connectDevice(adapter.getRemoteDevice(deviceAddress))
        }
    }

    private fun kickTimeout(ms: Long = 20_000L) {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            if (!finished) {
                setError(targetTitle, "Timeout esperando respuesta OTA")
                cleanupGatt()
            }
        }
        timeoutRunnable = r
        handler.postDelayed(r, ms)
    }

    private fun connectDevice(device: BluetoothDevice) {
        txQueue.clear()
        writing = false
        payloadSize = 20
        kickTimeout(20_000L)

        val session = JlOta(ufwBytes, object : JlOta.Link {
            override fun write(bytes: ByteArray) {
                enqueueChunks(bytes)
            }

            override fun progress(stage: Int, done: Long, total: Long) {
                kickTimeout(20_000L)
                val frac = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                when (stage) {
                    JlOta.STAGE_AUTH -> {
                        Log.i(TAG, "Stage: AUTH")
                        _state.value = _state.value.copy(
                            phase = OtaPhase.AUTH,
                            progress = 0.05f,
                            statusText = "Autenticando (SAFER+ E1)…"
                        )
                    }
                    JlOta.STAGE_LOADER -> {
                        if (done == 0L || done == total) Log.i(TAG, "Stage: LOADER $done/$total")
                        _state.value = _state.value.copy(
                            phase = OtaPhase.LOADER,
                            progress = 0.05f + frac * 0.20f,
                            statusText = "Fase 1/2: Subiendo loader OTA (${(frac * 100).toInt()}%)…"
                        )
                    }
                    JlOta.STAGE_FIRMWARE -> {
                        if (done == 0L || done == total) Log.i(TAG, "Stage: FIRMWARE $done/$total")
                        _state.value = _state.value.copy(
                            phase = OtaPhase.FIRMWARE,
                            progress = 0.30f + frac * 0.68f,
                            statusText = "Fase 2/2: Flasheando firmware (${(frac * 100).toInt()}%)…"
                        )
                    }
                }
            }

            override fun reconnect(byAdvertisement: Boolean, bleAddress: ByteArray?) {
                Log.i(TAG, "Stage: RECONNECT byAdv=$byAdvertisement")
                searching = true
                kickTimeout(60_000L)
                _state.value = _state.value.copy(
                    phase = OtaPhase.RECONNECTING,
                    progress = 0.26f,
                    statusText = "Reiniciando en modo JLOTA… buscando dispositivo"
                )
                handler.postDelayed({
                    if (searching && !finished) {
                        closeOnlyGatt()
                        scanAndReconnectLoader(bleAddress)
                    }
                }, 2800L)
            }

            override fun done() {
                Log.i(TAG, "OTA DONE!")
                timeoutRunnable?.let { handler.removeCallbacks(it) }
                handler.postDelayed({
                    finished = true
                    _state.value = _state.value.copy(
                        phase = OtaPhase.DONE,
                        progress = 1f,
                        statusText = "¡Firmware instalado! La gorra se está reiniciando."
                    )
                    cleanupGatt()
                }, 1500L)
            }

            override fun failed(reason: Int, code: Int) {
                val curPhase = _state.value.phase
                val curPct = (_state.value.progress * 100).toInt()
                val ranges = ota?.readRangesSummary().orEmpty()
                Log.e(TAG, "OTA FAILED phase=$curPhase pct=$curPct% reason=$reason code=$code ranges=[$ranges]")
                val baseMsg = when (reason) {
                    JlOta.FAIL_AUTH -> "Error de autenticación RCSP ($code)"
                    JlOta.FAIL_REFUSED -> "Dispositivo rechazó OTA (código $code, ¿batería baja?)"
                    JlOta.FAIL_RESULT -> "Error de verificación flash ($code)"
                    JlOta.FAIL_RANGE -> "Rango UFW inválido ($code)"
                    else -> "Error OTA (razón=$reason, código=$code)"
                }
                val msg = "[$curPhase ${curPct}%] $baseMsg\n[$ranges]"
                finished = true
                setError(targetTitle, msg)
                cleanupGatt()
            }
        })
        ota = session

        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, false, gattCallback)
        }
    }

    private fun scanAndReconnectLoader(bleAddress: ByteArray?) {
        val scanner = btAdapter?.bluetoothLeScanner
        if (scanner == null) {
            setError(targetTitle, "Escáner BLE no disponible para reconectar JLOTA")
            cleanupGatt()
            return
        }
        val targetMac = bleAddress?.joinToString(":") { "%02X".format(it) }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = dev.name.orEmpty()
                val mfg = result.scanRecord?.getManufacturerSpecificData(0x05D6)
                val hasAtolj = mfg != null && mfg.decodeToString().contains("ATOLJ")
                val matchesName = name.contains("JLOTA", ignoreCase = true)
                val matchesMac = targetMac != null && dev.address.equals(targetMac, ignoreCase = true)
                if (matchesName || hasAtolj || matchesMac) {
                    handler.post {
                        if (!searching || finished) return@post
                        searching = false
                        try { scanner.stopScan(this) } catch (_: Throwable) {}
                        activeScanCallback = null
                        Log.i(TAG, "Found JLOTA loader: ${dev.name} (${dev.address})")
                        connectDevice(dev)
                    }
                }
            }
        }
        activeScanCallback = cb
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, cb)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                if (g != gatt || finished) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.i(TAG, "GATT connected, requesting MTU 247")
                    g.requestMtu(247)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.w(TAG, "GATT disconnected status=$status searching=$searching")
                    if (!searching &&
                        _state.value.phase != OtaPhase.DONE &&
                        _state.value.phase != OtaPhase.ERROR &&
                        _state.value.phase != OtaPhase.IDLE
                    ) {
                        finished = true
                        setError(targetTitle, "Desconexión BLE inesperada durante OTA (status=$status)")
                        cleanupGatt()
                    }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            handler.post {
                if (g != gatt || finished) return@post
                payloadSize = if (status == BluetoothGatt.GATT_SUCCESS && newMtu > 23) (newMtu - 3).coerceIn(20, 244) else 20
                Log.i(TAG, "MTU=$newMtu -> payloadSize=$payloadSize, discovering services")
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post {
                if (g != gatt || finished) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finished = true
                    setError(targetTitle, "Error descubriendo servicios GATT ($status)")
                    cleanupGatt()
                    return@post
                }
                val svc = g.getService(UUID_SERVICE_AE00)
                val tx = svc?.getCharacteristic(UUID_CHAR_AE01)
                val rx = svc?.getCharacteristic(UUID_CHAR_AE02)
                if (tx == null || rx == null) {
                    finished = true
                    setError(targetTitle, "El dispositivo no expone servicio OTA AE00/AE01/AE02")
                    cleanupGatt()
                    return@post
                }
                ae01 = tx
                g.setCharacteristicNotification(rx, true)
                val cccd = rx.getDescriptor(UUID_CCCD)
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(cccd)
                    }
                } else {
                    ota?.start()
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            handler.post {
                if (g != gatt || finished) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Log.i(TAG, "AE02 notifications enabled, starting JlOta")
                    ota?.start()
                } else {
                    finished = true
                    setError(targetTitle, "Error activando notificaciones AE02 ($status)")
                    cleanupGatt()
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val value = characteristic.value?.clone() ?: return
            handler.post {
                if (g != gatt || finished) return@post
                ota?.received(value)
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            val copy = value.clone()
            handler.post {
                if (g != gatt || finished) return@post
                ota?.received(copy)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                if (g != gatt || finished) return@post
                writing = false
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(TAG, "AE01 write callback status=$status")
                }
                drainTxQueue()
            }
        }
    }

    private fun enqueueChunks(bytes: ByteArray) {
        var off = 0
        while (off < bytes.size) {
            val end = minOf(off + payloadSize, bytes.size)
            txQueue.addLast(bytes.copyOfRange(off, end))
            off = end
        }
        if (!writing) drainTxQueue()
    }

    private fun drainTxQueue() {
        if (writing || finished) return
        val g = gatt ?: return
        val ch = ae01 ?: return
        val next = txQueue.pollFirst() ?: return
        writing = true
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, next, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            @Suppress("DEPRECATION")
            ch.value = next
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
        if (!ok) {
            writing = false
            txQueue.addFirst(next)
            handler.postDelayed({ drainTxQueue() }, 20L)
        }
    }

    private fun closeOnlyGatt() {
        txQueue.clear()
        writing = false
        try { gatt?.disconnect() } catch (_: Throwable) {}
        try { gatt?.close() } catch (_: Throwable) {}
        gatt = null
        ae01 = null
        ota = null
    }

    private fun cleanupGatt() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
        searching = false
        activeScanCallback?.let { cb ->
            try { btAdapter?.bluetoothLeScanner?.stopScan(cb) } catch (_: Throwable) {}
            activeScanCallback = null
        }
        closeOnlyGatt()
    }
}
