<#
.SYNOPSIS  Verifica a integridade de um diretório de backup (offline: não precisa da central).
           Recalcula SHA-256, confere tamanho esperado, detecta .part e itens ausentes.

  "ÍNTEGRO" exige TODAS as partições não pessoais do mapa (manifest.map_partitions) presentes, com status 'ok',
  arquivo/tamanho/SHA-256 conferidos e hash remoto sha256sum (md5sum/sha1sum ou 'ok-unverified' => no máximo PARCIAL).
  Em manifesto SIMULADO o algoritmo aceito é 'simulated' (e o resultado é sempre marcado SIMULADO).
  Manifesto sem map_partitions (versão anterior do 07): cobertura desconhecida => no máximo PARCIAL.
  Códigos de saída: 0 = ÍNTEGRO · 2 = PARCIAL · 1 = PROBLEMAS (corrupção, item ausente/falho, .part, manifesto vazio).
  Integridade do backup NÃO prova que a restauração seja possível (campo recovery_status, separado: 'não verificado').

  Política de hash (D1 PENDENTE; o padrão não muda): itens gravados com -HashPolicy sha1-origin+sha256 (07) têm o SHA-1 de origem
  (sha1sum da central) comparado com o SHA-1 recalculado AQUI, sempre: divergência => FAIL (sinal de corrupção). Mesmo assim, sem
  -AcceptHashPolicy esses itens continuam PARCIAL (sha1sum é fraco; o padrão exige sha256sum). Com -AcceptHashPolicy (opt-in explícito)
  o item vale OK sob a política e o resultado registra status_basis = 'opt-in:sha1-origin+sha256'.
  Leitura dupla (item.double_read) registrada e divergente => FAIL.
  verify.json traz scope_coverage (escopo declarado pelo 07: lote/partições) separada da cobertura do mapa inteiro.
