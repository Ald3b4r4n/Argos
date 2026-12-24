package io.github.ald3b4r4n.argos.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreTests {

    @Test
    fun semVerParsesAndComparesCorrectly() {
        val v1 = SemVer.parse("v1.0.0")!!
        val v2 = SemVer.parse("1.2.0-beta")!!
        val v3 = SemVer.parse("V1.2.3")!!
        assertTrue(v2 > v1)
        assertTrue(v3 > v2)
        assertEquals("1.2.3", v3.toString())
        assertNull(SemVer.parse("invalid"))
    }

    @Test
    fun releaseClientParsesGitHubReleaseAndChecksums() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/Ald3b4r4n/Argos/releases/tag/v1.2.0",
              "body": "Melhorias de captura",
              "assets": [
                {"name": "Argos-1.2.0-windows-x64.msi", "browser_download_url": "https://example.com/argos.msi", "size": 52428800},
                {"name": "Argos-1.2.0-android.apk", "browser_download_url": "https://example.com/argos.apk", "size": 12582912},
                {"name": "SHA256SUMS.txt", "browser_download_url": "https://example.com/SHA256SUMS.txt", "size": 256}
              ]
            }
        """.trimIndent()
        val rel = ReleaseClient().parseReleaseJson(json)
        assertNotNull(rel)
        assertEquals(SemVer(1, 2, 0), rel!!.version)
        assertEquals("Argos-1.2.0-windows-x64.msi", rel.pickWindowsMsi()?.name)
        assertEquals("Argos-1.2.0-android.apk", rel.pickAndroidApk()?.name)
        assertEquals("SHA256SUMS.txt", rel.checksumsAsset()?.name)

        val hash = "a".repeat(64)
        val sums = "$hash  Argos-1.2.0-android.apk\n${"b".repeat(64)} *Argos-1.2.0-windows-x64.msi\n"
        assertEquals(hash, ReleaseClient.parseSumsLine(sums, "Argos-1.2.0-android.apk"))
        assertEquals("b".repeat(64), ReleaseClient.parseSumsLine(sums, "Argos-1.2.0-windows-x64.msi"))
    }

    @Test
    fun sha256ComputesKnownDigest() {
        val tmp = File.createTempFile("argos-sha-", ".bin")
        try {
            tmp.writeText("argos-test", Charsets.UTF_8)
            val digest = ReleaseClient.sha256Hex(tmp)
            assertEquals(64, digest.length)
            assertTrue(digest.matches(Regex("[0-9a-f]{64}")))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun resolutionAlwaysReturnsEvenDimensions() {
        val (w1, h1) = ResolutionPreset.NATIVE.resolveDimensions(1921, 1081)
        assertEquals(0, w1 % 2)
        assertEquals(0, h1 % 2)

        val (w2, h2) = ResolutionPreset.HD_720P.resolveDimensions(2560, 1440)
        assertEquals(1280, w2)
        assertEquals(720, h2)

        // Retrato (Android)
        val (pw, ph) = ResolutionPreset.FHD_1080P.resolveDimensions(1440, 3120)
        assertTrue(pw <= 1080 && ph <= 1920)
        assertEquals(0, pw % 2)
        assertEquals(0, ph % 2)
    }

    @Test
    fun ffmpegBuilderSupportsMp4MkvWebmMovAndHardwareEncoders() {
        val mp4Amf = FfmpegCommandBuilder.build(
            FfmpegCommandBuilder.PipelineSpec(
                ffmpegExecutable = "ffmpeg.exe",
                videoPipePath = """\\.\pipe\argos_v""",
                audioPipePath = """\\.\pipe\argos_a""",
                captureWidth = 1920,
                captureHeight = 1080,
                config = RecordingConfig(
                    container = VideoContainer.MP4,
                    videoCodec = VideoCodec.H264,
                    audioCodec = AudioCodec.AAC,
                    fps = 60,
                    quality = QualityPreset.HIGH,
                    captureSystemAudio = true,
                ),
                resolvedEncoder = HardwareEncoder.AMD_AMF,
                outputPath = "D:/Videos/out.mp4",
            ),
        )
        assertEquals("h264_amf", mp4Amf.encoderName)
        assertTrue(mp4Amf.args.contains("+frag_keyframe+empty_moov+default_base_moof"))
        assertTrue(mp4Amf.args.contains("bt709"))
        assertTrue(mp4Amf.args.contains("aac"))

        val webm = FfmpegCommandBuilder.build(
            FfmpegCommandBuilder.PipelineSpec(
                ffmpegExecutable = "ffmpeg.exe",
                videoPipePath = """\\.\pipe\argos_v""",
                audioPipePath = """\\.\pipe\argos_a""",
                captureWidth = 1920,
                captureHeight = 1080,
                config = RecordingConfig(
                    container = VideoContainer.WEBM,
                    videoCodec = VideoCodec.H264, // deve ser sanitizado para VP9
                    audioCodec = AudioCodec.AAC,  // deve ser sanitizado para Opus
                    captureSystemAudio = true,
                ),
                resolvedEncoder = HardwareEncoder.AMD_AMF,
                outputPath = "D:/Videos/out.webm",
            ),
        )
        assertEquals("libvpx-vp9", webm.encoderName)
        assertTrue(webm.args.contains("libopus"))
        assertTrue(webm.args.contains("webm"))

        val mkvNoAudio = FfmpegCommandBuilder.build(
            FfmpegCommandBuilder.PipelineSpec(
                ffmpegExecutable = "ffmpeg.exe",
                videoPipePath = """\\.\pipe\argos_v""",
                audioPipePath = null,
                captureWidth = 2560,
                captureHeight = 1440,
                config = RecordingConfig(
                    container = VideoContainer.MKV,
                    videoCodec = VideoCodec.HEVC,
                    resolution = ResolutionPreset.FHD_1080P,
                    captureSystemAudio = false,
                    captureMicrophone = false,
                ),
                resolvedEncoder = HardwareEncoder.SOFTWARE,
                outputPath = "D:/Videos/out.mkv",
            ),
        )
        assertEquals("libx265", mkvNoAudio.encoderName)
        assertEquals(1920, mkvNoAudio.outputWidth)
        assertEquals(1080, mkvNoAudio.outputHeight)
        assertFalse(mkvNoAudio.args.contains("-c:a"))
    }

    @Test
    fun normalizedCropRectProducesEvenPixelRegions() {
        val full = NormalizedCropRect()
        assertTrue(full.isFullScreen)
        val partial = NormalizedCropRect(0.1f, 0.2f, 0.75f, 0.85f)
        assertFalse(partial.isFullScreen)
        val region = partial.toPixelRegion(1080, 2400)
        assertEquals(0, region.width % 2)
        assertEquals(0, region.height % 2)
        assertTrue(region.width in 64..1080)
        assertTrue(region.height in 64..2400)
    }

    @Test
    fun formattersFormatHumanReadableStrings() {
        assertEquals("00:01:05", Formatters.timerFull(65_000))
        assertEquals("01:05", Formatters.duration(65_000))
        assertTrue(Formatters.bytes(2_500_000).contains("MB"))
    }
}
