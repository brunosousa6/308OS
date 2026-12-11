<#
.SYNOPSIS
  Emulador CLICAVEL do Cockpit V3: sobe o AVD "os308_t3_71" (API 25, 1024x600@160) COM JANELA, instala o APK eval e abre a Home.

.DESCRIPTION
  So emulador. Recusa qualquer alvo cujo serial nao seja emulator-<porta par 5554-5682> igual a -Port, que lembre a central
  (ro.product.device/ro.hardware com k2001|t3-|sun8i) ou sem ro.kernel.qemu=1, e aborta se `adb devices` listar serial que nao
  seja emulator-* (a central por Wi-Fi). Nunca usa `adb connect` nem o IP da central. A guarda roda de novo logo antes do install.
  O APK eval e compilado com -Pemu (sem as .so ARMv7 do motor AA): serve SO no AVD x86_64 e NUNCA deve ser instalado na central.
  NAO usa -no-window nem janela oculta e NAO encerra o emulador ao terminar (o usuario navega). Para fechar: feche a janela do emulador.
  Cenarios simulados: Ajustes > Painel SIMULADO > "Cenarios de demonstracao" (ou: am start -n br.os308.shell.eval/br.os308.shell.MainActivity --es screen simpanel).
  -DryRun / -Simulate: imprime o plano e NAO executa nada (nenhum adb, emulator, gradle).

.EXAMPLE
  pwsh scripts/avd_clickable.ps1 -Build          # compila (-Pemu), sobe o AVD com janela, instala e abre a Home
  pwsh scripts/avd_clickable.ps1                 # usa o APK ja compilado
  pwsh scripts/avd_clickable.ps1 -Build -DryRun  # so mostra o plano
#>
[CmdletBinding()]
param(
  [switch]$Build, [switch]$DryRun, [switch]$Simulate,
  [string]$Avd = 'os308_t3_71',
  # 5554-5585 ficam em faixas que o Windows reserva (Hyper-V/WSL); 5676 e a porta usada por avd_rom_sim.ps1/avd_up.cmd.
  [int]$Port = 5676,
  [string]$ApkPath,
  [int]$BootTimeoutSec = 300
)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$Adb = Join-Path $Sdk 'platform-tools\adb.exe'
$Emu = Join-Path $Sdk 'emulator\emulator.exe'
$Jdk17 = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
$Pkg = 'br.os308.shell.eval'
$Plan = [bool]($DryRun -or $Simulate)
if (-not $ApkPath) { $ApkPath = Join-Path $Root 'android\app\build\outputs\apk\eval\debug\app-eval-debug.apk' }
$Serial = "emulator-$Port"

function Test-EmulatorSerial([string]$Candidate, [int]$ExpectedPort) {
  if ($Candidate -notmatch '^emulator-(?<serialPort>\d{4})$') { return $false }
  $candidatePort = [int]$Matches.serialPort
  return ($candidatePort -ge 5554 -and $candidatePort -le 5682 -and $candidatePort % 2 -eq 0 -and $candidatePort -eq $ExpectedPort)
}
if (-not (Test-EmulatorSerial $Serial $Port)) { throw "porta $Port invalida (par, 5554-5682): alvo recusado" }

function Step([string]$text) { Write-Host ($(if ($Plan) { '[plano] ' } else { '==> ' }) + $text) }

# Toda chamada adb leva -s emulator-N. `connect`/`disconnect`/`tcpip`/`pair` nunca aparecem aqui.
function Invoke-Adb([string[]]$a) {
  if (-not (Test-EmulatorSerial $Serial $Port)) { throw 'recusado: serial nao e emulator-N' }
  $out = & $Adb -s $Serial @a 2>&1 | Out-String
  if ($LASTEXITCODE -ne 0) { throw "adb $($a -join ' ') falhou: $out" }
  return $out.Trim()
}

function Assert-EmulatorOnly {
  # 1) nenhum dispositivo que nao seja emulador visivel no adb (a central por Wi-Fi/USB)
  $lines = (& $Adb devices 2>&1 | Out-String) -split "`r?`n" | Select-Object -Skip 1 | Where-Object { $_.Trim() }
  $bad = @($lines | ForEach-Object { ($_ -split '\s+')[0] } | Where-Object { $_ -notmatch '^emulator-\d+$' })
  if ($bad.Count -gt 0) { throw "ABORTADO: serial nao-emulador visivel em adb devices: $($bad -join ', ')" }
  # 2) o alvo e um emulador de verdade e nao parece a central
  foreach ($prop in 'ro.product.device', 'ro.hardware') {
    $value = (& $Adb -s $Serial shell getprop $prop 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not $value) { throw "recusado: $prop ausente/inconclusivo" }
    if ($value -match 'k2001|t3-|sun8i') { throw "recusado: alvo parece a central ($prop=$value)" }
  }
  $qemu = (& $Adb -s $Serial shell getprop ro.kernel.qemu 2>&1 | Out-String).Trim()
  if ($LASTEXITCODE -ne 0 -or $qemu -ne '1') { throw "recusado: ro.kernel.qemu nao confirma emulador ($qemu)" }
}

