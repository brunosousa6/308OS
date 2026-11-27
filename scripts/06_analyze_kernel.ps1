<#
.SYNOPSIS  Kernel, módulos, config, UARTs (candidatas a MCU), SELinux, device tree. Somente leitura.
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 60)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

$cmds = [ordered]@{
    version     = 'cat /proc/version'
    uname       = 'uname -a'
    modules     = 'cat /proc/modules'
    cmdline     = 'cat /proc/cmdline'
    tty_drivers = 'cat /proc/tty/drivers'
    dev_tty     = 'ls /dev/tty* 2>/dev/null'
    config_gz   = 'ls -l /proc/config.gz 2>/dev/null'
    devicetree  = 'ls /proc/device-tree 2>/dev/null'
    selinux     = 'getenforce 2>/dev/null'
    dmesg       = 'dmesg 2>/dev/null'
    input_devs  = 'cat /proc/bus/input/devices 2>/dev/null'
    sys_tty     = 'ls -l /sys/class/tty 2>/dev/null'
}
$out = [ordered]@{}
foreach ($k in $cmds.Keys) {
    $out[$k] = Invoke-308Shell $cmds[$k] -AllowFailure -TimeoutSec 90
    Save-308Text $out[$k] "kernel\$k.txt" | Out-Null
}
$cfg = $null
if ($out.config_gz -match '/proc/config\.gz') {
    $cfg = Invoke-308Pull -Remote '/proc/config.gz' -Local (Join-Path $ctx.SessionDir 'kernel\config.gz')
    Set-308StepResult (Get-308StepVerdict -Records @($cfg) -Expected @('/proc/config.gz') -Scope 'kernel_config_gz')   # falha da cópia não vira 'ok'
}
$kver = if ($out.version -match 'Linux version (\S+)') { $Matches[1] } else { $null }
$uarts = @($out.dev_tty -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '^/dev/tty(S|HS|MT|AMA|USB|ACM)\d+' })
$consoleTty = if ($out.cmdline -match 'console=(tty\w+)') { $Matches[1] } else { $null }
$summary = [ordered]@{
    kernel_version = $kver
    kernel_major_minor = if ($kver -match '^(\d+\.\d+)') { $Matches[1] } else { $null }
    modules = @($out.modules -split "`n" | Where-Object { $_ } | ForEach-Object { ($_ -split '\s+')[0] })
    uarts = $uarts
    console_tty = $consoleTty
    uart_candidates_for_mcu = @($uarts | Where-Object { $_ -notmatch [regex]::Escape("/dev/$consoleTty") })
    selinux = $out.selinux.Trim()
    has_config_gz = [bool]$cfg
    has_device_tree = [bool]$out.devicetree.Trim()
    note = 'UARTs candidatas são HIPÓTESE; o dispositivo real do MCU é confirmado só pelos serviços NWD (lsof/strace - fase futura).'
}
Save-308Json $summary 'kernel.json' | Out-Null
Write-Host ("Kernel {0} | UARTs: {1} | SELinux: {2}" -f $kver, ($uarts -join ','), $summary.selinux)
