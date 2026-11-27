<#
.SYNOPSIS  Verifica a integridade de um diretório de backup (offline: não precisa da central).
           Recalcula SHA-256, confere tamanho esperado, detecta .part e itens ausentes.

  "ÍNTEGRO" exige TODAS as partições não pessoais do mapa (manifest.map_partitions) presentes, com status 'ok',
  arquivo/tamanho/SHA-256 conferidos e hash remoto sha256sum (md5sum/sha1sum ou 'ok-unverified' => no máximo PARCIAL).
  Em manifesto SIMULADO o algoritmo aceito é 'simulated' (e o resultado é sempre marcado SIMULADO).
  Manifesto sem map_partitions (versão anterior do 07): cobertura desconhecida => no máximo PARCIAL.
  Códigos de saída: 0 = ÍNTEGRO · 2 = PARCIAL · 1 = PROBLEMAS (corrupção, item ausente/falho, .part, manifesto vazio).
  Integridade do backup NÃO prova que a restauração seja possível (procedimento de restauração: não verificado).
#>
[CmdletBinding()]
param([Parameter(Mandatory)][string]$BackupDir, [switch]$Quiet)
$ErrorActionPreference = 'Stop'
$manifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) { throw "manifest.json não encontrado em $BackupDir" }
$m = Get-Content $manifestPath -Raw | ConvertFrom-Json -AsHashtable
$simulated = [bool]$m.simulated
$wantAlgo = if ($simulated) { 'simulated' } else { 'sha256sum' }
$results = @()
foreach ($name in ($m.items.Keys | Sort-Object)) {
    $it = $m.items[$name]
    $img = Join-Path $BackupDir "$name.img"
    $r = [ordered]@{ name = $name; manifest_status = $it.status; remote_algo = $it.remote_algo; file = (Test-Path $img); size_ok = $false; sha_ok = $false; verdict = 'FAIL' }
    if ($r.file) {
        $len = (Get-Item $img).Length
        $r.size_ok = ($len -eq [int64]$it.expected_size)
        $r.sha_ok  = ((Get-FileHash $img -Algorithm SHA256).Hash.ToLower() -eq $it.sha256)
    }
    $intact = $r.file -and $r.size_ok -and $r.sha_ok
    $r.verdict = if (-not $intact -or "$($it.status)" -notlike 'ok*') { 'FAIL' }
                 elseif ($it.status -eq 'ok' -and $it.remote_algo -eq $wantAlgo) { 'OK' }
                 elseif ($it.status -eq 'ok-unverified') { 'PARCIAL (sem hash remoto)' }
                 elseif ($it.status -eq 'ok' -and $it.remote_algo) { "PARCIAL ($($it.remote_algo) é fraco; exigido $wantAlgo)" }
                 else { 'PARCIAL (sem algoritmo remoto registrado)' }
    $results += [pscustomobject]$r
}
$partials = @(Get-ChildItem $BackupDir -Filter '*.part' -ErrorAction SilentlyContinue)

# cobertura: partições não pessoais com tamanho conhecido do mapa da sessão
$covKnown = $m.ContainsKey('map_partitions') -and $null -ne $m.map_partitions
$required = if ($covKnown) { @($m.map_partitions | Where-Object { -not $_.personal -and $_.size_bytes -gt 0 } | ForEach-Object { $_.name }) } else { @() }
$okNames = @($results | Where-Object { $_.verdict -eq 'OK' } | ForEach-Object { $_.name })
$covOk = @($required | Where-Object { $_ -in $okNames })
$covMissing = @($required | Where-Object { $_ -notin $okNames })
$coverage = [ordered]@{ known = $covKnown; ok = $covOk.Count; required = $required.Count; missing_or_not_ok = $covMissing; text = $(if ($covKnown) { "$($covOk.Count)/$($required.Count)" } else { 'desconhecida' }) }

$hasFail = [bool]($results | Where-Object { $_.verdict -eq 'FAIL' })
$hasPartialItem = [bool]($results | Where-Object { $_.verdict -like 'PARCIAL*' })
$status = if ($hasFail -or $partials.Count -gt 0 -or $results.Count -eq 0) { 'PROBLEMAS' }
          elseif ($covKnown -and $covMissing.Count -eq 0 -and -not $hasPartialItem) { 'INTEGRO' }
          else { 'PARCIAL' }
$report = [ordered]@{
    backup_dir = (Resolve-Path $BackupDir).Path; simulated = $simulated; map_hash = $m.map_hash
    checked = (Get-Date).ToString('s'); items = $results; partial_files = @($partials.Name)
    coverage = $coverage; required_remote_algo = $wantAlgo; status = $status; all_ok = ($status -eq 'INTEGRO')
    note = 'Integridade do backup não comprova que a restauração seja possível (restauração: não verificada).'
}
$report | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $BackupDir 'verify.json') -Encoding utf8
if (-not $Quiet) {
    if ($simulated) { Write-Host '*** BACKUP SIMULADO ***' -ForegroundColor Magenta }
    $results | Format-Table name, manifest_status, remote_algo, file, size_ok, sha_ok, verdict -AutoSize | Out-String | Write-Host
    if ($partials) { Write-Warning "Arquivos incompletos: $($partials.Name -join ', ')" }
    Write-Host "Cobertura (partições não pessoais do mapa com status ok e hash $wantAlgo): $($coverage.text)"
    if ($covMissing) { Write-Host "  ausentes ou não ok: $($covMissing -join ', ')" }
    Write-Host ("Resultado: {0}" -f $(switch ($status) { 'INTEGRO' { 'ÍNTEGRO (cobertura completa; não prova que a restauração seja possível)' } 'PARCIAL' { 'PARCIAL (não pode ser chamado de backup verificado)' } default { 'PROBLEMAS ENCONTRADOS' } }))
}
exit $(switch ($status) { 'INTEGRO' { 0 } 'PARCIAL' { 2 } default { 1 } })
