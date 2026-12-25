package com.openloy.led.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openloy.led.BuildConfig
import com.openloy.led.ble.ConnectionState
import com.openloy.led.ble.LedProtocolKind
import com.openloy.led.ota.OtaPhase
import com.openloy.led.update.AppRelease
import com.openloy.led.update.AppUpdater
import com.openloy.led.protocol.GameId
import com.openloy.led.protocol.GameOpt
import com.openloy.led.protocol.TextScrollMode
import com.openloy.led.store.StoreItem
import com.openloy.led.ui.components.GradientColorPicker
import com.openloy.led.ui.components.LedMatrixPreview
import com.openloy.led.ui.theme.LedAmber
import com.openloy.led.ui.theme.LedCyan
import com.openloy.led.ui.theme.LedGreen
import com.openloy.led.ui.theme.LedPink
import com.openloy.led.ui.theme.LedPurple
import com.openloy.led.ui.theme.LedSurface
import com.openloy.led.ui.theme.LedSurfaceElevated
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Default.Home),
    TEXT("Texto", Icons.Default.TextFields),
    GALLERY("Galería", Icons.Default.AutoAwesome),
    DRAW("Dibujo", Icons.Default.Brush),
    EXTRAS("Utilidades", Icons.Default.Tune),
    FIRMWARE("Firmware", Icons.Default.Settings)
}

private enum class GallerySection(val label: String) {
    ANIMATIONS("Animaciones"),
    STORE("En línea"),
    MEDIA("Imágenes")
}

