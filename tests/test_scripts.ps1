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

Write-Host 'Redação: vetores compartilhados com o Python (tests/redact_vectors.json)'
$rv = Get-Content (Join-Path $PSScriptRoot 'redact_vectors.json') -Raw -Encoding utf8 | ConvertFrom-Json
foreach ($c in $rv.cases) {
    $o = Protect-308Text $c.input; $okc = $true
    if ($c.PSObject.Properties['absent'])  { foreach ($x in $c.absent)  { if ($o.Contains($x)) { $okc = $false } } }
    if ($c.PSObject.Properties['present']) { foreach ($x in $c.present) { if (-not $o.Contains($x)) { $okc = $false } } }
    Assert $okc "redação: $($c.name)"
}
Write-Host 'Log/console sem serial nem IP; sessão não mistura modos'
$ls = Join-Path $tmp 'logsess'
$null = Initialize-308Session -Mode Simulate -SessionDir $ls -Serial 'SIM-10.9.8.7:5555'
Write-308Log 'conectando SIM-10.9.8.7:5555 (host 10.9.8.7) imei 356938035643809'
$warn = Write-308Log 'aviso SIM-10.9.8.7:5555' 'WARN' 3>&1 | Out-String
$lg = Get-Content (Join-Path $ls 'logs\session.log') -Raw
Assert ($lg -notmatch '10\.9\.8\.7' -and $lg -notmatch '356938035643809' -and $lg -match '<SERIAL>') 'session.log sem serial/IP/IMEI crus'
Assert ($warn -notmatch '10\.9\.8\.7' -and $warn -match '<SERIAL>') 'console (WARN) sem serial/IP crus'
$thr = $false; try { $null = Initialize-308Session -Mode DryRun -SessionDir $ls } catch { $thr = $true }
Assert $thr 'Initialize-308Session recusa reaproveitar sessão em outro modo'
Assert ((Initialize-308Session -Mode Simulate -SessionDir $ls).Serial -eq 'SIM-10.9.8.7:5555') 'reinicialização na mesma sessão herda o serial da memória'
$ls2 = Join-Path $tmp 'logsess2'; New-Item -ItemType Directory -Force $ls2 | Out-Null
'{"data":{"serial":"<SERIAL>"}}' | Set-Content (Join-Path $ls2 'connection.json')
Assert (-not (Initialize-308Session -Mode Simulate -SessionDir $ls2).Serial) 'serial redigido em connection.json não é usado como serial'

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
$fbOk = $true; try { $null = Resolve-308PartitionMounts -Named $mc.named -Mounts "rootfs / rootfs ro 0 0`n/dev/block/nandj /data ext4 rw,nosuid 0 0`n/dev/block/nandc /boot vfat rw 0 0" } catch { $fbOk = $false }
Assert ($fbOk -and $null -eq ($mc.named | Where-Object name -eq 'boot').path) '03: fallback por cmdline (path nulo) não lança'
Assert ((($mc.named | Where-Object name -eq 'UDISK').personal_reason) -eq 'mount:/data') '03: fallback casa montagem pelo device'
$mu = ConvertFrom-308Partitions -ProcPartitions " 93 0 100 nanda`n 93 8 100 nandb" -ByNameListing (ConvertFrom-308CmdlinePartitions 'Userdata@nanda:boot@nandb')
$null = Resolve-308PartitionMounts -Named $mu.named -Mounts ''
Assert ((($mu.named | Where-Object name -eq 'Userdata').personal_reason) -eq 'name:Userdata' -and -not ($mu.named | Where-Object name -eq 'boot').personal_data) 'dados pessoais por nome (sem distinguir maiúsculas), boot não'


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

function Invoke-308Test([string]$Script, [string[]]$Arguments) {
    $o = & pwsh -NoProfile -File (Join-Path $Root "scripts\$Script") @Arguments *>&1 | Out-String
    [pscustomobject]@{ Code = $LASTEXITCODE; Out = $o }
}
function Edit-Manifest([string]$Dir, [scriptblock]$Edit) {
    $mf = Join-Path $Dir 'manifest.json'
    $mm = Get-Content $mf -Raw | ConvertFrom-Json -AsHashtable; & $Edit $mm; $mm | ConvertTo-Json -Depth 8 | Set-Content $mf -Encoding utf8
}
$H = $pm.data.map_hash
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess)
Assert ($r.Code -ne 0) 'backup sem -Authorize falha'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', 'errado')
Assert ($r.Code -ne 0) 'backup com MapHash errado falha'
Assert ($pm.data.proc_partitions_hash -match '^[0-9a-f]{64}$') '03 grava proc_partitions_hash no mapa'

