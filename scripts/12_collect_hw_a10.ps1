<#
.SYNOPSIS
  SÓ LEITURA: coleta de hardware para a trilha Android 10 (ADR-011), complemento do script 11.
  I2C (nomes e drivers ligados), ALSA, iomem, interrupts, input, fb/disp, debugfs gpio/pinmux (se já montado),
  reguladores, mmc, sdio, usb, tty, módulos, cmdline, revisão de placa e temperatura.

.DESCRIPTION
  Todo comando passa pela guarda do Adb308 (só cat/ls/readlink com caminhos absolutos; globs permitidos).
  Nada é escrito na central; nada é montado (o debugfs só é lido se já estiver montado). Saída em
  diagnostics/<sessão>/hw_a10/ (fora do Git) com manifest.json. Itens ausentes viram 'absent', não erro.
  Executado pela primeira vez (via comandos avulsos equivalentes) em 2026-11-30: diagnostics/session_20261130_174049/hw_a10_readonly*.txt.

.EXAMPLE
  pwsh scripts/12_collect_hw_a10.ps1 -Ip 10.170.112.34
  pwsh scripts/12_collect_hw_a10.ps1 -Simulate
#>
[CmdletBinding()]
param(
  [string]$Ip, [int]$Port = 5555, [string]$Serial, [string]$SessionDir,
  [switch]$Simulate, [switch]$DryRun
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$ExpectedDevice = 't3-k2001-nwd'
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir

if ($Ip) {
  $global:LASTEXITCODE = 0
  $ca = @{ SessionDir = $ctx.SessionDir; Ip = $Ip; Port = $Port }
  if ($Simulate) { $ca.Simulate = $true } elseif ($DryRun) { $ca.DryRun = $true }
  & (Join-Path $PSScriptRoot '01_connect.ps1') @ca | Out-Null
  if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) { throw "Conexão (01_connect) falhou com código $LASTEXITCODE" }
  $ctx = Get-308Context
}

if ($mode -eq 'Live') {
  $dev = (Invoke-308Shell 'getprop ro.product.device').Trim()
  if ($dev -ne $ExpectedDevice) { throw "Pré-voo: ro.product.device='$dev' difere de '$ExpectedDevice'. Abortado." }
}

$out = Join-Path $ctx.SessionDir 'hw_a10'
New-Item -ItemType Directory -Force -Path $out | Out-Null

# nome -> comando (somente cat/ls/readlink; a guarda recusa qualquer outra coisa)
$Items = [ordered]@{
  'i2c_devices'     = 'ls -l /sys/bus/i2c/devices/'
  'i2c_names'       = 'cat /sys/bus/i2c/devices/*/name'
  'i2c_drivers'     = 'ls -l /sys/bus/i2c/devices/*/driver'
  'asound_cards'    = 'cat /proc/asound/cards'
  'asound_pcm'      = 'cat /proc/asound/pcm'
  'iomem'           = 'cat /proc/iomem'
  'interrupts'      = 'cat /proc/interrupts'
  'input_devices'   = 'cat /proc/bus/input/devices'
  'fb0_modes'       = 'cat /sys/class/graphics/fb0/modes'
  'fb0_virtual'     = 'cat /sys/class/graphics/fb0/virtual_size'
  'disp_sys'        = 'cat /sys/class/disp/disp/attr/sys'
  'gpio_debug'      = 'cat /sys/kernel/debug/gpio'
  'pinmux_pins'     = 'cat /sys/kernel/debug/pinctrl/*/pinmux-pins'
  'regulator_names' = 'cat /sys/class/regulator/*/name'
  'regulator_uv'    = 'cat /sys/class/regulator/*/microvolts'
  'mmc_hosts'       = 'ls -l /sys/class/mmc_host/'
  'sdio_vendor'     = 'cat /sys/bus/sdio/devices/*/vendor'
  'sdio_device'     = 'cat /sys/bus/sdio/devices/*/device'
  'usb_buses'       = 'ls -l /sys/bus/usb/devices/'
  'usb_products'    = 'cat /sys/bus/usb/devices/*/product'
  'tty'             = 'ls -l /sys/class/tty/'
  'modules'         = 'cat /proc/modules'
  'cmdline'         = 'cat /proc/cmdline'
  'cpuinfo'         = 'cat /proc/cpuinfo'
  'board_hw_ver'    = 'cat /sys/devices/platform/sw-board-ctrl/hw_ver'
  'thermal_type'    = 'cat /sys/class/thermal/thermal_zone0/type'
  'thermal_temp'    = 'cat /sys/class/thermal/thermal_zone0/temp'
  'devicetree'      = 'ls /sys/firmware/devicetree/base'
}

$records = [System.Collections.Generic.List[object]]::new()
foreach ($k in $Items.Keys) {
  $cmd = $Items[$k]
  $rec = [ordered]@{ name = $k; command = $cmd; status = 'pending' }
  if ($mode -eq 'DryRun') {
    $null = Invoke-308Shell $cmd -AllowFailure        # registra no log e passa pela guarda, sem executar
    $rec.status = 'dry-run'; $records.Add($rec); continue
  }
  $text = Invoke-308Shell "$cmd 2>&1" -AllowFailure
  $file = Join-Path $out "$k.txt"
  Set-Content -LiteralPath $file -Value $text -Encoding utf8
  $rec.lines = @($text -split "`n" | Where-Object { $_ -ne '' }).Count
  $rec.sha256 = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLower()
  $rec.status = if ($mode -eq 'Simulate') { 'simulated' }
                elseif ($text -match 'No such file or directory|Permission denied' -and $rec.lines -le 2) { 'absent' }
                elseif ($rec.lines -eq 0) { 'empty' } else { 'ok' }
  $records.Add($rec)
}

$manifest = [ordered]@{
  tool = 'scripts/12_collect_hw_a10.ps1'; created = (Get-Date -Format 's'); mode = $mode; simulated = ($mode -ne 'Live')
  expected_device = $ExpectedDevice; read_only = $true; items = $records
  note = 'Só leitura (cat/ls/readlink pela guarda). Cruzar com o DTB lido pelo script 11 (docs/firmware/K2001N_HARDWARE_MATRIX.md §0.1).'
}
$manifest | ConvertTo-Json -Depth 6 | Set-Content -Path (Join-Path $out 'manifest.json') -Encoding utf8
Write-Host "Saída: $out"
foreach ($r in $records) { Write-Host ("{0,-16} {1,-9} {2}" -f $r.name, $r.status, $(if ($r.Contains('lines')) { "$($r.lines) linha(s)" } else { '' })) }
