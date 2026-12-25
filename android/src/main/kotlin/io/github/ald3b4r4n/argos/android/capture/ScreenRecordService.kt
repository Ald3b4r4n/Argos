package io.github.ald3b4r4n.argos.android.capture

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import io.github.ald3b4r4n.argos.android.MainActivity
import io.github.ald3b4r4n.argos.android.R
import io.github.ald3b4r4n.argos.core.Formatters
import io.github.ald3b4r4n.argos.core.NormalizedCropRect
import io.github.ald3b4r4n.argos.core.RecordingConfig
import io.github.ald3b4r4n.argos.core.RecordingState
import io.github.ald3b4r4n.argos.core.RecordingStats
import io.github.ald3b4r4n.argos.core.ResolutionPreset
import io.github.ald3b4r4n.argos.core.VideoCodec
import io.github.ald3b4r4n.argos.core.VideoContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** Estado compartilhado entre a UI do Argos Android e o serviço de gravação/recorte. */
object RecordingController {
    private val _config = MutableStateFlow(
        RecordingConfig(resolution = ResolutionPreset.FHD_1080P, fps = 60).sanitized(isAndroid = true),
    )
    val config: StateFlow<RecordingConfig> = _config.asStateFlow()

    private val _cropRect = MutableStateFlow(NormalizedCropRect())
    val cropRect: StateFlow<NormalizedCropRect> = _cropRect.asStateFlow()

    private val _stats = MutableStateFlow(RecordingStats())
    val stats: StateFlow<RecordingStats> = _stats.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    @Volatile var pendingProjectionCode: Int = 0
    @Volatile var pendingProjectionData: Intent? = null

    fun updateConfig(transform: (RecordingConfig) -> RecordingConfig) {
        _config.value = transform(_config.value).sanitized(isAndroid = true)
    }

    fun updateCrop(rect: NormalizedCropRect) {
        _cropRect.value = rect.sanitized()
    }

    fun resetFullScreen() {
        _cropRect.value = NormalizedCropRect()
    }

    internal fun setStats(stats: RecordingStats) {
        _stats.value = stats
    }

    fun postNotice(message: String?) {
        _notice.value = message
    }
}

/** Ring buffer simples e seguro para mixar áudio interno + microfone em threads paralelas. */
private class PcmShortRing(private val capacity: Int = 48_000 * 2) {
    private val buf = ShortArray(capacity)
    private var readPos = 0
    private var writePos = 0
    private var count = 0

    @Synchronized
    fun write(src: ShortArray, len: Int) {
        for (i in 0 until len) {
            if (count == capacity) {
                readPos = (readPos + 1) % capacity
                count--
            }
            buf[writePos] = src[i]
            writePos = (writePos + 1) % capacity
            count++
        }
    }

    @Synchronized
    fun read(dst: ShortArray, len: Int): Int {
        val n = minOf(len, count)
        for (i in 0 until n) {
            dst[i] = buf[readPos]
            readPos = (readPos + 1) % capacity
        }
        count -= n
        for (i in n until len) dst[i] = 0
        return n
    }

    @Synchronized
    fun clear() {
        readPos = 0
        writePos = 0
        count = 0
    }
}

/**
 * Serviço em primeiro plano para captura de tela (tela inteira ou região recortada via OpenGL ES),
 * mixagem de áudio interno + microfone e codificação em MP4 (H.264/HEVC) ou WebM (VP9/Opus).
 */
class ScreenRecordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stopping = AtomicBoolean(false)
    @Volatile private var paused = false
    @Volatile private var pauseStartedNs = 0L
    @Volatile private var totalPausedNs = 0L
    @Volatile private var startMonoNs = 0L

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var glCropper: GlSurfaceCropper? = null
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var outputUri: Uri? = null
    private var outputPfd: ParcelFileDescriptor? = null

    private val muxerLock = Any()
    @Volatile private var videoTrackIndex = -1
    @Volatile private var audioTrackIndex = -1
    @Volatile private var muxerStarted = false
    @Volatile private var expectAudio = false
    @Volatile private var gotFirstVideoKeyFrame = false
    @Volatile private var writtenVideoFrames = 0L
    @Volatile private var finalWidth = 0
    @Volatile private var finalHeight = 0
    @Volatile private var finalDurationMs = 0L

    private var videoDrainThread: Thread? = null
    private var audioThread: Thread? = null
    private var timerJob: Job? = null
    private var watchdogJob: Job? = null
    private var activeConfig = RecordingConfig()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> beginSession()
            ACTION_PAUSE -> togglePause(true)
            ACTION_RESUME -> togglePause(false)
            ACTION_STOP -> finishSession()
        }
        return START_NOT_STICKY
    }

    private fun beginSession() {
        val resultCode = RecordingController.pendingProjectionCode
        val resultData = RecordingController.pendingProjectionData
        RecordingController.pendingProjectionData = null
        if (resultData == null) {
            RecordingController.setStats(RecordingStats(state = RecordingState.ERROR, errorMessage = "Permissão de captura de tela não recebida."))
            stopSelf()
            return
        }

        activeConfig = RecordingController.config.value.sanitized(isAndroid = true)
        val crop = RecordingController.cropRect.value.sanitized()
        stopping.set(false)
        paused = false
        pauseStartedNs = 0L
        totalPausedNs = 0L
        gotFirstVideoKeyFrame = false
        writtenVideoFrames = 0L
        finalDurationMs = 0L

        val notif = buildNotification("Preparando gravação…", isRecording = false, isPaused = false)
        val fgType = if (Build.VERSION.SDK_INT >= 34) {
            var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (activeConfig.captureMicrophone || activeConfig.captureSystemAudio) {
                t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            t
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        }
        startForeground(NOTIF_ID, notif, fgType)

        scope.launch {
            try {
                if (activeConfig.countdownSeconds > 0) {
                    for (sec in activeConfig.countdownSeconds downTo 1) {
                        if (stopping.get()) {
                            RecordingController.setStats(RecordingStats(state = RecordingState.IDLE))
                            stopSelf()
                            return@launch
                        }
                        RecordingController.setStats(RecordingStats(state = RecordingState.COUNTDOWN, countdownRemainingSec = sec))
                        updateNotification("Começando em ${sec}s…", isRecording = false, isPaused = false)
                        delay(1000)
                    }
                }

                startRecordingPipeline(resultCode, resultData, activeConfig, crop)
            } catch (t: Throwable) {
                RecordingController.setStats(
                    RecordingStats(state = RecordingState.ERROR, errorMessage = "Erro ao gravar: ${t.message ?: t.javaClass.simpleName}"),
                )
                cleanup(keepFile = false)
                stopSelf()
            }
        }
    }

    private data class ConfiguredVideoEncoder(
        val codec: MediaCodec,
        val mime: String,
        val width: Int,
        val height: Int,
        val fps: Int,
    )

    @SuppressLint("MissingPermission")
    private fun startRecordingPipeline(
        resultCode: Int,
        resultData: Intent,
        cfg: RecordingConfig,
        crop: NormalizedCropRect,
    ) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(resultCode, resultData)
            ?: error("MediaProjection indisponível")
        projection = proj

        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (!stopping.get()) finishSession()
            }
        }, null)

        val (screenW, screenH, densityDpi) = readDisplayMetrics()
        val pixelRegion = if (crop.isFullScreen) null else crop.toPixelRegion(screenW, screenH)
        val baseW = pixelRegion?.width ?: screenW
        val baseH = pixelRegion?.height ?: screenH
        val (reqW, reqH) = cfg.resolution.resolveDimensions(baseW, baseH)

        // Configura o codificador respeitando limites/alinhamento reais do hardware do aparelho
        val enc = createVideoEncoder(cfg, reqW, reqH)
        videoCodec = enc.codec
        val outW = enc.width
        val outH = enc.height
        finalWidth = outW
        finalHeight = outH

        // Cria arquivo de saída no MediaStore (Movies/Argos)
        val fileName = RecordingConfig.buildFileName(cfg.container)
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, cfg.container.mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Argos")
            put(MediaStore.Video.Media.WIDTH, outW)
            put(MediaStore.Video.Media.HEIGHT, outH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
            ?: error("Não foi possível criar arquivo na Galeria")
        outputUri = uri
        val pfd = contentResolver.openFileDescriptor(uri, "rw")
            ?: error("Falha ao abrir arquivo de destino")
        outputPfd = pfd

        val muxerFmt = if (cfg.container == VideoContainer.WEBM) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
        } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        }
        muxer = MediaMuxer(pfd.fileDescriptor, muxerFmt)
        synchronized(muxerLock) {
            videoTrackIndex = -1
            audioTrackIndex = -1
            muxerStarted = false
            gotFirstVideoKeyFrame = false
        }

        val codecSurface: Surface = enc.codec.createInputSurface()
        enc.codec.start()
        startMonoNs = System.nanoTime()

        val displaySurface: Surface
        val vdWidth: Int
        val vdHeight: Int
        if (pixelRegion != null) {
            val cropper = GlSurfaceCropper(
                encoderInputSurface = codecSurface,
                fullWidth = screenW,
                fullHeight = screenH,
                outWidth = outW,
                outHeight = outH,
                crop = crop,
                isPaused = { paused },
                presentationTimeNs = { (System.nanoTime() - startMonoNs - totalPausedNs).coerceAtLeast(0L) },
            )
            glCropper = cropper
            displaySurface = cropper.prepareInputSurface()
            vdWidth = screenW
            vdHeight = screenH
        } else {
            displaySurface = codecSurface
            vdWidth = outW
            vdHeight = outH
        }

        virtualDisplay = proj.createVirtualDisplay(
            "ArgosCapture",
            vdWidth,
            vdHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            displaySurface,
            null,
            null,
        )

        // Configura áudio ANTES de drenar vídeo
        val wantAudio = cfg.captureSystemAudio || cfg.captureMicrophone
        expectAudio = wantAudio && setupAudioEncoder(cfg)

        videoDrainThread = thread(name = "argos-video-drain") {
            drainCodec(enc.codec, isVideo = true)
        }

        if (expectAudio) {
            audioThread = thread(name = "argos-audio-pipeline") {
                runAudioLoop(proj, cfg)
            }
            // Watchdog: se o áudio não entregar formato em 1,5 s, inicia somente vídeo sem travar o arquivo
            watchdogJob = scope.launch {
                delay(1500)
                synchronized(muxerLock) {
                    if (!muxerStarted && videoTrackIndex >= 0 && audioTrackIndex < 0) {
                        expectAudio = false
                        tryStartMuxerLocked()
                    }
                }
            }
        }

        val areaTag = if (pixelRegion != null) "Área ${outW}×${outH}" else "Tela ${outW}×${outH}"
        val encTag = "${enc.mime.substringAfter('/')} · ${enc.fps} fps · $areaTag"
        RecordingController.setStats(
            RecordingStats(
                state = RecordingState.RECORDING,
                activeEncoderLabel = encTag,
                outputPath = fileName,
            ),
        )
        updateNotification("Gravando $areaTag", isRecording = true, isPaused = false)

        timerJob = scope.launch {
            var accMs = 0L
            var last = System.currentTimeMillis()
            while (isActive && !stopping.get()) {
                val now = System.currentTimeMillis()
                if (!paused) accMs += (now - last)
                last = now
                finalDurationMs = accMs
                val bytes = runCatching { outputPfd?.statSize ?: 0L }.getOrDefault(0L)
                RecordingController.setStats(
                    RecordingController.stats.value.copy(
                        state = if (paused) RecordingState.PAUSED else RecordingState.RECORDING,
                        elapsedMs = accMs,
                        fileSizeBytes = bytes,
                    ),
                )
                updateNotification(
                    "${if (paused) "Pausado" else "Gravando"} · ${Formatters.timerFull(accMs)}",
                    isRecording = true,
                    isPaused = paused,
                )
                delay(500)
            }
        }
    }

    private fun alignDown(value: Int, alignment: Int): Int {
        val a = alignment.coerceAtLeast(2)
        return ((value / a) * a).coerceAtLeast(a * 4)
    }

    private fun fitToCapabilities(
        caps: MediaCodecInfo.VideoCapabilities?,
        reqW: Int,
        reqH: Int,
        reqFps: Int,
    ): Triple<Int, Int, Int> {
        val alignW = maxOf(16, caps?.widthAlignment ?: 16)
        val alignH = maxOf(16, caps?.heightAlignment ?: 16)
        var w = alignDown(reqW, alignW)
        var h = alignDown(reqH, alignH)
        var fps = reqFps

        if (caps == null) return Triple(w, h, fps)

        // Reduz proporcionalmente se o aparelho não suportar a resolução/FPS solicitados em hardware
        val scales = listOf(1.0, 0.85, 0.75, 0.65, 0.5)
        for (s in scales) {
            val cw = alignDown((reqW * s).roundToInt(), alignW)
            val ch = alignDown((reqH * s).roundToInt(), alignH)
            if (caps.areSizeAndRateSupported(cw, ch, fps.toDouble())) {
                return Triple(cw, ch, fps)
            }
        }
        if (fps > 30) {
            fps = 30
            for (s in scales) {
                val cw = alignDown((reqW * s).roundToInt(), alignW)
                val ch = alignDown((reqH * s).roundToInt(), alignH)
                if (caps.areSizeAndRateSupported(cw, ch, fps.toDouble())) {
                    return Triple(cw, ch, fps)
                }
            }
        }
        w = alignDown(w.coerceIn(caps.supportedWidths.lower, caps.supportedWidths.upper), alignW)
        h = alignDown(h.coerceIn(caps.supportedHeights.lower, caps.supportedHeights.upper), alignH)
        return Triple(w, h, fps)
    }

    private fun createVideoEncoder(cfg: RecordingConfig, reqW: Int, reqH: Int): ConfiguredVideoEncoder {
        val mimesToTry = when (cfg.container) {
            VideoContainer.WEBM -> listOf(MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
            else -> when (cfg.videoCodec) {
                VideoCodec.HEVC -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
                else -> listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
        }
        var lastErr: Throwable? = null
        for (mime in mimesToTry) {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createEncoderByType(mime)
                val vCaps = runCatching { codec.codecInfo.getCapabilitiesForType(mime).videoCapabilities }.getOrNull()
                val (w, h, fps) = fitToCapabilities(vCaps, reqW, reqH, cfg.fps)
                val bitrate = cfg.quality.targetVideoBitrateBps(w, h, fps, cfg.videoCodec)
                val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    // Mantém quadros fluindo mesmo com a tela estática (evita vídeos congelados!)
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return ConfiguredVideoEncoder(codec, mime, w, h, fps)
            } catch (t: Throwable) {
                runCatching { codec?.release() }
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Nenhum codificador de vídeo compatível encontrado")
    }

    private fun setupAudioEncoder(cfg: RecordingConfig): Boolean {
        val mime = if (cfg.container == VideoContainer.WEBM) {
            MediaFormat.MIMETYPE_AUDIO_OPUS
        } else {
            MediaFormat.MIMETYPE_AUDIO_AAC
        }
        return runCatching {
            val fmt = MediaFormat.createAudioFormat(mime, AUDIO_RATE, 2).apply {
                if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                }
                setInteger(MediaFormat.KEY_BIT_RATE, cfg.quality.audioBitrateKbps * 1000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val codec = MediaCodec.createEncoderByType(mime)
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            audioCodec = codec
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun runAudioLoop(proj: MediaProjection, cfg: RecordingConfig) {
        val codec = audioCodec ?: return
        val minBuf = AudioRecord.getMinBufferSize(
            AUDIO_RATE,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val sysRec: AudioRecord? = if (cfg.captureSystemAudio) {
            runCatching {
                val capCfg = AudioPlaybackCaptureConfiguration.Builder(proj)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val fmt = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build()
                AudioRecord.Builder()
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(capCfg)
                    .build()
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            }.getOrNull()
        } else null

        val micRec: AudioRecord? = if (cfg.captureMicrophone) {
            runCatching {
                val fmt = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build()
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            }.getOrNull()
        } else null

        if (sysRec == null && micRec == null) {
            synchronized(muxerLock) {
                expectAudio = false
                tryStartMuxerLocked()
            }
            return
        }

        val drainThread = thread(name = "argos-audio-drain") { drainCodec(codec, isVideo = false) }
        val chunkFrames = 1024 // Alinhado exatamente a 1 quadro AAC-LC (21,33 ms @ 48 kHz)
        val chunkShorts = chunkFrames * 2
        val sysRing = PcmShortRing()
        val micRing = PcmShortRing()
        val producersAlive = AtomicBoolean(true)

        // Threads produtoras paralelas: garante que áudio interno e microfone nunca se bloqueiem
        val sysThread = sysRec?.let { rec ->
            thread(name = "argos-audio-sys") {
                val tmp = ShortArray(chunkShorts)
                runCatching { rec.startRecording() }
                while (producersAlive.get() && !stopping.get()) {
                    val n = rec.read(tmp, 0, tmp.size)
                    if (n > 0 && !paused) sysRing.write(tmp, n)
                    else if (n <= 0) Thread.sleep(5)
                }
                runCatching { rec.stop(); rec.release() }
            }
        }
        val micThread = micRec?.let { rec ->
            thread(name = "argos-audio-mic") {
                val tmp = ShortArray(chunkShorts)
                runCatching { rec.startRecording() }
                while (producersAlive.get() && !stopping.get()) {
                    val n = rec.read(tmp, 0, tmp.size)
                    if (n > 0 && !paused) micRing.write(tmp, n)
                    else if (n <= 0) Thread.sleep(5)
                }
                runCatching { rec.stop(); rec.release() }
            }
        }

        val sysBuf = ShortArray(chunkShorts)
        val micBuf = ShortArray(chunkShorts)
        val mixBytes = ByteArray(chunkShorts * 2)
        val silenceBytes = ByteArray(chunkShorts * 2)
        val sysGain = cfg.systemAudioVolume
        val micGain = cfg.microphoneVolume
        var totalAudioFrames = 0L

        try {
            // Alimenta quadros silenciosos até o encoder de áudio emitir INFO_OUTPUT_FORMAT_CHANGED (geralmente 1-2 quadros)
            var primeFrames = 0L
            var primeTries = 0
            while (audioTrackIndex < 0 && !stopping.get() && primeTries < 40) {
                feedAudioBytes(codec, silenceBytes, (primeFrames * 1_000_000L) / AUDIO_RATE)
                primeFrames += chunkFrames
                primeTries++
                Thread.sleep(10)
            }
            totalAudioFrames = primeFrames

            var nextTickNs = System.nanoTime()
            val stepNs = (chunkFrames.toLong() * 1_000_000_000L) / AUDIO_RATE // 21,333 ms
            while (!stopping.get()) {
                nextTickNs += stepNs
                val waitMs = (nextTickNs - System.nanoTime()) / 1_000_000L
                if (waitMs > 1) Thread.sleep(waitMs)
                else if (waitMs < -200) nextTickNs = System.nanoTime()

                if (paused) {
                    sysRing.clear()
                    micRing.clear()
                    continue
                }
                if (!muxerStarted || !gotFirstVideoKeyFrame) {
                    sysRing.clear()
                    micRing.clear()
                    continue
                }

                sysRing.read(sysBuf, chunkShorts)
                micRing.read(micBuf, chunkShorts)
                for (i in 0 until chunkShorts) {
                    val v = (sysBuf[i] * sysGain + micBuf[i] * micGain)
                        .roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    mixBytes[i * 2] = (v and 0xFF).toByte()
                    mixBytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
                }
                val ptsUs = (totalAudioFrames * 1_000_000L) / AUDIO_RATE
                totalAudioFrames += chunkFrames
                feedAudioBytes(codec, mixBytes, ptsUs)
            }

            val eosIdx = codec.dequeueInputBuffer(50_000)
            if (eosIdx >= 0) {
                codec.queueInputBuffer(
                    eosIdx,
                    0,
                    0,
                    (totalAudioFrames * 1_000_000L) / AUDIO_RATE,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
            }
        } catch (_: Throwable) {
        } finally {
            producersAlive.set(false)
            runCatching { sysThread?.join(1500) }
            runCatching { micThread?.join(1500) }
            runCatching { drainThread.join(2500) }
        }
    }

    private fun feedAudioBytes(codec: MediaCodec, data: ByteArray, ptsUs: Long) {
        var off = 0
        while (off < data.size && !stopping.get()) {
            val idx = codec.dequeueInputBuffer(15_000)
            if (idx < 0) return
            val inBuf = codec.getInputBuffer(idx) ?: return
            inBuf.clear()
            val n = minOf(data.size - off, inBuf.capacity())
            inBuf.put(data, off, n)
            codec.queueInputBuffer(idx, 0, n, ptsUs, 0)
            off += n
        }
    }

    /** Deve ser chamado sempre dentro de synchronized(muxerLock). */
    private fun tryStartMuxerLocked() {
        if (muxerStarted) return
        val m = muxer ?: return
        val ready = videoTrackIndex >= 0 && (!expectAudio || audioTrackIndex >= 0)
        if (!ready) return
        m.start()
        muxerStarted = true
        // Força imediatamente um keyframe IDR para que o frame #0 do vídeo seja sempre reproduzível!
        runCatching {
            videoCodec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        }
    }

    private fun drainCodec(codec: MediaCodec, isVideo: Boolean) {
        val info = MediaCodec.BufferInfo()
        var firstRawPtsUs = -1L
        var lastPtsUs = -1L
        var syncRequested = false

        while (true) {
            val outIdx = runCatching { codec.dequeueOutputBuffer(info, 25_000) }.getOrDefault(-99)
            if (outIdx == -99) break
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (stopping.get() && !isVideo) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        val m = muxer ?: return
                        if (!muxerStarted) {
                            val track = m.addTrack(codec.outputFormat)
                            if (isVideo) videoTrackIndex = track else audioTrackIndex = track
                            tryStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    val buf = codec.getOutputBuffer(outIdx)
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (buf != null && info.size > 0 && !isConfig && !(isVideo && paused)) {
                        synchronized(muxerLock) {
                            val track = if (isVideo) videoTrackIndex else audioTrackIndex
                            if (muxerStarted && track >= 0) {
                                if (isVideo) {
                                    // Garante que o primeiro quadro gravado seja sempre um keyframe IDR em PTS = 0
                                    if (!gotFirstVideoKeyFrame) {
                                        val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                        if (!isKey) {
                                            if (!syncRequested) {
                                                syncRequested = true
                                                runCatching {
                                                    codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                                                }
                                            }
                                            // Descarta P-frames anteriores ao primeiro keyframe
                                            runCatching { codec.releaseOutputBuffer(outIdx, false) }
                                            continue
                                        }
                                        gotFirstVideoKeyFrame = true
                                        firstRawPtsUs = info.presentationTimeUs
                                    }
                                    val relUs = (info.presentationTimeUs - firstRawPtsUs - (totalPausedNs / 1000L)).coerceAtLeast(0L)
                                    val safePts = if (lastPtsUs < 0L) 0L else maxOf(lastPtsUs + 1_000L, relUs)
                                    lastPtsUs = safePts
                                    info.presentationTimeUs = safePts
                                    buf.position(info.offset)
                                    buf.limit(info.offset + info.size)
                                    if (runCatching { muxer?.writeSampleData(track, buf, info) }.isSuccess) {
                                        writtenVideoFrames++
                                    }
                                } else if (gotFirstVideoKeyFrame) {
                                    // Rebasa o áudio para começar em 0 us alinhado ao keyframe inicial de vídeo
                                    if (firstRawPtsUs < 0L) firstRawPtsUs = info.presentationTimeUs
                                    val relUs = (info.presentationTimeUs - firstRawPtsUs).coerceAtLeast(0L)
                                    val safePts = if (lastPtsUs < 0L) 0L else maxOf(lastPtsUs + 1L, relUs)
                                    lastPtsUs = safePts
                                    info.presentationTimeUs = safePts
                                    buf.position(info.offset)
                                    buf.limit(info.offset + info.size)
                                    runCatching { muxer?.writeSampleData(track, buf, info) }
                                }
                            }
                        }
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun togglePause(wantPause: Boolean) {
        if (stopping.get() || paused == wantPause) return
        if (wantPause) {
            paused = true
            pauseStartedNs = System.nanoTime()
        } else {
            if (pauseStartedNs > 0L) {
                totalPausedNs += (System.nanoTime() - pauseStartedNs)
                pauseStartedNs = 0L
            }
            paused = false
            runCatching {
                videoCodec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
            }
        }
        RecordingController.setStats(
            RecordingController.stats.value.copy(state = if (paused) RecordingState.PAUSED else RecordingState.RECORDING),
        )
    }

    private fun finishSession() {
        if (!stopping.compareAndSet(false, true)) return
        RecordingController.setStats(RecordingController.stats.value.copy(state = RecordingState.FINALIZING))
        scope.launch {
            timerJob?.cancel()
            watchdogJob?.cancel()
            runCatching { videoCodec?.signalEndOfInputStream() }
            runCatching { audioThread?.join(3000) }
            runCatching { videoDrainThread?.join(4000) }
            val savedName = RecordingController.stats.value.outputPath
            val ok = muxerStarted && writtenVideoFrames > 0L
            cleanup(keepFile = ok)
            RecordingController.setStats(RecordingStats(state = RecordingState.IDLE, outputPath = if (ok) savedName else null))
            if (ok && savedName != null) {
                RecordingController.postNotice("Vídeo salvo em Movies/Argos/$savedName")
            } else {
                RecordingController.postNotice("Gravação muito curta ou sem quadros capturados.")
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun cleanup(keepFile: Boolean) {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { glCropper?.close() }
        glCropper = null
        runCatching { videoCodec?.stop(); videoCodec?.release() }
        videoCodec = null
        runCatching { audioCodec?.stop(); audioCodec?.release() }
        audioCodec = null
        synchronized(muxerLock) {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            muxer = null
        }
        runCatching { projection?.stop() }
        projection = null
        runCatching { outputPfd?.close() }
        outputPfd = null
        outputUri?.let { uri ->
            if (keepFile) {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                    if (finalDurationMs > 0L) put(MediaStore.Video.Media.DURATION, finalDurationMs)
                    if (finalWidth > 0) put(MediaStore.Video.Media.WIDTH, finalWidth)
                    if (finalHeight > 0) put(MediaStore.Video.Media.HEIGHT, finalHeight)
                }
                runCatching { contentResolver.update(uri, done, null, null) }
            } else {
                runCatching { contentResolver.delete(uri, null, null) }
            }
        }
        outputUri = null
    }

    private fun readDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            val dpi = resources.displayMetrics.densityDpi
            Triple(b.width(), b.height(), dpi)
        } else {
            @Suppress("DEPRECATION")
            val dm = DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL_ID, "Gravação de Tela Argos", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Controles e progresso da gravação de tela do Argos"
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(subtitle: String, isRecording: Boolean, isPaused: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_argos)
            .setContentTitle("Argos")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)

        if (isRecording) {
            val pauseAction = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            val pauseLabel = if (isPaused) "Retomar" else "Pausar"
            val pausePi = PendingIntent.getService(
                this, 1, Intent(this, ScreenRecordService::class.java).setAction(pauseAction),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val stopPi = PendingIntent.getService(
                this, 2, Intent(this, ScreenRecordService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, pauseLabel, pausePi)
            b.addAction(0, "Parar", stopPi)
        }
        return b.build()
    }

    private fun updateNotification(subtitle: String, isRecording: Boolean, isPaused: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(subtitle, isRecording, isPaused))
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        const val ACTION_START = "io.github.ald3b4r4n.argos.START"
        const val ACTION_PAUSE = "io.github.ald3b4r4n.argos.PAUSE"
        const val ACTION_RESUME = "io.github.ald3b4r4n.argos.RESUME"
        const val ACTION_STOP = "io.github.ald3b4r4n.argos.STOP"
        private const val CHANNEL_ID = "argos_record_channel"
        private const val NOTIF_ID = 4101
        private const val AUDIO_RATE = 48_000

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ScreenRecordService::class.java).setAction(ACTION_START))
        }

        fun pause(context: Context) {
            context.startService(Intent(context, ScreenRecordService::class.java).setAction(ACTION_PAUSE))
        }

        fun resume(context: Context) {
            context.startService(Intent(context, ScreenRecordService::class.java).setAction(ACTION_RESUME))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ScreenRecordService::class.java).setAction(ACTION_STOP))
        }
    }
}
