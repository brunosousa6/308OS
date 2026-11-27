<#
.SYNOPSIS  Mapeia o armazenamento SEM presumir nomes: /proc/partitions + diretório by-name descoberto + mounts.
           Gera partition_map.json e um MapHash que o 07_backup exige como autorização.
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 60)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

$procParts = Invoke-308Shell 'cat /proc/partitions'
$mounts    = Invoke-308Shell 'cat /proc/mounts'
$cmdline   = Invoke-308Shell 'cat /proc/cmdline'
$mtd       = Invoke-308Shell 'cat /proc/mtd 2>/dev/null' -AllowFailure
$byNameDirs = Invoke-308Shell 'ls -d /dev/block/by-name /dev/block/platform/*/by-name /dev/block/platform/*/*/by-name 2>/dev/null' -AllowFailure
$dirs = @($byNameDirs -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '^/dev/block/[\w/\.\-]*by-name$' } | Select-Object -Unique)

$listing = ''; $byNameDir = $null
if ($dirs.Count -ge 1) {
    $byNameDir = $dirs[0]
    if ($dirs.Count -gt 1) { Write-308Log "Vários diretórios by-name: $($dirs -join ', ') — usando $byNameDir" 'WARN' }
    $listing = Invoke-308Shell "ls -l $byNameDir"
} else {
    # Fallback (convenção do BSP Allwinner): cmdline 'partitions=nome@dev:nome@dev:...' descoberto em tempo de execução
    if ($cmdline -match '(?:^|\s)partitions=(?<p>\S+)') {
        $listing = ConvertFrom-308CmdlinePartitions $Matches.p
        Write-308Log "by-name ausente; mapa derivado de /proc/cmdline partitions= ($((($listing -split "`n") | Where-Object { $_ }).Count) entradas)" 'WARN'
    } else { Write-308Log 'Nenhum diretório by-name nem partitions= no cmdline; mapa terá só /proc/partitions' 'WARN' }
}

foreach ($pair in @(@('proc_partitions', $procParts), @('mounts', $mounts), @('cmdline', $cmdline), @('mtd', $mtd), @('byname', $listing))) {
    Save-308Text $pair[1] "partitions\$($pair[0]).txt" | Out-Null
}

$map = ConvertFrom-308Partitions -ProcPartitions $procParts -ByNameListing $listing -ByNameDir $byNameDir
# associa pontos de montagem
$mountInfo = @{}
foreach ($l in ($mounts -split "`n")) { $f = $l -split '\s+'; if ($f.Count -ge 4) { $mountInfo[$f[0]] = @{ mount = $f[1]; fs = $f[2]; opts = $f[3] } } }
foreach ($n in $map.named) {
    $m = $mountInfo[$n.path]; if (-not $m) { $m = $mountInfo[$n.device] }
    $n | Add-Member -NotePropertyName mount -NotePropertyValue $(if ($m) { $m.mount } else { $null })
    $n | Add-Member -NotePropertyName fs    -NotePropertyValue $(if ($m) { $m.fs } else { $null })
    # userdata/dados pessoais: marcados para exclusão padrão do backup
    $n | Add-Member -NotePropertyName personal_data -NotePropertyValue ([bool]($m -and $m.mount -in '/data','/sdcard','/mnt/sdcard','/storage/emulated'))
}
$warnings = @()
$disk = $map.blocks | Where-Object { $_.dev -match '^(mmcblk\d+|nand|sd[a-z])$' }
if (-not $map.named -or $map.named.Count -eq 0) { $warnings += 'mapa by-name vazio' }
if ($map.named | Where-Object { -not $_.size_bytes }) { $warnings += 'partições by-name sem tamanho em /proc/partitions' }
$hash = if ($map.named.Count) { Get-308MapHash $map } else { $null }

$out = [ordered]@{
    by_name_dir = $byNameDir; partitions = $map.named; blocks = $map.blocks; whole_disks = @($disk)
    storage_type = if ($procParts -match '\bnand[a-z]') { 'nand (Allwinner)' } elseif ($procParts -match 'mmcblk') { 'emmc' } else { 'desconhecido' }
    map_hash = $hash; warnings = $warnings
    validated = ($warnings.Count -eq 0 -and $mode -eq 'Live')
}
Save-308Json $out 'partition_map.json' | Out-Null
Write-Host ("Partições nomeadas: {0} | armazenamento: {1} | MapHash: {2}" -f $map.named.Count, $out.storage_type, $hash)
$map.named | Format-Table name, dev, @{n='MiB';e={[math]::Round($_.size_bytes/1MB,1)}}, mount, personal_data -AutoSize | Out-String | Write-Host
