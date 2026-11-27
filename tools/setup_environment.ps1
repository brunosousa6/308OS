<#
.SYNOPSIS
  308 OS — verificação e preparação do laboratório local (idempotente).

.DESCRIPTION
  - Verifica dependências e versões; lista as ausentes.
  - Cria a estrutura de diretórios do projeto (sem apagar nada).
  - Com -Install: instala dependências confiáveis e pequenas
      * apktool  (GitHub iBotPeaches/Apktool, Apache-2.0)     -> tools/bin
      * jadx     (GitHub skylot/jadx, Apache-2.0)             -> tools/bin
      * 7-Zip    (winget 7zip.7zip, LGPL)                      -> sistema
      * OpenixCard (GitHub YuzukiTsuru/OpenixCard, GPL-2.0)   -> tools/bin (Windows build, se disponível)
    Downloads do GitHub: o SHA-256 é comparado com o "digest" publicado pela API de releases
    quando existir; caso contrário é apenas registrado no relatório (TOFU) e marcado como tal.
  - Itens grandes só com opt-in: -WithGhidra, -WithWSL, -WithEmulatorImage (API 25 x86 ~1 GB).
  - Gera tools/env_report.json e tools/env_report.md.
  - Reexecutável: o que já existe não é baixado de novo.

.EXAMPLE
  pwsh tools/setup_environment.ps1              # só verifica
  pwsh tools/setup_environment.ps1 -Install     # instala itens pequenos e confiáveis
#>
[CmdletBinding()]
param(
    [switch]$Install,
    [switch]$WithGhidra,
    [switch]$WithWSL,
    [switch]$WithEmulatorImage,
    [int]$MinFreeGB = 5
)

$ErrorActionPreference = 'Stop'
$Root    = Split-Path -Parent $PSScriptRoot
$BinDir  = Join-Path $PSScriptRoot 'bin'
$DlDir   = Join-Path $PSScriptRoot 'downloads'
$Report  = [ordered]@{ generated = (Get-Date).ToString('s'); root = $Root; tools = [ordered]@{}; notes = @() }

function Write-Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Add-Note($msg)   { $Report.notes += $msg; Write-Host "   * $msg" -ForegroundColor Yellow }

function Get-FirstLine([string]$exe, [string[]]$arguments) {
    try {
        $out = & $exe @arguments 2>&1 | Select-Object -First 1
        return ("$out").Trim()
    } catch { return $null }
}

function Test-Tool {
    param([string]$Name, [string[]]$Candidates, [string[]]$VersionArgs = @('--version'), [string]$Category = 'core', [string]$Source = '')
    $found = $null
    foreach ($c in $Candidates) {
        if (Test-Path $c -PathType Leaf) { $found = (Resolve-Path $c).Path; break }
        $cmd = Get-Command $c -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cmd) { $found = $cmd.Source; break }
    }
    $ver = if ($found -and $VersionArgs) { Get-FirstLine $found $VersionArgs } else { $null }
    $Report.tools[$Name] = [ordered]@{ present = [bool]$found; path = $found; version = $ver; category = $Category; source = $Source }
    $mark = if ($found) { '[OK]  ' } else { '[--]  ' }
    $color = if ($found) { 'Green' } else { 'DarkYellow' }
    Write-Host ("{0}{1,-22} {2}" -f $mark, $Name, ($(if ($ver) { $ver } else { $found }))) -ForegroundColor $color
    return [bool]$found
}

# ---------------------------------------------------------------- estrutura
Write-Step 'Estrutura de diretórios'
$dirs = 'docs/hardware','docs/firmware','docs/architecture','docs/recovery','docs/research','diagnostics',
        'firmware/original','firmware/downloaded','firmware/extracted','firmware/modified','firmware/builds',
        'backups','toolkit','tools/bin','tools/downloads','scripts/lib','android','vehicle-api','assets',
        'simulation/fixtures','tests','recovery'
foreach ($d in $dirs) {
    $p = Join-Path $Root $d
    if (-not (Test-Path $p)) { New-Item -ItemType Directory -Path $p | Out-Null; Write-Host "   criado $d" }
}

# ---------------------------------------------------------------- disco
$drive = (Get-Item $Root).PSDrive
$freeGB = [math]::Round($drive.Free / 1GB, 1)
$Report.disk = @{ drive = $drive.Name; freeGB = $freeGB }
Write-Step "Disco $($drive.Name): $freeGB GB livres"
if ($freeGB -lt $MinFreeGB) { Add-Note "Pouco espaço livre ($freeGB GB < $MinFreeGB GB): downloads grandes serão recusados." }

