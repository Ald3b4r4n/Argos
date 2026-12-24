package io.github.ald3b4r4n.argos.desktop

import io.github.ald3b4r4n.argos.core.HardwareEncoder
import java.io.File
import java.util.concurrent.TimeUnit

/** Localiza os executáveis nativos embutidos (argos-capture.exe e ffmpeg.exe) e detecta GPU. */
object EngineLocator {

    private fun resourceDirs(): List<File> = buildList {
        System.getProperty("compose.application.resources.dir")?.let { add(File(it)) }
        System.getProperty("jpackage.app-path")?.let { exe ->
            val parent = File(exe).parentFile
            if (parent != null) {
                add(File(parent, "app/resources"))
                add(File(parent, "resources"))
                add(parent)
            }
        }
        val cwd = File(System.getProperty("user.dir"))
        add(File(cwd, "desktop/engine-resources/windows"))
        add(File(cwd, "engine-resources/windows"))
        add(File("D:/Projetos/Argos/desktop/engine-resources/windows"))
        add(File("D:/Projetos/tools/ffmpeg"))
    }

    fun findCaptureExe(): File? =
        resourceDirs().map { File(it, "argos-capture.exe") }.firstOrNull { it.isFile }

    fun findFfmpegExe(): File? {
        resourceDirs().map { File(it, "ffmpeg.exe") }.firstOrNull { it.isFile }?.let { return it }
        val pathDirs = (System.getenv("PATH") ?: "").split(File.pathSeparator)
        return pathDirs.map { File(it, "ffmpeg.exe") }.firstOrNull { it.isFile }
    }

    /**
     * Testa rapidamente os encoders de hardware suportados pela GPU da máquina atual
     * (AMD AMF, NVIDIA NVENC, Intel QSV) sem travar a inicialização.
     */
    fun detectHardwareEncoders(ffmpeg: File): List<HardwareEncoder> {
        val available = mutableListOf<HardwareEncoder>()
        val candidates = listOf(
            HardwareEncoder.NVIDIA_NVENC to "h264_nvenc",
            HardwareEncoder.AMD_AMF to "h264_amf",
            HardwareEncoder.INTEL_QSV to "h264_qsv",
        )
        for ((hw, codec) in candidates) {
            if (probeEncoder(ffmpeg, codec)) {
                available += hw
            }
        }
        available += HardwareEncoder.SOFTWARE
        return available
    }

    fun probeEncoder(ffmpeg: File, codecName: String): Boolean = runCatching {
        val pb = ProcessBuilder(
            ffmpeg.absolutePath,
            "-hide_banner", "-loglevel", "error",
            "-f", "lavfi", "-i", "color=c=black:s=256x256:d=0.1:r=30",
            "-c:v", codecName,
            "-f", "null", "-",
        )
        pb.redirectErrorStream(true)
        val p = pb.start()
        p.inputStream.bufferedReader().readText()
        val finished = p.waitFor(4, TimeUnit.SECONDS)
        if (!finished) {
            p.destroyForcibly()
            false
        } else {
            p.exitValue() == 0
        }
    }.getOrDefault(false)
}
