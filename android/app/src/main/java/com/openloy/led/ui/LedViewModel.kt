package com.openloy.led.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openloy.led.ble.ConnectionState
import com.openloy.led.ble.DiscoveredWifiPanel
import com.openloy.led.ble.LedProtocolKind
import com.openloy.led.ble.LoyBleManager
import com.openloy.led.ble.RhxWifiClient
import com.openloy.led.ble.ScannedLedDevice
import com.openloy.led.protocol.DevInfo
import com.openloy.led.protocol.GameId
import com.openloy.led.protocol.GameOpt
import com.openloy.led.protocol.Gif89Encoder
import com.openloy.led.protocol.IPixelProtocol
import com.openloy.led.protocol.LoyProgramBuilder
import com.openloy.led.protocol.LoyProtocol
import com.openloy.led.protocol.LoyRxEvent
import com.openloy.led.protocol.ParamDev
import com.openloy.led.protocol.RhxProgramBuilder
import com.openloy.led.protocol.RhxProtocol
import com.openloy.led.protocol.TextScrollMode
import com.openloy.led.protocol.YstpEncoder
import com.openloy.led.ota.JlOtaManager
import com.openloy.led.ota.OtaPhase
import com.openloy.led.ota.OtaUiState
import com.openloy.led.store.FirmwareStoreItem
import com.openloy.led.store.FirmwareStoreRepository
import com.openloy.led.store.StoreItem
import com.openloy.led.store.StoreRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.UUID

data class DeviceCapabilities(
    val formFactorLabel: String,
    val supportsHardwareGames: Boolean,
    val supportsProgramSlots: Boolean,
    val supportsMirror: Boolean,
    val supportsRhythm: Boolean,
    val supportsQrCode: Boolean,
    val supportsAc635nFirmware: Boolean,
    val supportsRhxWifiConfig: Boolean,
    val supportsExtendedClocks: Boolean,
    val availableRotations: List<Int>
)

class LedViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("open_loy_prefs", Context.MODE_PRIVATE)
    private val ble = LoyBleManager(application.applicationContext).also {
        it.rhxPassword = prefs.getString("rhx_pwd", null)
    }
    val rhxAuthFailed = ble.rhxAuthFailed
    fun setRhxPassword(pwd: String) {
        prefs.edit().putString("rhx_pwd", pwd.trim()).apply()
        ble.applyRhxPassword(pwd.trim())
    }
    private val rhxWifi = RhxWifiClient()
    private val protocol = LoyProtocol()
    private val programBuilder = LoyProgramBuilder(protocol)
    private val storeRepo = StoreRepository(application.applicationContext)
    private val firmwareRepo = FirmwareStoreRepository()
    private val otaManager = JlOtaManager(application.applicationContext)

    private val _storeItems = MutableStateFlow<List<StoreItem>>(emptyList())
    val storeItems: StateFlow<List<StoreItem>> = _storeItems.asStateFlow()

    private val _firmwareItems = MutableStateFlow<List<FirmwareStoreItem>>(emptyList())
    val firmwareItems: StateFlow<List<FirmwareStoreItem>> = _firmwareItems.asStateFlow()

    private val _firmwareLoading = MutableStateFlow(false)
    val firmwareLoading: StateFlow<Boolean> = _firmwareLoading.asStateFlow()

    private val _firmwareError = MutableStateFlow<String?>(null)
    val firmwareError: StateFlow<String?> = _firmwareError.asStateFlow()

    val otaState: StateFlow<OtaUiState> = otaManager.state

    private val _memReadPreview = MutableStateFlow<String?>(null)
    val memReadPreview: StateFlow<String?> = _memReadPreview.asStateFlow()

    private val _memReadBusy = MutableStateFlow(false)
    val memReadBusy: StateFlow<Boolean> = _memReadBusy.asStateFlow()

    private val _memDumpProgress = MutableStateFlow<Float?>(null)
    val memDumpProgress: StateFlow<Float?> = _memDumpProgress.asStateFlow()

    private val _storeLoading = MutableStateFlow(false)
    val storeLoading: StateFlow<Boolean> = _storeLoading.asStateFlow()

    private val _storeError = MutableStateFlow<String?>(null)
    val storeError: StateFlow<String?> = _storeError.asStateFlow()

    private val _storeCachedIds = MutableStateFlow<Set<String>>(storeRepo.cachedIds())
    val storeCachedIds: StateFlow<Set<String>> = _storeCachedIds.asStateFlow()

    val isScanning: StateFlow<Boolean> = ble.isScanning
    val devices: StateFlow<List<ScannedLedDevice>> = ble.devices
    private val _wifiPanels = MutableStateFlow<List<DiscoveredWifiPanel>>(emptyList())
    val wifiPanels: StateFlow<List<DiscoveredWifiPanel>> = _wifiPanels.asStateFlow()
    private val _wifiScanning = MutableStateFlow(false)
    val wifiScanning: StateFlow<Boolean> = _wifiScanning.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()
    private val _connectedDeviceAddress = MutableStateFlow<String?>(null)
    val connectedDeviceAddress: StateFlow<String?> = _connectedDeviceAddress.asStateFlow()
    private val _protocolKind = MutableStateFlow(LedProtocolKind.UNKNOWN)
    val protocolKind: StateFlow<LedProtocolKind> = _protocolKind.asStateFlow()
    val ipixelDeviceInfo: StateFlow<IPixelProtocol.IPixelDeviceInfo?> = ble.ipixelDeviceInfo

    private val _uploadProgress = MutableStateFlow<Float?>(null)
    val uploadProgress: StateFlow<Float?> = _uploadProgress.asStateFlow()

    private val _drawPixels = MutableStateFlow(IntArray(32 * 16))
    val drawPixels: StateFlow<IntArray> = _drawPixels.asStateFlow()

    private val _drawWidth = MutableStateFlow(32)
    val drawWidth: StateFlow<Int> = _drawWidth.asStateFlow()

    private val _drawHeight = MutableStateFlow(16)
    val drawHeight: StateFlow<Int> = _drawHeight.asStateFlow()

    private val undoStack = ArrayDeque<IntArray>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _devInfo = MutableStateFlow<DevInfo?>(null)
    val devInfo: StateFlow<DevInfo?> = _devInfo.asStateFlow()

    private val _paramDev = MutableStateFlow<ParamDev?>(null)
    val paramDev: StateFlow<ParamDev?> = _paramDev.asStateFlow()

    private val _isPowerOn = MutableStateFlow(true)
    val isPowerOn: StateFlow<Boolean> = _isPowerOn.asStateFlow()

    private val _brightness = MutableStateFlow(15)
    val brightness: StateFlow<Int> = _brightness.asStateFlow()
    private var brightnessJob: Job? = null
    private var lastBrightnessSentAtMs: Long = 0L

    private val _rotation = MutableStateFlow(0)
    val rotation: StateFlow<Int> = _rotation.asStateFlow()

    private val _mirror = MutableStateFlow(false)
    val mirror: StateFlow<Boolean> = _mirror.asStateFlow()

    private val _gameScore = MutableStateFlow(0L)
    val gameScore: StateFlow<Long> = _gameScore.asStateFlow()

    private val _activeGame = MutableStateFlow<GameId?>(null)
    val activeGame: StateFlow<GameId?> = _activeGame.asStateFlow()

    private val _activeAnimationId = MutableStateFlow<String?>(null)
    val activeAnimationId: StateFlow<String?> = _activeAnimationId.asStateFlow()

    /** Velocidad de animación global (1 = muy lento, 5 = normal, 10 = rápido). */
    private val _animationSpeed = MutableStateFlow(4)
    val animationSpeed: StateFlow<Int> = _animationSpeed.asStateFlow()
    private var rhxLiveDrawJob: Job? = null

    private val _timerPaused = MutableStateFlow(false)
    val timerPaused: StateFlow<Boolean> = _timerPaused.asStateFlow()
    private var timerMode: String? = null // "stopwatch" | "timer"
    private var timerStartMs: Long = 0L
    private var timerTargetMs: Long = 0L
    private var timerFrozenSec: Long = 0L
    private var timerAccentColor: Int = 0x00E5FF
    private var timerLabelText: String = ""
    private var timerLabelOnTop: Boolean = true

    fun setAnimationSpeed(value: Int) {
        _animationSpeed.value = value.coerceIn(1, 10)
    }

    private fun effectiveFrameDelayMs(baseFps: Int): Int {
        val factor = when (_animationSpeed.value) {
            1 -> 4.0f
            2 -> 3.0f
            3 -> 2.2f
            4 -> 1.5f
            5 -> 1.0f
            6 -> 0.85f
            7 -> 0.72f
            8 -> 0.6f
            9 -> 0.5f
            else -> 0.4f
        }
        return ((1000f / baseFps.coerceAtLeast(1)) * factor).toInt().coerceIn(50, 1500)
    }

    private val _chainItems = MutableStateFlow<List<ChainItem>>(
        listOf(
            ChainItem.AnimationStep(
                id = "seed_1",
                presetId = "rainbow_wave",
                title = "Onda Arcoíris",
                badge = "🌈",
                durationSec = 4,
                effect = LedEffectModifier.NONE
            ),
            ChainItem.TextStep(
                id = "seed_2",
                text = "HOLA LED",
                font = LedFont.PIXEL_3X5,
                colorRgb = 0x00E5FF,
                durationSec = 5,
                effect = LedEffectModifier.BLINK
            ),
            ChainItem.AnimationStep(
                id = "seed_3",
                presetId = "pac_chase",
                title = "Pac-Chase",
                badge = "👾",
                durationSec = 5,
                effect = LedEffectModifier.NONE
            )
        )
    )
    val chainItems: StateFlow<List<ChainItem>> = _chainItems.asStateFlow()

    private val _activeChainStepIndex = MutableStateFlow<Int?>(null)
    val activeChainStepIndex: StateFlow<Int?> = _activeChainStepIndex.asStateFlow()

    private val _savedTexts = MutableStateFlow<List<String>>(loadSavedTexts())
    val savedTexts: StateFlow<List<String>> = _savedTexts.asStateFlow()

    private val _slotNames = MutableStateFlow<Map<Int, String>>(loadSlotNames())
    val slotNames: StateFlow<Map<Int, String>> = _slotNames.asStateFlow()

    private val _slotPreviews = MutableStateFlow<Map<Int, IntArray>>(loadSlotPreviews())
    val slotPreviews: StateFlow<Map<Int, IntArray>> = _slotPreviews.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _batteryLabel = MutableStateFlow<String?>(null)
    val batteryLabel: StateFlow<String?> = _batteryLabel.asStateFlow()

    private val _autoReconnect = MutableStateFlow(prefs.getBoolean("auto_reconnect", true))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect.asStateFlow()

    private val _lastDeviceLabel = MutableStateFlow(
        prefs.getString("last_device_address", null)?.let { addr ->
            val name = prefs.getString("last_device_name", null) ?: "Orfanik"
            "$name ($addr)"
        }
    )
    val lastDeviceLabel: StateFlow<String?> = _lastDeviceLabel.asStateFlow()

    private var reconnectJob: Job? = null
    private var batteryPollJob: Job? = null
    private var manualDisconnect: Boolean = false

    private val _isRhythmActive = MutableStateFlow(false)
    val isRhythmActive: StateFlow<Boolean> = _isRhythmActive.asStateFlow()

    private val _rhythmLevels = MutableStateFlow(IntArray(11))
    val rhythmLevels: StateFlow<IntArray> = _rhythmLevels.asStateFlow()

    private var liveLoopJob: Job? = null

    init {
        viewModelScope.launch {
            ble.rxEvents.collect { event ->
                when (event) {
                    is LoyRxEvent.DeviceInfoAck -> _devInfo.value = event.info
                    is LoyRxEvent.ParamDevAck -> {
                        _paramDev.value = event.param
                        resizeDrawCanvasIfNeeded(event.param.width, event.param.height)
                    }
                    is LoyRxEvent.PowerAck -> _isPowerOn.value = event.isOn
                    is LoyRxEvent.LightAck -> _brightness.value = (event.value.coerceIn(1, 15) * 100 / 15).coerceIn(1, 100)
                    is LoyRxEvent.RotateAck -> _rotation.value = event.degrees
                    is LoyRxEvent.MirrorAck -> _mirror.value = event.enabled
                    is LoyRxEvent.GameScoreUpload -> _gameScore.value = event.score.score
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            rhxWifi.isConnected.collect { wifiOn ->
                if (wifiOn) {
                    val ip = rhxWifi.connectedIp.value ?: RhxProtocol.DEFAULT_AP_IP
                    _connectionState.value = ConnectionState.READY
                    _protocolKind.value = LedProtocolKind.RHXPLUS
                    _connectedDeviceName.value = "Mochila RHXPlus"
                    _connectedDeviceAddress.value = "$ip:${RhxProtocol.TCP_PORT}"
                } else if (ble.connectionState.value == ConnectionState.DISCONNECTED) {
                    _connectionState.value = ConnectionState.DISCONNECTED
                    _protocolKind.value = LedProtocolKind.UNKNOWN
                    _connectedDeviceName.value = null
                    _connectedDeviceAddress.value = null
                }
            }
        }
        viewModelScope.launch {
            ble.connectionState.collect { state ->
                if (!rhxWifi.isConnected.value) {
                    _connectionState.value = state
                    _protocolKind.value = if (state == ConnectionState.READY) ble.protocolKind.value else LedProtocolKind.UNKNOWN
                    _connectedDeviceName.value = ble.connectedDeviceName.value
                    _connectedDeviceAddress.value = ble.connectedDeviceAddress.value
                }
                if (state == ConnectionState.READY) {
                    manualDisconnect = false
                    reconnectJob?.cancel()
                    reconnectJob = null
                    val addr = ble.connectedDeviceAddress.value
                    val name = ble.connectedDeviceName.value
                    if (!addr.isNullOrBlank()) {
                        prefs.edit()
                            .putString("last_device_type", "ble")
                            .putString("last_device_address", addr)
                            .putString("last_device_name", name ?: "Orfanik")
                            .apply()
                        _lastDeviceLabel.value = "${name ?: "Orfanik"} ($addr)"
                    }
                    refreshDeviceInfo()
                    batteryPollJob?.cancel()
                    if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                        batteryPollJob = viewModelScope.launch {
                            kotlinx.coroutines.delay(600)
                            while (ble.connectionState.value == ConnectionState.READY &&
                                ble.protocolKind.value == LedProtocolKind.IPIXEL
                            ) {
                                refreshModBattery()
                                kotlinx.coroutines.delay(30_000)
                            }
                        }
                    }
                } else if (state == ConnectionState.DISCONNECTED && !rhxWifi.isConnected.value) {
                    batteryPollJob?.cancel()
                    batteryPollJob = null
                    stopActiveLoop()
                    _devInfo.value = null
                    _paramDev.value = null
                    _activeGame.value = null
                    _batteryLabel.value = null
                    scheduleAutoReconnectIfNeeded()
                }
            }
        }
    }

    private fun loadSlotNames(): Map<Int, String> {
        val raw = prefs.getString("slot_names_json", null) ?: return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    k.toIntOrNull()?.let { put(it, obj.getString(k)) }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun loadSlotPreviews(): Map<Int, IntArray> = buildMap {
        (1..5).forEach { slot ->
            val b64 = prefs.getString("slot_preview_$slot", null) ?: return@forEach
            runCatching {
                val raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                val bb = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                IntArray(raw.size / 4) { bb.int }
            }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { put(slot, it) }
        }
    }

    private fun updateSlotInfo(slot: Int, label: String, preview: IntArray? = null) {
        val updated = _slotNames.value.toMutableMap().apply { put(slot, label) }
        _slotNames.value = updated
        val obj = org.json.JSONObject().apply {
            updated.forEach { (k, v) -> put(k.toString(), v) }
        }
        val ed = prefs.edit().putString("slot_names_json", obj.toString())
        if (preview != null && preview.isNotEmpty()) {
            val prevMap = _slotPreviews.value.toMutableMap().apply { put(slot, preview) }
            _slotPreviews.value = prevMap
            val bb = java.nio.ByteBuffer.allocate(preview.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            preview.forEach { bb.putInt(it) }
            val b64 = android.util.Base64.encodeToString(bb.array(), android.util.Base64.NO_WRAP)
            ed.putString("slot_preview_$slot", b64)
        }
        ed.apply()
    }

    fun savePresetToSlot(
        preset: LedAnimationPreset,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        border: LedBorderStyle = LedBorderStyle.NONE,
        slot: Int
    ) {
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        liveLoopJob = viewModelScope.launch {
            _uploadProgress.value = 0f
            val frames = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val count = preset.frameCount.coerceIn(1, 24)
                (0 until count).map { t ->
                    val base = preset.renderFrame(t, w, h)
                    val eff = PixelLibrary.applyEffectModifier(base, w, h, effect, t)
                    PixelLibrary.quantizeForBatch(eff)
                }
            }
            val gifBytes = PixelLibrary.encodeGif89a(frames, w, h, delayMs = (1000 / preset.fps.coerceAtLeast(1)).coerceAtLeast(80))
            if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                val pkts = IPixelProtocol.buildChannelMediaFrames(
                    mediaBytes = gifBytes,
                    type = IPixelProtocol.TYPE_GIF,
                    slot = slot,
                    saveToChannel = true
                )
                val ok = ble.sendIpMediaWithAck(pkts) { sent, total ->
                    _uploadProgress.value = sent.toFloat() / total.toFloat()
                }
                _uploadProgress.value = null
                if (ok) {
                    updateSlotInfo(slot, preset.name, frames.firstOrNull())
                    notifyStatus("${preset.name} guardado en Botón $slot")
                } else {
                    notifyStatus("Error guardando en Botón $slot")
                }
            } else {
                _uploadProgress.value = null
                notifyStatus("Guardado disponible en pantallas iPixel")
            }
        }
    }

    private fun loadSavedTexts(): List<String> {
        val raw = prefs.getString("saved_texts", null)
            ?: return listOf("HOLA LED", "🔥 FIESTA 🔥", "🚀 ORFANIK", "😎 COOL")
        return raw.split("\n")
            .filter { it.isNotBlank() }
            .map { if (it == "🚀 OPEN LOY") "🚀 ORFANIK" else it }
    }

    fun saveFavoriteText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val updated = (listOf(trimmed) + _savedTexts.value.filterNot { it == trimmed }).take(12)
        _savedTexts.value = updated
        prefs.edit().putString("saved_texts", updated.joinToString("\n")).apply()
        notifyStatus("Frase guardada en favoritos")
    }

    fun removeFavoriteText(text: String) {
        val updated = _savedTexts.value.filterNot { it == text }
        _savedTexts.value = updated
        prefs.edit().putString("saved_texts", updated.joinToString("\n")).apply()
    }

    private fun isRhxActive(): Boolean =
        rhxWifi.isConnected.value || _protocolKind.value == LedProtocolKind.RHXPLUS

    fun startScan() = ble.startScan()
    fun stopScan() = ble.stopScan()

    fun scanRhxWifi() {
        if (_wifiScanning.value) return
        _wifiScanning.value = true
        viewModelScope.launch {
            val found = rhxWifi.discoverPanels()
            _wifiPanels.value = found
            _wifiScanning.value = false
            notifyStatus(
                if (found.isEmpty()) "No se encontraron mochilas RHXPlus por Wi-Fi"
                else "${found.size} mochila(s) RHXPlus encontrada(s)"
            )
        }
    }

    fun connectRhxWifi(ip: String) {
        val target = ip.trim().ifEmpty { RhxProtocol.DEFAULT_AP_IP }
        manualDisconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        stopActiveLoop()
        ble.disconnect()
        _connectionState.value = ConnectionState.CONNECTING
        viewModelScope.launch {
            val ok = rhxWifi.connect(target, RhxProtocol.TCP_PORT)
            if (ok) {
                prefs.edit()
                    .putString("last_device_type", "rhx_wifi")
                    .putString("last_wifi_ip", target)
                    .putString("last_device_name", "Mochila RHXPlus")
                    .apply()
                _lastDeviceLabel.value = "Mochila RHXPlus ($target)"
                _paramDev.value = ParamDev(64, 64)
                resizeDrawCanvasIfNeeded(64, 64)
                rhxWifi.sendFrame(RhxProtocol.readVersion())
                rhxWifi.sendFrame(RhxProtocol.syncTime())
                notifyStatus("Conectado a RHXPlus ($target:${RhxProtocol.TCP_PORT})")
            } else {
                _connectionState.value = ConnectionState.DISCONNECTED
                _protocolKind.value = LedProtocolKind.UNKNOWN
                notifyStatus("No se pudo conectar a $target:${RhxProtocol.TCP_PORT}")
            }
        }
    }

    fun setPreviewFormFactor(width: Int, height: Int) {
        if (_connectionState.value != ConnectionState.DISCONNECTED) return
        resizeDrawCanvasIfNeeded(width, height)
        notifyStatus(if (height >= 32) "Vista previa: Mochila ${width}×${height}" else "Vista previa: Gorra ${width}×${height}")
    }

    fun connect(device: ScannedLedDevice) {
        manualDisconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        stopActiveLoop()
        rhxWifi.disconnect()
        ble.connect(device)
    }

    fun disconnect() {
        manualDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        stopActiveLoop()
        rhxWifi.disconnect()
        ble.disconnect()
        _connectionState.value = ConnectionState.DISCONNECTED
        _protocolKind.value = LedProtocolKind.UNKNOWN
        _connectedDeviceName.value = null
        _connectedDeviceAddress.value = null
        _paramDev.value = null
    }

    fun setAutoReconnect(enabled: Boolean) {
        _autoReconnect.value = enabled
        prefs.edit().putBoolean("auto_reconnect", enabled).apply()
        if (!enabled) {
            reconnectJob?.cancel()
            reconnectJob = null
        } else {
            tryAutoConnectIfNeeded()
        }
    }

    fun clearSavedDevice() {
        prefs.edit()
            .remove("last_device_type")
            .remove("last_wifi_ip")
            .remove("last_device_address")
            .remove("last_device_name")
            .apply()
        _lastDeviceLabel.value = null
        reconnectJob?.cancel()
        reconnectJob = null
    }

    fun tryAutoConnectIfNeeded() {
        if (!_autoReconnect.value || manualDisconnect) return
        if (_connectionState.value != ConnectionState.DISCONNECTED) return
        val otaPhase = otaState.value.phase
        if (otaPhase != OtaPhase.IDLE && otaPhase != OtaPhase.DONE && otaPhase != OtaPhase.ERROR) return
        if (prefs.getString("last_device_type", "ble") == "rhx_wifi") {
            val ip = prefs.getString("last_wifi_ip", null) ?: return
            connectRhxWifi(ip)
            return
        }
        val addr = prefs.getString("last_device_address", null) ?: return
        val name = prefs.getString("last_device_name", null)
        ble.connectByAddress(addr, name)
    }

    private fun scheduleAutoReconnectIfNeeded() {
        if (!_autoReconnect.value || manualDisconnect) return
        val otaPhase = otaState.value.phase
        if (otaPhase != OtaPhase.IDLE && otaPhase != OtaPhase.DONE && otaPhase != OtaPhase.ERROR) return
        if (prefs.getString("last_device_type", "ble") == "rhx_wifi") {
            return
        }
        val addr = prefs.getString("last_device_address", null) ?: return
        val name = prefs.getString("last_device_name", null)
        if (reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            val delays = listOf(2000L, 4000L, 8000L, 15000L)
            for (d in delays) {
                delay(d)
                if (manualDisconnect || !_autoReconnect.value) break
                if (_connectionState.value != ConnectionState.DISCONNECTED) break
                ble.connectByAddress(addr, name)
                delay(6000L)
                if (_connectionState.value == ConnectionState.READY) break
            }
        }
    }

    fun stopActiveLoop() {
        liveLoopJob?.cancel()
        liveLoopJob = null
        _activeAnimationId.value = null
        _activeChainStepIndex.value = null
        _isRhythmActive.value = false
        ble.cancelPendingWrites()
    }

    fun capabilitiesFor(kind: LedProtocolKind, w: Int, h: Int): DeviceCapabilities {
        val isLoy = kind == LedProtocolKind.LOY
        val isIpixel = kind == LedProtocolKind.IPIXEL
        val isRhx = kind == LedProtocolKind.RHXPLUS
        val isSquareOrTall = h >= 32
        val label = when {
            isRhx -> "Mochila RHXPlus (${w}×${h})"
            isLoy && isSquareOrTall -> "Mochila LOY (${w}×${h})"
            kind == LedProtocolKind.UNKNOWN -> if (isSquareOrTall) "Vista previa Mochila (${w}×${h})" else "Vista previa Gorra (${w}×${h})"
            !isSquareOrTall && w >= h * 2 -> "Gorra / Banda LED (${w}×${h})"
            isSquareOrTall -> "Mochila / Panel LED (${w}×${h})"
            else -> "Pantalla LED (${w}×${h})"
        }
        return DeviceCapabilities(
            formFactorLabel = label,
            supportsHardwareGames = isLoy && isSquareOrTall,
            supportsProgramSlots = isLoy || isIpixel,
            supportsMirror = isLoy,
            supportsRhythm = isIpixel,
            supportsQrCode = minOf(w, h) >= 21,
            supportsAc635nFirmware = isIpixel || (kind == LedProtocolKind.UNKNOWN && !isSquareOrTall),
            supportsRhxWifiConfig = isRhx,
            supportsExtendedClocks = isSquareOrTall,
            availableRotations = if (!isLoy && w > h) listOf(0, 180) else listOf(0, 90, 180, 270)
        )
    }

    private fun notifyStatus(msg: String) {
        _statusBanner.value = msg
        viewModelScope.launch {
            delay(2500L)
            if (_statusBanner.value == msg) _statusBanner.value = null
        }
    }

    private fun sendRhxCommand(frame: ByteArray) {
        if (rhxWifi.isConnected.value) {
            viewModelScope.launch { rhxWifi.sendFrame(frame) }
        } else {
            ble.sendFrame(frame)
        }
    }

    private fun uploadRhxFrames(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayMs: Int = 100,
        statusMsg: String,
        scrollLeft: Boolean = false,
        showStyleOverride: Int? = null
    ) {
        _uploadProgress.value = 0f
        liveLoopJob = viewModelScope.launch {
            val payload = kotlinx.coroutines.withContext(Dispatchers.Default) {
                RhxProgramBuilder.buildProgramPayload(
                    frames = frames,
                    width = width,
                    height = height,
                    delayMs = delayMs,
                    scrollLeft = scrollLeft,
                    showStyleOverride = showStyleOverride
                )
            }
            val ok = if (rhxWifi.isConnected.value) {
                val fragments = RhxProtocol.fragmentPayload(payload)
                rhxWifi.sendFragmentsWithAck(fragments) { sent, total ->
                    _uploadProgress.value = sent.toFloat() / total.toFloat()
                }
            } else {
                ble.uploadRhxProgram(payload) { _uploadProgress.value = it }
            }
            _uploadProgress.value = null
            notifyStatus(if (ok) statusMsg else "Error enviando trama RHXPlus")
        }
    }

    fun changeRhxWifiSsid(ssid: String) {
        val clean = ssid.trim()
        if (clean.isEmpty() || clean.length > 24) {
            notifyStatus("SSID inválido (1–24 caracteres)")
            return
        }
        sendRhxCommand(RhxProtocol.changeWiFiName(clean))
        notifyStatus("Solicitud de cambio de SSID enviada")
    }

    fun changeRhxWifiPassword(pwd: String) {
        if (pwd.length !in 6..16) {
            notifyStatus("La contraseña Wi-Fi debe tener entre 6 y 16 caracteres")
            return
        }
        sendRhxCommand(RhxProtocol.setWiFiAccessPwd(pwd))
        notifyStatus("Solicitud de cambio de contraseña Wi-Fi enviada")
    }

    fun refreshDeviceInfo() {
        when {
            isRhxActive() -> {
                sendRhxCommand(RhxProtocol.readVersion())
                sendRhxCommand(RhxProtocol.readSetting())
            }
            ble.protocolKind.value == LedProtocolKind.IPIXEL -> {
                ble.sendFrames(listOf(IPixelProtocol.setTime(), IPixelProtocol.getDeviceVersion()), interFrameDelayMs = 80L)
            }
            else -> ble.sendFrame(protocol.getDevInfoAll())
        }
    }

    fun setPower(on: Boolean) {
        stopActiveLoop()
        _isPowerOn.value = on
        when {
            isRhxActive() -> sendRhxCommand(if (on) RhxProtocol.powerOn() else RhxProtocol.powerOff())
            ble.protocolKind.value == LedProtocolKind.IPIXEL -> ble.sendFrame(IPixelProtocol.setPower(on))
            else -> ble.sendFrame(protocol.setPower(on))
        }
    }

    fun setBrightness(percent: Int) {
        val clamped = percent.coerceIn(1, 100)
        if (clamped == _brightness.value) return
        _brightness.value = clamped
        brightnessJob?.cancel()
        brightnessJob = viewModelScope.launch {
            val now = android.os.SystemClock.elapsedRealtime()
            val waitMs = 45L - (now - lastBrightnessSentAtMs)
            if (waitMs > 0) delay(waitMs)
            lastBrightnessSentAtMs = android.os.SystemClock.elapsedRealtime()
            when {
                isRhxActive() -> sendRhxCommand(RhxProtocol.setBrightness(clamped))
                ble.protocolKind.value == LedProtocolKind.IPIXEL -> ble.sendFrame(IPixelProtocol.setBrightness(clamped))
                else -> {
                    val loyLvl = ((clamped * 15 + 50) / 100).coerceIn(1, 15)
                    ble.sendFrame(protocol.setLight(loyLvl))
                }
            }
        }
    }

    fun setRotation(degrees: Int) {
        val normalized = ((degrees % 360) + 360) % 360
        _rotation.value = normalized
        when {
            isRhxActive() -> notifyStatus("Rotación en RHXPlus aplicada al reenviar contenido")
            ble.protocolKind.value == LedProtocolKind.IPIXEL -> ble.sendFrame(IPixelProtocol.setUpsideDown(normalized == 180))
            else -> ble.sendFrame(protocol.setRotate(normalized))
        }
    }

    fun setMirror(enabled: Boolean) {
        _mirror.value = enabled
        if (ble.protocolKind.value == LedProtocolKind.LOY) {
            ble.sendFrame(protocol.setMirror(enabled))
        }
    }

    private fun loySetTimeFrame(): ByteArray {
        val cal = java.util.Calendar.getInstance()
        return protocol.setTime(
            year = cal.get(java.util.Calendar.YEAR),
            month = cal.get(java.util.Calendar.MONTH) + 1,
            day = cal.get(java.util.Calendar.DAY_OF_MONTH),
            hour = cal.get(java.util.Calendar.HOUR_OF_DAY),
            minute = cal.get(java.util.Calendar.MINUTE),
            second = cal.get(java.util.Calendar.SECOND)
        )
    }

    fun syncClock() {
        when {
            isRhxActive() -> sendRhxCommand(RhxProtocol.syncTime())
            ble.protocolKind.value == LedProtocolKind.IPIXEL -> ble.sendFrame(IPixelProtocol.setTime())
            else -> ble.sendFrame(loySetTimeFrame())
        }
        notifyStatus("Hora sincronizada")
    }

    fun enterGraffiti() {
        stopActiveLoop()
        _activeGame.value = GameId.GRAFFITI
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            ble.sendFrame(IPixelProtocol.setDiyMode(IPixelProtocol.DIY_ENTER_NO_CLEAR))
        } else {
            val w = panelWidth()
            val h = panelHeight()
            val clearYstp = YstpEncoder.encodeRgbFrame(w, h, IntArray(w * h), gamma = 1.0f)
            val clearFrames = programBuilder.buildImageProgram(
                mediaBytes = clearYstp,
                width = w,
                height = h,
                idPro = 1,
                saveToFlash = true,
                timeStay = 0
            )
            viewModelScope.launch {
                ble.sendFramesSuspend(clearFrames, interFrameDelayMs = 20L)
                ble.sendFrame(protocol.setGameEnter(GameId.GRAFFITI.id))
            }
        }
    }

    private fun pushUndoSnapshot() {
        undoStack.addLast(_drawPixels.value.copyOf())
        while (undoStack.size > 25) undoStack.removeFirst()
        _canUndo.value = undoStack.isNotEmpty()
    }

    fun undoDraw() {
        if (undoStack.isEmpty()) return
        _drawPixels.value = undoStack.removeLast()
        _canUndo.value = undoStack.isNotEmpty()
        resendDrawCanvas()
    }

    private fun resizeDrawCanvasIfNeeded(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == _drawWidth.value && h == _drawHeight.value) return
        val oldW = _drawWidth.value
        val oldH = _drawHeight.value
        val old = _drawPixels.value
        val next = IntArray(w * h)
        val copyW = minOf(oldW, w)
        val copyH = minOf(oldH, h)
        for (y in 0 until copyH) {
            for (x in 0 until copyW) {
                next[y * w + x] = old[y * oldW + x]
            }
        }
        _drawWidth.value = w
        _drawHeight.value = h
        _drawPixels.value = next
    }

    fun setDrawPixel(x: Int, y: Int, colorRgb: Int, mirrorX: Boolean = false) {
        stopActiveLoop()
        val w = _drawWidth.value
        val h = _drawHeight.value
        if (x !in 0 until w || y !in 0 until h) return

        val coords = mutableListOf<Pair<Int, Int>>()
        val current = _drawPixels.value
        val updated = current.copyOf()

        val idx1 = y * w + x
        if (updated[idx1] != colorRgb) {
            updated[idx1] = colorRgb
            coords.add(x to y)
        }
        if (mirrorX) {
            val mx = (w - 1 - x).coerceIn(0, w - 1)
            val idx2 = y * w + mx
            if (updated[idx2] != colorRgb) {
                updated[idx2] = colorRgb
                coords.add(mx to y)
            }
        }
        if (coords.isEmpty()) return
        _drawPixels.value = updated
        sendRtDrawPoints(colorRgb, coords)
    }

    fun shiftDrawCanvas(dx: Int, dy: Int) {
        stopActiveLoop()
        pushUndoSnapshot()
        val w = _drawWidth.value
        val h = _drawHeight.value
        val old = _drawPixels.value
        val next = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val sx = (x - dx + w) % w
                val sy = (y - dy + h) % h
                next[y * w + x] = old[sy * w + sx]
            }
        }
        _drawPixels.value = next
        sendFullPixels(next, w, h)
    }

    fun floodFillDraw(startX: Int, startY: Int, newColor: Int) {
        stopActiveLoop()
        val w = _drawWidth.value
        val h = _drawHeight.value
        if (startX !in 0 until w || startY !in 0 until h) return
        val current = _drawPixels.value
        val targetColor = current[startY * w + startX]
        if (targetColor == newColor) return

        pushUndoSnapshot()
        val updated = current.copyOf()
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(startX to startY)
        val changed = mutableListOf<Pair<Int, Int>>()

        while (queue.isNotEmpty()) {
            val (x, y) = queue.removeFirst()
            val idx = y * w + x
            if (updated[idx] != targetColor) continue
            updated[idx] = newColor
            changed.add(x to y)
            if (x > 0) queue.add(x - 1 to y)
            if (x + 1 < w) queue.add(x + 1 to y)
            if (y > 0) queue.add(x to y - 1)
            if (y + 1 < h) queue.add(x to y + 1)
        }
        _drawPixels.value = updated
        sendRtDrawPoints(newColor, changed)
    }

    fun sendRtDrawPoints(colorRgb: Int, points: List<Pair<Int, Int>>) {
        if (points.isEmpty()) return
        if (isRhxActive()) {
            scheduleRhxLiveDrawSync()
            return
        }
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val pkts = IPixelProtocol.setPixelsBatch(colorRgb, points)
            ble.sendFrames(pkts, interFrameDelayMs = 3L, useWriteWithResponse = true)
        } else {
            ble.sendFrame(protocol.setRtDrawPoints(colorRgb, points, expectAck = false))
        }
    }

    private fun scheduleRhxLiveDrawSync() {
        rhxLiveDrawJob?.cancel()
        rhxLiveDrawJob = viewModelScope.launch {
            delay(220L)
            val snap = _drawPixels.value.copyOf()
            val w = _drawWidth.value
            val h = _drawHeight.value
            val payload = kotlinx.coroutines.withContext(Dispatchers.Default) {
                RhxProgramBuilder.buildProgramPayload(
                    frames = listOf(snap),
                    width = w,
                    height = h,
                    delayMs = 100,
                    scrollLeft = false
                )
            }
            if (rhxWifi.isConnected.value) {
                rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { _, _ -> }
            } else {
                ble.uploadRhxProgram(payload) { }
            }
        }
    }

    fun resendDrawCanvas() {
        stopActiveLoop()
        rhxLiveDrawJob?.cancel()
        sendFullPixels(_drawPixels.value, _drawWidth.value, _drawHeight.value)
    }

    fun clearScreenRect() {
        stopActiveLoop()
        rhxLiveDrawJob?.cancel()
        pushUndoSnapshot()
        val blank = IntArray(_drawWidth.value * _drawHeight.value)
        _drawPixels.value = blank
        if (isRhxActive()) {
            uploadRhxFrames(listOf(blank), _drawWidth.value, _drawHeight.value, 100, "Pantalla limpia")
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            ble.sendFrame(IPixelProtocol.setDiyMode(IPixelProtocol.DIY_ENTER_CLEAR), useWriteWithResponse = true)
        } else {
            val w = _drawWidth.value
            val h = _drawHeight.value
            val clearYstp = YstpEncoder.encodeRgbFrame(w, h, blank, gamma = 1.0f)
            val clearFrames = programBuilder.buildImageProgram(
                mediaBytes = clearYstp,
                width = w,
                height = h,
                idPro = 1,
                saveToFlash = true,
                timeStay = 0
            )
            viewModelScope.launch {
                ble.sendFramesSuspend(clearFrames, interFrameDelayMs = 20L)
                ble.sendFrame(protocol.setRtDrawRect(0x000000, 0, 0, w - 1, h - 1, expectAck = false))
            }
        }
    }

    fun sendEmoji(
        emoji: PixelEmoji,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        alsoLoadToCanvas: Boolean = true
    ) {
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        val basePixels = PixelLibrary.renderEmojiPixels(emoji, w, h)
        if (alsoLoadToCanvas) {
            pushUndoSnapshot()
            _drawWidth.value = w
            _drawHeight.value = h
            _drawPixels.value = basePixels
        }
        if (effect == LedEffectModifier.NONE || ble.protocolKind.value != LedProtocolKind.IPIXEL) {
            sendFullPixels(basePixels, w, h)
            notifyStatus("Emoji ${emoji.name} enviado")
        } else {
            _activeAnimationId.value = "emoji_${emoji.id}"
            liveLoopJob = viewModelScope.launch {
                streamEffectLoop(w, h, effect, fps = 4) { tick -> basePixels to tick }
            }
            notifyStatus("${emoji.name} (${effect.label})")
        }
    }

    fun toggleAnimation(
        preset: LedAnimationPreset,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        border: LedBorderStyle = LedBorderStyle.NONE,
        slot: Int = 1,
        saveToSlot: Boolean = false
    ) {
        if (_activeAnimationId.value == preset.id) {
            stopActiveLoop()
            if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                ble.sendFrame(IPixelProtocol.sendExitCmd())
            }
            notifyStatus("Animación detenida")
            return
        }
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        _activeAnimationId.value = preset.id

        if (isRhxActive()) {
            val frameDelayMs = effectiveFrameDelayMs(preset.fps)
            val frames = (0 until preset.frameCount).map { idx ->
                val base = preset.renderFrame(idx, w, h)
                val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, idx)
                PixelLibrary.applyBorderFrame(withFx, w, h, border, idx)
            }
            uploadRhxFrames(frames, w, h, frameDelayMs, "Animación RHXPlus: ${preset.name}")
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val frameDelayMs = effectiveFrameDelayMs(preset.fps)
            val gifFrames = (0 until preset.frameCount).map { idx ->
                val base = preset.renderFrame(idx, w, h)
                val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, idx)
                val withBorder = PixelLibrary.applyBorderFrame(withFx, w, h, border, idx)
                Gif89Encoder.Frame(withBorder, delayMs = frameDelayMs)
            }
            val gifBytes = Gif89Encoder.encode(w, h, gifFrames, loopForever = true)
            val packets = IPixelProtocol.buildChannelMediaFrames(
                mediaBytes = gifBytes,
                type = IPixelProtocol.TYPE_GIF,
                slot = slot,
                saveToChannel = saveToSlot
            )
            uploadIpMedia(packets, statusMsg = "Animación nativa: ${preset.name}")
        } else {
            val frameDelayMs = effectiveFrameDelayMs(preset.fps)
            val gifFrames = (0 until preset.frameCount).map { idx ->
                val base = preset.renderFrame(idx, w, h)
                val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, idx)
                val withBorder = PixelLibrary.applyBorderFrame(withFx, w, h, border, idx)
                Gif89Encoder.Frame(withBorder, delayMs = frameDelayMs)
            }
            val gifBytes = Gif89Encoder.encode(w, h, gifFrames, loopForever = true)
            val animDurationSec = ((gifFrames.size * frameDelayMs + 999) / 1000).coerceIn(3, 60)
            val frames = programBuilder.buildImageProgram(
                mediaBytes = gifBytes,
                width = w,
                height = h,
                idPro = slot,
                saveToFlash = true,
                timeStay = 0,
                timeSync = animDurationSec
            )
            uploadFrames(frames)
            notifyStatus("Animación LOY: ${preset.name}")
        }
    }

    // --- Animation Chaining (Secuencia encadenada) ---

    fun addAnimationToChain(preset: LedAnimationPreset, durationSec: Int = 5, effect: LedEffectModifier = LedEffectModifier.NONE) {
        val step = ChainItem.AnimationStep(
            id = UUID.randomUUID().toString(),
            presetId = preset.id,
            title = preset.name,
            badge = preset.badge,
            durationSec = durationSec.coerceIn(2, 30),
            effect = effect
        )
        _chainItems.value = _chainItems.value + step
        notifyStatus("Añadido a secuencia: ${preset.name}")
    }

    fun addTextToChain(
        text: String,
        font: LedFont,
        colorRgb: Int,
        scrollMode: TextScrollMode = TextScrollMode.LEFT,
        durationSec: Int = 6,
        effect: LedEffectModifier = LedEffectModifier.NONE
    ) {
        if (text.isBlank()) return
        val step = ChainItem.TextStep(
            id = UUID.randomUUID().toString(),
            text = text.trim(),
            font = font,
            colorRgb = colorRgb,
            scrollMode = scrollMode,
            durationSec = durationSec.coerceIn(2, 30),
            effect = effect
        )
        _chainItems.value = _chainItems.value + step
        notifyStatus("Texto añadido a secuencia")
    }

    fun addEmojiToChain(emoji: PixelEmoji, durationSec: Int = 4, effect: LedEffectModifier = LedEffectModifier.BLINK) {
        val step = ChainItem.EmojiStep(
            id = UUID.randomUUID().toString(),
            emojiId = emoji.id,
            title = emoji.name,
            badge = emoji.badge,
            durationSec = durationSec.coerceIn(2, 30),
            effect = effect
        )
        _chainItems.value = _chainItems.value + step
        notifyStatus("Emoji añadido a secuencia")
    }

    fun removeChainItem(id: String) {
        _chainItems.value = _chainItems.value.filterNot { it.id == id }
    }

    fun moveChainItem(index: Int, delta: Int) {
        val list = _chainItems.value.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _chainItems.value = list
    }

    fun setChainItemTransition(id: String, transition: ChainTransition) {
        _chainItems.value = _chainItems.value.map { step ->
            if (step.id != id) step else when (step) {
                is ChainItem.AnimationStep -> step.copy(transition = transition)
                is ChainItem.TextStep -> step.copy(transition = transition)
                is ChainItem.EmojiStep -> step.copy(transition = transition)
            }
        }
    }

    fun updateChainItem(
        id: String,
        durationSec: Int,
        transition: ChainTransition,
        newText: String? = null,
        newColorRgb: Int? = null
    ) {
        _chainItems.value = _chainItems.value.map { step ->
            if (step.id != id) step else when (step) {
                is ChainItem.AnimationStep -> step.copy(
                    durationSec = durationSec.coerceIn(1, 30),
                    transition = transition
                )
                is ChainItem.EmojiStep -> step.copy(
                    durationSec = durationSec.coerceIn(1, 30),
                    transition = transition
                )
                is ChainItem.TextStep -> step.copy(
                    text = newText?.takeIf { it.isNotBlank() } ?: step.text,
                    colorRgb = newColorRgb ?: step.colorRgb,
                    durationSec = durationSec.coerceIn(1, 30),
                    transition = transition
                )
            }
        }
    }

    fun previewChainItem(step: ChainItem, w: Int, h: Int): IntArray {
        return when (step) {
            is ChainItem.AnimationStep -> {
                val preset = PixelLibrary.ALL_PRESETS_BY_ID[step.presetId]
                    ?: PixelLibrary.ANIMATIONS.first()
                preset.renderFrame(0, w, h)
            }
            is ChainItem.EmojiStep -> {
                val emoji = PixelLibrary.EMOJIS.find { it.id == step.emojiId }
                    ?: PixelLibrary.EMOJIS.first()
                PixelLibrary.renderEmojiPixels(emoji, w, h)
            }
            is ChainItem.TextStep -> {
                MediaUtils.bitmapToRgbArray(
                    MediaUtils.renderTextBitmap(step.text, w, h, step.colorRgb)
                )
            }
        }
    }

    fun clearChain() {
        stopActiveLoop()
        _chainItems.value = emptyList()
    }

    fun togglePlayChain() {
        if (_activeAnimationId.value == "chain_sequence") {
            stopActiveLoop()
            notifyStatus("Secuencia detenida")
            return
        }
        val items = _chainItems.value
        if (items.isEmpty()) {
            notifyStatus("Agrega elementos a la secuencia primero")
            return
        }
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        _activeAnimationId.value = "chain_sequence"

        if (isRhxActive()) {
            _uploadProgress.value = 0f
            liveLoopJob = viewModelScope.launch {
                // Compile ALL chained steps into ONE single native multiframe RHXPlus program!
                // Stored in backpack flash: instant transitions, zero continuous BLE, runs standalone.
                val frameDelayMs = effectiveFrameDelayMs(5).coerceIn(200, 600)
                val maxTotalFrames = 80
                val perStepBudget = (maxTotalFrames / items.size.coerceAtLeast(1)).coerceIn(6, 32)
                val compiledFrames = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    val out = mutableListOf<IntArray>()
                    for (stepIndex in items.indices) {
                        val step = items[stepIndex]
                        val targetHoldFrames = ((step.durationSec.coerceIn(1, 30) * 1400) / frameDelayMs)
                            .coerceIn(2, perStepBudget)
                        val stepFrames = when (step) {
                            is ChainItem.AnimationStep -> {
                                val preset = PixelLibrary.ANIMATIONS.firstOrNull { it.id == step.presetId }
                                    ?: PixelLibrary.EYE_PRESETS.firstOrNull { it.id == step.presetId }
                                if (preset != null) {
                                    (0 until targetHoldFrames).map { f ->
                                        val srcIdx = f % preset.frameCount
                                        val base = preset.renderFrame(srcIdx, w, h)
                                        PixelLibrary.applyEffectModifier(base, w, h, step.effect, srcIdx)
                                    }
                                } else emptyList()
                            }
                            is ChainItem.TextStep -> {
                                val frame = MediaUtils.bitmapToRgbArray(
                                    MediaUtils.renderTextBitmap(step.text, w, h, step.colorRgb)
                                )
                                List(targetHoldFrames) { frame }
                            }
                            else -> {
                                val frame = PixelLibrary.applyEffectModifier(
                                    renderChainStepFrame(step, 0, w, h), w, h, step.effect, 0
                                )
                                List(targetHoldFrames) { frame }
                            }
                        }
                        if (stepFrames.isEmpty()) continue
                        if (out.isNotEmpty() && step.transition != ChainTransition.NONE) {
                            val prevFrame = out.last()
                            val firstNext = stepFrames.first()
                            out.add(
                                PixelLibrary.renderTransitionFrame(prevFrame, firstNext, w, h, step.transition, 0.5f)
                            )
                        }
                        out.addAll(stepFrames)
                    }
                    out
                }

                if (compiledFrames.isEmpty()) {
                    _uploadProgress.value = null
                    notifyStatus("No se pudo compilar la secuencia")
                    return@launch
                }
                val payload = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    RhxProgramBuilder.buildProgramPayload(
                        frames = compiledFrames,
                        width = w,
                        height = h,
                        delayMs = frameDelayMs
                    )
                }
                val ok = if (rhxWifi.isConnected.value) {
                    rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { s, t ->
                        _uploadProgress.value = s.toFloat() / t.toFloat()
                    }
                } else {
                    ble.uploadRhxProgram(payload) { _uploadProgress.value = it }
                }
                _uploadProgress.value = null
                notifyStatus(
                    if (ok) "Secuencia guardada en la mochila (${compiledFrames.size} frames)"
                    else "Error enviando secuencia"
                )
            }
            return
        }

        if (ble.protocolKind.value == LedProtocolKind.LOY) {
            _uploadProgress.value = 0f
            liveLoopJob = viewModelScope.launch {
                val frameDelayMs = effectiveFrameDelayMs(5).coerceIn(150, 500)
                val maxTotalFrames = 80
                val perStepBudget = (maxTotalFrames / items.size.coerceAtLeast(1)).coerceIn(6, 32)
                val gifFrames = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    val out = mutableListOf<Gif89Encoder.Frame>()
                    for (step in items) {
                        val targetHoldFrames = ((step.durationSec.coerceIn(1, 30) * 1000) / frameDelayMs)
                            .coerceIn(2, perStepBudget)
                        val stepBitmaps = when (step) {
                            is ChainItem.AnimationStep -> {
                                val preset = PixelLibrary.ANIMATIONS.firstOrNull { it.id == step.presetId }
                                    ?: PixelLibrary.EYE_PRESETS.firstOrNull { it.id == step.presetId }
                                if (preset != null) {
                                    (0 until targetHoldFrames).map { f ->
                                        val srcIdx = f % preset.frameCount
                                        val base = preset.renderFrame(srcIdx, w, h)
                                        PixelLibrary.applyEffectModifier(base, w, h, step.effect, srcIdx)
                                    }
                                } else emptyList()
                            }
                            is ChainItem.TextStep -> {
                                val frame = MediaUtils.bitmapToRgbArray(
                                    MediaUtils.renderTextBitmap(step.text, w, h, step.colorRgb)
                                )
                                List(targetHoldFrames) { frame }
                            }
                            else -> {
                                val frame = PixelLibrary.applyEffectModifier(
                                    renderChainStepFrame(step, 0, w, h), w, h, step.effect, 0
                                )
                                List(targetHoldFrames) { frame }
                            }
                        }
                        if (stepBitmaps.isEmpty()) continue
                        if (out.isNotEmpty() && step.transition != ChainTransition.NONE) {
                            val prevFrame = out.last().pixels
                            val firstNext = stepBitmaps.first()
                            out.add(
                                Gif89Encoder.Frame(
                                    PixelLibrary.renderTransitionFrame(prevFrame, firstNext, w, h, step.transition, 0.5f),
                                    delayMs = frameDelayMs
                                )
                            )
                        }
                        stepBitmaps.forEach { px ->
                            out.add(Gif89Encoder.Frame(px, delayMs = frameDelayMs))
                        }
                    }
                    out
                }
                if (gifFrames.isEmpty()) {
                    _uploadProgress.value = null
                    notifyStatus("No se pudo compilar la secuencia")
                    return@launch
                }
                val gifBytes = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    Gif89Encoder.encode(w, h, gifFrames, loopForever = true)
                }
                val totalSec = ((gifFrames.size * frameDelayMs + 999) / 1000).coerceIn(5, 120)
                val frames = programBuilder.buildImageProgram(
                    mediaBytes = gifBytes,
                    width = w,
                    height = h,
                    idPro = 1,
                    saveToFlash = true,
                    timeStay = totalSec,
                    timeSync = totalSec
                )
                uploadFrames(frames)
                notifyStatus("Secuencia LOY enviada (${gifFrames.size} frames)")
            }
            return
        }

        liveLoopJob = viewModelScope.launch {
            var prev: IntArray? = null
            var idx = 0
            while (isActive && _chainItems.value.isNotEmpty()) {
                val snapshot = _chainItems.value
                val stepIndex = idx % snapshot.size
                _activeChainStepIndex.value = stepIndex
                val step = snapshot[stepIndex]
                val endTime = System.currentTimeMillis() + step.durationSec * 1000L
                var tick = 0

                if (prev != null && step.transition != ChainTransition.NONE && ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                    val targetFirst = PixelLibrary.quantizeForBatch(
                        PixelLibrary.applyEffectModifier(renderChainStepFrame(step, 0, w, h), w, h, step.effect, 0)
                    )
                    val fromFrame = prev
                    for (tStep in 1..4) {
                        if (!isActive) break
                        val tf = PixelLibrary.quantizeForBatch(
                            PixelLibrary.renderTransitionFrame(fromFrame, targetFirst, w, h, step.transition, tStep / 4f)
                        )
                        val tPkts = IPixelProtocol.buildFrameBatchPackets(tf, w, h, prevPixels = prev)
                        if (tPkts.isNotEmpty()) {
                            ble.sendFramesSuspend(tPkts, interFrameDelayMs = 2L, useWriteWithResponse = true)
                        }
                        prev = tf
                        delay(70L)
                    }
                }

                while (isActive && System.currentTimeMillis() < endTime) {
                    val rawFrame = renderChainStepFrame(step, tick, w, h)
                    val modified = PixelLibrary.applyEffectModifier(rawFrame, w, h, step.effect, tick)
                    val quantized = PixelLibrary.quantizeForBatch(modified)

                    if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                        val pkts = if (prev == null) {
                            IPixelProtocol.buildFrameBatchPackets(quantized, w, h, enterAndClearFirst = true)
                        } else {
                            IPixelProtocol.buildFrameBatchPackets(quantized, w, h, prevPixels = prev)
                        }
                        if (pkts.isNotEmpty()) {
                            val ok = ble.sendFramesSuspend(pkts, interFrameDelayMs = 2L, useWriteWithResponse = true)
                            if (!ok) return@launch
                        }
                        prev = quantized
                    } else if (tick == 0) {
                        val bmp = PixelLibrary.pixelsToBitmap(quantized, w, h)
                        sendBitmapAsYstp(bmp, idPro = 1, saveToFlash = false, applyGamma = false)
                    }
                    tick++
                    delay(190L)
                }
                idx++
            }
        }
        notifyStatus("Reproduciendo secuencia (${items.size} pasos)")
    }

    private fun renderChainStepFrame(step: ChainItem, tick: Int, w: Int, h: Int): IntArray {
        return when (step) {
            is ChainItem.AnimationStep -> {
                val preset = PixelLibrary.ALL_PRESETS_BY_ID[step.presetId]
                    ?: PixelLibrary.ANIMATIONS.first()
                preset.renderFrame(tick % preset.frameCount, w, h)
            }
            is ChainItem.EmojiStep -> {
                val emoji = PixelLibrary.EMOJIS.find { it.id == step.emojiId }
                    ?: PixelLibrary.EMOJIS.first()
                PixelLibrary.renderEmojiPixels(emoji, w, h)
            }
            is ChainItem.TextStep -> {
                val (stripW, strip) = PixelLibrary.renderTextStrip(step.text, h, step.font, step.colorRgb)
                val mode = if (step.scrollMode == TextScrollMode.STATIC && stripW > w) {
                    TextScrollMode.LEFT
                } else {
                    step.scrollMode
                }
                PixelLibrary.renderTextTransitionFrame(stripW, strip, w, h, mode, tick * 2)
            }
        }
    }

    private suspend fun streamEffectLoop(
        w: Int,
        h: Int,
        effect: LedEffectModifier,
        fps: Int,
        accentColor: Int = 0x00E5FF,
        frameProducer: (tick: Int) -> Pair<IntArray, Int>
    ) {
        var prev: IntArray? = null
        var tick = 0
        val periodMs = (1000L / fps.coerceAtLeast(1)).coerceAtLeast(150L)
        while (true) {
            val (base, t) = frameProducer(tick)
            val withEffect = PixelLibrary.applyEffectModifier(base, w, h, effect, t, accentColor)
            val quantized = PixelLibrary.quantizeForBatch(withEffect)
            val batchPackets = if (prev == null) {
                IPixelProtocol.buildFrameBatchPackets(quantized, w, h, enterAndClearFirst = true)
            } else {
                IPixelProtocol.buildFrameBatchPackets(quantized, w, h, prevPixels = prev)
            }
            if (batchPackets.isNotEmpty()) {
                val ok = ble.sendFramesSuspend(
                    frames = batchPackets,
                    interFrameDelayMs = 2L,
                    useWriteWithResponse = true
                )
                if (!ok) break
            }
            prev = quantized
            tick++
            delay(periodMs)
        }
    }

    private fun sendFullPixels(pixels: IntArray, w: Int, h: Int) {
        if (isRhxActive()) {
            uploadRhxFrames(listOf(pixels), w, h, 100, "Imagen enviada a RHXPlus")
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val quantized = PixelLibrary.quantizeForBatch(pixels)
            val packets = IPixelProtocol.buildFrameBatchPackets(
                pixels = quantized,
                width = w,
                height = h,
                enterAndClearFirst = true
            )
            uploadFrames(packets, replaceQueued = true)
        } else {
            val bmp = PixelLibrary.pixelsToBitmap(pixels, w, h)
            sendBitmapAsYstp(bmp, idPro = 1, saveToFlash = true, applyGamma = false)
        }
    }

    fun startGame(game: GameId) {
        stopActiveLoop()
        _activeGame.value = game
        _gameScore.value = 0L
        ble.sendFrame(protocol.setGameEnter(game.id))
    }

    fun sendGameOpt(opt: GameOpt) {
        if (opt == GameOpt.EXIT) {
            _activeGame.value = null
        }
        ble.sendFrame(protocol.setGameOpt(opt, expectAck = false))
    }

    fun showClock(style: Int = 1, is24h: Boolean = true, showDate: Boolean = false) {
        stopActiveLoop()
        if (isRhxActive()) {
            val w = panelWidth()
            val h = panelHeight()
            _activeAnimationId.value = "clock"
            liveLoopJob = viewModelScope.launch {
                var lastKey = ""
                while (isActive) {
                    val cal = java.util.Calendar.getInstance()
                    val hrRaw = cal.get(java.util.Calendar.HOUR_OF_DAY)
                    val hr = if (is24h) hrRaw else { val t = hrRaw % 12; if (t == 0) 12 else t }
                    val min = cal.get(java.util.Calendar.MINUTE)
                    val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
                    val month = cal.get(java.util.Calendar.MONTH) + 1
                    val key = "$style-$hr-$min-$day-$month-$showDate"
                    if (key != lastKey) {
                        lastKey = key
                        val frame = MediaUtils.renderClockFrame(style, hr, min, day, month, w, h, showDate)
                        val payload = kotlinx.coroutines.withContext(Dispatchers.Default) {
                            RhxProgramBuilder.buildProgramPayload(listOf(frame), w, h, delayMs = 100, scrollLeft = false)
                        }
                        if (rhxWifi.isConnected.value) {
                            rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { _, _ -> }
                        } else {
                            ble.uploadRhxProgram(payload) { }
                        }
                    }
                    // Only re-upload when HH:MM actually changes (avoids flash flicker!)
                    delay(1000L)
                }
            }
            notifyStatus("Reloj (estilo $style) enviado a RHXPlus")
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val safeStyle = style.coerceIn(1, 4)
            viewModelScope.launch {
                // Force-exit current clock state (b[0x8100+36] != 0) so CLOCK_INIT always re-renders the new style
                ble.sendFramesSuspend(listOf(IPixelProtocol.setDiyMode(IPixelProtocol.DIY_ENTER_CLEAR)), interFrameDelayMs = 50L)
                ble.sendFramesSuspend(
                    listOf(IPixelProtocol.setClockMode(style = safeStyle, is24h = is24h, showDate = showDate)),
                    interFrameDelayMs = 0L
                )
            }
            notifyStatus("Reloj (estilo $safeStyle) activado")
        } else {
            viewModelScope.launch {
                ble.sendFramesSuspend(
                    listOf(loySetTimeFrame()),
                    interFrameDelayMs = 60L
                )
                ble.sendFrame(protocol.setAniNumClock(fmt = style))
            }
            notifyStatus("Reloj LOY activado y sincronizado")
        }
    }

    private fun buildTimerLabelBg(w: Int, h: Int): IntArray? {
        if (timerLabelText.isEmpty() || h < 48) return null
        val stripH = 30
        val stripBmp = MediaUtils.renderTextBitmap(timerLabelText, w, stripH, timerAccentColor)
        return MediaUtils.bitmapToRgbArray(stripBmp)
    }

    fun showStopwatch(colorRgb: Int = 0x76FF03, labelText: String = "", labelOnTop: Boolean = true) {
        stopActiveLoop()
        _timerPaused.value = false
        timerMode = "stopwatch"
        timerAccentColor = colorRgb
        timerLabelText = labelText.trim()
        timerLabelOnTop = labelOnTop
        val nowMs = System.currentTimeMillis()
        timerStartMs = nowMs
        if (isRhxActive()) {
            val w = panelWidth()
            val h = panelHeight()
            _activeAnimationId.value = "stopwatch"
            val now = java.util.Calendar.getInstance()
            val payload = RhxProgramBuilder.buildNativeTimerPayload(
                target = now,
                isCountdown = false,
                width = w,
                height = h,
                colorRgb = colorRgb,
                bgFrame = buildTimerLabelBg(w, h),
                labelOnTop = timerLabelOnTop
            )
            _uploadProgress.value = 0f
            liveLoopJob = viewModelScope.launch {
                // Sync RTC first so hardware stopwatch counts forward from 00:00:00
                sendRhxCommand(RhxProtocol.syncTime(now))
                delay(300L)
                val ok = if (rhxWifi.isConnected.value) {
                    rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { s, t ->
                        _uploadProgress.value = s.toFloat() / t.toFloat()
                    }
                } else {
                    ble.uploadRhxProgram(payload) { _uploadProgress.value = it }
                }
                _uploadProgress.value = null
                notifyStatus(if (ok) "Cronómetro nativo activo en RHXPlus" else "Error enviando cronómetro")
            }
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val w = panelWidth()
            val h = panelHeight()
            _activeAnimationId.value = "stopwatch"
            liveLoopJob = viewModelScope.launch {
                var prev: IntArray? = null
                val startMs = System.currentTimeMillis()
                while (isActive) {
                    val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    val label = "%02d:%02d".format((elapsedSec / 60) % 100, elapsedSec % 60)
                    val frame = PixelLibrary.renderFittedText(label, w, h, 0x76FF03)
                    val pkts = if (prev == null) {
                        IPixelProtocol.buildFrameBatchPackets(frame, w, h, enterAndClearFirst = true)
                    } else {
                        IPixelProtocol.buildFrameBatchPackets(frame, w, h, prevPixels = prev)
                    }
                    if (pkts.isNotEmpty()) {
                        if (!ble.sendFramesSuspend(pkts, interFrameDelayMs = 2L, useWriteWithResponse = true)) break
                    }
                    prev = frame
                    delay(1000L)
                }
            }
            notifyStatus("Cronómetro iniciado")
        } else {
            viewModelScope.launch {
                ble.sendFramesSuspend(
                    listOf(protocol.setAniNumStopwatch()),
                    interFrameDelayMs = 80L
                )
                ble.sendFrame(protocol.setGameOpt(GameOpt.START, expectAck = false))
            }
            notifyStatus("Cronómetro iniciado")
        }
    }

    fun showTimer(minutes: Int, colorRgb: Int = 0x00E5FF, labelText: String = "", labelOnTop: Boolean = true) {
        stopActiveLoop()
        val safeMins = minutes.coerceIn(1, 180)
        _timerPaused.value = false
        timerMode = "timer"
        timerAccentColor = colorRgb
        timerLabelText = labelText.trim()
        timerLabelOnTop = labelOnTop
        val nowMs = System.currentTimeMillis()
        timerTargetMs = nowMs + safeMins * 60_000L
        if (isRhxActive()) {
            val w = panelWidth()
            val h = panelHeight()
            _activeAnimationId.value = "timer"
            val now = java.util.Calendar.getInstance()
            val target = (now.clone() as java.util.Calendar).apply {
                add(java.util.Calendar.MINUTE, safeMins)
            }
            val payload = RhxProgramBuilder.buildNativeTimerPayload(
                target = target,
                isCountdown = true,
                width = w,
                height = h,
                colorRgb = colorRgb,
                bgFrame = buildTimerLabelBg(w, h),
                labelOnTop = timerLabelOnTop
            )
            _uploadProgress.value = 0f
            liveLoopJob = viewModelScope.launch {
                // Sync RTC first so hardware countdown matches exact target time
                sendRhxCommand(RhxProtocol.syncTime(now))
                delay(300L)
                val ok = if (rhxWifi.isConnected.value) {
                    rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { s, t ->
                        _uploadProgress.value = s.toFloat() / t.toFloat()
                    }
                } else {
                    ble.uploadRhxProgram(payload) { _uploadProgress.value = it }
                }
                _uploadProgress.value = null
                notifyStatus(if (ok) "Temporizador nativo: $safeMins min" else "Error enviando temporizador")
            }
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val w = panelWidth()
            val h = panelHeight()
            val totalSec = (minutes.coerceIn(1, 59)) * 60
            _activeAnimationId.value = "timer"
            liveLoopJob = viewModelScope.launch {
                var prev: IntArray? = null
                for (rem in totalSec downTo 0) {
                    if (!isActive) break
                    val label = "%02d:%02d".format(rem / 60, rem % 60)
                    val color = if (rem <= 10) 0xFF1744 else 0x00E5FF
                    val frame = PixelLibrary.renderFittedText(label, w, h, color)
                    val pkts = if (prev == null) {
                        IPixelProtocol.buildFrameBatchPackets(frame, w, h, enterAndClearFirst = true)
                    } else {
                        IPixelProtocol.buildFrameBatchPackets(frame, w, h, prevPixels = prev)
                    }
                    if (pkts.isNotEmpty()) {
                        if (!ble.sendFramesSuspend(pkts, interFrameDelayMs = 2L, useWriteWithResponse = true)) break
                    }
                    prev = frame
                    delay(1000L)
                }
                _activeAnimationId.value = null
            }
            notifyStatus("Cuenta atrás: $minutes min")
        } else {
            viewModelScope.launch {
                ble.sendFramesSuspend(
                    listOf(protocol.setAniNumTimer(0, minutes.coerceIn(0, 59), 0)),
                    interFrameDelayMs = 80L
                )
                ble.sendFrame(protocol.setGameOpt(GameOpt.START, expectAck = false))
            }
            notifyStatus("Temporizador iniciado: ${minutes.coerceIn(0, 59)} min")
        }
    }

    fun pauseOrResumeTimer() {
        val mode = timerMode ?: return
        val w = panelWidth()
        val h = panelHeight()
        if (!_timerPaused.value) {
            // Pause: freeze exact value and display static frame
            _timerPaused.value = true
            liveLoopJob?.cancel()
            val nowMs = System.currentTimeMillis()
            val sec = if (mode == "stopwatch") {
                ((nowMs - timerStartMs) / 1000L).coerceAtLeast(0L)
            } else {
                ((timerTargetMs - nowMs + 500L) / 1000L).coerceAtLeast(0L)
            }
            timerFrozenSec = sec
            val hh = (sec / 3600L) % 100L
            val mm = (sec / 60L) % 60L
            val ss = sec % 60L
            val label = "%02d:%02d:%02d".format(hh, mm, ss)
            val hasLabel = timerLabelText.isNotEmpty() && h >= 48
            val frame = RhxProgramBuilder.renderNativeTimerStaticFrame(
                sec = sec,
                colorRgb = timerAccentColor,
                width = w,
                height = h,
                hasLabel = hasLabel,
                labelOnTop = timerLabelOnTop
            )
            if (hasLabel) {
                val stripH = 30
                val stripBmp = MediaUtils.renderTextBitmap(timerLabelText, w, stripH, timerAccentColor)
                val strip = MediaUtils.bitmapToRgbArray(stripBmp)
                val yOff = if (timerLabelOnTop) 0 else (h - stripH)
                for (sy in 0 until stripH) {
                    val dstRow = (yOff + sy) * w
                    val srcRow = sy * w
                    for (sx in 0 until w) {
                        val px = strip[srcRow + sx]
                        if (px != 0 && dstRow + sx in frame.indices) frame[dstRow + sx] = px
                    }
                }
            }
            if (isRhxActive()) {
                uploadRhxFrames(listOf(frame), w, h, 100, "En pausa ($label)", showStyleOverride = 0x01)
            } else {
                sendFullPixels(frame, w, h)
            }
        } else {
            // Resume from exact paused second
            _timerPaused.value = false
            val nowMs = System.currentTimeMillis()
            val now = java.util.Calendar.getInstance()
            val isCountdown = mode == "timer"
            val target = (now.clone() as java.util.Calendar).apply {
                if (isCountdown) {
                    timerTargetMs = nowMs + timerFrozenSec * 1000L
                    add(java.util.Calendar.SECOND, timerFrozenSec.toInt())
                } else {
                    timerStartMs = nowMs - timerFrozenSec * 1000L
                    add(java.util.Calendar.SECOND, -timerFrozenSec.toInt())
                }
            }
            if (isRhxActive()) {
                _activeAnimationId.value = mode
                val payload = RhxProgramBuilder.buildNativeTimerPayload(
                    target = target,
                    isCountdown = isCountdown,
                    width = w,
                    height = h,
                    colorRgb = timerAccentColor,
                    bgFrame = buildTimerLabelBg(w, h),
                    labelOnTop = timerLabelOnTop
                )
                liveLoopJob = viewModelScope.launch {
                    sendRhxCommand(RhxProtocol.syncTime(now))
                    delay(300L)
                    if (rhxWifi.isConnected.value) {
                        rhxWifi.sendFragmentsWithAck(RhxProtocol.fragmentPayload(payload)) { _, _ -> }
                    } else {
                        ble.uploadRhxProgram(payload) { }
                    }
                    notifyStatus("Reanudado")
                }
            } else if (isCountdown) {
                showTimer((timerFrozenSec / 60).toInt().coerceAtLeast(1), timerAccentColor)
            } else {
                showStopwatch(timerAccentColor)
            }
        }
    }

    fun stopTimer() {
        _timerPaused.value = false
        timerMode = null
        clearScreenRect()
        notifyStatus("Cronómetro/temporizador detenido")
    }

    fun showScoreboard(
        red: Int,
        blue: Int,
        teamAName: String = "LOC",
        teamBName: String = "VIS",
        teamAColor: Int = 0xFF1744,
        teamBColor: Int = 0x00E5FF
    ) {
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        val frame = MediaUtils.renderScoreboardFrame(
            red = red,
            blue = blue,
            width = w,
            height = h,
            teamAName = teamAName,
            teamBName = teamBName,
            teamAColor = teamAColor,
            teamBColor = teamBColor
        )
        sendFullPixels(frame, w, h)
        notifyStatus("Marcador $teamAName $red:$blue $teamBName")
    }

    fun showSolidColor(colorRgb: Int) {
        stopActiveLoop()
        if (isRhxActive()) {
            val w = panelWidth()
            val h = panelHeight()
            val filled = IntArray(w * h) { colorRgb }
            uploadRhxFrames(listOf(filled), w, h, 100, "Color enviado a RHXPlus")
        } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val w = panelWidth()
            val h = panelHeight()
            val filled = IntArray(w * h) { colorRgb }
            sendFullPixels(filled, w, h)
        } else {
            ble.sendFrame(protocol.setAniNumSolidColor(colorRgb))
        }
    }

    fun panelWidth(): Int = _paramDev.value?.width ?: _drawWidth.value
    fun panelHeight(): Int = _paramDev.value?.height ?: _drawHeight.value

    fun sendBitmapAsYstp(
        bitmap: Bitmap,
        idPro: Int = 1,
        saveToFlash: Boolean = true,
        applyGamma: Boolean = true,
        scrollLeft: Boolean = false,
        showStyleOverride: Int? = null
    ) {
        stopActiveLoop()
        if (isRhxActive()) {
            val rgb = MediaUtils.bitmapToRgbArray(bitmap)
            uploadRhxFrames(
                frames = listOf(rgb),
                width = bitmap.width,
                height = bitmap.height,
                delayMs = effectiveFrameDelayMs(8),
                statusMsg = "Imagen enviada a RHXPlus",
                scrollLeft = scrollLeft,
                showStyleOverride = showStyleOverride
            )
            return
        }
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val w = bitmap.width
            val h = bitmap.height
            val rgb = MediaUtils.bitmapToRgbArray(bitmap)
            if (w * h <= 512) {
                sendFullPixels(rgb, w, h)
            } else {
                val png = ByteArrayOutputStream().apply {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, this)
                }.toByteArray()
                uploadFrames(IPixelProtocol.buildMediaFrames(png, isGif = false))
            }
            return
        }
        val rgb = MediaUtils.bitmapToRgbArray(bitmap)
        val gamma = if (applyGamma) 1.6f else 1.0f
        val flipY = ble.protocolKind.value == LedProtocolKind.LOY && panelHeight() >= 32
        val ystp = YstpEncoder.encodeRgbFrame(bitmap.width, bitmap.height, rgb, gamma = gamma, flipY = flipY)
        val frames = programBuilder.buildImageProgram(
            mediaBytes = ystp,
            width = panelWidth(),
            height = panelHeight(),
            idPro = idPro,
            saveToFlash = saveToFlash
        )
        uploadFrames(frames)
    }

    fun sendRawGif(gifBytes: ByteArray, idPro: Int = 1, saveToFlash: Boolean = true) {
        stopActiveLoop()
        if (isRhxActive()) {
            val w = panelWidth()
            val h = panelHeight()
            liveLoopJob = viewModelScope.launch {
                val frames = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    storeRepo.decodeGifFrames(gifBytes, w, h)
                }
                if (frames.isNotEmpty()) {
                    uploadRhxFrames(frames, w, h, effectiveFrameDelayMs(8), "GIF enviado a RHXPlus")
                } else {
                    notifyStatus("No se pudo decodificar el GIF")
                }
            }
            return
        }
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val w = panelWidth()
            val h = panelHeight()
            liveLoopJob = viewModelScope.launch {
                val prepared = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    storeRepo.prepareGifForPanel(gifBytes, w, h)
                }
                val packets = IPixelProtocol.buildChannelMediaFrames(
                    mediaBytes = prepared,
                    type = IPixelProtocol.TYPE_GIF,
                    slot = idPro,
                    saveToChannel = saveToFlash
                )
                _uploadProgress.value = 0f
                val ok = ble.sendIpMediaWithAck(packets) { sent, total ->
                    _uploadProgress.value = sent.toFloat() / total.toFloat()
                }
                _uploadProgress.value = null
                notifyStatus(if (ok) "GIF enviado a la pantalla" else "Error enviando GIF")
            }
            return
        }
        val frames = programBuilder.buildImageProgram(
            mediaBytes = gifBytes,
            width = panelWidth(),
            height = panelHeight(),
            idPro = idPro,
            saveToFlash = saveToFlash
        )
        uploadFrames(frames)
    }

    fun sendStyledText(
        text: String,
        font: LedFont,
        colorRgb: Int,
        bgColorRgb: Int,
        scrollMode: TextScrollMode,
        speed: Int,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        border: LedBorderStyle = LedBorderStyle.NONE,
        endColorRgb: Int? = null,
        idPro: Int = 1,
        saveToFlash: Boolean = true
    ) {
        if (text.isBlank()) return
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()

        if (isRhxActive()) {
            val (stripW, strip) = PixelLibrary.renderTextStrip(
                text = text,
                height = h,
                font = font,
                colorRgb = colorRgb,
                bgColorRgb = bgColorRgb,
                endColorRgb = endColorRgb
            )
            val isStaticPlain = scrollMode == TextScrollMode.STATIC &&
                effect == LedEffectModifier.NONE &&
                border == LedBorderStyle.NONE
            if (isStaticPlain) {
                val bmp = PixelLibrary.pixelsToBitmap(strip, stripW.coerceAtLeast(1), h)
                val scaled = MediaUtils.scaleCenterFit(bmp, w, h)
                val frame = MediaUtils.bitmapToRgbArray(scaled)
                uploadRhxFrames(listOf(frame), w, h, 100, "Texto enviado a RHXPlus")
                return
            }
            val frameDelayMs = (240 - speed.coerceIn(1, 20) * 9).coerceIn(60, 220)
            val scrollSpan = (stripW + w).coerceAtLeast(16)
            val stepPx = if (scrollMode == TextScrollMode.LEFT || scrollMode == TextScrollMode.RIGHT) {
                ((scrollSpan + 39) / 40).coerceAtLeast(2)
            } else {
                1
            }
            val totalSteps = when (scrollMode) {
                TextScrollMode.LEFT, TextScrollMode.RIGHT -> ((scrollSpan + stepPx - 1) / stepPx).coerceIn(12, 45)
                TextScrollMode.TOP, TextScrollMode.DOWN -> (h + 6).coerceIn(12, 24)
                else -> 14
            }
            val rhxFrames = (0 until totalSteps).map { step ->
                val base = PixelLibrary.renderTextTransitionFrame(
                    stripW = stripW,
                    stripPixels = strip,
                    viewW = w,
                    viewH = h,
                    mode = scrollMode,
                    step = step * stepPx,
                    bgColorRgb = bgColorRgb
                )
                val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, step, colorRgb)
                PixelLibrary.applyBorderFrame(withFx, w, h, border, step)
            }
            uploadRhxFrames(rhxFrames, w, h, frameDelayMs, "Texto animado enviado a RHXPlus (${scrollMode.label})")
            return
        }
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            val isBasicHardwareMode = border == LedBorderStyle.NONE &&
                effect == LedEffectModifier.NONE &&
                scrollMode in listOf(
                    TextScrollMode.STATIC,
                    TextScrollMode.LEFT,
                    TextScrollMode.RIGHT,
                    TextScrollMode.TOP,
                    TextScrollMode.DOWN
                )

            if (isBasicHardwareMode) {
                val glyphs = PixelLibrary.renderNativeGlyphs(
                    text = text,
                    height = h,
                    font = font,
                    colorRgb = colorRgb,
                    endColorRgb = endColorRgb
                )
                if (glyphs.isNotEmpty()) {
                    val hwEffect = when (scrollMode) {
                        TextScrollMode.STATIC -> 0
                        TextScrollMode.LEFT -> 1
                        TextScrollMode.RIGHT -> 1
                        TextScrollMode.TOP -> 3
                        TextScrollMode.DOWN -> 4
                        else -> 1
                    }
                    val hwSpeed = (speed.coerceIn(1, 20) * 5).coerceIn(1, 100)
                    val textBytes = IPixelProtocol.buildNativeTextData(
                        glyphs = glyphs,
                        textColorRgb = colorRgb,
                        bgColorRgb = bgColorRgb,
                        alignH = 1,
                        alignV = 1,
                        effect = hwEffect,
                        speed = hwSpeed,
                        reverseDirection = (scrollMode == TextScrollMode.RIGHT)
                    )
                    val packets = IPixelProtocol.buildChannelMediaFrames(
                        mediaBytes = textBytes,
                        type = IPixelProtocol.TYPE_TEXT,
                        slot = idPro,
                        saveToChannel = saveToFlash
                    )
                    uploadIpMedia(packets, statusMsg = "Texto nativo enviado (${scrollMode.label})")
                    return
                }
            }

            // For PowerPoint kinetic transitions, borders, or effects: encode compact looping GIF89a
            // and upload natively so the cap's MCU renders it smoothly at hardware FPS!
            val (stripW, strip) = PixelLibrary.renderTextStrip(
                text = text,
                height = h,
                font = font,
                colorRgb = colorRgb,
                bgColorRgb = bgColorRgb,
                endColorRgb = endColorRgb
            )
            val frameDelayMs = (240 - speed.coerceIn(1, 20) * 9).coerceIn(60, 220)
            val totalSteps = when (scrollMode) {
                TextScrollMode.LEFT, TextScrollMode.RIGHT -> ((stripW + w).coerceAtLeast(16) / 2).coerceIn(12, 36)
                TextScrollMode.TOP, TextScrollMode.DOWN -> (h + 6).coerceIn(12, 24)
                else -> 14
            }
            val gifFrames = (0 until totalSteps).map { step ->
                val base = PixelLibrary.renderTextTransitionFrame(
                    stripW = stripW,
                    stripPixels = strip,
                    viewW = w,
                    viewH = h,
                    mode = scrollMode,
                    step = step * if (scrollMode == TextScrollMode.LEFT || scrollMode == TextScrollMode.RIGHT) 2 else 1,
                    bgColorRgb = bgColorRgb
                )
                val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, step, colorRgb)
                val withBorder = PixelLibrary.applyBorderFrame(withFx, w, h, border, step)
                Gif89Encoder.Frame(withBorder, delayMs = frameDelayMs)
            }
            val gifBytes = Gif89Encoder.encode(w, h, gifFrames, loopForever = true)
            val packets = IPixelProtocol.buildChannelMediaFrames(
                mediaBytes = gifBytes,
                type = IPixelProtocol.TYPE_GIF,
                slot = idPro,
                saveToChannel = saveToFlash
            )
            uploadIpMedia(packets, statusMsg = "Texto animado enviado (${scrollMode.label})")
            return
        }

        // LOY: render exact preview (font, gradient, colors, borders, transitions) as YSTP01/GIF
        // so the display matches the preview pixel-for-pixel on stock firmware.
        val (stripW, strip) = PixelLibrary.renderTextStrip(
            text = text,
            height = h,
            font = font,
            colorRgb = colorRgb,
            bgColorRgb = bgColorRgb,
            endColorRgb = endColorRgb
        )
        val isStaticPlain = scrollMode == TextScrollMode.STATIC &&
            effect == LedEffectModifier.NONE &&
            border == LedBorderStyle.NONE
        if (isStaticPlain) {
            val bmp = PixelLibrary.pixelsToBitmap(strip, stripW.coerceAtLeast(1), h)
            val scaled = MediaUtils.scaleCenterFit(bmp, w, h)
            sendBitmapAsYstp(scaled, idPro = idPro, saveToFlash = true, applyGamma = false)
            notifyStatus("Texto enviado a LOY")
            return
        }
        val frameDelayMs = (240 - speed.coerceIn(1, 20) * 9).coerceIn(60, 220)
        val scrollSpan = (stripW + w).coerceAtLeast(16)
        val stepPx = if (scrollMode == TextScrollMode.LEFT || scrollMode == TextScrollMode.RIGHT) {
            ((scrollSpan + 39) / 40).coerceAtLeast(2)
        } else {
            1
        }
        val totalSteps = when (scrollMode) {
            TextScrollMode.LEFT, TextScrollMode.RIGHT -> ((scrollSpan + stepPx - 1) / stepPx).coerceIn(12, 45)
            TextScrollMode.TOP, TextScrollMode.DOWN -> (h + 6).coerceIn(12, 24)
            else -> 14
        }
        val gifFrames = (0 until totalSteps).map { step ->
            val base = PixelLibrary.renderTextTransitionFrame(
                stripW = stripW,
                stripPixels = strip,
                viewW = w,
                viewH = h,
                mode = scrollMode,
                step = step * stepPx,
                bgColorRgb = bgColorRgb
            )
            val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, step, colorRgb)
            val withBorder = PixelLibrary.applyBorderFrame(withFx, w, h, border, step)
            Gif89Encoder.Frame(withBorder, delayMs = frameDelayMs)
        }
        val gifBytes = Gif89Encoder.encode(w, h, gifFrames, loopForever = true)
        val animDurationSec = ((totalSteps * frameDelayMs + 999) / 1000).coerceIn(10, 60)
        val frames = programBuilder.buildImageProgram(
            mediaBytes = gifBytes,
            width = w,
            height = h,
            idPro = idPro,
            saveToFlash = true,
            timeStay = animDurationSec,
            timeSync = animDurationSec
        )
        uploadFrames(frames)
        notifyStatus("Texto animado enviado a LOY (${scrollMode.label})")
    }

    fun sendQrCode(content: String, idPro: Int = 1, saveToFlash: Boolean = true): Bitmap? {
        if (content.isBlank()) return null
        val size = minOf(panelWidth(), panelHeight())
        val qr = MediaUtils.generateQrBitmap(content, size)
        val fit = if (qr.width != panelWidth() || qr.height != panelHeight()) {
            MediaUtils.scaleCenterFit(qr, panelWidth(), panelHeight())
        } else {
            qr
        }
        sendBitmapAsYstp(fit, idPro = idPro, saveToFlash = saveToFlash, applyGamma = false)
        notifyStatus("Código QR enviado")
        return fit
    }

    fun switchProgram(idPro: Int) {
        stopActiveLoop()
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            ble.sendFrame(IPixelProtocol.selectChannelSlot(idPro), useWriteWithResponse = true)
            notifyStatus("Memoria #$idPro activada")
        } else {
            ble.sendFrame(programBuilder.setPgmPlay(model = 0, index = 0, idsPro = listOf(idPro)))
        }
    }

    fun deleteAllChannels() {
        stopActiveLoop()
        if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
            ble.sendFrame(IPixelProtocol.deleteAllData(), useWriteWithResponse = true)
            notifyStatus("Memorias de la pantalla borradas")
        }
    }

    fun startRhythmVisualizer(style: Int = 0) {
        stopActiveLoop()
        if (ble.protocolKind.value != LedProtocolKind.IPIXEL) return
        _isRhythmActive.value = true
        _activeAnimationId.value = "rhythm_mic"

        val hasMicPerm = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        liveLoopJob = viewModelScope.launch {
            ble.sendFramesSuspend(listOf(IPixelProtocol.setRhythmMode(1, style)), useWriteWithResponse = true)
            var recorder: AudioRecord? = null
            val sampleRate = 16000
            val bufSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)

            if (hasMicPerm) {
                try {
                    recorder = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                    if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                        recorder.startRecording()
                    } else {
                        recorder.release()
                        recorder = null
                    }
                } catch (_: SecurityException) {
                    recorder = null
                }
            }

            val pcm = ShortArray(512)
            var phase = 0
            try {
                while (isActive && _isRhythmActive.value) {
                    val bands = IntArray(11)
                    if (recorder != null) {
                        val read = recorder.read(pcm, 0, pcm.size)
                        if (read > 0) {
                            val chunk = (read / 11).coerceAtLeast(1)
                            for (b in 0 until 11) {
                                var peak = 0
                                val start = b * chunk
                                val end = minOf(start + chunk, read)
                                for (i in start until end) {
                                    val a = kotlin.math.abs(pcm[i].toInt())
                                    if (a > peak) peak = a
                                }
                                bands[b] = ((peak / 1800f) * 15f).toInt().coerceIn(0, 15)
                            }
                        }
                    } else {
                        // Fallback synthetic beat pattern when mic permission is not granted
                        for (b in 0 until 11) {
                            val v = ((kotlin.math.sin(phase * 0.55 + b * 0.7) + 1.0) * 0.5 * 14.0).toInt()
                            bands[b] = v.coerceIn(1, 15)
                        }
                    }
                    _rhythmLevels.value = bands
                    ble.sendFramesSuspend(
                        listOf(IPixelProtocol.setRhythmChart(style, bands)),
                        interFrameDelayMs = 0L,
                        useWriteWithResponse = false
                    )
                    phase++
                    delay(85L)
                }
            } finally {
                try {
                    recorder?.stop()
                    recorder?.release()
                } catch (_: Exception) {
                }
                ble.sendFrame(IPixelProtocol.sendExitCmd())
            }
        }
        notifyStatus(if (hasMicPerm) "Modo ritmo con micrófono activo" else "Modo ritmo automático activo")
    }

    // --- GitHub-backed Animation Store ---

    fun refreshStore(forceRefresh: Boolean = false) {
        if (_storeLoading.value) return
        _storeLoading.value = true
        _storeError.value = null
        viewModelScope.launch {
            val res = storeRepo.fetchCatalog(forceRefresh)
            _storeLoading.value = false
            res.onSuccess { list ->
                _storeItems.value = list
                _storeCachedIds.value = storeRepo.cachedIdsFor(list)
            }.onFailure { err ->
                _storeError.value = err.message ?: "No se pudo cargar la tienda"
            }
        }
    }

    fun getCachedStoreGif(id: String): ByteArray? = storeRepo.getCachedGif(id)

    fun getCachedStoreFrames(id: String, width: Int, height: Int): List<IntArray> {
        val bytes = storeRepo.getCachedGif(id) ?: return emptyList()
        return storeRepo.decodeGifFrames(bytes, width, height)
    }

    fun prefetchStorePreviews(items: List<StoreItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            for (item in items) {
                if (!storeRepo.isItemFreshlyCached(item)) {
                    val res = storeRepo.downloadGif(item)
                    if (res.isSuccess) {
                        _storeCachedIds.value = storeRepo.cachedIdsFor(_storeItems.value)
                    }
                }
            }
        }
    }

    fun sendStoreItem(
        item: StoreItem,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        border: LedBorderStyle = LedBorderStyle.NONE,
        slot: Int = 1,
        saveToSlot: Boolean = false
    ) {
        stopActiveLoop()
        val w = panelWidth()
        val h = panelHeight()
        _activeAnimationId.value = "store:${item.id}"
        liveLoopJob = viewModelScope.launch {
            _uploadProgress.value = 0f
            val dl = storeRepo.downloadGif(item)
            val rawGif = dl.getOrElse { err ->
                _uploadProgress.value = null
                _activeAnimationId.value = null
                notifyStatus("Error descargando ${item.title}: ${err.message}")
                return@launch
            }
            _storeCachedIds.value = storeRepo.cachedIds()
            if (isRhxActive()) {
                val frames = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    storeRepo.decodeGifFrames(rawGif, w, h).mapIndexed { idx, base ->
                        val withFx = PixelLibrary.applyEffectModifier(base, w, h, effect, idx)
                        PixelLibrary.applyBorderFrame(withFx, w, h, border, idx)
                    }
                }
                if (frames.isNotEmpty()) {
                    uploadRhxFrames(frames, w, h, effectiveFrameDelayMs(8), "Store enviado a RHXPlus: ${item.title}")
                } else {
                    _uploadProgress.value = null
                    _activeAnimationId.value = null
                    notifyStatus("No se pudo decodificar ${item.title}")
                }
            } else if (ble.protocolKind.value == LedProtocolKind.IPIXEL) {
                val prepared = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    storeRepo.prepareGifForPanel(rawGif, w, h, effect, border)
                }
                val packets = IPixelProtocol.buildChannelMediaFrames(
                    mediaBytes = prepared,
                    type = IPixelProtocol.TYPE_GIF,
                    slot = slot,
                    saveToChannel = saveToSlot
                )
                val ok = ble.sendIpMediaWithAck(packets) { sent, total ->
                    _uploadProgress.value = sent.toFloat() / total.toFloat()
                }
                _uploadProgress.value = null
                if (ok) {
                    if (saveToSlot) {
                        val preview = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            storeRepo.decodeGifFrames(prepared, w, h).firstOrNull()
                        }
                        updateSlotInfo(slot, item.title, preview)
                    }
                    notifyStatus(if (saveToSlot) "${item.title} guardado en Botón $slot" else "Store enviado: ${item.title}")
                } else notifyStatus("Error enviando datos a la pantalla")
            } else {
                val bmp = android.graphics.BitmapFactory.decodeByteArray(rawGif, 0, rawGif.size)
                if (bmp != null) {
                    val scaled = MediaUtils.scaleCenterFit(bmp, w, h)
                    sendBitmapAsYstp(scaled, idPro = slot, saveToFlash = saveToSlot, applyGamma = false)
                }
                _uploadProgress.value = null
                _activeAnimationId.value = null
            }
        }
    }

    private fun uploadIpMedia(packets: List<ByteArray>, statusMsg: String) {
        if (packets.isEmpty()) return
        _uploadProgress.value = 0f
        liveLoopJob = viewModelScope.launch {
            val ok = ble.sendIpMediaWithAck(packets) { sent, total ->
                _uploadProgress.value = sent.toFloat() / total.toFloat()
            }
            _uploadProgress.value = null
            if (ok) notifyStatus(statusMsg) else notifyStatus("Error enviando datos a la pantalla")
        }
    }

    private fun uploadFrames(frames: List<ByteArray>, replaceQueued: Boolean = true) {
        if (frames.isEmpty()) return
        _uploadProgress.value = 0f
        ble.sendFrames(
            frames = frames,
            interFrameDelayMs = 3L,
            useWriteWithResponse = true,
            replaceQueued = replaceQueued
        ) { sent, total ->
            _uploadProgress.value = if (sent >= total) null else sent.toFloat() / total.toFloat()
        }
    }

    fun refreshFirmwareStore() {
        if (_firmwareLoading.value) return
        _firmwareLoading.value = true
        _firmwareError.value = null
        viewModelScope.launch {
            runCatching { firmwareRepo.fetchCatalog() }
                .onSuccess { list ->
                    _firmwareItems.value = list
                }
                .onFailure { err ->
                    _firmwareError.value = err.message ?: "No se pudo cargar la Store de firmware"
                }
            _firmwareLoading.value = false
        }
    }

    fun installCustomFirmware(
        baseItem: FirmwareStoreItem,
        config: com.openloy.led.ota.Ac635nUfwPatcher.FirmwareBuildConfig
    ) {
        val addr = ble.connectedDeviceAddress.value
        if (addr.isNullOrBlank()) {
            otaManager.setError(baseItem.name, "Conecta primero tu gorra/pantalla BLE antes de instalar firmware.")
            return
        }
        if (otaManager.state.value.isActive) return
        stopActiveLoop()
        otaManager.setDownloadingState(baseItem.name)
        viewModelScope.launch {
            runCatching {
                val rawUfw = firmwareRepo.downloadAndVerify(baseItem)
                com.openloy.led.ota.Ac635nUfwPatcher.buildCustomUfw(rawUfw, config)
            }
                .onSuccess { ufwBytes ->
                    ble.disconnect()
                    kotlinx.coroutines.delay(400)
                    val title = config.bleName.trim().ifEmpty { baseItem.name }
                    otaManager.startOta(addr, ufwBytes, title)
                }
                .onFailure { err ->
                    otaManager.setError(baseItem.name, err.message ?: "Error compilando/parcheando .ufw")
                }
        }
    }

    fun installFirmwareFromStore(item: FirmwareStoreItem, customBleName: String = "") {
        val addr = ble.connectedDeviceAddress.value
        if (addr.isNullOrBlank()) {
            otaManager.setError(item.name, "Conecta primero tu gorra/pantalla BLE antes de instalar firmware.")
            return
        }
        if (otaManager.state.value.isActive) return
        stopActiveLoop()
        otaManager.setDownloadingState(item.name)
        viewModelScope.launch {
            runCatching {
                val rawUfw = firmwareRepo.downloadAndVerify(item)
                if (customBleName.isNotBlank()) {
                    com.openloy.led.ota.Ac635nUfwPatcher.patchBleName(rawUfw, customBleName)
                } else {
                    rawUfw
                }
            }
                .onSuccess { ufwBytes ->
                    ble.disconnect()
                    kotlinx.coroutines.delay(400)
                    otaManager.startOta(addr, ufwBytes, item.name)
                }
                .onFailure { err ->
                    otaManager.setError(item.name, err.message ?: "Error descargando/parcheando .ufw")
                }
        }
    }

    fun sendMcuEffect(fxId: Int, label: String) {
        stopActiveLoop()
        viewModelScope.launch {
            val ok = ble.sendMcuEffect0x83F0(fxId)
            notifyStatus(if (ok) "Efecto MCU: $label" else "Sin respuesta (requiere Firmware Custom v3.0+)")
        }
    }

    private fun batteryPercentFromMv(vbatMv: Int): Int {
        // Piecewise Li-Po curve calibrated for AC635N AD_CH_VBAT under active LED matrix load
        val points = intArrayOf(
            3300, 0,
            3500, 10,
            3650, 25,
            3750, 50,
            3850, 72,
            3950, 90,
            4030, 100
        )
        if (vbatMv <= points[0]) return 0
        if (vbatMv >= points[points.size - 2]) return 100
        var i = 0
        while (i < points.size - 2) {
            val v0 = points[i]
            val p0 = points[i + 1]
            val v1 = points[i + 2]
            val p1 = points[i + 3]
            if (vbatMv in v0..v1) {
                return p0 + (vbatMv - v0) * (p1 - p0) / (v1 - v0)
            }
            i += 2
        }
        return 100
    }

    private fun formatBatteryLabel(res: ByteArray): String {
        // AC635N internal AD_CH_VBAT (0x0050000F) divider is VBAT / 4
        val vbatMv = ((res[6].toInt() and 0xFF) or ((res[7].toInt() and 0xFF) shl 8)) * 4
        val volts = "%.2f V".format(vbatMv / 1000f)
        val pct = batteryPercentFromMv(vbatMv)
        return "🔋 $pct% ($volts)"
    }

    fun refreshModBattery() {
        viewModelScope.launch {
            val res = ble.queryModInfo0x82F0() ?: return@launch
            if (res.size >= 8) {
                val bright = res[2].toInt() and 0xFF
                if (bright in 1..100) _brightness.value = bright
                _batteryLabel.value = formatBatteryLabel(res)
            }
        }
    }

    fun readModStatus0x82F0() {
        viewModelScope.launch {
            val res = ble.queryModInfo0x82F0()
            if (res == null || res.size < 6) {
                _memReadPreview.value = "Sin respuesta a 0x82F0 (instala Firmware Custom v2.1+)."
            } else {
                val maj = res[0].toInt() and 0xFF
                val min = res[1].toInt() and 0xFF
                val bright = res[2].toInt() and 0xFF
                val power = res[3].toInt() and 0xFF
                val mode = res[4].toInt() and 0xFF
                val flip = res[5].toInt() and 0xFF
                val batStr = if (res.size >= 8) {
                    val label = formatBatteryLabel(res)
                    _batteryLabel.value = label
                    " · $label"
                } else ""
                _memReadPreview.value = "Mod Pack v$maj.$min · brillo=$bright · power=$power · modo=$mode · flip=$flip$batStr"
            }
        }
    }

    fun installLocalUfw(bytes: ByteArray, title: String) {
        val addr = ble.connectedDeviceAddress.value
        if (addr.isNullOrBlank()) {
            otaManager.setError(title, "Conecta primero tu gorra/pantalla BLE.")
            return
        }
        if (!FirmwareStoreRepository.verifyUfwBytes(bytes)) {
            otaManager.setError(title, "Archivo .ufw inválido o demasiado grande.")
            return
        }
        if (otaManager.state.value.isActive) return
        stopActiveLoop()
        viewModelScope.launch {
            ble.disconnect()
            kotlinx.coroutines.delay(400)
            otaManager.startOta(addr, bytes, title)
        }
    }

    fun resetOtaState() {
        otaManager.reset()
    }

    fun runFullBackup() {
        if (_memReadBusy.value) return
        _memReadBusy.value = true
        _memDumpProgress.value = 0f
        _memReadPreview.value = "Comprobando soporte 0x80F0…"
        viewModelScope.launch {
            val probe = ble.readMemory0x80F0(0x01e00000L, 16)
            if (probe == null) {
                _memReadBusy.value = false
                _memDumpProgress.value = null
                _memReadPreview.value = "La gorra no respondió a 0x80F0.\nInstala primero el firmware Custom en Constructor."
                return@launch
            }

            val appSize = 179584
            val sramSize = 65536
            val totalBytes = appSize + sramSize

            _memReadPreview.value = "Volcando Flash XIP (${appSize / 1024} KB)…"
            val appBytes = ble.dumpMemory0x80F0(0x01e00000L, appSize) { done, _ ->
                _memDumpProgress.value = done.toFloat() / totalBytes.toFloat()
            }
            if (appBytes == null) {
                _memReadBusy.value = false
                _memDumpProgress.value = null
                _memReadPreview.value = "Error leyendo Flash XIP (0x01e00000)."
                return@launch
            }

            _memReadPreview.value = "Volcando SRAM (${sramSize / 1024} KB)…"
            val sramBytes = ble.dumpMemory0x80F0(0x00000000L, sramSize) { done, _ ->
                _memDumpProgress.value = (appSize + done).toFloat() / totalBytes.toFloat()
            }
            if (sramBytes == null) {
                _memReadBusy.value = false
                _memDumpProgress.value = null
                _memReadPreview.value = "Error leyendo SRAM (0x00000000)."
                return@launch
            }

            val appSha = FirmwareStoreRepository.sha256Hex(appBytes)
            val sramSha = FirmwareStoreRepository.sha256Hex(sramBytes)
            val info = ble.ipixelDeviceInfo.value
            val metaJson = org.json.JSONObject().apply {
                put("model", "TR2403R005")
                put("chip", "AC635N")
                put("mcu", info?.mcuVersionLabel ?: "")
                put("ble", info?.bleVersionLabel ?: "")
                put("app_area_size", appBytes.size)
                put("app_area_sha256", appSha)
                put("sram_size", sramBytes.size)
                put("sram_sha256", sramSha)
            }.toString(2).toByteArray()

            val zipOut = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(zipOut).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("app_area.bin"))
                zos.write(appBytes)
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("sram_64k.bin"))
                zos.write(sramBytes)
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("backup.json"))
                zos.write(metaJson)
                zos.closeEntry()
            }

            val savedLabel = saveBytesToDownloads("TR2403R005_backup_completo.zip", zipOut.toByteArray())
            _memDumpProgress.value = null
            _memReadBusy.value = false
            _memReadPreview.value = "Backup completo guardado en:\n$savedLabel\napp_area: ${appSha.take(12)} · sram: ${sramSha.take(12)}"
        }
    }

    private fun saveBytesToDownloads(fileName: String, bytes: ByteArray): String {
        val ctx = getApplication<Application>().applicationContext
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            }
            val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                return "Descargas/$fileName"
            }
        }
        val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir
        val outFile = java.io.File(dir, fileName)
        outFile.writeBytes(bytes)
        return outFile.absolutePath
    }

    private fun formatHexDump(baseAddr: Long, data: ByteArray): String {
        val sb = StringBuilder()
        for (off in data.indices step 16) {
            val end = minOf(off + 16, data.size)
            sb.append(String.format("%08X: ", baseAddr + off))
            for (i in off until end) {
                sb.append(String.format("%02X ", data[i].toInt() and 0xFF))
            }
            for (i in end until off + 16) sb.append("   ")
            sb.append(' ')
            for (i in off until end) {
                val b = data[i].toInt() and 0xFF
                sb.append(if (b in 32..126) b.toChar() else '.')
            }
            if (end < data.size) sb.append('\n')
        }
        return sb.toString()
    }

    override fun onCleared() {
        super.onCleared()
        stopActiveLoop()
        otaManager.reset()
        rhxWifi.disconnect()
        ble.disconnect()
    }
}
