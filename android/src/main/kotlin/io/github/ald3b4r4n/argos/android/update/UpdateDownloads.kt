package io.github.ald3b4r4n.argos.android.update

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import io.github.ald3b4r4n.argos.android.BuildConfig
import io.github.ald3b4r4n.argos.core.ReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Download em segundo plano pelo DownloadManager do Android com verificação SHA-256 e assinatura. */
class UpdateDownloads(private val context: Context, private val installer: UpdateInstaller) {

    sealed interface State {
        data object Idle : State
        data class Downloading(val version: String, val progress: Float?) : State
        data class Verifying(val version: String) : State
        data class Ready(val version: String, val apk: File) : State
        data class Failed(val version: String, val reason: UpdateInstaller.Reason) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager get() = context.getSystemService(DownloadManager::class.java)
    private val prefs get() = context.getSharedPreferences("argos_update_download", Context.MODE_PRIVATE)
    private val dir get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "updates").apply { mkdirs() }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private var watcher: Job? = null
    var autoInstalled: String? = null

    fun restore() {
        val id = prefs.getLong(KEY_ID, -1L)
        val version = prefs.getString(KEY_VERSION, null)
        if (id < 0 || version == null) {
            clearFiles()
            return
        }
        watch(id, version, savedChecksums())
    }

    fun start(release: ReleaseInfo) {
        val version = release.version.toString()
        val cur = _state.value
        if ((cur is State.Downloading && cur.version == version) || (cur is State.Verifying && cur.version == version)) return
        val apkAsset = release.pickAndroidApk() ?: return fail(version, UpdateInstaller.Reason.NO_APK)

        cancelDownload()
        clearFiles()
        val id = runCatching {
            val request = DownloadManager.Request(Uri.parse(apkAsset.url))
                .setTitle("Argos $version")
                .setDescription("Atualização do Argos")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(File(dir, "Argos-$version.apk")))
                .addRequestHeader("User-Agent", "Argos-Android/${BuildConfig.VERSION_NAME}")
            manager.enqueue(request)
        }.getOrElse { return fail(version, UpdateInstaller.Reason.NETWORK) }

        val checks = UpdateInstaller.Checksums(
            sha256Url = release.sha256AssetFor(apkAsset.name)?.url,
            sumsUrl = release.checksumsAsset()?.url,
            apkName = apkAsset.name,
        )
        prefs.edit()
            .putLong(KEY_ID, id)
            .putString(KEY_VERSION, version)
            .putString(KEY_SHA_URL, checks.sha256Url)
            .putString(KEY_SUMS_URL, checks.sumsUrl)
            .putString(KEY_APK_NAME, checks.apkName)
            .apply()
        _state.value = State.Downloading(version, null)
        watch(id, version, checks)
    }

    fun cancel() {
        cancelDownload()
        clearFiles()
        _state.value = State.Idle
    }

    private fun savedChecksums() = UpdateInstaller.Checksums(
        prefs.getString(KEY_SHA_URL, null),
        prefs.getString(KEY_SUMS_URL, null),
        prefs.getString(KEY_APK_NAME, null),
    )

    private fun watch(id: Long, version: String, checks: UpdateInstaller.Checksums) {
        watcher?.cancel()
        watcher = scope.launch {
            while (isActive) {
                val status = withContext(Dispatchers.IO) { query(id) }
                when {
                    status == null -> {
                        forget()
                        _state.value = State.Idle
                        return@launch
                    }
                    status.status == DownloadManager.STATUS_SUCCESSFUL -> {
                        finish(version, checks)
                        return@launch
                    }
                    status.status == DownloadManager.STATUS_FAILED -> {
                        cancelDownload()
                        clearFiles()
                        fail(version, UpdateInstaller.Reason.NETWORK)
                        return@launch
                    }
                    else -> _state.value = State.Downloading(version, status.progress)
                }
                delay(500)
            }
        }
    }

    private suspend fun finish(version: String, checks: UpdateInstaller.Checksums) {
        _state.value = State.Verifying(version)
        forget()
        val apk = File(dir, "Argos-$version.apk")
        try {
            installer.verify(apk, checks)
            _state.value = State.Ready(version, apk)
        } catch (e: UpdateInstaller.UpdateException) {
            fail(version, e.reason)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            apk.delete()
            fail(version, UpdateInstaller.Reason.NETWORK)
        }
    }

    private fun fail(version: String, reason: UpdateInstaller.Reason) {
        _state.value = State.Failed(version, reason)
    }

    private class Status(val status: Int, val progress: Float?)

    private fun query(id: Long): Status? = runCatching {
        manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return@use null
            val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            Status(st, if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
        }
    }.getOrNull()

    private fun cancelDownload() {
        watcher?.cancel()
        val id = prefs.getLong(KEY_ID, -1L)
        if (id >= 0) runCatching { manager.remove(id) }
        forget()
    }

    private fun forget() { prefs.edit().clear().apply() }
    private fun clearFiles() { runCatching { dir.listFiles()?.forEach { it.delete() } } }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_VERSION = "version"
        const val KEY_SHA_URL = "sha256Url"
        const val KEY_SUMS_URL = "sumsUrl"
        const val KEY_APK_NAME = "apkName"
    }
}