# ---------------------------------------------------------------- detecção
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$Report.androidSdk = $sdk
$bt = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
$jdk17 = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Select-Object -First 1

Write-Step 'Dependências'
Test-Tool 'git'        @('git')                               | Out-Null
Test-Tool 'python'     @('python','py')                        | Out-Null
Test-Tool 'java(PATH)' @('java') @('-version')                 | Out-Null
if ($jdk17) {
    Test-Tool 'jdk17' @((Join-Path $jdk17.FullName 'bin\java.exe')) @('-version') | Out-Null
    $Report.jdk17Home = $jdk17.FullName
} else { Test-Tool 'jdk17' @('__none__') | Out-Null; Add-Note 'JDK 17 ausente: winget install EclipseAdoptium.Temurin.17.JDK' }
Test-Tool 'adb'        @((Join-Path $sdk 'platform-tools\adb.exe'),'adb') @('version') | Out-Null
Test-Tool 'fastboot'   @((Join-Path $sdk 'platform-tools\fastboot.exe'),'fastboot') @('--version') | Out-Null
Test-Tool 'sdkmanager' @((Join-Path $sdk 'cmdline-tools\latest\bin\sdkmanager.bat')) @() | Out-Null
Test-Tool 'emulator'   @((Join-Path $sdk 'emulator\emulator.exe')) @('-version') | Out-Null
$ndk = Get-ChildItem (Join-Path $sdk 'ndk') -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
$Report.tools['ndk'] = @{ present = [bool]$ndk; path = $ndk.FullName; version = $ndk.Name; category = 'android' }
Write-Host ("{0}{1,-22} {2}" -f $(if ($ndk) {'[OK]  '} else {'[--]  '}), 'ndk', $ndk.Name)
if ($bt) {
    Test-Tool 'apksigner' @((Join-Path $bt.FullName 'apksigner.bat')) @('--version') 'android' | Out-Null
    Test-Tool 'zipalign'  @((Join-Path $bt.FullName 'zipalign.exe')) @() 'android' | Out-Null
    Test-Tool 'aapt2'     @((Join-Path $bt.FullName 'aapt2.exe')) @('version') 'android' | Out-Null
}
Test-Tool 'apktool'    @((Join-Path $BinDir 'apktool.jar'),'apktool') @() 're' 'github.com/iBotPeaches/Apktool' | Out-Null
Test-Tool 'jadx'       @((Join-Path $BinDir 'jadx\bin\jadx.bat'),'jadx') @('--version') 're' 'github.com/skylot/jadx' | Out-Null
Test-Tool '7z'         @('C:\Program Files\7-Zip\7z.exe','7z') @() 're' 'winget 7zip.7zip' | Out-Null
Test-Tool 'ghidra'     @((Join-Path $BinDir 'ghidra\ghidraRun.bat'),'ghidraRun') @() 're-optional' 'github.com/NationalSecurityAgency/ghidra' | Out-Null
Test-Tool 'binwalk'    @('binwalk') @('--help') 're-optional' 'pip/WSL' | Out-Null
Test-Tool 'dtc'        @('dtc') @('--version') 're-optional' 'WSL: apt install device-tree-compiler' | Out-Null
Test-Tool 'simg2img'   @('simg2img') @() 're-optional' 'WSL: apt install android-sdk-libsparse-utils (ou toolkit Python)' | Out-Null
Test-Tool 'OpenixCard' @((Join-Path $BinDir 'OpenixCard\OpenixCard.exe'),'OpenixCard') @() 're' 'github.com/YuzukiTsuru/OpenixCard' | Out-Null
Test-Tool 'sunxi-fel'  @('sunxi-fel') @('--help') 're-optional' 'WSL: apt install sunxi-tools' | Out-Null
$wslOk = $false
try { $wslList = (wsl.exe -l -q 2>$null) -replace "`0",'' | Where-Object { $_.Trim() }; $wslOk = [bool]$wslList } catch {}
$Report.tools['wsl-distro'] = @{ present = $wslOk; version = ($wslList -join ','); category = 're-optional' }
Write-Host ("{0}{1,-22} {2}" -f $(if ($wslOk) {'[OK]  '} else {'[--]  '}), 'wsl-distro', ($wslList -join ','))

