<#
.SYNOPSIS
  Simula a ROM 308 OS no EMULADOR: cria o AVD "os308_t3_71" (Android 7.1 / API 25 x86_64, 1024x600, 160 dpi, 2 GB)
  e aplica nele a MESMA receita da ROM (rom/*.json): add_app -> /system/priv-app ou /system/app; set_prop -> /system/build.prop.

.DESCRIPTION
  Só emulador. Recusa qualquer alvo cujo serial não seja "emulator-*" ou cujo ro.product.device/ro.hardware lembre a central
  (k2001, t3, sun8i). Nunca usa o IP da central. Fora do guard Adb308 de propósito: aquele guard é para a central.

.EXAMPLE
  pwsh scripts/avd_rom_sim.ps1 -Create            # cria o AVD (uma vez)
  pwsh scripts/avd_rom_sim.ps1 -Start             # sobe o emulador com /system gravável e espera o boot
  pwsh scripts/avd_rom_sim.ps1 -Apply             # aplica rom/308os-7.1-alpha.json e reinicia
  pwsh scripts/avd_rom_sim.ps1 -Check             # confere: priv-app, permissões privilegiadas, propriedades
  pwsh scripts/avd_rom_sim.ps1 -Apply -Recipe rom/outra.json -DryRun
#>
[CmdletBinding()]
param(
  [switch]$Create, [switch]$Start, [switch]$Apply, [switch]$Check, [switch]$Capture, [switch]$DryRun,
  [string]$Recipe = 'rom/308os-7.1-alpha.json',
  [string]$Avd = 'os308_t3_71',
  [string]$Serial,
  [string]$Output,
  [ValidatePattern('^UI-(0[1-9]|1[0-9]|20)$')][string]$VisualCase,
  [ValidatePattern('^[a-z]+$')][string]$Variant,
  # Porta do console do emulador. 5554-5585 ficam dentro das faixas que o Windows reserva para o WSL/Hyper-V
  # (netsh interface ipv4 show excludedportrange): 5676 é a última porta par aceita fora delas (2026-11-30).
  [int]$Port = 5676
)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$Adb = Join-Path $Sdk 'platform-tools\adb.exe'
$Emu = Join-Path $Sdk 'emulator\emulator.exe'
$AvdMgr = Join-Path $Sdk 'cmdline-tools\latest\bin\avdmanager.bat'
$Image = 'system-images;android-25;google_apis;x86_64'

if ($Port % 2 -ne 0 -or $Port -lt 5554 -or $Port -gt 5682) { throw "porta $Port inválida (par, 5554-5682)" }
$script:CaptureSerialProvided = $PSBoundParameters.ContainsKey('Serial')
$script:RequestedSerial = $Serial
$Serial = "emulator-$Port"   # o emulador se registra sozinho no adb local; nunca adb connect, nunca o IP da central
if ($Capture -and ($Create -or $Start -or $Apply -or $Check -or $DryRun)) { throw '-Capture é uma operação isolada; não combinar com outras operações ou -DryRun' }
if (($VisualCase -or $Variant) -and -not $Capture) { throw '-VisualCase e -Variant exigem -Capture' }
if ($Variant -and -not $VisualCase) { throw '-Variant exige -VisualCase' }
function Connect-Emu { }   # mantido por compatibilidade; nada a fazer com serial emulator-*

function Invoke-Emu([string[]]$a) {
  if ($DryRun) { Write-Host "[dry-run] adb -s $Serial $($a -join ' ')"; return '' }
  $out = & $Adb -s $Serial @a 2>&1 | Out-String
  if ($LASTEXITCODE -ne 0) { throw "adb $($a -join ' ') falhou: $out" }
  return $out.Trim()
}
function Test-EmulatorSerial([string]$Candidate, [int]$ExpectedPort) {
  if ($Candidate -notmatch '^emulator-(?<serialPort>\d{4})$') { return $false }
  $candidatePort = [int]$Matches.serialPort
  return ($candidatePort -ge 5554 -and $candidatePort -le 5682 -and $candidatePort % 2 -eq 0 -and $candidatePort -eq $ExpectedPort)
}
function Test-CaptureApi([string]$Sdk) { return ($Sdk -eq '25') }
function Assert-Emulator {
  if ($Capture -and -not $script:CaptureSerialProvided) { throw '-Capture exige -Serial explícito' }
  if ($script:CaptureSerialProvided -and -not (Test-EmulatorSerial $script:RequestedSerial $Port)) { throw 'recusado: serial explícito deve corresponder a emulator-<porta par 5554-5682>' }
  if ($DryRun) { return }
  foreach ($prop in 'ro.product.device','ro.hardware') {
    $value = (& $Adb -s $Serial shell getprop $prop 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not $value) { throw "recusado: $prop ausente/inconclusivo" }
    if ($value -match 'k2001|t3-|sun8i') { throw "recusado: alvo parece a central ($prop=$value)" }
  }
  $qemu = (& $Adb -s $Serial shell getprop ro.kernel.qemu 2>&1 | Out-String).Trim()
  if ($LASTEXITCODE -ne 0 -or $qemu -ne '1') { throw "recusado: ro.kernel.qemu não confirma emulador ($qemu)" }
  if ($Capture) {
    $sdk = (& $Adb -s $Serial shell getprop ro.build.version.sdk 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not (Test-CaptureApi $sdk)) { throw "recusado: captura exige API 25 (SDK=$sdk)" }
    $size = Invoke-Emu @('shell', 'wm', 'size')
    $density = Invoke-Emu @('shell', 'wm', 'density')
    if ($size -notmatch '(?m)^(?:Physical|Override) size: 1024x600\s*$' -or
        $density -notmatch '(?m)^(?:Physical|Override) density: 160\s*$' -or
        $size -match '(?m)^Override size: (?!1024x600\s*$)' -or
        $density -match '(?m)^Override density: (?!160\s*$)') {
      throw "recusado: captura exige 1024x600 a 160 dpi ($size; $density)"
    }
  }
}
function Resolve-CapturePath([string]$RootPath, [string]$RelativePath) {
  if ([IO.Path]::IsPathRooted($RelativePath)) { throw 'destino recusado: caminho deve ser relativo ao projeto' }
  $dest = [IO.Path]::GetFullPath((Join-Path $RootPath $RelativePath))
  $underCaptureRoot = foreach ($name in 'ui_v3', 'ui_v4') {
    $captureRoot = [IO.Path]::GetFullPath((Join-Path $RootPath "diagnostics/$name"))
    if ($dest.StartsWith($captureRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { $true }
  }
  if (-not $underCaptureRoot -or [IO.Path]::GetExtension($dest) -cne '.png') { throw 'destino recusado: use PNG abaixo de diagnostics/ui_v3/ ou diagnostics/ui_v4/' }
  return $dest
}
function Get-PngInfo([byte[]]$Bytes) {
  $sig = [byte[]](137,80,78,71,13,10,26,10)
  if ($Bytes.Length -lt 24 -or [BitConverter]::ToString($Bytes, 0, 8) -cne [BitConverter]::ToString($sig)) { throw 'captura inválida: assinatura PNG ausente' }
  if ([Text.Encoding]::ASCII.GetString($Bytes, 12, 4) -ne 'IHDR') { throw 'captura inválida: IHDR ausente' }
  $w = [uint32]([uint32]$Bytes[16] * 16777216 + [uint32]$Bytes[17] * 65536 + [uint32]$Bytes[18] * 256 + [uint32]$Bytes[19])
  $h = [uint32]([uint32]$Bytes[20] * 16777216 + [uint32]$Bytes[21] * 65536 + [uint32]$Bytes[22] * 256 + [uint32]$Bytes[23])
  if (-not $w -or -not $h -or $w -gt 8192 -or $h -gt 8192) { throw 'captura inválida: dimensões PNG fora do limite' }
  [pscustomobject]@{ Width = $w; Height = $h }
}
function Wait-Boot {
  if ($DryRun) { return }
  for ($i = 0; $i -lt 120; $i++) {
    Connect-Emu
    if ((& $Adb -s $Serial shell getprop sys.boot_completed 2>$null) -match '1') { return }
    Start-Sleep -Seconds 2
  }
  throw 'emulador não terminou o boot em 4 min'
}

if ($Create) {
  $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
  'no' | & $AvdMgr create avd -n $Avd -k $Image --force | Out-Host
  $cfg = Join-Path $env:USERPROFILE ".android\avd\$Avd.avd\config.ini"
  $set = [ordered]@{
    'hw.lcd.width' = '1024'; 'hw.lcd.height' = '600'; 'hw.lcd.density' = '160'; 'hw.ramSize' = '2048'
    'hw.keyboard' = 'yes'; 'hw.gpu.enabled' = 'yes'; 'hw.gpu.mode' = 'auto'; 'disk.dataPartition.size' = '4G'
    'hw.initialOrientation' = 'landscape'; 'showDeviceFrame' = 'no'
  }
  $lines = Get-Content $cfg | Where-Object { $k = ($_ -split '=', 2)[0].Trim(); -not $set.Contains($k) }
  $lines += $set.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }
  Set-Content -Path $cfg -Value $lines -Encoding ascii
  Write-Host "AVD $Avd criado (API 25 x86_64, 1024x600@160, 2 GB)."
}

if ($Start) {
  # -no-window: a sessão do agente não tem área de trabalho; para ver a tela use scrcpy ou rode sem -no-window à mão.
  Start-Process -FilePath $Emu -WindowStyle Hidden -ArgumentList @('-avd', $Avd, '-port', "$Port", '-writable-system', '-no-snapshot',
    '-no-boot-anim', '-no-audio', '-no-window', '-gpu', 'swiftshader_indirect') | Out-Null
  Start-Sleep -Seconds 15
  Wait-Boot; Assert-Emulator
  Write-Host 'Emulador pronto (/system gravável nesta sessão).'
}

if ($Apply) {
  Connect-Emu
  $r = Get-Content (Join-Path $Root $Recipe) -Raw | ConvertFrom-Json
  Assert-Emulator
  Invoke-Emu @('root') | Out-Null; Start-Sleep -Seconds 3; Connect-Emu; Start-Sleep -Seconds 2
  Invoke-Emu @('remount') | Out-Host
  $tmp = Join-Path ([IO.Path]::GetTempPath()) "308os_buildprop_$PID.txt"
  Invoke-Emu @('pull', '/system/build.prop', $tmp) | Out-Null
  $props = [Collections.Generic.List[string]]::new()
  if (-not $DryRun) { foreach ($l in (Get-Content $tmp)) { $props.Add($l) } }
  foreach ($op in $r.operations) {
    switch ($op.op) {
      'add_app' {
        $dir = if ($op.priv) { "/system/priv-app/$($op.name)" } else { "/system/app/$($op.name)" }
        Invoke-Emu @('shell', "mkdir -p $dir && chmod 0755 $dir") | Out-Null
        Invoke-Emu @('push', (Join-Path $Root $op.src), "$dir/$($op.name).apk") | Out-Null
        Invoke-Emu @('shell', "chmod 0644 $dir/$($op.name).apk && chown root:root $dir/$($op.name).apk") | Out-Null
        Write-Host "add_app  $dir/$($op.name).apk"
      }
      'set_prop' {
        if (-not $DryRun) {
          $i = $props.FindIndex({ param($l) $l -like "$($op.key)=*" })
          if ($i -ge 0) { $props[$i] = "$($op.key)=$($op.value)" } else { $props.Add("$($op.key)=$($op.value)") }
        }
        Write-Host "set_prop $($op.key)=$($op.value)"
      }
      'add_file' {
        if ($op.optional) { Write-Host "add_file opcional ignorado: $($op.id)"; break }
        if ($op.to -notmatch '^system/etc/[A-Za-z0-9._-]+$') { throw "add_file recusado fora de system/etc/: $($op.to)" }
        Invoke-Emu @('push', (Join-Path $Root $op.src), "/$($op.to)") | Out-Null
        Invoke-Emu @('shell', "chmod 0644 /$($op.to) && chown root:root /$($op.to)") | Out-Null
        Write-Host "add_file /$($op.to)"
      }
      default { Write-Warning "operação '$($op.op)' não simulada no emulador (revisar à mão)" }
    }
  }
  if (-not $DryRun) {
    [IO.File]::WriteAllText($tmp, (($props -join "
") + "
"))
    Invoke-Emu @('push', $tmp, '/system/build.prop') | Out-Null
    Invoke-Emu @('shell', 'chmod 0644 /system/build.prop') | Out-Null
    Remove-Item $tmp
    Invoke-Emu @('reboot') | Out-Null
    Start-Sleep -Seconds 10
    Wait-Boot
  }
  Write-Host "Receita '$($r.name)' aplicada no emulador."
}

if ($Capture) {
  if (-not $Output) { throw '-Capture requer -Output em diagnostics/ui_v3/ ou diagnostics/ui_v4/' }
  Assert-Emulator
  $dest = Resolve-CapturePath $Root $Output
  if (Test-Path -LiteralPath $dest) { throw "captura já existe: $dest" }
  $dir = Split-Path -Parent $dest; New-Item -ItemType Directory -Force -Path $dir | Out-Null
  $part = "$dest.$PID.$([guid]::NewGuid().ToString('N')).part"
  $command = @('exec-out', 'screencap', '-p')
  $runnerPassed = $null
  if ($VisualCase) {
    $shot = [guid]::NewGuid().ToString('N')
    $argsVisual = @('shell', 'am', 'instrument', '-w', '-e', 'case', $VisualCase, '-e', 'shot', $shot)
    if ($Variant) { $argsVisual += @('-e', 'variant', $Variant) }
    $argsVisual += 'br.os308.shell.eval.test/br.os308.shell.visual.Visual25Instrumentation'
    $result = & $Adb -s $Serial @argsVisual 2>&1 | Out-String
    $instrumentExit = $LASTEXITCODE
    Set-Content -LiteralPath ([IO.Path]::ChangeExtension($dest, 'log')) -Encoding utf8 -Value $result
    if ($instrumentExit -ne 0) { throw "instrumentação ADB falhou: $result" }
    $runnerPassed = $result -match 'V4VISUAL fails=0'
    if ($result -notmatch 'PASS  captura Android 1024x600') { throw "runner não gerou PNG: $result" }
    $command = @('exec-out', 'run-as', 'br.os308.shell.eval', 'cat', "cache/v4-visual-$shot.png")
  }
  try {
    $psi = [Diagnostics.ProcessStartInfo]::new(); $psi.FileName = $Adb; $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
    # These tokens are fixed or validated serial/shot values without spaces.
    $psi.Arguments = (@('-s', $Serial) + $command) -join ' '
    $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
    $proc = [Diagnostics.Process]::new(); $proc.StartInfo = $psi
    if (-not $proc.Start()) { throw 'não foi possível iniciar adb para captura' }
    $stderrTask = $proc.StandardError.ReadToEndAsync()
    $fs = [IO.File]::Open($part, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
    try { $proc.StandardOutput.BaseStream.CopyTo($fs) } finally { $fs.Dispose() }
    $proc.WaitForExit(); $stderr = $stderrTask.GetAwaiter().GetResult()
    if ($proc.ExitCode -ne 0) { throw "captura adb falhou ($($proc.ExitCode)): $stderr" }
    $bytes = [IO.File]::ReadAllBytes($part); $png = Get-PngInfo $bytes
    if ($png.Width -ne 1024 -or $png.Height -ne 600) { throw "captura com dimensões inesperadas: $($png.Width)x$($png.Height), esperado 1024x600" }
    Move-Item -LiteralPath $part -Destination $dest
    $hash = (Get-FileHash -LiteralPath $dest -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Output ([pscustomobject]@{ path = $dest; serial = $Serial; width = $png.Width; height = $png.Height; density = 160; api = 25; bytes = $bytes.Length; sha256 = $hash; scenario = $VisualCase; variant = $Variant; runner_passed = $runnerPassed } | ConvertTo-Json -Compress)
  } finally {
    Remove-Item -LiteralPath $part -Force -ErrorAction SilentlyContinue
    if ($VisualCase) { Invoke-Emu @('shell', 'run-as', 'br.os308.shell.eval', 'rm', "cache/v4-visual-$shot.png") | Out-Null }
  }
}
if ($Check) {
  Connect-Emu
  Assert-Emulator
  Write-Host '== pacote'
  Invoke-Emu @('shell', 'pm path br.os308.shell; dumpsys package br.os308.shell | grep -E "codePath|pkgFlags|privateFlags|versionName" | head') | Out-Host
  Write-Host '== permissões privilegiadas (concedidas?)'
  Invoke-Emu @('shell', 'dumpsys package br.os308.shell | grep -E "WRITE_SECURE_SETTINGS|CHANGE_COMPONENT_ENABLED_STATE|FORCE_STOP_PACKAGES|MANAGE_USB|MODIFY_AUDIO_ROUTING|REAL_GET_TASKS" || echo "(nenhuma declarada pelo Shell; esperado no alfa)"') | Out-Host
  Write-Host '== propriedades da receita'
  Invoke-Emu @('shell', 'getprop ro.308os.rom; getprop persist.nwd.launcher.default') | Out-Host
  Write-Host '== HOME'
  Invoke-Emu @('shell', 'cmd package resolve-activity -c android.intent.category.HOME -a android.intent.action.MAIN | grep -E "packageName|name=" | head -3 || true') | Out-Host
}
