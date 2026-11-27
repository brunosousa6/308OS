<#
.SYNOPSIS  Conecta à central (Wi-Fi ou USB), valida modelo e root. Somente leitura.
.EXAMPLE   pwsh scripts/01_connect.ps1 -Ip 10.218.76.34
.EXAMPLE   pwsh scripts/01_connect.ps1 -Simulate
#>
[CmdletBinding()]
param(
    [string]$Ip,
    [ValidateRange(1,65535)][int]$Port = 5555,
    [string]$Serial,                 # USB: serial do 'adb devices'
    [switch]$Simulate, [switch]$DryRun,
    [string]$SessionDir, [int]$TimeoutSec = 30, [int]$ConnectAttempts = 4
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -SessionDir $SessionDir -TimeoutSec $TimeoutSec

if ($Ip) {
    # exige 4 octetos decimais sem zeros à esquerda (TryParse aceitaria '10.1', '0x7f.1', '010.1.1.1')
    $oct = '(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)'
    $parsed = $null
    if ($Ip -notmatch "^$oct(\.$oct){3}$" -or -not [System.Net.IPAddress]::TryParse($Ip, [ref]$parsed) -or $parsed.AddressFamily -ne 'InterNetwork') { throw 'IP inválido: informe IPv4 com 4 octetos decimais (ex.: 10.0.0.2)' }
    $Ip = $parsed.ToString()
}
$result = [ordered]@{ ip = $(if ($Ip) { '<IP>' } else { $null }); port = $Port; serial_redacted = $true; serial = $null; tcp_ok = $null; state = $null; model_ok = $null; root = $null; device = $null; sdk = $null; attempts = 0 }

if ($Ip) {
    $target = "${Ip}:$Port"
    if ($mode -eq 'Live') {
        $tcp = Test-NetConnection -ComputerName $Ip -Port $Port -WarningAction SilentlyContinue -InformationLevel Quiet
        $result.tcp_ok = [bool]$tcp
        if (-not $tcp) { Write-308Log "Porta $Port fechada/inacessível em $Ip" 'ERROR'; Save-308Json $result 'connection.json' | Out-Null; exit 2 }
    } else { $result.tcp_ok = $true }
    $null = Invoke-308Adb -Arguments @('start-server')
    for ($i = 1; $i -le $ConnectAttempts; $i++) {
        $result.attempts = $i
        $r = Invoke-308Adb -Arguments @('connect', $target) -TimeoutSec 20
        Set-308Serial $(if ($mode -eq 'Simulate') { 'SIM-' + $target } else { $target })
        if (Test-308DeviceOnline) { break }
        Write-308Log "tentativa ${i}: estado não 'device' ($($r.StdOut.Trim()))" 'WARN'
        $null = Invoke-308Adb -Arguments @('disconnect', $target) -TimeoutSec 10
        Start-Sleep -Seconds ([math]::Min(2 * $i, 8))
    }
} elseif ($Serial) {
    Set-308Serial $Serial
} else {
    $list = (Invoke-308Adb -Arguments @('devices', '-l')).StdOut
    $devs = @($list -split "`n" | Where-Object { $_ -match '^\S+\s+device\b' })
    if ($devs.Count -ne 1) { Write-308Log "Esperado 1 dispositivo, encontrados $($devs.Count). Use -Ip ou -Serial." 'ERROR'; exit 3 }
    Set-308Serial ($devs[0] -split '\s+')[0]
}

$result.serial = if ((Get-308Context).Serial) { '<SERIAL>' } else { $null }   # o real fica só na memória do contexto
$result.state = if (Test-308DeviceOnline) { 'device' } else { 'offline' }
if ($result.state -ne 'device' -and $mode -eq 'Live') { Save-308Json $result 'connection.json' | Out-Null; Write-308Log 'Central não está no estado device' 'ERROR'; exit 4 }

$result.device = (Invoke-308Shell 'getprop ro.product.device').Trim()
$result.sdk    = (Invoke-308Shell 'getprop ro.build.version.sdk').Trim()
$idOut = Invoke-308Shell 'id'
$result.root = $idOut -match 'uid=0\('
$result.model_ok = ($result.device -eq 't3-k2001-nwd')
if ($mode -ne 'DryRun' -and -not $result.model_ok) { Write-308Log "ATENÇÃO: dispositivo '$($result.device)' difere de t3-k2001-nwd — revise antes de seguir" 'WARN' }

Save-308Json $result 'connection.json' | Out-Null
Write-Host ("Conexão: estado={0} device={1} sdk={2} root={3}" -f $result.state, $result.device, $result.sdk, $result.root)
Write-Output $ctx.SessionDir
