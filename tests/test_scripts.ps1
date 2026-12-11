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

Write-Host 'Captura PNG: validação com fixture sem ADB'
$avdSource = Get-Content (Join-Path $Root 'scripts\avd_rom_sim.ps1') -Raw -Encoding utf8
$fnStart = $avdSource.IndexOf('function Test-EmulatorSerial')
$fnEnd = $avdSource.IndexOf('function Wait-Boot', $fnStart)
$pngModule = Join-Path $tmp 'avd_png.psm1'
Set-Content -LiteralPath $pngModule -Value ($avdSource.Substring($fnStart, $fnEnd - $fnStart) + "`nExport-ModuleMember -Function Test-EmulatorSerial, Test-CaptureApi, Resolve-CapturePath, Get-PngInfo") -Encoding utf8
Import-Module $pngModule -Force
$fixturePng = [byte[]](137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,4,0,0,0,2,88)
$pi = Get-PngInfo $fixturePng
Assert ($pi.Width -eq 1024 -and $pi.Height -eq 600) 'PNG: dimensões IHDR 1024x600'
$badPng = [byte[]](0,1,2,3,4,5,6,7,0,0,0,13,73,72,68,82,0,0,4,0,0,0,2,88)
$badRejected = $false; try { Get-PngInfo $badPng | Out-Null } catch { $badRejected = $true }
Assert $badRejected 'PNG: assinatura inválida recusada'
$targetCandidates = @('emulator-5676','emulator-5554','emulator-5683','emulator-5555','127.0.0.1:5555','FAKE:5555','')
$targetAccepted = @($targetCandidates | Where-Object { Test-EmulatorSerial $_ 5676 })
Assert ($targetAccepted.Count -eq 1 -and $targetAccepted[0] -eq 'emulator-5676') 'alvo: serial explícito, faixa/paridade e porta configurada'
$captureDir = Join-Path $tmp 'project'
$okPath = Resolve-CapturePath $captureDir 'diagnostics/ui_v3/case/home.png'
Assert ($okPath -eq [IO.Path]::GetFullPath((Join-Path $captureDir 'diagnostics/ui_v3/case/home.png'))) 'caminho: PNG sob diagnostics/ui_v3 aceito'
$pathRejected = $false; try { Resolve-CapturePath $captureDir 'diagnostics/ui_v3/../other.png' | Out-Null } catch { $pathRejected = $true }
Assert $pathRejected 'caminho: escape do diretório recusado'
$extRejected = $false; try { Resolve-CapturePath $captureDir 'diagnostics/ui_v3/home.jpg' | Out-Null } catch { $extRejected = $true }
Assert $extRejected 'caminho: extensão não PNG recusada'
Assert (Test-EmulatorSerial 'emulator-5676' 5676 -and -not (Test-EmulatorSerial 'emulator-5554' 5676)) 'alvo: serial corresponde à porta configurada'
Assert (Test-CaptureApi '25' -and -not (Test-CaptureApi '36') -and -not (Test-CaptureApi '')) 'captura: exige SDK 25 comprovado'
$pngHash = [Security.Cryptography.SHA256]::Create().ComputeHash($fixturePng)
Assert (([Convert]::ToHexString($pngHash)).Length -eq 64) 'PNG: SHA-256 fixture calculável'
Remove-Module (Split-Path $pngModule -LeafBase) -ErrorAction SilentlyContinue
Write-Host 'Emulador clicável (avd_clickable.ps1): plano em -DryRun, janela visível, só emulador'
$clk = Join-Path $Root 'scripts\avd_clickable.ps1'
$clkSource = Get-Content $clk -Raw -Encoding utf8
$clkCode = (($clkSource -replace '(?s)<#.*?#>', '') -split "`n" | Where-Object { $_.TrimStart() -notmatch '^#' }) -join "`n"
$pwshExe = (Get-Process -Id $PID).Path
foreach ($flag in '-DryRun', '-Simulate') {
    $clkOut = (& $pwshExe -NoProfile -File $clk -Build $flag 2>&1 | Out-String)
    Assert ($LASTEXITCODE -eq 0 -and $clkOut -match 'nada sera executado') "clicável $flag`: plano impresso, exit 0"
    Assert ($clkOut -match 'assembleEvalDebug' -and $clkOut -match '-Pemu') "clicável $flag`: compila com -Pemu"
    Assert ($clkOut -match 'install -r -t' -and $clkOut -match 'RECORD_AUDIO' -and $clkOut -match 'show_ime_with_hard_keyboard 1') "clicável $flag`: install, permissão e teclado"
    Assert ($clkOut -match '--es screen home' -and $clkOut -match 'git rev-parse --short HEAD' -and $clkOut -match 'SHA-256') "clicável $flag`: abre a Home e imprime commit/SHA-256"
    Assert ($clkOut -match 'NAO e encerrado') "clicável $flag`: não encerra o emulador"
}
$badPort = (& $pwshExe -NoProfile -File $clk -DryRun -Port 5555 2>&1 | Out-String); $badPortExit = $LASTEXITCODE
Assert ($badPortExit -ne 0 -and $badPort -match 'recusado|invalida') 'clicável: porta ímpar/fora da faixa recusada'
Assert ($clkCode -notmatch "'-no-window'" -and $clkCode -notmatch 'WindowStyle' -and $clkCode -notmatch 'Hidden') 'clicável: emulador com janela (sem -no-window/WindowStyle Hidden)'
Assert ($clkCode -notmatch '(?i)\badb(\.exe)?\s+connect|\$Adb\s+(connect|disconnect|tcpip|pair)|emu\s+kill') 'clicável: nunca adb connect/tcpip/pair nem encerra o emulador'
Assert ($clkCode -match "'install',\s*'-r',\s*'-t'" -and $clkCode -match '-Pemu assembleEvalDebug') 'clicável: install -r -t e gradle -Pemu no código'
$cfStart = $clkSource.IndexOf('function Test-EmulatorSerial'); $cfEnd = $clkSource.IndexOf('if (-not (Test-EmulatorSerial', $cfStart)
$clkModule = Join-Path $tmp 'clk_serial.psm1'
Set-Content -LiteralPath $clkModule -Value ($clkSource.Substring($cfStart, $cfEnd - $cfStart) + "`nExport-ModuleMember -Function Test-EmulatorSerial") -Encoding utf8
Import-Module $clkModule -Force
Assert ((Test-EmulatorSerial 'emulator-5676' 5676) -and -not (Test-EmulatorSerial '192.168.0.5:5555' 5676) -and -not (Test-EmulatorSerial 'emulator-5554' 5676)) 'clicável: só serial emulator-N igual à porta'
Remove-Module (Split-Path $clkModule -LeafBase) -ErrorAction SilentlyContinue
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
foreach ($x in $pj.data.partitions) { $x.mount = $null; $x.fs = $null; $x.personal_data = $false
    # UDISK simulada de 25 GiB tornava o caso dependente do espaço livre real do disco (checagem vale em Simulate)
    if ($x.name -eq 'UDISK') { $x.size_bytes = 1MB } }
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

