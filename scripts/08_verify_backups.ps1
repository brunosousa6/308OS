<#
.SYNOPSIS  Verifica a integridade de um diretório de backup (offline: não precisa da central).
           Recalcula SHA-256, confere tamanho esperado, detecta .part e itens ausentes. Exit 0 = íntegro.
#>
[CmdletBinding()]
param([Parameter(Mandatory)][string]$BackupDir, [switch]$Quiet)
$ErrorActionPreference = 'Stop'
$manifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) { throw "manifest.json não encontrado em $BackupDir" }
$m = Get-Content $manifestPath -Raw | ConvertFrom-Json -AsHashtable
$results = @()
foreach ($name in ($m.items.Keys | Sort-Object)) {
    $it = $m.items[$name]
    $img = Join-Path $BackupDir "$name.img"
    $r = [ordered]@{ name = $name; manifest_status = $it.status; file = (Test-Path $img); size_ok = $false; sha_ok = $false; verdict = 'FAIL' }
    if ($r.file) {
        $len = (Get-Item $img).Length
        $r.size_ok = ($len -eq [int64]$it.expected_size)
        $r.sha_ok  = ((Get-FileHash $img -Algorithm SHA256).Hash.ToLower() -eq $it.sha256)
    }
    $r.verdict = if ($r.file -and $r.size_ok -and $r.sha_ok -and $it.status -eq 'ok') { 'OK' }
                 elseif ($r.file -and $r.size_ok -and $r.sha_ok -and $it.status -eq 'ok-unverified') { 'OK (sem hash remoto)' }
                 else { 'FAIL' }
    $results += [pscustomobject]$r
}
$partials = @(Get-ChildItem $BackupDir -Filter '*.part' -ErrorAction SilentlyContinue)
$report = [ordered]@{
    backup_dir = (Resolve-Path $BackupDir).Path; simulated = [bool]$m.simulated; map_hash = $m.map_hash
    checked = (Get-Date).ToString('s'); items = $results; partial_files = @($partials.Name)
    all_ok = (-not ($results | Where-Object { $_.verdict -eq 'FAIL' })) -and $partials.Count -eq 0 -and $results.Count -gt 0
}
$report | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $BackupDir 'verify.json') -Encoding utf8
if (-not $Quiet) {
    if ($m.simulated) { Write-Host '*** BACKUP SIMULADO ***' -ForegroundColor Magenta }
    $results | Format-Table name, manifest_status, file, size_ok, sha_ok, verdict -AutoSize | Out-String | Write-Host
    if ($partials) { Write-Warning "Arquivos incompletos: $($partials.Name -join ', ')" }
    Write-Host ("Resultado: {0}" -f $(if ($report.all_ok) { 'ÍNTEGRO' } else { 'PROBLEMAS ENCONTRADOS' }))
}
if ($report.all_ok) { exit 0 } else { exit 1 }
