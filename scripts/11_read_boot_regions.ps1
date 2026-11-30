<#
.SYNOPSIS
  SÓ LEITURA: lê as regiões de boot do eMMC que o backup by-name não cobre (ADR-011, NEXT_CONNECTION §6b item 8).
  - mmcblk0boot0 e mmcblk0boot1 inteiros (4 MiB cada; sha1 na origem + SHA-256 local);
  - os primeiros -HeadMiB MiB do mmcblk0 (boot0/boot_package/DTB/sys_config da placa; DUAS leituras comparadas,
    porque sha1 de origem de um trecho exigiria pipe, proibido pela guarda);
  - /sys/firmware/fdt (blob do device tree em uso, se existir) e /sensors_cache/device.info (se existir).

.DESCRIPTION
  Nada é escrito na central. Todo comando passa pela guarda do Adb308 (só 'dd if=/dev/block/<x> bs= skip= count=').
  Exige -Authorize (autorização explícita do usuário na hora). Saída em backups/boot_regions_<data>/ (fora do Git),
  com manifest.json e um resumo das assinaturas achadas (eGON.BT0, sunxi-package, FDT d00dfeed).

.EXAMPLE
  pwsh scripts/11_read_boot_regions.ps1 -Ip 192.168.1.127 -Authorize
  pwsh scripts/11_read_boot_regions.ps1 -Simulate -Authorize
