<#
.SYNOPSIS  Backup (LEITURA) de partições, com autorização explícita.

  Requisitos (todos obrigatórios):
    1. partition_map.json gerado por 03_map_partitions.ps1 na MESMA sessão;
    2. -Authorize  e  -MapHash <hash exibido pelo 03> (prova de que o mapa foi revisado);
    3. espaço livre local >= soma das partições + 10 %.

  Pré-voo (antes do primeiro dd; só Live/Simulate): central online; getprop ro.product.device == t3-k2001-nwd
  (e == connection.json); hash atual de 'cat /proc/partitions' == proc_partitions_hash do mapa da sessão
  (mapa velho aborta: reexecute o 03).
  Conexão: com -Ip, ou se a central não estiver online, o 07 conecta no início (útil com run_diagnostics -SkipTo 7).
  Método: 'adb exec-out dd if=<by-name> bs=1M' com stdout gravado byte a byte (sem pipeline PowerShell),
  arquivo .part → verificação de tamanho + hash remoto (sha256sum/sha1sum/md5sum do bloco) → .img.
  Falha de conexão/timeout numa partição: Restore-308Connection e nova leitura (idempotente), no máximo -MaxRetries vezes.
  Retomada: partições já 'ok' no manifesto, com tamanho e SHA-256 conferidos, são puladas.
  Dados pessoais são EXCLUÍDOS salvo -IncludePersonalData, por ponto de montagem (/data...) E por nome
  (UDISK|userdata|data|cache|frp|private|metadata, com sufixo _a/_b opcional; sem distinguir maiúsculas).
  O motivo de cada exclusão fica em manifest.excluded. Nada é escrito na central.

  Política de hash (-HashPolicy; D1 PENDENTE, o padrão 'default' NÃO muda):
    default             hash de origem sha256sum → sha1sum → md5sum; só sha256sum remoto permite ÍNTEGRO no 08.
    sha1-origin+sha256  tamanho em bytes + SHA-1 coletado NA ORIGEM (sha1sum da central, a única que ela tem) comparado com o SHA-1
                        calculado localmente + SHA-256 local para armazenamento; origem com comando/horário/ferramenta em item.origin
                        e item.provenance. O 08 só promove a ÍNTEGRO com -AcceptHashPolicy (opt-in explícito).
  -DoubleRead: segunda leitura independente das partições dos lotes críticos; SHA-256 locais precisam coincidir (senão 'read-unstable').
  -Batch: restringe a um lote (nomes validados contra o mapa da sessão; ausentes => manifest.batches.missing_in_map).
  Por partição o manifesto registra read_status, verification, in_batch e exclusion_reason (manifest.partition_records); por backup,
  a cobertura do escopo declarado (manifest.scope) e, em campo SEPARADO, recovery_status (sempre 'não verificado').
  Regiões de bloco fora de by-name (ex.: boot0/boot1 do eMMC) são só REGISTRADAS em manifest.regions_outside_by_name, nunca lidas.
