package io.github.ald3b4r4n.argos.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ald3b4r4n.argos.core.CaptureSourceType
import io.github.ald3b4r4n.argos.core.Formatters
import io.github.ald3b4r4n.argos.core.HardwareEncoder
import io.github.ald3b4r4n.argos.core.QualityPreset
import io.github.ald3b4r4n.argos.core.RecordingItem
import io.github.ald3b4r4n.argos.core.RecordingState
import io.github.ald3b4r4n.argos.core.ResolutionPreset
import io.github.ald3b4r4n.argos.core.VideoContainer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO
import javax.swing.JFileChooser

// Paleta Studio Argos — moderna, jovial e profissional
internal val BgDark = Color(0xFF0A0E1A)
internal val NavBg = Color(0xFF0E1426)
internal val SurfaceCard = Color(0xFF141C31)
internal val SurfaceElevated = Color(0xFF1B2540)
internal val BorderSubtle = Color(0xFF253254)
internal val CyanAccent = Color(0xFF00D4FF)
internal val VioletAccent = Color(0xFF8B5CF6)
internal val CoralRec = Color(0xFFFF3B5C)
internal val AmberWarn = Color(0xFFFBBF24)
internal val EmeraldOk = Color(0xFF10B981)
internal val TextPrimary = Color(0xFFF1F5FB)
internal val TextMuted = Color(0xFF94A3C4)

private val ArgosDarkScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = Color(0xFF031521),
    secondary = VioletAccent,
    onSecondary = Color.White,
    background = BgDark,
    surface = SurfaceCard,
    surfaceVariant = SurfaceElevated,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextMuted,
    error = CoralRec,
)

private enum class DesktopTab(val label: String, val icon: ImageVector) {
    STUDIO("Estúdio", Icons.Filled.Videocam),
    LIBRARY("Gravações", Icons.Filled.VideoLibrary),
    SETTINGS("Ajustes", Icons.Filled.Settings),
    ABOUT("Sobre", Icons.Filled.Info),
}

internal fun appLogo(): BitmapPainter? = runCatching {
    Thread.currentThread().contextClassLoader.getResourceAsStream("argos.png")
        ?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
}.getOrNull()

@Composable
internal fun ArgosDesktopApp(
    recorder: DesktopRecorder,
    updater: DesktopUpdater,
    onMinimizeToTray: () -> Unit,
    onUpdateAndExit: (DesktopRelease) -> Unit,
) {
    var activeTab by remember { mutableStateOf(DesktopTab.STUDIO) }
    val snackbar = remember { SnackbarHostState() }
    val notice by recorder.lastNotice.collectAsState()
    val updateState by updater.state.collectAsState()
    val stats by recorder.stats.collectAsState()

    LaunchedEffect(notice) {
        val msg = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        recorder.clearNotice()
    }

    MaterialTheme(colorScheme = ArgosDarkScheme) {
        Surface(Modifier.fillMaxSize(), color = BgDark) {
            Box(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize()) {
                    NavigationSidebar(
                        activeTab = activeTab,
                        hasUpdate = updateState is DesktopUpdateState.Available,
                        isRecording = stats.state == RecordingState.RECORDING || stats.state == RecordingState.PAUSED,
                        onSelect = { activeTab = it },
                    )
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        UpdateBanner(
                            updater = updater,
                            onUpdate = onUpdateAndExit,
                            onDetails = { activeTab = DesktopTab.ABOUT },
                        )
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (activeTab) {
                                DesktopTab.STUDIO -> StudioScreen(recorder, onMinimizeToTray)
                                DesktopTab.LIBRARY -> LibraryScreen(recorder)
                                DesktopTab.SETTINGS -> SettingsScreen(recorder)
                                DesktopTab.ABOUT -> AboutScreenDesktop(
                                    updater = updater,
                                    onUpdate = onUpdateAndExit,
                                    onBack = { activeTab = DesktopTab.STUDIO },
                                )
                            }
                        }
                    }
                }
                SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp))
            }
        }
    }
}

