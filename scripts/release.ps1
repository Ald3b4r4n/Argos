<#
.SYNOPSIS
    Publica os pacotes de release\ como release oficial no GitHub (Ald3b4r4n/Argos).
    Execute scripts\build.ps1 antes. O Auto Updater do Windows e do Android consome a release "latest".

.EXAMPLE
    .\scripts\release.ps1
    .\scripts\release.ps1 -Version 1.0.0 -Notes "Lancamento inicial do Argos"
#>
param(
    [string]$Version,
    [string]$Notes,
    [string]$Repo = 'Ald3b4r4n/Argos'
)
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$dist = Join-Path $repoRoot 'release'

if (-not $Version) {
    $Version = (Select-String -Path (Join-Path $repoRoot 'gradle.properties') -Pattern '^argos\.version=(.+)$').Matches[0].Groups[1].Value.Trim()
}

$files = Get-ChildItem $dist -File -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -like "Argos-$Version-*" -or $_.Name -eq 'SHA256SUMS.txt' }
if (-not $files) {
    throw "Nenhum pacote da versao $Version encontrado em $dist. Rode .\scripts\build.ps1 primeiro."
}

if (-not $Notes) {
    $Notes = @"
## Argos $Version

Gravador de tela moderno em Kotlin para **Windows 10/11 (x64)** e **Android 10+**.

### Downloads
- **Windows (Instalador MSI — usado pelo Auto Updater):** ``Argos-$Version-windows-x64.msi``
- **Windows (Instalador EXE):** ``Argos-$Version-windows-x64-setup.exe``
- **Windows (Portátil ZIP):** ``Argos-$Version-windows-x64-portable.zip``
- **Android 10+ (APK assinado):** ``Argos-$Version-android.apk``
- **Verificação de integridade:** ``SHA256SUMS.txt``
"@
}

$tag = "v$Version"
# Se a tag ja existir na release, remove e recria limpa para substituir a build antiga
$prevEap = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
& gh release view $tag --repo $Repo 2>&1 | Out-Null
$tagExists = ($LASTEXITCODE -eq 0)
$ErrorActionPreference = $prevEap
if ($tagExists) {
    Write-Host "==> Substituindo release existente $tag..." -ForegroundColor Yellow
    & gh release delete $tag --repo $Repo --yes --cleanup-tag
}

Write-Host "==> Publicando release $tag em $Repo..." -ForegroundColor Cyan
$notesFile = Join-Path $dist 'release-notes.tmp.md'
try {
    [System.IO.File]::WriteAllText($notesFile, $Notes, [System.Text.UTF8Encoding]::new($false))
    & gh release create $tag @($files.FullName) --repo $Repo --title "Argos $Version" --notes-file $notesFile --latest
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao publicar release no GitHub.' }
}
finally {
    if (Test-Path $notesFile) { Remove-Item $notesFile -Force -ErrorAction SilentlyContinue }
}
Write-Host "==> Release $tag publicada com sucesso!" -ForegroundColor Green