#>
[CmdletBinding()]
param(
    [string]$Serial, [switch]$Simulate, [switch]$DryRun,
    [Parameter(Mandatory)][string]$SessionDir,
    [switch]$Authorize,
    [string]$MapHash,
    [string[]]$Partitions,            # nomes do mapa; vazio = todas exceto dados pessoais
    [switch]$IncludePersonalData,
    [string]$OutDir,
    [int]$TimeoutSecPerGB = 900,
    [switch]$Rehash,
    [string]$Ip, [int]$Port = 5555,   # conecta no início (ex.: run_diagnostics -SkipTo 7 pula o passo 1)
    [ValidateRange(0,5)][int]$MaxRetries = 2,
    [ValidateSet('default', 'sha1-origin+sha256')][string]$HashPolicy = 'default',   # D1 PENDENTE: o padrão não muda
    [switch]$DoubleRead,              # opcional: 2 leituras independentes (hashes locais comparados) nas partições do(s) lote(s) críticos
    [ValidateRange(0,1024)][int]$ChunkMiB = 0,   # >0: lê em blocos de N MiB (dd skip/count), cada bloco conferido no tamanho e relido se curto (exec-out longo pelo Wi-Fi perdeu bytes no fim em 2026-11-27)
    [string]$Batch                    # lote de scripts/lib/backup_batches.json (ex.: small-critical, system); incompatível com -Partitions
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$ExpectedDevice = 't3-k2001-nwd'
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir    # aborta se o modo divergir do session.json

$mapJson = Read-308Json 'partition_map.json'
if (-not $mapJson) { throw 'partition_map.json ausente: execute 03_map_partitions.ps1 nesta sessão.' }
$map = $mapJson.data
if (-not $Authorize) { throw 'Backup de partições requer -Authorize (autorização explícita).' }
if (-not $MapHash -or $MapHash -ne $map.map_hash) { throw "MapHash não confere (esperado o exibido pelo 03: $($map.map_hash)). Revise o mapa antes de autorizar." }
if ($mode -eq 'Live' -and -not $map.validated) { throw "Mapa não validado: $($map.warnings -join '; ')" }
if ($mapJson.simulated -and $mode -eq 'Live') { throw 'Mapa simulado não pode autorizar backup real.' }
if ([bool]$mapJson.simulated -ne $ctx.Simulated) { throw "Mapa da sessão ($(if ($mapJson.simulated) { 'simulado' } else { 'real' })) não corresponde ao modo atual ($mode)." }

# ---- conexão (no início: o passo 1 pode ter sido pulado com -SkipTo 7)
if ($Ip) {
    $global:LASTEXITCODE = 0
    $ca = @{ SessionDir = $ctx.SessionDir; Ip = $Ip; Port = $Port }
    if ($Simulate) { $ca.Simulate = $true } elseif ($DryRun) { $ca.DryRun = $true }
    & (Join-Path $PSScriptRoot '01_connect.ps1') @ca | Out-Null
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) { throw "Conexão (01_connect) falhou com código $LASTEXITCODE" }
    $ctx = Get-308Context
} elseif ($mode -eq 'Live' -and -not (Test-308DeviceOnline)) {
    if (-not (Restore-308Connection)) { throw 'Central não está online. Passe -Ip <ip> (ou -Serial) ou conecte antes (01_connect.ps1).' }
}

$batchSpec = Get-Content (Join-Path $PSScriptRoot 'lib/backup_batches.json') -Raw -Encoding utf8 | ConvertFrom-Json
$batchOf = @{}; $batchMissing = @()
foreach ($bp in $batchSpec.batches.PSObject.Properties) {
    foreach ($n in $bp.Value.partitions) {
        if ($n -in @($map.partitions | ForEach-Object { $_.name })) { if (-not $batchOf.ContainsKey($n)) { $batchOf[$n] = $bp.Name } } else { $batchMissing += "$($bp.Name):$n" }
    }
}
if ($Batch -and $Partitions) { throw '-Batch e -Partitions são mutuamente exclusivos.' }
if ($Batch -and -not $batchSpec.batches.PSObject.Properties[$Batch]) { throw "Lote '$Batch' desconhecido (lotes: $(@($batchSpec.batches.PSObject.Properties.Name) -join ', '))." }
$scopeText = if ($Batch) { "lote:$Batch" } elseif ($Partitions) { 'partições:' + ((@($Partitions | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })) -join ',') } else { 'todas as não pessoais do mapa' }
$sel = @($map.partitions)
if ($Batch) { $sel = @($sel | Where-Object { $batchOf.ContainsKey($_.name) -and $batchOf[$_.name] -eq $Batch }) }
if ($Partitions) {
    $Partitions = @($Partitions | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })  # pwsh -File passa "a,b" como 1 string
    $unknown = $Partitions | Where-Object { $_ -notin $sel.name }
    if ($unknown) { throw "Partições fora do mapa: $($unknown -join ', ')" }
    $sel = @($sel | Where-Object { $_.name -in $Partitions })
}
# Dados pessoais: por ponto de montagem E por nome (não confia só no flag do mapa; mapas antigos/cmdline podem não ter montagem)
function Get-PersonalReason($p) {
    $mnt = if ($p.PSObject.Properties['mount']) { [string]$p.mount } else { $null }
    $r = Get-308PersonalReason -Name $p.name -Mount $mnt
    if (-not $r -and $p.PSObject.Properties['personal_data'] -and $p.personal_data) { $r = 'map:personal_data' }
    return $r
}
$excluded = [ordered]@{}
if (-not $IncludePersonalData) {
    foreach ($p in $sel) { $r = Get-PersonalReason $p; if ($r) { $excluded[$p.name] = $r } }
    if ($excluded.Count) { Write-308Log "Excluídas (dados pessoais): $(($excluded.GetEnumerator() | ForEach-Object { '{0} [{1}]' -f $_.Key, $_.Value }) -join ', ')" 'WARN' }
    $sel = @($sel | Where-Object { -not $excluded.Contains($_.name) })
} else { Write-308Log 'ATENÇÃO: -IncludePersonalData — partições de dados pessoais serão copiadas' 'WARN' }
$sel = @($sel | Where-Object { $_.size_bytes -gt 0 })
# Cobertura exigida pelo 08/verificação: TODAS as partições do mapa não pessoais e com tamanho conhecido
$mapPartitions = @($map.partitions | ForEach-Object {
    $r = Get-PersonalReason $_
    [ordered]@{ name = $_.name; size_bytes = $_.size_bytes; personal = [bool]$r; personal_reason = $r }
})

