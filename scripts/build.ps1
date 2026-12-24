<#
.SYNOPSIS
    Compila o Argos completo 100% no disco D:
      - Motor nativo Windows C++ (argos-capture.exe: DXGI + GDI/DWM + WASAPI)
      - Testes unitarios (:core:test)
      - APK Android assinado via Gradle (:android:assembleRelease)
      - Pacotes Windows x64 via Compose Multiplatform + jpackage (MSI, EXE, Portable ZIP)
    Substitui a versao anterior em release\ e apaga todo o lixo/residuos da build ao finalizar.

.EXAMPLE
    .\scripts\build.ps1
    .\scripts\build.ps1 -Version 1.1.0
#>
param(
    [string]$Version,
    [string]$AndroidSdk = 'D:\Android_SDK',
    [string]$FfmpegExe = 'D:\Projetos\tools\ffmpeg\ffmpeg.exe'
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$dist = Join-Path $repo 'release'
$engineDir = Join-Path $repo 'desktop\engine-resources\windows'
Set-Location $repo

if (-not $Version) {
    $Version = (Select-String -Path (Join-Path $repo 'gradle.properties') -Pattern '^argos\.version=(.+)$').Matches[0].Groups[1].Value.Trim()
}

if (-not (Test-Path (Join-Path $repo 'keystore.properties')) -and -not $env:ARGOS_KEYSTORE_PATH) {
    throw 'keystore.properties nao encontrado: o APK de release precisa ser assinado.'
}
if (-not (Test-Path $FfmpegExe)) {
    throw "ffmpeg.exe nao encontrado em $FfmpegExe"
}

# Localiza JDK 17 no disco D
$jdkDir = Get-ChildItem (Join-Path $AndroidSdk 'jdk17') -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdkDir) { throw "JDK 17 nao encontrado em $AndroidSdk\jdk17" }

# Garante que TODA a build (Gradle, Android, temporarios de jpackage/WiX/R8) ocorra no disco D
$gradleHome = Join-Path $repo '.gradle-build-home'
$tmpDir = Join-Path $repo '.build-tmp'
$androidHomeUser = Join-Path $repo '.android-home'
New-Item -ItemType Directory -Force $gradleHome, $tmpDir, $androidHomeUser | Out-Null

$env:JAVA_HOME = $jdkDir.FullName
$env:ANDROID_HOME = $AndroidSdk
$env:ANDROID_SDK_ROOT = $AndroidSdk
$env:GRADLE_USER_HOME = $gradleHome
$env:ANDROID_USER_HOME = $androidHomeUser
$env:TEMP = $tmpDir
$env:TMP = $tmpDir
$env:PATH = "$($jdkDir.FullName)\bin;$env:PATH"

Write-Host "==> Argos $Version (Build 100% no disco D)" -ForegroundColor Cyan

# Substitui a build antiga: apaga completamente a versao anterior antes de gerar a nova
if (Test-Path $dist) { Remove-Item $dist -Recurse -Force }
New-Item -ItemType Directory -Force $dist | Out-Null

function Remove-BuildTrash {
    Write-Host '==> Limpando todo residuo/lixo da build...' -ForegroundColor Yellow
    try { & .\gradlew.bat --stop 2>&1 | Out-Null } catch { }
    Start-Sleep -Milliseconds 600
    $trash = @(
        $gradleHome,
        $tmpDir,
        $androidHomeUser,
        (Join-Path $repo '.gradle'),
        (Join-Path $repo '.kotlin'),
        (Join-Path $repo 'build'),
        (Join-Path $repo 'core\build'),
        (Join-Path $repo 'desktop\build'),
        (Join-Path $repo 'android\build'),
        (Join-Path $repo 'native\build'),
        $engineDir
    )
    foreach ($p in $trash) {
        if (Test-Path $p) {
            Remove-Item $p -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    Get-ChildItem $repo -Recurse -Include 'hs_err_pid*.log', 'replay_pid*.log', 'android-build.log' -File -ErrorAction SilentlyContinue |
        Remove-Item -Force -ErrorAction SilentlyContinue
}

try {
    # 1. Compila o motor nativo Windows C++ e empacota o ffmpeg.exe
    New-Item -ItemType Directory -Force $engineDir | Out-Null
    & (Join-Path $repo 'native\argos-capture\build.ps1') -OutExe (Join-Path $engineDir 'argos-capture.exe')
    Copy-Item $FfmpegExe (Join-Path $engineDir 'ffmpeg.exe') -Force

    # 2. Compila e testa :core, gera APK assinado (:android) e instaladores Windows (:desktop)
    Write-Host '==> Executando Gradle (:core:test, :android:assembleRelease, :desktop:packageMsi/Exe/Dist)...' -ForegroundColor Cyan
    $gradleArgs = @("-Pargos.version=$Version", '--console=plain', '--no-daemon')
    & .\gradlew.bat @gradleArgs :core:test :android:assembleRelease :desktop:packageMsi :desktop:packageExe :desktop:createDistributable
    if ($LASTEXITCODE -ne 0) { throw 'Falha na build do Gradle.' }

    # 3. Coleta apenas os pacotes finais em release\
    $apk = Get-ChildItem (Join-Path $repo 'android\build\outputs\apk\release') -Filter '*.apk' | Select-Object -First 1
    if (-not $apk) { throw 'APK de release nao encontrado.' }
    Copy-Item $apk.FullName (Join-Path $dist "Argos-$Version-android.apk")

    $msi = Get-ChildItem (Join-Path $repo 'desktop\build\compose\binaries\main\msi') -Filter '*.msi' | Select-Object -First 1
    if (-not $msi) { throw 'Instalador MSI nao encontrado.' }
    Copy-Item $msi.FullName (Join-Path $dist "Argos-$Version-windows-x64.msi")

    $exe = Get-ChildItem (Join-Path $repo 'desktop\build\compose\binaries\main\exe') -Filter '*.exe' | Select-Object -First 1
    if (-not $exe) { throw 'Instalador EXE nao encontrado.' }
    Copy-Item $exe.FullName (Join-Path $dist "Argos-$Version-windows-x64-setup.exe")

    $appDir = Join-Path $repo 'desktop\build\compose\binaries\main\app\Argos'
    if (-not (Test-Path $appDir)) { throw 'Distribuivel portatil nao encontrado.' }
    Compress-Archive -Path $appDir -DestinationPath (Join-Path $dist "Argos-$Version-windows-x64-portable.zip") -CompressionLevel Optimal

    # 4. Gera SHA256SUMS.txt usado pelo Auto Updater (Windows e Android)
    Get-ChildItem $dist -File | Sort-Object Name | ForEach-Object {
        $hash = (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower()
        "$hash  $($_.Name)"
    } | Set-Content (Join-Path $dist 'SHA256SUMS.txt') -Encoding ascii
}
finally {
    Set-Location $repo
    Remove-BuildTrash
}

Write-Host "`n==> Build limpa concluida! Pacotes prontos em release\:" -ForegroundColor Green
Get-ChildItem $dist -File | Format-Table Name, @{ n = 'MB'; e = { [math]::Round($_.Length / 1MB, 1) } } -AutoSize
