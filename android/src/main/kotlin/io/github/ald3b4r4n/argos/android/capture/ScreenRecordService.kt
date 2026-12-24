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
    private val _config = MutableStateFlow(RecordingConfig(fps = 60).sanitized(isAndroid = true))
    val config: StateFlow<RecordingConfig> = _config.asStateFlow()

    private val _cropRect = MutableStateFlow(NormalizedCropRect())
    val cropRect: StateFlow<NormalizedCropRect> = _cropRect.asStateFlow()

    private val _stats = MutableStateFlow(RecordingStats())
    val stats: StateFlow<RecordingStats> = _stats.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    // Intent de permissão do MediaProjection mantido apenas em memória durante a inicialização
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

/**
 * Serviço em primeiro plano responsável pela captura real de tela (tela inteira ou região recortada via OpenGL ES),
 * mixagem de áudio interno + microfone e codificação de vídeo em MP4 (H.264/HEVC) ou WebM (VP9/Opus).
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

    private var videoDrainThread: Thread? = null
    private var audioThread: Thread? = null
    private var timerJob: Job? = null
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
        totalPausedNs = 0L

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
                // Contagem regressiva opcional antes de começar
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
        val (outW, outH) = cfg.resolution.resolveDimensions(baseW, baseH)

        // Cria destino no MediaStore (Movies/Argos)
        val fileName = RecordingConfig.buildFileName(cfg.container)
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, cfg.container.mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Argos")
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
        videoTrackIndex = -1
        audioTrackIndex = -1
        muxerStarted = false

        // Configura MediaCodec de vídeo com fallback seguro de codec
        val (vCodec, resolvedMime) = createVideoEncoder(cfg, outW, outH)
        videoCodec = vCodec
        val codecSurface: Surface = vCodec.createInputSurface()
        vCodec.start()

        startMonoNs = System.nanoTime()

        // Se o usuário selecionou uma área específica, passa pelo GlSurfaceCropper (OpenGL ES 2.0)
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

        // Áudio (Interno + Microfone)
        val wantAudio = cfg.captureSystemAudio || cfg.captureMicrophone
        expectAudio = wantAudio && setupAudioEncoder(cfg)

        // Thread de drenagem do vídeo
        videoDrainThread = thread(name = "argos-video-drain") {
            drainCodec(vCodec, isVideo = true)
        }

        // Thread de captura + mixagem de áudio
        if (expectAudio) {
            audioThread = thread(name = "argos-audio-pipeline") {
                runAudioLoop(proj, cfg)
            }
        }

        val areaTag = if (pixelRegion != null) "Área ${outW}×${outH}" else "Tela ${outW}×${outH}"
        val encTag = "${resolvedMime.substringAfter('/')} · $areaTag"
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

    private fun createVideoEncoder(cfg: RecordingConfig, width: Int, height: Int): Pair<MediaCodec, String> {
        val mimesToTry = when (cfg.container) {
            VideoContainer.WEBM -> listOf(MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
            else -> when (cfg.videoCodec) {
                VideoCodec.HEVC -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
                else -> listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
        }
        val bitrate = cfg.quality.targetVideoBitrateBps(width, height, cfg.fps, cfg.videoCodec)
        var lastErr: Throwable? = null
        for (mime in mimesToTry) {
            try {
                val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                val codec = MediaCodec.createEncoderByType(mime)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return codec to mime
            } catch (t: Throwable) {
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
            expectAudio = false
            return
        }

        val drainThread = thread(name = "argos-audio-drain") { drainCodec(codec, isVideo = false) }
        val chunkShorts = 960 * 2 // 20 ms @ 48 kHz estéreo
        val sysBuf = ShortArray(chunkShorts)
        val micBuf = ShortArray(chunkShorts)
        val mixBytes = ByteArray(chunkShorts * 2)
        val sysGain = cfg.systemAudioVolume
        val micGain = cfg.microphoneVolume
        var totalAudioSamples = 0L

        try {
            sysRec?.startRecording()
            micRec?.startRecording()
            while (!stopping.get()) {
                val nSys = sysRec?.read(sysBuf, 0, chunkShorts) ?: 0
                val nMic = micRec?.read(micBuf, 0, chunkShorts) ?: 0
                if (paused) continue
                val n = maxOf(nSys, nMic)
                if (n <= 0) continue

                for (i in 0 until n) {
                    val s = if (i < nSys) sysBuf[i] * sysGain else 0f
                    val m = if (i < nMic) micBuf[i] * micGain else 0f
                    val v = (s + m).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    mixBytes[i * 2] = (v and 0xFF).toByte()
                    mixBytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
                }
                val ptsUs = (totalAudioSamples * 1_000_000L) / AUDIO_RATE
                totalAudioSamples += (n / 2)

                val idx = codec.dequeueInputBuffer(15_000)
                if (idx >= 0) {
                    val inBuf = codec.getInputBuffer(idx)
                    if (inBuf != null) {
                        inBuf.clear()
                        val bytesToCopy = minOf(n * 2, inBuf.capacity())
                        inBuf.put(mixBytes, 0, bytesToCopy)
                        codec.queueInputBuffer(idx, 0, bytesToCopy, ptsUs, 0)
                    }
                }
            }
            val eosIdx = codec.dequeueInputBuffer(50_000)
            if (eosIdx >= 0) {
                codec.queueInputBuffer(eosIdx, 0, 0, (totalAudioSamples * 1_000_000L) / AUDIO_RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { sysRec?.stop(); sysRec?.release() }
            runCatching { micRec?.stop(); micRec?.release() }
            runCatching { drainThread.join(2500) }
        }
    }

    private fun drainCodec(codec: MediaCodec, isVideo: Boolean) {
        val info = MediaCodec.BufferInfo()
        var lastPtsUs = -1L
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
                            val ready = videoTrackIndex >= 0 && (!expectAudio || audioTrackIndex >= 0)
                            if (ready) {
                                m.start()
                                muxerStarted = true
                            }
                        }
                    }
                }
                outIdx >= 0 -> {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (!(isVideo && paused)) {
                            synchronized(muxerLock) {
                                val track = if (isVideo) videoTrackIndex else audioTrackIndex
                                if (muxerStarted && track >= 0) {
                                    // Ajusta PTS descontando pausas e garantindo monotonicidade
                                    val adjPts = if (isVideo && glCropper == null) {
                                        (info.presentationTimeUs - (totalPausedNs / 1000L)).coerceAtLeast(0L)
                                    } else {
                                        info.presentationTimeUs
                                    }
                                    val safePts = if (adjPts <= lastPtsUs) lastPtsUs + 1 else adjPts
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
            runCatching { videoCodec?.signalEndOfInputStream() }
            runCatching { audioThread?.join(3000) }
            runCatching { videoDrainThread?.join(4000) }
            val savedName = RecordingController.stats.value.outputPath
            cleanup(keepFile = muxerStarted)
            RecordingController.setStats(RecordingStats(state = RecordingState.IDLE, outputPath = savedName))
            if (muxerStarted && savedName != null) {
                RecordingController.postNotice("Vídeo salvo em Movies/Argos/$savedName")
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
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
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
