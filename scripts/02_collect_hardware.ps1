<#
.SYNOPSIS  Coleta propriedades e informações de hardware (redigidas). Somente leitura.
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 60)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

$cmds = [ordered]@{
    getprop  = 'getprop'
    cpuinfo  = 'cat /proc/cpuinfo'
    meminfo  = 'cat /proc/meminfo'
    uname    = 'uname -a'
    wm_size  = 'wm size'
    wm_dens  = 'wm density'
    df       = 'df'
    selinux  = 'getenforce 2>/dev/null'
    id       = 'id'
}
$raw = [ordered]@{}
foreach ($k in $cmds.Keys) {
    $raw[$k] = Invoke-308Shell $cmds[$k] -AllowFailure
    Save-308Text $raw[$k] "hardware\$k.txt" | Out-Null
}

# getprop -> dicionário (já redigido)
$props = [ordered]@{}
foreach ($l in ($raw.getprop -split "`n")) { if ($l -match '^\[(?<k>[^\]]+)\]:\s*\[(?<v>.*)\]$') { $props[$Matches.k] = $Matches.v } }
function P([string]$k) { if ($props.Contains($k)) { $props[$k] } else { $null } }

$memKb = if ($raw.meminfo -match 'MemTotal:\s+(\d+)') { [int64]$Matches[1] } else { $null }
$cores = ([regex]::Matches($raw.cpuinfo, '(?m)^processor\s*:')).Count
$summary = [ordered]@{
    model = P 'ro.product.model'; device = P 'ro.product.device'; board = P 'ro.product.board'
    platform = P 'ro.board.platform'; hardware = P 'ro.hardware'
    abi = P 'ro.product.cpu.abilist'; android = P 'ro.build.version.release'; sdk = P 'ro.build.version.sdk'
    build = P 'ro.build.display.id'; fingerprint = P 'ro.build.fingerprint'; build_type = P 'ro.build.type'
    tags = P 'ro.build.tags'; security_patch = P 'ro.build.version.security_patch'
    debuggable = P 'ro.debuggable'; secure = P 'ro.secure'
    cores = $cores; mem_kb = $memKb
    kernel = ($raw.uname.Trim())
    screen = ($raw.wm_size -replace '.*:\s*', '').Trim(); density = ($raw.wm_dens -replace '.*:\s*', '').Trim()
    selinux = $raw.selinux.Trim(); adb_root = ($raw.id -match 'uid=0\(')
    wifi = P 'wlan.hardware.info'
    nwd = [ordered]@{}
}
foreach ($k in $props.Keys) { if ($k -match '(?i)nwd|mcu|can|backcar|radio|vehicle') { $summary.nwd[$k] = $props[$k] } }

Save-308Json $props 'hardware_props.json' | Out-Null
Save-308Json $summary 'hardware.json' | Out-Null
Write-Host ("Hardware: {0} / {1} / Android {2} (SDK {3}) / {4} núcleos / {5} kB" -f $summary.model, $summary.hardware, $summary.android, $summary.sdk, $summary.cores, $summary.mem_kb)
