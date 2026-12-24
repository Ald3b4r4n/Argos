package io.github.ald3b4r4n.argos.android.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ald3b4r4n.argos.android.MainActivity
import io.github.ald3b4r4n.argos.android.R
import io.github.ald3b4r4n.argos.android.UpdateUiState
import io.github.ald3b4r4n.argos.android.argos
import io.github.ald3b4r4n.argos.android.capture.RecordingController
import io.github.ald3b4r4n.argos.android.capture.ScreenRecordService
import io.github.ald3b4r4n.argos.core.Formatters
import io.github.ald3b4r4n.argos.core.NormalizedCropRect
import io.github.ald3b4r4n.argos.core.QualityPreset
import io.github.ald3b4r4n.argos.core.RecordingItem
import io.github.ald3b4r4n.argos.core.RecordingState
import io.github.ald3b4r4n.argos.core.ResolutionPreset
import io.github.ald3b4r4n.argos.core.VideoContainer
import kotlinx.coroutines.launch
import kotlin.math.hypot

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

private val ArgosColorScheme = darkColorScheme(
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

@Composable
fun ArgosAndroidApp(
    activity: MainActivity,
    onRequestStartRecording: () -> Unit,
    onRequestOverlayPicker: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val notice by RecordingController.notice.collectAsState()
    val updateState by activity.argos.update.collectAsState()

    LaunchedEffect(notice) {
        val msg = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        RecordingController.postNotice(null)
    }

    MaterialTheme(colorScheme = ArgosColorScheme) {
        if (selectedTab == 2) {
            Surface(Modifier.fillMaxSize(), color = BgDark) {
                AboutScreen(activity = activity, onBack = { selectedTab = 0 })
            }
            return@MaterialTheme
        }

        Scaffold(
            containerColor = BgDark,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(containerColor = NavBg, tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Filled.Videocam, null) },
                        label = { Text("Gravar") },
                        colors = navColors(),
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Filled.VideoLibrary, null) },
                        label = { Text("Gravações") },
                        colors = navColors(),
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = {
                            Box {
                                Icon(Icons.Filled.Info, null)
                                if (updateState is UpdateUiState.Available) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(AmberWarn).align(Alignment.TopEnd))
                                }
                            }
                        },
                        label = { Text("Sobre") },
                        colors = navColors(),
                    )
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) {
                if (updateState is UpdateUiState.Available) {
                    val v = (updateState as UpdateUiState.Available).release.version
                    Row(
                        Modifier.fillMaxWidth()
                            .background(CyanAccent.copy(alpha = 0.14f))
                            .clickable { selectedTab = 2 }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.SystemUpdate, null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Argos $v disponível! Toque para atualizar.", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
                when (selectedTab) {
                    0 -> RecordStudioTab(
                        onStartRecording = onRequestStartRecording,
                        onOpenOverlayPicker = onRequestOverlayPicker,
                    )
                    1 -> RecordingsLibraryTab()
                }
            }
        }
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = CyanAccent,
    selectedTextColor = CyanAccent,
    unselectedIconColor = TextMuted,
    unselectedTextColor = TextMuted,
    indicatorColor = CyanAccent.copy(alpha = 0.15f),
)

