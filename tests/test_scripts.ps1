<#
  Testes dos scripts PowerShell (sem dependência de Pester). Exit 0 = todos passaram.
  pwsh tests/test_scripts.ps1
#>
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Import-Module (Join-Path $Root 'scripts\lib\Adb308.psm1') -Force
$script:fail = 0; $script:pass = 0
function Assert([bool]$cond, [string]$name) {
    if ($cond) { $script:pass++; Write-Host "  PASS $name" -ForegroundColor Green }
    else { $script:fail++; Write-Host "  FAIL $name" -ForegroundColor Red }
}
$tmp = Join-Path ([IO.Path]::GetTempPath()) ("308os_test_" + [guid]::NewGuid().ToString('N').Substring(0, 8))
New-Item -ItemType Directory -Path $tmp | Out-Null

Write-Host 'Guarda contra comandos destrutivos'
$blocked = @(
    'dd if=/dev/zero of=/dev/block/by-name/boot', 'mkfs.ext4 /dev/block/x', 'make_ext4fs /dev/x', 'rm -rf /system',
    'setprop persist.sys.x 1', 'reboot', 'reboot bootloader', 'mount -o remount,rw /system', 'echo 1 > /sys/class/x',
    'pm uninstall com.nwd.radio', 'pm disable com.nwd.backcar', 'am broadcast -a x', 'setenforce 0', 'flash_image boot /x',
    'cat /x > /data/y', 'stop nwd_service', 'settings put global x 1', 'input keyevent 3', 'chmod 777 /dev/ttyS1'
)
foreach ($c in $blocked) { Assert (-not (Test-308SafeCommand $c).Safe) "bloqueia: $c" }
$allowed = @('getprop', 'cat /proc/partitions', 'ls -l /dev/block/by-name', 'dd if=/dev/block/by-name/boot bs=1048576 2>/dev/null',
             'ls -d /dev/block/by-name 2>/dev/null', 'pm list packages -f -s', 'dumpsys package com.nwd.mycar', 'sha256sum /dev/block/x',
             'cat /proc/bus/input/devices 2>/dev/null', 'find /system/lib -type f 2>/dev/null', 'ls -l /system/lib/hw')
foreach ($c in $allowed) { Assert ((Test-308SafeCommand $c).Safe) "permite: $c" }

Write-Host 'Guarda: vetores compartilhados com o Python (tests/guard_vectors.json)'
$gv = Get-Content (Join-Path $PSScriptRoot 'guard_vectors.json') -Raw -Encoding utf8 | ConvertFrom-Json
$gvFail = @()
foreach ($c in $gv.allowed) { if (-not (Test-308SafeCommand $c).Safe) { $gvFail += "bloqueou legítimo: $c" } }
foreach ($c in $gv.blocked) { if ((Test-308SafeCommand $c).Safe) { $gvFail += "VAZOU: $c" } }
Assert ($gvFail.Count -eq 0) "vetores da guarda ($($gv.allowed.Count) permitidos, $($gv.blocked.Count) bloqueados) $($gvFail -join ' | ')"
Assert (-not (Test-308RemotePath "/dev/block/boot'; reboot'")) 'caminho remoto com aspas é recusado'
Assert (Test-308RemotePath '/system/app/NwdRadio/NwdRadio.apk') 'caminho remoto simples é aceito'
Assert (-not (Get-Command Invoke-308Process -ErrorAction SilentlyContinue)) 'Invoke-308Process não é exportado'

Write-Host 'Redação de identificadores'
$red = Protect-308Text "[ro.serialno]: [ABC123]`n[ro.product.model]: [X]`n[wifi.interface.mac]: [02:00:00:aa:bb:cc]`nSerial`t: 12345`nfoo aa:bb:cc:dd:ee:ff bar`nandroidboot.serialno=XYZ"
Assert ($red -notmatch 'ABC123') 'serial redigido'
Assert ($red -match '\[ro.product.model\]: \[X\]') 'propriedade comum preservada'
Assert ($red -notmatch 'aa:bb:cc') 'MAC redigido'
Assert ($red -notmatch '12345') 'Serial do cpuinfo redigido'
Assert ($red -notmatch 'XYZ') 'serialno do cmdline redigido'

Write-Host 'Parser de partições (sem nomes presumidos)'
$m = ConvertFrom-308Partitions -ProcPartitions "major minor #blocks name`n 179 0 1000 mmcblk0`n 179 1 64 mmcblk0p1`n 179 2 128 mmcblk0p2" `
     -ByNameListing "lrwxrwxrwx root root 1970-01-01 00:00 abc -> /dev/block/mmcblk0p1`nlrwxrwxrwx root root 1970-01-01 00:00 xyz -> /dev/block/mmcblk0p2" -ByNameDir '/dev/block/platform/soc/by-name'
Assert ($m.named.Count -eq 2) 'duas partições nomeadas'
Assert (($m.named | Where-Object name -eq 'xyz').size_bytes -eq 131072) 'tamanho em bytes (blocos de 1 KiB)'
Assert (($m.named | Where-Object name -eq 'abc').path -eq '/dev/block/platform/soc/by-name/abc') 'caminho by-name descoberto'
$h1 = Get-308MapHash $m; $m.named[0].size_bytes = 1; $h2 = Get-308MapHash $m
Assert ($h1 -ne $h2) 'MapHash muda quando o mapa muda'