Write-Host 'Registrador de campo (15): somente leitura, disco do PC'
$fl = Join-Path $Root 'scripts\15_field_logger.ps1'
$sessF = Join-Path $tmp 'sess_field'
$flOut = & pwsh -NoProfile -File $fl -Simulate -SessionDir $sessF -Snapshot 'fm_para_bt' *> (Join-Path $tmp 'field_snap.log')
Assert ($LASTEXITCODE -eq 0) '15: -Simulate -Snapshot termina sem erros'
$snapFiles = @(Get-ChildItem (Join-Path $sessF 'audio') -Filter '*_fm_para_bt_*.txt' -ErrorAction SilentlyContinue)
$snapKinds = @('audio', 'flinger', 'policy', 'media_session', 'logcat', 'ps')
$snapMissing = @($snapKinds | Where-Object { $k = $_; -not ($snapFiles | Where-Object { $_.Name -match "^\d{6}_fm_para_bt_$k\.txt$" }) })
Assert ($snapFiles.Count -eq 6 -and $snapMissing.Count -eq 0) "15: Snapshot grava os 6 arquivos em audio\ $($snapMissing -join ',')"
Assert ((Get-Content $snapFiles[0].FullName -Raw -Encoding utf8) -match 'SIMULADO') '15: arquivos do Snapshot simulado levam a faixa SIMULADO'
$flLog = Get-Content (Join-Path $sessF 'logs\session.log') -Raw
Assert ($flLog -match 'shell: dumpsys media\.audio_flinger' -and $flLog -match 'shell: dumpsys media\.audio_policy' -and $flLog -notmatch 'BLOQUEADO') '15: snapshot usa as leituras novas da guarda sem recusa'
& pwsh -NoProfile -File $fl -Simulate -SessionDir $sessF -Snapshot 'x;y' *> $null
Assert ($LASTEXITCODE -ne 0) '15: rótulo de snapshot com metacaractere é recusado'
$sessF2 = Join-Path $tmp 'sess_field2'
& pwsh -NoProfile -File $fl -Simulate -SessionDir $sessF2 *> $null
$simLogs = @(Get-ChildItem (Join-Path $sessF2 'logcat') -Filter 'logcat_*_01.txt' -ErrorAction SilentlyContinue)
Assert ($LASTEXITCODE -eq 0 -and $simLogs.Count -eq 1 -and (Get-Content $simLogs[0].FullName -Raw) -match 'SIMULADO') '15: modo contínuo -Simulate grava logcat_<HHmmss>_01.txt simulado sem adb'
& pwsh -NoProfile -File $fl -DryRun -Serial 'emulator-5554' -SessionDir (Join-Path $tmp 'sess_field3') *> $null
Assert ($LASTEXITCODE -ne 0) '15: serial emulator-* sem -Lab é recusado'
& pwsh -NoProfile -File $fl -DryRun -Serial 'emulator-5554' -Lab -SessionDir (Join-Path $tmp 'sess_field3') *> $null
Assert ($LASTEXITCODE -eq 0) '15: serial emulator-<n> com -Lab é aceito (DryRun)'
& pwsh -NoProfile -File $fl -DryRun -Serial '10.0.0.2:5555' -Lab -SessionDir (Join-Path $tmp 'sess_field3') *> $null
Assert ($LASTEXITCODE -ne 0) '15: -Lab só aceita emulator-<n> (IP:porta recusado)'
& pwsh -NoProfile -File $fl -DryRun -Serial 'emulator-55x' -Lab -SessionDir (Join-Path $tmp 'sess_field3') *> $null
Assert ($LASTEXITCODE -ne 0) '15: -Lab recusa emulator-<não numérico>'
& pwsh -NoProfile -File $fl -SessionDir (Join-Path $tmp 'sess_field4') *> $null
Assert ($LASTEXITCODE -ne 0 -and -not (Test-Path (Join-Path $tmp 'sess_field4'))) '15: Live sem -Serial é recusado antes de criar sessão/adb'
$sa = Get-308LogcatStreamArgs -Serial 'ABC123'
Assert (($sa -join ' ') -ceq '-s ABC123 logcat -v threadtime' -and (Test-308LogcatStreamArgs $sa)) '15: argumentos do logcat contínuo = -s <serial> logcat -v threadtime'
$saBad = @('-c', '-G', '-P', '-f', '-r', '-n', 'shell', '-d', '-b', 'clear', 'exec-out', 'pull', 'reboot') | Where-Object { $sa -contains $_ }
Assert (@($saBad).Count -eq 0) '15: args do logcat contínuo sem -c/-G/-P/-f/-r/-n nem shell'
Assert (-not (Test-308LogcatStreamArgs @('logcat', '-c')) -and -not (Test-308LogcatStreamArgs @('shell', 'logcat', '-v', 'threadtime')) -and -not (Test-308LogcatStreamArgs @('-s', 'X', 'logcat', '-v', 'threadtime', '-f', '/data/x')) -and -not (Test-308LogcatStreamArgs @('-s', 'a b', 'logcat', '-v', 'threadtime'))) '15: validador recusa args fora do padrão fixo'
Assert ((Test-308LogcatStreamArgs @('logcat', '-v', 'threadtime'))) '15: validador aceita sem -s'
# rotação e reabertura com transporte FALSO (nenhuma conexão real): adb falso imprime 60 linhas e termina
$fakeLog = Join-Path $tmp 'fake_logcat_adb.cmd'
$fakeArgs = Join-Path $tmp 'fake_logcat_args.txt'
Set-Content -LiteralPath $fakeLog -Encoding ascii -Value @('@echo off', 'echo %*> "%FAKE_LOGCAT_ARGS%"', 'for /L %%i in (1,1,60) do @echo 11-27 11:00:%%i.000   100   100 I Tag: linha %%i xxxxxxxxxxxxxxxxxxxxxxxx')
$prevAdb = $env:ADB308_ADB_PATH; $env:ADB308_ADB_PATH = $fakeLog; $env:FAKE_LOGCAT_ARGS = $fakeArgs
try {
    $null = Initialize-308Session -Mode Live -SessionDir (Join-Path $tmp 'sess_field_live') -Serial 'FAKEUSB'
    $stream = Invoke-308LogcatStream -OutDir (Join-Path $tmp 'sess_field_live\logcat') -MaxBytes 1500 -MaxReconnects 1 -ReconnectDelaySec 0
    $sf = @($stream.Files | ForEach-Object { Get-Item $_ })
    Assert ($sf.Count -ge 3 -and @($sf | Where-Object { $_.Length -gt 1500 + 200 }).Count -eq 0) "15: rotação por tamanho (arquivos=$($sf.Count), nenhum acima de MaxBytes+1 linha)"
    Assert ($sf[0].Name -match '^logcat_\d{6}_01\.txt$' -and $sf[1].Name -match '^logcat_\d{6}_02\.txt$') '15: nomes logcat_<HHmmss>_NN.txt'
    Assert ($stream.Reconnects -eq 1 -and $stream.Reason -eq 'limite-de-reconexoes' -and $stream.Lines -eq 120) "15: reabre o adb ao terminar e respeita o limite (reaberturas=$($stream.Reconnects), linhas=$($stream.Lines))"
    Assert (@($sf | Where-Object { (Get-Content $_.FullName -Raw) -match '# --- reabertura 1' }).Count -eq 1) '15: marcador de reabertura gravado'
    Assert ((Get-Content $fakeArgs -Raw).Trim() -ceq '-s FAKEUSB logcat -v threadtime') '15: adb recebeu exatamente -s <serial> logcat -v threadtime'
    $fl2 = Get-Content (Join-Path $tmp 'sess_field_live\logs\session.log') -Raw
    Assert ($fl2 -match 'logcat contínuo: início' -and $fl2 -match 'logcat contínuo: fim') '15: início/fim registrados no session.log'
} finally { $env:ADB308_ADB_PATH = $prevAdb; Remove-Item Env:\FAKE_LOGCAT_ARGS -ErrorAction SilentlyContinue }

