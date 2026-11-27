# SESSION_HANDOFF

**Sessão:** 2026-11-27 (Opus 5.5, arquiteto) · **Fase:** offline

## Concluído nesta sessão
- Fundação, P1–P6, documentação §14, NEXT_CONNECTION.md; metodologia multiagente (8 agentes, 8 skills, ADR-001..005).
- **Hooks globais autorizados:** RTK (`rtk hook claude`, hook-only) e Context Mode (plugin, só Claude Code). Backup em
  `~/.claude/backups/pre-hooks-20261127-104531/`; reversão no ADR-005. RTK exclui `git diff/show/status` e `gradle` (filtros com perda).
  `autoMode.allow` acrescentado pelo `claude plugin install` foi removido (não autorizado).
- **Modelos confirmados** pelos transcripts (`python tools/agent_models.py`): Haiku (test-runner), Sonnet (toolkit-developer,
  android-developer, code-reviewer), Opus (principal).
- OBD ELM327 em Python (`toolkit/obd_elm.py`, só leitura, replay), bootanimation (`tools/gen_bootanimation.py`), cache de ícones do MusicCard,
  correção do `decode` OBD (Python/Java) e da faixa SIMULADO do toolkit web.

## Arquivos-chave
`TASKS.md` · `STATUS.md` · `NEXT_CONNECTION.md` · `docs/decisions/ADR-005-ferramentas-ia.md` · `docs/AI_EFFICIENCY.md` ·
`tools/agent_models.py` · `tools/hook_compat.py` · `tools/token_savings.py`

## Testes (último resultado)
Python 70/70 · PowerShell 111/111 · Android JVM 31/31 (`testEvalDebugUnitTest`), lint sem NewApi.

## Bloqueios
Hardware H1–H4 (central offline). Ambiente E4 (AOSP).

## Decisões pendentes do usuário
1. Superpowers e Context Mode: manter após medir `/context` numa sessão nova?
2. Conexão OBD real (`--obd-host`) só quando houver adaptador e autorização; nunca testada em hardware.
3. Passo 5 do NEXT_CONNECTION (`adb install` do APK eval): incluir na 1ª conexão ou adiar? Escreve na central.
4. Efeitos globais: o WebFetch fica negado em todos os projetos (o agente `web-fetch` deixa de funcionar); a chave `autoMode.allow` foi removida do settings global. Manter ou reverter? (ADR-005)

## Próxima ação
1. Nova sessão: `/context` para confirmar o MCP do Context Mode e o custo fixo; `python tools/hook_compat.py` se RTK/Context Mode forem atualizados.
2. `code-reviewer`: revisão completa do repositório antes da 1ª conexão. Obd2VehicleProvider Java feito (inativo; falta decidir INTERNET + injeção).
3. Quando a central estiver disponível: seguir NEXT_CONNECTION.md à risca. Os scripts passam inalterados pelos hooks no PreToolUse (verificado por simulação, Bash e PowerShell). Saídas acima de 4 KB são resumidas pelo Context Mode; purgar as cópias locais depois (ADR-005).
