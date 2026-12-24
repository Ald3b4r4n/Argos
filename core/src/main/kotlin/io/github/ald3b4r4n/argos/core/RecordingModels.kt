package io.github.ald3b4r4n.argos.core

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Contêineres de vídeo suportados pelo Argos. */
enum class VideoContainer(
    val extension: String,
    val label: String,
    val subtitle: String,
    val mimeType: String,
    val crashSafe: Boolean,
    val androidSupported: Boolean,
    val defaultVideoCodec: VideoCodec,
    val defaultAudioCodec: AudioCodec,
) {
    MP4(
        extension = "mp4",
        label = "MP4",
        subtitle = "Universal (H.264 / HEVC) · compatível com tudo",
        mimeType = "video/mp4",
        crashSafe = true, // MP4 fragmentado (estilo Hybrid MP4 do OBS)
        androidSupported = true,
        defaultVideoCodec = VideoCodec.H264,
        defaultAudioCodec = AudioCodec.AAC,
    ),
    MKV(
        extension = "mkv",
        label = "MKV",
        subtitle = "Matroska · à prova de quedas, ideal para gravações longas",
        mimeType = "video/x-matroska",
        crashSafe = true,
        androidSupported = false,
        defaultVideoCodec = VideoCodec.H264,
        defaultAudioCodec = AudioCodec.AAC,
    ),
    WEBM(
        extension = "webm",
        label = "WebM",
        subtitle = "VP9 + Opus · leve e aberto para web e Discord",
        mimeType = "video/webm",
        crashSafe = true,
        androidSupported = true,
        defaultVideoCodec = VideoCodec.VP9,
        defaultAudioCodec = AudioCodec.OPUS,
    ),
    MOV(
        extension = "mov",
        label = "MOV",
        subtitle = "QuickTime · ideal para editores de vídeo profissionais",
        mimeType = "video/quicktime",
        crashSafe = true,
        androidSupported = false,
        defaultVideoCodec = VideoCodec.H264,
        defaultAudioCodec = AudioCodec.AAC,
    );

    fun supportedVideoCodecs(isAndroid: Boolean): List<VideoCodec> = when (this) {
        MP4 -> if (isAndroid) listOf(VideoCodec.H264, VideoCodec.HEVC) else listOf(VideoCodec.H264, VideoCodec.HEVC)
        MKV -> listOf(VideoCodec.H264, VideoCodec.HEVC, VideoCodec.VP9)
        WEBM -> listOf(VideoCodec.VP9)
        MOV -> listOf(VideoCodec.H264, VideoCodec.HEVC)
    }

    fun supportedAudioCodecs(): List<AudioCodec> = when (this) {
        WEBM -> listOf(AudioCodec.OPUS)
        MKV -> listOf(AudioCodec.AAC, AudioCodec.OPUS, AudioCodec.FLAC)
        MP4, MOV -> listOf(AudioCodec.AAC)
    }
}

enum class VideoCodec(val label: String, val shortLabel: String, val androidMime: String) {
    H264("H.264 (AVC)", "H.264", "video/avc"),
    HEVC("H.265 (HEVC)", "HEVC", "video/hevc"),
    VP9("VP9 (Aberto)", "VP9", "video/x-vnd.on2.vp9"),
}

enum class AudioCodec(val label: String, val ffmpegName: String, val androidMime: String) {
    AAC("AAC", "aac", "audio/mp4a-latm"),
    OPUS("Opus", "libopus", "audio/opus"),
    FLAC("FLAC (Lossless)", "flac", "audio/flac"),
}

