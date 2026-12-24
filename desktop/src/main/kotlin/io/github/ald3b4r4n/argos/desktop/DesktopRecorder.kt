package io.github.ald3b4r4n.argos.desktop

import androidx.compose.ui.graphics.ImageBitmap
import io.github.ald3b4r4n.argos.core.CaptureRegion
import io.github.ald3b4r4n.argos.core.CaptureSourceType
import io.github.ald3b4r4n.argos.core.FfmpegCommandBuilder
import io.github.ald3b4r4n.argos.core.HardwareEncoder
import io.github.ald3b4r4n.argos.core.MinimalJson
import io.github.ald3b4r4n.argos.core.RecordingConfig
import io.github.ald3b4r4n.argos.core.RecordingItem
import io.github.ald3b4r4n.argos.core.RecordingState
import io.github.ald3b4r4n.argos.core.RecordingStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.TimeUnit

data class MonitorInfo(
    val index: Int,
    val device: String,
    val name: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val refreshHz: Int,
    val primary: Boolean,
) {
    val label: String get() = "Monitor ${index + 1} (${width}×${height} @ ${refreshHz}Hz${if (primary) " · Principal" else ""})"
}

data class WindowInfo(
    val hwnd: Long,
    val title: String,
    val process: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    val label: String get() = if (process.isNotBlank()) "$title  [$process]" else title
}

data class AudioDeviceInfo(
    val id: String,
    val name: String,
    val isDefault: Boolean,
)

data class AudioLevels(
    val system: Float = 0f,
    val mic: Float = 0f,
)

/**
 * Orquestrador principal do Argos no Windows:
 * - Enumera monitores, janelas e dispositivos WASAPI via argos-capture.exe
 * - Mantém preview ao vivo e medidores VU de áudio em tempo real
 * - Grava via argos-capture.exe (DXGI / GDI / PrintWindow + WASAPI) -> Named Pipes -> ffmpeg.exe (GPU/CPU)
 */
class DesktopRecorder(private val scope: CoroutineScope) : AutoCloseable {

    val captureExe: File? = EngineLocator.findCaptureExe()
    val ffmpegExe: File? = EngineLocator.findFfmpegExe()

    private val _prefs = MutableStateFlow(DesktopSettingsStore.load())
    val prefs: StateFlow<DesktopPreferences> = _prefs.asStateFlow()

    private val _monitors = MutableStateFlow<List<MonitorInfo>>(emptyList())
    val monitors: StateFlow<List<MonitorInfo>> = _monitors.asStateFlow()

    private val _windows = MutableStateFlow<List<WindowInfo>>(emptyList())
    val windows: StateFlow<List<WindowInfo>> = _windows.asStateFlow()

    private val _audioOutputs = MutableStateFlow<List<AudioDeviceInfo>>(emptyList())
    val audioOutputs: StateFlow<List<AudioDeviceInfo>> = _audioOutputs.asStateFlow()

    private val _audioInputs = MutableStateFlow<List<AudioDeviceInfo>>(emptyList())
    val audioInputs: StateFlow<List<AudioDeviceInfo>> = _audioInputs.asStateFlow()

    private val _availableEncoders = MutableStateFlow<List<HardwareEncoder>>(listOf(HardwareEncoder.SOFTWARE))
    val availableEncoders: StateFlow<List<HardwareEncoder>> = _availableEncoders.asStateFlow()

    private val _sourceType = MutableStateFlow(CaptureSourceType.MONITOR)
    val sourceType: StateFlow<CaptureSourceType> = _sourceType.asStateFlow()

    private val _selectedMonitorIndex = MutableStateFlow(0)
    val selectedMonitorIndex: StateFlow<Int> = _selectedMonitorIndex.asStateFlow()

    private val _selectedWindowHwnd = MutableStateFlow<Long?>(null)
    val selectedWindowHwnd: StateFlow<Long?> = _selectedWindowHwnd.asStateFlow()

