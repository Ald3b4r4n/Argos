<p align="center">
  <img src="art/argos.png" width="128" alt="Ícone do Argos">
</p>

<h1 align="center">Argos</h1>

<p align="center">
  <b>Gravador de tela para Windows e Android com foco em qualidade de vídeo.</b><br>
  Grave a tela inteira, uma janela ou uma área recortada em MP4, MKV, WebM ou MOV — sem marca d'água, sem conta e sem limite de tempo.
</p>

<p align="center">
  <a href="https://github.com/Ald3b4r4n/Argos/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/Ald3b4r4n/Argos?label=download&color=00d4ff"></a>
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%2F11%20x64-0078d4">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3ddc84">
  <img alt="Licença MIT" src="https://img.shields.io/badge/licen%C3%A7a-MIT-10b981">
</p>

---

## O que é

O Argos grava a tela do computador e do celular em alta qualidade, mantendo tudo salvo localmente no próprio aparelho. Ele reúne o essencial da captura de tela num fluxo direto: escolher o que gravar, ajustar áudio e formato e começar.

### No Windows
- **Monitor, janela ou região:** captura um monitor inteiro (DXGI Desktop Duplication com fallback GDI), uma janela específica (`PrintWindow`/DWM) ou qualquer trecho da tela marcado arrastando o mouse.
- **Prévia ao vivo:** mostra exatamente o que será gravado, junto com cronômetro, FPS real, tamanho do arquivo e captura rápida de screenshot em PNG (`F11`).
- **Áudio do sistema e microfone:** grava o som do PC via WASAPI Loopback (sem precisar de driver virtual) e o microfone ao mesmo tempo, com controle de volume independente e medidores de nível ao vivo.
- **Formatos e aceleração por GPU:** gera vídeos em **MP4** (fragmentado, para não corromper em caso de queda), **MKV**, **WebM** (VP9 + Opus) e **MOV**, usando automaticamente **AMD AMF**, **NVIDIA NVENC**, **Intel QSV** ou CPU (`x264`/`x265`/`vp9`).
- **Pausa, atalhos e bandeja:** `F9` inicia/para, `F10` pausa/retoma e `F11` tira print, com opção de minimizar para a bandeja durante a gravação.
- **Biblioteca integrada:** lista as gravações para abrir no player, mostrar na pasta ou apagar.

### No Android
- **Tela inteira ou recorte:** grava a tela inteira ou apenas uma área escolhida no seletor dentro do app ou por cima de outros aplicativos, com recorte feito na GPU (OpenGL ES).
- **MP4 e WebM em até 60 FPS:** grava com codificação por hardware (`MediaCodec`) em **MP4 (H.264 / HEVC)** e **WebM (VP9 + Opus)**, salvando direto na Galeria (`Movies/Argos`).
- **Áudio interno e microfone:** captura o som de apps/jogos e a narração do microfone juntos ou separados.
- **Controles na notificação:** pause, retome ou pare a gravação sem sair do aplicativo que está sendo filmado.

O histórico de alterações fica em [CHANGELOG.md](CHANGELOG.md).

## Download

Baixe a versão mais recente em **[Releases](https://github.com/Ald3b4r4n/Argos/releases/latest)**:

| Plataforma | Arquivo | Observação |
|---|---|---|
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64.msi` | Instalador MSI (usado pelo auto updater). Já vem com Java e FFmpeg embutidos. |
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64-setup.exe` | Instalador executável. |
| Windows 10/11 (64 bits) | `Argos-x.y.z-windows-x64-portable.zip` | Versão portátil, sem instalação. |
| Android 10 ou superior | `Argos-x.y.z-android.apk` | Permita "instalar apps desconhecidos" na primeira instalação. |
| Integridade | `SHA256SUMS.txt` | Hashes SHA-256 de todos os arquivos da release. |

## Como usar

### Windows
1. Instale pelo `.msi` ou `.exe` (ou extraia o `.zip` portátil) e abra o Argos.
2. Em **Fonte de Captura**, escolha **Monitor**, **Janela** ou **Região** (**Selecionar área na tela** para arrastar o retângulo desejado).
3. Ajuste **Áudio do Sistema** e **Microfone** no mixer, escolha formato, FPS e qualidade e clique em **Gravar (`F9`)**.

### Android
1. Instale o APK e abra o Argos.
2. Escolha **Tela inteira** ou **Área específica** (**Ajustar recorte** no próprio app ou **Sobre outros apps** para enquadrar diretamente outro aplicativo).
3. Selecione formato, resolução, FPS e áudio e toque em **Iniciar gravação**. Use a notificação fixa para pausar, retomar ou parar.

## Atualizações

O Argos tem **auto updater** integrado no Windows e no Android:
- **Windows:** verifica automaticamente se há versão nova no GitHub Releases, baixa o instalador `.msi`, confere o SHA-256 publicado em `SHA256SUMS.txt`, fecha o app, atualiza por cima na mesma pasta e abre novamente.
- **Android:** avisa quando sai uma versão nova, baixa o APK em segundo plano pelo `DownloadManager`, valida o SHA-256, o pacote, a versão e a assinatura digital e abre o instalador do sistema.

## Compilando

Requisitos no Windows: JDK 17 e Android SDK (API 37) em `D:\Android_SDK`, MSYS2 UCRT64 (`g++`), FFmpeg estático em `D:\Projetos\tools\ffmpeg\ffmpeg.exe` e `keystore.properties` na raiz para assinar o APK.

```powershell
# Compila tudo no disco D (motor C++, testes, APK assinado, MSI, EXE e ZIP portátil),
# substitui a versão anterior em release\ e apaga os resíduos da build:
.\scripts\build.ps1

# Publica os pacotes de release\ no GitHub Releases:
.\scripts\release.ps1
```

### Estrutura
- `core/` — modelos de gravação, construtor de pipeline FFmpeg, formatação, changelog e cliente de releases (Kotlin/JVM).
- `native/argos-capture/` — motor nativo Windows em C++17 (D3D11/DXGI, PrintWindow/GDI e WASAPI).
- `desktop/` — app Windows (Compose Multiplatform, prévia em Skia, seletor de região, atalhos globais, bandeja e updater).
- `android/` — app Android (Jetpack Compose, `MediaProjection`, recorte OpenGL ES, `MediaCodec`/`MediaMuxer`, `MediaStore` e updater).
- `scripts/` — `build.ps1` e `release.ps1`.
- `art/` — ícone e script gerador (`make_icons.py`).

Componentes de terceiros e licenças estão listados em [THIRD_PARTY.md](THIRD_PARTY.md).

## Licença

[MIT](LICENSE)
