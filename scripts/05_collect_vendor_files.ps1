<#
.SYNOPSIS  Inventaria e copia arquivos de plataforma: HALs, EGL/Mali, libs NWD/JNI, init*.rc, build.prop,
           configs de áudio/mídia/permissões. Somente leitura; nada de /data pessoal.
           Status da etapa = verificação de CADA arquivo candidato (existe, tamanho > 0 e == tamanho da listagem `ls -lR` da central,
           nova tentativa em falha), nunca o estado da conexão: ok | recovered | partial | failed | dry-run; 'excluded' = recusado
           pela guarda de caminho, com motivo. Saída: exit 1 se a etapa não for ok/recovered/dry-run.
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 120, [switch]$NoPull)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

# diretórios inventariados (listagem completa) — existência é verificada, não presumida
$inventoryDirs = '/system/lib/hw', '/system/lib/egl', '/system/vendor', '/vendor', '/system/etc', '/system/usr/keylayout',
                 '/system/bin', '/system/xbin', '/system/framework', '/system/lib', '/nwdappconfig'
# arquivos/padrões copiados
$pullPatterns = @(
    '^/system/build\.prop$', '^/default\.prop$', '^/init.*\.rc$', '^/ueventd.*\.rc$', '^/system/etc/init/.*\.rc$',
    '^/system/lib/hw/.*\.so$', '^/system/lib/egl/.*', '^/system/lib/lib.*(nwd|mcu|can|serial|uart|radio|bt|audio|cedar|mali|hwc|sunxi).*\.so$',
    '^/system/etc/(audio|media|mixer).*\.(xml|conf)$', '^/system/etc/permissions/.*\.xml$', '^/system/usr/keylayout/.*\.kl$',
    '^/system/framework/(framework|services|nwd.*|.*car.*)\.jar$', '^/vendor/.*\.(so|xml|conf|rc)$',
    # nwd-re (Fase 1B): framework NWD (NwdManager/NwdKeyManager/NwdUEventObserver/NwdFmManager) vive no código compilado do boot/services;
    # configs da UART e da lista de encerramento (UartConfig.ini, OneClearConfig.xml) ficam na partição carconfig (/nwdappconfig)
    '^/system/framework/arm/boot-(framework|services|nwd.*)\.(oat|art)$', '^/system/framework/oat/arm/(services|nwd.*)\.odex$',
    '^/nwdappconfig/.*\.(ini|xml|conf|cfg|json)$'
)

$inventory = [ordered]@{}
$sizeMap = @{}     # caminho -> tamanho em bytes, das MESMAS listagens `ls -lR` (tamanho esperado de cada arquivo)
foreach ($d in $inventoryDirs) {
    $txt = Invoke-308Shell "ls -lR $d 2>/dev/null" -AllowFailure -TimeoutSec 120
    $inventory[$d] = ($txt -split "`n").Count
    Save-308Text $txt ("vendor\ls$($d -replace '/', '_').txt") | Out-Null
    $m = ConvertFrom-308LsListing $txt
    foreach ($k in $m.Keys) { $sizeMap[$k] = $m[$k] }
}
$rootList = Invoke-308Shell 'ls /' -AllowFailure
$initRc = @($rootList -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '\.rc$|\.prop$' } | ForEach-Object { "/$_" })

# lista recursiva de arquivos (toybox find), filtrada pelos padrões
$files = @()
foreach ($base in '/system/lib', '/system/etc', '/system/usr/keylayout', '/system/framework', '/vendor', '/nwdappconfig') {
    $f = Invoke-308Shell "find $base -type f 2>/dev/null" -AllowFailure -TimeoutSec 180
    $files += ($f -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ })
}
$files += '/system/build.prop'
$files += $initRc
$selected = @($files | Select-Object -Unique | Where-Object { $p = $_; $pullPatterns | Where-Object { $p -match $_ } })
Write-Host "Arquivos candidatos: $($selected.Count)"

$manifest = @()
if (-not $NoPull) {
    $items = @($selected | ForEach-Object {
        $r = $_
        $it = [ordered]@{ remote = $r; local = (Join-Path $ctx.SessionDir ('vendor_files' + ($r -replace '/', '\'))) }
        if ($sizeMap.ContainsKey($r)) { $it.expected_size = $sizeMap[$r]; $it.expected_size_source = 'ls-lR' }
        [pscustomobject]$it
    })
    # guarda de caminho => 'excluded' (com motivo); falha de transferência => nova tentativa, depois 'failed'; nunca aborta o conjunto
    $manifest = @(Invoke-308PullSet -Items $items)
}
$verdict = if ($NoPull) { $v = Get-308StepVerdict -Scope 'vendor_files'; $v.note = '-NoPull: somente inventário, nada copiado'; $v }
           else { Get-308StepVerdict -Records $manifest -Expected $selected -Scope 'vendor_files' }
Set-308StepResult $verdict
Save-308Json ([ordered]@{ inventory_line_counts = $inventory; selected = $selected; pulled = $manifest; step_result = $verdict }) 'vendor_files.json' | Out-Null
Write-Host "Copiados verificados: $($verdict.ok + $verdict.recovered) / $($selected.Count) (recuperados após nova tentativa: $($verdict.recovered); sem verificação: $($verdict.partial); falhos: $($verdict.failed); excluídos pela guarda: $($verdict.excluded))"
foreach ($pr in $verdict.problems) { Write-Warning "  $($pr.status): $($pr.remote) — $($pr.reason)" }
Write-Host "Etapa vendor: $($verdict.status)"
if ($verdict.status -notin 'ok', 'recovered', 'dry-run') { exit 1 }
