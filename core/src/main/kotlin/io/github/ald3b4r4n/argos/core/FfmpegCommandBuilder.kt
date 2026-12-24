package io.github.ald3b4r4n.argos.core

/**
 * Constrói a linha de comando do FFmpeg para codificação e muxagem de alta qualidade no Windows.
 *
 * Inspirado nas práticas observadas na análise do OBS Studio (obs-ffmpeg.dll / obs-ffmpeg-mux.exe):
 * - Cores precisas BT.709 em yuv420p para compatibilidade universal;
 * - MP4 fragmentado à prova de queda (+frag_keyframe+empty_moov+default_base_moof);
 * - Aceleração por GPU automática (AMD AMF, NVIDIA NVENC, Intel QSV) com fallback x264/x265/VP9;
 * - Intervalo de keyframes consistente (2 segundos) para seek instantâneo em editores e players.
 */
object FfmpegCommandBuilder {

    data class PipelineSpec(
        val ffmpegExecutable: String,
        val videoPipePath: String,
        val audioPipePath: String?,
        val captureWidth: Int,
        val captureHeight: Int,
        val config: RecordingConfig,
        val resolvedEncoder: HardwareEncoder,
        val outputPath: String,
        val audioSampleRate: Int = 48_000,
        val audioChannels: Int = 2,
    )

    data class BuiltCommand(
        val args: List<String>,
        val encoderName: String,
        val outputWidth: Int,
        val outputHeight: Int,
    )

    fun build(spec: PipelineSpec): BuiltCommand {
        val cfg = spec.config.sanitized(isAndroid = false)
        val srcW = ResolutionPreset.even(spec.captureWidth)
        val srcH = ResolutionPreset.even(spec.captureHeight)
        val (outW, outH) = cfg.resolution.resolveDimensions(srcW, srcH)
        val keyInt = (cfg.fps * 2).coerceIn(30, 120)

        val args = mutableListOf(
            spec.ffmpegExecutable,
            "-y",
            "-hide_banner",
            "-loglevel", "warning",
            "-stats_period", "0.5",
            // Entrada 0: frames brutos BGRA enviados pelo motor nativo argos-capture via Named Pipe
            "-f", "rawvideo",
            "-pixel_format", "bgra",
            "-video_size", "${srcW}x${srcH}",
            "-framerate", cfg.fps.toString(),
            "-i", spec.videoPipePath,
        )

        val hasAudio = spec.audioPipePath != null && (cfg.captureSystemAudio || cfg.captureMicrophone)
        if (hasAudio) {
            args += listOf(
                // Entrada 1: PCM 16-bit estéreo 48 kHz já mixado (WASAPI loopback + microfone)
                "-f", "s16le",
                "-ar", spec.audioSampleRate.toString(),
                "-ac", spec.audioChannels.toString(),
                "-i", spec.audioPipePath!!,
            )
        }

        // Mapeamento explícito
        args += listOf("-map", "0:v:0")
        if (hasAudio) {
            args += listOf("-map", "1:a:0")
        }

        // Escala de alta qualidade (Lanczos) apenas quando necessário + garantia de saída yuv420p BT.709
        val filters = mutableListOf<String>()
        if (outW != srcW || outH != srcH) {
            filters += "scale=${outW}:${outH}:flags=lanczos"
        }
        filters += "format=yuv420p"
        args += listOf("-vf", filters.joinToString(","))

        // Taxa de quadros constante (CFR) na saída para compatibilidade com editores de vídeo
        args += listOf("-fps_mode", "cfr", "-r", cfg.fps.toString())

        // Metadados de cor BT.709 (padrão HD/FullHD/4K usado pelo OBS)
        args += listOf(
            "-color_primaries", "bt709",
            "-color_trc", "bt709",
            "-colorspace", "bt709",
            "-color_range", "tv",
        )

        // Codificador de vídeo
        val ffmpegVideoEncoder = selectFfmpegVideoEncoder(cfg.videoCodec, spec.resolvedEncoder)
        args += listOf("-c:v", ffmpegVideoEncoder)
        args += videoEncoderParams(ffmpegVideoEncoder, cfg, outW, outH, keyInt)

        // Codificador de áudio
        if (hasAudio) {
            args += listOf("-c:a", cfg.audioCodec.ffmpegName)
            when (cfg.audioCodec) {
                AudioCodec.AAC -> args += listOf("-b:a", "${cfg.quality.audioBitrateKbps}k", "-ar", spec.audioSampleRate.toString())
                AudioCodec.OPUS -> args += listOf("-b:a", "${cfg.quality.audioBitrateKbps}k", "-vbr", "on", "-application", "audio")
                AudioCodec.FLAC -> args += listOf("-compression_level", "5")
            }
            // Mantém sincronismo A/V suave caso haja leve variação de relógio do sistema
            args += listOf("-af", "aresample=async=1:first_pts=0")
        }

        // Opções do contêiner (MP4/MOV fragmentado à prova de queda; MKV/WebM nativamente seguros)
        when (cfg.container) {
            VideoContainer.MP4 -> args += listOf(
                "-f", "mp4",
                "-movflags", "+frag_keyframe+empty_moov+default_base_moof",
            )
            VideoContainer.MOV -> args += listOf(
                "-f", "mov",
                "-movflags", "+frag_keyframe+empty_moov+default_base_moof",
            )
            VideoContainer.MKV -> args += listOf("-f", "matroska")
            VideoContainer.WEBM -> args += listOf("-f", "webm")
        }

        args += spec.outputPath
        return BuiltCommand(args, ffmpegVideoEncoder, outW, outH)
    }

