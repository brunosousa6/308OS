<#
.SYNOPSIS
  Procedimento DEDICADO e auditavel para instalar (adb install -r) um APK do 308 OS na central (ou, com -Lab, num AVD).
.DESCRIPTION
  A guarda de Adb308.psm1 (Invoke-308Shell/Invoke-308Adb) recusa install DE PROPOSITO e NAO foi alterada. Este script e o unico
  caminho de install: valida tudo localmente antes, executa UM comando exato e registra cada tentativa em <SessionDir>\deploy.jsonl.
  Nada alem de leituras da guarda (get-state, getprop ro.product.device, dumpsys package <pkg>) passa por Adb308; o install
  usa um executor proprio com a forma de argumentos validada (-s <serial> install -r [-d] <apk>), timeout e SEM nova tentativa.

  Fluxo: valida parametros/serial/-Lab -> hash do APK -> (Live/Simulate) estado=device, modelo, versionCode instalado ->
  apk_candidate_check (assinante, ABI, minSdk, pacote, marca) -> politica de versao -> install -> relê versionCode == vc do APK.
  Qualquer falha aborta com exit != 0, sem retentar e sem acao compensatoria (nada de desinstalar/limpar dados).

  Politica de versao:
    Normal   : exige vc_apk > vc_instalado; checker chamado com --installed-vc <vc_instalado> (ele mesmo recusa vc <= instalado).
               Comando: adb -s <serial> install -r <apk>
    Rollback : -Rollback exige vc_apk < vc_instalado (igual tambem e recusado); comando: adb -s <serial> install -r -d <apk>.
               O checker SO sabe validar upgrade (recusa vc <= instalado); por isso, em rollback ele e chamado com
               --installed-vc 0 (valida assinante, ABI, minSdk, pacote e marca) e o proprio script impoe vc_apk < vc_instalado.
               O campo checker.installed_vc_arg do deploy.jsonl registra o valor realmente passado.
               -Rollback com -AllowFresh e recusado; rollback exige pacote ja instalado.
  Pacote ausente: so instala com -AllowFresh (checker com --installed-vc 0).
  Modelo: sem -Lab, ro.product.device deve ser t3-k2001-nwd (falha dura; o 01_connect so avisa). Com -Lab o modelo NAO e
          verificado (AVD nunca e a central), WARN registrado. -Lab aceita SOMENTE serial emulator-<n>; sem -Lab, emulator-* e recusado.
  DryRun : checagens locais (parametros, serial, APK, hash, checker com --installed-vc 0); NAO le a central e NAO executa o install;
           imprime o comando que rodaria. Politica de versao NAO verificada (vc instalado desconhecido).
  Simulate: fixtures de simulation/fixtures (versionCode instalado e PLACEHOLDER). Apos um Success simulado o vc "relido" e o do
            proprio APK, marcado post_check=simulado (nao e leitura real). Nome de APK contendo 'incompatible' simula
            INSTALL_FAILED_UPDATE_INCOMPATIBLE.
  Gancho de TESTE: DEPLOY308_CHECKER=<script .py> substitui o checker, mas SO e honrado em Simulate/DryRun ou quando
            ADB308_ADB_PATH (transporte falso) esta definido; em Live com adb real e ignorado (WARN).
  Saida: 0 ok | 2 recusa local/parametros | 3 dispositivo (estado/modelo) | 4 leitura do pacote instalado (ausente sem
         -AllowFresh, ilegivel) | 5 checker/pacote/APK | 6 politica de versao | 7 falha do install | 8 pos-verificacao | 9 erro inesperado.
