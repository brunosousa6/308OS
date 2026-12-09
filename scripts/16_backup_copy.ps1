<#
.SYNOPSIS  Copia INDEPENDENTE e verificada (SHA-256) de backups/ para outra midia. PowerShell 7. Offline: nao toca a central.
.DESCRIPTION
  Origem (-Source, padrao C:\308OS\backups) e aberta SOMENTE LEITURA (FileAccess.Read, FileShare.Read); nada na origem e criado, alterado ou apagado.
  Modos (exclusivos):
    (padrao) / -DryRun : lista o que seria copiado, soma tamanhos, checa regras/espaco/sistema de arquivos. NAO calcula hash,
                         NAO cria Dest, NAO cria .part. Sai 0 se tudo estiver permitido, 2 se algo for recusado.
    -Execute           : copia para <arquivo>.part (hash SHA-256 da origem calculado durante a leitura), fecha, RELE o .part do disco,
                         compara com o hash da origem e so entao renomeia. Depois grava MANIFEST_COPIA.json e SHA256SUMS na raiz de Dest
                         e RELE o destino inteiro para reverificar. Sai 3 em qualquer divergencia de hash.
    -Verify            : somente leitura no Dest: confere cada arquivo do MANIFEST_COPIA.json (existencia, tamanho, SHA-256) e a coerencia
                         com SHA256SUMS. Use periodicamente. Sai 0 se tudo confere, 3 se houver divergencia/ausencia.
  Recusas (sai 2, nada e escrito): Dest igual a Source, dentro de Source, ancestral de Source, dentro da raiz do repositorio (C:\308OS);
  Dest com arquivo de dados ja presente e DIVERGENTE (nunca sobrescreve; o lote inteiro e recusado antes de copiar qualquer arquivo);
  espaco livre < soma dos arquivos a copiar + 5 %; Dest em FAT/FAT32 com arquivo >= 4 GiB; arquivo .part na origem (backup incompleto).
  Arquivo ja presente e IDENTICO e mantido (conferido por SHA-256). .part orfao em Dest e removido e o arquivo recopiado.
  -Folders limita as subpastas de Source (ex.: session_20261127_175531, boot_regions_20261130_175057, apk). Sem -Folders: todas as
  subpastas, exceto as que terminam em _simulate (dado simulado nunca entra numa copia de seguranca).
  Parametros -TestFileSystem / -TestFreeBytes existem so para testes: so tornam as checagens MAIS restritivas.
  Codigos de saida: 0 ok | 2 recusa/uso | 3 divergencia de hash | 4 erro inesperado.
.EXAMPLE  pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA                       # dry-run (padrao)
.EXAMPLE  pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA -Execute -Folders session_20261127_175531,boot_regions_20261130_175057,apk
.EXAMPLE  pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA -Verify
#>
[CmdletBinding()]
param(
    [string]$Source = 'C:\308OS\backups',
    [Parameter(Mandatory)][string]$Dest,
    [string[]]$Folders,
    [switch]$DryRun,
    [switch]$Execute,
    [switch]$Verify,
    [ValidateSet('FAT32')][string]$TestFileSystem,
    [long]$TestFreeBytes = -1
)
$ErrorActionPreference = 'Stop'
$script:FatLimit = [int64]4GB
$script:Bufsize = 1MB

function Stop-308 { param([string]$Msg, [int]$Code = 2) [Console]::Error.WriteLine("RECUSADO/ERRO: $Msg"); exit $Code }

