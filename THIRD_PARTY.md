# Componentes de Terceiros — Argos

O Argos utiliza as seguintes bibliotecas e ferramentas externas:

- **Kotlin & kotlinx.coroutines** — Apache License 2.0 (JetBrains s.r.o.)
- **Jetpack Compose & AndroidX** — Apache License 2.0 (Google LLC)
- **Compose Multiplatform (Skiko / Skia)** — Apache License 2.0 / BSD 3-Clause (JetBrains s.r.o. / Google LLC)
- **JNA (Java Native Access)** — Apache License 2.0 / LGPL 2.1
- **FFmpeg** (empacotado como executável externo `ffmpeg.exe` na distribuição Windows) — GNU GPL v3 (builds BtbN `win64-gpl`). Código-fonte oficial disponível em https://ffmpeg.org e https://github.com/BtbN/FFmpeg-Builds. O executável `ffmpeg.exe` é invocado pelo Argos como processo separado via linha de comando e pipes.
- **Eclipse Temurin JRE** (runtime Java embutido nos pacotes Windows via `jpackage`/`jlink`) — GNU GPL v2 com Classpath Exception (Adoptium).

## Referência Arquitetural

A arquitetura de captura no Windows (prioridade DXGI Desktop Duplication com fallback GDI/PrintWindow, captura de áudio do sistema via WASAPI Loopback com thread MMCSS Pro Audio e muxagem segura em MP4 fragmentado/MKV/WebM via FFmpeg) foi projetada usando apenas APIs públicas do Windows (Direct3D 11, DXGI, Win32, WASAPI) e código original escrito do zero em C++ e Kotlin, tendo como referência técnica o estudo das bibliotecas públicas e pipeline do OBS Studio. Nenhum código-fonte ou binário do OBS Studio é redistribuído no Argos.