# Ferramentas implementadas em Python no próprio toolkit (sem dependência externa)
$Report.builtin = @('simg2img (toolkit.fwlib.sparse)', 'unpackbootimg/mkbootimg v0-v2 (toolkit.fwlib.bootimg)',
                    'IMAGEWTY header parser (toolkit.fwlib.awimage)', 'ext4 superblock reader (toolkit.fwlib.ext4)')

# ---------------------------------------------------------------- instalação
function Get-GitHubAsset([string]$Repo, [string]$Pattern) {
    $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers @{ 'User-Agent' = '308os-setup' } -TimeoutSec 30
    $asset = $rel.assets | Where-Object { $_.name -match $Pattern } | Select-Object -First 1
    if (-not $asset) { throw "Asset '$Pattern' não encontrado em $Repo $($rel.tag_name)" }
    return [pscustomobject]@{ tag = $rel.tag_name; name = $asset.name; url = $asset.browser_download_url; digest = $asset.digest; size = $asset.size }
}

function Save-Verified($asset, [string]$dest) {
    if ($freeGB -lt $MinFreeGB) { throw "Espaço insuficiente para baixar $($asset.name)" }
    if (-not (Test-Path $dest)) {
        Write-Host "   baixando $($asset.name) ($([math]::Round($asset.size/1MB,1)) MB)"
        Invoke-WebRequest -Uri $asset.url -OutFile $dest -TimeoutSec 600
    }
    $sha = (Get-FileHash $dest -Algorithm SHA256).Hash.ToLower()
    $status = 'tofu'
    if ($asset.digest -and $asset.digest -match '^sha256:(.+)$') {
        if ($Matches[1].ToLower() -ne $sha) { Remove-Item $dest -Force; throw "SHA-256 divergente para $($asset.name)" }
        $status = 'verified-github-digest'
    }
    return @{ file = $asset.name; tag = $asset.tag; sha256 = $sha; verification = $status; url = $asset.url }
}

if ($Install) {
    Write-Step 'Instalação de dependências confiáveis'
    New-Item -ItemType Directory -Force -Path $BinDir, $DlDir | Out-Null
    $Report.installed = [ordered]@{}

    if (-not $Report.tools['apktool'].present) {
        try {
            $a = Get-GitHubAsset 'iBotPeaches/Apktool' '^apktool_.*\.jar$'
            $r = Save-Verified $a (Join-Path $DlDir $a.name)
            Copy-Item (Join-Path $DlDir $a.name) (Join-Path $BinDir 'apktool.jar') -Force
            $Report.installed['apktool'] = $r
        } catch { Add-Note "apktool: $($_.Exception.Message)" }
    }
    if (-not $Report.tools['jadx'].present) {
        try {
            $a = Get-GitHubAsset 'skylot/jadx' '^jadx-[\d\.]+\.zip$'
            $r = Save-Verified $a (Join-Path $DlDir $a.name)
            Expand-Archive -Path (Join-Path $DlDir $a.name) -DestinationPath (Join-Path $BinDir 'jadx') -Force
            $Report.installed['jadx'] = $r
        } catch { Add-Note "jadx: $($_.Exception.Message)" }
    }
    if (-not $Report.tools['OpenixCard'].present) {
        try {
            $a = Get-GitHubAsset 'YuzukiTsuru/OpenixCard' '(?i)win.*\.zip$|\.exe$'
            $r = Save-Verified $a (Join-Path $DlDir $a.name)
            $dst = Join-Path $BinDir 'OpenixCard'
            New-Item -ItemType Directory -Force -Path $dst | Out-Null
            if ($a.name -like '*.zip') { Expand-Archive -Path (Join-Path $DlDir $a.name) -DestinationPath $dst -Force }
            else { Copy-Item (Join-Path $DlDir $a.name) (Join-Path $dst 'OpenixCard.exe') -Force }
            $Report.installed['OpenixCard'] = $r
        } catch { Add-Note "OpenixCard: $($_.Exception.Message) (alternativa: toolkit.fwlib.awimage)" }
    }
    if (-not $Report.tools['7z'].present) {
        if (Get-Command winget -ErrorAction SilentlyContinue) {
            winget install --id 7zip.7zip -e --silent --accept-source-agreements --accept-package-agreements | Out-Host
            $Report.installed['7z'] = @{ via = 'winget 7zip.7zip' }
        } else { Add-Note '7-Zip: winget indisponível' }
    }
    # Wrappers que forçam o JDK 17 (java do PATH é 1.8 nesta máquina)
    $javaExe = if ($jdk17) { Join-Path $jdk17.FullName 'bin\java.exe' } else { 'java' }
    if (Test-Path (Join-Path $BinDir 'apktool.jar')) {
        Set-Content -Path (Join-Path $BinDir 'apktool.cmd') -Value "@`"$javaExe`" -jar `"%~dp0apktool.jar`" %*" -Encoding ascii
    }
    if ($jdk17 -and (Test-Path (Join-Path $BinDir 'jadx\bin\jadx.bat'))) {
        Set-Content -Path (Join-Path $BinDir 'jadx.cmd') -Value "@set `"JAVA_HOME=$($jdk17.FullName)`"`r`n@call `"%~dp0jadx\bin\jadx.bat`" %*" -Encoding ascii
    }
    if ($WithGhidra -and -not $Report.tools['ghidra'].present) {
        try {
            $a = Get-GitHubAsset 'NationalSecurityAgency/ghidra' '^ghidra_.*_PUBLIC_.*\.zip$'
            if ($freeGB -lt ($MinFreeGB + 2)) { throw 'espaço insuficiente para Ghidra (~0,5 GB zip + 1,5 GB extraído)' }
            $r = Save-Verified $a (Join-Path $DlDir $a.name)
            Expand-Archive -Path (Join-Path $DlDir $a.name) -DestinationPath $DlDir -Force
            $ext = Get-ChildItem $DlDir -Directory -Filter 'ghidra_*' | Select-Object -First 1
            Move-Item $ext.FullName (Join-Path $BinDir 'ghidra') -Force
            $Report.installed['ghidra'] = $r
        } catch { Add-Note "ghidra: $($_.Exception.Message)" }
    }
    if ($WithWSL -and -not $wslOk) {
        Add-Note 'WSL Ubuntu: execute manualmente (requer elevação e ~2-5 GB): wsl --install -d Ubuntu-24.04 ; depois: sudo apt install binwalk device-tree-compiler sunxi-tools android-sdk-libsparse-utils e2fsprogs'
    }
    if ($WithEmulatorImage) {
        $img = Join-Path $sdk 'system-images\android-25\google_apis\x86'
        if (Test-Path $img) { Write-Host '   imagem API 25 já instalada' }
        elseif ($freeGB -lt ($MinFreeGB + 2)) { Add-Note 'imagem do emulador API 25: espaço insuficiente' }
        else { & (Join-Path $sdk 'cmdline-tools\latest\bin\sdkmanager.bat') 'system-images;android-25;google_apis;x86' | Out-Host }
    }
}