    fun selectFfmpegVideoEncoder(codec: VideoCodec, resolved: HardwareEncoder): String = when (codec) {
        VideoCodec.VP9 -> "libvpx-vp9"
        VideoCodec.H264 -> when (resolved) {
            HardwareEncoder.AMD_AMF -> "h264_amf"
            HardwareEncoder.NVIDIA_NVENC -> "h264_nvenc"
            HardwareEncoder.INTEL_QSV -> "h264_qsv"
            HardwareEncoder.AUTO, HardwareEncoder.SOFTWARE -> "libx264"
        }
        VideoCodec.HEVC -> when (resolved) {
            HardwareEncoder.AMD_AMF -> "hevc_amf"
            HardwareEncoder.NVIDIA_NVENC -> "hevc_nvenc"
            HardwareEncoder.INTEL_QSV -> "hevc_qsv"
            HardwareEncoder.AUTO, HardwareEncoder.SOFTWARE -> "libx265"
        }
    }

    private fun videoEncoderParams(
        encoder: String,
        cfg: RecordingConfig,
        outW: Int,
        outH: Int,
        keyInt: Int,
    ): List<String> {
        val qp = cfg.quality.qpHw
        val targetKbps = cfg.quality.targetVideoBitrateBps(outW, outH, cfg.fps, cfg.videoCodec) / 1000
        return when (encoder) {
            "h264_amf" -> listOf(
                "-usage", "transcoding",
                "-quality", if (cfg.quality == QualityPreset.ULTRA) "quality" else "balanced",
                "-rc", "cqp",
                "-qp_i", qp.toString(),
                "-qp_p", qp.toString(),
                "-profile:v", "high",
                "-g", keyInt.toString(),
            )
            "hevc_amf" -> listOf(
                "-usage", "transcoding",
                "-quality", if (cfg.quality == QualityPreset.ULTRA) "quality" else "balanced",
                "-rc", "cqp",
                "-qp_i", (qp + 2).toString(),
                "-qp_p", (qp + 2).toString(),
                "-g", keyInt.toString(),
            )
            "h264_nvenc" -> listOf(
                "-preset", "p5",
                "-tune", "hq",
                "-rc", "vbr",
                "-cq", qp.toString(),
                "-b:v", "0",
                "-profile:v", "high",
                "-g", keyInt.toString(),
            )
            "hevc_nvenc" -> listOf(
                "-preset", "p5",
                "-tune", "hq",
                "-rc", "vbr",
                "-cq", (qp + 2).toString(),
                "-b:v", "0",
                "-g", keyInt.toString(),
            )
            "h264_qsv" -> listOf(
                "-preset", "medium",
                "-global_quality", qp.toString(),
                "-profile:v", "high",
                "-g", keyInt.toString(),
            )
            "hevc_qsv" -> listOf(
                "-preset", "medium",
                "-global_quality", (qp + 2).toString(),
                "-g", keyInt.toString(),
            )
            "libx264" -> listOf(
                "-preset", if (cfg.quality == QualityPreset.ULTRA) "fast" else "veryfast",
                "-crf", cfg.quality.crfX264.toString(),
                "-profile:v", "high",
                "-g", keyInt.toString(),
            )
            "libx265" -> listOf(
                "-preset", "veryfast",
                "-crf", cfg.quality.crfX265.toString(),
                "-tag:v", "hvc1",
                "-g", keyInt.toString(),
            )
            "libvpx-vp9" -> listOf(
                "-deadline", "realtime",
                "-cpu-used", "5",
                "-row-mt", "1",
                "-crf", cfg.quality.crfVp9.toString(),
                "-b:v", "${targetKbps}k",
                "-g", keyInt.toString(),
            )
            else -> listOf("-b:v", "${targetKbps}k", "-g", keyInt.toString())
        }
    }
}