Write-Host 'Coleta: status por artefato (transporte FALSO tests/fixtures/coleta/fake_adb.cmd; nenhuma conexão real)'
$fakeCmd = Join-Path $Root 'tests\fixtures\coleta\fake_adb.cmd'
if ($py -and (Test-Path $fakeCmd)) {
    $env:ADB308_ADB_PATH = $fakeCmd
    function New-FakeScenario($obj) {
        $f = Join-Path $tmp ('scn_' + [guid]::NewGuid().ToString('N').Substring(0, 6) + '.json')
        $obj | ConvertTo-Json -Depth 8 | Set-Content $f -Encoding utf8
        $env:FAKE_ADB_SCENARIO = $f
        return $f
    }
    $cs = Join-Path $tmp 'coleta_live'; $pd = Join-Path $cs 'out'
    $pullFiles = [ordered]@{
        '/t/ok.so' = @{ size = 5000 }; '/t/drop_ok.so' = @{ size = 5000 }; '/t/drop_all.so' = @{ size = 5000 }; '/t/short.so' = @{ size = 5000 }
        '/t/corrupt.so' = @{ size = 5000 }; '/t/empty.so' = @{ size = 5000 }; '/t/missing.so' = @{ size = 5000 }; '/t/lost_ok.so' = @{ size = 5000 }
        '/t/size_ok.so' = @{ size = 5000 }
    }
    $null = New-FakeScenario @{
        files = $pullFiles
        pull = @{ '/t/drop_ok.so' = @('drop', 'ok'); '/t/drop_all.so' = @('drop'); '/t/short.so' = @('short'); '/t/corrupt.so' = @('corrupt')
                  '/t/empty.so' = @('empty'); '/t/missing.so' = @('missing'); '/t/lost_ok.so' = @('lost', 'ok') }
    }
    $c0 = Initialize-308Session -Mode Live -SessionDir $cs -Serial 'FAKE:5555'
    Assert ($c0.Mode -eq 'Live' -and $c0.AdbPath -eq $fakeCmd -and (Select-String -Path (Join-Path $cs 'logs\session.log') -Pattern 'TRANSPORTE DE TESTE' -Quiet)) 'coleta: contexto Live usa o adb FALSO (ADB308_ADB_PATH) e registra o transporte de teste'
    function Get-Rec($remote, [switch]$Verify, [int64]$Exp = 5000) {
        $l = Join-Path $pd (($remote -replace '/', '_').TrimStart('_'))
        Invoke-308Pull -Remote $remote -Local $l -ExpectedSize $Exp -ExpectedSizeSource 'ls-lR' -VerifyRemote:$Verify
    }
    $rOk = Get-Rec '/t/ok.so' -Verify
    Assert ($rOk.status -eq 'ok' -and $rOk.attempts -eq 1 -and $rOk.size -eq 5000 -and $rOk.remote_algo -eq 'sha1sum' -and ($rOk.verification -contains 'sha1sum') -and ($rOk.verification -contains 'size(ls-lR)')) 'pull ok: tamanho == ls e hash remoto sha1sum conferidos (a central não tem sha256sum)'
    $rDrop = Get-Rec '/t/drop_ok.so'
    Assert ($rDrop.status -eq 'recovered' -and $rDrop.attempts -eq 2 -and $rDrop.size -eq 5000 -and -not (Test-Path ($rDrop.local + '.part'))) 'queda no meio ([ 72%], exit 1, stderr sem padrão de queda) + reconexão + nova tentativa => recovered, arquivo completo, sem .part'
    $rLost = Get-Rec '/t/lost_ok.so' -Verify
    Assert ($rLost.status -eq 'recovered' -and $rLost.attempts -eq 2 -and ($rLost.verification -contains 'sha1sum')) 'device not found + retry com sucesso (e hash remoto) => recovered'
    $rAll = Get-Rec '/t/drop_all.so'
    Assert ($rAll.status -eq 'failed' -and $rAll.attempts -eq 3 -and $rAll.reason -like 'pull-exit-*' -and -not (Test-Path ($rAll.local + '.part')) -and -not (Test-Path $rAll.local)) 'retry esgotado => failed (3 tentativas), sem .part órfão nem arquivo final'
    $null = Restore-308Connection     # a última queda deixa o adb falso offline; as próximas asserções partem de conexão restaurada
    $rShort = Get-Rec '/t/short.so'
    Assert ($rShort.status -eq 'failed' -and $rShort.reason -eq 'size-mismatch' -and $rShort.attempts -eq 3 -and $rShort.size -eq 4900 -and $rShort.expected_size -eq 5000) 'tamanho errado (pull sai 0 mas truncado) => failed size-mismatch, sem promover o arquivo'
    $rCor = Get-Rec '/t/corrupt.so' -Verify
    Assert ($rCor.status -eq 'failed' -and $rCor.reason -eq 'hash-mismatch' -and $rCor.sha256 -eq $null -and -not (Test-Path $rCor.local)) 'hash divergente (SHA-1 remoto != local) => failed hash-mismatch'
    $rEmp = Get-Rec '/t/empty.so' -Exp -1
    Assert ($rEmp.status -eq 'failed' -and $rEmp.reason -eq 'size-zero') 'arquivo de 0 byte => failed size-zero (mesmo sem tamanho esperado)'
    $rMis = Get-Rec '/t/missing.so'
    Assert ($rMis.status -eq 'failed' -and $rMis.attempts -eq 1) 'objeto remoto inexistente: falha determinística, sem repetir'
    $rNoExp = Invoke-308Pull -Remote '/t/size_ok.so' -Local (Join-Path $pd 'noexp.so')
    Assert ($rNoExp.status -eq 'ok' -and $rNoExp.expected_size_source -eq 'adb-output' -and $rNoExp.size -eq 5000) 'sem ls: tamanho esperado vem dos bytes informados pelo adb (fonte registrada)'

    # --- guarda de caminho: excluded (com motivo), distinto de failed
    $sp = Invoke-308PullSet -Items @([pscustomobject]@{ remote = '/system/lib/hw/nome com espaco.so'; local = (Join-Path $pd 'sp.so') })
    $calls = (Get-Content ($env:FAKE_ADB_SCENARIO + '.state.json') -Raw | ConvertFrom-Json).calls
    Assert ($sp[0].status -eq 'excluded' -and $sp[0].reason -like 'guarda:*' -and -not ($calls.PSObject.Properties.Name -contains 'pull:/system/lib/hw/nome com espaco.so')) 'caminho recusado pela guarda => excluded(motivo), nenhuma chamada ao adb'

    # --- veredito da etapa (agregação por artefato)
    $names = @('/t/ok.so')
    $v = Get-308StepVerdict -Records @($rOk) -Expected $names
    Assert ($v.status -eq 'ok' -and $v.ok -eq 1) 'veredito: todos verificados => ok'
    $v = Get-308StepVerdict -Records @($rOk, $rDrop) -Expected @('/t/ok.so', '/t/drop_ok.so')
    Assert ($v.status -eq 'recovered' -and $v.recovered -eq 1 -and $v.text -match 'após nova tentativa') 'veredito: entregue após nova tentativa => recovered'
    $many = @(); foreach ($i in 1..159) { $many += [pscustomobject]@{ remote = "/x/$i"; local = $rOk.local; status = 'ok'; size = 5000; expected_size = 5000; sha256 = $rOk.sha256 } }
    $many += $rAll
    $v = Get-308StepVerdict -Records $many -Expected (@($many | ForEach-Object { $_.remote }))
    Assert ($v.status -eq 'partial' -and $v.ok -eq 159 -and $v.failed -eq 1 -and $v.text -match '159/160' -and $v.problems[0].remote -eq '/t/drop_all.so') 'REGRESSÃO 2026-11-27: 159/160 com 1 falha de transferência => partial (nunca ok), arquivo faltante identificado'
    $v = Get-308StepVerdict -Records @($rAll, $rShort) -Expected @('/t/drop_all.so', '/t/short.so')
    Assert ($v.status -eq 'failed') 'veredito: nenhum entregue => failed'
    $v = Get-308StepVerdict -Records @($rOk) -Expected @('/t/ok.so', '/t/nao_registrado.so')
    Assert ($v.status -eq 'partial' -and $v.problems[0].reason -eq 'sem-registro-no-manifesto') 'veredito: manifesto incompleto (esperado sem registro) => partial'
    $v = Get-308StepVerdict -Records @($rOk, $sp[0]) -Expected @('/t/ok.so', $sp[0].remote)
    Assert ($v.status -eq 'ok' -and $v.excluded -eq 1 -and $v.excluded_items[0].reason -like 'guarda:*' -and $v.text -match 'excluídos com motivo') 'veredito: excluded com motivo é declarado e contado, não reprova nem vira ok mudo'
    $v = Get-308StepVerdict -Records @($sp[0]) -Expected @($sp[0].remote)
    Assert ($v.status -eq 'failed') 'veredito: só exclusões (nada entregue) => failed'
    # reverificação em disco: não confia no campo status do manifesto
    $tam = [pscustomobject]@{ remote = '/t/ok.so'; local = $rOk.local; status = 'ok'; size = 5000; expected_size = 5000; sha256 = $rOk.sha256 }
    $bytes = [IO.File]::ReadAllBytes($rOk.local); [IO.File]::WriteAllBytes($rOk.local, $bytes[0..4899])
    $v = Get-308StepVerdict -Records @($tam) -Expected @('/t/ok.so')
    Assert ($v.status -eq 'failed' -and $v.problems[0].reason -like 'reverificacao: tamanho 4900*') 'reverificação: arquivo truncado depois de gravado, manifesto ainda diz ok => failed'
    [IO.File]::WriteAllBytes($rOk.local, $bytes); $bytes[7] = $bytes[7] -bxor 1; [IO.File]::WriteAllBytes($rOk.local, $bytes)
    $v = Get-308StepVerdict -Records @($tam) -Expected @('/t/ok.so')
    Assert ($v.status -eq 'failed' -and $v.problems[0].reason -like '*SHA-256*') 'reverificação: mesmo tamanho, byte alterado => failed (SHA-256)'
    Remove-Item $rOk.local -Force
    $v = Get-308StepVerdict -Records @($tam) -Expected @('/t/ok.so')
    Assert ($v.status -eq 'failed' -and $v.problems[0].reason -like '*ausente*') 'reverificação: arquivo apagado => failed'

    # --- parser de ls -lR com listagem REAL da sessão 2026-11-27 (tests/fixtures/coleta)
    $szm = ConvertFrom-308LsListing (Get-Content (Join-Path $Root 'tests\fixtures\coleta\ls_system_lib_egl.real.txt') -Raw)
    Assert ($szm['/system/lib/egl/libGLES_mali.so'] -eq 1262716 -and $szm['/system/lib/egl/aw_version'] -eq 210 -and $szm.Count -eq 3) 'ls -lR real: tamanho esperado de libGLES_mali.so = 1262716 bytes (3 arquivos)'

    # --- etapa 5 ponta a ponta (script real + transporte falso): o caso 159/160 não pode sair ok
    $eg = [ordered]@{
        '/system/lib/egl/aw_version' = @{ size = 210 }; '/system/lib/egl/egl.cfg' = @{ size = 430 }
        '/system/lib/egl/libGLES_mali.so' = @{ size = 70000 }; '/system/lib/hw/audio.primary.t3.so' = @{ size = 3000 }
        '/system/lib/hw/nome com espaco.so' = @{ size = 100 }
    }
    $null = New-FakeScenario @{ files = $eg; pull = @{ '/system/lib/egl/libGLES_mali.so' = @('drop') }; props = @{ 'ro.product.device' = 't3-k2001-nwd' } }
    $s5 = Join-Path $tmp 'sess5_fail'
    $r = Invoke-308Test '05_collect_vendor_files.ps1' @('-SessionDir', $s5, '-Serial', 'FAKE:5555')
    $vf = (Get-Content (Join-Path $s5 'vendor_files.json') -Raw -Encoding utf8 | ConvertFrom-Json).data
    Assert ($r.Code -eq 1 -and $vf.step_result.status -eq 'partial' -and $vf.step_result.failed -eq 1 -and $vf.step_result.excluded -eq 1 -and $vf.step_result.problems[0].remote -eq '/system/lib/egl/libGLES_mali.so') '05 (adb falso): queda no libGLES_mali.so => partial, exit 1; guarda e transferência classificadas à parte'
    Assert (($vf.pulled | Where-Object remote -eq '/system/lib/egl/libGLES_mali.so').status -eq 'failed' -and ($vf.pulled | Where-Object remote -eq '/system/lib/egl/libGLES_mali.so').attempts -eq 3 -and ($vf.pulled | Where-Object remote -eq '/system/lib/egl/libGLES_mali.so').expected_size -eq 70000 -and -not (Get-ChildItem $s5 -Recurse -Filter '*.part')) '05: arquivo faltante = failed (3 tentativas, esperado 70000 pelo ls -lR), sem .part órfão'
    Assert (($vf.pulled | Where-Object { $_.remote -like '*nome com espaco*' }).status -eq 'excluded' -and $r.Out -match 'Copiados verificados: 4 / 6') '05: recusado pela guarda = excluded(motivo); contagem honesta 4/6 (3 ok + 1 recuperado; 1 falho; 1 excluído)'
    $null = New-FakeScenario @{ files = $eg; pull = @{ '/system/lib/egl/libGLES_mali.so' = @('drop', 'ok') } }
    $s5b = Join-Path $tmp 'sess5_rec'
    $r = Invoke-308Test '05_collect_vendor_files.ps1' @('-SessionDir', $s5b, '-Serial', 'FAKE:5555')
    $vf = (Get-Content (Join-Path $s5b 'vendor_files.json') -Raw -Encoding utf8 | ConvertFrom-Json).data
    Assert ($r.Code -eq 0 -and $vf.step_result.status -eq 'recovered' -and $vf.step_result.recovered -eq 1) '05 (adb falso): queda + recuperação completa e verificada => recovered, exit 0'
    # orquestrador: a etapa 5 parcial aparece no run_summary e o run sai com 1
    $null = New-FakeScenario @{ files = $eg; pull = @{ '/system/lib/egl/libGLES_mali.so' = @('drop') }; props = @{ 'ro.product.device' = 't3-k2001-nwd' } }
    $sr = Join-Path $tmp 'sess_run5'
    $r = Invoke-308Test 'run_diagnostics.ps1' @('-SessionDir', $sr, '-Serial', 'FAKE:5555', '-SkipTo', '5')
    $rs = (Get-Content (Join-Path $sr 'run_summary.json') -Raw -Encoding utf8 | ConvertFrom-Json).data
    Assert ($r.Code -eq 1 -and $rs.'5'.status -eq 'partial' -and $rs.'5'.artifacts.failed -eq 1 -and $rs.'5'.error -match 'artefatos') 'run_diagnostics: etapa 5 com 1 falha de transferência => partial no run_summary e exit 1 (antes: ok)'
    Remove-Item Env:\FAKE_ADB_SCENARIO, Env:\ADB308_ADB_PATH -ErrorAction SilentlyContinue
} else { Write-Host '  SKIP python/fake_adb ausente' }