@Composable
private fun NavigationSidebar(
    activeTab: DesktopTab,
    hasUpdate: Boolean,
    isRecording: Boolean,
    onSelect: (DesktopTab) -> Unit,
) {
    Column(
        modifier = Modifier.width(88.dp).fillMaxHeight().background(NavBg).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val logo = remember { appLogo() }
        if (logo != null) {
            Image(logo, "Argos", Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
        } else {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(CyanAccent, VioletAccent))),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Videocam, null, tint = Color.White) }
        }
        Spacer(Modifier.height(6.dp))
        Text("Argos", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(22.dp))

        DesktopTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val bg by animateColorAsState(if (selected) CyanAccent.copy(alpha = 0.16f) else Color.Transparent)
            val tint by animateColorAsState(if (selected) CyanAccent else TextMuted)
            Box(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .size(width = 68.dp, height = 58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .clickable { onSelect(tab) },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Icon(tab.icon, tab.label, tint = tint, modifier = Modifier.size(22.dp))
                        if (tab == DesktopTab.ABOUT && hasUpdate) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(AmberWarn).align(Alignment.TopEnd))
                        }
                        if (tab == DesktopTab.STUDIO && isRecording) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(CoralRec).align(Alignment.TopEnd))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(tab.label, fontSize = 11.sp, color = tint, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Text("v${BuildInfo.VERSION}", fontSize = 10.sp, color = TextMuted.copy(alpha = 0.7f))
    }
}

// ============================================================================
// Tela 1: Estúdio (Preview ao vivo + Fonte + Mixer de Áudio + Controles REC)
// ============================================================================