private enum class DrawTool(val label: String) {
    PEN("Lápiz"),
    ERASER("Borrador"),
    FILL("Relleno")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedApp(
    viewModel: LedViewModel,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit
) {
    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var gallerySection by remember { mutableStateOf(GallerySection.ANIMATIONS) }
    var showDeviceSheet by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(hasPermissions) {
        if (hasPermissions) {
            viewModel.tryAutoConnectIfNeeded()
        }
    }

    val connectionState by viewModel.connectionState.collectAsState()
    val protocolKind by viewModel.protocolKind.collectAsState()
    val width by viewModel.drawWidth.collectAsState()
    val height by viewModel.drawHeight.collectAsState()
    val uploadProgress by viewModel.uploadProgress.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()
    val rhxAuthFailed by viewModel.rhxAuthFailed.collectAsState()
    var rhxPwdInput by remember { mutableStateOf("") }
    if (rhxAuthFailed) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Contraseña de la mochila", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("El controlador pide la contraseña de la tarjeta (la misma del app oficial).", fontSize = 13.sp)
                    OutlinedTextField(
                        value = rhxPwdInput,
                        onValueChange = { rhxPwdInput = it },
                        singleLine = true,
                        label = { Text("Contraseña") }
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.setRhxPassword(rhxPwdInput) }) { Text("Probar") }
            }
        )
    }

    val capabilities = remember(protocolKind, width, height) {
        viewModel.capabilitiesFor(protocolKind, width, height)
    }
    var pendingAssignSlot by remember { mutableStateOf<Int?>(null) }
    val visibleTabs = remember(capabilities.supportsAc635nFirmware) {
        MainTab.entries.filter { it != MainTab.FIRMWARE || capabilities.supportsAc635nFirmware }
    }
    LaunchedEffect(capabilities.supportsAc635nFirmware) {
        if (currentTab == MainTab.FIRMWARE && !capabilities.supportsAc635nFirmware) {
            currentTab = MainTab.HOME
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Orfanik",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        letterSpacing = (-0.3).sp
                    )
                },
                actions = {
                    ConnectionPill(
                        state = connectionState,
                        dimensions = "${width}×${height}",
                        onClick = { showDeviceSheet = true }
                    )
                    IconButton(onClick = { showAboutDialog = true }) {
                        Icon(Icons.Default.Info, contentDescription = "Acerca de Orfanik")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = LedSurface) {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (uploadProgress != null) {
                LinearProgressIndicator(
                    progress = { uploadProgress ?: 0f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (statusBanner != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = statusBanner ?: "",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                when (currentTab) {
                    MainTab.HOME -> HomeDashboard(
                        viewModel = viewModel,
                        capabilities = capabilities,
                        onOpenDevices = { showDeviceSheet = true },
                        onNavigate = { tab, section ->
                            pendingAssignSlot = null
                            currentTab = tab
                            if (section != null) gallerySection = section
                        },
                        onAssignSlot = { slot ->
                            pendingAssignSlot = slot
                            gallerySection = GallerySection.ANIMATIONS
                            currentTab = MainTab.GALLERY
                        }
                    )
                    MainTab.TEXT -> TextStudioScreen(viewModel)
                    MainTab.GALLERY -> GalleryScreen(
                        viewModel = viewModel,
                        capabilities = capabilities,
                        section = gallerySection,
                        onSectionChange = { gallerySection = it },
                        pendingAssignSlot = pendingAssignSlot,
                        onClearPendingSlot = { pendingAssignSlot = null },
                        onAssignedSlot = {
                            pendingAssignSlot = null
                            currentTab = MainTab.HOME
                        }
                    )
                    MainTab.DRAW -> DrawStudioScreen(viewModel)
                    MainTab.EXTRAS -> ExtrasScreen(viewModel, capabilities)
                    MainTab.FIRMWARE -> FirmwareBuilderScreen(viewModel)
                }
            }
        }
    }

    if (showDeviceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDeviceSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LedSurface
        ) {
            DevicePickerSheet(
                viewModel = viewModel,
                hasPermissions = hasPermissions,
                onRequestPermissions = onRequestPermissions,
                protocolKind = protocolKind,
                onConnectedClose = { showDeviceSheet = false }
            )
        }
    }

    if (showAboutDialog) {
        AboutAndUpdateDialog(onDismiss = { showAboutDialog = false })
    }
}

@Composable
private fun ConnectionPill(
    state: ConnectionState,
    dimensions: String,
    onClick: () -> Unit
) {
    val dotColor = when (state) {
        ConnectionState.READY -> LedGreen
        ConnectionState.CONNECTING -> LedAmber
        ConnectionState.DISCONNECTED -> Color(0xFF64748B)
    }
    val label = when (state) {
        ConnectionState.READY -> dimensions
        ConnectionState.CONNECTING -> "Conectando..."
        ConnectionState.DISCONNECTED -> "Conectar"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(LedSurfaceElevated)
            .border(1.dp, dotColor.copy(alpha = 0.45f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeDashboard(
    viewModel: LedViewModel,
    capabilities: DeviceCapabilities,
    onOpenDevices: () -> Unit,
    onNavigate: (MainTab, GallerySection?) -> Unit,
    onAssignSlot: (Int) -> Unit
) {
    val connectionState by viewModel.connectionState.collectAsState()
    val deviceName by viewModel.connectedDeviceName.collectAsState()
    val isPowerOn by viewModel.isPowerOn.collectAsState()
    val brightness by viewModel.brightness.collectAsState()
    val rotation by viewModel.rotation.collectAsState()
    val mirror by viewModel.mirror.collectAsState()
    val activeAnim by viewModel.activeAnimationId.collectAsState()
    val ipixelInfo by viewModel.ipixelDeviceInfo.collectAsState()
    val batteryLabel by viewModel.batteryLabel.collectAsState()
    val slotNames by viewModel.slotNames.collectAsState()
    val slotPreviews by viewModel.slotPreviews.collectAsState()
    val panelW by viewModel.drawWidth.collectAsState()
    val panelH by viewModel.drawHeight.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Device Control Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(LedSurface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = deviceName ?: "Sin pantalla conectada",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (connectionState == ConnectionState.READY) {
                                listOfNotNull(capabilities.formFactorLabel, batteryLabel).joinToString(" · ")
                            } else {
                                "Toca para conectar tu gorra, mochila o panel LED"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeAnim != null) {
                            FilledTonalIconButton(
                                onClick = { viewModel.stopActiveLoop() },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Detener", tint = LedPink)
                            }
                        }
                        if (connectionState == ConnectionState.READY) {
                            FilledTonalIconButton(
                                onClick = { viewModel.setPower(!isPowerOn) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    Icons.Default.PowerSettingsNew,
                                    contentDescription = "Encender/Apagar",
                                    tint = if (isPowerOn) LedGreen else Color(0xFF64748B)
                                )
                            }
                        } else {
                            Button(
                                onClick = onOpenDevices,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Conectar")
                            }
                        }
                    }
                }

                // Brightness slider
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.WbSunny,
                        contentDescription = "Brillo",
                        tint = LedAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Slider(
                        value = brightness.toFloat(),
                        onValueChange = { viewModel.setBrightness(it.toInt()) },
                        valueRange = 1f..100f,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$brightness%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(38.dp)
                    )
                }
            }
        }

        if (connectionState == ConnectionState.READY && ipixelInfo != null) {
            val info = ipixelInfo!!
            info.mcuVersionLabel?.let { mcuVer ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Versión del dispositivo",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "v$mcuVer",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val homeChainItems by viewModel.chainItems.collectAsState()
        val homeActiveAnim by viewModel.activeAnimationId.collectAsState()
        val homeActiveChainIdx by viewModel.activeChainStepIndex.collectAsState()
        val isHomeChainPlaying = homeActiveAnim == "chain_sequence"
        var editingChainStep by remember { mutableStateOf<ChainItem?>(null) }
        var showAddChainSheet by remember { mutableStateOf(false) }

        SectionCard("Secuencia") {
            Button(
                onClick = { viewModel.togglePlayChain() },
                enabled = homeChainItems.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (isHomeChainPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isHomeChainPlaying) "Detener secuencia" else "Reproducir (${homeChainItems.size})")
            }

            // Visual 2-column grid: preview tiles with circular (−) remove badge + dashed (+) add tile
            val tileEntries: List<ChainItem?> = homeChainItems + listOf<ChainItem?>(null)
            tileEntries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { step ->
                        if (step != null) {
                            val stepIdx = homeChainItems.indexOfFirst { it.id == step.id }
                            val isCurrent = isHomeChainPlaying && homeActiveChainIdx == stepIdx
                            val previewPixels = remember(step, panelW, panelH) {
                                viewModel.previewChainItem(step, panelW, panelH)
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(
                                            width = if (isCurrent) 2.dp else 1.dp,
                                            color = if (isCurrent) LedCyan else LedSurfaceElevated,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { editingChainStep = step },
                                    colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        LedMatrixPreview(width = panelW, height = panelH, pixels = previewPixels)
                                        Text(
                                            step.title,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${step.durationSec}s · ${step.transition.label}",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                // Circular (−) badge at top-right corner
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(LedPink)
                                        .clickable { viewModel.removeChainItem(step.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("−", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                            }
                        } else {
                            // Dashed (+) add tile
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(148.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Transparent)
                                    .clickable { showAddChainSheet = true },
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawRoundRect(
                                        color = Color(0xFF00E5FF).copy(alpha = 0.55f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = 2.dp.toPx(),
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                                        )
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("+", fontSize = 36.sp, color = LedCyan, fontWeight = FontWeight.Light)
                                    Text("Añadir", fontSize = 12.sp, color = LedCyan)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (showAddChainSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAddChainSheet = false },
                containerColor = LedSurface
            ) {
                var newText by remember { mutableStateOf("HOLA") }
                var newColor by remember { mutableIntStateOf(0x00E5FF) }
                var newDur by remember { mutableIntStateOf(4) }
                var newTrans by remember { mutableStateOf(ChainTransition.NONE) }
                val palette = listOf(0xFF1744, 0x00E5FF, 0x76FF03, 0xFFEA00, 0xD500F9, 0xFFFFFF)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Añadir a la secuencia", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                showAddChainSheet = false
                                onNavigate(MainTab.GALLERY, GallerySection.ANIMATIONS)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Animación") }
                        FilledTonalButton(
                            onClick = {
                                showAddChainSheet = false
                                onNavigate(MainTab.GALLERY, GallerySection.MEDIA)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Imagen") }
                    }
                    HorizontalDivider(color = LedSurfaceElevated)
                    Text("O añadir texto directo", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = newText,
                        onValueChange = { newText = it.take(16) },
                        label = { Text("Texto") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        palette.forEach { col ->
                            val sel = newColor == col
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF000000L or col.toLong()))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                    .clickable { newColor = col }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Duración: ${newDur}s", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { newDur = (newDur - 1).coerceAtLeast(1) }) { Text("−") }
                            OutlinedButton(onClick = { newDur = (newDur + 1).coerceAtMost(30) }) { Text("+") }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChainTransition.entries.forEach { tr ->
                            FilterChip(
                                selected = newTrans == tr,
                                onClick = { newTrans = tr },
                                label = { Text(tr.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (newText.isNotBlank()) {
                                viewModel.addTextToChain(
                                    text = newText,
                                    font = LedFont.PIXEL_3X5,
                                    colorRgb = newColor,
                                    durationSec = newDur,
                                    scrollMode = TextScrollMode.STATIC
                                )
                                val added = viewModel.chainItems.value.lastOrNull()
                                if (added != null) {
                                    viewModel.setChainItemTransition(added.id, newTrans)
                                }
                            }
                            showAddChainSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Guardar texto") }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        editingChainStep?.let { step ->
            ModalBottomSheet(
                onDismissRequest = { editingChainStep = null },
                containerColor = LedSurface
            ) {
                var editDur by remember(step.id) { mutableIntStateOf(step.durationSec) }
                var editTrans by remember(step.id) { mutableStateOf(step.transition) }
                var editText by remember(step.id) { mutableStateOf(if (step is ChainItem.TextStep) step.text else "") }
                var editColor by remember(step.id) { mutableIntStateOf(if (step is ChainItem.TextStep) step.colorRgb else 0x00E5FF) }
                val palette = listOf(0xFF1744, 0x00E5FF, 0x76FF03, 0xFFEA00, 0xD500F9, 0xFFFFFF)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Editar: ${step.title}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    if (step is ChainItem.TextStep) {
                        OutlinedTextField(
                            value = editText,
                            onValueChange = { editText = it.take(16) },
                            label = { Text("Texto") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            palette.forEach { col ->
                                val sel = editColor == col
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF000000L or col.toLong()))
                                        .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                        .clickable { editColor = col }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Duración: ${editDur}s", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { editDur = (editDur - 1).coerceAtLeast(1) }) { Text("−") }
                            OutlinedButton(onClick = { editDur = (editDur + 1).coerceAtMost(30) }) { Text("+") }
                        }
                    }
                    Text("Transición / efecto al finalizar", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChainTransition.entries.forEach { tr ->
                            FilterChip(
                                selected = editTrans == tr,
                                onClick = { editTrans = tr },
                                label = { Text(tr.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.removeChainItem(step.id)
                                editingChainStep = null
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Eliminar", color = LedPink) }
                        Button(
                            onClick = {
                                viewModel.updateChainItem(
                                    id = step.id,
                                    durationSec = editDur,
                                    transition = editTrans,
                                    newText = if (step is ChainItem.TextStep) editText else null,
                                    newColorRgb = if (step is ChainItem.TextStep) editColor else null
                                )
                                editingChainStep = null
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Guardar") }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (capabilities.supportsProgramSlots) {
            SectionCard("Memorias rápidas") {
                val emptyPixels = remember(panelW, panelH) { IntArray(panelW * panelH) }
                (1..5).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { slot ->
                            val label = slotNames[slot]
                            val pixels = slotPreviews[slot] ?: emptyPixels
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onAssignSlot(slot) },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    LedMatrixPreview(width = panelW, height = panelH, pixels = pixels)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "#$slot",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = LedCyan
                                            )
                                            Text(
                                                label ?: "Libre",
                                                fontSize = 11.sp,
                                                fontWeight = if (label != null) FontWeight.Medium else FontWeight.Normal,
                                                color = if (label != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (label != null) {
                                            IconButton(
                                                onClick = { viewModel.switchProgram(slot) },
                                                modifier = Modifier.size(22.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.PlayArrow,
                                                    contentDescription = "Reproducir memoria #$slot",
                                                    tint = LedCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = LedSurface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
            }
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextStudioScreen(viewModel: LedViewModel) {
    val width by viewModel.drawWidth.collectAsState()
    val height by viewModel.drawHeight.collectAsState()
    val activeAnim by viewModel.activeAnimationId.collectAsState()
    val savedTexts by viewModel.savedTexts.collectAsState()

    var textValue by remember { mutableStateOf("HOLA LED") }
    var selectedFont by remember { mutableStateOf(LedFont.PIXEL_3X5) }
    var selectedEffect by remember { mutableStateOf(LedEffectModifier.NONE) }
    var selectedBorder by remember { mutableStateOf(LedBorderStyle.NONE) }
    var scrollMode by remember { mutableStateOf(TextScrollMode.LEFT) }
    var speed by remember { mutableIntStateOf(13) }

    var textColor by remember { mutableIntStateOf(0x00E5FF) }
    var useTextGradient by remember { mutableStateOf(false) }
    var textEndColor by remember { mutableIntStateOf(0xFF4081) }
    var bgColor by remember { mutableIntStateOf(0x000000) }
    var showBgPicker by remember { mutableStateOf(false) }

    var showFontSheet by remember { mutableStateOf(false) }
    var showTransitionSheet by remember { mutableStateOf(false) }
    var showEffectSheet by remember { mutableStateOf(false) }
    var showBorderSheet by remember { mutableStateOf(false) }
    var showAnimCatSheet by remember { mutableStateOf(false) }
    var showStoreCatSheet by remember { mutableStateOf(false) }
    var showChainSheet by remember { mutableStateOf(false) }

    val effectiveEndColor = if (useTextGradient) textEndColor else null
    val (stripW, stripPixels) = remember(textValue, height, selectedFont, textColor, bgColor, effectiveEndColor) {
        PixelLibrary.renderTextStrip(
            text = textValue,
            height = height,
            font = selectedFont,
            colorRgb = textColor,
            bgColorRgb = bgColor,
            endColorRgb = effectiveEndColor
        )
    }

    var previewTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(textValue, scrollMode, speed, stripW, width, selectedEffect) {
        val stepDelay = (220L - speed * 8L).coerceAtLeast(45L)
        var tick = 0
        while (true) {
            previewTick = tick
            tick++
            delay(stepDelay)
        }
    }

    val previewPixels = remember(stripW, stripPixels, width, height, scrollMode, previewTick, selectedEffect, selectedBorder, bgColor, textColor) {
        val base = PixelLibrary.renderTextTransitionFrame(
            stripW = stripW,
            stripPixels = stripPixels,
            viewW = width,
            viewH = height,
            mode = scrollMode,
            step = previewTick,
            bgColorRgb = bgColor
        )
        val withFx = PixelLibrary.applyEffectModifier(base, width, height, selectedEffect, previewTick, textColor)
        PixelLibrary.applyBorderFrame(withFx, width, height, selectedBorder, previewTick)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LedMatrixPreview(width = width, height = height, pixels = previewPixels)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                label = { Text("Mensaje o emojis del teclado") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            FilledTonalIconButton(
                onClick = { viewModel.saveFavoriteText(textValue) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = "Guardar frase")
            }
        }

        if (savedTexts.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                savedTexts.forEach { phrase ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LedSurfaceElevated)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable { textValue = phrase }
                            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(phrase, fontSize = 12.sp, maxLines = 1)
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Quitar",
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { viewModel.removeFavoriteText(phrase) },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Compact 2x2 Filter Pills for Typography, Transition/Movement, Effect, and Border
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactFilterPill(
                    label = selectedFont.label,
                    active = true,
                    modifier = Modifier.weight(1f),
                    onClick = { showFontSheet = true }
                )
                CompactFilterPill(
                    label = scrollMode.label,
                    active = scrollMode != TextScrollMode.STATIC,
                    modifier = Modifier.weight(1f),
                    onClick = { showTransitionSheet = true }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactFilterPill(
                    label = if (selectedEffect == LedEffectModifier.NONE) "Efecto" else selectedEffect.label,
                    active = selectedEffect != LedEffectModifier.NONE,
                    modifier = Modifier.weight(1f),
                    onClick = { showEffectSheet = true }
                )
                CompactFilterPill(
                    label = if (selectedBorder == LedBorderStyle.NONE) "Borde" else selectedBorder.label,
                    active = selectedBorder != LedBorderStyle.NONE,
                    modifier = Modifier.weight(1f),
                    onClick = { showBorderSheet = true }
                )
            }
        }

        if (scrollMode != TextScrollMode.STATIC || selectedEffect != LedEffectModifier.NONE) {
            SectionCard("Velocidad de animación") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Lento", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = speed.toFloat(),
                        onValueChange = { speed = it.toInt() },
                        valueRange = 1f..20f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("$speed", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        SectionCard("Color del texto") {
            GradientColorPicker(
                selectedColor = textColor,
                onColorSelected = { textColor = it },
                allowBlack = false,
                defaultExpandedGradient = false
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // OPTIONAL 2-color text gradient (OFF by default!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Degradado entre 2 colores", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Opcional · desactivado usa color sólido", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = useTextGradient, onCheckedChange = { useTextGradient = it })
            }

            AnimatedVisibility(visible = useTextGradient) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Segundo color del degradado", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    GradientColorPicker(
                        selectedColor = textEndColor,
                        onColorSelected = { textEndColor = it },
                        allowBlack = false,
                        defaultExpandedGradient = false
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showBgPicker = !showBgPicker }
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Fondo (#%06X)".format(bgColor and 0xFFFFFF),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (showBgPicker) "Ocultar" else "Cambiar fondo",
                    fontSize = 12.sp,
                    color = LedCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
            AnimatedVisibility(visible = showBgPicker) {
                GradientColorPicker(
                    selectedColor = bgColor,
                    onColorSelected = { bgColor = it },
                    allowBlack = true,
                    defaultExpandedGradient = false
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    viewModel.sendStyledText(
                        text = textValue,
                        font = selectedFont,
                        colorRgb = textColor,
                        bgColorRgb = bgColor,
                        scrollMode = scrollMode,
                        speed = speed,
                        effect = selectedEffect,
                        border = selectedBorder,
                        endColorRgb = effectiveEndColor
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Enviar texto", fontWeight = FontWeight.SemiBold)
            }
            FilledTonalIconButton(
                onClick = {
                    viewModel.addTextToChain(
                        text = textValue,
                        font = selectedFont,
                        colorRgb = textColor,
                        scrollMode = scrollMode,
                        effect = selectedEffect
                    )
                },
                modifier = Modifier.size(50.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Añadir a secuencia")
            }
            if (activeAnim == "scroll_text") {
                FilledTonalIconButton(
                    onClick = { viewModel.stopActiveLoop() },
                    modifier = Modifier.size(50.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Detener", tint = LedPink)
                }
            }
        }
    }

    if (showFontSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFontSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LedSurface
        ) {
            FontListSheet(
                selectedFont = selectedFont,
                previewColor = textColor,
                onSelect = {
                    selectedFont = it
                    showFontSheet = false
                }
            )
        }
    }

    if (showTransitionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTransitionSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LedSurface
        ) {
            TransitionListSheet(
                selectedMode = scrollMode,
                onSelect = {
                    scrollMode = it
                    showTransitionSheet = false
                }
            )
        }
    }

    if (showEffectSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEffectSheet = false },
            containerColor = LedSurface
        ) {
            EffectListSheet(
                selectedEffect = selectedEffect,
                onSelect = {
                    selectedEffect = it
                    showEffectSheet = false
                }
            )
        }
    }

    if (showBorderSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBorderSheet = false },
            containerColor = LedSurface
        ) {
            BorderListSheet(
                selectedBorder = selectedBorder,
                onSelect = {
                    selectedBorder = it
                    showBorderSheet = false
                }
            )
        }
    }
}

@Composable
private fun BorderListSheet(
    selectedBorder: LedBorderStyle,
    onSelect: (LedBorderStyle) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Selecciona borde animado", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(4.dp))
        LedBorderStyle.entries.forEach { border ->
            val selected = border == selectedBorder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) LedSurfaceElevated else Color.Transparent)
                    .clickable { onSelect(border) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(border.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(border.subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (selected) Icon(Icons.Default.Check, null, tint = LedCyan)
            }
        }
    }
}

@Composable
private fun SelectorRow(
    label: String,
    value: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TransitionListSheet(
    selectedMode: TextScrollMode,
    onSelect: (TextScrollMode) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Movimiento y transiciones", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        LazyColumn(
            modifier = Modifier.height(420.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(TextScrollMode.entries) { mode ->
                val isSelected = mode == selectedMode
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(mode) },
                    colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(selected = isSelected, onClick = { onSelect(mode) })
                        Column(Modifier.weight(1f)) {
                            Text(mode.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(mode.subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = LedCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FontListSheet(
    selectedFont: LedFont,
    previewColor: Int,
    onSelect: (LedFont) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Seleccionar tipografía", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        LazyColumn(
            modifier = Modifier.height(420.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LedFont.entries) { font ->
                val isSelected = font == selectedFont
                val samplePixels = remember(font, previewColor) {
                    val (sw, sp) = PixelLibrary.renderTextStrip("AB 12", 12, font, previewColor)
                    PixelLibrary.sliceWindow(sw, sp, 24, 12, (sw - 24) / 2)
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .border(
                            width = if (isSelected) 1.5.dp else 0.dp,
                            color = if (isSelected) LedCyan else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelect(font) },
                    colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = isSelected, onClick = { onSelect(font) })
                        Column(Modifier.weight(1f)) {
                            Text(font.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(font.subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.width(92.dp)) {
                            LedMatrixPreview(width = 24, height = 12, pixels = samplePixels)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectListSheet(
    selectedEffect: LedEffectModifier,
    onSelect: (LedEffectModifier) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Efecto combinado", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        LedEffectModifier.entries.forEach { eff ->
            val isSelected = eff == selectedEffect
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(eff) },
                colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = isSelected, onClick = { onSelect(eff) })
                    Column(Modifier.weight(1f)) {
                        Text(eff.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(eff.subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isSelected) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = LedCyan)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryScreen(
    viewModel: LedViewModel,
    capabilities: DeviceCapabilities,
    section: GallerySection,
    onSectionChange: (GallerySection) -> Unit,
    pendingAssignSlot: Int? = null,
    onClearPendingSlot: () -> Unit = {},
    onAssignedSlot: () -> Unit = {}
) {
    val width by viewModel.drawWidth.collectAsState()
    val height by viewModel.drawHeight.collectAsState()
    val activeAnim by viewModel.activeAnimationId.collectAsState()
    val chainItems by viewModel.chainItems.collectAsState()
    val activeChainIdx by viewModel.activeChainStepIndex.collectAsState()
    val storeItems by viewModel.storeItems.collectAsState()
    val storeLoading by viewModel.storeLoading.collectAsState()
    val storeError by viewModel.storeError.collectAsState()
    val storeCachedIds by viewModel.storeCachedIds.collectAsState()
    val context = LocalContext.current

    var selectedCategory by remember { mutableStateOf(AnimationCategory.ALL) }
    var storeCategory by remember { mutableStateOf("Todas") }
    var storeQuery by remember { mutableStateOf("") }
    var galleryEffect by remember { mutableStateOf(LedEffectModifier.NONE) }
    var galleryBorder by remember { mutableStateOf(LedBorderStyle.NONE) }
    var showEffectSheet by remember { mutableStateOf(false) }
    var showBorderSheet by remember { mutableStateOf(false) }
    var showAnimCatSheet by remember { mutableStateOf(false) }
    var showStoreCatSheet by remember { mutableStateOf(false) }
    var showChainSheet by remember { mutableStateOf(false) }

    var loadedMedia by remember { mutableStateOf<LoadedMedia?>(null) }
    var croppedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var mediaScrollLeft by remember { mutableStateOf(false) }
    var mediaShowStyle by remember { mutableIntStateOf(1) }
    var showMediaEffectSheet by remember { mutableStateOf(false) }
    var mediaRotationDeg by remember { mutableIntStateOf(0) }
    var mediaCropFill by remember { mutableStateOf(false) }
    var showCropSheet by remember { mutableStateOf(false) }
    var qrContent by remember { mutableStateOf("https://orfanik.local") }
    var qrPreview by remember { mutableStateOf<Bitmap?>(null) }
    var programSlot by remember { mutableIntStateOf(1) }
    var slotTargetPreset by remember { mutableStateOf<LedAnimationPreset?>(null) }
    var slotTargetStore by remember { mutableStateOf<StoreItem?>(null) }
    val slotNames by viewModel.slotNames.collectAsState()
    val slotPreviews by viewModel.slotPreviews.collectAsState()
    val animationSpeed by viewModel.animationSpeed.collectAsState()
    val panelW by viewModel.drawWidth.collectAsState()
    val panelH by viewModel.drawHeight.collectAsState()

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val loaded = MediaUtils.loadFromUri(context, uri, width, height)
            loadedMedia = loaded
            croppedBitmap = loaded?.previewBitmap
            mediaRotationDeg = 0
            if (loaded != null && !loaded.isGif && loaded.originalBitmap != null) {
                showCropSheet = true
            }
        }
    }

    var previewTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(section) {
        if (section == GallerySection.STORE) {
            viewModel.refreshStore(forceRefresh = false)
        }
        if (section == GallerySection.ANIMATIONS || section == GallerySection.STORE) {
            while (true) {
                delay(450L)
                previewTick++
            }
        }
    }
    LaunchedEffect(section, storeItems) {
        if (section == GallerySection.STORE && storeItems.isNotEmpty()) {
            viewModel.prefetchStorePreviews(storeItems)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                GallerySection.entries.forEach { sec ->
                    val selected = section == sec
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSectionChange(sec) }
                            .padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = sec.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (selected) LedCyan else Color.Transparent)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        }

        if (pendingAssignSlot != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = LedCyan.copy(alpha = 0.14f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Asignando a Memoria #$pendingAssignSlot",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LedCyan
                        )
                        Text(
                            "Toca un elemento para guardarlo en este slot",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Cancelar",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LedCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onClearPendingSlot() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (section == GallerySection.ANIMATIONS || section == GallerySection.STORE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (section == GallerySection.ANIMATIONS) {
                    CompactFilterPill(
                        label = selectedCategory.label,
                        active = selectedCategory != AnimationCategory.ALL,
                        modifier = Modifier.weight(1f),
                        onClick = { showAnimCatSheet = true }
                    )
                } else {
                    CompactFilterPill(
                        label = storeCategory,
                        active = storeCategory != "Todas",
                        modifier = Modifier.weight(1f),
                        onClick = { showStoreCatSheet = true }
                    )
                }
                CompactFilterPill(
                    label = if (galleryEffect == LedEffectModifier.NONE) "Efecto" else galleryEffect.label,
                    active = galleryEffect != LedEffectModifier.NONE,
                    modifier = Modifier.weight(1f),
                    onClick = { showEffectSheet = true }
                )
                if (selectedCategory != AnimationCategory.STICKERS || section == GallerySection.STORE) {
                    CompactFilterPill(
                        label = if (galleryBorder == LedBorderStyle.NONE) "Borde" else galleryBorder.label,
                        active = galleryBorder != LedBorderStyle.NONE,
                        modifier = Modifier.weight(1f),
                        onClick = { showBorderSheet = true }
                    )
                }
                if (section == GallerySection.ANIMATIONS && chainItems.isNotEmpty()) {
                    CompactFilterPill(
                        label = "Cadena (${chainItems.size})",
                        active = activeAnim == "chain_sequence",
                        modifier = Modifier.weight(1f),
                        onClick = { showChainSheet = true }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Velocidad",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = animationSpeed.toFloat(),
                    onValueChange = { viewModel.setAnimationSpeed(it.toInt()) },
                    valueRange = 1f..10f,
                    steps = 8,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "$animationSpeed/10",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LedCyan
                )
            }
        }

        when (section) {
            GallerySection.ANIMATIONS -> {
                if (selectedCategory == AnimationCategory.STICKERS) {
                    PixelLibrary.EMOJIS.chunked(3).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowItems.forEach { emoji ->
                                val pixels = remember(emoji.id, width, height) {
                                    PixelLibrary.renderEmojiPixels(emoji, width, height)
                                }
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { viewModel.sendEmoji(emoji, effect = galleryEffect) },
                                    colors = CardDefaults.cardColors(containerColor = LedSurface)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        LedMatrixPreview(width = panelW, height = panelH, pixels = pixels)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "${emoji.badge} ${emoji.name}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                Icons.Default.Add,
                                                contentDescription = "Encadenar",
                                                tint = LedAmber,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable { viewModel.addEmojiToChain(emoji, effect = galleryEffect) }
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    val filtered = remember(selectedCategory, height) {
                        val base = when (selectedCategory) {
                            AnimationCategory.ALL -> PixelLibrary.ANIMATIONS + PixelLibrary.EYE_PRESETS
                            AnimationCategory.EYES -> PixelLibrary.EYE_PRESETS
                            else -> PixelLibrary.ANIMATIONS.filter { it.category == selectedCategory }
                        }
                        base.filter { height >= it.minHeight }
                    }

                    PresetGrid(
                        presets = filtered,
                        width = width,
                        height = height,
                        previewTick = previewTick,
                        activeAnimId = activeAnim,
                        effect = galleryEffect,
                        onToggle = { preset ->
                            val slot = pendingAssignSlot
                            if (slot != null) {
                                viewModel.savePresetToSlot(preset, galleryEffect, galleryBorder, slot)
                                onAssignedSlot()
                            } else {
                                viewModel.toggleAnimation(preset, galleryEffect, galleryBorder)
                            }
                        },
                        onAddChain = { viewModel.addAnimationToChain(it, effect = galleryEffect) },
                        onSaveSlot = { preset ->
                            val slot = pendingAssignSlot
                            if (slot != null) {
                                viewModel.savePresetToSlot(preset, galleryEffect, galleryBorder, slot)
                                onAssignedSlot()
                            } else {
                                slotTargetPreset = preset
                            }
                        }
                    )
                }
            }

            GallerySection.STORE -> {
                var storeResFilter by remember { mutableStateOf("Todas") }
                val compatibleStore = remember(storeItems, width, height) {
                    storeItems.filter { it.isCompatibleWith(width, height) }
                }
                val storeCategories = remember(compatibleStore) {
                    listOf("Todas") + compatibleStore.map { it.category }.distinct().sorted()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = storeQuery,
                        onValueChange = { storeQuery = it },
                        placeholder = { Text("Buscar en ${compatibleStore.size} animaciones...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = { viewModel.refreshStore(forceRefresh = true) },
                        enabled = !storeLoading,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar catálogo")
                    }
                }

                if (height >= 32) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Todas", "64×64 HD", "32×16").forEach { resOpt ->
                            val sel = storeResFilter == resOpt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
                                    .border(1.dp, if (sel) LedCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .clickable { storeResFilter = resOpt }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(resOpt, fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }

                if (storeError != null && storeItems.isEmpty()) {
                    SectionCard("Sin conexión a la tienda") {
                        Text(
                            storeError ?: "Error cargando catálogo",
                            fontSize = 12.sp,
                            color = LedPink
                        )
                        FilledTonalButton(onClick = { viewModel.refreshStore(forceRefresh = true) }) {
                            Text("Reintentar")
                        }
                    }
                }

                val filteredStore = remember(compatibleStore, storeCategory, storeQuery, storeResFilter, height) {
                    compatibleStore.filter { item ->
                        val matchesCat = storeCategory == "Todas" || item.category == storeCategory
                        val matchesQuery = storeQuery.isBlank() || item.title.contains(storeQuery, ignoreCase = true)
                        val matchesRes = when {
                            height < 32 || storeResFilter == "Todas" -> true
                            storeResFilter == "64×64 HD" -> item.height >= 32
                            else -> item.height < 32
                        }
                        matchesCat && matchesQuery && matchesRes
                    }
                }

                filteredStore.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { item ->
                            val isPlaying = activeAnim == "store:${item.id}"
                            val isCached = storeCachedIds.contains(item.id)
                            val cachedFrames = remember(item.id, isCached, width, height) {
                                if (isCached) viewModel.getCachedStoreFrames(item.id, width, height) else emptyList()
                            }
                            val currentPixels = if (cachedFrames.isNotEmpty()) {
                                cachedFrames[previewTick % cachedFrames.size]
                            } else {
                                null
                            }
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(
                                        width = if (isPlaying) 2.dp else 0.dp,
                                        color = if (isPlaying) LedCyan else Color.Transparent,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable {
                                        val slot = pendingAssignSlot
                                        if (slot != null) {
                                            viewModel.sendStoreItem(
                                                item,
                                                galleryEffect,
                                                galleryBorder,
                                                slot = slot,
                                                saveToSlot = true
                                            )
                                            onAssignedSlot()
                                        } else {
                                            viewModel.sendStoreItem(item, galleryEffect, galleryBorder)
                                        }
                                    },
                                colors = CardDefaults.cardColors(containerColor = LedSurface)
                            ) {
                                Column(
                                    Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (currentPixels != null) {
                                        LedMatrixPreview(width = width, height = height, pixels = currentPixels)
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(64.dp)
                                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "${item.width}×${item.height}",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.title,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${item.category} · ${item.width}×${item.height}" + if (isCached) " · Listo" else " · Descargar",
                                                fontSize = 10.sp,
                                                color = if (isPlaying) LedCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val slot = pendingAssignSlot
                                                if (slot != null) {
                                                    viewModel.sendStoreItem(
                                                        item,
                                                        galleryEffect,
                                                        galleryBorder,
                                                        slot = slot,
                                                        saveToSlot = true
                                                    )
                                                    onAssignedSlot()
                                                } else {
                                                    slotTargetStore = item
                                                }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Star,
                                                contentDescription = "Guardar en memoria rápida",
                                                tint = LedCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            GallerySection.MEDIA -> {
                SectionCard("Imagen o GIF desde tu galería") {
                    val media = loadedMedia
                    val transformedBitmap = if (media != null && !media.isGif) {
                        croppedBitmap ?: media.previewBitmap
                    } else {
                        media?.previewBitmap
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { pickerLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Elegir")
                        }
                        Button(
                            onClick = {
                                val m = loadedMedia ?: return@Button
                                if (m.isGif) {
                                    viewModel.sendRawGif(m.rawBytes, idPro = programSlot)
                                } else {
                                    transformedBitmap?.let {
                                        viewModel.sendBitmapAsYstp(
                                            bitmap = it,
                                            idPro = programSlot,
                                            scrollLeft = mediaShowStyle == 19,
                                            showStyleOverride = mediaShowStyle
                                        )
                                    }
                                }
                            },
                            enabled = loadedMedia != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (loadedMedia?.isGif == true) "Enviar GIF" else "Enviar imagen")
                        }
                    }
                    transformedBitmap?.let { bmp ->
                        Spacer(Modifier.height(10.dp))
                        val rgb = remember(bmp) { MediaUtils.bitmapToRgbArray(bmp) }
                        LedMatrixPreview(width = bmp.width, height = bmp.height, pixels = rgb)
                        if (media != null && !media.isGif) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { showCropSheet = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Recortar / girar", fontSize = 12.sp)
                                }
                                val currentEffectName = com.openloy.led.protocol.RhxProgramBuilder.IMAGE_EFFECTS
                                    .firstOrNull { it.first == mediaShowStyle }?.second ?: "Estática"
                                OutlinedButton(
                                    onClick = { showMediaEffectSheet = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(currentEffectName, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (showMediaEffectSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showMediaEffectSheet = false },
                        containerColor = LedSurface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Efecto para imagen", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(Modifier.height(4.dp))
                            com.openloy.led.protocol.RhxProgramBuilder.IMAGE_EFFECTS.forEach { (styleId, name) ->
                                val isSel = mediaShowStyle == styleId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSel) LedSurfaceElevated else Color.Transparent)
                                        .clickable {
                                            mediaShowStyle = styleId
                                            mediaScrollLeft = styleId == 19
                                            showMediaEffectSheet = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(name, fontSize = 14.sp, fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                                    if (isSel) Icon(Icons.Default.Check, null, tint = LedCyan, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }

                if (showCropSheet && loadedMedia?.originalBitmap != null) {
                    com.openloy.led.ui.components.PhotoCropDialog(
                        originalBitmap = loadedMedia!!.originalBitmap!!,
                        panelWidth = width,
                        panelHeight = height,
                        initialRotationDeg = mediaRotationDeg,
                        onDismiss = { showCropSheet = false },
                        onApply = { resultBmp, newRot ->
                            croppedBitmap = resultBmp
                            mediaRotationDeg = newRot
                            showCropSheet = false
                        }
                    )
                }

                if (capabilities.supportsQrCode) {
                    SectionCard("Código QR en pantalla") {
                        OutlinedTextField(
                            value = qrContent,
                            onValueChange = { qrContent = it },
                            label = { Text("URL o texto del QR") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { qrPreview = viewModel.sendQrCode(qrContent, idPro = programSlot) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Generar y enviar")
                            }
                            qrPreview?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "QR",
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                )
                            }
                        }
                    }
                }

                if (capabilities.supportsProgramSlots) {
                    SectionCard("Memoria de programas (LOY)") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(onClick = { programSlot = (programSlot - 1).coerceAtLeast(1) }) { Text("-") }
                            Text("Slot $programSlot", fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = { programSlot = (programSlot + 1).coerceAtMost(8) }) { Text("+") }
                            Spacer(Modifier.weight(1f))
                            FilledTonalButton(onClick = { viewModel.switchProgram(programSlot) }) {
                                Text("Mostrar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChainSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChainSheet = false },
            containerColor = LedSurface
        ) {
            val isChainPlaying = activeAnim == "chain_sequence"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Secuencia encadenada (${chainItems.size} pasos)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.togglePlayChain() },
                        modifier = Modifier.weight(1f),
                        colors = if (isChainPlaying) ButtonDefaults.buttonColors(containerColor = LedPink) else ButtonDefaults.buttonColors()
                    ) {
                        Icon(if (isChainPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isChainPlaying) "Detener" else "Reproducir")
                    }
                    if (chainItems.isNotEmpty()) {
                        OutlinedButton(onClick = { viewModel.clearChain(); showChainSheet = false }) {
                            Text("Vaciar")
                        }
                    }
                }
                chainItems.forEachIndexed { idx, step ->
                    val isCurrent = activeChainIdx == idx && isChainPlaying
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(if (isCurrent) 1.5.dp else 0.dp, if (isCurrent) LedGreen else Color.Transparent, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("${idx + 1}.", fontWeight = FontWeight.Bold, color = if (isCurrent) LedGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(step.badge, fontSize = 18.sp)
                            Column(Modifier.weight(1f)) {
                                Text(step.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${step.durationSec}s · ⇄ ${step.transition.label}", fontSize = 11.sp, color = LedCyan)
                            }
                            FilterChip(
                                selected = step.transition != ChainTransition.NONE,
                                onClick = {
                                    val all = ChainTransition.entries
                                    viewModel.setChainItemTransition(step.id, all[(all.indexOf(step.transition) + 1) % all.size])
                                },
                                label = { Text(step.transition.label, fontSize = 10.sp) }
                            )
                            IconButton(onClick = { viewModel.moveChainItem(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                            }
                            IconButton(onClick = { viewModel.moveChainItem(idx, 1) }, enabled = idx < chainItems.lastIndex, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar")
                            }
                            IconButton(onClick = { viewModel.removeChainItem(step.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Quitar", tint = LedPink)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showChainSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChainSheet = false },
            containerColor = LedSurface
        ) {
            val isChainPlaying = activeAnim == "chain_sequence"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Secuencia encadenada (${chainItems.size} pasos)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.togglePlayChain() },
                        modifier = Modifier.weight(1f),
                        colors = if (isChainPlaying) ButtonDefaults.buttonColors(containerColor = LedPink) else ButtonDefaults.buttonColors()
                    ) {
                        Icon(if (isChainPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isChainPlaying) "Detener" else "Reproducir")
                    }
                    if (chainItems.isNotEmpty()) {
                        OutlinedButton(onClick = { viewModel.clearChain(); showChainSheet = false }) {
                            Text("Vaciar")
                        }
                    }
                }
                chainItems.forEachIndexed { idx, step ->
                    val isCurrent = activeChainIdx == idx && isChainPlaying
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(if (isCurrent) 1.5.dp else 0.dp, if (isCurrent) LedGreen else Color.Transparent, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("${idx + 1}.", fontWeight = FontWeight.Bold, color = if (isCurrent) LedGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(step.badge, fontSize = 18.sp)
                            Column(Modifier.weight(1f)) {
                                Text(step.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${step.durationSec}s · ⇄ ${step.transition.label}", fontSize = 11.sp, color = LedCyan)
                            }
                            FilterChip(
                                selected = step.transition != ChainTransition.NONE,
                                onClick = {
                                    val all = ChainTransition.entries
                                    viewModel.setChainItemTransition(step.id, all[(all.indexOf(step.transition) + 1) % all.size])
                                },
                                label = { Text(step.transition.label, fontSize = 10.sp) }
                            )
                            IconButton(onClick = { viewModel.moveChainItem(idx, -1) }, enabled = idx > 0, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                            }
                            IconButton(onClick = { viewModel.moveChainItem(idx, 1) }, enabled = idx < chainItems.lastIndex, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar")
                            }
                            IconButton(onClick = { viewModel.removeChainItem(step.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Quitar", tint = LedPink)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showEffectSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEffectSheet = false },
            containerColor = LedSurface
        ) {
            EffectListSheet(
                selectedEffect = galleryEffect,
                onSelect = {
                    galleryEffect = it
                    showEffectSheet = false
                }
            )
        }
    }

    if (showBorderSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBorderSheet = false },
            containerColor = LedSurface
        ) {
            BorderListSheet(
                selectedBorder = galleryBorder,
                onSelect = {
                    galleryBorder = it
                    showBorderSheet = false
                }
            )
        }
    }

    if (showAnimCatSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAnimCatSheet = false },
            containerColor = LedSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Categoría", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
                AnimationCategory.entries.forEach { cat ->
                    val count = if (cat == AnimationCategory.ALL) PixelLibrary.ANIMATIONS.size else PixelLibrary.ANIMATIONS.count { it.category == cat }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedCategory = cat
                                showAnimCatSheet = false
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${cat.label} ($count)", fontSize = 14.sp)
                        if (selectedCategory == cat) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = LedCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showStoreCatSheet) {
        val storeCategories = remember(storeItems) {
            listOf("Todas") + storeItems.map { it.category }.distinct().sorted()
        }
        ModalBottomSheet(
            onDismissRequest = { showStoreCatSheet = false },
            containerColor = LedSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Categorías de la Tienda", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
                storeCategories.forEach { cat ->
                    val count = if (cat == "Todas") storeItems.size else storeItems.count { it.category == cat }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                storeCategory = cat
                                showStoreCatSheet = false
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$cat ($count)", fontSize = 14.sp)
                        if (storeCategory == cat) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = LedCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    if (slotTargetPreset != null || slotTargetStore != null) {
        val targetName = slotTargetPreset?.name ?: slotTargetStore?.title ?: ""
        AlertDialog(
            onDismissRequest = { slotTargetPreset = null; slotTargetStore = null },
            title = { Text("Guardar en memoria rápida", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Elige el slot donde guardar \"$targetName\" (también accesible con el botón físico):", fontSize = 12.sp)
                    (1..5).forEach { s ->
                        val cur = slotNames[s]
                        FilledTonalButton(
                            onClick = {
                                slotTargetPreset?.let { p ->
                                    viewModel.savePresetToSlot(p, galleryEffect, galleryBorder, s)
                                }
                                slotTargetStore?.let { st ->
                                    viewModel.sendStoreItem(st, galleryEffect, galleryBorder, slot = s, saveToSlot = true)
                                }
                                slotTargetPreset = null
                                slotTargetStore = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (cur != null) "Slot $s · $cur (reemplazar)" else "Slot $s · Libre", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { slotTargetPreset = null; slotTargetStore = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CompactFilterPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (active) LedCyan else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PresetGrid(
    presets: List<LedAnimationPreset>,
    width: Int,
    height: Int,
    previewTick: Int,
    activeAnimId: String?,
    effect: LedEffectModifier,
    onToggle: (LedAnimationPreset) -> Unit,
    onAddChain: (LedAnimationPreset) -> Unit,
    onSaveSlot: (LedAnimationPreset) -> Unit
) {
    presets.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { preset ->
                val isPlaying = activeAnimId == preset.id
                val pixels = remember(preset.id, previewTick, width, height, effect) {
                    val base = preset.renderFrame(previewTick % preset.frameCount, width, height)
                    PixelLibrary.applyEffectModifier(base, width, height, effect, previewTick)
                }
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = if (isPlaying) 2.dp else 0.dp,
                            color = if (isPlaying) LedCyan else Color.Transparent,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onToggle(preset) },
                    colors = CardDefaults.cardColors(containerColor = LedSurface)
                ) {
                    Column(
                        Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LedMatrixPreview(width = width, height = height, pixels = pixels)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    preset.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isPlaying) {
                                    Text("EN VIVO", fontSize = 10.sp, color = LedCyan, fontWeight = FontWeight.Bold)
                                }
                            }
                            IconButton(
                                onClick = { onSaveSlot(preset) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = "Guardar en slot",
                                    tint = LedCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onAddChain(preset) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Encadenar",
                                    tint = LedAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun DrawStudioScreen(viewModel: LedViewModel) {
    val gridW by viewModel.drawWidth.collectAsState()
    val gridH by viewModel.drawHeight.collectAsState()
    val pixels by viewModel.drawPixels.collectAsState()
    val canUndo by viewModel.canUndo.collectAsState()

    var selectedColor by remember { mutableIntStateOf(0x00E5FF) }
    var activeTool by remember { mutableStateOf(DrawTool.PEN) }
    var mirrorSymmetry by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableIntStateOf(1) }
    var viewX by remember { mutableIntStateOf(0) }
    var viewY by remember { mutableIntStateOf(0) }

    val supportsZoom = gridW >= 64 || gridH >= 64
    val effectiveZoom = if (supportsZoom) zoomLevel else 1
    val winW = (gridW / effectiveZoom).coerceAtLeast(8)
    val winH = (gridH / effectiveZoom).coerceAtLeast(8)
    val clampedX = viewX.coerceIn(0, (gridW - winW).coerceAtLeast(0))
    val clampedY = viewY.coerceIn(0, (gridH - winH).coerceAtLeast(0))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (supportsZoom) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(1 to "1× (${gridW}×${gridH})", 2 to "2×", 4 to "4×").forEach { (z, label) ->
                    val sel = zoomLevel == z
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
                            .border(1.dp, if (sel) LedCyan else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable {
                                zoomLevel = z
                                if (z == 1) { viewX = 0; viewY = 0 }
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                if (effectiveZoom > 1) {
                    LedMatrixPreview(
                        width = gridW,
                        height = gridH,
                        pixels = pixels,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }
            if (effectiveZoom > 1) {
                val stepX = (winW / 2).coerceAtLeast(1)
                val stepY = (winH / 2).coerceAtLeast(1)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(onClick = { viewX = (clampedX - stepX).coerceAtLeast(0) }, modifier = Modifier.weight(1f)) { Text("←") }
                    FilledTonalButton(onClick = { viewY = (clampedY - stepY).coerceAtLeast(0) }, modifier = Modifier.weight(1f)) { Text("↑") }
                    FilledTonalButton(onClick = { viewY = (clampedY + stepY).coerceAtMost((gridH - winH).coerceAtLeast(0)) }, modifier = Modifier.weight(1f)) { Text("↓") }
                    FilledTonalButton(onClick = { viewX = (clampedX + stepX).coerceAtMost((gridW - winW).coerceAtLeast(0)) }, modifier = Modifier.weight(1f)) { Text("→") }
                }
            }
        }

        LedMatrixPreview(
            width = gridW,
            height = gridH,
            pixels = pixels,
            interactive = true,
            viewportX = clampedX,
            viewportY = clampedY,
            viewportW = winW,
            viewportH = winH,
            onPixelTouched = { x, y ->
                when (activeTool) {
                    DrawTool.PEN -> viewModel.setDrawPixel(x, y, selectedColor, mirrorX = mirrorSymmetry)
                    DrawTool.ERASER -> viewModel.setDrawPixel(x, y, 0x000000, mirrorX = mirrorSymmetry)
                    DrawTool.FILL -> viewModel.floodFillDraw(x, y, selectedColor)
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DrawTool.entries.forEach { tool ->
                val sel = activeTool == tool
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
                        .border(
                            1.dp,
                            if (sel) LedCyan else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { activeTool = tool }
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tool.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (mirrorSymmetry) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
                    .border(
                        1.dp,
                        if (mirrorSymmetry) LedCyan else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { mirrorSymmetry = !mirrorSymmetry }
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Simetría",
                    fontSize = 12.sp,
                    fontWeight = if (mirrorSymmetry) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }

        SectionCard("Color de pincel") {
            GradientColorPicker(
                selectedColor = selectedColor,
                onColorSelected = {
                    selectedColor = it
                    if (activeTool == DrawTool.ERASER && it != 0x000000) {
                        activeTool = DrawTool.PEN
                    }
                },
                allowBlack = false,
                defaultExpandedGradient = false
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(onClick = { viewModel.shiftDrawCanvas(-1, 0) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mover izq.")
            }
            FilledTonalIconButton(onClick = { viewModel.shiftDrawCanvas(0, -1) }) {
                Icon(Icons.Default.KeyboardArrowUp, "Mover arriba")
            }
            FilledTonalIconButton(onClick = { viewModel.shiftDrawCanvas(0, 1) }) {
                Icon(Icons.Default.KeyboardArrowDown, "Mover abajo")
            }
            FilledTonalIconButton(onClick = { viewModel.shiftDrawCanvas(1, 0) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mover der.")
            }
            Spacer(Modifier.weight(1f))
            FilledTonalIconButton(onClick = { viewModel.undoDraw() }, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer")
            }
            FilledTonalIconButton(onClick = { viewModel.resendDrawCanvas() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Reenviar")
            }
            FilledTonalIconButton(onClick = { viewModel.clearScreenRect() }) {
                Icon(Icons.Default.Delete, contentDescription = "Limpiar", tint = LedPink)
            }
        }

        SectionCard("Estampar sticker en el lienzo") {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PixelLibrary.EMOJIS.forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LedSurfaceElevated)
                            .clickable { viewModel.sendEmoji(emoji, alsoLoadToCanvas = true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji.badge, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtrasScreen(
    viewModel: LedViewModel,
    capabilities: DeviceCapabilities
) {
    val activeGame by viewModel.activeGame.collectAsState()
    val activeAnim by viewModel.activeAnimationId.collectAsState()
    val isRhythmActive by viewModel.isRhythmActive.collectAsState()
    val rhythmLevels by viewModel.rhythmLevels.collectAsState()
    val score by viewModel.gameScore.collectAsState()
    val protocolKind by viewModel.protocolKind.collectAsState()
    val context = LocalContext.current
    var rhythmStyle by remember { mutableIntStateOf(0) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startRhythmVisualizer(rhythmStyle)
    }
    var redScore by remember { mutableIntStateOf(0) }
    var blueScore by remember { mutableIntStateOf(0) }
    var ambientColor by remember { mutableIntStateOf(0x00E5FF) }

    var selectedClockStyle by remember { mutableIntStateOf(1) }
    var clock24h by remember { mutableStateOf(true) }
    var clockShowDate by remember { mutableStateOf(false) }

    val clockStyles = if (protocolKind == LedProtocolKind.LOY) {
        listOf(
            0 to "Diseño nativo 1",
            1 to "Diseño nativo 2",
            2 to "Diseño nativo 3",
            3 to "Diseño nativo 4",
            4 to "Diseño nativo 5"
        )
    } else {
        listOf(
            1 to "Digital con fecha",
            2 to "Apilado HH / MM",
            3 to "Marco neón",
            4 to "Analógico"
        )
    }
    var customTimerMinutes by remember { mutableStateOf("3") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(if (protocolKind == LedProtocolKind.LOY) "Reloj Nativo" else "Estilos de Reloj") {
            if (protocolKind == LedProtocolKind.LOY) {
                Text(
                    "El firmware stock LOY solo incluye un diseño de reloj nativo.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { viewModel.showClock(0, clock24h, clockShowDate) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Mostrar reloj")
                    }
                    OutlinedButton(
                        onClick = { viewModel.syncClock() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Sincronizar hora")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("24h", fontSize = 12.sp)
                        Switch(checked = clock24h, onCheckedChange = {
                            clock24h = it
                            viewModel.showClock(selectedClockStyle, clock24h, clockShowDate)
                        })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mostrar fecha", fontSize = 12.sp)
                        Switch(checked = clockShowDate, onCheckedChange = {
                            clockShowDate = it
                            viewModel.showClock(selectedClockStyle, clock24h, clockShowDate)
                        })
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    clockStyles.forEach { (styleId, name) ->
                        val isSel = selectedClockStyle == styleId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) LedSurfaceElevated else Color.Transparent)
                                .clickable {
                                    selectedClockStyle = styleId
                                    viewModel.showClock(styleId, clock24h, clockShowDate)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Estilo $styleId · $name", fontSize = 13.sp, fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                            if (isSel) Icon(Icons.Default.Check, null, tint = LedCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        SectionCard("Cronómetro (avanza desde 00:00)") {
            val isTimerPaused by viewModel.timerPaused.collectAsState()
            val isStopwatchActive = activeAnim == "stopwatch"
            var swColor by remember { mutableIntStateOf(0x00FF00) }
            var swLabel by remember { mutableStateOf("") }
            var swLabelTop by remember { mutableStateOf(true) }
            val timerPalette = listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (protocolKind != LedProtocolKind.LOY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Color", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        timerPalette.forEach { col ->
                            val sel = swColor == col
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF000000L or col.toLong()))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                    .clickable { swColor = col }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = swLabel,
                            onValueChange = { swLabel = it.take(10) },
                            label = { Text("Texto (opcional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { swLabelTop = !swLabelTop }) {
                            Text(if (swLabelTop) "Arriba" else "Abajo", fontSize = 12.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.showStopwatch(colorRgb = swColor, labelText = swLabel, labelOnTop = swLabelTop) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isStopwatchActive) "Reiniciar" else "Iniciar")
                    }
                    if (isStopwatchActive) {
                        FilledTonalButton(
                            onClick = { viewModel.pauseOrResumeTimer() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isTimerPaused) "Reanudar" else "Pausar")
                        }
                        OutlinedButton(
                            onClick = { viewModel.stopTimer() }
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Detener", tint = LedPink, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        SectionCard("Cuenta atrás (retrocede a 00:00)") {
            val isTimerPaused by viewModel.timerPaused.collectAsState()
            val isCountdownActive = activeAnim == "timer"
            var cdColor by remember { mutableIntStateOf(0xFFFF00) }
            var cdLabel by remember { mutableStateOf("") }
            var cdLabelTop by remember { mutableStateOf(true) }
            val timerPalette = listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (protocolKind != LedProtocolKind.LOY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Color", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        timerPalette.forEach { col ->
                            val sel = cdColor == col
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF000000L or col.toLong()))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                    .clickable { cdColor = col }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = cdLabel,
                            onValueChange = { cdLabel = it.take(10) },
                            label = { Text("Texto (opcional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { cdLabelTop = !cdLabelTop }) {
                            Text(if (cdLabelTop) "Arriba" else "Abajo", fontSize = 12.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customTimerMinutes,
                        onValueChange = { v -> customTimerMinutes = v.filter { it.isDigit() }.take(3) },
                        label = { Text("Minutos") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val mins = customTimerMinutes.toIntOrNull()?.coerceIn(1, 180) ?: 1
                            customTimerMinutes = mins.toString()
                            viewModel.showTimer(mins, colorRgb = cdColor, labelText = cdLabel, labelOnTop = cdLabelTop)
                        }
                    ) {
                        Text("Iniciar")
                    }
                }
                if (isCountdownActive) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.pauseOrResumeTimer() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isTimerPaused) "Reanudar" else "Pausar")
                        }
                        OutlinedButton(
                            onClick = { viewModel.stopTimer() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Detener", tint = LedPink, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Detener")
                        }
                    }
                }
            }
        }

        SectionCard("Luz ambiental") {
            GradientColorPicker(
                selectedColor = ambientColor,
                onColorSelected = { ambientColor = it },
                allowBlack = false,
                defaultExpandedGradient = false
            )
            Button(
                onClick = { viewModel.showSolidColor(ambientColor) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Aplicar luz sólida")
            }
        }

        SectionCard("Marcador deportivo") {
            var teamAName by remember { mutableStateOf("LOC") }
            var teamBName by remember { mutableStateOf("VIS") }
            var teamAColor by remember { mutableIntStateOf(0xFF1744) }
            var teamBColor by remember { mutableIntStateOf(0x00E5FF) }
            val teamPalette = listOf(0xFF1744, 0x00E5FF, 0x76FF03, 0xFFEA00, 0xFF6D00, 0xD500F9, 0x2979FF, 0xFFFFFF)
            val sendScore = {
                viewModel.showScoreboard(
                    red = redScore,
                    blue = blueScore,
                    teamAName = teamAName,
                    teamBName = teamBName,
                    teamAColor = teamAColor,
                    teamBColor = teamBColor
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Equipo A
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = teamAName,
                        onValueChange = { teamAName = it.take(5) },
                        label = { Text("Equipo 1") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = {
                        redScore = (redScore - 1).coerceAtLeast(0)
                        sendScore()
                    }) { Text("−") }
                    Text(
                        "$redScore",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color(0xFF000000L or teamAColor.toLong()),
                        modifier = Modifier.width(28.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    FilledTonalButton(onClick = {
                        redScore++
                        sendScore()
                    }) { Text("+") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    teamPalette.forEach { col ->
                        val sel = teamAColor == col
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF000000L or col.toLong()))
                                .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                .clickable { teamAColor = col; sendScore() }
                        )
                    }
                }
                HorizontalDivider(color = LedSurfaceElevated)
                // Equipo B
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = teamBName,
                        onValueChange = { teamBName = it.take(5) },
                        label = { Text("Equipo 2") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = {
                        blueScore = (blueScore - 1).coerceAtLeast(0)
                        sendScore()
                    }) { Text("−") }
                    Text(
                        "$blueScore",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color(0xFF000000L or teamBColor.toLong()),
                        modifier = Modifier.width(28.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    FilledTonalButton(onClick = {
                        blueScore++
                        sendScore()
                    }) { Text("+") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    teamPalette.forEach { col ->
                        val sel = teamBColor == col
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF000000L or col.toLong()))
                                .border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color.DarkGray, CircleShape)
                                .clickable { teamBColor = col; sendScore() }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            redScore = 0
                            blueScore = 0
                            sendScore()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Reiniciar 0–0") }
                    Button(
                        onClick = sendScore,
                        modifier = Modifier.weight(1f)
                    ) { Text("Enviar") }
                }
            }
        }

        if (capabilities.supportsRhxWifiConfig) {
            var rhxSsid by remember { mutableStateOf("") }
            var rhxPwd by remember { mutableStateOf("") }
            SectionCard("Wi-Fi y Seguridad RHXPlus") {
                OutlinedTextField(
                    value = rhxSsid,
                    onValueChange = { if (it.length <= 24) rhxSsid = it },
                    label = { Text("Nuevo nombre Wi-Fi (SSID)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = { viewModel.changeRhxWifiSsid(rhxSsid) },
                    enabled = rhxSsid.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cambiar SSID")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                OutlinedTextField(
                    value = rhxPwd,
                    onValueChange = { if (it.length <= 16) rhxPwd = it },
                    label = { Text("Nueva contraseña Wi-Fi (6–16 caracteres)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = { viewModel.changeRhxWifiPassword(rhxPwd) },
                    enabled = rhxPwd.length in 6..16,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cambiar contraseña Wi-Fi")
                }
            }
        }

        if (capabilities.supportsRhythm) {
            SectionCard("Modo Ritmo / Ecualizador") {
                Text(
                    "Sincroniza barras musicales en tiempo real con el micrófono o patrón rítmico automático.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    rhythmLevels.forEach { lvl ->
                        val frac = ((lvl.coerceIn(0, 15) + 1) / 16f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height((36 * frac).dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (lvl > 10) LedPink else if (lvl > 5) LedCyan else Color(0xFF00E676))
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (0..3).forEach { s ->
                        val sel = rhythmStyle == s
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) MaterialTheme.colorScheme.primaryContainer else LedSurfaceElevated)
                                .border(
                                    1.dp,
                                    if (sel) LedCyan else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { rhythmStyle = s },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("E${s + 1}", fontSize = 12.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                Button(
                    onClick = {
                        if (isRhythmActive) {
                            viewModel.stopActiveLoop()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                viewModel.startRhythmVisualizer(rhythmStyle)
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (isRhythmActive) {
                        ButtonDefaults.buttonColors(containerColor = LedPink)
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text(if (isRhythmActive) "Detener ecualizador" else "Activar ritmo con micrófono")
                }
            }
        }

        // Only display Minigames when connected to compatible hardware (e.g. >=32x32 LOY backpack/panel)!
        if (capabilities.supportsHardwareGames) {
            SectionCard("Minijuegos (Mochila / Panel LOY)") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { viewModel.startGame(GameId.TETRIS) }, modifier = Modifier.weight(1f)) {
                        Text("Tetris")
                    }
                    Button(onClick = { viewModel.startGame(GameId.SNAKE) }, modifier = Modifier.weight(1f)) {
                        Text("Snake")
                    }
                }

                if (activeGame == GameId.TETRIS || activeGame == GameId.SNAKE) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(LedSurfaceElevated)
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${activeGame?.label} · Puntos: $score", fontWeight = FontWeight.Bold, color = LedCyan)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.sendGameOpt(GameOpt.START) }) { Text("Start") }
                            OutlinedButton(onClick = { viewModel.sendGameOpt(GameOpt.PAUSE) }) { Text("Pausa") }
                            OutlinedButton(onClick = { viewModel.sendGameOpt(GameOpt.EXIT) }) { Text("Salir") }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.sendGameOpt(GameOpt.UP) },
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, "Arriba", Modifier.size(32.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                                    FilledTonalIconButton(
                                        onClick = { viewModel.sendGameOpt(GameOpt.LEFT) },
                                        modifier = Modifier.size(52.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Izquierda", Modifier.size(32.dp))
                                    }
                                    FilledTonalIconButton(
                                        onClick = { viewModel.sendGameOpt(GameOpt.RIGHT) },
                                        modifier = Modifier.size(52.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Derecha", Modifier.size(32.dp))
                                    }
                                }
                                FilledTonalIconButton(
                                    onClick = { viewModel.sendGameOpt(GameOpt.DOWN) },
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, "Abajo", Modifier.size(32.dp))
                                }
                            }
                            if (activeGame == GameId.TETRIS) {
                                Button(
                                    onClick = { viewModel.sendGameOpt(GameOpt.DONE) },
                                    modifier = Modifier.height(64.dp)
                                ) {
                                    Text("Rotar /\nAcción", textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FirmwareBuilderScreen(viewModel: LedViewModel) {
    val firmwareItems by viewModel.firmwareItems.collectAsState()
    val firmwareLoading by viewModel.firmwareLoading.collectAsState()
    val firmwareError by viewModel.firmwareError.collectAsState()
    val otaState by viewModel.otaState.collectAsState()
    val connectedName by viewModel.connectedDeviceName.collectAsState()
    val connectedAddr by viewModel.connectedDeviceAddress.collectAsState()
    val ipixelInfo by viewModel.ipixelDeviceInfo.collectAsState()
    val memReadPreview by viewModel.memReadPreview.collectAsState()
    val memReadBusy by viewModel.memReadBusy.collectAsState()
    val memDumpProgress by viewModel.memDumpProgress.collectAsState()
    val context = LocalContext.current

    var customBleName by remember { mutableStateOf("Orfanik") }
    var includeMacSuffix by remember { mutableStateOf(false) }
    var bootBrightness by remember { mutableIntStateOf(15) }
    var customVersion by remember { mutableStateOf(true) }
    var enableBatteryMod by remember { mutableStateOf(true) }
    var enableMemTools by remember { mutableStateOf(true) }
    var enableButtonSlots by remember { mutableStateOf(true) }
    var bootLogoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var bootLogoLabel by remember { mutableStateOf<String?>(null) }
    var showAdvanced by remember { mutableStateOf(false) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                bootLogoBytes = bytes
                bootLogoLabel = uri.lastPathSegment ?: "logo.gif"
            }
        }
    }

    val ufwPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                viewModel.installLocalUfw(bytes, uri.lastPathSegment ?: "firmware.ufw")
            }
        }
    }

    LaunchedEffect(Unit) {
        if (firmwareItems.isEmpty()) {
            viewModel.refreshFirmwareStore()
        }
    }

    val customPkg = firmwareItems.firstOrNull { it.type == "custom" }
    val stockPkg = firmwareItems.firstOrNull { it.type == "stock" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard("Constructor de Firmware") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        connectedName ?: "Sin dispositivo conectado",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    val sub = ipixelInfo?.mcuVersionLabel?.let { "Versión actual: v$it" }
                        ?: if (connectedAddr != null) "Listo para personalizar y flashear" else "Conecta tu gorra en Inicio"
                    Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(
                    onClick = { viewModel.refreshFirmwareStore() },
                    enabled = !firmwareLoading
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar paquetes")
                }
            }

            if (otaState.phase != OtaPhase.IDLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${otaState.title}: ${otaState.statusText}",
                        fontSize = 12.sp,
                        color = if (otaState.phase == OtaPhase.ERROR) LedPink else LedCyan
                    )
                    if (otaState.isActive || otaState.phase == OtaPhase.DONE) {
                        LinearProgressIndicator(
                            progress = { otaState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (otaState.phase == OtaPhase.DONE || otaState.phase == OtaPhase.ERROR) {
                        OutlinedButton(onClick = { viewModel.resetOtaState() }) {
                            Text("Cerrar")
                        }
                    }
                }
            }

            if (firmwareError != null && firmwareItems.isEmpty()) {
                Text(firmwareError ?: "", fontSize = 12.sp, color = LedPink)
                FilledTonalButton(onClick = { viewModel.refreshFirmwareStore() }) {
                    Text("Reintentar")
                }
            }

            OutlinedTextField(
                value = customBleName,
                onValueChange = { if (it.length <= 20) customBleName = it },
                label = { Text("Nombre Bluetooth") },
                placeholder = { Text("Ej. Orfanik") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Incluir sufijo MAC en el nombre", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Desactivado = nombre exacto", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = includeMacSuffix, onCheckedChange = { includeMacSuffix = it })
            }

            Text("Brillo inicial al encender: $bootBrightness%", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Slider(
                value = bootBrightness.toFloat(),
                onValueChange = { bootBrightness = it.toInt().coerceIn(1, 100) },
                valueRange = 1f..100f,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Reportar versión custom (v20.26)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Desactivado = reporta v17.06", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = customVersion, onCheckedChange = { customVersion = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lectura de batería real (VBAT)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Habilita porcentaje y voltaje en la app (0x82F0)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = enableBatteryMod, onCheckedChange = { enableBatteryMod = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Backup y diagnóstico de memoria", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Habilita copia completa ZIP (0x80F0 / 0x81F0)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = enableMemTools, onCheckedChange = { enableMemTools = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Botón físico multi-ranura", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Pulsación corta recorre Slots 1..5 y Reloj", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = enableButtonSlots, onCheckedChange = { enableButtonSlots = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { logoPickerLauncher.launch("image/gif") },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(bootLogoLabel ?: "Logo GIF de fábrica (opcional)", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (bootLogoBytes != null) {
                    OutlinedButton(onClick = { bootLogoBytes = null; bootLogoLabel = null }) {
                        Text("Quitar", fontSize = 12.sp)
                    }
                }
            }

            Button(
                onClick = {
                    val pkg = customPkg ?: return@Button
                    viewModel.installCustomFirmware(
                        pkg,
                        com.openloy.led.ota.Ac635nUfwPatcher.FirmwareBuildConfig(
                            bleName = customBleName,
                            includeMacSuffix = includeMacSuffix,
                            bootBrightness = bootBrightness,
                            customVersion = customVersion,
                            enableBatteryMod = enableBatteryMod,
                            enableMemTools = enableMemTools,
                            enableButtonSlots = enableButtonSlots,
                            bootLogoGif = bootLogoBytes
                        )
                    )
                },
                enabled = customPkg != null && !otaState.isActive && connectedAddr != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Armar e instalar Firmware Custom")
            }

            if (stockPkg != null) {
                OutlinedButton(
                    onClick = { viewModel.installFirmwareFromStore(stockPkg) },
                    enabled = !otaState.isActive && connectedAddr != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Restaurar Firmware Stock (v${stockPkg.version})")
                }
            }
        }

    SectionCard("Copia de seguridad") {
        Text(
            "Guarda un respaldo completo del firmware y memoria de tu gorra en un archivo ZIP.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(
            onClick = { viewModel.runFullBackup() },
            enabled = !memReadBusy && !otaState.isActive && connectedAddr != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (memReadBusy) "Guardando copia…" else "Guardar copia de seguridad (.zip)")
        }
        memDumpProgress?.let { prog ->
            LinearProgressIndicator(
                progress = { prog.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    SectionCard("Opciones avanzadas") {
        OutlinedButton(
            onClick = { showAdvanced = !showAdvanced },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (showAdvanced) "Ocultar herramientas avanzadas" else "Mostrar herramientas avanzadas")
        }
        if (showAdvanced) {
            OutlinedButton(
                onClick = { ufwPickerLauncher.launch("*/*") },
                enabled = !otaState.isActive && connectedAddr != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Instalar archivo .ufw local")
            }
            OutlinedButton(
                onClick = { viewModel.readModStatus0x82F0() },
                enabled = !memReadBusy && !otaState.isActive && connectedAddr != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Comprobar estado del mod")
            }
            if (!memReadPreview.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(memReadPreview ?: "", fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
    }
    }
}

@Composable
private fun DevicePickerSheet(
    viewModel: LedViewModel,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    protocolKind: LedProtocolKind,
    onConnectedClose: () -> Unit
) {
    val isScanning by viewModel.isScanning.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val connectedName by viewModel.connectedDeviceName.collectAsState()
    val autoReconnect by viewModel.autoReconnect.collectAsState()
    val lastDeviceLabel by viewModel.lastDeviceLabel.collectAsState()
    val wifiPanels by viewModel.wifiPanels.collectAsState()
    val wifiScanning by viewModel.wifiScanning.collectAsState()
    val previewW by viewModel.drawWidth.collectAsState()
    val previewH by viewModel.drawHeight.collectAsState()
    var manualWifiIp by remember { mutableStateOf(com.openloy.led.protocol.RhxProtocol.DEFAULT_AP_IP) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Conectar pantalla LED", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        if (connectionState == ConnectionState.DISCONNECTED) {
            SectionCard("Perfil de vista previa") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isCap = previewH < 32
                    FilledTonalButton(
                        onClick = { viewModel.setPreviewFormFactor(32, 16) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isCap) LedCyan.copy(alpha = 0.25f) else LedSurfaceElevated
                        )
                    ) { Text("Gorra 32×16", fontSize = 12.sp) }
                    FilledTonalButton(
                        onClick = { viewModel.setPreviewFormFactor(64, 64) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (!isCap) LedCyan.copy(alpha = 0.25f) else LedSurfaceElevated
                        )
                    ) { Text("Mochila 64×64", fontSize = 12.sp) }
                }
            }
        }

        SectionCard("Mochila RHXPlus por Wi-Fi (TCP 25622)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualWifiIp,
                    onValueChange = { manualWifiIp = it },
                    label = { Text("IP de la mochila") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    viewModel.connectRhxWifi(manualWifiIp)
                    onConnectedClose()
                }) { Text("Conectar") }
            }
            FilledTonalButton(
                onClick = { viewModel.scanRhxWifi() },
                enabled = !wifiScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (wifiScanning) "Buscando en Wi-Fi…" else "Buscar en Wi-Fi")
            }
            wifiPanels.forEach { panel ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            viewModel.connectRhxWifi(panel.ip)
                            onConnectedClose()
                        },
                    colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(panel.label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text("TCP 25622", fontSize = 11.sp, color = LedCyan)
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-reconectar", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            lastDeviceLabel ?: "Se recordará el último dispositivo conectado",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(checked = autoReconnect, onCheckedChange = { viewModel.setAutoReconnect(it) })
                }
                if (lastDeviceLabel != null && connectionState == ConnectionState.DISCONNECTED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.tryAutoConnectIfNeeded() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reconectar último", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { viewModel.clearSavedDevice() }) {
                            Text("Olvidar", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (!hasPermissions) {
            Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                Text("Conceder permisos Bluetooth")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { if (isScanning) viewModel.stopScan() else viewModel.startScan() },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isScanning) "Detener búsqueda" else "Buscar pantallas")
                }
                if (connectionState != ConnectionState.DISCONNECTED) {
                    OutlinedButton(
                        onClick = { viewModel.disconnect() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedPink)
                    ) {
                        Text("Desconectar")
                    }
                }
            }
        }

        if (connectionState == ConnectionState.READY && connectedName != null) {
            Card(colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = LedGreen)
                    Column(Modifier.weight(1f)) {
                        Text(connectedName ?: "", fontWeight = FontWeight.SemiBold)
                        Text(protocolKind.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = onConnectedClose) { Text("Listo") }
                }
            }
        }

        if (devices.isEmpty()) {
            Text(
                text = if (isScanning) "Buscando dispositivos cercanos..." else "Pulsa «Buscar pantallas» con tu gorra, mochila o panel encendido.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.height(220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(devices, key = { it.address }) { dev ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                viewModel.connect(dev)
                                onConnectedClose()
                            },
                        colors = CardDefaults.cardColors(containerColor = LedSurfaceElevated)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(dev.name, fontWeight = FontWeight.SemiBold)
                                Text(dev.address, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${dev.rssi} dBm", fontSize = 12.sp, color = LedCyan, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LedSurface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            content()
        }
    }
}

@Composable
private fun AboutAndUpdateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { AppUpdater.installedVersion(context) }

    var checking by remember { mutableStateOf(false) }
    var latest by remember { mutableStateOf<AppRelease?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Orfanik", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "v$installed",
                    fontSize = 12.sp,
                    color = LedCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Controlador Bluetooth de código abierto para pantallas y gorras LED.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Actualizaciones", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Button(
                        onClick = {
                            checking = true
                            statusMsg = null
                            scope.launch {
                                val res = AppUpdater.checkLatest()
                                checking = false
                                res.onSuccess { rel ->
                                    latest = rel
                                    statusMsg = if (rel.isNewerThan(installed)) {
                                        "Nueva versión disponible: ${rel.tag}"
                                    } else {
                                        "Orfanik está al día (v$installed)."
                                    }
                                }.onFailure { err ->
                                    statusMsg = "No se pudo comprobar: ${err.message}"
                                }
                            }
                        },
                        enabled = !checking && downloadProgress == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (checking) "Comprobando..." else "Buscar actualizaciones")
                    }

                    statusMsg?.let { msg ->
                        Text(
                            msg,
                            fontSize = 12.sp,
                            color = if (latest?.isNewerThan(installed) == true) LedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val rel = latest
                    if (rel != null && rel.isNewerThan(installed) && rel.apkUrl != null) {
                        if (rel.notes.isNotBlank()) {
                            Text(rel.notes.take(280), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        downloadProgress?.let { p ->
                            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        }
                        FilledTonalButton(
                            onClick = {
                                if (!AppUpdater.canInstall(context)) {
                                    statusMsg = "Habilita la instalación desde esta fuente y vuelve a pulsar."
                                    context.startActivity(AppUpdater.installPermissionSettingsIntent(context))
                                    return@FilledTonalButton
                                }
                                downloadProgress = 0f
                                scope.launch {
                                    val dl = AppUpdater.downloadAndVerify(context, rel) { done, total ->
                                        if (total > 0) downloadProgress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    }
                                    downloadProgress = null
                                    dl.onSuccess { apk ->
                                        context.startActivity(AppUpdater.installApkIntent(context, apk))
                                    }.onFailure { err ->
                                        statusMsg = "Error en la descarga: ${err.message}"
                                    }
                                }
                            },
                            enabled = downloadProgress == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (downloadProgress != null) "Descargando..." else "Descargar e instalar ${rel.tag}")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Créditos", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "MiguelDLM",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Museo Virtual Nacional",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MiguelDLM/orfanik"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Repositorio en GitHub", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}
