package io.github.ald3b4r4n.argos.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.ald3b4r4n.argos.android.BuildConfig
import io.github.ald3b4r4n.argos.android.MainActivity
import io.github.ald3b4r4n.argos.android.R
import io.github.ald3b4r4n.argos.android.UpdateUiState
import io.github.ald3b4r4n.argos.android.argos
import io.github.ald3b4r4n.argos.android.update.UpdateDownloads
import io.github.ald3b4r4n.argos.android.update.UpdateInstaller
import io.github.ald3b4r4n.argos.core.CHANGELOG
import io.github.ald3b4r4n.argos.core.ReleaseClient
import io.github.ald3b4r4n.argos.core.ReleaseInfo
import kotlinx.coroutines.launch
import java.util.Locale

private const val SITE_URL = "https://antoniorafael.com.br"
private const val GITHUB_URL = "https://github.com/Ald3b4r4n"
private const val LINKEDIN_URL = "https://www.linkedin.com/in/antonio-rafael-souza-cruz-de-noronha-249539111/"
private const val REPO_URL = "https://github.com/" + ReleaseClient.DEFAULT_REPO
private const val RELEASES_URL = "$REPO_URL/releases"
private const val RECENT_VERSIONS = 5

private val BrandGradient = Brush.linearGradient(listOf(Color(0xFF00A8E8), Color(0xFF4F46E5), Color(0xFF8B5CF6)))
private val HeroGradient = Brush.verticalGradient(listOf(Color(0xFF0A4D8C), Color(0xFF1A2563), Color(0xFF0B1024)))
private val PhotoGold = Color(0xFFF5C76B)
private val CardShape = RoundedCornerShape(24.dp)
private val Ink = Color(0xFF0D1120)

/** Tela "Sobre" no Android, seguindo fielmente o padrão dos apps Nephalem e Zeus. */
@Composable
fun AboutScreen(activity: MainActivity, onBack: () -> Unit) {
    val app = activity.argos
    val update by app.update.collectAsState()
    val uri = LocalUriHandler.current
    fun open(url: String) { runCatching { uri.openUri(url) } }
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
        ) {
            ProfileHeader(onBack)
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                UpdateCard(update, onCheck = { app.checkForUpdates() })
                Bio()
                AndroidStack()
                DesktopStack()
                Text("Links", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.padding(top = 6.dp))
                LinkCard(Icons.Filled.Language, "Site e portfólio", "antoniorafael.com.br") { open(SITE_URL) }
                LinkCard(Icons.Filled.Code, "Repositório do Argos", REPO_URL.removePrefix("https://")) { open(REPO_URL) }
                LinkCard(Icons.Filled.Code, "GitHub", "github.com/Ald3b4r4n") { open(GITHUB_URL) }
                LinkCard(Icons.Filled.Work, "LinkedIn", "Antônio Rafael Souza Cruz de Noronha") { open(LINKEDIN_URL) }

                Text("Sobre o Argos", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.padding(top = 6.dp))
                Text(
                    "Gravador de tela em Kotlin para Android e Windows focado em alta qualidade, suporte a MP4 (H.264/HEVC) e WebM, " +
                        "captura de tela inteira ou área selecionada com recorte na GPU, áudio interno + microfone e atualização automática.",
                    fontSize = 14.sp, lineHeight = 20.sp, color = TextMuted,
                )
                ChangelogCard()
                PrivacyCard()
                AboutFooter(BuildConfig.VERSION_NAME)
            }
        }
    }
}

@Composable
private fun ProfileHeader(onBack: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(HeroGradient)
            .statusBarsPadding(),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White)
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 28.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.about_photo),
                contentDescription = "Antônio Rafael",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(112.dp).clip(CircleShape).border(3.dp, PhotoGold, CircleShape),
            )
            Spacer(Modifier.height(16.dp))
            Text("Antônio Rafael", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Desenvolvedor Android e Desktop", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PhotoGold)
            Spacer(Modifier.height(4.dp))
            Text("CEO — A&R Software Development", fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun Bio() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            "Projeto e desenvolvo aplicativos Android, nativos em Kotlin e multiplataforma em Flutter, " +
                "e softwares para desktop em C++, C# e Python. Arquitetura sólida, desempenho e qualidade, " +
                "do protótipo à entrega.",
            fontSize = 16.sp, lineHeight = 24.sp, color = TextPrimary,
        )
        Text(
            "Engenheiro de Software, policial militar, casado e pai. Fundei a A&R Software Development " +
                "para construir produtos digitais que resolvem problemas reais do dia a dia.",
            fontSize = 14.sp, lineHeight = 20.sp, color = TextMuted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StackCard(icon: ImageVector, title: String, lead: String, tech: List<String>, accent: Color) {
    AboutCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = accent) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text(lead, fontSize = 12.sp, color = TextMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tech.forEach {
                Text(
                    it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun AndroidStack() = StackCard(
    Icons.Filled.PhoneAndroid, "Android", "Apps nativos e multiplataforma, offline-first.",
    listOf("Kotlin", "Jetpack Compose", "Flutter", "Dart", "Room"), Color(0xFFB794FF),
)

@Composable
private fun DesktopStack() = StackCard(
    Icons.Filled.Computer, "Desktop", "Software para Windows, do utilitário ao runtime nativo.",
    listOf("C++", "C#", "Python", "Kotlin", "Compose Multiplatform", "CMake"), Color(0xFF6EA8FF),
)

@Composable
private fun LinkCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(SurfaceCard).border(1.dp, BorderSubtle, CardShape)
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = CyanAccent)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(subtitle, fontSize = 12.sp, color = TextMuted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun AboutCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(SurfaceCard).border(1.dp, BorderSubtle, CardShape).padding(18.dp),
        content = content,
    )
}

@Composable
private fun CardHeader(icon: ImageVector, title: String, subtitle: String, tint: Color = CyanAccent) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(subtitle, fontSize = 12.sp, color = TextMuted)
        }
    }
}