Write-Host 'Política de backup: lotes, escopo, proveniência, SHA-1 de origem + SHA-256 local (opt-in), leitura dupla'
$man0 = $man    # manifesto do backup completo (padrão), lido antes de ser adulterado
Assert ($man0.items['boot'].hash_policy -eq 'default' -and $man0.hash_policy -eq 'default' -and $man0.items['boot'].provenance.read_command -like 'dd if=*' -and $man0.items['boot'].provenance.transport -eq 'simulated' -and $man0.items['boot'].provenance.tool -like '*07_backup_partitions*') '07 padrão: política default preservada; proveniência (comando, transporte, ferramenta) registrada'
Assert ($man0.items['boot'].read_status -eq 'read-ok' -and $man0.items['boot'].verification -eq 'simulated' -and $man0.items['boot'].origin.simulated -eq $true -and $null -eq $man0.items['boot'].origin.hash) '07: leitura/verificação por partição; origem SIMULADA nunca finge hash real'
$pr = $man0.partition_records
Assert ($pr.Where({ $_.name -eq 'UDISK' })[0].in_batch -eq $false -and ($pr.Where({ $_.name -eq 'UDISK' })[0].exclusion_reason -like 'dados pessoais*') -and $pr.Where({ $_.name -eq 'boot' })[0].in_batch -eq $true -and $pr.Count -eq 10) '07: partition_records cobre as 10 partições do mapa (inclusão no lote + motivo de exclusão)'
Assert ($man0.recovery_status.status -eq 'não verificado' -and $man0.scope.declared -like 'todas*' -and $man0.scope.required.Count -eq 6) '07: escopo declarado e recuperação em campos separados (recovery_status = não verificado)'
Assert ($man0.unassigned -contains 'boot-resource' -and $man0.batches.assigned['system'] -eq 'system' -and $man0.batches.assigned['boot'] -eq 'small-critical') '07: lotes atribuídos pelo mapa; partição sem lote listada em unassigned'

$bpol = Join-Path $tmp 'bk_policy'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-Batch', 'small-critical', '-HashPolicy', 'sha1-origin+sha256', '-DoubleRead', '-OutDir', $bpol)
$mp = Get-Content (Join-Path $bpol 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
$sc4 = @($mp.items.Keys | Sort-Object)
Assert ($r.Code -eq 0 -and ($sc4 -join ',') -eq 'boot,env,misc,recovery' -and $mp.scope.declared -eq 'lote:small-critical' -and $mp.hash_policy -eq 'sha1-origin+sha256' -and $mp.double_read) '07 -Batch small-critical: só as partições do lote presentes no mapa; escopo e política registrados'
Assert ($mp.batches.missing_in_map -contains 'small-critical:nwdconfig' -and $mp.batches.missing_in_map -contains 'small-critical:Reserve0') '07: nomes do lote ausentes do mapa são reportados, não presumidos'
Assert ($mp.items['boot'].local_sha1 -eq (Get-FileHash (Join-Path $bpol 'boot.img') -Algorithm SHA1).Hash.ToLower() -and $mp.items['boot'].double_read.done -and $mp.items['boot'].double_read.match -and $mp.items['boot'].double_read.sha256_second -eq $mp.items['boot'].sha256) '07 política: SHA-1 local + SHA-256 de armazenamento; leitura dupla com hashes locais iguais'
Assert (-not (Test-Path (Join-Path $bpol '*.reread.part')) -and -not (Test-Path (Join-Path $bpol '*.part'))) '07: segunda leitura não deixa arquivo'
Assert ($mp.partition_records.Where({ $_.name -eq 'system' })[0].exclusion_reason -like 'fora do escopo declarado*' -and $mp.partition_records.Where({ $_.name -eq 'system' })[0].in_batch -eq $false) '07: partição fora do lote declarado registra motivo'
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bpol, '-Quiet')
$vp = Get-Content (Join-Path $bpol 'verify.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 2 -and $vp.scope_coverage.text -eq '4/4' -and $vp.coverage.text -eq '4/6' -and $vp.recovery_status.status -eq 'não verificado') '08: cobertura do escopo declarado (4/4) separada da cobertura do mapa (4/6); recuperação em campo próprio'
$bpt = Join-Path $tmp 'bk_policy_tamper'; Copy-Item $bpol $bpt -Recurse
Edit-Manifest $bpt { param($mm) $mm.items['env'].local_sha1 = ('0' * 40) }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bpt, '-Quiet', '-AcceptHashPolicy')
Assert ($r.Code -eq 1) '08: SHA-1 registrado != SHA-1 recalculado => PROBLEMAS, mesmo com -AcceptHashPolicy'
Remove-Item $bpt -Recurse -Force; Copy-Item $bpol $bpt -Recurse
Edit-Manifest $bpt { param($mm) $mm.items['boot'].double_read.match = $false }
$r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $bpt, '-Quiet', '-AcceptHashPolicy')
Assert ($r.Code -eq 1) '08: leitura dupla divergente => PROBLEMAS'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-Batch', 'small-critical', '-Partitions', 'boot', '-OutDir', (Join-Path $tmp 'bk_bp'))
Assert ($r.Code -ne 0 -and $r.Out -match 'mutuamente exclusivos') '07: -Batch e -Partitions juntos são recusados'
$r = Invoke-308Test '07_backup_partitions.ps1' @('-Simulate', '-SessionDir', $sess, '-Authorize', '-MapHash', $H, '-Batch', 'inexistente', '-OutDir', (Join-Path $tmp 'bk_bu'))
Assert ($r.Code -ne 0 -and $r.Out -match 'desconhecido') '07: lote desconhecido é recusado'