# ---------------------------------------------------------------- faltantes e relatório
if ($Install) {
    Write-Step 'Reverificação após instalação'
    Test-Tool 'apktool' @((Join-Path $BinDir 'apktool.jar')) @() 're' 'github.com/iBotPeaches/Apktool' | Out-Null
    Test-Tool 'jadx'    @((Join-Path $BinDir 'jadx\bin\jadx.bat')) @() 're' 'github.com/skylot/jadx' | Out-Null
    Test-Tool '7z'      @('C:\Program Files\7-Zip\7z.exe','7z') @() 're' 'winget 7zip.7zip' | Out-Null
}
$missing = @($Report.tools.GetEnumerator() | Where-Object { -not $_.Value.present } | ForEach-Object { $_.Key })
$Report.missing = $missing
Write-Step "Ausentes: $($missing -join ', ')"
if ($Report.tools['java(PATH)'].version -match '1\.8') { Add-Note 'java no PATH é 1.8: use JAVA_HOME do JDK 17 para Gradle (android/build.ps1 faz isso).' }

$jsonPath = Join-Path $PSScriptRoot 'env_report.json'
$mdPath   = Join-Path $PSScriptRoot 'env_report.md'
$Report | ConvertTo-Json -Depth 6 | Set-Content -Path $jsonPath -Encoding utf8
$md = @("# Relatório do ambiente 308 OS", "", "Gerado: $($Report.generated) · Disco $($drive.Name): $freeGB GB livres", "",
        "| Ferramenta | Presente | Versão / caminho | Categoria |", "|---|---|---|---|")
foreach ($t in $Report.tools.GetEnumerator()) {
    $v = if ($t.Value.version) { $t.Value.version } else { $t.Value.path }
    $md += "| $($t.Key) | $(if ($t.Value.present) {'sim'} else {'não'}) | $("$v" -replace '\|','/') | $($t.Value.category) |"
}
$md += ''; $md += '## Notas'; $md += ($Report.notes | ForEach-Object { "- $_" })
$md -join "`n" | Set-Content -Path $mdPath -Encoding utf8
Write-Step "Relatório: $jsonPath"
