package io.github.ald3b4r4n.argos.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.awt.Frame
import kotlin.system.exitProcess

fun main() {
    var bringToFront: (() -> Unit)? = null
    if (!SingleInstance.acquireOrActivateExisting { bringToFront?.invoke() }) {
        return
    }

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val recorder = DesktopRecorder(appScope)
    val updater = DesktopUpdater(appScope)
    recorder.start()
    updater.startPeriodicCheck()

    application {
        var visible by remember { mutableStateOf(true) }
        val winState = rememberWindowState(
            size = DpSize(1160.dp, 760.dp),
            position = WindowPosition.Aligned(Alignment.Center),
        )
        val icon = remember { appLogo() }

        fun shutdown() {
            recorder.close()
            SingleInstance.release()
            appScope.cancel()
            exitApplication()
        }

        val hotkeys = remember {
            GlobalHotkeys(
                onToggleRecord = { recorder.toggleRecording { visible = false } },
                onTogglePause = { recorder.togglePause() },
                onScreenshot = { recorder.captureScreenshot() },
            )
        }
        DisposableEffect(Unit) {
            hotkeys.start()
            onDispose { hotkeys.close() }
        }

        if (icon != null) {
            Tray(
                icon = icon,
                tooltip = "Argos — Gravador de Tela",
                onAction = { visible = true },
                menu = {
                    Item(if (visible) "Ocultar janela" else "Abrir Argos") { visible = !visible }
                    Item("Iniciar / Parar Gravação (F9)") { recorder.toggleRecording { visible = false } }
                    Item("Capturar Screenshot PNG (F11)") { recorder.captureScreenshot() }
                    Separator()
                    Item("Sair do Argos") { shutdown() }
                },
            )
        }

        Window(
            onCloseRequest = {
                if (recorder.isRecordingOrActive) {
                    visible = false
                } else {
                    shutdown()
                }
            },
            visible = visible,
            state = winState,
            title = "Argos — Gravador de Tela",
            icon = icon,
        ) {
            LaunchedEffect(window) {
                window.minimumSize = java.awt.Dimension(960, 660)
                bringToFront = {
                    visible = true
                    window.extendedState = Frame.NORMAL
                    window.toFront()
                    window.requestFocus()
                }
            }
            ArgosDesktopApp(
                recorder = recorder,
                updater = updater,
                onMinimizeToTray = { visible = false },
                onUpdateAndExit = { release ->
                    updater.download(release) { msi ->
                        recorder.close()
                        SingleInstance.release()
                        updater.launchInstaller(msi)
                        exitProcess(0)
                    }
                },
            )
        }
    }
}
