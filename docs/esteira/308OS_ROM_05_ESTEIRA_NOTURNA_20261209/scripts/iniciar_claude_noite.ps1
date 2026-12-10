<#[
SYNOPSIS
  Inicia o Claude Code interativo na raiz de um repo existente e coloca o prompt no clipboard.
  NÃO acessa ADB, não instala nada, não altera permissões e não executa o prompt automaticamente.
EXAMPLE
  pwsh -File .\scripts\iniciar_claude_noite.ps1 -RepoRoot C:\308OS
#>
[CmdletBinding()]
param([string]$RepoRoot = 'C:\308OS')
$ErrorActionPreference = 'Stop'
$base = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$promptPath = Join-Path $base '00_PROMPT_CLAUDE_EXECUCAO.md'
if (!(Test-Path -LiteralPath $promptPath -PathType Leaf)) { throw "Prompt nao encontrado: $promptPath" }
if (!(Test-Path -LiteralPath $RepoRoot -PathType Container)) { throw "Repositorio nao encontrado: $RepoRoot" }
if (!(Test-Path -LiteralPath (Join-Path $RepoRoot 'CLAUDE.md') -PathType Leaf)) { throw 'A pasta informada nao parece ser a raiz do 308OS' }
$claude = Get-Command claude -ErrorAction SilentlyContinue
if ($null -eq $claude) { throw 'Claude Code CLI nao encontrado em PATH; abra a sessao por VS Code/terminal e cole o prompt manualmente' }
$prompt = Get-Content -LiteralPath $promptPath -Raw -Encoding utf8
try {
    Set-Clipboard -Value $prompt
    Write-Host 'Prompt integral copiado para a area de transferencia.' -ForegroundColor Green
} catch {
    Write-Warning 'Nao foi possivel copiar para o clipboard; abra 00_PROMPT_CLAUDE_EXECUCAO.md e cole manualmente.'
}
Write-Host 'O Claude sera iniciado INTERATIVAMENTE (sem modo de permissao irrestrito).' -ForegroundColor Cyan
Write-Host 'No terminal do Claude, COLE o prompt e pressione Enter.' -ForegroundColor Yellow
Write-Host 'Configure Auto/Accept Edits se adequado. Operacoes perigosas devem permanecer bloqueadas.' -ForegroundColor Yellow
Write-Host 'A sessao precisa ficar ativa no PC. Ao terminar, leia ENTREGA_ROM_05/RESUMO_EXECUTIVO.md.'
Push-Location $RepoRoot
try { & $claude.Source } finally { Pop-Location }