# run_diagnostics: -HashPolicy NÃO aceita a política sozinho; o opt-in é separado e a base do veredito vai para o run_summary
foreach ($acc in @($false, $true)) {
    $sessP = Join-Path $tmp ('tst_pol_' + [guid]::NewGuid().ToString('N').Substring(0, 8)); Copy-Item $sess $sessP -Recurse
    $ra = @('-Simulate', '-SessionDir', $sessP, '-SkipTo', '7', '-Ip', '10.218.76.34', '-Backup', '-Authorize', '-MapHash', $H, '-HashPolicy', 'sha1-origin+sha256')
    if ($acc) { $ra += '-AcceptHashPolicy' }
    $r = Invoke-308Test 'run_diagnostics.ps1' $ra
    Remove-Item (Join-Path $Root ('backups\' + (Split-Path $sessP -Leaf))) -Recurse -Force -ErrorAction SilentlyContinue
    $rs8 = (Get-Content (Join-Path $sessP 'run_summary.json') -Raw -Encoding utf8 | ConvertFrom-Json).data.'8'
    $wantBasis = if ($acc) { 'opt-in:sha1-origin+sha256' } else { 'default' }
    Assert ($r.Code -eq 0 -and $rs8.status -eq 'ok' -and $rs8.artifacts.status_basis -eq $wantBasis -and $rs8.artifacts.recovery_status -eq 'não verificado') "run_diagnostics -HashPolicy$(if ($acc) { ' -AcceptHashPolicy' }): etapa 8 registra status_basis='$wantBasis' e recuperação 'não verificado'"
}

if ($py -and (Test-Path $fakeCmd)) {
    Write-Host 'Backup 07 contra o transporte FALSO (Live sem central): sha1sum de origem, leitura dupla, queda na leitura'
    $env:ADB308_ADB_PATH = $fakeCmd
    $procText = "major minor  #blocks  name`n 179 0 31000 mmcblk0`n 179 5 64 mmcblk0p5`n 179 6 64 mmcblk0p6`n 179 8 4096 mmcblk0boot0"
    $lmap = [ordered]@{ simulated = $false; mode = 'Live'; generated = (Get-Date).ToString('s'); data = [ordered]@{
        by_name_dir = '/dev/block/by-name'; map_hash = 'feedbeef00000001'; validated = $true; warnings = @(); storage_type = 'emmc'
        proc_partitions_hash = (Get-308TextHash $procText)
        partitions = @(
            [ordered]@{ name = 'boot'; device = '/dev/block/mmcblk0p6'; dev = 'mmcblk0p6'; path = '/dev/block/by-name/boot'; size_bytes = 65536; mount = $null; fs = $null; personal_data = $false; personal_reason = $null },
            [ordered]@{ name = 'env'; device = '/dev/block/mmcblk0p5'; dev = 'mmcblk0p5'; path = '/dev/block/by-name/env'; size_bytes = 65536; mount = $null; fs = $null; personal_data = $false; personal_reason = $null })
        blocks = @([ordered]@{ major = 179; minor = 0; size_bytes = 31744000; dev = 'mmcblk0' }, [ordered]@{ major = 179; minor = 5; size_bytes = 65536; dev = 'mmcblk0p5' },
                   [ordered]@{ major = 179; minor = 6; size_bytes = 65536; dev = 'mmcblk0p6' }, [ordered]@{ major = 179; minor = 8; size_bytes = 4194304; dev = 'mmcblk0boot0' })
        whole_disks = @([ordered]@{ major = 179; minor = 0; size_bytes = 31744000; dev = 'mmcblk0' }) } }
    function New-LiveSess([string]$name, [hashtable]$scn) {
        $d = Join-Path $tmp $name; New-Item -ItemType Directory -Force $d | Out-Null
        $lmap | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $d 'partition_map.json') -Encoding utf8
        $base = @{ props = @{ 'ro.product.device' = 't3-k2001-nwd' }; proc_partitions = $procText
                   partitions = @{ '/dev/block/by-name/boot' = @{ size = 65536; reads = @('ok') }; '/dev/block/by-name/env' = @{ size = 65536 } } }
        foreach ($k in $scn.Keys) { $base[$k] = $scn[$k] }
        $null = New-FakeScenario $base
        return $d
    }
    $lh = 'feedbeef00000001'
    $run07 = { param($sd, $od, [string[]]$more) Invoke-308Test '07_backup_partitions.ps1' (@('-SessionDir', $sd, '-Serial', 'FAKE:5555', '-Authorize', '-MapHash', $lh, '-OutDir', $od) + $more) }
    $ld = Join-Path $tmp 'live_default'; $sd = New-LiveSess 'live_s1' @{}
    $r = & $run07 $sd $ld @()
    $ml = Get-Content (Join-Path $ld 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
    Assert ($r.Code -eq 0 -and $r.Out -match 'voo ok' -and $ml.items['boot'].status -eq 'ok' -and $ml.items['boot'].remote_algo -eq 'sha1sum' -and $ml.items['boot'].hash_policy -eq 'default' -and $ml.simulated -eq $false) '07 Live (adb falso), política padrão: sha256sum ausente => hash de origem sha1sum, status ok'
    Assert (@($ml.regions_outside_by_name).Count -eq 1 -and $ml.regions_outside_by_name[0].dev -eq 'mmcblk0boot0' -and $ml.regions_outside_by_name[0].included -eq $false -and $ml.regions_outside_by_name[0].boot_like -and -not (Test-Path (Join-Path $ld 'mmcblk0boot0.img'))) '07: região mmcblk0boot0 (fora do by-name) só REGISTRADA, nunca lida'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $ld, '-Quiet')
    Assert ($r.Code -eq 2) '08: padrão com sha1sum de origem => PARCIAL (regra D1 preservada)'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $ld, '-Quiet', '-AcceptHashPolicy')
    Assert ($r.Code -eq 2 -and (Get-Content (Join-Path $ld 'verify.json') -Raw | ConvertFrom-Json).status_basis -eq 'default') '08: -AcceptHashPolicy não promove itens gravados na política padrão'

    $lp = Join-Path $tmp 'live_pol'; $sd = New-LiveSess 'live_s2' @{ partitions = @{ '/dev/block/by-name/boot' = @{ size = 65536; reads = @('ok', 'ok') }; '/dev/block/by-name/env' = @{ size = 65536; reads = @('ok', 'ok') } } }
    $r = & $run07 $sd $lp @('-HashPolicy', 'sha1-origin+sha256', '-DoubleRead', '-Batch', 'small-critical')
    $mq = Get-Content (Join-Path $lp 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
    $bt = $mq.items['boot']
    Assert ($r.Code -eq 0 -and $bt.status -eq 'ok' -and $bt.origin.algo -eq 'sha1sum' -and $bt.origin.command -eq 'sha1sum /dev/block/by-name/boot' -and $bt.origin.simulated -eq $false -and $bt.origin.hash -eq $bt.local_sha1 -and $bt.verification -eq 'match') '07 política (adb falso): SHA-1 coletado na origem == SHA-1 local; comando de origem registrado'
    Assert ($bt.double_read.done -and $bt.double_read.match -and $bt.size -eq 65536 -and $bt.provenance.transport -eq 'adb exec-out' -and $bt.provenance.read_finished) '07 política: leitura dupla confere; tamanho em bytes e proveniência (horário, transporte)'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $lp, '-Quiet')
    Assert ($r.Code -eq 2) '08 sem opt-in: política sha1-origin+sha256 => PARCIAL'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $lp, '-Quiet', '-AcceptHashPolicy')
    $vq = Get-Content (Join-Path $lp 'verify.json') -Raw | ConvertFrom-Json
    Assert ($r.Code -eq 0 -and $vq.status -eq 'INTEGRO' -and $vq.status_basis -eq 'opt-in:sha1-origin+sha256' -and $vq.policy.origin_sha1_match -eq '2/2' -and $vq.recovery_status.status -eq 'não verificado' -and $vq.scope_coverage.text -eq '2/2') '08 -AcceptHashPolicy: ÍNTEGRO com base opt-in registrada; recuperação continua não verificada'

    $lx = Join-Path $tmp 'live_badhash'; $sd = New-LiveSess 'live_s3' @{ sha1_override = @{ '/dev/block/by-name/boot' = ('1' * 40) } }
    $r = & $run07 $sd $lx @('-HashPolicy', 'sha1-origin+sha256')
    $mx = Get-Content (Join-Path $lx 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
    Assert ($mx.items['boot'].status -eq 'hash-mismatch' -and $mx.items['boot'].verification -eq 'mismatch' -and -not (Test-Path (Join-Path $lx 'boot.img')) -and $mx.items['env'].status -eq 'ok') '07 política: SHA-1 de origem divergente => hash-mismatch, imagem não promovida'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $lx, '-Quiet', '-AcceptHashPolicy')
    Assert ($r.Code -eq 1) '08: hash de origem divergente => PROBLEMAS mesmo com opt-in'

    $lu = Join-Path $tmp 'live_unstable'; $sd = New-LiveSess 'live_s4' @{ partitions = @{ '/dev/block/by-name/boot' = @{ size = 65536; reads = @('ok', 'flip') }; '/dev/block/by-name/env' = @{ size = 65536; reads = @('ok', 'ok') } } }
    $r = & $run07 $sd $lu @('-HashPolicy', 'sha1-origin+sha256', '-DoubleRead', '-Batch', 'small-critical')
    $mu = Get-Content (Join-Path $lu 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
    Assert ($mu.items['boot'].status -eq 'read-unstable' -and $mu.items['boot'].double_read.done -and -not $mu.items['boot'].double_read.match -and -not (Test-Path (Join-Path $lu 'boot.img')) -and $mu.items['env'].double_read.match) '07 -DoubleRead: leituras divergentes => read-unstable, imagem não promovida'
    $r = Invoke-308Test '08_verify_backups.ps1' @('-BackupDir', $lu, '-Quiet', '-AcceptHashPolicy')
    Assert ($r.Code -eq 1) '08: leitura instável => PROBLEMAS'

    $lr = Join-Path $tmp 'live_drop'; $sd = New-LiveSess 'live_s5' @{ partitions = @{ '/dev/block/by-name/boot' = @{ size = 65536; reads = @('drop', 'ok') }; '/dev/block/by-name/env' = @{ size = 65536 } } }
    $r = & $run07 $sd $lr @('-HashPolicy', 'sha1-origin+sha256')
    $mr = Get-Content (Join-Path $lr 'manifest.json') -Raw | ConvertFrom-Json -AsHashtable
    Assert ($r.Code -eq 0 -and $mr.items['boot'].attempts -eq 2 -and $mr.items['boot'].status -eq 'ok' -and $mr.items['boot'].size -eq 65536 -and -not (Test-Path (Join-Path $lr '*.part'))) '07: queda no meio da leitura da partição + reconexão + releitura => ok verificado (attempts=2), sem .part'
    Remove-Item Env:\FAKE_ADB_SCENARIO, Env:\ADB308_ADB_PATH -ErrorAction SilentlyContinue
}

