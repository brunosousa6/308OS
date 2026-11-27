# ADR-005 — Ferramentas de eficiência de IA

**Contexto.** `308OS_INSTRUCOES_CLAUDE_CODE.md` §2 pede avaliar Superpowers, Find Skills, RTK, Context Mode e Graphify, preferindo escopo de projeto e sem mudanças globais sensíveis sem autorização.

**Decisão.**
| Ferramenta | Decisão | Escopo |
|---|---|---|
| Superpowers (marketplace oficial, commit fixado `22f0b46`) | **habilitado para avaliação**; desabilitar se `/context` mostrar custo sem ganho | projeto (`.claude/settings.json`) — ativo na próxima sessão |
| Graphify 0.9.108 (já instalado) | adotado apenas em modo local (`update --no-cluster`, `cluster-only --no-label`); `.graphifyignore` exclui firmware, backups, builds e binários | projeto (`graphify-out/`, fora do Git) |
| RTK 1.2.0 (já instalado) | **hook global autorizado** (2026-11-27): `rtk init -g --hook-only` (sem RTK.md, sem texto no CLAUDE.md global). `config.toml` exclui `git diff`, `git show`, `git status`, `gradlew`, `./gradlew` e `gradle` (filtros com perda medida) e eleva os limites do grep; telemetria desligada | global: `~/.claude/settings.json` (PreToolUse/Bash), `%APPDATA%\rtk\config.toml` |
| Context Mode 2.1.10 (CLI já instalado) | **instalado com autorização** (2026-11-27): `context-mode setup --yes --agents claude-code` (Codex/VS Code não tocados); checksums do pacote 38/38 OK; hooks sem chamadas de rede. Nega `WebFetch` e redireciona para `ctx_index`/`ctx_search` (dadas ao `research-assistant`). O `claude plugin install` acrescentou `autoMode.allow` ao settings global — **removido** (não autorizado) | global: plugin `context-mode@context-mode` (escopo usuário), dados em `~/.context-mode` |
| Find Skills (`npx skills`, MIT, vercel-labs) | **instalado** pelo usuário (2026-11-27); revisado: só instruções; instalar skills sem `-g`/`-y` e com autorização | projeto (`.claude/skills/find-skills/`, `skills-lock.json`) |
| Planning with Files | **não instalado**: TASKS.md, SESSION_HANDOFF.md, STATUS.md e a skill de recuperação já cobrem a função; outro hook de sessão só somaria contexto | — |
| Skill Creator | já disponível como skill do sistema (`anthropic-skills:skill-creator`) | — |
| Serena, Headroom, Caveman, skills de RE | não instalados (sob demanda). Headroom já está instalado via pip, mas não habilitado (é proxy) | — |

**Consequências.** Economia e compatibilidade medidas em docs/AI_EFFICIENCY.md. As configurações globais foram alteradas **somente** nos pontos acima, com backup prévio em `~/.claude/backups/pre-hooks-20261127-104531/` (settings.json, claude.json, installed_plugins.json, known_marketplaces.json, skills/; SHA-256 conferido).

**Reversão.**
- RTK: `rtk init -g --uninstall` (ou restaurar `settings.json` do backup) e apagar `%APPDATA%\rtk\config.toml`.
- Context Mode: `context-mode setup --remove` (devolve byte a byte os arquivos tocados).
- Total: copiar de volta os arquivos do backup e reiniciar o Claude Code.

**Revisitar quando:** uma atualização do RTK/Context Mode mudar os filtros (refazer `python tools/hook_compat.py` e `python tools/token_savings.py`), ou a medição de `/context` mostrar custo fixo maior que o ganho.
