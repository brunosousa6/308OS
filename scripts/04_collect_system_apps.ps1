<#
.SYNOPSIS  Lista pacotes, coleta dumpsys dos pacotes de interesse e copia os APKs de SISTEMA relevantes
           (NWD, launcher, configurações). APKs de terceiros são só listados (não copiados).
           Status da etapa = verificação de CADA APK alvo (tamanho > 0 e == `ls -l` da central, hash remoto quando existir,
           nova tentativa em falha): ok | recovered | partial | failed | dry-run; 'excluded' = caminho recusado pela guarda.
           Saída: exit 1 se a etapa não for ok/recovered/dry-run.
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
        $item = [ordered]@{ remote = $t.apk; local = $local }
        if ($mode -eq 'Live' -and (Test-308RemotePath $t.apk)) {
            $sz = Get-308RemoteSize $t.apk       # tamanho esperado independente do adb pull (ls -l na central)
            if ($sz -ge 0) { $item.expected_size = $sz; $item.expected_size_source = 'ls-l' }
        }
        $rec.pull = @(Invoke-308PullSet -Items @([pscustomobject]$item) -VerifyRemote)[0]
        if ($rec.pull.status -notin 'excluded') {
            # .odex/.oat ao lado do APK (frequente em /system/app/<X>/oat/arm/) — listados para coleta posterior
            $dirOfApk = $t.apk.Substring(0, $t.apk.LastIndexOf('/'))
            $rec.dir_listing = (Invoke-308Shell "ls -lR $dirOfApk" -AllowFailure)
        }
    }
    $manifest += [pscustomobject]$rec
}
$pulls = @($manifest | Where-Object { $_.pull } | ForEach-Object { $_.pull })
$verdict = if ($NoPull) { $v = Get-308StepVerdict -Scope 'apks'; $v.note = '-NoPull: somente inventário, nenhum APK copiado'; $v }
           else { Get-308StepVerdict -Records $pulls -Expected @($targets | ForEach-Object { $_.apk }) -Scope 'apks' }
Set-308StepResult $verdict
Save-308Json ([ordered]@{ system = $sys; third_party = $third; home = $homeAct.Trim(); collected = $manifest; step_result = $verdict }) 'packages.json' | Out-Null
Write-Host "APKs copiados e verificados: $($verdict.ok + $verdict.recovered) / $($targets.Count) (recuperados após nova tentativa: $($verdict.recovered); sem verificação: $($verdict.partial); falhos: $($verdict.failed); excluídos pela guarda: $($verdict.excluded))"
foreach ($pr in $verdict.problems) { Write-Warning "  $($pr.status): $($pr.remote) — $($pr.reason)" }
Write-Host "Etapa apps: $($verdict.status)"
if ($verdict.status -notin 'ok', 'recovered', 'dry-run') { exit 1 }
