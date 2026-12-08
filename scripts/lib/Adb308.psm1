<#
  Adb308.psm1 — camada única de acesso ADB do 308 OS.

  TODA chamada à central passa por aqui, o que permite:
    * Modo Live / Simulate / DryRun
    * Guarda contra comandos destrutivos (shell da central é root!)
    * Timeout, reconexão e retry
    * Logs detalhados por sessão
    * Transferência binária que preserva bytes (adb pull ou stream bruto do Process, nunca pipeline do PowerShell)
    * SHA-256 local e (quando disponível) remoto
    * Redação de identificadores (serial, MAC, IMEI, Android ID, SSID, VIN)
#>

Set-StrictMode -Version Latest

$script:Ctx = $null
$script:ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$script:FixtureRoot = Join-Path $script:ProjectRoot 'simulation\fixtures'
$script:FixtureMap = $null

# ------------------------------------------------------------------ contexto / sessão
function Initialize-308Session {
    [CmdletBinding()]
    param(
        [ValidateSet('Live','Simulate','DryRun')][string]$Mode = 'Live',
        [string]$Serial,
        [string]$SessionDir,
        [int]$TimeoutSec = 60,
        [int]$Retries = 2,
        [string]$AdbPath
    )
    if (-not $SessionDir) {
        $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
        $suffix = if ($Mode -eq 'Live') { '' } else { '_' + $Mode.ToLower() }
        $SessionDir = Join-Path $script:ProjectRoot "diagnostics\session_$stamp$suffix"
    }
    New-Item -ItemType Directory -Force -Path $SessionDir, (Join-Path $SessionDir 'logs') | Out-Null
    $resolved = (Resolve-Path $SessionDir).Path
    # Sessão reaproveitada: o modo não pode mudar (um DryRun/Simulate sobre dados reais, ou o inverso, corromperia a evidência).
    $meta = Join-Path $resolved 'session.json'
    if (Test-Path $meta) {
        $sj = Get-Content $meta -Raw | ConvertFrom-Json
        $sm = if ($sj.PSObject.Properties['mode']) { [string]$sj.mode } else { $null }
        if ($sm -and $sm -ne $Mode) { throw "Sessão $resolved foi criada em modo '$sm'; modo atual '$Mode'. Não misture modos na mesma sessão." }
    }
    $adbFromEnv = $false
    if (-not $AdbPath -and $env:ADB308_ADB_PATH) {
        # Gancho de TESTE: aponta para um transporte falso (tests/fixtures/coleta/fake_adb.cmd). Não afrouxa a guarda de comandos.
        $AdbPath = $env:ADB308_ADB_PATH; $adbFromEnv = $true
    }
    if (-not $AdbPath) {
        $cand = @((Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'))
        $cmd = Get-Command adb -ErrorAction SilentlyContinue
        $AdbPath = if ($cmd) { $cmd.Source } elseif (Test-Path $cand[0]) { $cand[0] } else { 'adb' }
    }
    # O serial real vive só na memória: connection.json guarda <SERIAL>. Reinicializações na mesma sessão e no mesmo processo herdam o serial.
    $prevSerial = if ($script:Ctx -and $script:Ctx.SessionDir -eq $resolved) { $script:Ctx.Serial } else { $null }
    $script:Ctx = [pscustomobject]@{
        Mode       = $Mode
        Serial     = $Serial
        SessionDir = $resolved
        LogFile    = Join-Path $resolved 'logs\session.log'
        TimeoutSec = $TimeoutSec
        Retries    = $Retries
        AdbPath    = $AdbPath
        Simulated  = ($Mode -eq 'Simulate')
    }
    if (-not $Serial) {
        $conn = Join-Path $resolved 'connection.json'
        if ($prevSerial) { $script:Ctx.Serial = $prevSerial }
        elseif (Test-Path $conn) {
            $j = Get-Content $conn -Raw | ConvertFrom-Json
            $js = if ($j.PSObject.Properties['data'] -and $j.data -and $j.data.PSObject.Properties['serial']) { [string]$j.data.serial } else { $null }
            if ($js -and $js -ne '<SERIAL>') { $script:Ctx.Serial = $js }   # legado: connection.json antigo com serial cru
        }
    }
    if (-not (Test-Path $meta)) {
        @{ created = (Get-Date).ToString('s'); mode = $Mode; simulated = $script:Ctx.Simulated; serial_present = [bool]$Serial } |
            ConvertTo-Json | Set-Content $meta -Encoding utf8
    }
    Write-308Log "Sessão iniciada: modo=$Mode dir=$SessionDir"
    if ($adbFromEnv) { Write-308Log "TRANSPORTE DE TESTE: adb substituído por ADB308_ADB_PATH ($AdbPath)" 'WARN' }
    if ($Mode -eq 'Simulate') { Write-Host '*** MODO SIMULAÇÃO — dados NÃO são da central real ***' -ForegroundColor Magenta }
    if ($Mode -eq 'DryRun')   { Write-Host '*** DRY-RUN — nenhum comando será enviado à central ***' -ForegroundColor Magenta }
    return $script:Ctx
}

function Get-308Context { if (-not $script:Ctx) { throw 'Sessão não iniciada: chame Initialize-308Session' }; $script:Ctx }

function Set-308Serial([string]$Serial) { (Get-308Context).Serial = $Serial }

function Write-308Log {
    param([string]$Message, [ValidateSet('INFO','WARN','ERROR','DEBUG')][string]$Level = 'INFO')
    $Message = Protect-308Message $Message     # serial/IP/MAC/IMEI nunca vão crus para log nem console
    $line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss.fff'), $Level, $Message
    if ($script:Ctx) { Add-Content -Path $script:Ctx.LogFile -Value $line -Encoding utf8 }
    switch ($Level) { 'WARN' { Write-Warning $Message } 'ERROR' { Write-Host $line -ForegroundColor Red } 'DEBUG' { Write-Verbose $line } default { Write-Verbose $line } }
}

# ------------------------------------------------------------------ proteção
$script:DestructivePatterns = @(
    @{ re = '\bof='                                ; why = 'dd/escrita em destino (of=)' },
    @{ re = '\b(mkfs|mke2fs|make_ext4fs|mkfs\.\w+|newfs_msdos)\b' ; why = 'formatação' },
    @{ re = '(?<![\w.\-/])(flash_image|fastboot|flash|erase|format|wipe|blkdiscard|sgdisk|fdisk|parted|mmc)\b' ; why = 'flash/erase/particionamento' },  # não casa sunxi-mmc.2
    @{ re = '\b(rm|mv|cp|ln|chmod|chown|chcon|truncate|tee|touch|mkdir|rmdir)\b' ; why = 'alteração de arquivos' },
    @{ re = '\b(setenforce|setprop|resetprop|settings\s+put|svc|input\s+(tap|swipe|text|keyevent)|sendevent|reboot|poweroff|halt|kill|killall|pkill)\b' ; why = 'alteração de estado do sistema' },
    @{ re = '\bmount\b|\bremount\b|\bumount\b'   ; why = 'montagem' },
    @{ re = '\bpm\s+(install|uninstall|clear|disable|enable|hide|unhide|grant|revoke|set-|reset)' ; why = 'pm destrutivo' },
    @{ re = '\bam\s+(start|startservice|broadcast|force-stop|kill|stopservice)' ; why = 'am (efeitos colaterais)' },
    @{ re = '\b(start|stop)\s+\w+'                ; why = 'start/stop de serviço init' },
    @{ re = '(?<![0-9&])>(?!\s*/dev/null)'        ; why = 'redirecionamento de escrita' },
    @{ re = '\becho\b.*\s/(sys|proc|dev)/'        ; why = 'escrita em sysfs/procfs/dev' }
)

# Camada 1: LISTA DE PERMISSÕES (espelho exato de toolkit/device.py _check_allowlist; vetores em tests/guard_vectors.json).
# Camada 2: a lista de padrões destrutivos acima. Comparações sensíveis a maiúsculas, como no shell do Android.
$script:GuardForbidden = '[;&|`$()<>\\"''{}\[\]!#~\r\n\x00]'
$script:GuardPath      = '^/[A-Za-z0-9_./+@*:,\-]*$'
$script:GuardPathNoGlob= '^/[A-Za-z0-9_./+@:,\-]+$'
$script:GuardFlag      = '^-[A-Za-z0-9\-]+$'
$script:GuardWord      = '^[A-Za-z0-9_.*+:,\-]+$'
$script:GuardProp      = '^[A-Za-z0-9_.\-]+$'
$script:GuardDd        = '^dd if=/dev/block/[A-Za-z0-9_./\-]+ bs=[0-9]+( skip=[0-9]+)?( count=[0-9]+)?$'
$script:GuardFindBad   = '-delete','-exec','-execdir','-ok','-okdir','-fprint','-fprint0','-fprintf','-fls'

function Get-308AllowlistReason {
    param([AllowEmptyString()][string]$Command)
    if (-not $Command -or -not $Command.Trim()) { return 'comando vazio' }
    if ($Command -cmatch "[\r\n\x00]") { return 'quebra de linha/NUL' }
    $core = $Command.Trim()
    do {
        $changed = $false
        foreach ($s in ' 2>/dev/null', ' 2>&1') {
            if ($core.EndsWith($s, [System.StringComparison]::Ordinal)) { $core = $core.Substring(0, $core.Length - $s.Length).TrimEnd(); $changed = $true }
        }
    } while ($changed)
    if ($core -cmatch $script:GuardForbidden) { return 'metacaractere de shell (; & | ` $ ( ) < > \ aspas {} [] ! # ~)' }
    $tok = @($core -split '\s+' | Where-Object { $_ -ne '' })
    $head = $tok[0]; $a = @(if ($tok.Count -gt 1) { $tok[1..($tok.Count - 1)] })
    if ($head -ceq 'dd') { if ($core -cmatch $script:GuardDd) { return '' } else { return "dd fora do formato de leitura 'dd if=/dev/block/<x> bs=<n>'" } }
    if ($core.Contains('=')) { return "'=' fora do dd" }
    $isFlag = { param($x) $x -cmatch $script:GuardFlag }
    $isPath = { param($x) $x -cmatch $script:GuardPath }
    switch -CaseSensitive ($head) {
        'cat'      { if ($a.Count -gt 0 -and -not ($a | Where-Object { -not (& $isPath $_) })) { return '' }; return 'cat: só caminhos absolutos' }
        { $_ -cin 'ls','df','stat','readlink' } {
                     if (-not ($a | Where-Object { -not ((& $isFlag $_) -or (& $isPath $_)) })) { return '' }; return "${head}: só flags e caminhos" }
        'getprop'  { if ($a.Count -eq 0 -or ($a.Count -eq 1 -and $a[0] -cmatch $script:GuardProp)) { return '' }; return 'getprop: no máximo 1 nome de propriedade' }
        { $_ -cin 'id','getenforce','dmesg' } { if ($a.Count -eq 0) { return '' }; return "${head}: sem argumentos" }
        'uname'    { if ($a.Count -eq 0 -or ($a.Count -eq 1 -and $a[0] -ceq '-a')) { return '' }; return 'uname: só -a' }
        'wm'       { if ($a.Count -eq 1 -and ($a[0] -cin 'size','density')) { return '' }; return "wm: só 'wm size' ou 'wm density' (sem valores)" }
        { $_ -cin 'sha256sum','sha1sum','md5sum' } {
                     if ($a.Count -eq 1 -and $a[0] -cmatch $script:GuardPathNoGlob) { return '' }; return "${head}: exatamente 1 caminho" }
        'find'     {
            if ($a.Count -eq 0 -or -not (& $isPath $a[0])) { return 'find: precisa começar por caminho absoluto' }
            if ($a | Where-Object { ($_ -cin $script:GuardFindBad) -or $_.StartsWith('-fprint', [System.StringComparison]::Ordinal) }) { return 'find: ação de escrita/execução' }
            $rest = @(if ($a.Count -gt 1) { $a[1..($a.Count - 1)] })
            if (-not ($rest | Where-Object { -not ((& $isFlag $_) -or (& $isPath $_) -or ($_ -cmatch $script:GuardWord)) })) { return '' }
            return 'find: argumento inválido' }
        'pm'       {
            $rest = @(if ($a.Count -gt 2) { $a[2..($a.Count - 1)] })
            if ($a.Count -ge 2 -and $a[0] -ceq 'list' -and $a[1] -ceq 'packages' -and -not ($rest | Where-Object { -not (& $isFlag $_) })) { return '' }
            return "pm: só 'pm list packages [-flags]'" }
        'cmd'      {
            $rest = @(if ($a.Count -gt 2) { $a[2..($a.Count - 1)] })
            if ($a.Count -ge 2 -and $a[0] -ceq 'package' -and $a[1] -ceq 'resolve-activity' -and -not ($rest | Where-Object { -not ((& $isFlag $_) -or ($_ -cmatch $script:GuardWord)) })) { return '' }
            return "cmd: só 'cmd package resolve-activity'" }
        'dumpsys'  {
            if ($a.Count -eq 2 -and $a[0] -ceq 'package' -and $a[1] -cmatch $script:GuardProp) { return '' }
            if ($a.Count -ge 2 -and $a.Count -le 3 -and $a[0] -ceq 'activity' -and $a[1] -ceq 'services' -and ($a.Count -eq 2 -or $a[2] -cmatch $script:GuardProp)) { return '' }
            if ($a.Count -eq 1 -and ($a[0] -cin 'media_session','audio','media.audio_flinger','media.audio_policy')) { return '' }
            return "dumpsys: só 'package <p>', 'activity services [p]', 'media_session', 'audio', 'media.audio_flinger' ou 'media.audio_policy' (sem argumentos extras)" }
        'ps'       { if (-not ($a | Where-Object { -not (& $isFlag $_) })) { return '' }; return 'ps: só flags' }
        'logcat'   {
            # só despejo (-d); recusa -c (limpa), -f/-r/-n (grava arquivo), -G/-P (altera buffer/prune)
            if (-not ($a -ccontains '-d')) { return 'logcat: exige -d (despejo, não contínuo)' }
            $i = 0
            while ($i -lt $a.Count) {
                $x = $a[$i]; $nx = if ($i + 1 -lt $a.Count) { $a[$i + 1] } else { $null }
                if ($x -ceq '-d') { $i++ }
                elseif ($x -ceq '-b' -and $nx -cin 'main','system','radio','events','crash','all') { $i += 2 }
                elseif ($x -ceq '-v' -and $nx -cin 'brief','time','threadtime') { $i += 2 }
                elseif ($x -ceq '-t' -and $nx -cmatch '^[0-9]+$') { $i += 2 }
                else { return "logcat: argumento não permitido '$x'" }
            }
            return '' }
        'settings' { if ($a.Count -eq 3 -and $a[0] -ceq 'get' -and ($a[1] -cin 'global','system','secure') -and $a[2] -cmatch $script:GuardProp) { return '' }; return "settings: só 'settings get <ns> <chave>'" }
        'iw'       { if ($a.Count -eq 1 -and ($a[0] -cin 'list','dev')) { return '' }; return "iw: só 'iw list' ou 'iw dev'" }
    }
    return "comando '$head' fora da lista de permissões"
}

function Test-308SafeCommand {
    param([Parameter(Mandatory)][AllowEmptyString()][string]$Command)
    $why = Get-308AllowlistReason $Command
    if ($why) { return [pscustomobject]@{ Safe = $false; Reason = $why; Pattern = 'allowlist' } }
    foreach ($p in $script:DestructivePatterns) {
        if ($Command -cmatch $p.re) { return [pscustomobject]@{ Safe = $false; Reason = $p.why; Pattern = $p.re } }
    }
    [pscustomobject]@{ Safe = $true; Reason = ''; Pattern = '' }
}

function Test-308RemotePath([string]$Path) { return ($Path -cmatch $script:GuardPathNoGlob) }

# ------------------------------------------------------------------ redação
$script:RedactKeys = '(?i)(serial|serialno|imei|meid|iccid|imsi|android_id|ssid|bssid|\bmac\b|mac_?addr|wifimac|btaddr|bt\.addr|bdaddr|ethaddr|vin|\bsn\b|usb\.serial|boot\.serialno|cid|net\.hostname)'
function Protect-308Text {
    param([AllowEmptyString()][string]$Text)
    if (-not $Text) { return $Text }
    $out = foreach ($line in ($Text -split "`r?`n")) {
        $isProp = $line -match '^\[(?<k>[^\]]+)\]:\s*\[(?<v>.*)\]$'
        $pk = if ($isProp) { $Matches['k'] } else { $null }
        $pv = if ($isProp) { $Matches['v'] } else { $null }
        if ($isProp -and $pv -and $pk -match $script:RedactKeys) {
            "[$pk]: [REDACTED]"
        } elseif ($line -match '^(?<k>Serial|Hardware ID)\s*:\s*\S+' ) {
            "$($Matches.k)`t: REDACTED"
        } else {
            $l = $line -replace '(?i)\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b', 'XX:XX:XX:XX:XX:XX'
            $l = $l -replace '(?i)(androidboot\.serialno|serialno|snum)=\S+', '$1=REDACTED'
            $l = $l -replace '(?i)(\bnet\.hostname\s*[=:]\s*)\S+', '${1}REDACTED'
            $l = $l -replace '(?i)\bandroid-[0-9a-f]{8,}\b', 'android-REDACTED'                       # hostname derivado do Android ID
            $l = $l -replace '(?i)(\b[\w.\-]*mac[\w.\-]*\s*[=:]\s*)[0-9a-f]{12}\b', '${1}REDACTED'   # MAC sem separador, só quando a chave é de MAC
            $l = $l -replace '(?<![0-9A-Fa-f])\d{15}(?![0-9A-Fa-f])', '<IMEI>'   # não morde dumps hex (quadros MCU)
            $l
        }
    }
    return ($out -join "`n")
}

function Protect-308Message {
    <# Redação para mensagens de log/console/erro: serial literal do contexto -> <SERIAL>, Protect-308Text e IPv4 -> <IP>. #>
    param([AllowEmptyString()][AllowNull()][string]$Text)
    if (-not $Text) { return $Text }
    $t = $Text
    if ($script:Ctx -and $script:Ctx.Serial -and $script:Ctx.Serial.Length -ge 4) {
        $t = [regex]::Replace($t, [regex]::Escape($script:Ctx.Serial), '<SERIAL>', [System.Text.RegularExpressions.RegexOptions]::IgnoreCase)
    }
    $t = Protect-308Text $t
    return [regex]::Replace($t, '(?<![\d.])(\d{1,3}\.){3}\d{1,3}(?!\d)', '<IP>')
}

function Get-308TextHash {
    <# SHA-256 do texto normalizado (espaços colapsados, linhas vazias removidas): estável entre leituras do mesmo /proc/partitions. #>
    param([AllowEmptyString()][string]$Text)
    $norm = (@($Text -split "`r?`n") | ForEach-Object { ($_ -replace '\s+', ' ').Trim() } | Where-Object { $_ }) -join "`n"
    $h = [System.Security.Cryptography.SHA256]::Create().ComputeHash([System.Text.Encoding]::UTF8.GetBytes($norm))
    return (($h | ForEach-Object { $_.ToString('x2') }) -join '')
}

$script:PersonalMounts = '/data', '/sdcard', '/mnt/sdcard', '/storage/emulated'
$script:PersonalNameRe = '^(UDISK|userdata|data|cache|frp|private|metadata)(_[ab])?$'   # sem distinguir maiúsculas
function Get-308PersonalReason {
    <# Motivo pelo qual uma partição é tratada como dados pessoais (ponto de montagem OU nome); $null se não for. #>
    param([string]$Name, [string]$Mount)
    if ($Mount -and $Mount -in $script:PersonalMounts) { return "mount:$Mount" }
    if ($Name -and $Name -match $script:PersonalNameRe) { return "name:$Name" }
    return $null
}

function Resolve-308PartitionMounts {
    <# Associa ponto de montagem/fs/dados pessoais a cada partição nomeada. Tolera path nulo (fallback por cmdline): tenta path e depois device. #>
    param([Parameter(Mandatory)][AllowEmptyCollection()]$Named, [AllowEmptyString()][string]$Mounts)
    $info = @{}
    foreach ($l in @($Mounts -split "`n")) {
        $f = @($l.Trim() -split '\s+')
        if ($f.Count -ge 4) { $info[$f[0]] = @{ mount = $f[1]; fs = $f[2]; opts = $f[3] } }
    }
    foreach ($n in @($Named)) {
        $m = $null
        foreach ($key in @($n.path, $n.device)) { if ($key -and $info.ContainsKey([string]$key)) { $m = $info[[string]$key]; break } }
        $mount = if ($m) { $m.mount } else { $null }
        $reason = Get-308PersonalReason -Name $n.name -Mount $mount
        $n | Add-Member -NotePropertyName mount -NotePropertyValue $mount -Force
        $n | Add-Member -NotePropertyName fs -NotePropertyValue $(if ($m) { $m.fs } else { $null }) -Force
        $n | Add-Member -NotePropertyName personal_data -NotePropertyValue ([bool]$reason) -Force
        $n | Add-Member -NotePropertyName personal_reason -NotePropertyValue $reason -Force
    }
    return $Named
}

# ------------------------------------------------------------------ processo com timeout
function Invoke-308Process {
    param(
        [Parameter(Mandatory)][string]$FilePath,
        [string[]]$ArgumentList = @(),
        [int]$TimeoutSec = 60,
        [string]$StdOutFile    # se informado, stdout é copiado BYTE A BYTE para o arquivo
    )
    $psi = [System.Diagnostics.ProcessStartInfo]::new($FilePath)
    foreach ($a in $ArgumentList) { $psi.ArgumentList.Add($a) }
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError  = $true
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow  = $true
    $p = [System.Diagnostics.Process]::new(); $p.StartInfo = $psi
    $null = $p.Start()
    $errTask = $p.StandardError.ReadToEndAsync()
    $fs = $null; $copyTask = $null; $outTask = $null
    if ($StdOutFile) {
        $fs = [System.IO.File]::Open($StdOutFile, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write)
        $copyTask = $p.StandardOutput.BaseStream.CopyToAsync($fs)
    } else {
        $outTask = $p.StandardOutput.ReadToEndAsync()
    }
    $timedOut = -not $p.WaitForExit($TimeoutSec * 1000)
    if ($timedOut) { try { $p.Kill($true) } catch {} }
    else { $p.WaitForExit() }
    try { if ($copyTask) { $copyTask.Wait() } } catch {}
    if ($fs) { $fs.Flush(); $fs.Dispose() }
    [pscustomobject]@{
        ExitCode = if ($timedOut) { -1 } else { $p.ExitCode }
        StdOut   = if ($outTask) { $outTask.Result } else { '' }
        StdErr   = $errTask.Result
        TimedOut = $timedOut
    }
}

function Get-308AdbBaseArgs { $c = Get-308Context; if ($c.Serial) { @('-s', $c.Serial) } else { @() } }

# ------------------------------------------------------------------ simulação
function Get-308FixtureMap {
    if (-not $script:FixtureMap) {
        $script:FixtureMap = Get-Content (Join-Path $script:FixtureRoot 'shell_map.json') -Raw | ConvertFrom-Json
    }
    $script:FixtureMap
}

function Get-308SimulatedOutput([string]$Command) {
    $map = Get-308FixtureMap
    foreach ($e in $map.entries) {
        if (($e.PSObject.Properties.Name -contains 'exact' -and $e.exact -eq $Command) -or
            ($e.PSObject.Properties.Name -contains 'regex' -and $Command -match $e.regex)) {
            if ($e.PSObject.Properties.Name -contains 'text') { return $e.text }
            return Get-Content (Join-Path $script:FixtureRoot ('shell\' + $e.file)) -Raw
        }
    }
    Write-308Log "[SIM] sem fixture para: $Command" 'DEBUG'
    return ''
}

# ------------------------------------------------------------------ API pública
function Invoke-308Adb {
    <# Comando adb de host (connect, devices, get-state...). Nunca para shell. #>
    param([Parameter(Mandatory)][string[]]$Arguments, [int]$TimeoutSec)
    $c = Get-308Context
    if (-not $TimeoutSec) { $TimeoutSec = $c.TimeoutSec }
    $allowed = 'connect','disconnect','devices','get-state','get-serialno','version','start-server'   # sem 'reconnect' (pode reiniciar o adbd da central)
    if ($Arguments[0] -notin $allowed) { throw "Invoke-308Adb: subcomando '$($Arguments[0])' não permitido (use Invoke-308Shell/Invoke-308Pull)" }
    Write-308Log "adb $($Arguments -join ' ')"
    switch ($c.Mode) {
        'Simulate' { return [pscustomobject]@{ ExitCode = 0; StdOut = (Get-308SimulatedOutput ("adb " + ($Arguments -join ' '))); StdErr = ''; TimedOut = $false } }
        'DryRun'   { return [pscustomobject]@{ ExitCode = 0; StdOut = ''; StdErr = ''; TimedOut = $false } }
    }
    Invoke-308Process -FilePath $c.AdbPath -ArgumentList ((Get-308AdbBaseArgs) + $Arguments) -TimeoutSec $TimeoutSec
}

function Test-308DeviceOnline {
    $c = Get-308Context
    if ($c.Mode -ne 'Live') { return $true }
    $r = Invoke-308Adb -Arguments @('get-state') -TimeoutSec 10
    return ($r.ExitCode -eq 0 -and $r.StdOut.Trim() -eq 'device')
}

function Restore-308Connection {
    $c = Get-308Context
    if ($c.Mode -ne 'Live' -or -not $c.Serial -or $c.Serial -notmatch ':\d+$') { return (Test-308DeviceOnline) }
    Write-308Log "Reconectando $($c.Serial)" 'WARN'
    $null = Invoke-308Process -FilePath $c.AdbPath -ArgumentList @('disconnect', $c.Serial) -TimeoutSec 10
    Start-Sleep -Seconds 2
    $null = Invoke-308Process -FilePath $c.AdbPath -ArgumentList @('connect', $c.Serial) -TimeoutSec 20
    return (Test-308DeviceOnline)
}

function Invoke-308Shell {
    <# Executa um comando SOMENTE LEITURA na central. Retorna texto (já redigido por padrão). #>
    param(
        [Parameter(Mandatory)][string]$Command,
        [int]$TimeoutSec,
        [switch]$Raw,            # não redigir
        [switch]$AllowFailure,
        [switch]$NoRetry         # comandos caros (hash de partição): não repetir
    )
    $c = Get-308Context
    if (-not $TimeoutSec) { $TimeoutSec = $c.TimeoutSec }
    $safe = Test-308SafeCommand $Command
    if (-not $safe.Safe) {
        Write-308Log "BLOQUEADO ($($safe.Reason)): $Command" 'ERROR'
        throw "Comando bloqueado pela proteção 308 OS ($($safe.Reason)): $Command"
    }
    Write-308Log "shell: $Command"
    $text = switch ($c.Mode) {
        'Simulate' { Get-308SimulatedOutput $Command }
        'DryRun'   { '' }
        default {
            $attempt = 0; $res = $null
            do {
                $attempt++
                $res = Invoke-308Process -FilePath $c.AdbPath -ArgumentList ((Get-308AdbBaseArgs) + @('shell', $Command)) -TimeoutSec $TimeoutSec
                if ($res.TimedOut -or $res.StdErr -match 'device offline|no devices|device not found|closed') {
                    Write-308Log "falha (tentativa $attempt): $($res.StdErr.Trim()) timeout=$($res.TimedOut)" 'WARN'
                    if (-not $NoRetry -and $attempt -le $c.Retries) { $null = Restore-308Connection; continue }
                }
                break
            } while ($attempt -le $c.Retries)
            if (($res.ExitCode -ne 0 -or $res.TimedOut) -and -not $AllowFailure) {
                Write-308Log "erro: exit=$($res.ExitCode) $($res.StdErr.Trim())" 'WARN'
            }
            $res.StdOut
        }
    }
    if (-not $text) { $text = '' }
    $text = $text -replace "`r`n", "`n"
    if ($Raw) { return $text }
    return (Protect-308Text $text)
}

function Get-308FileHash([string]$Path) { (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLower() }

function Get-308RemoteHash {
    <# Retorna @{algo;hash} do arquivo remoto, tentando -Algos em ordem (padrão sha256sum → sha1sum → md5sum; toybox varia). #>
    param([Parameter(Mandatory)][string]$RemotePath, [string[]]$Algos = @('sha256sum','sha1sum','md5sum'))
    foreach ($algo in $Algos) {
        if (-not (Test-308RemotePath $RemotePath)) { throw "Caminho remoto inválido para hash: $RemotePath" }
        # uma tentativa por algoritmo: retry repetiria a leitura do bloco inteiro na NAND
        $out = Invoke-308Shell -Command "$algo $RemotePath 2>/dev/null" -Raw -AllowFailure -TimeoutSec 900 -NoRetry
        if ($out -match '^(?<h>[0-9a-fA-F]{32,64})\s') { return [pscustomobject]@{ Algo = $algo; Hash = $Matches.h.ToLower() } }
    }
    return $null
}

function Get-308LocalHashAlgo([string]$Path, [string]$Algo) {
    $map = @{ sha256sum = 'SHA256'; sha1sum = 'SHA1'; md5sum = 'MD5' }
    (Get-FileHash -LiteralPath $Path -Algorithm $map[$Algo]).Hash.ToLower()
}

function ConvertFrom-308LsListing {
    <# Saída de 'ls -l' / 'ls -lR' (toybox) -> hashtable caminho -> tamanho em bytes (só arquivos regulares).
       Aceita cabeçalhos '/dir:' do -R e linhas cujo nome já é caminho absoluto ('ls -l /x/y'). #>
    param([AllowEmptyString()][string]$Text)
    $sizes = @{}; $dir = ''
    foreach ($l in ($Text -split "`n")) {
        $l = $l.TrimEnd("`r")
        if ($l -match '^(?<d>/.*):$') { $dir = $Matches.d.TrimEnd('/'); continue }
        if ($l -match '^-[rwxsStT\-]{9}\.?\s+(?:\d+\s+)?\S+\s+\S+\s+(?<s>\d+)\s+\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}\s+(?<n>.+)$') {
            $n = $Matches.n
            $key = if ($n.StartsWith('/')) { $n } else { "$dir/$n" }
            $sizes[$key] = [int64]$Matches.s
        }
    }
    return $sizes
}

function Get-308RemoteSize {
    <# Tamanho remoto em bytes via 'ls -l <arquivo>' (leitura); -1 se desconhecido (symlink, ausente, sem saída). #>
    param([Parameter(Mandatory)][string]$RemotePath)
    if (-not (Test-308RemotePath $RemotePath)) { return [int64]-1 }
    $t = Invoke-308Shell "ls -l $RemotePath" -Raw -AllowFailure -TimeoutSec 30
    $m = ConvertFrom-308LsListing $t
    if ($m.ContainsKey($RemotePath)) { return [int64]$m[$RemotePath] }
    return [int64]-1
}

function Invoke-308Pull {
    <# Copia um arquivo da central preservando os bytes (adb pull) e VERIFICA o artefato.
       Estados: ok (completo e verificado, 1ª tentativa) | recovered (idem, após nova tentativa) | partial (entregue, sem verificação
       independente possível) | failed (esgotou tentativas, tamanho 0/errado, hash divergente) | dry-run.
       Verificação: tamanho > 0; tamanho == esperado (ls da central ou bytes informados pelo adb); hash remoto (-VerifyRemote) quando existir.
       Nova tentativa em qualquer falha não determinística (pull é leitura, idempotente); .part nunca fica órfão. #>
    param([Parameter(Mandatory)][string]$Remote, [Parameter(Mandatory)][string]$Local, [int]$TimeoutSec = 600, [switch]$VerifyRemote,
          [int64]$ExpectedSize = -1, [string]$ExpectedSizeSource = 'informado')
    $c = Get-308Context
    if (-not (Test-308RemotePath $Remote)) { throw "Caminho remoto inválido: $Remote" }
    New-Item -ItemType Directory -Force -Path (Split-Path $Local -Parent) | Out-Null
    $rec = [ordered]@{ remote = $Remote; local = $Local; status = 'pending'; reason = $null; size = $null; expected_size = $null; expected_size_source = $null
                       adb_bytes = $null; sha256 = $null; remote_algo = $null; remote_hash = $null; attempts = 0; verification = @(); simulated = $c.Simulated }
    Write-308Log "pull: $Remote -> $Local"
    if ($c.Mode -eq 'DryRun') { $rec.status = 'dry-run'; return [pscustomobject]$rec }
    if ($c.Mode -eq 'Simulate') {
        $fx = Join-Path $script:FixtureRoot ('files' + ($Remote -replace '/', '\'))
        if (Test-Path $fx) { Copy-Item $fx $Local -Force }
        else { [System.IO.File]::WriteAllBytes($Local, [System.Text.Encoding]::UTF8.GetBytes("SIMULATED placeholder for $Remote`n")) }
        # a simulação define o próprio "esperado" (o tamanho do que ela gerou): não compara com listagens reais/fixture de ls
        $rec.attempts = 1; $rec.size = (Get-Item $Local).Length; $rec.expected_size = $rec.size; $rec.expected_size_source = 'simulated'
        $rec.sha256 = Get-308FileHash $Local; $rec.verification = @('simulated')
        $rec.status = if ($rec.size -gt 0) { 'ok' } else { 'failed' }
        if ($rec.status -eq 'failed') { $rec.reason = 'size-zero' }
        return [pscustomobject]$rec
    }
    $tmp = "$Local.part"
    $maxAttempts = $c.Retries + 1
    if ($ExpectedSize -ge 0) { $rec.expected_size = $ExpectedSize; $rec.expected_size_source = $ExpectedSizeSource }   # fica registrado mesmo se a cópia falhar
    for ($attempt = 1; $attempt -le $maxAttempts; $attempt++) {
        $rec.attempts = $attempt; $rec.verification = @(); $rec.error = $null; $rec.remote_algo = $null; $rec.remote_hash = $null
        Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue
        $r = Invoke-308Process -FilePath $c.AdbPath -ArgumentList ((Get-308AdbBaseArgs) + @('pull', '-a', $Remote, $tmp)) -TimeoutSec $TimeoutSec
        $fail = $null; $retryable = $true
        if ($r.TimedOut) { $fail = 'timeout' }
        elseif ($r.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $tmp)) {
            # decide pelo código de saída, NÃO pelo texto do stderr: uma queda no meio da cópia só mostra o progresso ("[ 72%] ...")
            $fail = "pull-exit-$($r.ExitCode)"
            $rec.error = Protect-308Message $r.StdErr.Trim()
            if ($r.StdErr -match 'does not exist|No such file|Permission denied|remote object') { $retryable = $false }
        } else {
            $len = (Get-Item -LiteralPath $tmp).Length
            $rec.size = $len
            if ($r.StdOut -match '\((?<b>\d+) bytes in') { $rec.adb_bytes = [int64]$Matches.b }
            if ($ExpectedSize -ge 0) { $rec.expected_size = $ExpectedSize; $rec.expected_size_source = $ExpectedSizeSource }
            elseif ($null -ne $rec.adb_bytes) { $rec.expected_size = $rec.adb_bytes; $rec.expected_size_source = 'adb-output' }
            if ($len -le 0) { $fail = 'size-zero' }
            elseif ($null -ne $rec.expected_size -and $len -ne $rec.expected_size) { $fail = 'size-mismatch'; $rec.error = "tamanho local $len != esperado $($rec.expected_size) ($($rec.expected_size_source))" }
            elseif ($null -ne $rec.expected_size) { $rec.verification += "size($($rec.expected_size_source))" }
            if (-not $fail -and $VerifyRemote) {
                $rh = Get-308RemoteHash $Remote
                if ($rh) {
                    $rec.remote_algo = $rh.Algo; $rec.remote_hash = $rh.Hash
                    if ((Get-308LocalHashAlgo $tmp $rh.Algo) -ne $rh.Hash) { $fail = 'hash-mismatch'; Write-308Log "HASH DIVERGENTE: $Remote" 'ERROR' }
                    else { $rec.verification += $rh.Algo }
                }
            }
        }
        if (-not $fail) { break }
        $rec.reason = $fail
        Write-308Log "pull falhou ($fail), tentativa $attempt de ${maxAttempts}: $Remote $($rec.error)" 'WARN'
        Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue      # sem .part órfão
        if ($attempt -lt $maxAttempts -and $retryable) {
            if (-not (Test-308DeviceOnline)) { if (-not (Restore-308Connection)) { Start-Sleep -Seconds 3 } }
        } else { break }
    }
    if ($fail) {
        $rec.status = 'failed'; $rec.sha256 = $null
        return [pscustomobject]$rec
    }
    Move-Item -LiteralPath $tmp -Destination $Local -Force
    $rec.reason = $null
    $rec.sha256 = Get-308FileHash $Local
    if ($rec.verification.Count -eq 0) { $rec.status = 'partial'; $rec.reason = 'sem-verificacao-independente' }
    elseif ($rec.attempts -gt 1) { $rec.status = 'recovered' }
    else { $rec.status = 'ok' }
    return [pscustomobject]$rec
}

function Invoke-308PullSet {
    <# Copia vários arquivos. Item = @{ remote; local; expected_size (opcional); expected_size_source (opcional) }.
       Caminho recusado pela guarda => status 'excluded' (com motivo); exceção inesperada => 'failed'. Nunca aborta o conjunto. #>
    param([Parameter(Mandatory)][object[]]$Items, [switch]$VerifyRemote)
    $c = Get-308Context
    $out = @()
    foreach ($it in $Items) {
        $remote = [string]$it.remote; $local = [string]$it.local
        if (-not (Test-308RemotePath $remote)) {
            Write-308Log "pull excluído pela guarda (caminho fora do padrão permitido): $remote" 'WARN'
            $out += [pscustomobject]@{ remote = $remote; local = $local; status = 'excluded'; reason = 'guarda: caminho fora do padrão permitido (espaço/metacaractere/glob)'; simulated = $c.Simulated }
            continue
        }
        $exp = if ($it.PSObject.Properties['expected_size'] -and $null -ne $it.expected_size) { [int64]$it.expected_size } else { [int64]-1 }
        $src = if ($it.PSObject.Properties['expected_size_source'] -and $it.expected_size_source) { [string]$it.expected_size_source } else { 'informado' }
        try { $out += Invoke-308Pull -Remote $remote -Local $local -ExpectedSize $exp -ExpectedSizeSource $src -VerifyRemote:$VerifyRemote }
        catch {
            Write-308Log "pull falhou com exceção: $remote — $($_.Exception.Message)" 'WARN'
            $out += [pscustomobject]@{ remote = $remote; local = $local; status = 'failed'; reason = 'excecao'; error = (Protect-308Message $_.Exception.Message); simulated = $c.Simulated }
        }
    }
    return $out
}

$script:StepResult = $null
function Set-308StepResult($Result) { $script:StepResult = $Result }
function Get-308StepResult { $script:StepResult }
function Clear-308StepResult { $script:StepResult = $null }

function Get-308StepVerdict {
    <# Status de uma etapa de coleta a partir da verificação de CADA artefato esperado (não do estado da conexão).
       Registro ausente => failed; reverifica em disco (existe, tamanho > 0, == esperado quando conhecido, SHA-256 == registrado).
       ok | recovered | partial | failed | dry-run. 'excluded' (com motivo) não reprova a etapa mas é listado e contado.
       Etapa sem nenhum artefato entregue (só exclusões) => failed. #>
    param([AllowEmptyCollection()][object[]]$Records = @(), [string[]]$Expected, [string]$Scope = 'artefatos')
    $prop = { param($o, $n) if ($o.PSObject.Properties[$n]) { $o.$n } else { $null } }
    $byRemote = @{}
    foreach ($r in $Records) { if ($r) { $byRemote[[string](& $prop $r 'remote')] = $r } }
    $names = if ($PSBoundParameters.ContainsKey('Expected')) { @($Expected | Select-Object -Unique) } else { @($byRemote.Keys) }
    $items = @()
    foreach ($n in $names) {
        $r = $byRemote[$n]
        if (-not $r) { $items += [pscustomobject]@{ remote = $n; status = 'failed'; reason = 'sem-registro-no-manifesto' }; continue }
        $st = [string](& $prop $r 'status'); $why = & $prop $r 'reason'
        if ($st -eq 'refused') { $st = 'excluded'; if (-not $why) { $why = 'guarda: recusado' } }
        if ($st -in 'ok', 'recovered', 'partial') {
            $lp = [string](& $prop $r 'local')
            if (-not $lp -or -not (Test-Path -LiteralPath $lp)) { $st = 'failed'; $why = 'reverificacao: arquivo ausente' }
            else {
                $len = (Get-Item -LiteralPath $lp).Length; $es = & $prop $r 'expected_size'; $h = & $prop $r 'sha256'
                if ($len -le 0) { $st = 'failed'; $why = 'reverificacao: tamanho 0' }
                elseif ($null -ne $es -and $len -ne [int64]$es) { $st = 'failed'; $why = "reverificacao: tamanho $len != esperado $es" }
                elseif ($h -and (Get-308FileHash $lp) -ne $h) { $st = 'failed'; $why = 'reverificacao: SHA-256 diverge do registrado' }
            }
        }
        elseif ($st -notin 'excluded', 'dry-run') { $st = 'failed'; if (-not $why) { $why = "status '$st' não reconhecido" } }
        $items += [pscustomobject]@{ remote = $n; status = $st; reason = $why }
    }
    $cnt = { param($s) @($items | Where-Object status -eq $s).Count }
    $ok = & $cnt 'ok'; $rc = & $cnt 'recovered'; $pa = & $cnt 'partial'; $fa = & $cnt 'failed'; $ex = & $cnt 'excluded'; $dr = & $cnt 'dry-run'
    $delivered = $ok + $rc + $pa
    $status = if ($items.Count -eq 0) { 'ok' }
              elseif ($dr -eq $items.Count) { 'dry-run' }
              elseif ($fa -gt 0) { if ($delivered -gt 0) { 'partial' } else { 'failed' } }
              elseif ($pa -gt 0) { 'partial' }
              elseif ($delivered -eq 0) { 'failed' }
              elseif ($rc -gt 0) { 'recovered' }
              else { 'ok' }
    $text = "$($ok + $rc)/$($items.Count - $ex - $dr) verificados" + $(if ($rc) { " ($rc após nova tentativa)" }) + $(if ($pa) { "; $pa sem verificação independente" }) + $(if ($fa) { "; $fa falhos" }) + $(if ($ex) { "; $ex excluídos com motivo" })
    [ordered]@{
        status = $status; scope = $Scope; total = $items.Count; ok = $ok; recovered = $rc; partial = $pa; failed = $fa; excluded = $ex; dry_run = $dr; text = $text
        problems = @($items | Where-Object { $_.status -in 'failed', 'partial' } | Select-Object -First 40)
        excluded_items = @($items | Where-Object status -eq 'excluded' | Select-Object -First 40)
    }
}

function Invoke-308StreamToFile {
    <# Lê um bloco/arquivo remoto via 'adb exec-out' gravando stdout BYTE A BYTE (sem pipeline PowerShell).
       Usado para partições, onde 'adb pull' de /dev/block não é confiável. Comando remoto passa pela guarda. #>
    param([Parameter(Mandatory)][string]$RemoteCommand, [Parameter(Mandatory)][string]$Local, [int]$TimeoutSec = 3600)
    $c = Get-308Context
    $safe = Test-308SafeCommand $RemoteCommand
    if (-not $safe.Safe) { throw "Comando bloqueado ($($safe.Reason)): $RemoteCommand" }
    Write-308Log "exec-out: $RemoteCommand -> $Local"
    switch ($c.Mode) {
        'DryRun'   { return [pscustomobject]@{ ExitCode = 0; TimedOut = $false; StdErr = ''; DryRun = $true } }
        'Simulate' {
            # bytes determinísticos (todos os valores 0..255, incluindo \r \n \x1a) — exercita a preservação binária
            $len = 65536; $buf = [byte[]]::new($len)
            $seed = [System.Text.Encoding]::UTF8.GetBytes($RemoteCommand) | Measure-Object -Sum | Select-Object -ExpandProperty Sum
            for ($i = 0; $i -lt $len; $i++) { $buf[$i] = [byte](($i * 31 + $seed) % 256) }
            [System.IO.File]::WriteAllBytes($Local, $buf)
            return [pscustomobject]@{ ExitCode = 0; TimedOut = $false; StdErr = '' }
        }
    }
    Invoke-308Process -FilePath $c.AdbPath -ArgumentList ((Get-308AdbBaseArgs) + @('exec-out', $RemoteCommand)) -TimeoutSec $TimeoutSec -StdOutFile $Local
}

function Get-308LogcatStreamArgs {
    <# Argumentos FIXOS do adb para o registrador contínuo (somente leitura): [-s <serial>] logcat -v threadtime.
       Nunca -c/-G/-P/-f/-r/-n nem 'shell'. É a única forma de logcat contínuo que o módulo executa. #>
    param([string]$Serial)
    if (-not $PSBoundParameters.ContainsKey('Serial')) { $Serial = if ($script:Ctx) { $script:Ctx.Serial } else { $null } }
    $base = if ($Serial) { @('-s', $Serial) } else { @() }
    return @($base + @('logcat', '-v', 'threadtime'))
}

function Test-308LogcatStreamArgs {
    <# $true somente se os argumentos forem exatamente [-s <serial>] logcat -v threadtime. #>
    param([string[]]$Arguments)
    $a = @($Arguments)
    if ($a.Count -ge 2 -and $a[0] -ceq '-s') {
        if ($a[1] -notmatch '^[A-Za-z0-9_.:\-]{1,64}$') { return $false }
        $a = @(if ($a.Count -gt 2) { $a[2..($a.Count - 1)] })
    }
    return ($a.Count -eq 3 -and $a[0] -ceq 'logcat' -and $a[1] -ceq '-v' -and $a[2] -ceq 'threadtime')
}

function Invoke-308LogcatStream {
    <# Registrador contínuo de logcat NO DISCO DO PC (a guarda de Invoke-308Shell só permite 'logcat -d').
       Executa 'adb [-s serial] logcat -v threadtime' (args fixos, validados), grava linha a linha (redigida por Protect-308Text)
       em <OutDir>\logcat_<HHmmss>_NN.txt, rotaciona ao passar de -MaxBytes e reabre o adb se o processo terminar
       (espera -ReconnectDelaySec; no máximo -MaxReconnects reaberturas no total). Para com Ctrl+C (ou -StopAfterSec > 0). #>
    param(
        [Parameter(Mandatory)][string]$OutDir,
        [int64]$MaxBytes = 20MB,
        [int]$MaxReconnects = 50,
        [int]$ReconnectDelaySec = 5,
        [int]$StopAfterSec = 0
    )
    $c = Get-308Context
    $argv = Get-308LogcatStreamArgs
    if (-not (Test-308LogcatStreamArgs $argv)) { throw 'Invoke-308LogcatStream: argumentos fora do padrão somente leitura' }
    New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
    $stamp = Get-Date -Format 'HHmmss'
    $st = @{ w = $null; bytes = [int64]0; idx = 0; files = @(); lines = [int64]0; total = [int64]0 }
    $enc = [System.Text.UTF8Encoding]::new($false)
    $hdrSim = if ($c.Simulated) { "# SIMULADO — não são dados da central real" } else { $null }
    function Add-LogLine([string]$Text) {
        if (-not $st.w) {
            $st.idx++
            $path = Join-Path $OutDir ('logcat_{0}_{1:D2}.txt' -f $stamp, $st.idx)
            $st.w = [System.IO.StreamWriter]::new($path, $false, $enc); $st.w.AutoFlush = $true
            $st.files += $path; $st.bytes = 0
            if ($hdrSim) { $st.w.WriteLine($hdrSim); $st.bytes += $enc.GetByteCount($hdrSim) + 1 }
        }
        $st.w.WriteLine($Text)
        $n = $enc.GetByteCount($Text) + 1
        $st.bytes += $n; $st.total += $n
        if ($st.bytes -ge $MaxBytes) { $st.w.Dispose(); $st.w = $null }
    }
    $summary = [pscustomobject]@{ Mode = $c.Mode; Files = @(); Lines = [int64]0; Bytes = [int64]0; Reconnects = 0; Reason = $null; Simulated = $c.Simulated }
    Write-308Log ("logcat contínuo: início; adb {0}; rotação {1} bytes; dir {2}" -f ((Get-308AdbBaseArgs) + @('logcat','-v','threadtime') -join ' '), $MaxBytes, $OutDir)
    if ($c.Mode -eq 'DryRun') { $summary.Reason = 'dry-run'; Write-308Log 'logcat contínuo: DryRun, nada executado'; return $summary }
    if ($c.Mode -eq 'Simulate') {
        foreach ($l in @((Get-308SimulatedOutput 'logcat -d -v threadtime') -split "`r?`n" | Where-Object { $_ })) { Add-LogLine $l; $st.lines++ }
        if ($st.w) { $st.w.Dispose() }
        $summary.Files = @($st.files); $summary.Lines = $st.lines; $summary.Bytes = $st.total; $summary.Reason = 'simulate'
        Write-308Log "logcat contínuo: fim (simulado); linhas=$($st.lines) arquivos=$(@($st.files).Count)"
        return $summary
    }
    $deadline = if ($StopAfterSec -gt 0) { (Get-Date).AddSeconds($StopAfterSec) } else { [datetime]::MaxValue }
    $p = $null; $reopens = 0; $reason = 'ctrl-c/encerrado'
    try {
        while ($true) {
            $psi = [System.Diagnostics.ProcessStartInfo]::new($c.AdbPath)
            foreach ($a in $argv) { $psi.ArgumentList.Add($a) }
            $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
            $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
            $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
            $p = [System.Diagnostics.Process]::new(); $p.StartInfo = $psi
            $null = $p.Start()
            $errTask = $p.StandardError.ReadToEndAsync()
            $reader = $p.StandardOutput
            $rt = $reader.ReadLineAsync()
            $timedStop = $false
            while ($true) {
                if ($rt.Wait(500)) {
                    $line = $rt.Result
                    if ($null -eq $line) { break }      # EOF: adb terminou
                    Add-LogLine (Protect-308Text $line); $st.lines++
                    $rt = $reader.ReadLineAsync()
                }
                if ((Get-Date) -ge $deadline) { $timedStop = $true; break }
            }
            if (-not $p.HasExited) { try { $p.Kill($true) } catch {} }
            $null = $p.WaitForExit(3000)
            $errText = ''; try { if ($errTask.Wait(1000)) { $errText = ([string]$errTask.Result).Trim() } } catch {}
            $code = if ($p.HasExited) { $p.ExitCode } else { -1 }
            if ($timedStop) { $reason = 'tempo-limite'; break }
            Write-308Log "logcat contínuo: adb terminou (exit=$code) $errText" 'WARN'
            if ($reopens -ge $MaxReconnects) { $reason = 'limite-de-reconexoes'; Write-308Log "logcat contínuo: limite de $MaxReconnects reaberturas atingido" 'ERROR'; break }
            $reopens++
            Start-Sleep -Seconds $ReconnectDelaySec
            $null = Restore-308Connection
            Add-LogLine ("# --- reabertura {0} em {1} ---" -f $reopens, (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
        }
    } finally {
        if ($p -and -not $p.HasExited) { try { $p.Kill($true) } catch {} }
        if ($st.w) { $st.w.Dispose(); $st.w = $null }
        Write-308Log ("logcat contínuo: fim ({0}); linhas={1} arquivos={2} reaberturas={3}" -f $reason, $st.lines, @($st.files).Count, $reopens)
    }
    $summary.Files = @($st.files); $summary.Lines = $st.lines; $summary.Bytes = $st.total; $summary.Reconnects = $reopens; $summary.Reason = $reason
    return $summary
}

function Save-308Json {
    param([Parameter(Mandatory)]$Object, [Parameter(Mandatory)][string]$Name)
    $c = Get-308Context
    $path = Join-Path $c.SessionDir $Name
    $wrapped = [ordered]@{ simulated = $c.Simulated; mode = $c.Mode; generated = (Get-Date).ToString('s'); data = $Object }
    $wrapped | ConvertTo-Json -Depth 10 | Set-Content -Path $path -Encoding utf8
    Write-308Log "salvo $Name"
    return $path
}

function Save-308Text {
    param([Parameter(Mandatory)][AllowEmptyString()][string]$Text, [Parameter(Mandatory)][string]$Name)
    $c = Get-308Context
    $path = Join-Path $c.SessionDir $Name
    New-Item -ItemType Directory -Force -Path (Split-Path $path -Parent) | Out-Null
    $hdr = if ($c.Simulated) { "# SIMULADO — não são dados da central real`n" } else { '' }
    Set-Content -Path $path -Value ($hdr + $Text) -Encoding utf8
    return $path
}

function Read-308Json([string]$Name) {
    $c = Get-308Context
    $p = Join-Path $c.SessionDir $Name
    if (-not (Test-Path $p)) { return $null }
    Get-Content $p -Raw | ConvertFrom-Json
}

function Get-308FreeBytes([string]$Path) {
    $full = (Resolve-Path $Path).Path
    $drive = [System.IO.DriveInfo]::new([System.IO.Path]::GetPathRoot($full))
    return $drive.AvailableFreeSpace
}

function ConvertFrom-308Partitions {
    <# Interpreta /proc/partitions + listagem by-name. Não presume nomes: tudo vem da saída. #>
    param([string]$ProcPartitions, [string]$ByNameListing, [string]$ByNameDir)
    $blocks = @{}
    foreach ($l in ($ProcPartitions -split "`n")) {
        if ($l -match '^\s*(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s*$') {
            $blocks[$Matches[4]] = [pscustomobject]@{ major = [int]$Matches[1]; minor = [int]$Matches[2]; size_bytes = [int64]$Matches[3] * 1024; dev = $Matches[4] }
        }
    }
    $named = @()
    foreach ($l in ($ByNameListing -split "`n")) {
        if ($l -match '(?<name>[\w\-\.]+)\s+->\s+(?<target>/dev/block/(?<dev>\S+))\s*$') {
            $b = $blocks[$Matches.dev]
            $named += [pscustomobject]@{
                name = $Matches.name; device = $Matches.target; dev = $Matches.dev
                path = if ($ByNameDir) { "$ByNameDir/$($Matches.name)" } else { $null }
                size_bytes = if ($b) { $b.size_bytes } else { $null }
            }
        }
    }
    [pscustomobject]@{ blocks = @($blocks.Values | Sort-Object major, minor); named = $named }
}

function ConvertFrom-308CmdlinePartitions {
    <# 'boot-resource@nanda:env@nandb' -> linhas no formato de 'ls -l by-name' para reaproveitar o parser. #>
    param([Parameter(Mandatory)][string]$Spec)
    $lines = foreach ($item in ($Spec -split ':')) {
        if ($item -match '^(?<n>[\w\-\.]+)@(?<d>[\w]+)$') { "cmdline $($Matches.n) -> /dev/block/$($Matches.d)" }
    }
    return ($lines -join "`n")
}

function Get-308MapHash($PartitionMap) {
    $canon = ($PartitionMap.named | Sort-Object name | ForEach-Object { "$($_.name)|$($_.dev)|$($_.size_bytes)" }) -join "`n"
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $h = $sha.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($canon))
    return (($h | ForEach-Object { $_.ToString('x2') }) -join '').Substring(0, 16)
}

# Só a API pública. Invoke-308Process (executa qualquer binário/adb sem guarda) fica privado.
Export-ModuleMember -Function Initialize-308Session, Get-308Context, Set-308Serial, Write-308Log, Test-308SafeCommand, Test-308RemotePath,
    Protect-308Text, Protect-308Message, Get-308TextHash, Get-308PersonalReason, Resolve-308PartitionMounts, Invoke-308Adb, Test-308DeviceOnline, Restore-308Connection, Invoke-308Shell, Get-308FileHash, Get-308RemoteHash,
    Get-308LocalHashAlgo, Invoke-308Pull, Invoke-308StreamToFile, Save-308Json, Save-308Text, Read-308Json, Get-308FreeBytes, Get-308MapHash,
    ConvertFrom-308Partitions, ConvertFrom-308CmdlinePartitions, ConvertFrom-308LsListing, Get-308RemoteSize, Invoke-308PullSet, Get-308StepVerdict,
    Set-308StepResult, Get-308StepResult, Clear-308StepResult, Get-308LogcatStreamArgs, Test-308LogcatStreamArgs, Invoke-308LogcatStream
