<#
.SYNOPSIS
    Compila o motor nativo Windows argos-capture.exe (C++17 DXGI/D3D11 + GDI/DWM + WASAPI)
    usando o MSYS2 UCRT64 g++ instalado em C:\msys64.
#>
param(
    [string]$OutExe = (Join-Path (Split-Path -Parent (Split-Path -Parent $PSScriptRoot)) 'desktop\engine-resources\windows\argos-capture.exe'),
    [string]$MsysGpp = 'C:\msys64\ucrt64\bin\g++.exe'
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path $MsysGpp)) { throw "MSYS2 g++ não encontrado em $MsysGpp" }

$src = Join-Path $PSScriptRoot 'main.cpp'
$outDir = Split-Path -Parent $OutExe
New-Item -ItemType Directory -Force $outDir | Out-Null

$env:PATH = "C:\msys64\ucrt64\bin;$env:PATH"
Write-Host "==> Compilando argos-capture.exe..." -ForegroundColor Cyan
& $MsysGpp -O2 -std=c++17 -DUNICODE -D_UNICODE -Wall -Wextra -Wno-unused-parameter `
    $src -o $OutExe `
    -static -static-libgcc -static-libstdc++ `
    -ld3d11 -ldxgi -lgdi32 -luser32 -ldwmapi -lole32 -luuid -lavrt -lwinmm -lpsapi -lpthread
if ($LASTEXITCODE -ne 0) { throw 'Falha ao compilar argos-capture.exe' }

$item = Get-Item $OutExe
Write-Host ("==> Compilado: {0} ({1:N0} KB)" -f $item.FullName, ($item.Length / 1KB)) -ForegroundColor Green
