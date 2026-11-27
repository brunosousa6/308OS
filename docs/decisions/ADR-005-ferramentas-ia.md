# ADR-005 — Ferramentas de eficiência de IA

**Contexto.** `308OS_INSTRUCOES_CLAUDE_CODE.md` §2 pede avaliar Superpowers, Find Skills, RTK, Context Mode e Graphify, preferindo escopo de projeto e sem mudanças globais sensíveis sem autorização.

**Decisão.**
| Ferramenta | Decisão | Escopo |
|---|---|---|
| Superpowers (marketplace oficial, commit fixado `22f0b46`) | **habilitado para avaliação**; desabilitar se `/context` mostrar custo sem ganho | projeto (`.claude/settings.json`) — ativo na próxima sessão |
| Graphify 0.9.108 (já instalado) | adotado apenas em modo local (`update --no-cluster`, `cluster-only --no-label`); `.graphifyignore` exclui firmware, backups, builds e binários | projeto (`graphify-out/`, fora do Git) |
| RTK 1.2.0 (já instalado) | uso **explícito** (`rtk test`, `rtk git status`); sem hook | nenhum arquivo alterado |
| Context Mode 2.1.10 (CLI já instalado) | **pendente de autorização**: `setup` altera hooks globais; licença Elastic-2.0 | — |
| Find Skills (`npx skills`, MIT, vercel-labs) | **instalado** pelo usuário (2026-11-27); revisado: só instruções; instalar skills sem `-g`/`-y` e com autorização | projeto (`.claude/skills/find-skills/`, `skills-lock.json`) |
| Skill Creator | já disponível como skill do sistema (`anthropic-skills:skill-creator`) | — |
| Serena, Headroom, Caveman, skills de RE | não instalados (sob demanda). Headroom já está instalado via pip, mas não habilitado (é proxy) | — |

**Consequências.** Economia medida em docs/AI_EFFICIENCY.md. As configurações globais do usuário não foram alteradas.

**Revisitar quando:** o usuário autorizar hooks globais (RTK `-g` ou Context Mode `setup`) ou permitir `npx skills`.