// ============================================================================
// Aba 1: Gravar (Estúdio Mobile + Seletor de Área/Região + Formato/Qualidade)
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordStudioTab(
    onStartRecording: () -> Unit,
    onOpenOverlayPicker: () -> Unit,
) {
    val context = LocalContext.current
    val cfg by RecordingController.config.collectAsState()
    val crop by RecordingController.cropRect.collectAsState()
    val stats by RecordingController.stats.collectAsState()
    var showRegionModal by remember { mutableStateOf(false) }

    val dm = context.resources.displayMetrics
    val screenW = dm.widthPixels
    val screenH = dm.heightPixels
    val regionPx = remember(crop, screenW, screenH) { crop.toPixelRegion(screenW, screenH) }

    val isRec = stats.state == RecordingState.RECORDING
    val isPaused = stats.state == RecordingState.PAUSED
    val isCountdown = stats.state == RecordingState.COUNTDOWN
    val isFinalizing = stats.state == RecordingState.FINALIZING
    val locked = isRec || isPaused || isCountdown || isFinalizing

    val pulse = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha",
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cabeçalho com logo
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.argos_logo), "Argos", Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Argos", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                Text("Captura de tela em alta qualidade", fontSize = 12.sp, color = TextMuted)
            }
            Surface(
                shape = CircleShape,
                color = if (crop.isFullScreen) SurfaceElevated else VioletAccent.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, if (crop.isFullScreen) BorderSubtle else VioletAccent),
            ) {
                Text(
                    if (crop.isFullScreen) "Tela inteira" else "Área recortada",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (crop.isFullScreen) TextMuted else Color(0xFFD9C7FF),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        // Hero Card: Estado da gravação + Botão Principal
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        if (isRec || isPaused) listOf(Color(0xFF2B1020), Color(0xFF171329))
                        else listOf(Color(0xFF0E294D), Color(0xFF1A1E45)),
                    ),
                )
                .border(
                    width = if (isRec) 2.dp else 1.dp,
                    color = if (isRec) CoralRec.copy(alpha = pulseAlpha) else CyanAccent.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(26.dp),
                )
                .padding(20.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when {
                    isCountdown -> {
                        Text("${stats.countdownRemainingSec}", fontSize = 54.sp, fontWeight = FontWeight.ExtraBold, color = CyanAccent)
                        Text("Preparando captura…", fontSize = 14.sp, color = TextMuted)
                    }
                    isRec || isPaused -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(if (isRec) CoralRec.copy(alpha = pulseAlpha) else AmberWarn))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isPaused) "GRAVAÇÃO PAUSADA" else "GRAVANDO",
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isRec) CoralRec else AmberWarn,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            Formatters.timerFull(stats.elapsedMs),
                            fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, color = Color.White,
                        )
                        Text(
                            "${stats.activeEncoderLabel} · ${Formatters.bytes(stats.fileSizeBytes)}",
                            fontSize = 12.sp, color = TextMuted,
                        )
                    }
                    isFinalizing -> {
                        Text("Salvando vídeo na Galeria…", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
                    }
                    else -> {
                        val (outW, outH) = cfg.resolution.resolveDimensions(
                            if (crop.isFullScreen) screenW else regionPx.width,
                            if (crop.isFullScreen) screenH else regionPx.height,
                        )
                        Text(
                            "${cfg.container.label} · ${cfg.videoCodec.shortLabel} · ${cfg.fps} FPS",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CyanAccent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${outW}×${outH} px · ${cfg.quality.label} · ~${Formatters.bytes(cfg.estimatedBytesPerMinute(outW, outH))}/min",
                            fontSize = 12.sp, color = TextMuted,
                        )
                    }
                }

                if (stats.state == RecordingState.ERROR && !stats.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(stats.errorMessage!!, color = Color(0xFFFFA8B8), fontSize = 12.sp)
                }

                Spacer(Modifier.height(16.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (isRec || isPaused || isCountdown) ScreenRecordService.stop(context)
                            else onStartRecording()
                        },
                        enabled = !isFinalizing,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRec || isPaused) CoralRec else CyanAccent,
                            contentColor = if (isRec || isPaused) Color.White else Color(0xFF031521),
                        ),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) {
                        Icon(if (isRec || isPaused) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                isCountdown -> "Cancelar"
                                isRec || isPaused -> "Parar gravação"
                                isFinalizing -> "Salvando…"
                                else -> "Iniciar gravação"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }

                    if (isRec || isPaused) {
                        OutlinedButton(
                            onClick = {
                                if (isPaused) ScreenRecordService.resume(context) else ScreenRecordService.pause(context)
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.5.dp, if (isPaused) EmeraldOk else AmberWarn),
                            modifier = Modifier.height(52.dp),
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

        // Card de Área de Captura (Tela Inteira ou Região Específica da tela do celular!)
        MobileCard("Área de Captura") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = if (crop.isFullScreen) CyanAccent.copy(alpha = 0.2f) else SurfaceElevated,
                    border = BorderStroke(1.dp, if (crop.isFullScreen) CyanAccent else BorderSubtle),
                    modifier = Modifier.weight(1f).clickable(enabled = !locked) { RecordingController.resetFullScreen() },
                ) {
                    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Fullscreen, null, tint = if (crop.isFullScreen) CyanAccent else TextMuted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tela inteira", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (crop.isFullScreen) CyanAccent else TextPrimary)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = if (!crop.isFullScreen) VioletAccent.copy(alpha = 0.24f) else SurfaceElevated,
                    border = BorderStroke(1.dp, if (!crop.isFullScreen) VioletAccent else BorderSubtle),
                    modifier = Modifier.weight(1f).clickable(enabled = !locked) { showRegionModal = true },
                ) {
                    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Crop, null, tint = if (!crop.isFullScreen) Color(0xFFD9C7FF) else TextMuted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Área específica", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (!crop.isFullScreen) Color(0xFFD9C7FF) else TextPrimary)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (crop.isFullScreen) "Capturando a tela inteira (${screenW}×${screenH} px)"
                else "Região selecionada: ${regionPx.width}×${regionPx.height} px (X=${regionPx.x}, Y=${regionPx.y})",
                fontSize = 12.sp,
                color = if (crop.isFullScreen) TextMuted else CyanAccent,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showRegionModal = true },
                    enabled = !locked,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Crop, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ajustar recorte", fontSize = 12.sp)
                }
                Button(
                    onClick = onOpenOverlayPicker,
                    enabled = !locked,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletAccent, contentColor = Color.White),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Layers, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sobre outros apps", fontSize = 12.sp)
                }
            }
        }

        // Card de Formato & Qualidade
        MobileCard("Formato e Qualidade") {
            LabelSmall("Formato")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoContainer.entries.filter { it.androidSupported }.forEach { c ->
                    MobileChip(c.label, cfg.container == c, !locked) {
                        RecordingController.updateConfig { it.copy(container = c) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LabelSmall("Codec de vídeo")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                cfg.container.supportedVideoCodecs(isAndroid = true).forEach { vc ->
                    MobileChip(vc.label, cfg.videoCodec == vc, !locked) {
                        RecordingController.updateConfig { it.copy(videoCodec = vc) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LabelSmall("Resolução")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ResolutionPreset.NATIVE, ResolutionPreset.FHD_1080P, ResolutionPreset.HD_720P, ResolutionPreset.SD_480P).forEach { res ->
                    MobileChip(res.label, cfg.resolution == res, !locked) {
                        RecordingController.updateConfig { it.copy(resolution = res) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LabelSmall("Taxa de quadros e Qualidade")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60).forEach { fps ->
                    MobileChip("$fps FPS", cfg.fps == fps, !locked) {
                        RecordingController.updateConfig { it.copy(fps = fps) }
                    }
                }
                QualityPreset.entries.forEach { q ->
                    MobileChip(q.label, cfg.quality == q, !locked) {
                        RecordingController.updateConfig { it.copy(quality = q) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LabelSmall("Contagem regressiva")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 5).forEach { sec ->
                    MobileChip(if (sec == 0) "Sem" else "${sec}s", cfg.countdownSeconds == sec, !locked) {
                        RecordingController.updateConfig { it.copy(countdownSeconds = sec) }
                    }
                }
            }
        }

        // Card de Áudio (Interno + Microfone)
        MobileCard("Áudio") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VolumeUp, null, tint = CyanAccent)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Áudio interno (apps e jogos)", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("Captura o som do próprio celular", fontSize = 11.sp, color = TextMuted)
                }
                Switch(
                    checked = cfg.captureSystemAudio,
                    enabled = !locked,
                    onCheckedChange = { v -> RecordingController.updateConfig { it.copy(captureSystemAudio = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = CyanAccent),
                )
            }
            if (cfg.captureSystemAudio) {
                Slider(
                    value = cfg.systemAudioVolume,
                    onValueChange = { v -> RecordingController.updateConfig { it.copy(systemAudioVolume = v) } },
                    valueRange = 0.2f..1.5f,
                    enabled = !locked,
                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Mic, null, tint = VioletAccent)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Microfone (narração)", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("Pode ser mixado com o áudio interno", fontSize = 11.sp, color = TextMuted)
                }
                Switch(
                    checked = cfg.captureMicrophone,
                    enabled = !locked,
                    onCheckedChange = { v -> RecordingController.updateConfig { it.copy(captureMicrophone = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = VioletAccent),
                )
            }
            if (cfg.captureMicrophone) {
                Slider(
                    value = cfg.microphoneVolume,
                    onValueChange = { v -> RecordingController.updateConfig { it.copy(microphoneVolume = v) } },
                    valueRange = 0.2f..1.5f,
                    enabled = !locked,
                    colors = SliderDefaults.colors(thumbColor = VioletAccent, activeTrackColor = VioletAccent),
                )
            }
        }
    }

    if (showRegionModal) {
        InteractiveRegionDialog(
            initial = if (crop.isFullScreen) NormalizedCropRect(0.1f, 0.15f, 0.9f, 0.75f) else crop,
            screenW = screenW,
            screenH = screenH,
            onDismiss = { showRegionModal = false },
            onConfirm = { picked ->
                RecordingController.updateCrop(picked)
                showRegionModal = false
            },
        )
    }
}

/** Modal interativo de seleção de região com alças arrastáveis + atalhos rápidos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveRegionDialog(
    initial: NormalizedCropRect,
    screenW: Int,
    screenH: Int,
    onDismiss: () -> Unit,
    onConfirm: (NormalizedCropRect) -> Unit,
) {
    var rect by remember { mutableStateOf(initial.sanitized()) }
    var activeHandle by remember { mutableIntStateOf(-1) }
    val pxRegion = rect.toPixelRegion(screenW, screenH)
    val aspect = (screenW.toFloat() / screenH.toFloat()).coerceIn(0.42f, 1.8f)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Selecionar área da tela", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Arraste os cantos ou o interior do quadro · ${pxRegion.width} × ${pxRegion.height} px",
                    fontSize = 12.sp, color = CyanAccent, fontFamily = FontFamily.Monospace,
                )
                Box(
                    Modifier
                        .height(280.dp)
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF060913))
                        .border(1.5.dp, BorderSubtle, RoundedCornerShape(18.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val l = rect.left * w; val t = rect.top * h
                                    val r = rect.right * w; val b = rect.bottom * h
                                    val tol = 44f
                                    activeHandle = when {
                                        hypot(offset.x - l, offset.y - t) < tol -> 0
                                        hypot(offset.x - r, offset.y - t) < tol -> 1
                                        hypot(offset.x - l, offset.y - b) < tol -> 2
                                        hypot(offset.x - r, offset.y - b) < tol -> 3
                                        offset.x in l..r && offset.y in t..b -> 4
                                        else -> -1
                                    }
                                },
                                onDragEnd = { activeHandle = -1 },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val dx = drag.x / w
                                    val dy = drag.y / h
                                    rect = when (activeHandle) {
                                        0 -> rect.copy(
                                            left = (rect.left + dx).coerceIn(0f, rect.right - 0.15f),
                                            top = (rect.top + dy).coerceIn(0f, rect.bottom - 0.15f),
                                        )
                                        1 -> rect.copy(
                                            right = (rect.right + dx).coerceIn(rect.left + 0.15f, 1f),
                                            top = (rect.top + dy).coerceIn(0f, rect.bottom - 0.15f),
                                        )
                                        2 -> rect.copy(
                                            left = (rect.left + dx).coerceIn(0f, rect.right - 0.15f),
                                            bottom = (rect.bottom + dy).coerceIn(rect.top + 0.15f, 1f),
                                        )
                                        3 -> rect.copy(
                                            right = (rect.right + dx).coerceIn(rect.left + 0.15f, 1f),
                                            bottom = (rect.bottom + dy).coerceIn(rect.top + 0.15f, 1f),
                                        )
                                        4 -> {
                                            val rw = rect.right - rect.left
                                            val rh = rect.bottom - rect.top
                                            val nl = (rect.left + dx).coerceIn(0f, 1f - rw)
                                            val nt = (rect.top + dy).coerceIn(0f, 1f - rh)
                                            NormalizedCropRect(nl, nt, nl + rw, nt + rh)
                                        }
                                        else -> rect
                                    }.sanitized()
                                },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val l = rect.left * size.width
                        val t = rect.top * size.height
                        val r = rect.right * size.width
                        val b = rect.bottom * size.height

                        // Grade guia sutil
                        drawRect(Color(0x88040710), Offset.Zero, Size(size.width, t))
                        drawRect(Color(0x88040710), Offset(0f, b), Size(size.width, size.height - b))
                        drawRect(Color(0x88040710), Offset(0f, t), Size(l, b - t))
                        drawRect(Color(0x88040710), Offset(r, t), Size(size.width - r, b - t))

                        drawRect(CyanAccent.copy(alpha = 0.14f), Offset(l, t), Size(r - l, b - t))
                        drawRect(CyanAccent, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 3.dp.toPx()))
                        val hr = 8.dp.toPx()
                        drawCircle(CyanAccent, hr, Offset(l, t))
                        drawCircle(CyanAccent, hr, Offset(r, t))
                        drawCircle(CyanAccent, hr, Offset(l, b))
                        drawCircle(CyanAccent, hr, Offset(r, b))
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "Metade superior" to NormalizedCropRect(0f, 0f, 1f, 0.5f),
                        "Metade inferior" to NormalizedCropRect(0f, 0.5f, 1f, 1f),
                        "Centro" to NormalizedCropRect(0.08f, 0.22f, 0.92f, 0.78f),
                        "Tela inteira" to NormalizedCropRect(),
                    ).forEach { (lbl, preset) ->
                        FilterChip(
                            selected = false,
                            onClick = { rect = preset },
                            label = { Text(lbl, fontSize = 11.sp) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(rect) }, colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color(0xFF031521))) {
                Text("Aplicar área", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ============================================================================
// Aba 2: Biblioteca de Gravações (MediaStore)
// ============================================================================

@Composable
private fun RecordingsLibraryTab() {
    val context = LocalContext.current
    val repo = context.argos.recordings
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<RecordingItem>>(emptyList()) }
    var pendingDelete by remember { mutableStateOf<RecordingItem?>(null) }

    fun reload() {
        scope.launch { items = repo.listRecordings() }
    }

    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Gravações", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("Salvas em Movies/Argos", fontSize = 12.sp, color = TextMuted)
            }
            IconButton(onClick = { reload() }) {
                Icon(Icons.Filled.Refresh, "Atualizar", tint = CyanAccent)
            }
        }

        if (items.isEmpty()) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(SurfaceCard).border(1.dp, BorderSubtle, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.VideoLibrary, null, tint = TextMuted, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Nenhuma gravação ainda", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("Seus vídeos MP4 e WebM aparecerão aqui.", fontSize = 13.sp, color = TextMuted)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(items, key = { it.id }) { item ->
                    RecordingListCard(
                        item = item,
                        onPlay = { repo.play(item) },
                        onShare = { repo.share(item) },
                        onDelete = { pendingDelete = item },
                    )
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SurfaceCard,
            title = { Text("Excluir gravação?") },
            text = { Text("Deseja apagar \"${item.fileName}\" da Galeria?") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repo.delete(item)
                            pendingDelete = null
                            reload()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRec, contentColor = Color.White),
                ) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun RecordingListCard(
    item: RecordingItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val repo = LocalContext.current.argos.recordings
    var thumb by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) { thumb = repo.loadThumbnail(item.pathOrUri) }

    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 84.dp, height = 56.dp).clip(RoundedCornerShape(12.dp)).background(SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            val b = thumb
            if (b != null) {
                Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Filled.PlayArrow, null, tint = CyanAccent)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC0A0E1A)).padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(item.extension, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.fileName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val dims = if (item.width > 0 && item.height > 0) "${item.width}×${item.height} · " else ""
            val dur = if (item.durationMs > 0) "${Formatters.duration(item.durationMs)} · " else ""
            Text("$dur$dims${Formatters.bytes(item.sizeBytes)}", fontSize = 12.sp, color = TextMuted)
        }
        IconButton(onClick = onShare) { Icon(Icons.Filled.Share, "Compartilhar", tint = CyanAccent) }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Excluir", tint = CoralRec) }
    }
}

@Composable
private fun MobileCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun LabelSmall(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextMuted, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun MobileChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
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
