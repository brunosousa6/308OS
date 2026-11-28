<#
.SYNOPSIS  Observação dos serviços NWD (seção 4 do NEXT_CONNECTION). Somente leitura, tudo pela guarda do Adb308.
  Substitui os comandos manuais com 'adb shell' (sem guarda) e '| grep' (recusado pela guarda): a central só
  recebe leituras da lista de permissões; os filtros (nwd/mcu/can, multiwindow, PIDs) rodam aqui no PC.

  -Snapshot <rotulo>  grava só um despejo de logcat (logcat -d) com o rótulo, para repetir durante cada ação no carro
                      (engatar a ré, volante, volume, porta). NUNCA usar am broadcast/input para provocar eventos.
.EXAMPLE  pwsh scripts/10_observe_nwd.ps1 -SessionDir diagnostics\session_X
.EXAMPLE  pwsh scripts/10_observe_nwd.ps1 -SessionDir diagnostics\session_X -Snapshot re_engatada
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 60,
      [ValidatePattern('^[A-Za-z0-9_\-]{1,40}$')][string]$Snapshot)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec
$Pattern = '(?i)nwd|mcu|\bcan\b|canbus|backcar|reverse'

function Get-Matching([string]$Text, [string]$Rx) { @($Text -split "`n" | Where-Object { $_ -match $Rx }) }

if ($Snapshot) {
    $log = Invoke-308Shell 'logcat -d -b all -v threadtime' -AllowFailure -TimeoutSec 120
    $stamp = Get-Date -Format 'HHmmss'
    Save-308Text $log "nwd\logcat_${stamp}_$Snapshot.txt" | Out-Null
    $hits = Get-Matching $log $Pattern
    Save-308Text ($hits -join "`n") "nwd\logcat_${stamp}_${Snapshot}_filtrado.txt" | Out-Null
    Write-Host ("Snapshot '{0}': {1} linhas, {2} com nwd/mcu/can" -f $Snapshot, ($log -split "`n").Count, $hits.Count)
    return
}

$cmds = [ordered]@{
    services_nwd  = 'dumpsys activity services com.nwd'
    media_session = 'dumpsys media_session'
    ps            = 'ps'   # Android 7.1 (toolbox): 'ps -A' dá "bad pid '-A'"; sem argumentos já lista tudo
    logcat        = 'logcat -d -b all -v threadtime'
    getprop       = 'getprop'
    freeform      = 'settings get global enable_freeform_support'
    # estado espelhado pela NWD em Settings.System (nomes do nwd-re, docs/research/NWD_REVERSE_ENGINEERING.md)
    mcu_backcar   = 'settings get system mcu_backcar_state'
    mcu_handbrake = 'settings get system mcu_hand_break'
    mcu_state     = 'settings get system mcu_state'
    mcu_mute      = 'settings get system mcu_mute_state'
    # ADR-007 (2026-11-28): estado inicial de iluminação/aviso de porta, fonte atual, BT e rádio (só leitura, sem dado pessoal)
    mcu_nosource  = 'settings get system mcu_no_source_device_state'
    can_door      = 'settings get system can_door_show_state'
    mcu_source    = 'settings get system mcu_current_source'
    mcu_volume    = 'settings get system mcu_system_volume'
    bt_state      = 'settings get system key_bt_state'
    bt_a2dp       = 'settings get system key_bt_a2dp_state'
    radio_state   = 'settings get system nwd_radio_state'
    iw_list       = 'iw list'
    wireless      = 'cat /proc/net/wireless'
}
$out = [ordered]@{}
foreach ($k in $cmds.Keys) {
    $out[$k] = Invoke-308Shell $cmds[$k] -AllowFailure -TimeoutSec 120
    Save-308Text $out[$k] "nwd\$k.txt" | Out-Null
}

# PIDs dos processos NWD (no PC) → descritores abertos (qual /dev/ttyS* o MCU usa)
$procs = @()
foreach ($line in ($out.ps -split "`n")) {
    $f = @($line.Trim() -split '\s+')
    if ($f.Count -ge 2 -and $f[-1] -match '^com\.nwd' -and $f[1] -match '^\d+$') { $procs += [pscustomobject]@{ pid = [int]$f[1]; name = $f[-1] } }
}
$fds = [ordered]@{}
foreach ($p in $procs) {
    $txt = Invoke-308Shell "ls -l /proc/$($p.pid)/fd" -AllowFailure -TimeoutSec 30
    Save-308Text $txt "nwd\fd_$($p.name)_$($p.pid).txt" | Out-Null
    $fds[$p.name] = @(Get-Matching $txt '/dev/(tty\w+|spidev\S*|i2c-\d+|can\d+|input/event\d+)' | ForEach-Object { if ($_ -match '-> (\S+)') { $Matches[1] } } | Sort-Object -Unique)
}

$logHits = Get-Matching $out.logcat $Pattern
Save-308Text ($logHits -join "`n") 'nwd\logcat_filtrado.txt' | Out-Null
$summary = [ordered]@{
    nwd_processes        = $procs
    nwd_device_nodes     = $fds
    services_mentions    = (Get-Matching $out.services_nwd 'ServiceRecord').Count
    media_session_nwd    = @(Get-Matching $out.media_session '(?i)nwd')
    logcat_nwd_lines     = $logHits.Count
    multiwindow_props    = @(Get-Matching $out.getprop '(?i)multiwindow|freeform')
    freeform_setting     = $out.freeform.Trim()
    wifi_5ghz_hint       = [bool]($out.iw_list -match '\b5[0-9]{3} MHz')
    note = 'Nós de dispositivo abertos por com.nwd.* são EVIDÊNCIA de qual porta o MCU usa, não do protocolo. Não inferir formato de mensagem.'
}
Save-308Json $summary 'nwd_observe.json' | Out-Null
Write-Host ("NWD: {0} processos, nós: {1} | logcat nwd/mcu/can: {2} linhas" -f $procs.Count,
    (($fds.Values | ForEach-Object { $_ }) -join ','), $logHits.Count)
