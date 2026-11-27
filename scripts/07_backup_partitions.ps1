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
    [ValidateRange(0,5)][int]$MaxRetries = 2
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

$sel = @($map.partitions)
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
    $manifest.updated = (Get-Date).ToString('s'); $manifest | ConvertTo-Json -Depth 6 | Set-Content $manifestPath -Encoding utf8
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

$connFailRe = 'offline|no devices|device not found|closed|unauthorized|protocol fault|more than one'
foreach ($p in $sel) {
    $img = Join-Path $OutDir "$($p.name).img"; $part = "$img.part"
    $prev = $manifest.items[$p.name]
    if ($prev -and $prev.status -eq 'ok' -and (Test-Path $img) -and (Get-Item $img).Length -eq [int64]$prev.expected_size) {
        if (-not $Rehash -or (Get-308FileHash $img) -eq $prev.sha256) { Write-Host "  = $($p.name) já íntegro, pulando"; continue }
    }
    $src = if ($p.path) { $p.path } else { $p.device }
    Write-Host "  > $($p.name) ($([math]::Round($p.size_bytes/1MB,1)) MiB) de $src"
    $timeout = [int][math]::Max(120, $TimeoutSecPerGB * ($p.size_bytes / 1GB))
    for ($attempt = 1; ; $attempt++) {
        $r = Invoke-308StreamToFile -RemoteCommand "dd if=$src bs=1048576 2>/dev/null" -Local $part -TimeoutSec $timeout
        $failed = ($r.TimedOut -or $r.ExitCode -ne 0)
        $connFail = ($mode -eq 'Live') -and $failed -and ($r.TimedOut -or "$($r.StdErr)" -match $connFailRe)
        if ($connFail -and $attempt -le $MaxRetries) {
            Write-308Log "falha de conexão/timeout lendo $($p.name) (tentativa $attempt de $($MaxRetries + 1)); reconectando e relendo (leitura é idempotente)" 'WARN'
            if (Restore-308Connection) { continue }
            Write-308Log "reconexão falhou; desistindo de $($p.name)" 'ERROR'
        }
        break
    }
    $item = [ordered]@{ name = $p.name; source = $src; dev = $p.dev; expected_size = $p.size_bytes; started = (Get-Date).ToString('s'); attempts = $attempt }
    if ($mode -eq 'DryRun') { $item.status = 'dry-run'; $manifest.items[$p.name] = $item; continue }
    if ($r.TimedOut -or $r.ExitCode -ne 0) {
        if (Test-Path $part) { Remove-Item $part -Force -ErrorAction SilentlyContinue }   # sem .part órfão
        $item.status = 'failed'; $item.error = Protect-308Message "exit=$($r.ExitCode) timeout=$($r.TimedOut) $($r.StdErr)"
        $manifest.items[$p.name] = $item; Save-Manifest; Write-308Log "falha $($p.name)" 'ERROR'; continue
    }
    $size = (Get-Item $part).Length
    $item.size = $size; $item.sha256 = Get-308FileHash $part
    if ($mode -eq 'Simulate') {
        # simulação gera 64 KiB representativos (não o tamanho real) — registrado explicitamente
        $item.status = 'ok'; $item.remote_algo = 'simulated'; $item.remote_hash = $null
        $item.expected_size = $size; $item.simulated_scaled_from = $p.size_bytes
    } elseif ($size -ne $p.size_bytes) {
        $item.status = 'incomplete'
    } else {
        $rh = Get-308RemoteHash $src
        if (-not $rh) { $item.status = 'ok-unverified' }
        else {
            $item.remote_algo = $rh.Algo; $item.remote_hash = $rh.Hash
            $item.status = if ((Get-308LocalHashAlgo $part $rh.Algo) -eq $rh.Hash) { 'ok' } else { 'hash-mismatch' }
        }
    }
    if ($item.status -like 'ok*') { Move-Item $part $img -Force }
    $item.finished = (Get-Date).ToString('s')
    $manifest.items[$p.name] = $item
    Save-Manifest
    Write-Host "    status=$($item.status) sha256=$($item.sha256.Substring(0,16))…"
}
Save-Manifest
Save-308Json @{ out_dir = $OutDir; manifest = $manifestPath } 'backup_result.json' | Out-Null
Write-Output $OutDir