#>
[CmdletBinding()]
param(
  [string]$Ip, [int]$Port = 5555, [string]$Serial, [string]$SessionDir,
  [switch]$Simulate, [switch]$DryRun, [switch]$Authorize,
  [ValidateRange(1, 256)][int]$HeadMiB = 64,
  [string]$OutRoot
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$ExpectedDevice = 't3-k2001-nwd'
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
if (-not $Authorize) { throw 'Leitura das regiões de boot requer -Authorize (autorização explícita do usuário).' }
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

$root = if ($OutRoot) { $OutRoot } else { Join-Path (Split-Path $PSScriptRoot -Parent) 'backups' }
$suffix = if ($Simulate) { '_simulate' } elseif ($DryRun) { '_dryrun' } else { '' }
$out = Join-Path $root ("boot_regions_{0}{1}" -f (Get-Date -Format 'yyyyMMdd_HHmmss'), $suffix)
New-Item -ItemType Directory -Force -Path $out | Out-Null

function Get-Sha256([string]$p) { (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower() }
function Get-Sha1([string]$p) { (Get-FileHash -LiteralPath $p -Algorithm SHA1).Hash.ToLower() }
function Find-Magics([string]$p) {
  $b = [System.IO.File]::ReadAllBytes($p); $found = [ordered]@{}
  $magics = [ordered]@{ 'eGON.BT0' = [Text.Encoding]::ASCII.GetBytes('eGON.BT0'); 'sunxi-package' = [Text.Encoding]::ASCII.GetBytes('sunxi-package')
                        'FDT' = [byte[]](0xD0, 0x0D, 0xFE, 0xED); 'ANDROID!' = [Text.Encoding]::ASCII.GetBytes('ANDROID!') }
  foreach ($k in $magics.Keys) {
    $m = $magics[$k]; $hits = @()
    for ($i = 0; $i -le $b.Length - $m.Length -and $hits.Count -lt 16; $i += 512) {   # assinaturas sunxi ficam alinhadas a setor
      for ($o = 0; $o -lt [math]::Min(512, $b.Length - $m.Length - $i + 1); $o += 4) {
        $ok = $true; for ($j = 0; $j -lt $m.Length; $j++) { if ($b[$i + $o + $j] -ne $m[$j]) { $ok = $false; break } }
        if ($ok) { $hits += ($i + $o); break }
      }
    }
    $found[$k] = $hits
  }
  return $found
}

$items = [System.Collections.Generic.List[object]]::new()

# 1) boot0/boot1 inteiros, com sha1 na origem
foreach ($name in 'mmcblk0boot0', 'mmcblk0boot1') {
  $src = "/dev/block/$name"; $loc = Join-Path $out "$name.img"
  $rec = [ordered]@{ name = $name; source = $src; status = 'pending' }
  $origin = if ($mode -eq 'Live') { Get-308RemoteHash -RemotePath $src -Algos @('sha1sum') } else { $null }
  $r = Invoke-308StreamToFile -RemoteCommand "dd if=$src bs=1048576 2>/dev/null" -Local $loc -TimeoutSec 300
  if ($r.PSObject.Properties['DryRun']) { $rec.status = 'dry-run'; $items.Add($rec); continue }
  $rec.size = (Get-Item $loc).Length; $rec.sha256 = Get-Sha256 $loc; $rec.local_sha1 = Get-Sha1 $loc
  $rec.origin_sha1 = if ($origin) { $origin.Hash } else { $null }
  $rec.status = if ($mode -ne 'Live') { 'simulated' } elseif ($origin -and $origin.Hash -eq $rec.local_sha1) { 'ok' } else { 'unverified' }
  $rec.magics = Find-Magics $loc
  $items.Add($rec)
}

# 2) início do mmcblk0: duas leituras independentes comparadas
$loc1 = Join-Path $out "mmcblk0_head_${HeadMiB}MiB.img"; $loc2 = "$loc1.read2"
$rec = [ordered]@{ name = "mmcblk0_head_${HeadMiB}MiB"; source = '/dev/block/mmcblk0'; status = 'pending'; head_mib = $HeadMiB }
$cmd = "dd if=/dev/block/mmcblk0 bs=1048576 count=$HeadMiB 2>/dev/null"
$r = Invoke-308StreamToFile -RemoteCommand $cmd -Local $loc1 -TimeoutSec 900
if ($r.PSObject.Properties['DryRun']) { $rec.status = 'dry-run' } else {
  Invoke-308StreamToFile -RemoteCommand $cmd -Local $loc2 -TimeoutSec 900 | Out-Null
  $h1 = Get-Sha256 $loc1; $h2 = Get-Sha256 $loc2
  $rec.size = (Get-Item $loc1).Length; $rec.sha256 = $h1; $rec.double_read_match = ($h1 -eq $h2)
  $rec.size_ok = ($rec.size -eq [int64]$HeadMiB * 1MB)
  $rec.status = if ($mode -ne 'Live') { 'simulated' } elseif ($rec.double_read_match -and $rec.size_ok) { 'ok' } else { 'failed' }
  if ($rec.double_read_match) { Remove-Item $loc2 }
  $rec.magics = Find-Magics $loc1
}
$items.Add($rec)

# 3) device tree em uso e device.info (podem não existir: falha não é erro)
foreach ($p in @(@{ r = '/sys/firmware/fdt'; l = 'sys_firmware_fdt.dtb' }, @{ r = '/sensors_cache/device.info'; l = 'sensors_device.info' })) {
  $rec = [ordered]@{ name = $p.l; source = $p.r; status = 'pending' }
  try {
    $pr = Invoke-308Pull -Remote $p.r -Local (Join-Path $out $p.l) -TimeoutSec 120
    $rec.status = $pr.status; $rec.sha256 = $pr.sha256; $rec.size = $pr.size; $rec.reason = $pr.reason
    # Opcional: na K2001N os dois arquivos não existem (2026-11-30, pull-exit-1 "does not exist"); isso não é falha da coleta.
    if ($rec.status -eq 'failed') { $rec.status = 'absent' }
  } catch { $rec.status = 'absent'; $rec.reason = $_.Exception.Message }
  $items.Add($rec)
}

$manifest = [ordered]@{
  tool = 'scripts/11_read_boot_regions.ps1'; created = (Get-Date -Format 's'); mode = $mode; simulated = ($mode -ne 'Live')
  expected_device = $ExpectedDevice; read_only = $true; items = $items
  note = 'Leitura só-leitura. Próximo passo offline: localizar o DTB (FDT) e o sys_config no boot_package e decodificar (dtc / toolkit.fwlib).'
}
$manifest | ConvertTo-Json -Depth 8 | Set-Content -Path (Join-Path $out 'manifest.json') -Encoding utf8
Write-Host "Saída: $out"
foreach ($it in $items) { Write-Host ("{0,-24} {1,-11} {2}" -f $it.name, $it.status, $(if ($it.Contains('magics') -and $it.magics) { ($it.magics.GetEnumerator() | Where-Object { $_.Value.Count } | ForEach-Object { "$($_.Key)@$($_.Value -join ',')" }) -join ' ' } else { '' })) }
$bad = @($items | Where-Object { $_.status -in 'failed' })
if ($bad.Count) { exit 1 }
