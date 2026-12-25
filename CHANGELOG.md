# Changelog

## 1.0.1 — 2026-12-24
- **Android (correção crítica):** rebasados os timestamps (PTS) de vídeo e áudio para começarem juntos em `0s`, com keyframe IDR forçado na abertura e `KEY_REPEAT_PREVIOUS_FRAME_AFTER` — corrige vídeos que ficavam congelados no primeiro quadro ao dar play.
- **Android:** alinhamento automático da resolução aos limites suportados pelo encoder de hardware do aparelho (múltiplos de 16 px), mixagem paralela em threads separadas para áudio interno + microfone e gravação de duração/dimensões no `MediaStore`.
- **Android 14+:** `MediaProjectionConfig.createConfigForDefaultDisplay()` remove o seletor extra "Compartilhar um app" e minimiza o Argos automaticamente ao iniciar a gravação.

## 1.0.0 — 2026-12-24
- Lançamento inicial do **Argos** para Windows 10/11 (x64) e Android 10+.
- **Windows**: captura de monitor inteiro (DXGI Desktop Duplication com fallback GDI), janela específica e região personalizada com preview ao vivo, captura de cursor, áudio do sistema (WASAPI Loopback) + microfone com medidores VU em tempo real, detecção automática de aceleração por GPU (AMD AMF, NVIDIA NVENC, Intel QSV) e software (x264/x265/VP9), formatos MP4, MKV, WebM e MOV, pausar/retomar, atalhos globais (F9/F10/F11), captura de screenshot PNG e bandeja do sistema.
- **Android**: captura de tela via MediaProjection + MediaCodec/MediaMuxer em serviço em primeiro plano, formatos MP4 (H.264 / HEVC) e WebM (VP9 + Opus), áudio interno do sistema + microfone mixados, pausar/retomar pela notificação, contagem regressiva e galeria integrada via MediaStore.
- Atualização automática pelo GitHub Releases com verificação SHA-256 (e verificação de assinatura do APK no Android) e tela Sobre completa.
