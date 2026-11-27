<#
.SYNOPSIS  Sequência automatizada de diagnóstico do 308 OS.

  Padrão (somente leitura):  01 conectar → 02 hardware → 03 partições → 04 apps → 05 vendor → 06 kernel → 09 relatório
  Backup (opcional):         + 07 backup → 08 verificação, SOMENTE com -Backup -Authorize -MapHash <hash>
                              (o MapHash é exibido pelo passo 03; rode primeiro sem -Backup e revise o mapa).
                              Com -SkipTo 7 passe -Ip (ou -Serial): o passo 1 é pulado e o 07 conecta por conta própria.

.EXAMPLE  pwsh scripts/run_diagnostics.ps1 -Simulate
.EXAMPLE  pwsh scripts/run_diagnostics.ps1 -Ip 10.218.76.34
.EXAMPLE  pwsh scripts/run_diagnostics.ps1 -Ip 10.218.76.34 -SessionDir diagnostics\session_X -SkipTo 7 -Backup -Authorize -MapHash 0123abcd...
#>
[CmdletBinding()]
param(
    [string]$Ip, [int]$Port = 5555, [string]$Serial,
    [switch]$Simulate, [switch]$DryRun,
    [string]$SessionDir,
    [ValidateRange(1,9)][int]$SkipTo = 1,
    [switch]$NoPull,
    [switch]$Backup, [switch]$Authorize, [string]$MapHash, [string[]]$Partitions
)
$ErrorActionPreference = 'Stop'
$S = $PSScriptRoot
Import-Module (Join-Path $S 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir
$SessionDir = $ctx.SessionDir
$common = @{ SessionDir = $SessionDir }
if ($Simulate) { $common.Simulate = $true }
if ($DryRun)   { $common.DryRun = $true }

$steps = [ordered]@{}
$script:DeviceLost = $false
function Step([int]$n, [string]$name, [scriptblock]$body) {
    if ($n -lt $SkipTo) { return }
    Write-Host "`n━━ [$n] $name" -ForegroundColor Cyan
    $sw = [Diagnostics.Stopwatch]::StartNew()
    # Etapas 2–8 falam com a central: em Live, conferir conexão antes (e depois). Sem conexão a etapa NÃO é 'ok'
    # (em 2026-11-27 o Wi-Fi caiu no passo 4 e os passos 5–6 gravaram arquivos vazios marcados como ok).
    $needsDevice = ($mode -eq 'Live' -and $n -ge 2 -and $n -le 8)
    if ($needsDevice) {
        if ($script:DeviceLost -or -not ((Test-308DeviceOnline) -or (Restore-308Connection))) {
            $script:DeviceLost = $true
            $steps["$n"] = @{ name = $name; status = 'offline'; error = 'central offline: etapa não executada (rode de novo com -SkipTo)'; sec = 0 }
            Write-308Log "passo $n pulado: central offline" 'ERROR'
            return
        }
    }
    try {
        & $body
        $st = 'ok'
        if ($needsDevice -and -not ((Test-308DeviceOnline) -or (Restore-308Connection))) {
            $script:DeviceLost = $true; $st = 'interrompido'
            Write-308Log "passo ${n}: conexão perdida durante a etapa; dados possivelmente incompletos" 'ERROR'
        }
        $steps["$n"] = @{ name = $name; status = $st; sec = [math]::Round($sw.Elapsed.TotalSeconds, 1) }
        if ($st -ne 'ok') { $steps["$n"].error = 'conexão perdida durante a etapa; refazer com -SkipTo' }
    }
    catch {
        $steps["$n"] = @{ name = $name; status = 'error'; error = $_.Exception.Message; sec = [math]::Round($sw.Elapsed.TotalSeconds, 1) }
        Write-308Log "passo $n falhou: $($_.Exception.Message)" 'ERROR'
        if ($n -eq 1) { throw }      # sem conexão não há o que fazer
    }
}

Step 1 'Conectar' {
    $a = $common.Clone(); if ($Ip) { $a.Ip = $Ip; $a.Port = $Port }; if ($Serial) { $a.Serial = $Serial }
    & "$S\01_connect.ps1" @a | Out-Null
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) { throw "01_connect saiu com $LASTEXITCODE" }
}
$pullArgs = $common.Clone(); if ($NoPull) { $pullArgs.NoPull = $true }
Step 2 'Hardware'   { & "$S\02_collect_hardware.ps1" @common }
Step 3 'Partições'  { & "$S\03_map_partitions.ps1" @common }
Step 4 'Apps'       { & "$S\04_collect_system_apps.ps1" @pullArgs }
Step 5 'Vendor'     { & "$S\05_collect_vendor_files.ps1" @pullArgs }
Step 6 'Kernel'     { & "$S\06_analyze_kernel.ps1" @common }
if ($Backup) {
    Step 7 'Backup de partições' {
        $b = $common.Clone(); $b.Authorize = [bool]$Authorize; $b.MapHash = $MapHash
        if ($Partitions) { $b.Partitions = $Partitions }
        # -SkipTo >1 pula o passo 1: o 07 conecta sozinho (com -Ip) ou exige central já online / -Serial
        if ($SkipTo -gt 1) { if ($Ip) { $b.Ip = $Ip; $b.Port = $Port }; if ($Serial) { $b.Serial = $Serial } }
        $script:BackupDir = & "$S\07_backup_partitions.ps1" @b | Select-Object -Last 1
    }
    Step 8 'Verificação do backup' {
        if (-not $script:BackupDir) { throw 'sem diretório de backup' }
        & "$S\08_verify_backups.ps1" -BackupDir $script:BackupDir
        if ($LASTEXITCODE -eq 2) { throw 'verificação PARCIAL (cobertura ou hash remoto incompletos; não é backup verificado)' }
        if ($LASTEXITCODE -ne 0) { throw 'verificação reprovou' }
    }
} elseif ($SkipTo -le 7) {
    $pm = Read-308Json 'partition_map.json'
    if ($pm) { Write-Host "`nBackup não solicitado. Para autorizar após revisar o mapa: -SkipTo 7 -Backup -Authorize -MapHash $($pm.data.map_hash)" -ForegroundColor Yellow }
}
Step 9 'Relatório' { $script:Report = & "$S\09_generate_report.ps1" -SessionDir $SessionDir }

Save-308Json $steps 'run_summary.json' | Out-Null
Write-Host "`nResumo:" -ForegroundColor Cyan
$steps.GetEnumerator() | ForEach-Object { '{0,2} {1,-24} {2,-6} {3,5}s {4}' -f $_.Key, $_.Value.name, $_.Value.status, $_.Value.sec, $_.Value.error } | Write-Host
Write-Host "Sessão: $SessionDir"
if ($script:Report) { Write-Host "Relatório: $script:Report" }
if ($steps.Values | Where-Object { $_.status -ne 'ok' }) { exit 1 }
