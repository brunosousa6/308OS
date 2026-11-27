<#
.SYNOPSIS  Gera REPORT.md da sessão a partir dos JSONs coletados (offline).
#>
[CmdletBinding()]
param([Parameter(Mandatory)][string]$SessionDir)
$ErrorActionPreference = 'Stop'
function J($n) { $p = Join-Path $SessionDir $n; if (Test-Path $p) { Get-Content $p -Raw | ConvertFrom-Json } else { $null } }
$sess = J 'session.json'; $conn = J 'connection.json'; $hw = J 'hardware.json'; $pm = J 'partition_map.json'
$pk = J 'packages.json'; $vf = J 'vendor_files.json'; $kn = J 'kernel.json'; $bk = J 'backup_result.json'
$sim = [bool]($sess -and $sess.simulated)
$L = [System.Collections.Generic.List[string]]::new()
$L.Add("# Relatório de diagnóstico 308 OS")
$L.Add("")
if ($sim) { $L.Add("> ⚠️ **SIMULADO** — gerado com fixtures; NÃO descreve a central real."); $L.Add("") }
$L.Add("Sessão: ``$(Split-Path $SessionDir -Leaf)`` · modo: $($sess.mode) · criada: $($sess.created)")
$L.Add("")
if ($conn) { $d = $conn.data; $L.Add("## Conexão"); $L.Add("estado **$($d.state)** · device ``$($d.device)`` · SDK $($d.sdk) · root: $($d.root) · modelo esperado: $($d.model_ok) · tentativas: $($d.attempts)"); $L.Add("") }
if ($hw) {
    $d = $hw.data; $L.Add("## Hardware"); $L.Add("| Item | Valor |"); $L.Add("|---|---|")
    foreach ($k in 'model','device','board','platform','hardware','abi','android','sdk','build','fingerprint','build_type','tags','security_patch','debuggable','cores','mem_kb','kernel','screen','density','selinux','adb_root','wifi') {
        $L.Add("| $k | $("$($d.$k)" -replace '\|','/') |")
    }
    $L.Add("")
}
if ($pm) {
    $d = $pm.data; $L.Add("## Partições"); $L.Add("Diretório by-name: ``$($d.by_name_dir)`` · tipo: $($d.storage_type) · **MapHash ``$($d.map_hash)``** · validado: $($d.validated)")
    if ($d.warnings) { $L.Add("Avisos: $($d.warnings -join '; ')") }
    $L.Add(""); $L.Add("| Nome | Dispositivo | MiB | Montagem | FS | Dados pessoais |"); $L.Add("|---|---|---|---|---|---|")
    foreach ($p in $d.partitions) { $L.Add("| $($p.name) | $($p.dev) | $([math]::Round($p.size_bytes/1MB,1)) | $($p.mount) | $($p.fs) | $($p.personal_data) |") }
    $L.Add("")
}
if ($kn) { $d = $kn.data; $L.Add("## Kernel"); $L.Add("versão ``$($d.kernel_version)`` · console ``$($d.console_tty)`` · UARTs: $($d.uarts -join ', ') · SELinux: $($d.selinux) · config.gz: $($d.has_config_gz)"); $L.Add("· módulos: $($d.modules -join ', ')"); $L.Add(""); $L.Add("_$($d.note)_"); $L.Add("") }
if ($pk) {
    $d = $pk.data; $L.Add("## Pacotes"); $L.Add("sistema: $(@($d.system).Count) · terceiros: $(@($d.third_party).Count) · HOME: ``$(($d.home -split "`n")[-1])``"); $L.Add("")
    if ($d.PSObject.Properties['step_result'] -and $d.step_result) { $L.Add("status da etapa: **$($d.step_result.status)** ($($d.step_result.text))"); $L.Add("") }
    $L.Add("| Pacote | APK | versão | cópia |"); $L.Add("|---|---|---|---|")
    foreach ($c in $d.collected) { $L.Add("| $($c.package) | $($c.apk) | $($c.versionName) | $($c.pull.status) |") }
    $L.Add("")
}
if ($vf) { $d = $vf.data; $L.Add("## Arquivos de plataforma"); $L.Add("candidatos: $(@($d.selected).Count) · verificados (ok+recovered): $(@($d.pulled | Where-Object { $_.status -in 'ok','recovered' }).Count) · falhos: $(@($d.pulled | Where-Object { $_.status -eq 'failed' }).Count) · sem verificação: $(@($d.pulled | Where-Object { $_.status -eq 'partial' }).Count) · excluídos pela guarda: $(@($d.pulled | Where-Object { $_.status -in 'excluded','refused' }).Count)"); if ($d.PSObject.Properties['step_result'] -and $d.step_result) { $L.Add("status da etapa: **$($d.step_result.status)** ($($d.step_result.text))") }; $L.Add("") }
if ($bk) { $L.Add("## Backup"); $L.Add("diretório: ``$($bk.data.out_dir)`` — verifique com ``08_verify_backups.ps1``"); $L.Add("") }
$out = Join-Path $SessionDir 'REPORT.md'
($L -join "`n") | Set-Content $out -Encoding utf8
Write-Output $out
