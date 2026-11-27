<#
.SYNOPSIS  Lista pacotes, coleta dumpsys dos pacotes de interesse e copia os APKs de SISTEMA relevantes
           (NWD, launcher, configurações). APKs de terceiros são só listados (não copiados).
#>
[CmdletBinding()]
param(
    [string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 120,
    [string[]]$IncludePattern = @('^com\.nwd\.', '^com\.bt\.', '^com\.android\.car\.', '^com\.android\.launcher$', '^com\.android\.settings$'),
    [switch]$NoPull
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

function ConvertFrom-PmList([string]$t) {
    @($t -split "`n" | Where-Object { $_ -match '^package:(?<p>/.+\.apk)=(?<n>[\w\.]+)\s*$' } | ForEach-Object {
        [pscustomobject]@{ package = $Matches.n; apk = $Matches.p }
    })
}
$sys   = ConvertFrom-PmList (Invoke-308Shell 'pm list packages -f -s')
$third = ConvertFrom-PmList (Invoke-308Shell 'pm list packages -f -3')
$homeAct = Invoke-308Shell 'cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN' -AllowFailure

$targets = @($sys | Where-Object { $n = $_.package; $IncludePattern | Where-Object { $n -match $_ } })
Write-Host "Pacotes de sistema: $($sys.Count) | terceiros: $($third.Count) | alvo: $($targets.Count)"

$manifest = @()
$apkDir = Join-Path $ctx.SessionDir 'apks'
foreach ($t in $targets) {
    $dump = Invoke-308Shell "dumpsys package $($t.package)" -AllowFailure -TimeoutSec 60
    Save-308Text $dump "packages\dumpsys_$($t.package).txt" | Out-Null
    $ver = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { $null }
    $rec = [ordered]@{ package = $t.package; apk = $t.apk; versionName = $ver; pull = $null }
    if (-not $NoPull) {
        $local = Join-Path $apkDir ("$($t.package).apk")
        $rec.pull = Invoke-308Pull -Remote $t.apk -Local $local -VerifyRemote
        # .odex/.oat ao lado do APK (frequente em /system/app/<X>/oat/arm/) — listados para coleta posterior
        $dirOfApk = $t.apk.Substring(0, $t.apk.LastIndexOf('/'))
        $rec.dir_listing = (Invoke-308Shell "ls -lR $dirOfApk" -AllowFailure)
    }
    $manifest += [pscustomobject]$rec
}
Save-308Json ([ordered]@{ system = $sys; third_party = $third; home = $homeAct.Trim(); collected = $manifest }) 'packages.json' | Out-Null
$ok = @($manifest | Where-Object { $_.pull -and $_.pull.status -like 'ok*' }).Count
Write-Host "APKs copiados: $ok / $($manifest.Count)"