    private val _selectedRegion = MutableStateFlow(CaptureRegion(160, 90, 1280, 720))
    val selectedRegion: StateFlow<CaptureRegion> = _selectedRegion.asStateFlow()

    private val _previewFrame = MutableStateFlow<ImageBitmap?>(null)
    val previewFrame: StateFlow<ImageBitmap?> = _previewFrame.asStateFlow()

    private val _audioLevels = MutableStateFlow(AudioLevels())
    val audioLevels: StateFlow<AudioLevels> = _audioLevels.asStateFlow()

    private val _stats = MutableStateFlow(RecordingStats())
    val stats: StateFlow<RecordingStats> = _stats.asStateFlow()

    private val _recordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    val recordings: StateFlow<List<RecordingItem>> = _recordings.asStateFlow()

    private val _lastNotice = MutableStateFlow<String?>(null)
    val lastNotice: StateFlow<String?> = _lastNotice.asStateFlow()

    private var previewJob: Job? = null
    private var meterProcess: Process? = null
    private var meterWriter: BufferedWriter? = null
    private var meterJob: Job? = null

    private var recordJob: Job? = null
    private var captureProc: Process? = null
    private var captureStdin: BufferedWriter? = null
    private var ffmpegProc: Process? = null
    private var pausedFlag = false

    val isRecordingOrActive: Boolean
        get() = _stats.value.state in setOf(RecordingState.COUNTDOWN, RecordingState.RECORDING, RecordingState.PAUSED, RecordingState.FINALIZING)

    fun start() {
        scope.launch(Dispatchers.IO) {
            refreshDevices()
            refreshRecordings()
            ffmpegExe?.let { ff ->
                _availableEncoders.value = EngineLocator.detectHardwareEncoders(ff)
            }
            startIdleAudioMeters()
        }
        startPreviewLoop()
    }

    fun clearNotice() {
        _lastNotice.value = null
    }

    fun updatePrefs(transform: (DesktopPreferences) -> DesktopPreferences) {
        val next = transform(_prefs.value).let { it.copy(recording = it.recording.sanitized(isAndroid = false)) }
        _prefs.value = next
        DesktopSettingsStore.save(next)
        // Atualiza ganho em tempo real durante gravação ou monitoramento de áudio
        sendVolumeCommand("VOL_SYS", if (next.recording.captureSystemAudio) next.recording.systemAudioVolume else 0f)
        sendVolumeCommand("VOL_MIC", if (next.recording.captureMicrophone) next.recording.microphoneVolume else 0f)
        if (!isRecordingOrActive) {
            scope.launch(Dispatchers.IO) { restartIdleAudioMeters() }
        }
    }

    private fun sendVolumeCommand(cmd: String, value: Float) {
        val line = "$cmd ${String.format(java.util.Locale.US, "%.2f", value)}\n"
        runCatching {
            captureStdin?.apply { write(line); flush() }
            meterWriter?.apply { write(line); flush() }
        }
    }

    fun setSourceType(type: CaptureSourceType) {
        _sourceType.value = type
        if (type == CaptureSourceType.WINDOW && _windows.value.isEmpty()) {
            scope.launch(Dispatchers.IO) { refreshWindows() }
        }
    }

    fun selectMonitor(index: Int) { _selectedMonitorIndex.value = index }
    fun selectWindow(hwnd: Long) { _selectedWindowHwnd.value = hwnd }
    fun selectRegion(region: CaptureRegion) { _selectedRegion.value = region.normalized() }

    fun activeSourceDimensions(): Pair<Int, Int> = when (_sourceType.value) {
        CaptureSourceType.MONITOR -> {
            val m = _monitors.value.getOrNull(_selectedMonitorIndex.value) ?: _monitors.value.firstOrNull()
            (m?.width ?: 1920) to (m?.height ?: 1080)
        }
        CaptureSourceType.WINDOW -> {
            val w = _windows.value.firstOrNull { it.hwnd == _selectedWindowHwnd.value } ?: _windows.value.firstOrNull()
            (w?.width ?: 1280) to (w?.height ?: 720)
        }
        CaptureSourceType.REGION -> _selectedRegion.value.width to _selectedRegion.value.height
    }