.EXAMPLE   pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/33_eval_bd1b8c05b9da.apk -Serial 192.0.2.1:5555 -DryRun
.EXAMPLE   pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/33_eval_bd1b8c05b9da.apk -Simulate
#>
[CmdletBinding()]
param(
    [string]$Serial,                                   # obrigatorio em Live
    [Parameter(Mandatory)][ValidateSet('br.os308.shell', 'br.os308.shell.eval')][string]$Package,
    [Parameter(Mandatory)][string]$Apk,                # arquivo local existente
    [string]$Signer = '7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681',
    [switch]$Rollback, [switch]$AllowFresh, [switch]$Lab,
    [switch]$Simulate, [switch]$DryRun,
    [string]$SessionDir, [int]$TimeoutSec = 30, [int]$InstallTimeoutSec = 300
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -SessionDir $SessionDir -TimeoutSec $TimeoutSec
$DeviceModel = 't3-k2001-nwd'                          # mesma propriedade/valor do 01_connect (ro.product.device)
$script:SimInstalled = @{}                             # so Simulate: estado simulado apos um Success simulado

# ------------------------------------------------------------------ auditoria
$script:Rec = [ordered]@{
    ts = (Get-Date).ToString('o'); mode = $mode; simulated = $ctx.Simulated; serial = '<SERIAL>'; lab = [bool]$Lab
    package = $Package; rollback = [bool]$Rollback; allow_fresh = [bool]$AllowFresh
    apk = [ordered]@{ name = (Split-Path -Leaf $Apk); sha256 = $null; size = $null }
    vc_before = $null; vc_apk = $null; vc_after = $null; post_check = $null
    checker = $null; command_args = $null; install_rc = $null; output_summary = $null; failure_code = $null
    verdict = $null; exit_code = $null; detail = $null
}
function Compress-Text([string]$Text, [int]$Max = 500) {
    $t = (Protect-308Message $Text) -replace '\s+', ' '
    $t = $t.Trim()
    if ($t.Length -gt $Max) { $t = $t.Substring(0, $Max) + '...' }
    return $t
}
function Complete([string]$Verdict, [int]$Code, [string]$Detail) {
    $script:Rec.verdict = $Verdict; $script:Rec.exit_code = $Code; $script:Rec.detail = Compress-Text $Detail 600
    $line = $script:Rec | ConvertTo-Json -Depth 8 -Compress
    Add-Content -LiteralPath (Join-Path $ctx.SessionDir 'deploy.jsonl') -Value $line -Encoding utf8
    $lvl = if ($Code -eq 0) { 'INFO' } else { 'ERROR' }
    Write-308Log ("deploy: verdict=$Verdict exit=$Code pkg=$Package vc_before=$($script:Rec.vc_before) vc_apk=$($script:Rec.vc_apk) vc_after=$($script:Rec.vc_after) :: $Detail") $lvl
    $tag = if ($ctx.Simulated) { ' [SIMULADO]' } else { '' }
    Write-Host ("Deploy{0}: {1} (exit {2}) - {3}" -f $tag, $Verdict, $Code, (Compress-Text $Detail 300))
    exit $Code
}

# ------------------------------------------------------------------ utilitarios locais
function Invoke-DeployProcess([string]$File, [string[]]$ArgList, [int]$Timeout) {
    $psi = [System.Diagnostics.ProcessStartInfo]::new($File)
    foreach ($a in $ArgList) { $psi.ArgumentList.Add($a) }
    $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8; $psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8
    $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
    $p = [System.Diagnostics.Process]::new(); $p.StartInfo = $psi
    $null = $p.Start()
    $outT = $p.StandardOutput.ReadToEndAsync(); $errT = $p.StandardError.ReadToEndAsync()
    $timedOut = -not $p.WaitForExit($Timeout * 1000)
    if ($timedOut) { try { $p.Kill($true) } catch {} } else { $p.WaitForExit() }
    [pscustomobject]@{ ExitCode = $(if ($timedOut) { -1 } else { $p.ExitCode }); StdOut = $outT.Result; StdErr = $errT.Result; TimedOut = $timedOut }
}

function New-InstallArgs([string]$Ser, [string]$ApkPath, [bool]$Down) {
    # Array explicito. Unicas formas possiveis: -s <serial> install -r <apk>  |  -s <serial> install -r -d <apk>
    $a = @('-s', $Ser, 'install', '-r')
    if ($Down) { $a += '-d' }
    $a += $ApkPath
    return , $a
}
function Assert-InstallArgs([string[]]$A, [bool]$Down) {
    $expectN = if ($Down) { 6 } else { 5 }
    $ok = ($A.Count -eq $expectN) -and $A[0] -ceq '-s' -and $A[2] -ceq 'install' -and $A[3] -ceq '-r' -and $A[1] -notmatch '^-' -and
          ((-not $Down) -or $A[4] -ceq '-d') -and $A[-1] -notmatch '^-'
    if (-not $ok) { throw 'forma dos argumentos de install fora do contrato (-s <serial> install -r [-d] <apk>)' }
}

function Get-SimInstallOutput([string]$Cmd) {
    # Mesma logica exact/regex de Get-308SimulatedOutput (privada no modulo), lida do mesmo shell_map.json.
    $map = Get-Content (Join-Path $ProjectRoot 'simulation\fixtures\shell_map.json') -Raw | ConvertFrom-Json
    foreach ($e in $map.entries) {
        if (($e.PSObject.Properties.Name -contains 'exact' -and $e.exact -eq $Cmd) -or
            ($e.PSObject.Properties.Name -contains 'regex' -and $Cmd -match $e.regex)) {
            if ($e.PSObject.Properties.Name -contains 'text') { return [string]$e.text }
            return (Get-Content (Join-Path $ProjectRoot ('simulation\fixtures\shell\' + $e.file)) -Raw)
        }
    }
    return ''
}

function Get-InstalledVersion([string]$Pkg) {
    # Leitura permitida pela guarda: dumpsys package <pkg>. Ancora em "Package [<pkg>]" (nao confunde br.os308.shell com .eval).
    if ($ctx.Simulated -and $script:SimInstalled.ContainsKey($Pkg)) { return [pscustomobject]@{ Found = $true; VersionCode = [int64]$script:SimInstalled[$Pkg]; Why = '' } }
    $out = Invoke-308Shell "dumpsys package $Pkg"
    $m = [regex]::Match($out, '(?m)^\s*Package \[' + [regex]::Escape($Pkg) + '\][^\r\n]*$')
    if (-not $m.Success) { return [pscustomobject]@{ Found = $false; VersionCode = $null; Why = 'bloco Package [..] ausente' } }
    $rest = $out.Substring($m.Index + $m.Length)
    $nx = [regex]::Match($rest, '(?m)^\s*Package \[')
    if ($nx.Success) { $rest = $rest.Substring(0, $nx.Index) }              # so o primeiro bloco
    $vcs = @([regex]::Matches($rest, '(?m)^\s*versionCode=(\d+)') | ForEach-Object { [int64]$_.Groups[1].Value } | Select-Object -Unique)
    if ($vcs.Count -ne 1) { return [pscustomobject]@{ Found = $true; VersionCode = $null; Why = "versionCode ilegivel ou ambiguo ($($vcs.Count) valores distintos)" } }
    return [pscustomobject]@{ Found = $true; VersionCode = $vcs[0]; Why = '' }
}

# ------------------------------------------------------------------ 1. parametros, serial e -Lab (antes de tocar no APK)
try {
    if ($Rollback -and $AllowFresh) { Complete 'rollback_allowfresh_refused' 2 '-Rollback exige pacote ja instalado; nao combine com -AllowFresh' }
    if ($Signer -notmatch '^[0-9a-fA-F]{64}$') { Complete 'signer_invalid' 2 '-Signer deve ser SHA-256 (64 hex)' }
    if (-not $Serial) {
        if ($mode -eq 'Live') { Complete 'serial_required' 2 '-Serial e obrigatorio em modo Live' }
        $Serial = if ($Lab) { 'emulator-5554' } else { 'SIM-SERIAL' }       # so Simulate/DryRun
    }
    if ($Serial -notmatch '^[A-Za-z0-9][A-Za-z0-9._:\-]*$') { Complete 'serial_invalid' 2 'serial com caracteres invalidos' }
    $isEmu = $Serial -cmatch '^emulator-\d+$'
    if ($Lab -and -not $isEmu) { Complete 'lab_serial_refused' 2 '-Lab aceita SOMENTE serial emulator-<n>' }
    if (-not $Lab -and $Serial -match '^emulator-') { Complete 'serial_emulator_without_lab' 2 'serial emulator-* so com -Lab (AVD nao e a central)' }
    Set-308Serial $Serial                                  # cedo: Protect-308Message passa a redigir o serial

    # -------------------------------------------------------------- 2. APK local
    if (-not (Test-Path -LiteralPath $Apk -PathType Leaf)) { Complete 'apk_missing' 2 'arquivo APK inexistente' }
    $apkFull = (Resolve-Path -LiteralPath $Apk).Path
    if ([IO.Path]::GetExtension($apkFull).ToLower() -ne '.apk') { Complete 'apk_extension' 2 'o arquivo nao tem extensao .apk' }
    $apkName = Split-Path -Leaf $apkFull
    $script:Rec.apk.name = $apkName
    $script:Rec.apk.sha256 = Get-308FileHash $apkFull
    $script:Rec.apk.size = (Get-Item -LiteralPath $apkFull).Length

    # -------------------------------------------------------------- 3. dispositivo (Live/Simulate): estado, modelo, versionCode instalado
    $vcInst = $null; $found = $null
    if ($mode -ne 'DryRun') {
        if (-not (Test-308DeviceOnline)) { Complete 'device_not_online' 3 'adb get-state diferente de device' }
        if ($Lab) {
            Write-308Log '-Lab: modelo NAO verificado (AVD)' 'WARN'
        } else {
            $dev = (Invoke-308Shell 'getprop ro.product.device').Trim()
            if ($dev -cne $DeviceModel) { Complete 'model_mismatch' 3 "ro.product.device='$dev' difere de $DeviceModel" }
        }
        $iv = Get-InstalledVersion $Package
        if ($iv.Found -and $null -eq $iv.VersionCode) { Complete 'vc_unreadable' 4 $iv.Why }
        $found = [bool]$iv.Found; $vcInst = $iv.VersionCode
        $script:Rec.vc_before = $vcInst
        if (-not $found -and $Rollback) { Complete 'package_absent' 4 'rollback exige pacote instalado' }
        if (-not $found -and -not $AllowFresh) { Complete 'package_absent' 4 "pacote $Package nao instalado; use -AllowFresh para instalacao nova" }
    } else {
        Write-308Log 'DryRun: estado/modelo/versionCode instalado NAO lidos; politica de versao nao verificada' 'WARN'
    }

    # -------------------------------------------------------------- 4. apk_candidate_check (offline)
    $checker = Join-Path $ProjectRoot 'tools\apk_candidate_check.py'
    $hook = $env:DEPLOY308_CHECKER
    if ($hook) {
        if ($mode -ne 'Live' -or $env:ADB308_ADB_PATH) { $checker = $hook; Write-308Log "CHECKER DE TESTE: DEPLOY308_CHECKER ($hook)" 'WARN' }
        else { Write-308Log 'DEPLOY308_CHECKER ignorado em Live com adb real' 'WARN' }
    }
    $pyCmd = Get-Command python -ErrorAction SilentlyContinue
    if (-not $pyCmd) { $pyCmd = Get-Command python3 -ErrorAction SilentlyContinue }
    if (-not $pyCmd) { Complete 'checker_unavailable' 5 'python nao encontrado' }
    $vcArg = if ($Rollback -or $null -eq $vcInst) { 0 } else { [int64]$vcInst }     # rollback/fresh/DryRun: ver .DESCRIPTION
    $ck = Invoke-DeployProcess $pyCmd.Source @($checker, $apkFull, '--signer', $Signer, '--installed-vc', "$vcArg") 180
    $j = $null
    try { if ($ck.StdOut.Trim()) { $j = $ck.StdOut | ConvertFrom-Json } } catch { $j = $null }
    [object[]]$viol = if ($j -and $j.PSObject.Properties['violations']) { @($j.violations) } else { @() }
    $script:Rec.checker = [ordered]@{ rc = $ck.ExitCode; installed_vc_arg = $vcArg; ok = $(if ($j) { $j.ok } else { $null }); violations = $viol }
    if ($j -and $j.PSObject.Properties['versionCode']) { $script:Rec.vc_apk = [int64]$j.versionCode }
    if ($ck.TimedOut -or $ck.ExitCode -notin 0, 1 -or -not $j) {
        Complete 'checker_error' 5 ("checker rc=$($ck.ExitCode) timeout=$($ck.TimedOut) " + $ck.StdErr)
    }
    $vcApk = $script:Rec.vc_apk
    # Politica de versao (verdict proprio, antes do veredito generico do checker)
    if ($null -ne $vcInst -and $null -ne $vcApk) {
        if (-not $Rollback -and $vcApk -le $vcInst) { Complete 'version_not_greater' 6 "vc do APK ($vcApk) nao e maior que o instalado ($vcInst); downgrade so com -Rollback" }
        if ($Rollback -and $vcApk -ge $vcInst) { Complete 'rollback_not_lower' 6 "-Rollback exige vc do APK ($vcApk) menor que o instalado ($vcInst)" }
    }
    if ($ck.ExitCode -ne 0 -or $j.ok -ne $true) { Complete 'checker_refused' 5 ('checker reprovou: ' + (@($j.violations) -join '; ')) }
    if ($j.package -cne $Package) { Complete 'package_mismatch' 5 "pacote do APK '$($j.package)' difere de -Package '$Package'" }
    if ($null -eq $vcApk) { Complete 'checker_error' 5 'checker sem versionCode' }
    if ([string]$j.sha256 -ne $script:Rec.apk.sha256) { Complete 'checker_error' 5 'sha256 do checker difere do hash local' }
    if ($null -ne $vcInst -and -not $Rollback -and $vcApk -le $vcInst) { Complete 'version_not_greater' 6 'vc do APK nao e maior que o instalado' }   # defesa redundante

    # -------------------------------------------------------------- 5. comando exato
    $instArgs = New-InstallArgs $Serial $apkFull ([bool]$Rollback)
    Assert-InstallArgs $instArgs ([bool]$Rollback)
    $script:Rec.command_args = @($instArgs | ForEach-Object { if ($_ -ceq $Serial) { '<SERIAL>' } elseif ($_ -ceq $apkFull) { $apkName } else { $_ } })
    $cmdText = 'adb -s <SERIAL> ' + ((@($script:Rec.command_args)[2..(@($script:Rec.command_args).Count - 1)]) -join ' ')
    if ($mode -eq 'DryRun') {
        Write-Host "DRY-RUN: nenhum install sera executado. Comando que rodaria (serial redigido; APK = $apkName):"
        Write-Host "  $cmdText"
        Write-Host "  (antes: adb get-state; shell getprop ro.product.device; shell dumpsys package $Package; depois: shell dumpsys package $Package)"
        Complete 'dryrun_ok' 0 "checagens locais ok (vc_apk=$vcApk sha256=$($script:Rec.apk.sha256.Substring(0, 12))); politica de versao nao verificada em DryRun"
    }

    # -------------------------------------------------------------- 6. install (UMA tentativa, sem retry, sem acao compensatoria)
    if ((Get-308FileHash $apkFull) -ne $script:Rec.apk.sha256) { Complete 'apk_changed' 5 'APK mudou entre a verificacao e o install' }
    Write-308Log "install: $cmdText" 'INFO'
    if ($ctx.Simulated) {
        $simKey = 'adb install -r ' + $(if ($Rollback) { '-d ' } else { '' }) + $apkName
        $so = Get-SimInstallOutput $simKey
        $res = [pscustomobject]@{ ExitCode = $(if ($so -match 'Failure') { 1 } else { 0 }); StdOut = $so; StdErr = ''; TimedOut = $false }
        if (-not $so) { $res.ExitCode = 1; $res.StdOut = 'sem fixture de install' }
    } else {
        $res = Invoke-DeployProcess $ctx.AdbPath $instArgs $InstallTimeoutSec
    }
    $all = "$($res.StdOut)`n$($res.StdErr)"
    $script:Rec.install_rc = $res.ExitCode
    $script:Rec.output_summary = Compress-Text $all 500
    $fm = [regex]::Match($all, 'INSTALL_[A-Z_]*FAILED[A-Z_]*')
    if ($fm.Success) { $script:Rec.failure_code = $fm.Value }
    if ($res.TimedOut) { Complete 'install_timeout' 7 "install excedeu ${InstallTimeoutSec}s; estado desconhecido, sem nova tentativa" }
    $hasSuccess = $res.StdOut -match '(?m)^\s*Success\s*$'
    if ($res.ExitCode -ne 0 -or $all -match 'INSTALL_[A-Z_]*FAILED|Failure' -or -not $hasSuccess) {
        Complete 'install_failed' 7 "install sem linha Success (rc=$($res.ExitCode)); sem retentar e sem acao compensatoria"
    }

    # -------------------------------------------------------------- 7. pos-verificacao
    if ($ctx.Simulated) {
        $script:SimInstalled[$Package] = $vcApk                 # estado simulado: NAO e leitura real
        $script:Rec.vc_after = $vcApk; $script:Rec.post_check = 'simulado'
        Complete 'simulated_ok' 0 "install SIMULADO ok; vc_apk=$vcApk (pos-check simulado, nao e leitura real)"
    }
    $pv = Get-InstalledVersion $Package
    $script:Rec.vc_after = $pv.VersionCode
    if (-not $pv.Found -or $null -eq $pv.VersionCode -or $pv.VersionCode -ne $vcApk) {
        $script:Rec.post_check = 'falhou'
        Complete 'post_check_failed' 8 "install reportou Success mas versionCode relido=$($pv.VersionCode) difere do APK ($vcApk); sem acao compensatoria, verificar manualmente"
    }
    $script:Rec.post_check = 'ok'
    Write-Host "Falta um passo (parado): a instalacao volta o app a interpret-only. Rode: adb shell cmd package compile -m speed -f $Package"
    Complete 'installed' 0 "install ok; versionCode $vcInst -> $($pv.VersionCode)"
}
catch {
    Complete 'error' 9 ("erro inesperado: " + $_.Exception.Message)
}
