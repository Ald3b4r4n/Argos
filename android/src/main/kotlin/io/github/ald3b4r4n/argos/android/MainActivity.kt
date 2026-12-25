package io.github.ald3b4r4n.argos.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import io.github.ald3b4r4n.argos.android.capture.RecordingController
import io.github.ald3b4r4n.argos.android.capture.RegionOverlayService
import io.github.ald3b4r4n.argos.android.capture.ScreenRecordService
import io.github.ald3b4r4n.argos.android.ui.ArgosAndroidApp

class MainActivity : ComponentActivity() {

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            RecordingController.pendingProjectionCode = result.resultCode
            RecordingController.pendingProjectionData = result.data
            ScreenRecordService.start(this)
            // Recolhe o Argos automaticamente para você já ficar na tela/jogo que quer gravar
            moveTaskToBack(true)
        } else {
            RecordingController.postNotice("Permissão de captura de tela cancelada.")
        }
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        launchScreenProjectionPrompt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ArgosAndroidApp(
                activity = this,
                onRequestStartRecording = { requestPermissionsAndRecord() },
                onRequestOverlayPicker = { openOverlayRegionPicker() },
            )
        }
    }

    private fun requestPermissionsAndRecord() {
        val cfg = RecordingController.config.value
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if ((cfg.captureMicrophone || cfg.captureSystemAudio) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            launchScreenProjectionPrompt()
        }
    }

    private fun launchScreenProjectionPrompt() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            // Trava direto na tela inteira (remove o seletor "Compartilhar um app" do Android 14+)
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        projectionLauncher.launch(intent)
    }

    private fun openOverlayRegionPicker() {
        if (!Settings.canDrawOverlays(this)) {
            RecordingController.postNotice("Permita 'Exibir sobre outros apps' para marcar áreas sobre outros aplicativos.")
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
                )
            }
            return
        }
        RegionOverlayService.launch(this)
        moveTaskToBack(true)
    }
}