# sem vazamento de serial/IP em connection.json e session.log; nenhum BLOQUEADO nos logs
$leak = @('connection.json', 'logs\session.log') | ForEach-Object { Select-String -Path (Join-Path $sess $_) -Pattern '10\.218\.76\.34', 'SIM-10' -Quiet }
Assert (-not ($leak -contains $true)) 'connection.json e session.log sem serial/IP crus'
Assert ((Get-Content (Join-Path $sess 'connection.json') -Raw | ConvertFrom-Json).data.serial -eq '<SERIAL>') 'connection.json guarda <SERIAL>'
Assert (-not (Select-String -Path (Join-Path $sess 'logs\*.log') -Pattern 'BLOQUEADO' -Quiet)) 'nenhum comando BLOQUEADO nos logs da sessão'

# backup completo: exclusão por montagem (UDISK) e por nome (cache, frp, private); 08 => ÍNTEGRO com cobertura 6/6
$bfull = Join-Path $tmp 'bk_full'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-OutDir', $bfull)
Assert ($r.Code -eq 0 -and $r.Out -match 'voo ok') 'backup completo autorizado conclui (com pré-voo)'
$man = Get-Content (Join-Path $bfull 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
Assert ($man.excluded['UDISK'] -eq 'mount:/data') 'manifest.excluded: UDISK por ponto de montagem'
Assert (($man.excluded['cache'] -eq 'name:cache') -and ($man.excluded['frp'] -eq 'name:frp') -and ($man.excluded['private'] -eq 'name:private')) 'manifest.excluded: cache/frp/private por nome'
Assert (-not $man.items.ContainsKey('UDISK') -and -not $man.items.ContainsKey('cache') -and $man.items.Count -eq 6) 'partições pessoais fora; 6 não pessoais copiadas'
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bfull, '-Quiet')
$vj = Get-Content (Join-Path $bfull 'verify.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 0 -and $vj.status -eq 'INTEGRO' -and $vj.coverage.text -eq '6/6' -and $vj.simulated) 'verificação ÍNTEGRO só com cobertura completa (6/6), marcada simulada'
Assert ($vj.items[0].remote_algo -eq 'simulated') '08 exibe remote_algo'

# subconjunto => PARCIAL (cobertura 2/6), nunca ÍNTEGRO
$bsub = Join-Path $tmp 'bk_sub'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-Partitions', 'boot,env,UDISK', '-OutDir', $bsub)
$msub = Get-Content (Join-Path $bsub 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
Assert ($r.Code -eq 0 -and -not $msub.items.ContainsKey('UDISK')) 'subconjunto: UDISK excluída por padrão'
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bsub, '-Quiet')
Assert ($r.Code -eq 2 -and (Get-Content (Join-Path $bsub 'verify.json') -Raw | ConvertFrom-Json).coverage.text -eq '2/6') 'subconjunto: 08 => PARCIAL (2/6), exit 2'

# 08: algoritmo fraco, sem hash remoto, partição ausente => PARCIAL; real exige sha256sum
$bw = Join-Path $tmp 'bk_weak'; Copy-Item $bfull $bw -Recurse
Edit-Manifest $bw { param($mm) $mm.items['boot'].remote_algo = 'md5sum' }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bw, '-Quiet')
Assert ($r.Code -eq 2 -and (Get-Content (Join-Path $bw 'verify.json') -Raw | ConvertFrom-Json).items.Where({ $_.name -eq 'boot' }).verdict -like 'PARCIAL*') '08: md5sum => PARCIAL, não ÍNTEGRO'
Edit-Manifest $bw { param($mm) $mm.items['boot'].remote_algo = 'simulated'; $mm.items['env'].status = 'ok-unverified' }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bw, '-Quiet')
Assert ($r.Code -eq 2) '08: ok-unverified => PARCIAL'
Edit-Manifest $bw { param($mm) $mm.items['env'].status = 'ok'; $mm.items.Remove('env') }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bw, '-Quiet')
$vw = Get-Content (Join-Path $bw 'verify.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 2 -and $vw.coverage.text -eq '5/6' -and ($vw.coverage.missing_or_not_ok -contains 'env')) '08: partição não pessoal ausente => PARCIAL (5/6)'
Remove-Item $bw -Recurse -Force; Copy-Item $bfull $bw -Recurse
Edit-Manifest $bw { param($mm) $mm.simulated = $false }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bw, '-Quiet')
Assert ($r.Code -eq 2) '08: manifesto real com algoritmo simulated nunca é ÍNTEGRO'
Edit-Manifest $bw { param($mm) foreach ($k in @($mm.items.Keys)) { $mm.items[$k].remote_algo = 'sha256sum' } }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bw, '-Quiet')
Assert ($r.Code -eq 0) '08: sha256sum + cobertura completa (manifesto sintético) => ÍNTEGRO'

