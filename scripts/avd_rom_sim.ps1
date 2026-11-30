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
  [switch]$Create, [switch]$Start, [switch]$Apply, [switch]$Check, [switch]$DryRun,
  [string]$Recipe = 'rom/308os-7.1-alpha.json',
  [string]$Avd = 'os308_t3_71',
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
$Serial = "emulator-$Port"   # o emulador se registra sozinho no adb local; nunca adb connect, nunca o IP da central
function Connect-Emu { }   # mantido por compatibilidade; nada a fazer com serial emulator-*

function Invoke-Emu([string[]]$a) {
  if ($DryRun) { Write-Host "[dry-run] adb -s $Serial $($a -join ' ')"; return '' }
  $out = & $Adb -s $Serial @a 2>&1 | Out-String
  if ($LASTEXITCODE -ne 0) { throw "adb $($a -join ' ') falhou: $out" }
  return $out.Trim()
}
function Assert-Emulator {
  if ($DryRun) { return }
  $dev = Invoke-Emu @('shell', 'getprop ro.product.device; getprop ro.hardware; getprop ro.kernel.qemu')
  if ($dev -match 'k2001|t3-|sun8i') { throw "recusado: alvo parece a central ($dev)" }
  if ($dev -notmatch '(?m)^1\s*$') { throw "recusado: ro.kernel.qemu != 1 (não é emulador)" }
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
      default { Write-Warning "operação '$($op.op)' não simulada no emulador (revisar à mão)" }
    }
  }
  if (-not $DryRun) {
    [IO.File]::WriteAllText($tmp, (($props -join "`n") + "`n"))
    Invoke-Emu @('push', $tmp, '/system/build.prop') | Out-Null
    Invoke-Emu @('shell', 'chmod 0644 /system/build.prop') | Out-Null
    Remove-Item $tmp
    Invoke-Emu @('reboot') | Out-Null
    Start-Sleep -Seconds 10
    Wait-Boot
  }
  Write-Host "Receita '$($r.name)' aplicada no emulador."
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
