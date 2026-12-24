<p align="center">
  <img src="art/argos.png" width="128" alt="Ícone do Argos">
</p>

<h1 align="center">Argos</h1>

<p align="center">
  <b>Gravador de tela moderno em Kotlin para Windows e Android, focado em captura de alta qualidade.</b><br>
  Grave monitor inteiro, janela específica ou qualquer área selecionada em MP4, MKV, WebM e MOV — com áudio do sistema + microfone e aceleração por GPU.
</p>

<p align="center">
  <a href="https://github.com/Ald3b4r4n/Argos/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/Ald3b4r4n/Argos?label=download&color=00d4ff"></a>
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%2F11%20x64-0078d4">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3ddc84">
  <img alt="Kotlin + Compose" src="https://img.shields.io/badge/Kotlin-Compose-8b5cf6">
  <img alt="Licença MIT" src="https://img.shields.io/badge/licen%C3%A7a-MIT-10b981">
</p>

---

## O que é o Argos

O **Argos** é um aplicativo de código aberto escrito em **Kotlin** (com **Compose Multiplatform** no Windows e **Jetpack Compose** no Android) inspirado na robustez técnica do OBS Studio, mas projetado exclusivamente para **gravação de tela rápida, nítida e sem complicação**.

Todas as gravações ficam **100% locais** no seu dispositivo — sem conta, sem marca d'água, sem limite de tempo e sem coleta de dados.

---

## Recursos

### Windows 10/11 (x64)
- 🖥️ **Três modos de captura**:
  - **Monitor inteiro** (suporte a múltiplos monitores com taxa de atualização e DPI nativo), usando **DXGI Desktop Duplication (Direct3D 11)** com fallback automático para GDI.
  - **Janela específica** via `PrintWindow` / DWM (captura navegadores, jogos em janela e apps acelerados por hardware).
  - **Área / Região personalizada**: seletor visual interativo em tela cheia (arraste para marcar qualquer parte da tela em pixels exatos).
- 🎥 **Prévia ao vivo em estúdio** com contador `REC`, FPS real, tamanho em tempo real, contagem regressiva opcional e captura de **Screenshot PNG (`F11`)**.
- 🔊 **Mixer de Áudio em tempo real (WASAPI)**:
  - **Áudio do Sistema (WASAPI Loopback)** — grava o som de jogos, vídeos e chamadas sem precisar instalar driver virtual.
  - **Microfone (WASAPI Input)** — com seleção de dispositivo, volume independente e **medidores VU segmentados ao vivo**.
  - Mixagem em 48 kHz estéreo com thread de prioridade *Pro Audio* (MMCSS) e preenchimento de silêncio para manter sincronismo A/V perfeito.
- ⚡ **Aceleração por GPU automática**: detecta e utiliza **AMD AMF** (`h264_amf`/`hevc_amf`), **NVIDIA NVENC** (`h264_nvenc`/`hevc_nvenc`), **Intel QSV** (`h264_qsv`/`hevc_qsv`) ou fallback por CPU (`libx264`, `libx265`, `libvpx-vp9`).
- 📦 **Formatos de alta qualidade**:
  - **MP4** (H.264 / H.265 HEVC) com **MP4 fragmentado à prova de queda** (`+frag_keyframe+empty_moov+default_base_moof`) e perfil de cores **BT.709** (`yuv420p`).
  - **MKV (Matroska)** com H.264 / HEVC / VP9 e áudio AAC / Opus / FLAC.
  - **WebM** (VP9 + Opus) leve e aberto para web/Discord.
  - **MOV** (QuickTime) para editores profissionais.
- ⏯️ **Pausar e Retomar** sem corromper o vídeo nem perder sincronismo de áudio.
- ⌨️ **Atalhos globais**: `F9` Iniciar/Parar, `F10` Pausar/Retomar, `F11` Capturar Screenshot PNG + **Bandeja do Sistema** (minimização automática opcional).
- 📂 **Biblioteca integrada** para reproduzir, localizar no Explorer ou apagar gravações.
- 🔄 **Atualização automática** pelo GitHub Releases com conferência **SHA-256** e instalação limpa por cima da pasta atual.

### Android 10 ou superior
- 📱 **Captura de tela nativa de alta fluidez** via `MediaProjection` + `VirtualDisplay` + `MediaCodec` (hardware) + `MediaMuxer` em serviço de primeiro plano.
- ✂️ **Seleção de área específica da tela no celular**:
  - **Seletor visual interativo dentro do app** (arraste o quadro e os 4 cantos ou use atalhos como *Metade superior*, *Metade inferior*, *Centro*).
  - **Seletor flutuante sobre outros apps** (`Sobre outros apps`) para enquadrar diretamente qualquer aplicativo aberto antes de gravar.
  - Recorte executado na **GPU via OpenGL ES 2.0** (`SurfaceTexture` OES → `MediaCodec`), sem cópias de pixel em CPU.