# manifesto com modo trocado aborta; sessão não aceita outro modo
$bm = Join-Path $tmp 'bk_mode'; Copy-Item $bfull $bm -Recurse
Edit-Manifest $bm { param($mm) $mm.simulated = $false }
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-OutDir', $bm)
Assert ($r.Code -ne 0 -and $r.Out -match 'misture backup') '07: manifest.simulated divergente do modo aborta'
$r = Invoke-308Test '02_collect_hardware.ps1' @('-DryRun', '-SessionDir', $sess)
Assert ($r.Code -ne 0 -and $r.Out -match 'misture modos') 'sessão criada em Simulate não aceita DryRun (session.json.mode)'

# exclusão por NOME mesmo com mapa antigo (sem mount/personal_data) e pré-voo
$sessC = Join-Path $tmp 'sess_name'; Copy-Item $sess $sessC -Recurse
$pmf = Join-Path $sessC 'partition_map.json'
$pj = Get-Content $pmf -Raw | ConvertFrom-Json
foreach ($x in $pj.data.partitions) { $x.mount = $null; $x.fs = $null; $x.personal_data = $false }
$pj | ConvertTo-Json -Depth 10 | Set-Content $pmf -Encoding utf8
$bn = Join-Path $tmp 'bk_name'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sessC, '-Authorize', '-MapHash', $H, '-Partitions', 'boot,UDISK,frp', '-OutDir', $bn)
$mn = Get-Content (Join-Path $bn 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
Assert ($r.Code -eq 0 -and $mn.excluded['UDISK'] -eq 'name:UDISK' -and $mn.excluded['frp'] -eq 'name:frp' -and -not $mn.items.ContainsKey('UDISK') -and $mn.items.ContainsKey('boot')) '07: UDISK/frp excluídos POR NOME (mapa sem montagem), motivo no manifest'
$bi = Join-Path $tmp 'bk_incl'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sessC, '-Authorize', '-MapHash', $H, '-Partitions', 'boot,UDISK', '-IncludePersonalData', '-OutDir', $bi)
Assert ($r.Code -eq 0 -and (Test-Path (Join-Path $bi 'UDISK.img'))) '-IncludePersonalData inclui a partição por nome'

$pj.data.proc_partitions_hash = ('0' * 64); $pj | ConvertTo-Json -Depth 10 | Set-Content $pmf -Encoding utf8
$bp = Join-Path $tmp 'bk_pre'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sessC, '-Authorize', '-MapHash', $H, '-OutDir', $bp)
Assert ($r.Code -ne 0 -and $r.Out -match 'mudou desde o 03' -and -not (Test-Path (Join-Path $bp '*.img'))) 'pré-voo: /proc/partitions divergente do mapa aborta antes de qualquer leitura'
$pj.data.PSObject.Properties.Remove('proc_partitions_hash'); $pj | ConvertTo-Json -Depth 10 | Set-Content $pmf -Encoding utf8
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sessC, '-Authorize', '-MapHash', $H, '-OutDir', $bp)
Assert ($r.Code -ne 0 -and $r.Out -match 'sem proc_partitions_hash') 'pré-voo: mapa antigo sem proc_partitions_hash aborta (reexecutar 03)'

