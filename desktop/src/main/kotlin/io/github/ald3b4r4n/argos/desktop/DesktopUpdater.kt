package io.github.ald3b4r4n.argos.desktop

import io.github.ald3b4r4n.argos.core.ReleaseAsset
import io.github.ald3b4r4n.argos.core.ReleaseClient
import io.github.ald3b4r4n.argos.core.ReleaseInfo
import io.github.ald3b4r4n.argos.core.SemVer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

data class DesktopRelease(
    val info: ReleaseInfo,
    val msiAsset: ReleaseAsset,
) {
    val version: SemVer get() = info.version
    val pageUrl: String get() = info.pageUrl
    val msiName: String get() = msiAsset.name
    val msiSize: Long get() = msiAsset.size
}

sealed interface DesktopUpdateState {
    data object Idle : DesktopUpdateState
    data object Checking : DesktopUpdateState
    data object UpToDate : DesktopUpdateState
    data class Available(val release: DesktopRelease) : DesktopUpdateState
    data class Downloading(val release: DesktopRelease, val done: Long, val total: Long) : DesktopUpdateState
    data class Installing(val release: DesktopRelease) : DesktopUpdateState
    data class Failed(val message: String, val release: DesktopRelease?) : DesktopUpdateState
}

/**
 * Auto Updater do Argos no Windows (mesmo fluxo seguro do Zeus e Nephalem):
 * consulta o GitHub Releases, baixa o .msi, confere o SHA-256 em SHA256SUMS.txt,
 * verifica o cabeçalho MSI e dispara o script PowerShell que instala por cima e reabre o Argos.
 */
class DesktopUpdater(private val scope: CoroutineScope) {
    private val current = SemVer.parse(System.getenv("ARGOS_UPDATE_CURRENT") ?: BuildInfo.VERSION)
    private val client = ReleaseClient(
        repo = REPO,
        userAgent = "Argos-Desktop/${BuildInfo.VERSION}",
        latestUrlOverride = System.getenv("ARGOS_UPDATE_URL"),
    )
    private val dir: Path = Paths.get(
        System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),
        "Argos",
        "updates",
    )

    private val _state = MutableStateFlow<DesktopUpdateState>(DesktopUpdateState.Idle)
    val state: StateFlow<DesktopUpdateState> = _state.asStateFlow()

    var lastInstallError: String? = null
        private set

    val canInstall: Boolean get() = installedExe() != null

    private var job: Job? = null

    init {
        readLastInstall()
    }

    fun startPeriodicCheck() {
        scope.launch(Dispatchers.IO) {
            delay(5_000)
            while (isActive) {
                val st = _state.value
                if (st is DesktopUpdateState.Idle || st is DesktopUpdateState.UpToDate || (st is DesktopUpdateState.Failed && st.release == null)) {
                    check(silent = true)
                }
                delay(6 * 3600 * 1000L)
            }
        }
    }

    fun check(silent: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            if (!silent) _state.value = DesktopUpdateState.Checking
            _state.value = try {
                val rel = client.latest()
                val msi = rel?.pickWindowsMsi()
                if (rel != null && msi != null && current != null && rel.version > current) {
                    DesktopUpdateState.Available(DesktopRelease(rel, msi))
                } else {
                    DesktopUpdateState.UpToDate
                }
            } catch (e: Exception) {
                if (silent) DesktopUpdateState.Idle
                else DesktopUpdateState.Failed(e.message ?: "Sem conexão com o GitHub", null)
            }
        }
    }

    fun download(release: DesktopRelease, onReady: (File) -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            try {
                Files.createDirectories(dir)
                Files.list(dir).use { s ->
                    s.filter { it.fileName.toString().endsWith(".msi") && it.fileName.toString() != release.msiName }
                        .forEach { runCatching { Files.delete(it) } }
                }
                val target = dir.resolve(release.msiName)
                val expected = client.expectedSha256(release.info, release.msiName)
                    ?: throw IOException("A release não publicou o SHA-256 do instalador")

                if (!(Files.exists(target) && ReleaseClient.sha256Hex(target.toFile()) == expected)) {
                    val part = dir.resolve(release.msiName + ".part")
                    _state.value = DesktopUpdateState.Downloading(release, 0, release.msiSize)
                    client.download(
                        asset = release.msiAsset,
                        target = part.toFile(),
                        onProgress = { done, total -> _state.value = DesktopUpdateState.Downloading(release, done, total) },
                    )
                    if (ReleaseClient.sha256Hex(part.toFile()) != expected) {
                        Files.deleteIfExists(part)
                        throw IOException("O arquivo baixado não confere com o SHA-256 publicado")
                    }
                    if (!isMsi(part)) {
                        Files.deleteIfExists(part)
                        throw IOException("O arquivo baixado não é um instalador MSI válido")
                    }
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                }
                _state.value = DesktopUpdateState.Installing(release)
                onReady(target.toFile())
            } catch (e: Exception) {
                _state.value = DesktopUpdateState.Failed(e.message ?: "Falha no download", release)
            }
        }
    }

    fun launchInstaller(msi: File) {
        val exe = installedExe() ?: throw IOException("Instale o Argos pelo instalador para atualizar automaticamente")
        val script = dir.resolve("instalar-atualizacao.ps1")
        Files.writeString(script, INSTALL_SCRIPT)
        val log = dir.resolve("ultima-instalacao.txt")
        Files.deleteIfExists(log)
        ProcessBuilder(
            "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
            "-File", script.toString(),
            "-ArgosPid", ProcessHandle.current().pid().toString(),
            "-Msi", msi.absolutePath,
            "-Dir", exe.parentFile.absolutePath.trimEnd('\\'),
            "-Exe", exe.absolutePath,
            "-Log", log.toString(),
        ).redirectErrorStream(true)
            .redirectOutput(dir.resolve("instalar-atualizacao.log").toFile())
            .start()
    }

    fun dismissError() {
        lastInstallError = null
    }

    private fun installedExe(): File? {
        val path = System.getProperty("jpackage.app-path") ?: return null
        return File(path).takeIf { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }
    }

    private fun readLastInstall() {
        val log = dir.resolve("ultima-instalacao.txt")
        val code = runCatching { Files.readString(log).trim().toInt() }.getOrNull() ?: return
        runCatching { Files.delete(log) }
        lastInstallError = when (code) {
            0, 3010 -> null
            1602 -> "A atualização foi cancelada."
            else -> "A atualização não foi instalada (código $code do instalador do Windows)."
        }
    }

    companion object {
        const val REPO = ReleaseClient.DEFAULT_REPO

        private fun isMsi(p: Path): Boolean {
            val magic = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
            val head = Files.newInputStream(p).use { it.readNBytes(8) }
            return head.contentEquals(magic)
        }

        private val INSTALL_SCRIPT = """
            param([int]${'$'}ArgosPid, [string]${'$'}Msi, [string]${'$'}Dir, [string]${'$'}Exe, [string]${'$'}Log)
            try { Wait-Process -Id ${'$'}ArgosPid -Timeout 60 -ErrorAction Stop } catch { }
            Start-Sleep -Milliseconds 500
            ${'$'}target = ${'$'}Dir.TrimEnd('\') + '\'
            ${'$'}p = Start-Process msiexec.exe -ArgumentList "/i `"${'$'}Msi`" INSTALLDIR=`"${'$'}target`" /passive /norestart" -Wait -PassThru
            Set-Content -Path ${'$'}Log -Value ${'$'}p.ExitCode -Encoding ascii
            Start-Process -FilePath ${'$'}Exe
        """.trimIndent() + "\r\n"
    }
}