/** Perfis de qualidade calibrados para boa nitidez em texto, jogos e tutoriais. */
enum class QualityPreset(
    val label: String,
    val description: String,
    val crfX264: Int,
    val crfX265: Int,
    val crfVp9: Int,
    val qpHw: Int,
    val baseBitrateKbps1080p30: Int,
    val audioBitrateKbps: Int,
) {
    ULTRA(
        label = "Ultra",
        description = "Quase sem perdas · ótimo para edição e jogos",
        crfX264 = 16,
        crfX265 = 18,
        crfVp9 = 20,
        qpHw = 18,
        baseBitrateKbps1080p30 = 20_000,
        audioBitrateKbps = 256,
    ),
    HIGH(
        label = "Alta",
        description = "Nítido e equilibrado · recomendado",
        crfX264 = 20,
        crfX265 = 22,
        crfVp9 = 26,
        qpHw = 22,
        baseBitrateKbps1080p30 = 12_000,
        audioBitrateKbps = 192,
    ),
    BALANCED(
        label = "Equilibrada",
        description = "Boa qualidade com arquivos menores",
        crfX264 = 23,
        crfX265 = 25,
        crfVp9 = 30,
        qpHw = 25,
        baseBitrateKbps1080p30 = 8_000,
        audioBitrateKbps = 160,
    ),
    COMPACT(
        label = "Compacta",
        description = "Leve para compartilhar rápido",
        crfX264 = 27,
        crfX265 = 29,
        crfVp9 = 35,
        qpHw = 29,
        baseBitrateKbps1080p30 = 4_500,
        audioBitrateKbps = 128,
    );

    /** Calcula bitrate alvo (bps) proporcional à área e taxa de quadros. */
    fun targetVideoBitrateBps(width: Int, height: Int, fps: Int, codec: VideoCodec): Int {
        val areaFactor = (width.toLong() * height.toLong()).toDouble() / (1920.0 * 1080.0)
        val fpsFactor = when {
            fps >= 60 -> 1.45
            fps >= 48 -> 1.25
            else -> 1.0
        }
        val codecEfficiency = when (codec) {
            VideoCodec.H264 -> 1.0
            VideoCodec.HEVC -> 0.72
            VideoCodec.VP9 -> 0.75
        }
        val kbps = (baseBitrateKbps1080p30 * areaFactor.coerceIn(0.25, 4.0) * fpsFactor * codecEfficiency).toInt()
        return kbps.coerceIn(1_500, 60_000) * 1000
    }
}

enum class ResolutionPreset(val label: String, val maxLongSide: Int?, val maxShortSide: Int?) {
    NATIVE("Nativa", null, null),
    UHD_4K("4K (2160p)", 3840, 2160),
    QHD_1440P("1440p", 2560, 1440),
    FHD_1080P("1080p", 1920, 1080),
    HD_720P("720p", 1280, 720),
    SD_480P("480p", 854, 480);

    /**
     * Calcula dimensões finais pares (múltiplas de 2) preservando a proporção da fonte.
     * Encoders YUV420 (H.264/HEVC/VP9) exigem largura e altura pares.
     */
    fun resolveDimensions(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        val sw = sourceWidth.coerceAtLeast(16)
        val sh = sourceHeight.coerceAtLeast(16)
        val maxL = maxLongSide ?: return even(sw) to even(sh)
        val maxS = maxShortSide ?: return even(sw) to even(sh)
        val landscape = sw >= sh
        val limitW = if (landscape) maxL else maxS
        val limitH = if (landscape) maxS else maxL
        val scale = minOf(1.0, limitW.toDouble() / sw.toDouble(), limitH.toDouble() / sh.toDouble())
        val outW = even((sw * scale).toInt())
        val outH = even((sh * scale).toInt())
        return outW to outH
    }

    companion object {
        fun even(v: Int): Int = (v.coerceAtLeast(16) / 2) * 2
    }
}

enum class CaptureSourceType(val label: String) {
    MONITOR("Monitor"),
    WINDOW("Janela"),
    REGION("Região"),
}

data class CaptureRegion(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    fun normalized(): CaptureRegion = CaptureRegion(
        x = x,
        y = y,
        width = ResolutionPreset.even(width.coerceAtLeast(64)),
        height = ResolutionPreset.even(height.coerceAtLeast(64)),
    )
}

/** Retângulo normalizado (0f..1f) para recorte de área específica da tela (usado no Android e em presets). */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    fun sanitized(): NormalizedCropRect {
        val l = left.coerceIn(0f, 0.9f)
        val t = top.coerceIn(0f, 0.9f)
        val r = right.coerceIn(l + 0.1f, 1f)
        val b = bottom.coerceIn(t + 0.1f, 1f)
        return NormalizedCropRect(l, t, r, b)
    }

    val isFullScreen: Boolean
        get() = left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f

    fun toPixelRegion(screenWidth: Int, screenHeight: Int): CaptureRegion {
        val s = sanitized()
        val x = (s.left * screenWidth).toInt().coerceIn(0, (screenWidth - 64).coerceAtLeast(0))
        val y = (s.top * screenHeight).toInt().coerceIn(0, (screenHeight - 64).coerceAtLeast(0))
        val w = ((s.right - s.left) * screenWidth).toInt().coerceIn(64, screenWidth - x)
        val h = ((s.bottom - s.top) * screenHeight).toInt().coerceIn(64, screenHeight - y)
        return CaptureRegion(x, y, w, h).normalized()
    }
}

