param(
    [string]$RepoRoot = 'C:\308OS'
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path (Join-Path $RepoRoot 'CLAUDE.md'))) {
    throw "Repositorio 308 OS nao encontrado em $RepoRoot (CLAUDE.md ausente)"
}
$PackageDir = Split-Path -Parent $PSScriptRoot
$PromptPath = Join-Path $PackageDir '00_PROMPT_MESTRE_CLAUDE.md'
if (-not (Test-Path $PromptPath)) { throw "Prompt nao encontrado: $PromptPath" }
Push-Location $RepoRoot
try {
    Write-Host '=== Branch / status (somente leitura) ==='
    git status --short --branch
    git rev-parse --short HEAD
    $Prompt = Get-Content -Raw -Encoding UTF8 $PromptPath
    if (Get-Command Set-Clipboard -ErrorAction SilentlyContinue) {
        Set-Clipboard $Prompt
        Write-Host 'Prompt principal copiado. Cole no Claude Code, apos revisar branch e arquivos locais.'
    } else {
        Write-Host "Abra o prompt manualmente: $PromptPath"
    }
    if (Get-Command claude -ErrorAction SilentlyContinue) {
        claude
    } else {
        Write-Host 'Claude CLI nao encontrado; abra Claude Code no repositorio e cole o prompt.'
    }
} finally {
    Pop-Location
}
