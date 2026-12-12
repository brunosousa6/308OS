<#
308OS — Coleta passiva de valores do EQ NWD. Nao altera o som, nunca escreve Settings,
nao reinicia a central, nao executa `adb connect`, `adb root`, `adb shell su`.
Rode SOMENTE com o carro estacionado e autorizacao do proprietario.
Uso:
  pwsh SCRIPTS/coleta_audio_readonly.ps1 -Serial 'SERIAL-ADB' -OutputDir './diagnostics/audio_boot_manual' -Live
Sem -Live faz somente dry-run (nao conecta).
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)][string]$Serial,
  [string]$OutputDir = './diagnostics/audio_boot_manual',
  [switch]$Live
)
$ErrorActionPreference = 'Stop'
if ($Serial -notmatch '^[A-Za-z0-9][A-Za-z0-9._:-]{0,160}$') { throw 'Serial contem caracteres invalidos' }
$Keys = @(
 'mcu_state','arm_ctrl_ic','arm_ctrl_dsp','mcu_eq','mcu_bass','mcu_treble','mcu_tenor',
 'mcu_heavy_bass','mcu_balance','mcu_fader','mcu_state_equal',
 'mcu_max_treble_tenor_bass_volume','mcu_max_balance_fader','dsp_max_eq',
 'dsp_eq_32hz','dsp_eq_64hz','dsp_eq_125hz','dsp_eq_250hz','dsp_eq_500hz',
 'dsp_eq_1khz','dsp_eq_2Khz','dsp_eq_4Khz','dsp_eq_8Khz','dsp_eq_16Khz',
 'mcu_current_source','mcu_backcar_state','key_bt_state'
)
if (-not $Live) {
  Write-Host "DRY-RUN: adb -s SERIAL shell getprop/uptime/settings get system (SOMENTE LEITURA); $($Keys.Count) chaves."
  Write-Host "Para coleta real: -Live com a central parada. Saida local: $OutputDir"
  return
}
$Adb = Get-Command adb -ErrorAction Stop
$Target = [IO.Path]::GetFullPath($OutputDir)
New-Item -Path $Target -ItemType Directory -Force | Out-Null
$when = (Get-Date).ToString('yyyyMMdd_HHmmss')
$Out = Join-Path $Target "nwd_eq_readonly_$when.txt"
$lines = [Collections.Generic.List[string]]::new()
$lines.Add("UTC=$([DateTime]::UtcNow.ToString('o'))")
$lines.Add('MODE=READ_ONLY')
function Read-Adb([string[]]$parts) {
  $value = & $Adb.Source -s $Serial @parts 2>&1
  if ($LASTEXITCODE -ne 0) { return "ERROR_EXIT_$LASTEXITCODE" }
  return ($value | Out-String).Trim()
}
$lines.Add('device=' + (Read-Adb -parts @('shell','getprop','ro.product.device')))
$lines.Add('android=' + (Read-Adb -parts @('shell','getprop','ro.build.version.release')))
$lines.Add('build=' + (Read-Adb -parts @('shell','getprop','ro.build.fingerprint')))
$lines.Add('uptime=' + (Read-Adb -parts @('shell','cat','/proc/uptime')))
foreach ($key in $Keys) {
  $val = Read-Adb -parts @('shell','settings','get','system',$key)
  $lines.Add("$key=$val")
}
[IO.File]::WriteAllLines($Out, $lines)
Write-Host "Coleta passiva gravada: $Out"