enum class HardwareEncoder(val label: String, val shortLabel: String, val isGpu: Boolean) {
    AUTO("Automático (GPU se disponível)", "Auto", true),
    AMD_AMF("AMD AMF (GPU)", "AMD AMF", true),
    NVIDIA_NVENC("NVIDIA NVENC (GPU)", "NVENC", true),
    INTEL_QSV("Intel QuickSync (GPU)", "Intel QSV", true),
    SOFTWARE("Software CPU (x264 / x265 / VP9)", "CPU", false),
}

enum class RecordingState {
    IDLE,
    COUNTDOWN,
    RECORDING,
    PAUSED,
    FINALIZING,
    ERROR,
}

data class RecordingStats(
    val state: RecordingState = RecordingState.IDLE,
    val countdownRemainingSec: Int = 0,
    val elapsedMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val currentFps: Double = 0.0,
    val activeEncoderLabel: String = "",
    val outputPath: String? = null,
    val errorMessage: String? = null,
)

data class RecordingItem(
    val id: String,
    val fileName: String,
    val pathOrUri: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val createdAtMs: Long,
    val extension: String,
    val width: Int = 0,
    val height: Int = 0,
)

data class RecordingConfig(
    val container: VideoContainer = VideoContainer.MP4,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val audioCodec: AudioCodec = AudioCodec.AAC,
    val resolution: ResolutionPreset = ResolutionPreset.NATIVE,
    val fps: Int = 60,
    val quality: QualityPreset = QualityPreset.HIGH,
    val encoder: HardwareEncoder = HardwareEncoder.AUTO,
    val captureCursor: Boolean = true,
    val captureSystemAudio: Boolean = true,
    val captureMicrophone: Boolean = false,
    val systemAudioVolume: Float = 1.0f,
    val microphoneVolume: Float = 1.0f,
    val countdownSeconds: Int = 3,
    val outputDirectory: String = "",
) {
    /** Garante coerência entre contêiner, codec de vídeo e codec de áudio. */
    fun sanitized(isAndroid: Boolean = false): RecordingConfig {
        val safeContainer = if (isAndroid && !container.androidSupported) VideoContainer.MP4 else container
        val validVideo = safeContainer.supportedVideoCodecs(isAndroid)
        val safeVideo = if (videoCodec in validVideo) videoCodec else safeContainer.defaultVideoCodec
        val validAudio = safeContainer.supportedAudioCodecs()
        val safeAudio = if (audioCodec in validAudio) audioCodec else safeContainer.defaultAudioCodec
        return copy(
            container = safeContainer,
            videoCodec = safeVideo,
            audioCodec = safeAudio,
            fps = fps.coerceIn(15, 60),
            systemAudioVolume = systemAudioVolume.coerceIn(0f, 1.5f),
            microphoneVolume = microphoneVolume.coerceIn(0f, 1.5f),
            countdownSeconds = countdownSeconds.coerceIn(0, 10),
        )
    }

    /** Estimativa de consumo em bytes por minuto. */
    fun estimatedBytesPerMinute(sourceWidth: Int, sourceHeight: Int): Long {
        val (w, h) = resolution.resolveDimensions(sourceWidth, sourceHeight)
        val vBps = quality.targetVideoBitrateBps(w, h, fps, videoCodec).toLong()
        val aBps = if (captureSystemAudio || captureMicrophone) quality.audioBitrateKbps.toLong() * 1000L else 0L
        return ((vBps + aBps) / 8L) * 60L
    }

    companion object {
        private val FILE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

        fun buildFileName(container: VideoContainer, now: LocalDateTime = LocalDateTime.now()): String =
            "Argos_${now.format(FILE_TIME_FMT)}.${container.extension}"

        fun buildScreenshotName(now: LocalDateTime = LocalDateTime.now()): String =
            "Argos_Screenshot_${now.format(FILE_TIME_FMT)}.png"
    }
}
