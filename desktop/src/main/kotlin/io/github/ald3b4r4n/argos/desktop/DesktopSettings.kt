package io.github.ald3b4r4n.argos.desktop

import io.github.ald3b4r4n.argos.core.AudioCodec
import io.github.ald3b4r4n.argos.core.HardwareEncoder
import io.github.ald3b4r4n.argos.core.QualityPreset
import io.github.ald3b4r4n.argos.core.RecordingConfig
import io.github.ald3b4r4n.argos.core.ResolutionPreset
import io.github.ald3b4r4n.argos.core.VideoCodec
import io.github.ald3b4r4n.argos.core.VideoContainer
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Properties

data class DesktopPreferences(
    val recording: RecordingConfig,
    val minimizeToTrayOnRecord: Boolean = false,
    val hotkeysEnabled: Boolean = true,
    val systemAudioDeviceId: String = "default",
    val microphoneDeviceId: String = "default",
)

object DesktopSettingsStore {
    private val configDir = Paths.get(
        System.getenv("APPDATA") ?: System.getProperty("user.home"),
        "Argos",
    )
    private val settingsFile = configDir.resolve("settings.properties").toFile()

    fun defaultOutputDir(): File {
        val home = File(System.getProperty("user.home"))
        val videos = File(home, "Videos")
        val target = File(if (videos.isDirectory) videos else home, "Argos")
        target.mkdirs()
        return target
    }

    fun load(): DesktopPreferences {
        val props = Properties()
        if (settingsFile.isFile) {
            runCatching { settingsFile.inputStream().use { props.load(it) } }
        }
        val outDir = props.getProperty("outputDir")?.takeIf { it.isNotBlank() }
            ?: defaultOutputDir().absolutePath
        File(outDir).mkdirs()

        val container = enumOrDefault(props.getProperty("container"), VideoContainer.MP4)
        val videoCodec = enumOrDefault(props.getProperty("videoCodec"), container.defaultVideoCodec)
        val audioCodec = enumOrDefault(props.getProperty("audioCodec"), container.defaultAudioCodec)
        val resolution = enumOrDefault(props.getProperty("resolution"), ResolutionPreset.NATIVE)
        val quality = enumOrDefault(props.getProperty("quality"), QualityPreset.HIGH)
        val encoder = enumOrDefault(props.getProperty("encoder"), HardwareEncoder.AUTO)

        val rec = RecordingConfig(
            container = container,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            resolution = resolution,
            fps = props.getProperty("fps")?.toIntOrNull() ?: 60,
            quality = quality,
            encoder = encoder,
            captureCursor = props.getProperty("captureCursor")?.toBooleanStrictOrNull() ?: true,
            captureSystemAudio = props.getProperty("captureSystemAudio")?.toBooleanStrictOrNull() ?: true,
            captureMicrophone = props.getProperty("captureMicrophone")?.toBooleanStrictOrNull() ?: false,
            systemAudioVolume = props.getProperty("systemAudioVolume")?.toFloatOrNull() ?: 1.0f,
            microphoneVolume = props.getProperty("microphoneVolume")?.toFloatOrNull() ?: 1.0f,
            countdownSeconds = props.getProperty("countdownSeconds")?.toIntOrNull() ?: 3,
            outputDirectory = outDir,
        ).sanitized(isAndroid = false)

        return DesktopPreferences(
            recording = rec,
            minimizeToTrayOnRecord = props.getProperty("minimizeToTrayOnRecord")?.toBooleanStrictOrNull() ?: false,
            hotkeysEnabled = props.getProperty("hotkeysEnabled")?.toBooleanStrictOrNull() ?: true,
            systemAudioDeviceId = props.getProperty("systemAudioDeviceId") ?: "default",
            microphoneDeviceId = props.getProperty("microphoneDeviceId") ?: "default",
        )
    }

    fun save(prefs: DesktopPreferences) {
        runCatching {
            Files.createDirectories(configDir)
            val r = prefs.recording
            val p = Properties().apply {
                setProperty("outputDir", r.outputDirectory)
                setProperty("container", r.container.name)
                setProperty("videoCodec", r.videoCodec.name)
                setProperty("audioCodec", r.audioCodec.name)
                setProperty("resolution", r.resolution.name)
                setProperty("fps", r.fps.toString())
                setProperty("quality", r.quality.name)
                setProperty("encoder", r.encoder.name)
                setProperty("captureCursor", r.captureCursor.toString())
                setProperty("captureSystemAudio", r.captureSystemAudio.toString())
                setProperty("captureMicrophone", r.captureMicrophone.toString())
                setProperty("systemAudioVolume", r.systemAudioVolume.toString())
                setProperty("microphoneVolume", r.microphoneVolume.toString())
                setProperty("countdownSeconds", r.countdownSeconds.toString())
                setProperty("minimizeToTrayOnRecord", prefs.minimizeToTrayOnRecord.toString())
                setProperty("hotkeysEnabled", prefs.hotkeysEnabled.toString())
                setProperty("systemAudioDeviceId", prefs.systemAudioDeviceId)
                setProperty("microphoneDeviceId", prefs.microphoneDeviceId)
            }
            settingsFile.outputStream().use { p.store(it, "Argos Desktop Preferences") }
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}