Write-Host "`n11_read_boot_regions (só leitura, ADR-011)"
$r = Invoke-308Test '11_read_boot_regions.ps1' @('-Simulate')
Assert ($r.Code -ne 0 -and $r.Out -match 'requer -Authorize') '11: sem -Authorize => recusa'
$br = Join-Path $tmp 'boot_regions'
$r = Invoke-308Test '11_read_boot_regions.ps1' @('-DryRun', '-Authorize', '-OutRoot', $br)
$bm = Get-ChildItem $br -Directory | Select-Object -First 1
$bj = Get-Content (Join-Path $bm.FullName 'manifest.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 0 -and $bj.read_only -and @($bj.items | Where-Object { $_.status -eq 'dry-run' }).Count -eq 5) '11 -DryRun: 5 itens dry-run, read_only'
$r = Invoke-308Test '11_read_boot_regions.ps1' @('-Simulate', '-Authorize', '-HeadMiB', '1', '-OutRoot', $br)
Assert ($r.Code -eq 0 -and $r.Out -match 'SIMULA') '11 -Simulate: roda e se declara simulado'

Write-Host "`n12_collect_hw_a10 (só leitura, ADR-011)"
$hs = Join-Path $tmp 'hw12_dry'
$r = Invoke-308Test '12_collect_hw_a10.ps1' @('-DryRun', '-SessionDir', $hs)
$hj = Get-Content (Join-Path $hs 'hw_a10\manifest.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 0 -and $hj.read_only -and @($hj.items).Count -ge 20 -and -not @($hj.items | Where-Object { $_.status -ne 'dry-run' }).Count) '12 -DryRun: todos os itens dry-run, read_only'
Assert (-not ($r.Out -match 'BLOQUEADO|bloqueado pela prote')) '12 -DryRun: a guarda aceita todos os comandos'
$src12 = Get-Content (Join-Path $PSScriptRoot '..\scripts\12_collect_hw_a10.ps1') -Raw
$cmds12 = [regex]::Matches($src12, "^\s*'[a-z0-9_]+'\s*=\s*'([^']+)'", 'Multiline') | ForEach-Object { $_.Groups[1].Value }
Assert ($cmds12.Count -ge 20 -and -not ($cmds12 | Where-Object { $_ -notmatch '^(cat|ls|readlink) ' })) '12: só cat/ls/readlink'
Assert (-not ($cmds12 | Where-Object { -not (Test-308SafeCommand "$_ 2>&1").Safe })) '12: todos os comandos passam por Test-308SafeCommand'
$hs2 = Join-Path $tmp 'hw12_sim'
$r = Invoke-308Test '12_collect_hw_a10.ps1' @('-Simulate', '-SessionDir', $hs2)
$hj2 = Get-Content (Join-Path $hs2 'hw_a10\manifest.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 0 -and $hj2.simulated -and -not @($hj2.items | Where-Object { $_.status -ne 'simulated' }).Count) '12 -Simulate: tudo marcado simulated'

Write-Host "`n13_lotes_enxutos (só plano)"
$r = Invoke-308Test '13_lotes_enxutos.ps1' @()
Assert ($r.Code -ne 0) '13 sem -Simulate/-DryRun: recusado'
$l13 = Join-Path $tmp 'lotes13'
$r = Invoke-308Test '13_lotes_enxutos.ps1' @('-DryRun', '-OutDir', $l13)
$j13 = Get-Content (Join-Path $l13 'plano_lotes.json') -Raw | ConvertFrom-Json
Assert ($r.Code -eq 0 -and $j13.simulated -and -not $j13.executado -and @($j13.lotes).Count -eq 4) '13 -DryRun: plano de 4 lotes, nada executado'
Assert (-not @($j13.lotes | Where-Object { @($_.desativar).Count -ne @($_.reverter).Count }).Count) '13: todo alvo tem reversão'
$src13 = Get-Content (Join-Path $PSScriptRoot '..\scripts\13_lotes_enxutos.ps1') -Raw
Assert ($src13 -notmatch 'Invoke-308|adb(\.exe)?\s|Start-Process') '13: não chama adb'
$r = Invoke-308Test '13_lotes_enxutos.ps1' @('-DryRun', '-Lote', '9')
Assert ($r.Code -ne 0) '13: lote inexistente recusado'

Write-Host "`n14_deploy_apk (install dedicado e auditavel; guarda inalterada; checker/adb FALSOS, nenhuma conexao real)"
Assert (-not (Test-308SafeCommand 'pm install -r /sdcard/x.apk').Safe) '14: a guarda continua recusando pm install'
$src14 = Get-Content (Join-Path $Root 'scripts\14_deploy_apk.ps1') -Raw
Assert ($src14 -notmatch "'-t'|'-g'|uninstall|pm clear|pm install|shell pm") '14: codigo sem -t/-g/uninstall/pm clear/pm install'
$fakeChecker = Join-Path $Root 'tests\fixtures\deploy\fake_checker.py'
$fakeDeploy = Join-Path $Root 'tests\fixtures\deploy\fake_adb_deploy.cmd'
if ($py -and (Test-Path $fakeChecker) -and (Test-Path $fakeDeploy)) {
    $dep = Join-Path $tmp 'deploy'; New-Item -ItemType Directory -Path $dep | Out-Null
    $SER = '192.0.2.1:5555'; $EV = 'br.os308.shell.eval'; $LA = 'br.os308.shell'
    function New-DummyApk([string]$Name, [string]$Pkg, [int]$Vc) {
        $p = Join-Path $dep $Name
        [IO.File]::WriteAllBytes($p, [Text.Encoding]::ASCII.GetBytes("dummy-apk-$Name"))
        @{ package = $Pkg; versionCode = $Vc } | ConvertTo-Json | Set-Content ($p + '.meta.json') -Encoding utf8
        return $p
    }
    function Invoke-Dep([string]$Tag, [string[]]$A) {
        $d = Join-Path $dep ("s_$Tag")
        $r = Invoke-308Test '14_deploy_apk.ps1' ($A + @('-SessionDir', $d))
        $rec = $null; $jf = Join-Path $d 'deploy.jsonl'
        if (Test-Path $jf) { $rec = @(Get-Content $jf | Where-Object { $_ }) | Select-Object -Last 1 | ConvertFrom-Json }
        [pscustomobject]@{ Code = $r.Code; Out = $r.Out; Rec = $rec; Dir = $d }
    }
    $env:DEPLOY308_CHECKER = $fakeChecker      # honrado so em Simulate/DryRun ou com ADB308_ADB_PATH

    Write-Host '  -- Simulate (checker falso; versionCode instalado simulado = 32)'
    $aUp = New-DummyApk 'up33.apk' $EV 33; $aDown = New-DummyApk 'down31.apk' $EV 31; $aSame = New-DummyApk 'same32.apk' $EV 32
    $aLa = New-DummyApk 'launcher33.apk' $LA 33; $aInc = New-DummyApk 'sim_incompatible.apk' $EV 33
    $r = Invoke-Dep 'ok' @('-Package', $EV, '-Apk', $aUp, '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'simulated_ok' -and $r.Rec.simulated -eq $true -and $r.Rec.vc_before -eq 32 -and $r.Rec.vc_apk -eq 33 -and $r.Rec.vc_after -eq 33 -and $r.Rec.post_check -eq 'simulado') '14 sim: upgrade 32->33 ok, marcado simulated e post_check=simulado'
    Assert (($r.Rec.command_args -join ' ') -eq '-s <SERIAL> install -r up33.apk' -and $r.Rec.apk.sha256 -eq (Get-FileHash $aUp -Algorithm SHA256).Hash.ToLower() -and $r.Rec.serial -eq '<SERIAL>') '14 sim: args exatos (-s <SERIAL> install -r <apk>), sha256 do arquivo, serial redigido'
    $raw = (Get-Content (Join-Path $r.Dir 'deploy.jsonl') -Raw) + (Get-Content (Join-Path $r.Dir 'logs\session.log') -Raw) + $r.Out
    Assert (-not ($raw -match '192\.0\.2\.1')) '14 sim: IP/serial nao aparecem crus em jsonl, log nem console'
    Assert ($r.Out -match 'SIMULADO') '14 sim: console se declara SIMULADO'
    $r = Invoke-Dep 'pkgmis' @('-Package', $EV, '-Apk', $aLa, '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 5 -and $r.Rec.verdict -eq 'package_mismatch' -and $r.Out -match 'difere de -Package') '14 sim: package do APK != -Package recusado (package_mismatch, exit 5)'
    $r = Invoke-Dep 'emu' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'emulator-5554', '-Simulate')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'serial_emulator_without_lab') '14 sim: serial emulator-* sem -Lab recusado'
    $r = Invoke-Dep 'labbad' @('-Package', $EV, '-Apk', $aUp, '-Serial', $SER, '-Lab', '-Simulate')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'lab_serial_refused') '14 sim: -Lab com serial nao-emulator recusado'
    $r = Invoke-Dep 'labok' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'emulator-5554', '-Lab', '-Simulate')
    Assert ($r.Code -eq 0 -and $r.Rec.lab -eq $true -and $r.Rec.verdict -eq 'simulated_ok') '14 sim: -Lab com emulator-<n> aceito (modelo nao verificado)'
    $r = Invoke-Dep 'down' @('-Package', $EV, '-Apk', $aDown, '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 6 -and $r.Rec.verdict -eq 'version_not_greater' -and $null -eq $r.Rec.install_rc) '14 sim: downgrade (31<32) sem -Rollback recusado, install nao executado'
    $r = Invoke-Dep 'same' @('-Package', $EV, '-Apk', $aSame, '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 6 -and $r.Rec.verdict -eq 'version_not_greater') '14 sim: mesmo versionCode recusado'
    $r = Invoke-Dep 'rbup' @('-Package', $EV, '-Apk', $aUp, '-Serial', $SER, '-Rollback', '-Simulate')
    Assert ($r.Code -eq 6 -and $r.Rec.verdict -eq 'rollback_not_lower' -and $null -eq $r.Rec.install_rc) '14 sim: upgrade (33>32) com -Rollback recusado'
    $r = Invoke-Dep 'rbok' @('-Package', $EV, '-Apk', $aDown, '-Serial', $SER, '-Rollback', '-Simulate')
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'simulated_ok' -and ($r.Rec.command_args -join ' ') -eq '-s <SERIAL> install -r -d down31.apk' -and $r.Rec.checker.installed_vc_arg -eq 0) '14 sim: rollback 31<32 ok com install -r -d; checker chamado com --installed-vc 0'
    $r = Invoke-Dep 'rbfresh' @('-Package', $EV, '-Apk', $aDown, '-Serial', $SER, '-Rollback', '-AllowFresh', '-Simulate')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'rollback_allowfresh_refused') '14 sim: -Rollback com -AllowFresh recusado'
    $r = Invoke-Dep 'inc' @('-Package', $EV, '-Apk', $aInc, '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 7 -and $r.Rec.verdict -eq 'install_failed' -and $r.Rec.failure_code -eq 'INSTALL_FAILED_UPDATE_INCOMPATIBLE' -and $null -eq $r.Rec.vc_after) '14 sim: INSTALL_FAILED_UPDATE_INCOMPATIBLE aborta (exit 7), sem pos-check'
    $r = Invoke-Dep 'noapk' @('-Package', $EV, '-Apk', (Join-Path $dep 'nao_existe.apk'), '-Serial', $SER, '-Simulate')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'apk_missing') '14 sim: APK inexistente recusado'
    $r = Invoke-Dep 'badsig' @('-Package', $EV, '-Apk', $aUp, '-Serial', $SER, '-Signer', 'abc', '-Simulate')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'signer_invalid') '14 sim: -Signer que nao e SHA-256 recusado'
    $r = Invoke-Dep 'dry' @('-Package', $EV, '-Apk', $aUp, '-Serial', $SER, '-DryRun')
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'dryrun_ok' -and $r.Rec.mode -eq 'DryRun' -and $r.Out -match 'adb -s <SERIAL> install -r up33\.apk' -and $null -eq $r.Rec.install_rc -and -not ($r.Out -match '192\.0\.2\.1')) '14 -DryRun: imprime o comando, nao executa install, IP redigido'
    $allRecs = @(Get-ChildItem $dep -Directory | ForEach-Object { Join-Path $_.FullName 'deploy.jsonl' } | Where-Object { Test-Path $_ } | ForEach-Object { Get-Content $_ | Where-Object { $_ } | ForEach-Object { $_ | ConvertFrom-Json } })
    $withArgs = @($allRecs | Where-Object { $_.command_args })
    Assert ($withArgs.Count -ge 5 -and -not @($withArgs | Where-Object { $_.command_args -contains '-t' -or $_.command_args -contains '-g' -or $_.command_args -contains 'uninstall' }).Count) '14: nenhum args contem -t/-g/uninstall'
    Assert (-not @($withArgs | Where-Object { ($_.command_args -contains '-d') -and -not $_.rollback }).Count -and @($withArgs | Where-Object { ($_.command_args -contains '-d') -and $_.rollback }).Count -ge 1) '14: -d so aparece em registros de rollback'

    Write-Host '  -- Live com transporte FALSO (fake_adb_deploy.cmd; nenhuma conexao real)'
    $env:ADB308_ADB_PATH = $fakeDeploy
    function New-DeployScenario($obj) {
        $f = Join-Path $tmp ('dscn_' + [guid]::NewGuid().ToString('N').Substring(0, 6) + '.json')
        $obj | ConvertTo-Json -Depth 8 | Set-Content $f -Encoding utf8
        $env:FAKE_DEPLOY_SCENARIO = $f
        return $f
    }
    function Get-FakeCalls([string]$Sc) {
        $cf = $Sc + '.calls.jsonl'
        if (-not (Test-Path $cf)) { return @() }
        @(Get-Content $cf | Where-Object { $_ } | ForEach-Object { , [object[]]($_ | ConvertFrom-Json) })
    }
    $props = @{ 'ro.product.device' = 't3-k2001-nwd' }
    $sc = New-DeployScenario @{ props = $props; packages = @{ $EV = 32 }; install = @{ mode = 'success'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_ok' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555')
    $calls = Get-FakeCalls $sc; $inst = @($calls | Where-Object { $_ -contains 'install' })
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'installed' -and $r.Rec.simulated -eq $false -and $r.Rec.vc_before -eq 32 -and $r.Rec.vc_after -eq 33 -and $r.Rec.post_check -eq 'ok') '14 live(fake): upgrade 32->33, pos-check relido ok'
    Assert ($inst.Count -eq 1 -and $inst[0].Count -eq 5 -and $inst[0][0] -eq '-s' -and $inst[0][1] -eq 'FAKE:5555' -and $inst[0][2] -eq 'install' -and $inst[0][3] -eq '-r' -and (Split-Path -Leaf $inst[0][4]) -eq 'up33.apk') '14 live(fake): o adb recebeu exatamente -s FAKE:5555 install -r <apk>'
    Assert (-not @($calls | Where-Object { ($_ -contains 'uninstall') -or ($_ -contains '-t') -or ($_ -contains '-g') -or ($_ -contains 'clear') }).Count) '14 live(fake): nenhum uninstall/-t/-g/clear chegou ao adb'
    Assert (-not (Select-String -Path (Join-Path $r.Dir 'logs\session.log') -Pattern 'FAKE:5555' -Quiet)) '14 live(fake): serial nao aparece cru no log'
    $sc = New-DeployScenario @{ props = $props; packages = @{ $EV = 32 }; install = @{ mode = 'fail'; package = $EV; new_vc = 33; code = 'INSTALL_FAILED_UPDATE_INCOMPATIBLE' } }
    $r = Invoke-Dep 'l_fail' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555')
    $calls = Get-FakeCalls $sc
    Assert ($r.Code -eq 7 -and $r.Rec.verdict -eq 'install_failed' -and $r.Rec.failure_code -eq 'INSTALL_FAILED_UPDATE_INCOMPATIBLE' -and $r.Rec.install_rc -eq 1) '14 live(fake): INSTALL_FAILED_* => exit 7'
    Assert (@($calls | Where-Object { $_ -contains 'install' }).Count -eq 1 -and ($calls[-1] -contains 'install')) '14 live(fake): uma unica tentativa, sem retry e nenhuma chamada adb depois do install'
    $sc = New-DeployScenario @{ props = $props; packages = @{ $EV = 32 }; install = @{ mode = 'success_novc'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_novc' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555')
    Assert ($r.Code -eq 8 -and $r.Rec.verdict -eq 'post_check_failed' -and $r.Rec.vc_after -eq 32 -and $r.Rec.post_check -eq 'falhou') '14 live(fake): Success mas versionCode nao mudou => pos-check falha (exit 8)'
    $sc = New-DeployScenario @{ props = @{ 'ro.product.device' = 'generic' }; packages = @{ $EV = 32 }; install = @{ mode = 'success'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_model' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555')
    Assert ($r.Code -eq 3 -and $r.Rec.verdict -eq 'model_mismatch' -and -not @(Get-FakeCalls $sc | Where-Object { $_ -contains 'install' }).Count) '14 live(fake): modelo diferente de t3-k2001-nwd recusado, sem install'
    $sc = New-DeployScenario @{ props = $props; packages = @{}; install = @{ mode = 'success'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_absent' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555')
    Assert ($r.Code -eq 4 -and $r.Rec.verdict -eq 'package_absent' -and -not @(Get-FakeCalls $sc | Where-Object { $_ -contains 'install' }).Count) '14 live(fake): pacote ausente sem -AllowFresh recusado, sem install'
    $sc = New-DeployScenario @{ props = $props; packages = @{}; install = @{ mode = 'success'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_fresh' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'FAKE:5555', '-AllowFresh')
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'installed' -and $null -eq $r.Rec.vc_before -and $r.Rec.vc_after -eq 33) '14 live(fake): pacote ausente com -AllowFresh instala'
    $sc = New-DeployScenario @{ props = @{ 'ro.product.device' = 'generic' }; packages = @{ $EV = 32 }; install = @{ mode = 'success'; package = $EV; new_vc = 33 } }
    $r = Invoke-Dep 'l_emu' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'emulator-5554')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'serial_emulator_without_lab' -and @(Get-FakeCalls $sc).Count -eq 0) '14 live(fake): emulator-* sem -Lab recusado antes de qualquer chamada adb'
    $r = Invoke-Dep 'l_lab' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'emulator-5554', '-Lab')
    Assert ($r.Code -eq 0 -and $r.Rec.verdict -eq 'installed' -and $r.Rec.lab -eq $true) '14 live(fake): -Lab com emulator-<n> pula a checagem de modelo'
    $r = Invoke-Dep 'l_noser' @('-Package', $EV, '-Apk', $aUp)
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'serial_required') '14 live: sem -Serial recusado'
    Remove-Item Env:\FAKE_DEPLOY_SCENARIO, Env:\ADB308_ADB_PATH -ErrorAction SilentlyContinue

    Write-Host '  -- Live sem transporte falso: recusa local por serial, antes de qualquer adb (o gancho do checker nao e testavel sem tocar no adb real)'
    $r = Invoke-Dep 'l_hook' @('-Package', $EV, '-Apk', $aUp, '-Serial', 'emulator-5554')
    Assert ($r.Code -eq 2 -and $r.Rec.verdict -eq 'serial_emulator_without_lab') '14 live: recusa local sem tocar no adb'

    Write-Host '  -- APKs reais (backups/ fora do Git; pulam se ausentes) com o checker REAL'
    Remove-Item Env:\DEPLOY308_CHECKER -ErrorAction SilentlyContinue
    $rEval = Join-Path $Root 'backups\apk\33_eval_bd1b8c05b9da.apk'; $rLau = Join-Path $Root 'backups\apk\33_launcher_1ab4e749d71c.apk'; $rOld = Join-Path $Root 'backups\apk\27_launcher_50171e1f71b2.apk'
    if ((Test-Path $rEval) -and (Test-Path $rLau) -and (Test-Path $rOld)) {
        $probe = & python (Join-Path $Root 'tools\apk_candidate_check.py') $rEval --signer 7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681 --installed-vc 0 2>$null
        if ($LASTEXITCODE -eq 0) {
            $r = Invoke-Dep 'real_ok' @('-Package', $EV, '-Apk', $rEval, '-Serial', $SER, '-Simulate')
            Assert ($r.Code -eq 0 -and $r.Rec.vc_apk -eq 33 -and $r.Rec.apk.sha256 -eq 'bd1b8c05b9dac44bc316df0ace0ffa10c71d302781c2f7fb5433cae41fc100ff') '14 real: 33_eval aprovado pelo checker real (simulado), vc=33, sha256 confere'
            $r = Invoke-Dep 'real_mis' @('-Package', $EV, '-Apk', $rLau, '-Serial', $SER, '-Simulate')
            Assert ($r.Code -eq 5 -and $r.Rec.verdict -eq 'package_mismatch') '14 real: 33_launcher com -Package eval recusado'
            $r = Invoke-Dep 'real_dn' @('-Package', $LA, '-Apk', $rOld, '-Serial', $SER, '-Simulate')
            Assert ($r.Code -eq 6 -and $r.Rec.verdict -eq 'version_not_greater' -and $r.Rec.vc_apk -eq 27) '14 real: 27_launcher (27<32) sem -Rollback recusado'
            $r = Invoke-Dep 'real_rb' @('-Package', $LA, '-Apk', $rOld, '-Serial', $SER, '-Rollback', '-Simulate')
            Assert ($r.Code -eq 0 -and ($r.Rec.command_args -join ' ') -eq '-s <SERIAL> install -r -d 27_launcher_50171e1f71b2.apk') '14 real: 27_launcher com -Rollback aceito (simulado) com -d'
            $r = Invoke-Dep 'real_sig' @('-Package', $EV, '-Apk', $rEval, '-Serial', $SER, '-Signer', ('0' * 64), '-Simulate')
            Assert ($r.Code -eq 5 -and $r.Rec.verdict -eq 'checker_refused') '14 real: assinante diferente do esperado recusado pelo checker real'
        } else { Write-Host '  SKIP APKs reais: aapt/apksigner do SDK indisponiveis ou checker reprovou' -ForegroundColor Yellow }
    } else { Write-Host '  SKIP APKs reais ausentes em backups/apk (fora do Git)' -ForegroundColor Yellow }
} else { Write-Host '  SKIP 14: python ou fixtures de deploy ausentes' -ForegroundColor Yellow }
Remove-Item Env:\DEPLOY308_CHECKER -ErrorAction SilentlyContinue

Remove-Item -Recurse -Force $tmp
Write-Host ("`n{0} passaram, {1} falharam" -f $script:pass, $script:fail)
if ($script:fail) { exit 1 } else { exit 0 }
