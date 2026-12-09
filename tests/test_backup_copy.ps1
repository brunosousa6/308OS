<#
  Testes de scripts/16_backup_copy.ps1 com arquivos PEQUENOS numa pasta temporaria. Nunca toca backups/ reais.
  Exit 0 = todos passaram.   pwsh tests/test_backup_copy.ps1
#>
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Script16 = Join-Path $Root 'scripts\16_backup_copy.ps1'
$script:fail = 0; $script:pass = 0
function Assert([bool]$cond, [string]$name) {
    if ($cond) { $script:pass++; Write-Host "  PASS $name" -ForegroundColor Green }
    else { $script:fail++; Write-Host "  FAIL $name" -ForegroundColor Red }
}
function Run16 { param([string[]]$Arguments)
    $out = & pwsh -NoProfile -File $Script16 @Arguments 2>&1 | Out-String
    return [pscustomobject]@{ Code = $LASTEXITCODE; Out = $out }
}
function Snap([string]$dir) {   # (caminho relativo, tamanho, mtime, sha256) da arvore
    Get-ChildItem -LiteralPath $dir -Recurse -File -Force | Sort-Object FullName | ForEach-Object {
        '{0}|{1}|{2}|{3}' -f $_.FullName, $_.Length, $_.LastWriteTimeUtc.Ticks, (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash }
}
function New-Source([string]$base) {
    $s = Join-Path $base 'src'
    foreach ($d in 'session_x', 'boot_regions_x', 'apk', 'old_simulate') { New-Item -ItemType Directory -Force -Path (Join-Path $s $d) | Out-Null }
    $rnd = New-Object byte[] 2600000; [Random]::new(308).NextBytes($rnd)              # > 2 buffers de 1 MiB
    [IO.File]::WriteAllBytes((Join-Path $s 'session_x\system.img'), $rnd)
    [IO.File]::WriteAllBytes((Join-Path $s 'session_x\boot.img'), [byte[]](1..200))
    New-Item -ItemType Directory -Force -Path (Join-Path $s 'session_x\sub') | Out-Null
    [IO.File]::WriteAllText((Join-Path $s 'session_x\sub\manifest.json'), '{"a":1}')
    [IO.File]::WriteAllBytes((Join-Path $s 'boot_regions_x\head.img'), [byte[]](0..255))
    [IO.File]::WriteAllText((Join-Path $s 'apk\a.apk'), 'PK-fake')
    [IO.File]::WriteAllText((Join-Path $s 'old_simulate\x.img'), 'SIMULADO')
    return $s
}

$tmp = Join-Path ([IO.Path]::GetTempPath()) ("308os_bkcopy_" + [guid]::NewGuid().ToString('N').Substring(0, 8))
New-Item -ItemType Directory -Path $tmp | Out-Null
try {
    $src = New-Source $tmp
    $before = Snap $src

    Write-Host 'Dry-run (padrao) nao escreve'
    $dst = Join-Path $tmp 'dest1'
    $r = Run16 @('-Source', $src, '-Dest', $dst)
    Assert ($r.Code -eq 0) "dry-run padrao rc=0 ($($r.Code))"
    Assert (-not (Test-Path -LiteralPath $dst)) 'dry-run nao cria o Dest'
    Assert ($r.Out -match 'DRY-RUN: nada foi escrito') 'dry-run anuncia que nada foi escrito'
    Assert ($r.Out -notmatch 'old_simulate') 'pasta *_simulate fora do plano'
    Assert (((Snap $src) -join "`n") -eq ($before -join "`n")) 'origem intacta apos dry-run'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-DryRun')
    Assert (($r.Code -eq 0) -and -not (Test-Path -LiteralPath $dst)) '-DryRun explicito igual'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-DryRun', '-Execute')
    Assert ($r.Code -eq 2) '-DryRun + -Execute recusado (rc 2)'

    Write-Host 'Copia verificada'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Execute')
    Assert ($r.Code -eq 0) "execute rc=0 ($($r.Code)) $($r.Out)"
    $srcFiles = Get-ChildItem -LiteralPath $src -Recurse -File | Where-Object { $_.FullName -notmatch 'old_simulate' }
    $allSame = $true
    foreach ($f in $srcFiles) {
        $rel = $f.FullName.Substring($src.Length + 1)
        $d = Join-Path $dst $rel
        if (-not (Test-Path -LiteralPath $d) -or (Get-FileHash $d -Algorithm SHA256).Hash -ne (Get-FileHash $f.FullName -Algorithm SHA256).Hash) { $allSame = $false }
    }
    Assert $allSame 'todos os arquivos do destino = origem (SHA-256)'
    Assert (-not (Test-Path -LiteralPath (Join-Path $dst 'old_simulate'))) 'simulate nao copiado'
    Assert (@(Get-ChildItem -LiteralPath $dst -Recurse -File -Filter '*.part').Count -eq 0) 'nenhum .part restante'
    $mf = Get-Content -LiteralPath (Join-Path $dst 'MANIFEST_COPIA.json') -Raw -Encoding utf8 | ConvertFrom-Json
    Assert (($mf.verificado -eq $true) -and ($mf.arquivos.Count -eq 5) -and ($mf.simulated -eq $false)) 'MANIFEST_COPIA.json: 5 arquivos, verificado'
    Assert ((@($mf.arquivos | Where-Object { $_.sha256 -match '^[0-9a-f]{64}$' -and $_.tamanho -gt 0 -and $_.verificado }).Count) -eq 5) 'manifesto com tamanho/sha256/verificado por arquivo'
    $sums = Get-Content -LiteralPath (Join-Path $dst 'SHA256SUMS') -Encoding utf8
    Assert (($sums.Count -eq 5) -and (@($sums | Where-Object { $_ -match '^[0-9a-f]{64}  [^ ]' }).Count -eq 5)) 'SHA256SUMS no formato sha256sum (5 linhas)'
    Assert (((Snap $src) -join "`n") -eq ($before -join "`n")) 'origem intacta (tamanho, mtime, SHA-256) apos copia'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Verify')
    Assert (($r.Code -eq 0) -and ($r.Out -match 'VERIFY OK')) '-Verify ok no destino integro'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Execute')
    Assert (($r.Code -eq 0) -and ($r.Out -match '0 a copiar')) 'reexecucao idempotente: 0 a copiar'

    Write-Host 'Corrupcao no destino detectada; nunca sobrescreve'
    $victim = Join-Path $dst 'session_x\boot.img'
    $b = [IO.File]::ReadAllBytes($victim); $b[10] = $b[10] -bxor 0xFF; [IO.File]::WriteAllBytes($victim, $b)
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Verify')
    Assert (($r.Code -eq 3) -and ($r.Out -match 'DIVERGENCIA: sha256\s+session_x/boot.img')) '-Verify detecta 1 byte corrompido (rc 3)'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Execute')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'DIVERGENTE')) '-Execute recusa destino divergente (rc 2)'
    Assert (((Get-FileHash $victim -Algorithm SHA256).Hash) -ne (Get-FileHash (Join-Path $src 'session_x\boot.img') -Algorithm SHA256).Hash) 'divergente NAO foi sobrescrito'
    Remove-Item -LiteralPath $victim -Force
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Verify')
    Assert ($r.Code -eq 3) '-Verify detecta arquivo ausente'
    $r = Run16 @('-Source', $src, '-Dest', $dst, '-Execute')
    Assert (($r.Code -eq 0) -and ($r.Out -match 'copiando session_x/boot.img')) 'arquivo ausente e recopiado'
    Assert ((Run16 @('-Source', $src, '-Dest', $dst, '-Verify')).Code -eq 0) 'destino volta a verificar'
    Set-Content -LiteralPath (Join-Path $dst 'SHA256SUMS') -Value ('0' * 64 + '  apk/a.apk') -Encoding utf8
    Assert ((Run16 @('-Source', $src, '-Dest', $dst, '-Verify')).Code -eq 3) '-Verify detecta SHA256SUMS incoerente'

    Write-Host 'Recusas de caminho'
    $r = Run16 @('-Source', $src, '-Dest', (Join-Path $src 'copia_dentro'), '-Execute')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'DENTRO de Source') -and -not (Test-Path -LiteralPath (Join-Path $src 'copia_dentro'))) 'Dest dentro de Source recusado (nada criado)'
    $r = Run16 @('-Source', $src, '-Dest', $src.ToUpper() + '\', '-Execute')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'igual')) 'Dest igual a Source (caixa/barra final) recusado'
    $r = Run16 @('-Source', (Join-Path $src 'apk'), '-Dest', $src, '-Execute')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'ANCESTRAL')) 'Dest ancestral de Source recusado'
    $repoDst = 'C:\308OS\zz_copia_teste_nao_criar'
    $r = Run16 @('-Source', $src, '-Dest', $repoDst, '-Execute')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'repositorio') -and -not (Test-Path -LiteralPath $repoDst)) 'Dest dentro de C:\308OS recusado'
    $r = Run16 @('-Source', (Join-Path $tmp 'nao_existe'), '-Dest', (Join-Path $tmp 'd9'))
    Assert ($r.Code -eq 2) 'Source inexistente recusado'
    $r = Run16 @('-Source', $src, '-Dest', (Join-Path $tmp 'd8'), '-Folders', '..\x')
    Assert ($r.Code -eq 2) '-Folders com caminho recusado'

    Write-Host '.part orfao e -Folders incremental'
    $dst2 = Join-Path $tmp 'dest2'
    New-Item -ItemType Directory -Force -Path (Join-Path $dst2 'apk') | Out-Null
    [IO.File]::WriteAllText((Join-Path $dst2 'apk\a.apk.part'), 'lixo de copia interrompida')
    $r = Run16 @('-Source', $src, '-Dest', $dst2, '-Folders', 'apk', '-Execute')
    Assert (($r.Code -eq 0) -and ($r.Out -match 'orfao removido')) ".part orfao removido e arquivo recopiado ($($r.Code))"
    Assert ((-not (Test-Path -LiteralPath (Join-Path $dst2 'apk\a.apk.part'))) -and ((Get-Content (Join-Path $dst2 'apk\a.apk') -Raw) -eq 'PK-fake')) 'apk copiado correto, sem .part'
    $r = Run16 @('-Source', $src, '-Dest', $dst2, '-Folders', 'boot_regions_x', '-Execute')
    $mf2 = Get-Content -LiteralPath (Join-Path $dst2 'MANIFEST_COPIA.json') -Raw -Encoding utf8 | ConvertFrom-Json
    Assert (($r.Code -eq 0) -and ($mf2.arquivos.Count -eq 2)) 'segunda execucao com outra pasta mescla o manifesto (2 arquivos)'
    Assert ((Run16 @('-Source', $src, '-Dest', $dst2, '-Verify')).Code -eq 0) 'destino incremental verifica'

    Write-Host 'Espaco e FAT32 (dry-run, sem escrita)'
    $dst3 = Join-Path $tmp 'dest3'
    $r = Run16 @('-Source', $src, '-Dest', $dst3, '-TestFreeBytes', '1000')
    Assert (($r.Code -eq 2) -and ($r.Out -match 'espaco insuficiente') -and -not (Test-Path -LiteralPath $dst3)) 'espaco insuficiente recusado'
    $needBytes = [int64](($srcFiles | Measure-Object Length -Sum).Sum)
    $r = Run16 @('-Source', $src, '-Dest', $dst3, '-TestFreeBytes', ([string]$needBytes))   # = soma, sem os 5 %
    Assert ($r.Code -eq 2) 'espaco = soma (sem folga de 5 %) recusado'
    $r = Run16 @('-Source', $src, '-Dest', $dst3, '-TestFreeBytes', ([string]([int64]($needBytes * 1.06))))
    Assert ($r.Code -eq 0) 'espaco = soma + 6 % aceito'
    $big = Join-Path $src 'apk\gigante.bin'
    $fs = [IO.File]::Create($big); $fs.SetLength(5GB); $fs.Dispose()                          # esparso: nunca e lido (dry-run nao calcula hash)
    try {
        $r = Run16 @('-Source', $src, '-Dest', $dst3, '-TestFileSystem', 'FAT32', '-TestFreeBytes', '99999999999999')
        Assert (($r.Code -eq 2) -and ($r.Out -match 'FAT32') -and -not (Test-Path -LiteralPath $dst3)) 'FAT32 com arquivo >= 4 GiB recusado'
    } finally { Remove-Item -LiteralPath $big -Force }
    $r = Run16 @('-Source', $src, '-Dest', $dst3, '-TestFileSystem', 'FAT32')
    Assert ($r.Code -eq 0) 'FAT32 sem arquivo >= 4 GiB (system.img de 2 GiB) aceito'
    Assert (((Snap $src) -join "`n") -eq ($before -join "`n")) 'origem intacta ao final de todos os casos'
}
finally { Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue }
Write-Host ("`n{0} passaram, {1} falharam" -f $script:pass, $script:fail)
exit $(if ($script:fail -eq 0) { 0 } else { 1 })