# -SkipTo 7 com -Ip: o 07 conecta sozinho; IP inválido é recusado; connection.json não guarda IP
$sessE = Join-Path $tmp ('tst_' + [guid]::NewGuid().ToString('N').Substring(0, 8)); Copy-Item $sess $sessE -Recurse
$r = Invoke-308Test 'run_diagnostics.ps1' @('-Simulate', '-SessionDir', $sessE, '-SkipTo', '7', '-Ip', '10.218.76.34', '-Backup', '-Authorize', '-MapHash', $H)
Remove-Item (Join-Path $Root ('backups\' + (Split-Path $sessE -Leaf))) -Recurse -Force -ErrorAction SilentlyContinue
Assert ($r.Code -eq 0 -and (Select-String -Path (Join-Path $sessE 'logs\session.log') -Pattern 'adb connect' -Quiet)) '-SkipTo 7 -Ip: o 07 conecta no início e conclui'
Assert (-not (Select-String -Path (Join-Path $sessE 'connection.json'), (Join-Path $sessE 'logs\session.log') -Pattern '10\.218\.76\.34' -Quiet)) '-Ip não vaza para connection.json/session.log'
foreach ($bad in '10.1', '010.001.001.001', '999.1.1.1', '0x7f.1.1.1', '10.1.1.1.1') {
    $r = Invoke-308Test '01_connect.ps1' @('-Simulate', '-SessionDir', (Join-Path $tmp 'ipbad'), '-Ip', $bad)
    Assert ($r.Code -ne 0) "01_connect recusa IP inválido: $bad"
}

Write-Host 'Verificação: corrupção e .part'
$f = Join-Path $bfull 'boot.img'; $b = [IO.File]::ReadAllBytes($f); $b[100] = $b[100] -bxor 0xFF; [IO.File]::WriteAllBytes($f, $b)
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bfull, '-Quiet')
Assert ($r.Code -eq 1) 'verificação detecta corrupção (exit 1)'
Set-Content (Join-Path $bfull 'env.img.part') 'x'
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bfull, '-Quiet')
Assert ($r.Code -ne 0) 'verificação detecta arquivo .part'

Write-Host 'Dry-run não chama adb'
$dsess = Join-Path $tmp 'dry'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\02_collect_hardware.ps1') -DryRun -SessionDir $dsess *> $null
Assert ($LASTEXITCODE -eq 0 -and (Select-String -Path (Join-Path $dsess 'logs\session.log') -Pattern 'shell: getprop' -Quiet)) 'dry-run registra comandos sem executar'

Write-Host 'Observação NWD (10) só com leituras da guarda'
$sessN = Join-Path $tmp 'sess_nwd'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\10_observe_nwd.ps1') -Simulate -SessionDir $sessN *> (Join-Path $tmp 'nwd.log')
Assert ($LASTEXITCODE -eq 0) '10_observe_nwd -Simulate termina sem erros'
$nw = (Get-Content (Join-Path $sessN 'nwd_observe.json') -Raw -Encoding utf8 | ConvertFrom-Json)
Assert ($nw.simulated -and @($nw.data.nwd_processes).Count -eq 2) '10: PIDs com.nwd.* extraídos no PC (fixture SIMULADO)'
Assert ((@($nw.data.nwd_device_nodes.'com.nwd.SIMULATED.mcuservice') -contains '/dev/ttyS3')) '10: nó /dev/ttyS3 aberto pelo serviço detectado'
Assert (-not (Select-String -Path (Join-Path $sessN 'logs\session.log') -Pattern 'BLOQUEADO' -Quiet)) '10: nenhum comando recusado pela guarda'
& pwsh -NoProfile -File (Join-Path $Root 'scripts\10_observe_nwd.ps1') -Simulate -SessionDir $sessN -Snapshot 're;boot' *> $null
Assert ($LASTEXITCODE -ne 0) '10: rótulo de snapshot com metacaractere é recusado'

Remove-Item -Recurse -Force $tmp
Write-Host ("`n{0} passaram, {1} falharam" -f $script:pass, $script:fail)
if ($script:fail) { exit 1 } else { exit 0 }