@Composable
private fun StudioScreen(recorder: DesktopRecorder, onMinimizeToTray: () -> Unit) {
    val prefs by recorder.prefs.collectAsState()
    val cfg = prefs.recording
    val stats by recorder.stats.collectAsState()
    val preview by recorder.previewFrame.collectAsState()
    val sourceType by recorder.sourceType.collectAsState()
    val monitors by recorder.monitors.collectAsState()
    val windows by recorder.windows.collectAsState()
    val selectedMon by recorder.selectedMonitorIndex.collectAsState()
    val selectedHwnd by recorder.selectedWindowHwnd.collectAsState()
    val selectedRegion by recorder.selectedRegion.collectAsState()
    val audioLevels by recorder.audioLevels.collectAsState()
    val audioOutputs by recorder.audioOutputs.collectAsState()
    val audioInputs by recorder.audioInputs.collectAsState()
    val availEnc by recorder.availableEncoders.collectAsState()

    val isRec = stats.state == RecordingState.RECORDING
    val isPaused = stats.state == RecordingState.PAUSED
    val isCountdown = stats.state == RecordingState.COUNTDOWN
    val isFinalizing = stats.state == RecordingState.FINALIZING
    val locked = isRec || isPaused || isCountdown || isFinalizing

    val resolvedHw = remember(cfg.encoder, availEnc) { recorder.resolveEncoder(cfg.encoder) }
    val (srcW, srcH) = recorder.activeSourceDimensions()
    val (outW, outH) = cfg.resolution.resolveDimensions(srcW, srcH)
    val estPerMin = Formatters.bytes(cfg.estimatedBytesPerMinute(srcW, srcH))

    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Barra superior do Estúdio
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Estúdio de Captura", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "${outW}×${outH} · ${cfg.fps} FPS · ${cfg.container.label} (${cfg.videoCodec.shortLabel}) · ~$estPerMin/min",
                    fontSize = 12.sp, color = TextMuted,
                )
            }
            StatusChip(
                icon = Icons.Filled.Memory,
                text = resolvedHw.shortLabel,
                accent = if (resolvedHw.isGpu) EmeraldOk else AmberWarn,
            )
            OutlinedButton(
                onClick = { recorder.captureScreenshot() },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle),
            ) {
                Icon(Icons.Filled.CameraAlt, null, Modifier.size(16.dp), tint = CyanAccent)
                Spacer(Modifier.width(6.dp))
                Text("Print (F11)", fontSize = 12.sp, color = TextPrimary)
            }
        }

        // Canvas de Preview ao vivo
        val pulse = rememberInfiniteTransition()
        val pulseAlpha by pulse.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        )
        val borderColor = when {
            isRec -> CoralRec.copy(alpha = pulseAlpha)
            isPaused -> AmberWarn
            isCountdown -> CyanAccent
            else -> BorderSubtle
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF060913))
                .border(if (isRec || isPaused) 2.dp else 1.dp, borderColor, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = preview
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Prévia da captura",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.DesktopWindows, null, tint = TextMuted, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Carregando prévia da tela…", color = TextMuted, fontSize = 13.sp)
                }
            }

            // Badge superior esquerdo: status ao vivo / REC
            Row(
                Modifier.align(Alignment.TopStart).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    isRec || isPaused -> {
                        Row(
                            Modifier.clip(CircleShape)
                                .background(Color(0xCC0A0E1A))
                                .border(1.dp, if (isRec) CoralRec else AmberWarn, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(9.dp).clip(CircleShape)
                                    .background(if (isRec) CoralRec.copy(alpha = pulseAlpha) else AmberWarn),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${if (isPaused) "PAUSADO" else "REC"}  ${Formatters.timerFull(stats.elapsedMs)}",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "${String.format(Locale.US, "%.0f", stats.currentFps)} fps · ${Formatters.bytes(stats.fileSizeBytes)}",
                                fontSize = 12.sp,
                                color = TextMuted,
                            )
                        }
                    }
                    isFinalizing -> {
                        Surface(shape = CircleShape, color = Color(0xCC0A0E1A)) {
                            Text("Finalizando vídeo…", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), color = CyanAccent, fontSize = 12.sp)
                        }
                    }
                    else -> {
                        Surface(shape = CircleShape, color = Color(0xB80A0E1A)) {
                            Text(
                                "PRÉVIA AO VIVO · ${sourceType.label.uppercase()}",
                                Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                color = CyanAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Contagem regressiva em destaque no centro
            if (isCountdown) {
                Box(
                    Modifier.size(110.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(CyanAccent.copy(alpha = 0.9f), VioletAccent.copy(alpha = 0.85f)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${stats.countdownRemainingSec}", fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }

            // Erro de gravação (se houver)
            if (stats.state == RecordingState.ERROR && !stats.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xE6280E16),
                    border = BorderStroke(1.dp, CoralRec),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                ) {
                    Text(stats.errorMessage!!, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = Color(0xFFFFB4C0), fontSize = 12.sp)
                }
            }
        }

        // Dock inferior em 3 cards modernos: Fonte | Mixer de Áudio | Saída e Controles REC
        Row(Modifier.fillMaxWidth().height(232.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Card 1: Fonte de Captura (Monitor / Janela / Região)
            StudioDockCard("Fonte de Captura", Modifier.weight(1.05f).fillMaxHeight()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple(CaptureSourceType.MONITOR, "Monitor", Icons.Filled.DesktopWindows),
                        Triple(CaptureSourceType.WINDOW, "Janela", Icons.Filled.WebAsset),
                        Triple(CaptureSourceType.REGION, "Região", Icons.Filled.Crop),
                    ).forEach { (type, label, icon) ->
                        val sel = sourceType == type
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = if (sel) CyanAccent.copy(alpha = 0.18f) else SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) CyanAccent else BorderSubtle),
                            modifier = Modifier.weight(1f).clickable(enabled = !locked) { recorder.setSourceType(type) },
                        ) {
                            Row(
                                Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(icon, null, tint = if (sel) CyanAccent else TextMuted, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) CyanAccent else TextPrimary)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                when (sourceType) {
                    CaptureSourceType.MONITOR -> {
                        val curMon = monitors.getOrNull(selectedMon)
                        CompactDropdown(
                            label = curMon?.label ?: "Monitor principal",
                            items = monitors.mapIndexed { idx, m -> idx to m.label },
                            enabled = !locked,
                            onSelect = { recorder.selectMonitor(it) },
                            onRefresh = { recorder.refreshDevices() },
                        )
                    }
                    CaptureSourceType.WINDOW -> {
                        val curWin = windows.firstOrNull { it.hwnd == selectedHwnd }
                        CompactDropdown(
                            label = curWin?.label ?: "Selecione uma janela…",
                            items = windows.map { it.hwnd to it.label },
                            enabled = !locked,
                            onSelect = { recorder.selectWindow(it) },
                            onRefresh = { recorder.refreshWindows() },
                        )
                    }
                    CaptureSourceType.REGION -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    RegionSelectorOverlay.pickRegion { picked ->
                                        if (picked != null) recorder.selectRegion(picked)
                                    }
                                },
                                enabled = !locked,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VioletAccent, contentColor = Color.White),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Crop, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Selecionar área na tela", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Área: X=${selectedRegion.x}, Y=${selectedRegion.y} · ${selectedRegion.width} × ${selectedRegion.height} px",
                            fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = CyanAccent,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Capturar ponteiro do mouse", fontSize = 12.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                    Switch(
                        checked = cfg.captureCursor,
                        enabled = !locked,
                        onCheckedChange = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(captureCursor = v)) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = CyanAccent),
                    )
                }
            }

            // Card 2: Mixer de Áudio ao vivo (WASAPI Loopback + Microfone + Barras VU)
            StudioDockCard("Mixer de Áudio (WASAPI)", Modifier.weight(1.05f).fillMaxHeight()) {
                AudioChannelRow(
                    title = "Áudio do Sistema",
                    enabled = cfg.captureSystemAudio,
                    volume = cfg.systemAudioVolume,
                    level = audioLevels.system,
                    iconOn = Icons.Filled.VolumeUp,
                    iconOff = Icons.Filled.VolumeOff,
                    devices = audioOutputs,
                    selectedId = prefs.systemAudioDeviceId,
                    lockToggle = locked,
                    onToggle = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(captureSystemAudio = v)) } },
                    onVolume = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(systemAudioVolume = v)) } },
                    onSelectDevice = { id -> recorder.updatePrefs { it.copy(systemAudioDeviceId = id) } },
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                AudioChannelRow(
                    title = "Microfone",
                    enabled = cfg.captureMicrophone,
                    volume = cfg.microphoneVolume,
                    level = audioLevels.mic,
                    iconOn = Icons.Filled.Mic,
                    iconOff = Icons.Filled.MicOff,
                    devices = audioInputs,
                    selectedId = prefs.microphoneDeviceId,
                    lockToggle = locked,
                    onToggle = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(captureMicrophone = v)) } },
                    onVolume = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(microphoneVolume = v)) } },
                    onSelectDevice = { id -> recorder.updatePrefs { it.copy(microphoneDeviceId = id) } },
                )
            }

            // Card 3: Formato, FPS e Botão Principal de Gravação
            StudioDockCard("Saída & Gravação", Modifier.weight(0.95f).fillMaxHeight()) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    VideoContainer.entries.forEach { c ->
                        val sel = cfg.container == c
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) CyanAccent.copy(alpha = 0.2f) else SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) CyanAccent else BorderSubtle),
                            modifier = Modifier.weight(1f).clickable(enabled = !locked) {
                                recorder.updatePrefs { it.copy(recording = it.recording.copy(container = c).sanitized()) }
                            },
                        ) {
                            Box(Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                Text(c.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) CyanAccent else TextPrimary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(30, 60).forEach { fps ->
                        val sel = cfg.fps == fps
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) VioletAccent.copy(alpha = 0.25f) else SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) VioletAccent else BorderSubtle),
                            modifier = Modifier.weight(1f).clickable(enabled = !locked) {
                                recorder.updatePrefs { it.copy(recording = it.recording.copy(fps = fps)) }
                            },
                        ) {
                            Box(Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                Text("$fps FPS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color(0xFFD5C4FF) else TextPrimary)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.weight(1.3f).clickable(enabled = !locked) {
                            val all = QualityPreset.entries
                            val next = all[(all.indexOf(cfg.quality) + 1) % all.size]
                            recorder.updatePrefs { it.copy(recording = it.recording.copy(quality = next)) }
                        },
                    ) {
                        Box(Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(cfg.quality.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                // Botões principais: Gravar / Parar (F9) e Pausar / Retomar (F10)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { recorder.toggleRecording(onMinimizeToTray) },
                        enabled = !isFinalizing,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRec || isPaused) CoralRec else CyanAccent,
                            contentColor = if (isRec || isPaused) Color.White else Color(0xFF031521),
                        ),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(
                            if (isRec || isPaused) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                            null,
                            Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                isCountdown -> "Cancelar"
                                isRec || isPaused -> "Parar (F9)"
                                isFinalizing -> "Salvando…"
                                else -> "Gravar (F9)"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                    if (isRec || isPaused) {
                        OutlinedButton(
                            onClick = { recorder.togglePause() },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (isPaused) EmeraldOk else AmberWarn),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(
                                if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                if (isPaused) "Retomar" else "Pausar",
                                tint = if (isPaused) EmeraldOk else AmberWarn,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioDockCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextMuted)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun StatusChip(icon: ImageVector, text: String, accent: Color) {
    Row(
        Modifier.clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent)
    }
}

@Composable
private fun <T> CompactDropdown(
    label: String,
    items: List<Pair<T, String>>,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    onRefresh: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f)) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { open = true },
            ) {
                Text(
                    label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(SurfaceElevated)) {
                items.forEach { (key, text) ->
                    DropdownMenuItem(
                        text = { Text(text, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = { open = false; onSelect(key) },
                    )
                }
            }
        }
        IconButton(onClick = onRefresh, enabled = enabled, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Refresh, "Atualizar lista", tint = TextMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AudioChannelRow(
    title: String,
    enabled: Boolean,
    volume: Float,
    level: Float,
    iconOn: ImageVector,
    iconOff: ImageVector,
    devices: List<AudioDeviceInfo>,
    selectedId: String,
    lockToggle: Boolean,
    onToggle: (Boolean) -> Unit,
    onVolume: (Float) -> Unit,
    onSelectDevice: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val selectedName = devices.firstOrNull { it.id == selectedId }?.name
        ?: devices.firstOrNull { it.isDefault }?.name
        ?: "Padrão do Windows"

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { if (!lockToggle) onToggle(!enabled) },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    if (enabled) iconOn else iconOff,
                    title,
                    tint = if (enabled) CyanAccent else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f).clickable(enabled = !lockToggle) { menuOpen = true }) {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) TextPrimary else TextMuted)
                Text(selectedName, fontSize = 10.sp, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(SurfaceElevated)) {
                    DropdownMenuItem(
                        text = { Text("Padrão do Windows", fontSize = 12.sp, color = TextPrimary) },
                        onClick = { menuOpen = false; onSelectDevice("default") },
                    )
                    devices.forEach { d ->
                        DropdownMenuItem(
                            text = { Text(d.name, fontSize = 12.sp, color = TextPrimary) },
                            onClick = { menuOpen = false; onSelectDevice(d.id) },
                        )
                    }
                }
            }
            Text("${(volume * 100).toInt()}%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TextMuted)
        }

        // Medidor VU em tempo real (segmentado estilo estúdio)
        VuMeterBar(level = if (enabled) level else 0f, modifier = Modifier.fillMaxWidth().height(7.dp).padding(vertical = 1.dp))

        Slider(
            value = volume,
            onValueChange = onVolume,
            valueRange = 0f..1.5f,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = CyanAccent,
                activeTrackColor = CyanAccent,
                inactiveTrackColor = BorderSubtle,
            ),
            modifier = Modifier.height(22.dp),
        )
    }
}

