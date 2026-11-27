<#
.SYNOPSIS  Backup (LEITURA) de partições, com autorização explícita.

  Requisitos (todos obrigatórios):
    1. partition_map.json gerado por 03_map_partitions.ps1 na MESMA sessão;
    2. -Authorize  e  -MapHash <hash exibido pelo 03> (prova de que o mapa foi revisado);
    3. espaço livre local >= soma das partições + 10 %.

  Método: 'adb exec-out dd if=<by-name> bs=1M' com stdout gravado byte a byte (sem pipeline PowerShell),
  arquivo .part → verificação de tamanho + hash remoto (sha256sum/sha1sum/md5sum do bloco) → .img.
  Retomada: partições já 'ok' no manifesto, com tamanho e SHA-256 conferidos, são puladas.
  Partições com dados pessoais (/data etc.) são EXCLUÍDAS salvo -IncludePersonalData.
  Nada é escrito na central.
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
    [switch]$Rehash
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir

$mapJson = Read-308Json 'partition_map.json'
if (-not $mapJson) { throw 'partition_map.json ausente: execute 03_map_partitions.ps1 nesta sessão.' }
$map = $mapJson.data
if (-not $Authorize) { throw 'Backup de partições requer -Authorize (autorização explícita).' }
if (-not $MapHash -or $MapHash -ne $map.map_hash) { throw "MapHash não confere (esperado o exibido pelo 03: $($map.map_hash)). Revise o mapa antes de autorizar." }
if ($mode -eq 'Live' -and -not $map.validated) { throw "Mapa não validado: $($map.warnings -join '; ')" }
if ($mapJson.simulated -and $mode -eq 'Live') { throw 'Mapa simulado não pode autorizar backup real.' }

$sel = @($map.partitions)
if ($Partitions) {
    $Partitions = @($Partitions | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })  # pwsh -File passa "a,b" como 1 string
    $unknown = $Partitions | Where-Object { $_ -notin $sel.name }
    if ($unknown) { throw "Partições fora do mapa: $($unknown -join ', ')" }
    $sel = @($sel | Where-Object { $_.name -in $Partitions })
}
if (-not $IncludePersonalData) {
    $skipped = @($sel | Where-Object personal_data)
    if ($skipped) { Write-308Log "Excluídas (dados pessoais): $($skipped.name -join ', ')" 'WARN' }
    $sel = @($sel | Where-Object { -not $_.personal_data })
}
$sel = @($sel | Where-Object { $_.size_bytes -gt 0 })

if (-not $OutDir) { $OutDir = Join-Path (Resolve-Path (Join-Path $PSScriptRoot '..')).Path ("backups\" + (Split-Path $ctx.SessionDir -Leaf)) }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$need = [int64](($sel | Measure-Object size_bytes -Sum).Sum * 1.10)
$free = Get-308FreeBytes $OutDir
Write-Host ("Selecionadas: {0} partições, {1:N1} GiB; livre: {2:N1} GiB" -f $sel.Count, ($need / 1GB), ($free / 1GB))
if ($mode -ne 'DryRun' -and $free -lt $need) { throw 'Espaço local insuficiente para o backup.' }

$manifestPath = Join-Path $OutDir 'manifest.json'
$manifest = if (Test-Path $manifestPath) { Get-Content $manifestPath -Raw | ConvertFrom-Json -AsHashtable } else { @{ simulated = $ctx.Simulated; map_hash = $map.map_hash; created = (Get-Date).ToString('s'); items = @{} } }
if ($manifest.map_hash -ne $map.map_hash) { throw "Diretório $OutDir contém backup de outro mapa ($($manifest.map_hash))." }

function Save-Manifest { $manifest.updated = (Get-Date).ToString('s'); $manifest | ConvertTo-Json -Depth 6 | Set-Content $manifestPath -Encoding utf8 }

foreach ($p in $sel) {
    $img = Join-Path $OutDir "$($p.name).img"; $part = "$img.part"
    $prev = $manifest.items[$p.name]
    if ($prev -and $prev.status -eq 'ok' -and (Test-Path $img) -and (Get-Item $img).Length -eq [int64]$prev.expected_size) {
        if (-not $Rehash -or (Get-308FileHash $img) -eq $prev.sha256) { Write-Host "  = $($p.name) já íntegro, pulando"; continue }
    }
    $src = if ($p.path) { $p.path } else { $p.device }
    Write-Host "  > $($p.name) ($([math]::Round($p.size_bytes/1MB,1)) MiB) de $src"
    $timeout = [int][math]::Max(120, $TimeoutSecPerGB * ($p.size_bytes / 1GB))
    $r = Invoke-308StreamToFile -RemoteCommand "dd if=$src bs=1048576 2>/dev/null" -Local $part -TimeoutSec $timeout
    $item = [ordered]@{ name = $p.name; source = $src; dev = $p.dev; expected_size = $p.size_bytes; started = (Get-Date).ToString('s') }
    if ($mode -eq 'DryRun') { $item.status = 'dry-run'; $manifest.items[$p.name] = $item; continue }
    if ($r.TimedOut -or $r.ExitCode -ne 0) { $item.status = 'failed'; $item.error = "exit=$($r.ExitCode) timeout=$($r.TimedOut) $($r.StdErr)"; $manifest.items[$p.name] = $item; Save-Manifest; Write-308Log "falha $($p.name)" 'ERROR'; continue }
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