function Wait-Boot {
  $deadline = (Get-Date).AddSeconds($BootTimeoutSec)
  while ((Get-Date) -lt $deadline) {
    $v = (& $Adb -s $Serial shell getprop sys.boot_completed 2>$null | Out-String).Trim()
    if ($v -eq '1') { return }
    Start-Sleep -Seconds 3
  }
  throw "emulador nao terminou o boot em $BootTimeoutSec s"
}

# ---------------------------------------------------------------------------------------------------------------- plano
Write-Host "308 OS - emulador clicavel (Cockpit V3). AVD=$Avd serial=$Serial" -ForegroundColor Cyan
if ($Plan) { Write-Host '[plano] -DryRun/-Simulate: nada sera executado.' -ForegroundColor Yellow }

Step 'adb kill-server (reinicia o servidor adb local; nao toca a central)'
if (-not $Plan) { & $Adb kill-server 2>&1 | Out-Null }

Step "emulator -avd $Avd -port $Port -gpu swiftshader_indirect -no-snapshot -no-boot-anim  (COM JANELA: sem -no-window, sem janela oculta)"
if (-not $Plan) {
  if (-not (Test-Path -LiteralPath $Emu)) { throw "emulator.exe nao encontrado: $Emu" }
  Start-Process -FilePath $Emu -ArgumentList @('-avd', $Avd, '-port', "$Port", '-gpu', 'swiftshader_indirect', '-no-snapshot', '-no-boot-anim') | Out-Null
}

Step "aguardar $Serial e sys.boot_completed=1 (ate $BootTimeoutSec s)"
if (-not $Plan) { Start-Sleep -Seconds 10; Wait-Boot }

Step 'guarda: so emulador (adb devices sem nao-emulador; qemu=1; nao e a central)'
if (-not $Plan) { Assert-EmulatorOnly }

if ($Build) {
  Step "gradlew -Pemu assembleEvalDebug (JAVA_HOME=$Jdk17; APK so para o AVD x86_64, NUNCA para a central)"
  if (-not $Plan) {
    Push-Location (Join-Path $Root 'android')
    try {
      $env:JAVA_HOME = $Jdk17
      & .\gradlew.bat -Pemu assembleEvalDebug
      if ($LASTEXITCODE -ne 0) { throw "gradle falhou ($LASTEXITCODE)" }
    } finally { Pop-Location }
  }
} else {
  Step "usar APK ja compilado: $ApkPath (sem -Build)"
}
if (-not $Plan -and -not (Test-Path -LiteralPath $ApkPath)) { throw "APK nao encontrado: $ApkPath (rode com -Build)" }

Step 'guarda de novo antes de instalar (o build leva minutos)'
if (-not $Plan) { Assert-EmulatorOnly }

Step "adb -s $Serial install -r -t <apk>"
if (-not $Plan) { Write-Host (Invoke-Adb @('install', '-r', '-t', $ApkPath)) }

Step "pm grant $Pkg android.permission.RECORD_AUDIO"
if (-not $Plan) { Invoke-Adb @('shell', 'pm', 'grant', $Pkg, 'android.permission.RECORD_AUDIO') | Out-Null }

Step 'settings put secure show_ime_with_hard_keyboard 1'
if (-not $Plan) { Invoke-Adb @('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1') | Out-Null }

Step "am start -n $Pkg/br.os308.shell.MainActivity --es screen home"
if (-not $Plan) { Invoke-Adb @('shell', 'am', 'start', '-n', "$Pkg/br.os308.shell.MainActivity", '--es', 'screen', 'home') | Out-Null }

Step 'resumo: AVD, versionName/versionCode, commit, SHA-256 do APK'
if ($Plan) {
  Write-Host "[plano] AVD=$Avd ($Serial) | versionName/versionCode via 'dumpsys package $Pkg' | commit via 'git rev-parse --short HEAD' | SHA-256 de $ApkPath"
  Write-Host '[plano] o emulador NAO e encerrado ao final.'
  return
}
$dump = Invoke-Adb @('shell', 'dumpsys', 'package', $Pkg)
$vc = if ($dump -match 'versionCode=(\d+)') { $Matches[1] } else { '?' }
$vn = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { '?' }
$commit = (& git -C $Root rev-parse --short HEAD 2>$null | Out-String).Trim()
$sha = (Get-FileHash -LiteralPath $ApkPath -Algorithm SHA256).Hash.ToLowerInvariant()
Write-Host ''
Write-Host "AVD:          $Avd ($Serial, 1024x600@160, API 25)"
Write-Host "Pacote:       $Pkg  versionName=$vn  versionCode=$vc"
Write-Host "Commit:       $commit"
Write-Host "APK:          $ApkPath"
Write-Host "SHA-256:      $sha"
Write-Host 'Emulador ABERTO (nao encerrado). Cenarios: Painel SIMULADO > Cenarios de demonstracao. Tudo SIMULADO; nada vai a central.' -ForegroundColor Green
