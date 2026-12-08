<#
.SYNOPSIS  Registrador de campo (áudio / computador de bordo). Somente leitura; grava no DISCO DO PC.
  A guarda só permite 'logcat -d' (buffer curto). Este procedimento dedicado mantém:
    * modo contínuo: 'adb [-s serial] logcat -v threadtime' (args fixos) -> <SessionDir>\logcat\logcat_<HHmmss>_NN.txt,
      rotação por tamanho (-MaxMB), reabertura se o adb cair (-ReconnectDelaySec / -MaxReconnects), para com Ctrl+C;
    * -Snapshot <rotulo>: despejos pela guarda (dumpsys audio / media.audio_flinger / media.audio_policy / media_session,
      logcat -d, ps) em <SessionDir>\audio\<HHmmss>_<rotulo>_*.txt. Rodar a cada troca de fonte (AA/FM/BT/player).
  Nunca usa -c/-G/-P/-f/-r/-n nem 'shell' no modo contínuo. Não provoca eventos no carro.
  Serial 'emulator-*' só com -Lab (e com -Lab só 'emulator-<número>'); em Live o -Serial é obrigatório.
.EXAMPLE  pwsh scripts/15_field_logger.ps1 -Serial 10.0.0.2:5555
.EXAMPLE  pwsh scripts/15_field_logger.ps1 -Serial 10.0.0.2:5555 -Snapshot fm_para_bt
.EXAMPLE  pwsh scripts/15_field_logger.ps1 -Simulate -Snapshot teste
#>
[CmdletBinding()]
param(
    [string]$Serial,
    [string]$SessionDir,
    [ValidateRange(1,2048)][int]$MaxMB = 20,
    [switch]$Simulate, [switch]$DryRun,
    [switch]$Lab,                                    # permite emulator-<n> (laboratório); sem -Lab o emulador é recusado
    [ValidatePattern('^[A-Za-z0-9_\-]{1,40}$')][string]$Snapshot,
    [int]$TimeoutSec = 120,
    [ValidateRange(0,3600)][int]$ReconnectDelaySec = 5,
    [ValidateRange(0,100000)][int]$MaxReconnects = 50,
    [ValidateRange(0,604800)][int]$StopAfterSec = 0  # 0 = até Ctrl+C
)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'lib\Adb308.psm1')
$mode = if ($Simulate) { 'Simulate' } elseif ($DryRun) { 'DryRun' } else { 'Live' }

# --- validação do serial (antes de qualquer sessão/adb)
if ($mode -eq 'Live' -and -not $Serial) { throw '-Serial é obrigatório em modo Live (nenhuma auto-detecção: evita gravar do dispositivo errado)' }
if ($Serial) {
    if ($Serial -notmatch '^[A-Za-z0-9_.:\-]{1,64}$') { throw 'Serial inválido (caracteres fora de A-Z a-z 0-9 _ . : -)' }
    $isEmu = $Serial -match '^emulator-'
    if ($isEmu -and -not $Lab) { throw 'Serial emulator-* recusado: use -Lab para o emulador de laboratório' }
    if ($Lab -and $Serial -notmatch '^emulator-\d+$') { throw 'Com -Lab só é aceito serial no formato emulator-<número>' }
}

if (-not $SessionDir) {
    $suffix = if ($mode -eq 'Live') { '' } else { '_' + $mode.ToLower() }   # Simulate/DryRun nunca compartilham pasta com dados reais
    $SessionDir = Join-Path (Split-Path $PSScriptRoot -Parent) ("diagnostics\session_audio_bordo_{0}{1}" -f (Get-Date -Format 'yyyyMMdd'), $suffix)
}
$ctx = Initialize-308Session -Mode $mode -Serial $Serial -SessionDir $SessionDir -TimeoutSec $TimeoutSec

if ($mode -eq 'Live' -and -not (Test-308DeviceOnline)) { Write-308Log 'Central/dispositivo não está no estado device' 'ERROR'; exit 4 }

if ($Snapshot) {
    $stamp = Get-Date -Format 'HHmmss'
    $items = [ordered]@{
        audio        = 'dumpsys audio'
        flinger      = 'dumpsys media.audio_flinger'
        policy       = 'dumpsys media.audio_policy'
        media_session = 'dumpsys media_session'
        logcat       = 'logcat -d -v threadtime'
        ps           = 'ps'     # Android 7.1 (toolbox): 'ps -A' dá "bad pid '-A'"; sem argumentos já lista tudo
    }
    Write-308Log "Snapshot '$Snapshot' (HHmmss=$stamp)"
    foreach ($k in $items.Keys) {
        $txt = Invoke-308Shell $items[$k] -AllowFailure -TimeoutSec $TimeoutSec
        $f = Save-308Text $txt ("audio\{0}_{1}_{2}.txt" -f $stamp, $Snapshot, $k)
        $n = @($txt -split "`n" | Where-Object { $_ }).Count
        if ($mode -eq 'Live' -and $n -eq 0) { Write-308Log "Snapshot '$Snapshot': '$($items[$k])' sem saída" 'WARN' }
        Write-Host ("  {0,-14} {1,6} linhas  {2}" -f $k, $n, (Split-Path $f -Leaf))
    }
    Write-Host "Snapshot '$Snapshot' gravado em $(Join-Path $ctx.SessionDir 'audio')"
    return
}

$outDir = Join-Path $ctx.SessionDir 'logcat'
if ($mode -eq 'Live') {
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $free = Get-308FreeBytes $outDir
    if ($free -lt 1GB) { Write-308Log ("Pouco espaço livre no disco do PC: {0:N0} MB" -f ($free / 1MB)) 'WARN' }
    Write-Host 'Registrando logcat (somente leitura) no disco do PC. Ctrl+C para encerrar.' -ForegroundColor Cyan
}
$res = Invoke-308LogcatStream -OutDir $outDir -MaxBytes ([int64]$MaxMB * 1MB) -MaxReconnects $MaxReconnects -ReconnectDelaySec $ReconnectDelaySec -StopAfterSec $StopAfterSec
Write-Host ("Logger: modo={0} arquivos={1} linhas={2} reaberturas={3} motivo={4}" -f $res.Mode, @($res.Files).Count, $res.Lines, $res.Reconnects, $res.Reason)
Write-Output $ctx.SessionDir