@Composable
private fun AboutFooter(version: String) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.argos_logo), contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Argos $version", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                Text("Kotlin + Compose · MIT License", fontSize = 12.sp, color = TextMuted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Feito no Brasil por Antônio Rafael", fontSize = 11.sp, color = Color(0xFF5A6488))
    }
}

@Composable
private fun UpdateCard(update: UpdateUiState, onCheck: () -> Unit) {
    if (update is UpdateUiState.Available) {
        UpdatePanel(update.release)
        return
    }
    AboutCard {
        val version = "Versão ${BuildConfig.VERSION_NAME}"
        when (update) {
            UpdateUiState.UpToDate -> CardHeader(Icons.Filled.CheckCircle, "Você está na versão mais recente", "Instalada: ${BuildConfig.VERSION_NAME}", EmeraldOk)
            UpdateUiState.Failed -> CardHeader(Icons.Filled.Warning, version, "Não foi possível verificar. Confira a conexão.", PhotoGold)
            else -> CardHeader(Icons.Filled.SystemUpdate, version, "Atualizações pelo GitHub Releases")
        }
        Spacer(Modifier.height(10.dp))
        when (update) {
            UpdateUiState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = CyanAccent)
                Spacer(Modifier.width(14.dp))
                Text("Consultando o GitHub…", fontSize = 14.sp, color = TextPrimary)
            }
            UpdateUiState.UpToDate -> OutlinedButton(onClick = onCheck) { Text("Verificar de novo") }
            UpdateUiState.Failed -> Button(onClick = onCheck) { Text("Tentar de novo") }
            else -> Button(onClick = onCheck) { Text("Verificar atualização") }
        }
    }
}

