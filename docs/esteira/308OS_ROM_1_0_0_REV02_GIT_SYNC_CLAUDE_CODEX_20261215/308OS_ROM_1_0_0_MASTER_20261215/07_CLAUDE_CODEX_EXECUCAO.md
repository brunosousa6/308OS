# Contrato tecnico para Claude chamar o Codex (Windows/VSCode)

O usuario explicitamente autorizou Claude a usar **Codex como executor de tarefas**. Isto NAO significa executar dois modelos no mesmo arquivo, nem enviar toda a ROM proprietaria para agentes sem escopo. O Codex deve operar por **cartoes de tarefa** com input/owner/aceite definidos, a partir de `06_BACKLOG_EXECUTAVEL.csv`.

## Passo 1 — verificar ambiente (uma unica vez)
```powershell
# No VSCode PowerShell, na pasta do repositorio 308OS:
git status --short
git fetch origin
git rev-parse origin/main
codex --version
codex login status
codex exec --help
```

Se `codex login status`/modelos nao estiverem disponiveis, nao falsificar uso; usar Claude Haiku/Sonnet no mesmo cartao e registrar o fallback. Nunca copiar chave OTA, backup, MAC real, nome de contato, `firmware/extracted/` ou `backups/` ao prompt. Filtros de exclusao sao por caminho, mesmo quando esses arquivos existem no worktree.

## Passo 2 — criar worktree por frente, a partir da mesma base validada
```powershell
# Exemplo. Ajustar a pasta pai caso ja existam worktrees:
git worktree add ../308OS_codex_box -b feat/rom100-blackbox origin/main
git worktree add ../308OS_codex_wheel -b feat/rom100-wheel origin/main
```
**Atenção:** primeiro tratar mudancas locais, branches ja existentes e `origin/main` mais novo; se alguma worktree nao puder ser criada, nao tentar `reset --hard`/forcar. Um slot so comita no seu branch; Claude integra depois de revisão. Maximo 2 slots que escrevem ao mesmo tempo.

## Passo 3 — executar cartao barato, sem passar o pacote todo ao contexto
```powershell
# Exemplo na worktree de BlackBox. O cartao pode estar na pasta extraida do pacote;
# adapte caminho $Pacote ao local do ZIP descompactado.
$Pacote = 'C:\308OS_ROM_1_0_0_MASTER_20261215'
Set-Location '..\308OS_codex_box'
$Instrucao = Get-Content -Raw (Join-Path $Pacote 'CODEX_TAREFAS\T05_BLACKBOX_CORE.md')
$Instrucao | codex exec --model gpt-6-luna -c model_reasoning_effort=low --sandbox workspace-write --ask-for-approval on-request -
```

Para um cartao Sol basta trocar `--model gpt-6.2-sol -c model_reasoning_effort=medium`. Os nomes/flags representam configuracao sugerida; **consultar `codex exec --help` na instalacao real**. Nao usar `--dangerously-bypass-approvals-and-sandbox`, `--yolo`, `danger-full-access` nem passar segredos em linha de comando. Em Codex CLI nao-interativo, uma aprovacao nao atendida pode interromper o processo; tratar como bloqueio a resolver pela pessoa/Claude, nao contornar permissao.

## Passo 4 — gate de resultado para Claude
1. Exigir exit code 0, relatorio curto e `git status --short`, `git diff --stat`, `git diff --check` em cada worktree.
2. Testes direcionados conforme cartao. Se nao rodados, explicitar motivo. Verificar que nao houve bytes fora da allowlist e que o Codex nao alterou docs/contratos/firmware/segredos fora do escopo.
3. Claude confere duplicidade (`rg -n` classes/interfaces preexistentes) e *rejeita* arquivo que apenas reimplemente outro funcional. Ao fechar, commita o delta em branch de frente, revisa, integra em branch de release; CI completa no SHA integrado.
4. Registrar `TXX | modelo real | effort real | duracao/se medido | teste | diff | commit | pendencias` em `docs/releases/1.0.0/EXECUTION_LOG.csv`. Nao inventar medicao de custo.

## Regras de retorno e tempo
- Se Codex falhar no mesmo arquivo 2 vezes, parar e elevar para Claude; reespecificar escopo ou usar modelo Sol medium. Nao looping de tentativas longas sem criterio.
- Claude deve manter trabalho util em outros lotes enquanto um executor trabalha; nunca prometer paralelismo se a instalacao de Codex nao permitir.
- **Proibido** `adb`, `flash`, `dd of=`, escrita em MCU/CAN/OBD ou OTA nas tarefas Codex offline. Provas de campo sao executadas em etapa distinta com dispositivo disponivel.
- Modelos economicos: `gpt-6-luna` low para audit/fixtures/tests, `gpt-6.2-sol` low/medium para code real, Astra so para impedimentos graves. Ver `CODEX_TAREFAS/README.md`.