@Composable
private fun VuMeterBar(level: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val segments = 24
        val gap = 2.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val lit = (level.coerceIn(0f, 1f) * segments).toInt()
        for (i in 0 until segments) {
            val active = i < lit
            val color = when {
                !active -> Color(0xFF1D2742)
                i >= segments - 4 -> CoralRec
                i >= segments - 9 -> AmberWarn
                else -> EmeraldOk
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }
}

// ============================================================================
// Tela 2: Biblioteca de Gravações
// ============================================================================

@Composable
private fun LibraryScreen(recorder: DesktopRecorder) {
    val recordings by recorder.recordings.collectAsState()
    val prefs by recorder.prefs.collectAsState()
    var pendingDelete by remember { mutableStateOf<RecordingItem?>(null) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")) }

    LaunchedEffect(Unit) { recorder.refreshRecordings() }

    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Biblioteca de Gravações", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(prefs.recording.outputDirectory, fontSize = 12.sp, color = TextMuted)
            }
            OutlinedButton(onClick = { recorder.refreshRecordings() }, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Atualizar")
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { recorder.openOutputFolder() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color(0xFF041421)),
            ) {
                Icon(Icons.Filled.FolderOpen, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Abrir pasta", fontWeight = FontWeight.SemiBold)
            }
        }

        if (recordings.isEmpty()) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(SurfaceCard).border(1.dp, BorderSubtle, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.VideoLibrary, null, tint = TextMuted, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Nenhuma gravação encontrada ainda", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("Clique em Gravar (F9) no Estúdio para criar seu primeiro vídeo.", fontSize = 13.sp, color = TextMuted)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(recordings, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SurfaceCard)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                            .clickable { recorder.openRecording(item) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val badgeColor = when (item.extension) {
                            "MP4" -> CyanAccent
                            "MKV" -> VioletAccent
                            "WEBM" -> EmeraldOk
                            "MOV" -> AmberWarn
                            else -> Color(0xFF60A5FA)
                        }
                        Box(
                            Modifier.size(width = 58.dp, height = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .border(1.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(item.extension, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = badgeColor)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.fileName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${Formatters.bytes(item.sizeBytes)} · ${dateFmt.format(Date(item.createdAtMs))}",
                                fontSize = 12.sp, color = TextMuted,
                            )
                        }
                        IconButton(onClick = { recorder.openRecording(item) }) {
                            Icon(Icons.Filled.PlayArrow, "Reproduzir", tint = CyanAccent)
                        }
                        IconButton(onClick = { recorder.revealInExplorer(item) }) {
                            Icon(Icons.Filled.FolderOpen, "Mostrar na pasta", tint = TextMuted)
                        }
                        IconButton(onClick = { pendingDelete = item }) {
                            Icon(Icons.Filled.Delete, "Excluir", tint = CoralRec)
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Excluir gravação?") },
            text = { Text("Deseja apagar permanentemente \"${item.fileName}\"?") },
            confirmButton = {
                Button(
                    onClick = { recorder.deleteRecording(item); pendingDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRec, contentColor = Color.White),
                ) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
        )
    }
}

// ============================================================================
// Tela 3: Configurações Avançadas
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(recorder: DesktopRecorder) {
    val prefs by recorder.prefs.collectAsState()
    val cfg = prefs.recording
    val availEnc by recorder.availableEncoders.collectAsState()
    val locked = recorder.isRecordingOrActive

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Configurações de Gravação", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)

        // Pasta de destino
        SettingsCard("Pasta de Saída") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = cfg.outputDirectory,
                    onValueChange = { v -> recorder.updatePrefs { it.copy(recording = it.recording.copy(outputDirectory = v)) } },
                    singleLine = true,
                    enabled = !locked,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = !locked,
                    onClick = {
                        val chooser = JFileChooser(File(cfg.outputDirectory)).apply {
                            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            dialogTitle = "Escolher pasta de gravações do Argos"
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            recorder.updatePrefs { it.copy(recording = it.recording.copy(outputDirectory = chooser.selectedFile.absolutePath)) }
                            recorder.refreshRecordings()
                        }
                    },
                ) { Text("Alterar pasta") }
            }
        }

        // Vídeo: Formato, Codec, Resolução, Qualidade, Encoder GPU
        SettingsCard("Vídeo e Codificação") {
            Text("Contêiner de saída", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoContainer.entries.forEach { c ->
                    ArgosChip(c.label, cfg.container == c, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(container = c).sanitized()) }
                    }
                }
            }
            Text(cfg.container.subtitle, fontSize = 12.sp, color = TextMuted, modifier = Modifier.padding(top = 4.dp))

            Spacer(Modifier.height(14.dp))
            Text("Codec de vídeo", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cfg.container.supportedVideoCodecs(isAndroid = false).forEach { vc ->
                    ArgosChip(vc.label, cfg.videoCodec == vc, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(videoCodec = vc).sanitized()) }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Codec de áudio", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cfg.container.supportedAudioCodecs().forEach { ac ->
                    ArgosChip(ac.label, cfg.audioCodec == ac, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(audioCodec = ac).sanitized()) }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Resolução de saída", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ResolutionPreset.entries.filter { it != ResolutionPreset.SD_480P }.forEach { res ->
                    ArgosChip(res.label, cfg.resolution == res, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(resolution = res)) }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Qualidade", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QualityPreset.entries.forEach { q ->
                    ArgosChip(q.label, cfg.quality == q, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(quality = q)) }
                    }
                }
            }
            Text(cfg.quality.description, fontSize = 12.sp, color = TextMuted, modifier = Modifier.padding(top = 4.dp))

            Spacer(Modifier.height(14.dp))
            Text("Aceleração de Hardware (Encoder)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(HardwareEncoder.AUTO) + availEnc
                options.distinct().forEach { enc ->
                    ArgosChip(enc.label, cfg.encoder == enc, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(encoder = enc)) }
                    }
                }
            }
        }

        // Comportamento e Atalhos
        SettingsCard("Comportamento & Atalhos Globais") {
            Text("Contagem regressiva antes de gravar", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextMuted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 5).forEach { sec ->
                    ArgosChip(if (sec == 0) "Sem contagem" else "${sec}s", cfg.countdownSeconds == sec, !locked) {
                        recorder.updatePrefs { it.copy(recording = it.recording.copy(countdownSeconds = sec)) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Minimizar para a bandeja ao iniciar gravação", fontSize = 13.sp, color = TextPrimary)
                    Text("Evita que a janela do Argos apareça no vídeo gravado.", fontSize = 11.sp, color = TextMuted)
                }
                Switch(
                    checked = prefs.minimizeToTrayOnRecord,
                    onCheckedChange = { v -> recorder.updatePrefs { it.copy(minimizeToTrayOnRecord = v) } },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceElevated).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.Keyboard, null, tint = CyanAccent)
                Text("Atalhos globais:  F9 Iniciar/Parar   •   F10 Pausar/Retomar   •   F11 Capturar Screenshot PNG", fontSize = 12.sp, color = TextPrimary)
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
            .padding(18.dp),
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ArgosChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(text, fontSize = 12.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = CyanAccent.copy(alpha = 0.2f),
            selectedLabelColor = CyanAccent,
            containerColor = SurfaceElevated,
            labelColor = TextPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = BorderSubtle,
            selectedBorderColor = CyanAccent,
        ),
    )
}
