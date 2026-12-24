package io.github.ald3b4r4n.argos.android

import android.app.Application
import android.content.Context
import io.github.ald3b4r4n.argos.android.update.UpdateDownloads
import io.github.ald3b4r4n.argos.android.update.UpdateInstaller
import io.github.ald3b4r4n.argos.core.ReleaseClient
import io.github.ald3b4r4n.argos.core.ReleaseInfo
import io.github.ald3b4r4n.argos.core.SemVer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val release: ReleaseInfo) : UpdateUiState
    data object Failed : UpdateUiState
}

class ArgosApplication : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var recordings: RecordingsRepository
        private set
    lateinit var updateInstaller: UpdateInstaller
        private set
    lateinit var updateDownloads: UpdateDownloads
        private set

    private val releaseClient by lazy {
        ReleaseClient(repo = ReleaseClient.DEFAULT_REPO, userAgent = "Argos-Android/${BuildConfig.VERSION_NAME}")
    }

    private val _update = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val update: StateFlow<UpdateUiState> = _update.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        recordings = RecordingsRepository(this)
        updateInstaller = UpdateInstaller(this)
        updateDownloads = UpdateDownloads(this, updateInstaller)
        updateDownloads.restore()
        checkForUpdates(silent = true)
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_update.value is UpdateUiState.Checking) return
        scope.launch(Dispatchers.IO) {
            if (!silent) _update.value = UpdateUiState.Checking
            val current = SemVer.parse(BuildConfig.VERSION_NAME)
            val result = runCatching { releaseClient.latest() }
            val latest = result.getOrNull()
            _update.value = when {
                result.isFailure -> if (silent) UpdateUiState.Idle else UpdateUiState.Failed
                latest != null && current != null && latest.version > current -> UpdateUiState.Available(latest)
                else -> if (silent) UpdateUiState.Idle else UpdateUiState.UpToDate
            }
        }
    }

    fun installUpdate(apk: File) {
        updateInstaller.install(apk)
    }
}

val Context.argos: ArgosApplication
    get() = applicationContext as ArgosApplication