- 🎞️ **Formatos de saída**: **MP4 (H.264 AVC)**, **MP4 (H.265 HEVC)** e **WebM (VP9 + Opus)** em 30 ou 60 FPS, até resolução nativa.
- 🎧 **Áudio interno + Microfone mixados** (`AudioPlaybackCapture` + `AudioRecord`) com controle de ganho independente.
- ⏯️ **Pausar, Retomar e Parar direto pela notificação**, contagem regressiva opcional e salvamento automático na Galeria (`Movies/Argos`).
- 🔄 **Atualização automática pelo próprio app** (`DownloadManager` + verificação **SHA-256**, pacote, versão e assinatura digital do APK).

---

## Download

Baixe sempre a versão mais recente em **[Releases](https://github.com/Ald3b4r4n/Argos/releases/latest)**:

| Plataforma | Arquivo | Observação |
|---|---|---|
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64.msi` | Instalador MSI (usado pelo Auto Updater). Já inclui runtime Java e motor de captura/FFmpeg. |
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64-setup.exe` | Instalador executável alternativo. |
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64-portable.zip` | Versão portátil, sem instalação. |
| Android 10+ | `Argos-x.y.z-android.apk` | APK assinado. Permita "instalar apps desconhecidos" ao instalar pela primeira vez. |
| Verificação | `SHA256SUMS.txt` | Somas SHA-256 de todos os pacotes da release. |

---

## Como usar

### No Windows
1. Instale usando o `.msi` ou `.exe` (ou extraia o `.zip` portátil) e abra o **Argos**.
2. Em **Fonte de Captura**, escolha **Monitor**, **Janela** ou **Região** (clique em **Selecionar área na tela** e arraste o retângulo desejado).
3. No **Mixer de Áudio**, ative ou ajuste o volume de **Áudio do Sistema** e **Microfone** acompanhando os medidores VU ao vivo.
4. Escolha o formato (**MP4**, **MKV**, **WebM** ou **MOV**), FPS e qualidade — e clique em **Gravar (F9)**! Use **F10** para pausar/retomar e **F11** para capturar screenshots PNG.

### No Android
1. Instale o APK e abra o **Argos**.
2. Escolha entre **Tela inteira** ou **Área específica** (**Ajustar recorte** no app ou **Sobre outros apps** para enquadrar diretamente outro aplicativo).
3. Escolha formato (**MP4 H.264 / HEVC** ou **WebM**), resolução, FPS, áudio interno e/ou microfone.
4. Toque em **Iniciar gravação** e aprove a captura de tela do Android. Use a notificação fixa para **Pausar**, **Retomar** ou **Parar** sem sair do que estiver gravando.

---

## Atualizações e Sobre

Tanto no Windows quanto no Android, a tela **Sobre** exibe as informações do desenvolvedor (**Antônio Rafael — A&R Software Development**), histórico de novidades, privacidade e o painel de **Auto Updater**. Sempre que uma nova versão é publicada no GitHub Releases, o Argos notifica automaticamente, baixa o pacote, valida o **SHA-256** (e a assinatura digital no Android) e realiza a atualização com segurança.

---

## Arquitetura e Compilação (100% no disco D)

```text
core/                 Modelos de gravação, FfmpegCommandBuilder, formatos, changelog e ReleaseClient (JVM compartilhado)
native/argos-capture/ Motor nativo Windows em C++17 (D3D11/DXGI Desktop Duplication, PrintWindow/GDI, WASAPI Loopback + Mic)
desktop/              App Windows em Kotlin + Compose Multiplatform (Estúdio, preview Skia, seletor de região, hotkeys, tray, updater)
android/              App Android em Kotlin + Jetpack Compose (MediaProjection, GlSurfaceCropper OpenGL ES, MediaCodec/Muxer, updater)
scripts/              build.ps1 (build limpa no disco D que substitui a versão anterior e apaga resíduos) e release.ps1
art/                  Identidade visual e script gerador de ícones ICO/PNG/Adaptive Icon
```

### Requisitos para compilar no Windows
- **JDK 17** e **Android SDK (API 37)** em `D:\Android_SDK`
- **MSYS2 UCRT64** (`g++`) para compilar `native/argos-capture`
- **FFmpeg Win64 static** em `D:\Projetos\tools\ffmpeg\ffmpeg.exe`
- `keystore.properties` na raiz (para assinar o APK de release)

```powershell
# Compila tudo no disco D (motor C++, testes, APK assinado, MSI, EXE, Portable ZIP),
# substitui a versão anterior em release\ e apaga todo o lixo/resíduos gerados pela build:
.\scripts\build.ps1

# Publica os pacotes de release\ no GitHub Releases como latest:
.\scripts\release.ps1
```

Consulte [THIRD_PARTY.md](THIRD_PARTY.md) para detalhes sobre componentes de terceiros e referências arquiteturais, e [CHANGELOG.md](CHANGELOG.md) para o histórico de versões.

---

## Licença

[MIT](LICENSE) — © 2026 Antônio Rafael Souza Cruz de Noronha (A&R Software Development).
