<#
.SYNOPSIS
  PLANO dos lotes da ROM enxuta (spec 2026-12-02): mostra o que seria desativado em cada lote, a medição antes/depois e a reversão.

.DESCRIPTION
  NÃO executa nada na central: só -Simulate ou -DryRun. O modo real é recusado de propósito, porque a guarda (Adb308)
  bloqueia `pm disable` e a liberação exige lista aprovada pelo usuário e ajuste auditado da guarda.
  A lista é fechada; pacote protegido (toolkit/rombuilder.py, PROTECTED) faz o script falhar.

.EXAMPLE
  pwsh scripts/13_lotes_enxutos.ps1 -DryRun
  pwsh scripts/13_lotes_enxutos.ps1 -Simulate -Lote 2 -OutDir C:\temp\lotes
#>
[CmdletBinding()]
param([int]$Lote = 0, [string]$OutDir, [switch]$Simulate, [switch]$DryRun)
$ErrorActionPreference = 'Stop'
if (-not ($Simulate -or $DryRun)) { throw 'Modo real recusado: só -Simulate ou -DryRun (exige lista aprovada e ajuste auditado da guarda).' }
$Root = Split-Path -Parent $PSScriptRoot

# alvo = pacote inteiro ou componente (pacote/.Classe). 'evidencia' diz de onde veio o nome; o efeito é NÃO VERIFICADO.
$Lotes = @(
  [ordered]@{ id = 1; nome = 'HUR sem iniciar no boot'; alvos = @('gb.xxy.hr/.TransporterService')
    evidencia = 'session_20261129_122525 (BOOT_COMPLETED/QUICKBOOT_POWERON)'
    nota = 'NÃO impede a abertura pelo cabo: o filtro USB_DEVICE_ATTACHED fica na MainActivity do HUR. Ver antes a opção de início automático dentro do HUR.' }
  [ordered]@{ id = 2; nome = 'YouTube e Chrome'; alvos = @('com.google.android.youtube', 'com.android.chrome')
    evidencia = 'nomes padrão do Google; confirmar com pm list packages na visita'; nota = 'Play, gms e teclado ficam.' }
  [ordered]@{ id = 3; nome = 'NWD comercial'; alvos = @('com.nwd.carad.service', 'com.nwd.carstore.service', 'com.nwd.guidebookskin')
    evidencia = 'docs/diagnostico_inicial.md'; nota = 'dvd/tv/360 ficam fora até confirmar os nomes.' }
  [ordered]@{ id = 4; nome = 'Launcher NWD'; alvos = @('com.android.launcher')
    evidencia = 'análise estática (jadx com.android.launcher)'; nota = 'Último. Só com o 308 OS como HOME e a volta testada.' }
)
$src = Get-Content (Join-Path $Root 'toolkit/rombuilder.py') -Raw
$block = [regex]::Match($src, 'PROTECTED = \{(.*?)\}', 'Singleline').Groups[1].Value
$protected = @([regex]::Matches($block, '"([a-z][\w.]+)"') | ForEach-Object { $_.Groups[1].Value })
if ($protected.Count -lt 10) { throw 'Lista PROTECTED não lida; abortado.' }

$sel = @($Lotes | Where-Object { $Lote -eq 0 -or $_.id -eq $Lote })
if (-not $sel.Count) { throw "Lote $Lote não existe." }
$plan = foreach ($l in $sel) {
  foreach ($a in $l.alvos) { if ($protected -contains ($a -split '/')[0]) { throw "Alvo protegido na lista: $a" } }
  [ordered]@{
    lote = $l.id; nome = $l.nome; evidencia = $l.evidencia; nota = $l.nota
    antes = @('pm list packages -d', 'cat /proc/meminfo', 'dumpsys meminfo')
    desativar = @($l.alvos | ForEach-Object { if ($_ -match '/') { "pm disable $_" } else { "pm disable-user --user 0 $_" } })
    conferir = @('ré', 'volante', 'volume', 'música BT', 'rádio', 'desligar pela ignição')
    reverter = @($l.alvos | ForEach-Object { "pm enable $_" })
  }
}
$out = [ordered]@{ tool = 'scripts/13_lotes_enxutos.ps1'; mode = $(if ($Simulate) { 'Simulate' } else { 'DryRun' }); simulated = $true; executado = $false; lotes = @($plan) }
if ($OutDir) {
  New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
  $out | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $OutDir 'plano_lotes.json') -Encoding utf8
}
Write-Host 'SIMULADO: nenhum comando foi enviado.'
foreach ($p in $plan) {
  Write-Host ("Lote {0}: {1}`n  {2}" -f $p.lote, $p.nome, $p.nota)
  $p.desativar | ForEach-Object { Write-Host "  - $_" }
  $p.reverter | ForEach-Object { Write-Host "  volta: $_" }
}