    fun resolveEncoder(requested: HardwareEncoder): HardwareEncoder {
        val avail = _availableEncoders.value
        if (requested != HardwareEncoder.AUTO) {
            return if (requested in avail || requested == HardwareEncoder.SOFTWARE) requested else HardwareEncoder.SOFTWARE
        }
        return avail.firstOrNull { it.isGpu } ?: HardwareEncoder.SOFTWARE
    }

    fun refreshDevices() {
        val exe = captureExe ?: return
        runCatching {
            val monJson = runCommandText(listOf(exe.absolutePath, "--list-monitors"))
            val parsed = (MinimalJson.parse(monJson) as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map { m ->
                MonitorInfo(
                    index = (m["index"] as? Number)?.toInt() ?: 0,
                    device = m["device"] as? String ?: "",
                    name = m["name"] as? String ?: "Monitor",
                    x = (m["x"] as? Number)?.toInt() ?: 0,
                    y = (m["y"] as? Number)?.toInt() ?: 0,
                    width = (m["width"] as? Number)?.toInt() ?: 1920,
                    height = (m["height"] as? Number)?.toInt() ?: 1080,
                    refreshHz = (m["refreshHz"] as? Number)?.toInt() ?: 60,
                    primary = m["primary"] == true,
                )
            }
            if (parsed.isNotEmpty()) {
                _monitors.value = parsed
                if (_selectedMonitorIndex.value !in parsed.indices) _selectedMonitorIndex.value = 0
                val p = parsed.first()
                if (_selectedRegion.value.width == 1280 && _selectedRegion.value.height == 720 && p.width < 1280) {
                    _selectedRegion.value = CaptureRegion(p.x, p.y, p.width / 2, p.height / 2).normalized()
                }
            }
        }
        refreshWindows()
        runCatching {
            val audioJson = runCommandText(listOf(exe.absolutePath, "--list-audio"))
            val map = MinimalJson.parse(audioJson) as? Map<*, *> ?: return@runCatching
            fun parseList(key: String) = (map[key] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map { d ->
                AudioDeviceInfo(
                    id = d["id"] as? String ?: "default",
                    name = d["name"] as? String ?: "Dispositivo",
                    isDefault = d["default"] == true,
                )
            }
            _audioOutputs.value = parseList("outputs")
            _audioInputs.value = parseList("inputs")
        }
    }

    fun refreshWindows() {
        val exe = captureExe ?: return
        runCatching {
            val winJson = runCommandText(listOf(exe.absolutePath, "--list-windows"))
            val parsed = (MinimalJson.parse(winJson) as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map { w ->
                WindowInfo(
                    hwnd = (w["hwnd"] as? Number)?.toLong() ?: 0L,
                    title = w["title"] as? String ?: "",
                    process = w["process"] as? String ?: "",
                    x = (w["x"] as? Number)?.toInt() ?: 0,
                    y = (w["y"] as? Number)?.toInt() ?: 0,
                    width = (w["width"] as? Number)?.toInt() ?: 1280,
                    height = (w["height"] as? Number)?.toInt() ?: 720,
                )
            }.filter { !it.title.equals("Argos", ignoreCase = true) }
            _windows.value = parsed
            if (_selectedWindowHwnd.value == null || parsed.none { it.hwnd == _selectedWindowHwnd.value }) {
                _selectedWindowHwnd.value = parsed.firstOrNull()?.hwnd
            }
        }
    }

    fun refreshRecordings() {
        val dir = File(_prefs.value.recording.outputDirectory)
        if (!dir.isDirectory) {
            _recordings.value = emptyList()
            return
        }
        val exts = setOf("mp4", "mkv", "webm", "mov", "png")
        val items = dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in exts }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                RecordingItem(
                    id = f.absolutePath,
                    fileName = f.name,
                    pathOrUri = f.absolutePath,
                    sizeBytes = f.length(),
                    durationMs = 0L,
                    createdAtMs = f.lastModified(),
                    extension = f.extension.uppercase(),
                )
            }
        _recordings.value = items
    }

    fun captureScreenshot() {
        scope.launch(Dispatchers.IO) {
            val dir = File(_prefs.value.recording.outputDirectory).apply { mkdirs() }
            val out = File(dir, RecordingConfig.buildScreenshotName())
            val showCursor = _prefs.value.recording.captureCursor
            val ok = LivePreviewGrabber().use { grabber ->
                when (_sourceType.value) {
                    CaptureSourceType.MONITOR -> {
                        val m = _monitors.value.getOrNull(_selectedMonitorIndex.value) ?: _monitors.value.firstOrNull()
                        if (m != null) grabber.saveScreenshotPng(out, m.x, m.y, m.width, m.height, showCursor) else false
                    }
                    CaptureSourceType.REGION -> {
                        val r = _selectedRegion.value.normalized()
                        grabber.saveScreenshotPng(out, r.x, r.y, r.width, r.height, showCursor)
                    }
                    CaptureSourceType.WINDOW -> {
                        val hwnd = _selectedWindowHwnd.value
                        if (hwnd != null) grabber.saveScreenshotPng(out, 0, 0, 0, 0, showCursor, hwndValue = hwnd) else false
                    }
                }
            }
            if (ok) {
                refreshRecordings()
                _lastNotice.value = "Screenshot salva: ${out.name}"
            } else {
                _lastNotice.value = "Não foi possível capturar a imagem da tela."
            }
        }
    }

    fun toggleRecording(onMinimizeRequested: () -> Unit = {}) {
        when (_stats.value.state) {
            RecordingState.IDLE, RecordingState.ERROR -> startRecording(onMinimizeRequested)
            RecordingState.COUNTDOWN -> cancelCountdown()
            RecordingState.RECORDING, RecordingState.PAUSED -> stopRecording()
            RecordingState.FINALIZING -> Unit
        }
    }

    fun togglePause() {
        val st = _stats.value.state
        if (st == RecordingState.RECORDING) {
            pausedFlag = true
            runCatching { captureStdin?.apply { write("PAUSE\n"); flush() } }
            _stats.value = _stats.value.copy(state = RecordingState.PAUSED)
        } else if (st == RecordingState.PAUSED) {
            pausedFlag = false
            runCatching { captureStdin?.apply { write("RESUME\n"); flush() } }
            _stats.value = _stats.value.copy(state = RecordingState.RECORDING)
        }
    }

    private fun cancelCountdown() {
        recordJob?.cancel()
        _stats.value = RecordingStats(state = RecordingState.IDLE)
    }

    fun startRecording(onMinimizeRequested: () -> Unit = {}) {
        if (isRecordingOrActive) return
        val capExe = captureExe
        val ffExe = ffmpegExe
        if (capExe == null || ffExe == null) {
            _stats.value = RecordingStats(
                state = RecordingState.ERROR,
                errorMessage = "Motor de gravação não encontrado (argos-capture.exe ou ffmpeg.exe ausente).",
            )
            return
        }

        val currentPrefs = _prefs.value
        val cfg = currentPrefs.recording.sanitized(isAndroid = false)
        val outDir = File(cfg.outputDirectory).apply { mkdirs() }
        val outFile = File(outDir, RecordingConfig.buildFileName(cfg.container))

        recordJob = scope.launch(Dispatchers.IO) {
            // Contagem regressiva opcional
            if (cfg.countdownSeconds > 0) {
                for (sec in cfg.countdownSeconds downTo 1) {
                    _stats.value = RecordingStats(state = RecordingState.COUNTDOWN, countdownRemainingSec = sec)
                    delay(1000)
                }
            }

            stopIdleAudioMeters()
            pausedFlag = false

            val uid = UUID.randomUUID().toString().replace("-", "").take(12)
            val videoPipe = """\\.\pipe\argos_v_$uid"""
            val hasAudio = cfg.captureSystemAudio || cfg.captureMicrophone
            val audioPipe = if (hasAudio) """\\.\pipe\argos_a_$uid""" else null

            val capCmd = mutableListOf(
                capExe.absolutePath, "--capture",
                "--fps", cfg.fps.toString(),
                "--cursor", if (cfg.captureCursor) "1" else "0",
                "--video-pipe", videoPipe,
            )
            when (_sourceType.value) {
                CaptureSourceType.MONITOR -> capCmd += listOf("--source", "monitor", "--monitor", _selectedMonitorIndex.value.toString())
                CaptureSourceType.REGION -> {
                    val r = _selectedRegion.value.normalized()
                    capCmd += listOf("--source", "region", "--region", "${r.x},${r.y},${r.width},${r.height}")
                }
                CaptureSourceType.WINDOW -> {
                    val hwnd = _selectedWindowHwnd.value ?: 0L
                    capCmd += listOf("--source", "window", "--hwnd", hwnd.toString())
                }
            }
            if (audioPipe != null) {
                capCmd += listOf(
                    "--audio-pipe", audioPipe,
                    "--sys-audio", if (cfg.captureSystemAudio) "1" else "0",
                    "--sys-device", currentPrefs.systemAudioDeviceId,
                    "--sys-gain", String.format(java.util.Locale.US, "%.2f", cfg.systemAudioVolume),
                    "--mic-audio", if (cfg.captureMicrophone) "1" else "0",
                    "--mic-device", currentPrefs.microphoneDeviceId,
                    "--mic-gain", String.format(java.util.Locale.US, "%.2f", cfg.microphoneVolume),
                )
            }

            try {
                val cap = ProcessBuilder(capCmd).redirectErrorStream(false).start()
                captureProc = cap
                captureStdin = BufferedWriter(OutputStreamWriter(cap.outputStream, Charsets.UTF_8))

                val reader = cap.inputStream.bufferedReader(Charsets.UTF_8)
                val readyLine = reader.readLine()
                    ?: throw IllegalStateException("O motor de captura encerrou antes de inicializar.")
                val readyMap = MinimalJson.parse(readyLine) as? Map<*, *>
                    ?: throw IllegalStateException("Resposta inválida do motor de captura.")
                if (readyMap["type"] == "error") {
                    throw IllegalStateException(readyMap["message"] as? String ?: "Erro ao iniciar captura.")
                }
                val capW = (readyMap["width"] as? Number)?.toInt() ?: 1920
                val capH = (readyMap["height"] as? Number)?.toInt() ?: 1080
                val method = (readyMap["method"] as? String ?: "dxgi").uppercase()

                val resolvedHw = resolveEncoder(cfg.encoder)
                val built = FfmpegCommandBuilder.build(
                    FfmpegCommandBuilder.PipelineSpec(
                        ffmpegExecutable = ffExe.absolutePath,
                        videoPipePath = videoPipe,
                        audioPipePath = audioPipe,
                        captureWidth = capW,
                        captureHeight = capH,
                        config = cfg,
                        resolvedEncoder = resolvedHw,
                        outputPath = outFile.absolutePath,
                    ),
                )

                val ff = ProcessBuilder(built.args).redirectErrorStream(true).start()
                ffmpegProc = ff

                val ffErrors = StringBuilder()
                val ffDrain = launch(Dispatchers.IO) {
                    ff.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                        if (ffErrors.length < 2000) ffErrors.appendLine(line)
                    }
                }

                val encLabel = "${built.encoderName} · $method"
                _stats.value = RecordingStats(
                    state = RecordingState.RECORDING,
                    activeEncoderLabel = encLabel,
                    outputPath = outFile.absolutePath,
                )
                if (currentPrefs.minimizeToTrayOnRecord) {
                    onMinimizeRequested()
                }

                // Cronômetro + tamanho do arquivo em tempo real
                val timerJob = launch(Dispatchers.IO) {
                    var accumulatedMs = 0L
                    var lastTick = System.currentTimeMillis()
                    while (isActive && cap.isAlive) {
                        val now = System.currentTimeMillis()
                        if (!pausedFlag) accumulatedMs += (now - lastTick)
                        lastTick = now
                        val size = if (outFile.isFile) outFile.length() else 0L
                        _stats.value = _stats.value.copy(elapsedMs = accumulatedMs, fileSizeBytes = size)
                        delay(250)
                    }
                }

                // Lê telemetria de FPS e VU meters do motor nativo
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val msg = runCatching { MinimalJson.parse(line) as? Map<*, *> }.getOrNull() ?: continue
                    when (msg["type"]) {
                        "metrics" -> {
                            val fps = (msg["fps"] as? Number)?.toDouble() ?: 0.0
                            val sl = (msg["sysLevel"] as? Number)?.toFloat() ?: 0f
                            val ml = (msg["micLevel"] as? Number)?.toFloat() ?: 0f
                            _audioLevels.value = AudioLevels(sl, ml)
                            _stats.value = _stats.value.copy(currentFps = fps)
                        }
                        "error" -> {
                            _lastNotice.value = msg["message"] as? String
                        }
                    }
                }

                timerJob.cancel()
                _stats.value = _stats.value.copy(state = RecordingState.FINALIZING)
                cap.waitFor(5, TimeUnit.SECONDS)
                val ffFinished = ff.waitFor(15, TimeUnit.SECONDS)
                if (!ffFinished) ff.destroyForcibly()
                ffDrain.join()

                val exitCode = runCatching { ff.exitValue() }.getOrDefault(-1)
                if (exitCode == 0 && outFile.isFile && outFile.length() > 0L) {
                    _stats.value = RecordingStats(state = RecordingState.IDLE, outputPath = outFile.absolutePath)
                    _lastNotice.value = "Gravação salva: ${outFile.name}"
                } else {
                    _stats.value = RecordingStats(
                        state = RecordingState.ERROR,
                        errorMessage = "Falha na codificação (FFmpeg código $exitCode): ${ffErrors.toString().lines().lastOrNull { it.isNotBlank() } ?: "erro desconhecido"}",
                    )
                }
            } catch (e: Exception) {
                _stats.value = RecordingStats(state = RecordingState.ERROR, errorMessage = e.message ?: "Erro na gravação")
            } finally {
                cleanupRecordingProcesses()
                refreshRecordings()
                startIdleAudioMeters()
            }
        }
    }

    fun stopRecording() {
        val st = _stats.value.state
        if (st == RecordingState.COUNTDOWN) {
            cancelCountdown()
            return
        }
        if (st != RecordingState.RECORDING && st != RecordingState.PAUSED) return
        _stats.value = _stats.value.copy(state = RecordingState.FINALIZING)
        runCatching {
            captureStdin?.apply {
                write("STOP\n")
                flush()
            }
        }
    }

    private fun cleanupRecordingProcesses() {
        runCatching { captureStdin?.close() }
        captureStdin = null
        captureProc?.let { if (it.isAlive) it.destroyForcibly() }
        captureProc = null
        ffmpegProc?.let { if (it.isAlive) it.destroyForcibly() }
        ffmpegProc = null
    }

    private fun startPreviewLoop() {
        previewJob?.cancel()
        previewJob = scope.launch(Dispatchers.IO) {
            val grabber = LivePreviewGrabber()
            try {
                while (isActive) {
                    val showCursor = _prefs.value.recording.captureCursor
                    val frame = runCatching {
                        when (_sourceType.value) {
                            CaptureSourceType.MONITOR -> {
                                val m = _monitors.value.getOrNull(_selectedMonitorIndex.value) ?: _monitors.value.firstOrNull()
                                if (m != null) grabber.grabRect(m.x, m.y, m.width, m.height, showCursor) else null
                            }
                            CaptureSourceType.REGION -> {
                                val r = _selectedRegion.value.normalized()
                                grabber.grabRect(r.x, r.y, r.width, r.height, showCursor)
                            }
                            CaptureSourceType.WINDOW -> {
                                val hwnd = _selectedWindowHwnd.value
                                if (hwnd != null) grabber.grabWindow(hwnd, showCursor) else null
                            }
                        }
                    }.getOrNull()
                    if (frame != null) _previewFrame.value = frame
                    // Durante gravação reduz a frequência do preview para economizar CPU/GPU
                    delay(if (isRecordingOrActive) 200L else 85L)
                }
            } finally {
                grabber.close()
            }
        }
    }

    private fun startIdleAudioMeters() {
        val exe = captureExe ?: return
        val p = _prefs.value
        if (!p.recording.captureSystemAudio && !p.recording.captureMicrophone) {
            _audioLevels.value = AudioLevels()
            return
        }
        stopIdleAudioMeters()
        val cmd = listOf(
            exe.absolutePath, "--audio-meters",
            "--sys-audio", if (p.recording.captureSystemAudio) "1" else "0",
            "--sys-device", p.systemAudioDeviceId,
            "--sys-gain", String.format(java.util.Locale.US, "%.2f", p.recording.systemAudioVolume),
            "--mic-audio", if (p.recording.captureMicrophone) "1" else "0",
            "--mic-device", p.microphoneDeviceId,
            "--mic-gain", String.format(java.util.Locale.US, "%.2f", p.recording.microphoneVolume),
        )
        runCatching {
            val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
            meterProcess = proc
            meterWriter = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            meterJob = scope.launch(Dispatchers.IO) {
                proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                    val map = runCatching { MinimalJson.parse(line) as? Map<*, *> }.getOrNull() ?: return@forEachLine
                    if (map["type"] == "levels") {
                        _audioLevels.value = AudioLevels(
                            system = (map["sysLevel"] as? Number)?.toFloat() ?: 0f,
                            mic = (map["micLevel"] as? Number)?.toFloat() ?: 0f,
                        )
                    }
                }
            }
        }
    }

    private fun restartIdleAudioMeters() {
        stopIdleAudioMeters()
        startIdleAudioMeters()
    }

    private fun stopIdleAudioMeters() {
        runCatching { meterWriter?.apply { write("STOP\n"); flush(); close() } }
        meterWriter = null
        meterJob?.cancel()
        meterJob = null
        meterProcess?.let { if (it.isAlive) it.destroyForcibly() }
        meterProcess = null
        _audioLevels.value = AudioLevels()
    }

    fun openRecording(item: RecordingItem) {
        runCatching { Desktop.getDesktop().open(File(item.pathOrUri)) }
    }

    fun revealInExplorer(item: RecordingItem) {
        runCatching { ProcessBuilder("explorer.exe", "/select,${File(item.pathOrUri).absolutePath}").start() }
    }

    fun openOutputFolder() {
        val dir = File(_prefs.value.recording.outputDirectory).apply { mkdirs() }
        runCatching { Desktop.getDesktop().open(dir) }
    }

    fun deleteRecording(item: RecordingItem) {
        runCatching { File(item.pathOrUri).delete() }
        refreshRecordings()
    }

    private fun runCommandText(cmd: List<String>): String {
        val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
        val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
        proc.waitFor(5, TimeUnit.SECONDS)
        return out
    }

    override fun close() {
        previewJob?.cancel()
        stopIdleAudioMeters()
        if (isRecordingOrActive) {
            stopRecording()
            runCatching { captureProc?.waitFor(3, TimeUnit.SECONDS) }
            runCatching { ffmpegProc?.waitFor(5, TimeUnit.SECONDS) }
        }
        cleanupRecordingProcesses()
    }
}
