package io.github.ald3b4r4n.argos.core

data class ChangelogEntry(
    val version: String,
    val date: String,
    val notes: List<String>,
)

/** Histórico exibido na tela Sobre (Windows e Android). */
val CHANGELOG: List<ChangelogEntry> = listOf(
    ChangelogEntry(
        version = "1.0.1",
        date = "2026-12-24",
        notes = listOf(
            "Android: corrigido bug de timestamps (PTS) entre vídeo e áudio que fazia vídeos gravados travarem no primeiro quadro.",
            "Android: garantido keyframe IDR inicial em 0s, repetição automática de quadros em tela parada, alinhamento de resolução aos limites do hardware (16 px) e mixagem paralela de áudio interno + microfone.",
            "Android 14+: confirmação de captura agora abre direto para a tela inteira (sem a etapa extra 'Compartilhar um app') e o Argos minimiza automaticamente ao iniciar.",
        ),
    ),
    ChangelogEntry(
        version = "1.0.0",
        date = "2026-12-24",
        notes = listOf(
            "Primeira versão do Argos para Windows 10/11 (x64) e Android 10+.",
            "Windows: captura de monitor (DXGI Desktop Duplication com fallback GDI), janela específica ou região personalizada com preview ao vivo.",
            "Windows: áudio do sistema (WASAPI Loopback) + microfone mixados em tempo real com medidores VU, aceleração de vídeo por GPU (AMD AMF, NVIDIA NVENC, Intel QSV) e fallback x264/x265/VP9.",
            "Formatos de alta qualidade: MP4 fragmentado (à prova de queda), MKV, WebM e MOV no PC; MP4 (H.264 / HEVC) e WebM (VP9 + Opus) no Android.",
            "Android: gravação em serviço de primeiro plano com áudio interno + microfone, pausa/retomada pela notificação e galeria integrada.",
            "Atualização automática pelo GitHub Releases com conferência SHA-256 (e verificação de assinatura no Android).",
        ),
    ),
)