if (-not $OutDir) { $OutDir = Join-Path (Resolve-Path (Join-Path $PSScriptRoot '..')).Path ("backups\" + (Split-Path $ctx.SessionDir -Leaf)) }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$need = [int64](($sel | Measure-Object size_bytes -Sum).Sum * 1.10)
$free = Get-308FreeBytes $OutDir
Write-Host ("Selecionadas: {0} partições, {1:N1} GiB; livre: {2:N1} GiB" -f $sel.Count, ($need / 1GB), ($free / 1GB))
if ($mode -ne 'DryRun' -and $free -lt $need) { throw 'Espaço local insuficiente para o backup.' }

$manifestPath = Join-Path $OutDir 'manifest.json'
$manifest = if (Test-Path $manifestPath) { Get-Content $manifestPath -Raw | ConvertFrom-Json -AsHashtable } else { @{ simulated = $ctx.Simulated; map_hash = $map.map_hash; created = (Get-Date).ToString('s'); items = @{} } }
if ($manifest.map_hash -ne $map.map_hash) { throw "Diretório $OutDir contém backup de outro mapa ($($manifest.map_hash))." }
if (-not $manifest.ContainsKey('simulated') -or [bool]$manifest.simulated -ne $ctx.Simulated) {
    throw "Manifesto em $OutDir foi criado em modo $(if ($manifest.ContainsKey('simulated') -and $manifest.simulated) { 'SIMULADO' } else { 'real/indefinido' }); modo atual: $mode. Não misture backup simulado e real."
}
$manifest.map_partitions = $mapPartitions
$manifest.excluded = $excluded
$manifest.include_personal_data = [bool]$IncludePersonalData

function Save-Manifest {
    if ($mode -eq 'DryRun') { return }   # dry-run nunca grava manifesto (não pode sobrescrever itens reais)
    $manifest.updated = (Get-Date).ToString('s'); $manifest | ConvertTo-Json -Depth 8 | Set-Content $manifestPath -Encoding utf8
}

# ---- pré-voo: nada é lido da NAND antes de confirmar que é a central certa e que o mapa continua válido
function Test-BackupPreflight {
    if ($mode -eq 'DryRun') { Write-308Log 'pré-voo não executado em DryRun (sem dispositivo)'; return }
    if (-not (Test-308DeviceOnline)) { throw 'Pré-voo: central não está online (adb get-state != device).' }
    $dev = (Invoke-308Shell 'getprop ro.product.device').Trim()
    if ($dev -ne $ExpectedDevice) { throw "Pré-voo: ro.product.device='$dev' difere do esperado '$ExpectedDevice'. Abortado." }
    $cj = Read-308Json 'connection.json'
    if ($cj -and $cj.PSObject.Properties['data'] -and $cj.data.PSObject.Properties['device'] -and $cj.data.device -and $cj.data.device -ne $dev) {
        throw "Pré-voo: device atual '$dev' difere do registrado em connection.json ('$($cj.data.device)')."
    }
    $prop = $map.PSObject.Properties['proc_partitions_hash']
    if (-not $prop -or -not $prop.Value) { throw 'Pré-voo: partition_map.json sem proc_partitions_hash (gerado por versão anterior do 03). Reexecute 03_map_partitions.ps1 e revise o novo MapHash.' }
    $now = Get-308TextHash (Invoke-308Shell 'cat /proc/partitions')
    if ($now -ne $prop.Value) { throw "Pré-voo: /proc/partitions mudou desde o 03 (hash $($now.Substring(0,12)) != mapa $($prop.Value.Substring(0,12))). Mapa desatualizado: reexecute 03_map_partitions.ps1 e revise o MapHash." }
    Write-Host "Pré-voo ok: device=$dev, /proc/partitions confere com o mapa."
}
Test-BackupPreflight

function Read-308Chunked([string]$Src, [string]$Part, [int]$TotalMiB, [int]$ChunkMiB, [string]$Name) {
    # Cada bloco é um exec-out separado e curto; tamanho conferido; bloco curto/falho é relido (idempotente).
    # A integridade do TODO continua sendo decidida depois pelo SHA-1 de origem da partição inteira.
    $tmp = "$Part.chunk"; $attempts = 1
    $fs = [System.IO.File]::Open($Part, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write)
    try {
        for ($off = 0; $off -lt $TotalMiB; $off += $ChunkMiB) {
            $n = [math]::Min($ChunkMiB, $TotalMiB - $off); $want = [int64]$n * 1MB; $ok = $false
            for ($try = 1; $try -le ($MaxRetries + 3); $try++) {
                $cmd = "dd if=$Src bs=1048576 skip=$off count=$n 2>/dev/null"
                $rr = Invoke-308StreamToFile -RemoteCommand $cmd -Local $tmp -TimeoutSec ([int][math]::Max(120, $TimeoutSecPerGB * $n / 1024))
                $got = if (Test-Path $tmp) { (Get-Item $tmp).Length } else { 0 }
                if (-not $rr.TimedOut -and $rr.ExitCode -eq 0 -and $got -eq $want) { $ok = $true; break }
                $attempts++
                Write-308Log ("bloco {0} MiB+{1} de {2}: {3} de {4} bytes (tentativa {5}); relendo" -f $off, $n, $Name, $got, $want, $try) 'WARN'
                Restore-308Connection | Out-Null
            }
            if (-not $ok) { return [pscustomobject]@{ ExitCode = 1; TimedOut = $false; StdErr = "bloco $off falhou"; Attempts = $attempts } }
            $in = [System.IO.File]::OpenRead($tmp); try { $in.CopyTo($fs) } finally { $in.Dispose() }
            if ((($off / $ChunkMiB) % 4) -eq 0) { Write-Host ("    {0}: {1}/{2} MiB" -f $Name, ($off + $n), $TotalMiB) }
        }
    } finally { $fs.Dispose(); if (Test-Path $tmp) { Remove-Item $tmp -Force } }
    return [pscustomobject]@{ ExitCode = 0; TimedOut = $false; StdErr = ''; Attempts = $attempts }
}

$connFailRe = 'offline|no devices|device not found|closed|unauthorized|protocol fault|more than one'
$tool = 'scripts/07_backup_partitions.ps1 + lib/Adb308.psm1'
$transport = if ($mode -eq 'Simulate') { 'simulated' } else { 'adb exec-out' }
foreach ($p in $sel) {
    $img = Join-Path $OutDir "$($p.name).img"; $part = "$img.part"
    $bn = if ($batchOf.ContainsKey($p.name)) { $batchOf[$p.name] } else { $null }
    $doRead2 = [bool]($DoubleRead -and $bn -and $batchSpec.batches.$bn.double_read)   # -DoubleRead só vale para lotes marcados como críticos
    $prev = $manifest.items[$p.name]
    $prevPol = if ($prev -and $prev.Contains('hash_policy') -and $prev.hash_policy) { $prev.hash_policy } else { 'default' }
    $prevDr = [bool]($prev -and $prev.Contains('double_read') -and $prev.double_read -and $prev.double_read.match)
    if ($prev -and $prev.status -eq 'ok' -and $prevPol -eq $HashPolicy -and (-not $doRead2 -or $prevDr) -and (Test-Path $img) -and (Get-Item $img).Length -eq [int64]$prev.expected_size) {
        if (-not $Rehash -or (Get-308FileHash $img) -eq $prev.sha256) { Write-Host "  = $($p.name) já íntegro, pulando"; continue }
    }
    $src = if ($p.path) { $p.path } else { $p.device }
    Write-Host "  > $($p.name) ($([math]::Round($p.size_bytes/1MB,1)) MiB) de $src$(if ($doRead2) { ' [leitura dupla]' })"
    $timeout = [int][math]::Max(120, $TimeoutSecPerGB * ($p.size_bytes / 1GB))
    $readStarted = (Get-Date).ToString('s')
    $readCmd = "dd if=$src bs=1048576 2>/dev/null"
    $chunked = ($ChunkMiB -gt 0) -and ($mode -eq 'Live') -and ($p.size_bytes % 1MB -eq 0) -and ($p.size_bytes -gt $ChunkMiB * 1MB)
    if ($chunked) {
        $readCmd = "dd if=$src bs=1048576 skip=<n> count=$ChunkMiB 2>/dev/null (blocos de $ChunkMiB MiB)"
        $r = Read-308Chunked -Src $src -Part $part -TotalMiB ([int]($p.size_bytes / 1MB)) -ChunkMiB $ChunkMiB -Name $p.name
        $attempt = $r.Attempts
    }
    else { for ($attempt = 1; ; $attempt++) {
        $r = Invoke-308StreamToFile -RemoteCommand $readCmd -Local $part -TimeoutSec $timeout
        $failed = ($r.TimedOut -or $r.ExitCode -ne 0)
        $connFail = ($mode -eq 'Live') -and $failed -and ($r.TimedOut -or "$($r.StdErr)" -match $connFailRe)
        if ($connFail -and $attempt -le $MaxRetries) {
            Write-308Log "falha de conexão/timeout lendo $($p.name) (tentativa $attempt de $($MaxRetries + 1)); reconectando e relendo (leitura é idempotente)" 'WARN'
            if (Restore-308Connection) { continue }
            Write-308Log "reconexão falhou; desistindo de $($p.name)" 'ERROR'
        }
        # leitura "bem-sucedida" mas curta (ex.: 2026-11-27, system com 10 bytes a menos via Wi-Fi, exit 0): reler também
        $short = ($mode -eq 'Live') -and -not $failed -and (Test-Path $part) -and ((Get-Item $part).Length -ne [int64]$p.size_bytes)
        if ($short -and $attempt -le $MaxRetries) {
            Write-308Log ("leitura curta de {0}: {1} de {2} bytes (tentativa {3} de {4}); relendo (leitura é idempotente)" -f $p.name, (Get-Item $part).Length, $p.size_bytes, $attempt, ($MaxRetries + 1)) 'WARN'
            Restore-308Connection | Out-Null; continue
        }
        break
    } }
    $item = [ordered]@{ name = $p.name; source = $src; dev = $p.dev; batch = $bn; in_batch = $true; exclusion_reason = $null
                        expected_size = $p.size_bytes; started = (Get-Date).ToString('s'); attempts = $attempt
                        hash_policy = $HashPolicy; read_status = 'pending'; verification = 'not-run'
                        provenance = [ordered]@{ read_command = $readCmd; transport = $transport; tool = $tool; read_started = $readStarted; read_finished = $null } }
    if ($mode -eq 'DryRun') { $item.status = 'dry-run'; $item.read_status = 'dry-run'; $manifest.items[$p.name] = $item; continue }
    if ($r.TimedOut -or $r.ExitCode -ne 0) {
        if (Test-Path $part) { Remove-Item $part -Force -ErrorAction SilentlyContinue }   # sem .part órfão
        $item.status = 'failed'; $item.read_status = 'read-failed'; $item.error = Protect-308Message "exit=$($r.ExitCode) timeout=$($r.TimedOut) $($r.StdErr)"
        $manifest.items[$p.name] = $item; Save-Manifest; Write-308Log "falha $($p.name)" 'ERROR'; continue
    }
    $item.provenance.read_finished = (Get-Date).ToString('s')
    $size = (Get-Item $part).Length
    $item.size = $size; $item.sha256 = Get-308FileHash $part      # SHA-256 local: hash de ARMAZENAMENTO
    if ($HashPolicy -eq 'sha1-origin+sha256') { $item.local_sha1 = Get-308LocalHashAlgo $part 'sha1sum' }
    if ($mode -eq 'Simulate') {
        # simulação gera 64 KiB representativos (não o tamanho real) — registrado explicitamente; não existe hash de origem real
        $item.status = 'ok'; $item.read_status = 'read-ok'; $item.remote_algo = 'simulated'; $item.remote_hash = $null
        $item.expected_size = $size; $item.simulated_scaled_from = $p.size_bytes
        $item.origin = [ordered]@{ algo = 'simulated'; hash = $null; command = $null; time = (Get-Date).ToString('s'); tool = 'simulação (sem central)'; simulated = $true }
        $item.verification = 'simulated'
    } elseif ($size -ne $p.size_bytes) {
        $item.status = 'incomplete'; $item.read_status = 'read-incomplete'
    } else {
        $item.read_status = 'read-ok'
        # hash de ORIGEM: política 'sha1-origin+sha256' usa SÓ sha1sum (a central não tem sha256sum); padrão tenta sha256sum → sha1sum → md5sum
        $rh = if ($HashPolicy -eq 'sha1-origin+sha256') { Get-308RemoteHash $src -Algos @('sha1sum') } else { Get-308RemoteHash $src }
        if (-not $rh) { $item.status = 'ok-unverified'; $item.verification = 'unavailable' }
        else {
            $item.remote_algo = $rh.Algo; $item.remote_hash = $rh.Hash
            $item.origin = [ordered]@{ algo = $rh.Algo; hash = $rh.Hash; command = "$($rh.Algo) $src"; time = (Get-Date).ToString('s'); tool = 'adb shell (utilitário da central)'; simulated = $false }
            $match = ((Get-308LocalHashAlgo $part $rh.Algo) -eq $rh.Hash)
            $item.status = if ($match) { 'ok' } else { 'hash-mismatch' }
            $item.verification = if ($match) { 'match' } else { 'mismatch' }
        }
    }
    # leitura dupla (opcional, partições críticas): duas leituras independentes, hashes LOCAIS comparados
    if ($doRead2 -and $item.status -like 'ok*') {
        $part2 = "$img.reread.part"
        $r2 = Invoke-308StreamToFile -RemoteCommand $readCmd -Local $part2 -TimeoutSec $timeout
        if ($r2.TimedOut -or $r2.ExitCode -ne 0) {
            $item.double_read = [ordered]@{ done = $false; match = $false; error = (Protect-308Message "exit=$($r2.ExitCode) timeout=$($r2.TimedOut) $($r2.StdErr)") }
            $item.status = 'ok-unverified'      # leitura dupla pedida e não concluída: não promove
        } else {
            $h2 = Get-308FileHash $part2; $s2 = (Get-Item $part2).Length
            $same = ($h2 -eq $item.sha256 -and $s2 -eq $size)
            $item.double_read = [ordered]@{ done = $true; match = $same; sha256_second = $h2; size_second = $s2; note = 'duas leituras independentes do mesmo dispositivo; SHA-256 locais comparados' }
            if (-not $same) { $item.status = 'read-unstable'; $item.read_status = 'read-unstable'; Write-308Log "LEITURA INSTÁVEL em $($p.name): as duas leituras divergem" 'ERROR' }
        }
        if (Test-Path $part2) { Remove-Item $part2 -Force -ErrorAction SilentlyContinue }
    }
    if ($item.status -like 'ok*') { Move-Item $part $img -Force }
    $item.finished = (Get-Date).ToString('s')
    $manifest.items[$p.name] = $item
    Save-Manifest
    Write-Host "    status=$($item.status) sha256=$($item.sha256.Substring(0,16))…"
}

# ---- registro por partição do mapa (leitura, verificação, inclusão no lote, motivo de exclusão) e do escopo declarado
$selNames = @($sel | ForEach-Object { $_.name })
$records = @()
foreach ($mp in $map.partitions) {
    $why = $null
    if ($excluded.Contains($mp.name)) { $why = "dados pessoais ($($excluded[$mp.name]))" }
    elseif ($mp.size_bytes -le 0) { $why = 'tamanho 0 ou desconhecido no mapa' }
    elseif ($mp.name -notin $selNames) { $why = "fora do escopo declarado ($scopeText)" }
    $it = $manifest.items[$mp.name]
    $records += [ordered]@{
        name = $mp.name; batch = $(if ($batchOf.ContainsKey($mp.name)) { $batchOf[$mp.name] } else { $null })
        in_batch = ($null -eq $why); exclusion_reason = $why
        read_status = $(if ($it -and $it.Contains('read_status')) { $it.read_status } elseif ($it) { $it.status } else { 'not-read' })
        verification = $(if ($it -and $it.Contains('verification')) { $it.verification } else { 'not-run' })
        status = $(if ($it) { $it.status } else { $null })
    }
}
$manifest.partition_records = $records
$manifest.hash_policy = $HashPolicy
$manifest.double_read = [bool]$DoubleRead
$required = @($sel | Where-Object { $_.size_bytes -gt 0 } | ForEach-Object { $_.name })
$manifest.scope = [ordered]@{ declared = $scopeText; required = $required }
$prevRuns = if ($manifest.ContainsKey('runs') -and $manifest.runs) { @($manifest.runs) } else { @() }
$manifest.runs = @($prevRuns) + @([ordered]@{ time = (Get-Date).ToString('s'); scope = $scopeText; hash_policy = $HashPolicy; double_read = [bool]$DoubleRead; mode = $mode })
$manifest.batches = [ordered]@{ spec = 'scripts/lib/backup_batches.json'; assigned = $batchOf; missing_in_map = $batchMissing }
$manifest.unassigned = @($map.partitions | Where-Object { -not $batchOf.ContainsKey($_.name) -and -not (Get-PersonalReason $_) } | ForEach-Object { $_.name })
$byNameDevs = @($map.partitions | ForEach-Object { $_.dev })
$wholeDevs = if ($map.PSObject.Properties['whole_disks'] -and $map.whole_disks) { @($map.whole_disks | ForEach-Object { $_.dev }) } else { @() }
$manifest.regions_outside_by_name = @(if ($map.PSObject.Properties['blocks'] -and $map.blocks) {
    $map.blocks | Where-Object { $_.dev -notin $byNameDevs -and $_.dev -notin $wholeDevs } | ForEach-Object {
        [ordered]@{ dev = $_.dev; size_bytes = $_.size_bytes; boot_like = [bool]($_.dev -match '^mmcblk\d+boot\d+$'); included = $false
                    reason = 'fora da lista by-name; NÃO incluída (aguarda decisão do arquiteto)'; role = 'não verificado' } } })
# recuperação é um campo SEPARADO da cobertura/integridade: nunca alegada
$manifest.recovery_status = [ordered]@{ status = 'não verificado'; note = 'integridade/cobertura do backup não comprovam recuperação; restauração nunca testada (docs/recovery/RECOVERY_PLAN.md)' }
Save-Manifest
Save-308Json @{ out_dir = $OutDir; manifest = $manifestPath } 'backup_result.json' | Out-Null
Write-Output $OutDir
