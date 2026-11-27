---
name: 308os-session-recovery
description: Retomada e encerramento de sessão do 308 OS sem histórico completo. Use no início de cada sessão e antes de compactar ou encerrar.
---

# Retomada de sessão — 308 OS

## Ao iniciar
1. `python .claude/skills/308os-session-recovery/state.py` → git, últimos commits, tarefas abertas, bloqueios, próxima ação.
2. Ler `SESSION_HANDOFF.md` e apenas as seções relevantes de `TASKS.md`.
3. Não reler documentos inalterados; usar `graphify query` para localizar código.

## Antes de encerrar ou compactar
Atualizar `STATUS.md` (progresso, indicadores e entrada no Diário) e `SESSION_HANDOFF.md`: tarefa atual, concluídas, arquivos modificados, decisões (ADR), testes executados, bloqueios, próxima ação. Commit local.