function Get-Norm([string]$p) {
    $f = [IO.Path]::GetFullPath($p)
    if ($f.Length -gt 3) { $f = $f.TrimEnd('\', '/') }
    return $f
}
function Test-Inside([string]$child, [string]$parent) {   # child == parent ou dentro dele (sem diferenciar maiusculas)
    $c = $child.TrimEnd('\') + '\'; $q = $parent.TrimEnd('\') + '\'
    return $c.StartsWith($q, [StringComparison]::OrdinalIgnoreCase)
}
function Get-FileSha256([string]$path) {
    $fs = [IO.File]::Open($path, [IO.FileMode]::Open, [IO.FileAccess]::Read, [IO.FileShare]::Read)
    try { $h = [Security.Cryptography.SHA256]::Create(); try { return ([BitConverter]::ToString($h.ComputeHash($fs)) -replace '-', '').ToLowerInvariant() } finally { $h.Dispose() } }
    finally { $fs.Dispose() }
}
function Write-TextAtomic([string]$path, [string]$text) {
    $tmp = "$path.part"
    [IO.File]::WriteAllText($tmp, $text, [Text.UTF8Encoding]::new($false))
    [IO.File]::Move($tmp, $path, $true)
}
function Rel([string]$full, [string]$root) { return $full.Substring($root.TrimEnd('\').Length + 1).Replace('\', '/') }

# ---------- modos
$modes = @($Execute, $Verify, $DryRun) | Where-Object { $_ }
if (@($modes).Count -gt 1) { Stop-308 'use apenas um modo: -DryRun (padrao), -Execute ou -Verify' }
$mode = if ($Execute) { 'Execute' } elseif ($Verify) { 'Verify' } else { 'DryRun' }

try {
    $dst = Get-Norm $Dest
    $repoRoot = Get-Norm (Split-Path -Parent $PSScriptRoot)

    # ---------- -Verify (somente leitura no Dest)
    if ($mode -eq 'Verify') {
        $mf = Join-Path $dst 'MANIFEST_COPIA.json'
        if (-not (Test-Path -LiteralPath $mf -PathType Leaf)) { Stop-308 "MANIFEST_COPIA.json ausente em $dst" 2 }
        $m = Get-Content -LiteralPath $mf -Raw -Encoding utf8 | ConvertFrom-Json
        $bad = 0; $n = 0
        $sumsPath = Join-Path $dst 'SHA256SUMS'
        $sums = @{}
        if (Test-Path -LiteralPath $sumsPath -PathType Leaf) {
            foreach ($ln in (Get-Content -LiteralPath $sumsPath -Encoding utf8)) { if ($ln -match '^([0-9a-f]{64})  (.+)$') { $sums[$Matches[2]] = $Matches[1] } }
        } else { Write-Host 'DIVERGENCIA: SHA256SUMS ausente'; $bad++ }
        foreach ($e in $m.arquivos) {
            $n++
            $p = Join-Path $dst ($e.caminho -replace '/', '\')
            if (-not (Test-Path -LiteralPath $p -PathType Leaf)) { Write-Host "DIVERGENCIA: ausente  $($e.caminho)"; $bad++; continue }
            if ((Get-Item -LiteralPath $p).Length -ne [int64]$e.tamanho) { Write-Host "DIVERGENCIA: tamanho  $($e.caminho)"; $bad++; continue }
            $h = Get-FileSha256 $p
            if ($h -ne $e.sha256) { Write-Host "DIVERGENCIA: sha256   $($e.caminho)"; $bad++; continue }
            if ($sums[$e.caminho] -ne $e.sha256) { Write-Host "DIVERGENCIA: SHA256SUMS difere do manifesto  $($e.caminho)"; $bad++; continue }
            Write-Host "OK  $($e.caminho)"
        }
        if ($bad -gt 0) { Write-Host "VERIFY FALHOU: $bad divergencia(s) em $n arquivo(s)"; exit 3 }
        Write-Host "VERIFY OK: $n arquivo(s) conferem com o manifesto e SHA256SUMS ($dst)"
        exit 0
    }

    # ---------- validacao de caminhos (DryRun e Execute)
    $src = Get-Norm $Source
    if (-not (Test-Path -LiteralPath $src -PathType Container)) { Stop-308 "Source nao existe: $src" }
    if ($src.Equals($dst, [StringComparison]::OrdinalIgnoreCase)) { Stop-308 'Dest e igual a Source' }
    if (Test-Inside $dst $src) { Stop-308 "Dest esta DENTRO de Source ($dst em $src)" }
    if (Test-Inside $src $dst) { Stop-308 "Dest e ANCESTRAL de Source ($dst contem $src)" }
    if ((Test-Inside $dst $repoRoot) -or (Test-Inside $dst 'C:\308OS')) { Stop-308 "Dest esta dentro do repositorio C:\308OS: nao e meio independente ($dst)" }
    if (Test-Path -LiteralPath $dst -PathType Leaf) { Stop-308 "Dest existe e e um arquivo: $dst" }
    if ((Test-Path -LiteralPath $dst -PathType Container) -and ((Get-Item -LiteralPath $dst -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) { Stop-308 'Dest e um link/reparse point: recusado' }

    # ---------- enumeracao da origem (somente leitura)
    if ($Folders) { $Folders = @($Folders | ForEach-Object { $_ -split ',' } | Where-Object { $_ }) }   # pwsh -File entrega 'a,b' como 1 string
    $dirs = if ($Folders) { foreach ($f in $Folders) {
            if ($f -match '[\\/]|^\.\.?$') { Stop-308 "Folders aceita apenas nomes de subpasta de Source: $f" }
            $d = Join-Path $src $f
            if (-not (Test-Path -LiteralPath $d -PathType Container)) { Stop-308 "pasta ausente em Source: $f" }
            Get-Item -LiteralPath $d } }
    else { Get-ChildItem -LiteralPath $src -Directory -Force | Where-Object { $_.Name -notmatch '_simulate$' } }
    $files = @()
    foreach ($d in $dirs) { $files += Get-ChildItem -LiteralPath $d.FullName -Recurse -File -Force }
    if (@($files).Count -eq 0) { Stop-308 'nenhum arquivo a copiar em Source' }
    $orphansSrc = @($files | Where-Object { $_.Name -like '*.part' })
    if ($orphansSrc.Count -gt 0) { Stop-308 ("origem tem .part (backup incompleto): " + $orphansSrc[0].FullName) }
    $plan = foreach ($f in $files) { [pscustomobject]@{ Rel = (Rel $f.FullName $src); Src = $f.FullName; Size = [int64]$f.Length; Dst = (Join-Path $dst ((Rel $f.FullName $src) -replace '/', '\')) } }

    # ---------- sistema de arquivos e espaco do destino
    $root = [IO.Path]::GetPathRoot($dst)
    $fsName = $null; $free = $null
    try { $di = [IO.DriveInfo]::new($root); $fsName = $di.DriveFormat; $free = [int64]$di.AvailableFreeSpace }
    catch { Stop-308 "nao consegui determinar sistema de arquivos/espaco de $root (UNC/volume ausente?): $($_.Exception.Message)" }
    if ($TestFileSystem) { $fsName = $TestFileSystem }
    if ($TestFreeBytes -ge 0 -and $TestFreeBytes -lt $free) { $free = $TestFreeBytes }
    $big = @($plan | Where-Object { $_.Size -ge $script:FatLimit })
    if ($fsName -match '^FAT' -and $fsName -ne 'exFAT' -and $big.Count -gt 0) { Stop-308 "Dest em $fsName nao comporta arquivo >= 4 GiB: $($big[0].Rel) ($($big[0].Size) B)" }

    # ---------- pre-varredura do destino (antes de copiar qualquer coisa)
    $divergent = @(); $same = @(); $todo = @(); $orphans = @(); $sizeOnly = @()
    foreach ($p in $plan) {
        if (Test-Path -LiteralPath "$($p.Dst).part") { $orphans += $p }
        if (Test-Path -LiteralPath $p.Dst -PathType Leaf) {
            $dl = (Get-Item -LiteralPath $p.Dst).Length
            if ($dl -ne $p.Size) { $divergent += $p; continue }
            if ($mode -eq 'DryRun') { $sizeOnly += $p; continue }          # DryRun nao calcula hash
            if ((Get-FileSha256 $p.Src) -ne (Get-FileSha256 $p.Dst)) { $divergent += $p; continue }
            $same += $p
        } else { $todo += $p }
    }
    if ($divergent.Count -gt 0) { Stop-308 ("Dest tem arquivo(s) DIVERGENTE(S) ja presente(s); nada sera sobrescrito. Ex.: " + $divergent[0].Dst + " (total $($divergent.Count))") }
    $need = [int64](($todo | Measure-Object Size -Sum).Sum)
    $required = [int64][math]::Ceiling($need * 1.05)
    if ($free -lt $required) { Stop-308 "espaco insuficiente em ${root}: livre $free B < necessario $required B (arquivos a copiar $need B + 5 %)" }

    Write-Host "== 16_backup_copy [$mode]  Source=$src  Dest=$dst  FS=$fsName  livre=$free B =="
    Write-Host ("arquivos: {0} total | {1} a copiar ({2} B, exigido com +5 %: {3} B) | {4} ja presentes{5} | .part orfaos no Dest: {6}" -f
        @($plan).Count, $todo.Count, $need, $required, ($same.Count + $sizeOnly.Count), $(if ($sizeOnly.Count) { ' (so tamanho conferido; hash no -Execute)' } else { ' (identicos por SHA-256)' }), $orphans.Count)
    if ($mode -eq 'DryRun') {
        foreach ($p in $plan) { Write-Host ("  {0,14:N0} B  {1}" -f $p.Size, $p.Rel) }
        Write-Host 'DRY-RUN: nada foi escrito (Dest nao foi criado; nenhum hash calculado). Use -Execute para copiar.'
        exit 0
    }

    # ---------- -Execute
    foreach ($o in $orphans) { Remove-Item -LiteralPath "$($o.Dst).part" -Force; Write-Host "  .part orfao removido: $($o.Rel).part" }
    New-Item -ItemType Directory -Force -Path $dst | Out-Null
    $entries = [ordered]@{}
    $prev = Join-Path $dst 'MANIFEST_COPIA.json'
    if (Test-Path -LiteralPath $prev -PathType Leaf) {
        try { foreach ($e in (Get-Content -LiteralPath $prev -Raw -Encoding utf8 | ConvertFrom-Json).arquivos) { $entries[$e.caminho] = [ordered]@{ caminho = $e.caminho; tamanho = [int64]$e.tamanho; sha256 = $e.sha256; verificado = $false } } }
        catch { Stop-308 "MANIFEST_COPIA.json existente e ilegivel: $($_.Exception.Message)" }
    }
    foreach ($p in $same) { $entries[$p.Rel] = [ordered]@{ caminho = $p.Rel; tamanho = $p.Size; sha256 = (Get-FileSha256 $p.Dst); verificado = $false } }
    $buf = New-Object byte[] $script:Bufsize
    foreach ($p in $todo) {
        $dir = Split-Path -Parent $p.Dst
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
        $part = "$($p.Dst).part"
        Write-Host ("  copiando {0} ({1:N0} B)" -f $p.Rel, $p.Size)
        $in = [IO.File]::Open($p.Src, [IO.FileMode]::Open, [IO.FileAccess]::Read, [IO.FileShare]::Read)   # origem: SOMENTE LEITURA
        $out = [IO.File]::Open($part, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
        $inc = [Security.Cryptography.IncrementalHash]::CreateHash([Security.Cryptography.HashAlgorithmName]::SHA256)
        try {
            while (($n = $in.Read($buf, 0, $buf.Length)) -gt 0) { $inc.AppendData($buf, 0, $n); $out.Write($buf, 0, $n) }
            $out.Flush($true)
            $srcHash = ([BitConverter]::ToString($inc.GetHashAndReset()) -replace '-', '').ToLowerInvariant()
        } finally { $inc.Dispose(); $out.Dispose(); $in.Dispose() }
        $dstHash = Get-FileSha256 $part                                                              # RELE do disco
        if ($dstHash -ne $srcHash -or (Get-Item -LiteralPath $part).Length -ne $p.Size) {
            Remove-Item -LiteralPath $part -Force
            Write-Host "DIVERGENCIA: $($p.Rel) origem=$srcHash destino=$dstHash (.part removido)"; exit 3
        }
        [IO.File]::Move($part, $p.Dst)                                                              # sem sobrescrever
        (Get-Item -LiteralPath $p.Dst).LastWriteTimeUtc = (Get-Item -LiteralPath $p.Src).LastWriteTimeUtc
        $entries[$p.Rel] = [ordered]@{ caminho = $p.Rel; tamanho = $p.Size; sha256 = $srcHash; verificado = $false }
    }
    # ---------- reverificacao final do destino inteiro
    $badFinal = 0; $now = (Get-Date).ToString('s')
    foreach ($k in @($entries.Keys)) {
        $e = $entries[$k]; $p = Join-Path $dst ($k -replace '/', '\')
        if ((Test-Path -LiteralPath $p -PathType Leaf) -and ((Get-Item -LiteralPath $p).Length -eq $e.tamanho) -and ((Get-FileSha256 $p) -eq $e.sha256)) { $e.verificado = $true; $e.verificado_em = $now }
        else { $badFinal++; Write-Host "DIVERGENCIA na reverificacao final: $k" }
    }
    $manifest = [ordered]@{
        schema = '308os.backup_copy.v1'; simulated = $false; origem = $src; destino = $dst; data = $now
        total_arquivos = $entries.Count; total_bytes = [int64](($entries.Values | Measure-Object tamanho -Sum).Sum)
        verificado = ($badFinal -eq 0); arquivos = @($entries.Values)
    }
    Write-TextAtomic (Join-Path $dst 'MANIFEST_COPIA.json') ($manifest | ConvertTo-Json -Depth 5)
    Write-TextAtomic (Join-Path $dst 'SHA256SUMS') ((($entries.Values | ForEach-Object { "$($_.sha256)  $($_.caminho)" }) -join "`n") + "`n")
    if ($badFinal -gt 0) { Write-Host "EXECUTE FALHOU: $badFinal divergencia(s) na reverificacao final"; exit 3 }
    Write-Host "EXECUTE OK: $($entries.Count) arquivo(s) copiados/mantidos e reverificados por SHA-256; MANIFEST_COPIA.json e SHA256SUMS em $dst"
    exit 0
}
catch { [Console]::Error.WriteLine("ERRO INESPERADO: $($_.Exception.Message)"); exit 4 }
