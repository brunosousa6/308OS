<#
.SYNOPSIS  Inventaria e copia arquivos de plataforma: HALs, EGL/Mali, libs NWD/JNI, init*.rc, build.prop,
           configs de áudio/mídia/permissões. Somente leitura; nada de /data pessoal.
#>
[CmdletBinding()]
param([string]$Serial, [switch]$Simulate, [switch]$DryRun, [string]$SessionDir, [int]$TimeoutSec = 120, [switch]$NoPull)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

# diretórios inventariados (listagem completa) — existência é verificada, não presumida
$inventoryDirs = '/system/lib/hw', '/system/lib/egl', '/system/vendor', '/vendor', '/system/etc', '/system/usr/keylayout',
                 '/system/bin', '/system/xbin', '/system/framework', '/system/lib'
# arquivos/padrões copiados
$pullPatterns = @(
    '^/system/build\.prop$', '^/default\.prop$', '^/init.*\.rc$', '^/ueventd.*\.rc$', '^/system/etc/init/.*\.rc$',
    '^/system/lib/hw/.*\.so$', '^/system/lib/egl/.*', '^/system/lib/lib.*(nwd|mcu|can|serial|uart|radio|bt|audio|cedar|mali|hwc|sunxi).*\.so$',
    '^/system/etc/(audio|media|mixer).*\.(xml|conf)$', '^/system/etc/permissions/.*\.xml$', '^/system/usr/keylayout/.*\.kl$',
    '^/system/framework/(framework|services|nwd.*|.*car.*)\.jar$', '^/vendor/.*\.(so|xml|conf|rc)$'
)

$inventory = [ordered]@{}
foreach ($d in $inventoryDirs) {
    $txt = Invoke-308Shell "ls -lR $d 2>/dev/null" -AllowFailure -TimeoutSec 120
    $inventory[$d] = ($txt -split "`n").Count
    Save-308Text $txt ("vendor\ls$($d -replace '/', '_').txt") | Out-Null
}
$rootList = Invoke-308Shell 'ls /' -AllowFailure
$initRc = @($rootList -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '\.rc$|\.prop$' } | ForEach-Object { "/$_" })

# lista recursiva de arquivos (toybox find), filtrada pelos padrões
$files = @()
foreach ($base in '/system/lib', '/system/etc', '/system/usr/keylayout', '/system/framework', '/vendor') {
    $f = Invoke-308Shell "find $base -type f 2>/dev/null" -AllowFailure -TimeoutSec 180
    $files += ($f -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ })
}
$files += '/system/build.prop'
$files += $initRc
$selected = @($files | Select-Object -Unique | Where-Object { $p = $_; $pullPatterns | Where-Object { $p -match $_ } })
Write-Host "Arquivos candidatos: $($selected.Count)"

$manifest = @()
if (-not $NoPull) {
    foreach ($r in $selected) {
        $local = Join-Path $ctx.SessionDir ('vendor_files' + ($r -replace '/', '\'))
        try { $manifest += Invoke-308Pull -Remote $r -Local $local }
        catch {   # um caminho recusado (espaço, metacaractere) ou falha isolada não aborta o passo: fica registrado
            Write-308Log "pull recusado/falhou: $r — $($_.Exception.Message)" 'WARN'
            $manifest += [pscustomobject]@{ remote = $r; local = $local; status = 'refused'; error = (Protect-308Message $_.Exception.Message); simulated = $ctx.Simulated }
        }
    }
}
Save-308Json ([ordered]@{ inventory_line_counts = $inventory; selected = $selected; pulled = $manifest }) 'vendor_files.json' | Out-Null
Write-Host "Copiados: $(@($manifest | Where-Object status -like 'ok*').Count) / $($manifest.Count) (recusados/falhos: $(@($manifest | Where-Object { $_.status -in 'refused','failed' }).Count))"