@Composable
private fun UpdatePanel(release: ReleaseInfo) {
    val app = LocalContext.current.argos
    val uri = LocalUriHandler.current
    val installer = app.updateInstaller
    val downloads = app.updateDownloads
    val version = release.version.toString()
    val current by downloads.state.collectAsState()
    val state = current.takeIf {
        when (it) {
            UpdateDownloads.State.Idle -> true
            is UpdateDownloads.State.Downloading -> it.version == version
            is UpdateDownloads.State.Verifying -> it.version == version
            is UpdateDownloads.State.Ready -> it.version == version
            is UpdateDownloads.State.Failed -> it.version == version
        }
    } ?: UpdateDownloads.State.Idle
    var canInstall by remember { mutableStateOf(installer.canInstall()) }
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(Unit) {
        canInstall = installer.canInstall()
        onPauseOrDispose { }
    }

    LaunchedEffect(state, canInstall) {
        val ready = state as? UpdateDownloads.State.Ready ?: return@LaunchedEffect
        if (canInstall && downloads.autoInstalled != ready.version) {
            downloads.autoInstalled = ready.version
            runCatching { app.installUpdate(ready.apk) }
        }
    }

    val apkAsset = release.pickAndroidApk()
    val muted = Ink.copy(alpha = 0.7f)
    val goldButton = ButtonDefaults.buttonColors(containerColor = PhotoGold, contentColor = Color(0xFF1A1300))

    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFF1E6FD9))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Versão $version disponível", fontWeight = FontWeight.SemiBold, color = Ink)
                    val size = apkAsset?.size?.takeIf { it > 0 }?.let {
                        " · " + String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", it / 1_048_576f)
                    }.orEmpty()
                    Text("Baixe e instale sem sair do app$size", fontSize = 12.sp, color = muted)
                }
            }

            when (val s = state) {
                UpdateDownloads.State.Idle -> Button(
                    onClick = { downloads.start(release) },
                    enabled = apkAsset != null,
                    colors = goldButton,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Baixar e instalar")
                }
                is UpdateDownloads.State.Downloading, is UpdateDownloads.State.Verifying -> {
                    val progress = (s as? UpdateDownloads.State.Downloading)?.progress
                    Text(
                        when {
                            s is UpdateDownloads.State.Verifying -> "Conferindo integridade (SHA-256)…"
                            progress != null -> "Baixando a atualização… ${(progress * 100).toInt()}%"
                            else -> "Baixando a atualização…"
                        },
                        color = Ink, fontSize = 14.sp,
                    )
                    if (progress != null) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF1E6FD9))
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF1E6FD9))
                    }
                    if (s is UpdateDownloads.State.Downloading) {
                        TextButton(onClick = downloads::cancel) { Text("Cancelar") }
                    }
                }
                is UpdateDownloads.State.Ready -> if (!canInstall) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.Lock, null, Modifier.size(20.dp), tint = Color(0xFF1E6FD9))
                        Spacer(Modifier.width(10.dp))
                        Text("Para instalar, permita que o Argos instale apps desconhecidos. Isso só é pedido uma vez.", color = Ink, fontSize = 14.sp)
                    }
                    Button(onClick = installer::openInstallPermission, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Text("Permitir instalação")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = Color(0xFF16A34A))
                        Spacer(Modifier.width(8.dp))
                        Text("Arquivo conferido (SHA-256 e assinatura)", fontWeight = FontWeight.Medium, color = Ink, fontSize = 13.sp)
                    }
                    Button(onClick = { scope.launch { runCatching { app.installUpdate(s.apk) } } }, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Text("Instalar agora")
                    }
                }
                is UpdateDownloads.State.Failed -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.Warning, null, Modifier.size(18.dp), tint = Color(0xFFDC2626))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (s.reason) {
                                UpdateInstaller.Reason.CHECKSUM -> "O arquivo baixado veio corrompido (SHA-256 inválido) e foi descartado."
                                UpdateInstaller.Reason.WRONG_PACKAGE -> "O arquivo baixado não é uma atualização válida do Argos."
                                UpdateInstaller.Reason.SIGNATURE -> "A atualização não possui a mesma assinatura digital do app instalado."
                                UpdateInstaller.Reason.NOT_NEWER -> "Você já está com esta versão ou uma mais recente."
                                UpdateInstaller.Reason.NETWORK, UpdateInstaller.Reason.NO_APK -> "Não foi possível baixar a atualização. Confira a conexão e tente de novo."
                            },
                            color = Color(0xFFDC2626), fontSize = 14.sp,
                        )
                    }
                    Button(onClick = { downloads.start(release) }, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tentar de novo")
                    }
                }
            }
            TextButton(onClick = { uri.openUri(release.pageUrl) }) {
                Text("Ver no GitHub", color = muted)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = muted)
            }
        }
    }
}

@Composable
private fun ChangelogCard() {
    val uri = LocalUriHandler.current
    val current = BuildConfig.VERSION_NAME.substringBefore('-')
    var expanded by rememberSaveable { mutableStateOf(setOf(current)) }
    var showOlder by rememberSaveable { mutableStateOf(false) }
    val visible = if (showOlder) CHANGELOG else CHANGELOG.take(RECENT_VERSIONS)

    AboutCard {
        CardTitle(Icons.Filled.Star, "Novidades")
        Spacer(Modifier.height(8.dp))
        visible.forEach { entry ->
            val open = entry.version in expanded
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = if (open) expanded - entry.version else expanded + entry.version }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(CircleShape).background(BrandGradient).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text("v${entry.version}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(10.dp))
                Text(entry.date, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TextMuted)
                if (entry.version == current) {
                    Spacer(Modifier.width(8.dp))
                    Text("atual", color = PhotoGold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = TextMuted)
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    entry.notes.forEach { note ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text("•", color = CyanAccent, modifier = Modifier.width(16.dp))
                            Text(note, fontSize = 14.sp, color = TextPrimary)
                        }
                    }
                }
            }
        }
        if (CHANGELOG.size > RECENT_VERSIONS) {
            TextButton(onClick = { showOlder = !showOlder }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showOlder) "Ocultar versões anteriores" else "Mostrar versões anteriores (${CHANGELOG.size - RECENT_VERSIONS})")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { uri.openUri(RELEASES_URL) }, modifier = Modifier.fillMaxWidth()) {
            Text("Ver todas as versões")
        }
    }
}

@Composable
private fun PrivacyCard() {
    AboutCard {
        CardTitle(Icons.Filled.Lock, "Privacidade")
        Spacer(Modifier.height(10.dp))
        Text(
            "Os vídeos são gravados e salvos exclusivamente na memória local do seu aparelho (Movies/Argos). " +
                "O Argos não envia nenhuma imagem ou áudio para servidores externos e usa a internet apenas para verificar e baixar atualizações oficiais no GitHub.",
            fontSize = 14.sp, color = TextMuted,
        )
    }
}

@Composable
private fun CardTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = CyanAccent)
        Spacer(Modifier.width(10.dp))
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary)
    }
}