#>
[CmdletBinding()]
param([Parameter(Mandatory)][string]$BackupDir, [switch]$Quiet, [switch]$AcceptHashPolicy)
$ErrorActionPreference = 'Stop'
$manifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) { throw "manifest.json não encontrado em $BackupDir" }
$m = Get-Content $manifestPath -Raw | ConvertFrom-Json -AsHashtable
$simulated = [bool]$m.simulated
$wantAlgo = if ($simulated) { 'simulated' } else { 'sha256sum' }
$polName = 'sha1-origin+sha256'
$results = @()
foreach ($name in ($m.items.Keys | Sort-Object)) {
    $it = $m.items[$name]
    $img = Join-Path $BackupDir "$name.img"
    $isPol = ($it.Contains('hash_policy') -and $it.hash_policy -eq $polName)
    $r = [ordered]@{ name = $name; manifest_status = $it.status; remote_algo = $it.remote_algo; hash_policy = $(if ($it.Contains('hash_policy')) { $it.hash_policy } else { 'default' })
                     file = (Test-Path $img); size_ok = $false; sha_ok = $false; origin_sha1_ok = $null; double_read = $null; verdict = 'FAIL' }
    if ($r.file) {
        $len = (Get-Item $img).Length
        $r.size_ok = ($len -eq [int64]$it.expected_size)
        $r.sha_ok  = ((Get-FileHash $img -Algorithm SHA256).Hash.ToLower() -eq $it.sha256)
        if ($isPol) {
            # SHA-1 local recalculado agora vs SHA-1 de origem (sha1sum da central) gravado pelo 07
            $l1 = (Get-FileHash $img -Algorithm SHA1).Hash.ToLower()
            $r.origin_sha1_ok = if ($it.remote_algo -eq 'sha1sum' -and $it.remote_hash) { $l1 -eq $it.remote_hash }
                                elseif ($it.remote_algo -eq 'simulated') { [bool]($it.Contains('local_sha1') -and $l1 -eq $it.local_sha1) }   # simulado: só consistência local, não é hash de origem real
                                else { $null }
        }
    }
    if ($it.Contains('double_read') -and $it.double_read) { $r.double_read = if ($it.double_read.done -and $it.double_read.match) { 'match' } elseif ($it.double_read.done) { 'MISMATCH' } else { 'not-done' } }
    $intact = $r.file -and $r.size_ok -and $r.sha_ok
    $policyOk = ($isPol -and $it.status -eq 'ok' -and $r.origin_sha1_ok -eq $true -and ($simulated -or $it.remote_algo -eq 'sha1sum'))
    $r.verdict = if (-not $intact -or "$($it.status)" -notlike 'ok*') { 'FAIL' }
                 elseif ($isPol -and $r.origin_sha1_ok -eq $false) { 'FAIL' }       # SHA-1 de origem != SHA-1 local: corrupção, mesmo com opt-in
                 elseif ($r.double_read -eq 'MISMATCH') { 'FAIL' }
                 elseif ($it.status -eq 'ok' -and $it.remote_algo -eq $wantAlgo) { 'OK' }
                 elseif ($AcceptHashPolicy -and $policyOk -and $r.double_read -ne 'not-done') { 'OK' }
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
# escopo DECLARADO pelo 07 (lote/partições da última execução), separado da cobertura do mapa inteiro
$scopeCov = if ($m.ContainsKey('scope') -and $m.scope) {
    $sreq = @($m.scope.required); $sok = @($sreq | Where-Object { $_ -in $okNames }); $smiss = @($sreq | Where-Object { $_ -notin $okNames })
    [ordered]@{ declared = $m.scope.declared; ok = $sok.Count; required = $sreq.Count; missing_or_not_ok = $smiss; text = "$($sok.Count)/$($sreq.Count)" }
} else { $null }

$hasFail = [bool]($results | Where-Object { $_.verdict -eq 'FAIL' })
$hasPartialItem = [bool]($results | Where-Object { $_.verdict -like 'PARCIAL*' })
$status = if ($hasFail -or $partials.Count -gt 0 -or $results.Count -eq 0) { 'PROBLEMAS' }
          elseif ($covKnown -and $covMissing.Count -eq 0 -and -not $hasPartialItem) { 'INTEGRO' }
          else { 'PARCIAL' }
$polItems = @($results | Where-Object { $_.hash_policy -eq $polName })
$basis = if ($AcceptHashPolicy -and $polItems.Count) { "opt-in:$polName" } else { 'default' }
$policy = [ordered]@{
    hash_policy_items = $polItems.Count; accepted = [bool]($AcceptHashPolicy -and $polItems.Count)
    origin_sha1_match = "$(@($polItems | Where-Object { $_.origin_sha1_ok -eq $true }).Count)/$($polItems.Count)"
    double_read_done = @($results | Where-Object { $_.double_read -in 'match', 'MISMATCH' }).Count; double_read_mismatch = @($results | Where-Object { $_.double_read -eq 'MISMATCH' }).Count
    note = 'D1 pendente: a política sha1-origin+sha256 só promove a ÍNTEGRO com -AcceptHashPolicy; SHA-1 é verificação de transporte (corrupção acidental), SHA-256 é o hash de armazenamento.'
}
$recovery = if ($m.ContainsKey('recovery_status') -and $m.recovery_status) { $m.recovery_status } else { [ordered]@{ status = 'não verificado'; note = 'integridade não comprova recuperação' } }
$report = [ordered]@{
    backup_dir = (Resolve-Path $BackupDir).Path; simulated = $simulated; map_hash = $m.map_hash
    checked = (Get-Date).ToString('s'); items = $results; partial_files = @($partials.Name)
    coverage = $coverage; scope_coverage = $scopeCov; required_remote_algo = $wantAlgo; status = $status; all_ok = ($status -eq 'INTEGRO')
    status_basis = $basis; policy = $policy
    recovery_status = $recovery      # campo SEPARADO: integridade/cobertura nunca alegam recuperação
    regions_outside_by_name = $(if ($m.ContainsKey('regions_outside_by_name')) { $m.regions_outside_by_name } else { @() })
    note = 'Integridade do backup não comprova que a restauração seja possível (restauração: não verificada).'
}
$report | ConvertTo-Json -Depth 6 | Set-Content (Join-Path $BackupDir 'verify.json') -Encoding utf8
if (-not $Quiet) {
    if ($simulated) { Write-Host '*** BACKUP SIMULADO ***' -ForegroundColor Magenta }
    $results | Format-Table name, manifest_status, remote_algo, hash_policy, file, size_ok, sha_ok, origin_sha1_ok, double_read, verdict -AutoSize | Out-String | Write-Host
    if ($partials) { Write-Warning "Arquivos incompletos: $($partials.Name -join ', ')" }
    Write-Host "Cobertura (partições não pessoais do mapa com status ok e hash $wantAlgo): $($coverage.text)"
    if ($scopeCov) { Write-Host "Cobertura do escopo declarado ($($scopeCov.declared)): $($scopeCov.text)" }
    if ($covMissing) { Write-Host "  ausentes ou não ok: $($covMissing -join ', ')" }
    if ($basis -ne 'default') { Write-Host "Base do veredito: $basis (D1 pendente; SHA-1 de origem == SHA-1 local em $($policy.origin_sha1_match))" -ForegroundColor Yellow }
    Write-Host "Recuperação: $($recovery.status) (campo separado; nunca inferida da integridade)"
    Write-Host ("Resultado: {0}" -f $(switch ($status) { 'INTEGRO' { 'ÍNTEGRO (cobertura completa; não prova que a restauração seja possível)' } 'PARCIAL' { 'PARCIAL (não pode ser chamado de backup verificado)' } default { 'PROBLEMAS ENCONTRADOS' } }))
}
exit $(switch ($status) { 'INTEGRO' { 0 } 'PARCIAL' { 2 } default { 1 } })