$cl = ConvertFrom-308CmdlinePartitions 'boot-resource@nanda:env@nandb:boot@nandc:UDISK@nandj'
$mc = ConvertFrom-308Partitions -ProcPartitions " 93 0 16384 nanda`n 93 8 16384 nandb`n 93 16 32768 nandc`n 93 72 1024 nandj" -ByNameListing $cl
Assert ($mc.named.Count -eq 4 -and ($mc.named | Where-Object name -eq 'boot').size_bytes -eq 33554432) 'fallback cmdline partitions= gera mapa'

Write-Host 'Transferência binária preserva bytes'
$py = (Get-Command python -ErrorAction SilentlyContinue).Source
if ($py) {
    $out = Join-Path $tmp 'bin.out'
    $code = 'import sys; sys.stdout.buffer.write(bytes(range(256))*4096 + b"\r\n\n\r\x1a\x00")'
    $r = & (Get-Module Adb308) { param($a,$b,$o) Invoke-308Process -FilePath $a -ArgumentList $b -TimeoutSec 30 -StdOutFile $o } $py @('-c', $code) $out # $py -ArgumentList @('-c', $code) -TimeoutSec 30 -StdOutFile $out
    $expected = [byte[]]((0..255) * 4096 + @(13, 10, 10, 13, 26, 0))
    $got = [IO.File]::ReadAllBytes($out)
    Assert ($r.ExitCode -eq 0 -and $got.Length -eq $expected.Length) "tamanho preservado ($($got.Length))"
    $sha = [Security.Cryptography.SHA256]::Create()
    Assert ([Convert]::ToHexString($sha.ComputeHash($got)) -eq [Convert]::ToHexString($sha.ComputeHash($expected))) 'SHA-256 idêntico (CR/LF/0x1A/0x00 intactos)'
    $t = & (Get-Module Adb308) { param($a) Invoke-308Process -FilePath $a -ArgumentList @('-c', 'import time; time.sleep(10)') -TimeoutSec 1 } $py # $py -ArgumentList @('-c', 'import time; time.sleep(10)') -TimeoutSec 1
    Assert $t.TimedOut 'timeout encerra processo'
} else { Write-Host '  SKIP python ausente' }

Write-Host 'Fluxo completo em simulação'
$sess = Join-Path $tmp 'session'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\run_diagnostics.ps1') -Simulate -SessionDir $sess *> (Join-Path $tmp 'run.log')
Assert ($LASTEXITCODE -eq 0) 'run_diagnostics -Simulate termina sem erros'
$pm = Get-Content (Join-Path $sess 'partition_map.json') -Raw | ConvertFrom-Json
Assert ($pm.simulated -eq $true) 'saídas marcadas simulated=true'
Assert ((Get-Content (Join-Path $sess 'REPORT.md') -Raw) -match 'SIMULADO') 'relatório exibe SIMULADO'
Assert (-not (Select-String -Path (Join-Path $sess 'hardware\getprop.txt') -Pattern 'SIM0000000000' -Quiet)) 'serial simulado redigido no arquivo'

& pwsh -NoProfile -File (Join-Path $Root 'scripts\07_backup_partitions.ps1') -Simulate -SessionDir $sess *> $null
Assert ($LASTEXITCODE -ne 0) 'backup sem -Authorize falha'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\07_backup_partitions.ps1') -Simulate -SessionDir $sess -Authorize -MapHash 'errado' *> $null
Assert ($LASTEXITCODE -ne 0) 'backup com MapHash errado falha'
$bdir = Join-Path $tmp 'bk'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\07_backup_partitions.ps1') -Simulate -SessionDir $sess -Authorize -MapHash $pm.data.map_hash -Partitions 'boot,env,UDISK' -OutDir $bdir *> $null
Assert ($LASTEXITCODE -eq 0) 'backup autorizado conclui'
$man = Get-Content (Join-Path $bdir 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
Assert (-not $man.items.ContainsKey('UDISK')) 'partição com dados pessoais excluída por padrão'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\08_verify_backups.ps1') -BackupDir $bdir -Quiet
Assert ($LASTEXITCODE -eq 0) 'verificação íntegra'
$f = Join-Path $bdir 'boot.img'; $b = [IO.File]::ReadAllBytes($f); $b[100] = $b[100] -bxor 0xFF; [IO.File]::WriteAllBytes($f, $b)
& pwsh -NoProfile -File (Join-Path $Root 'scripts\08_verify_backups.ps1') -BackupDir $bdir -Quiet
Assert ($LASTEXITCODE -ne 0) 'verificação detecta corrupção'
Set-Content (Join-Path $bdir 'env.img.part') 'x'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\08_verify_backups.ps1') -BackupDir $bdir -Quiet
Assert ($LASTEXITCODE -ne 0) 'verificação detecta arquivo .part'

Write-Host 'Dry-run não chama adb'
$dsess = Join-Path $tmp 'dry'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\02_collect_hardware.ps1') -DryRun -SessionDir $dsess *> $null
Assert ($LASTEXITCODE -eq 0 -and (Select-String -Path (Join-Path $dsess 'logs\session.log') -Pattern 'shell: getprop' -Quiet)) 'dry-run registra comandos sem executar'

Remove-Item -Recurse -Force $tmp
Write-Host ("`n{0} passaram, {1} falharam" -f $script:pass, $script:fail)
if ($script:fail) { exit 1 } else { exit 0 }
