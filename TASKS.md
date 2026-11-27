# TASKS — backlog do 308 OS

Legenda: `[x]` concluído · `[~]` parcial · `[ ]` pendente · `[B]` bloqueado · Executor: S=script, H=Haiku, So=Sonnet, O=Opus
Fase: **OFFLINE** (não conectar à central) · Atualizado: 2026-11-27

## Metodologia (308OS_INSTRUCOES_CLAUDE_CODE.md)
- [x] E1 Inventário de ambiente e ferramentas de IA (O) → docs/AI_EFFICIENCY.md
- [~] E2 Ferramentas: Superpowers habilitado para avaliação (projeto) — [ ] próxima sessão: comparar `/context` com e sem e desabilitar se não compensar; Graphify e RTK medidos; [B] Context Mode (hooks globais, aguarda autorização); [B] Find Skills (`npx` negado pelo classificador de permissões)
- [x] E3 8 agentes iniciais em `.claude/agents/` (modelos explícitos) — [ ] validar na próxima sessão com TASK-T01 (`test-runner`)
- [x] E4 Memória: CLAUDE.md, TASKS.md, SESSION_HANDOFF.md, docs/decisions (ADR-001..005), docs/knowledge
- [x] E5 8 skills próprias (3 de metodologia + 5 da fase) — carregadas e reconhecidas pela sessão
- [~] E6 Benchmarks iniciais (bytes) — [ ] medir tokens e distribuição por modelo após os agentes ativos

## P1 Pesquisa (firmware, BSP, Android)
- [x] FIRMWARE_RESEARCH, FIRMWARE_CATALOG, BSP_RESEARCH, KERNEL_RESEARCH, ANDROID_COMPATIBILITY, ANDROID_UPGRADE (matriz)
- [ ] (H) Rodada 2: ler threads XDA/4PDA manualmente (o fetch automatizado recebe 403) — critério: cada entrada nova com URL, data e classificação
- [B] Download de firmwares — disco/confiança; apenas catalogar

## P2 Laboratório
- [x] `tools/setup_environment.ps1` (idempotente, relatório, digest GitHub) — apktool 3.0.3, jadx 1.5.7, 7-Zip
- [B] WSL2/OpenixCard/sunxi-tools/binwalk/dtc — espaço e elevação (opt-in `-WithWSL`)

## P3 Scripts da próxima conexão
- [x] Adb308.psm1, 01–09, run_diagnostics (simulate/dry-run/guarda/timeout/retry/redação/MapHash, fallback `partitions=`) — 55 testes

## P4 Toolkit
- [x] Device Manager/Inspector, Backup, Firmware Explorer + fwlib, APK inspector, nwd-re, ROM Builder (experimental), Recovery (sem flash), web UI — 25 testes

## P5 Android
- [x] Flavors `eval` (sem HOME, para o 1º teste na central) e `launcher` (HOME)
- [x] 308 OS Shell: 12 telas/painéis, dia/noite, APK 82 KB (release 40 KB), emulador 1024×600 sem crash, PSS 53 MB
- [ ] (So `android-developer`) Imagem do emulador API 25 x86 (opt-in ~1 GB) e teste de compatibilidade
- [ ] (So) Cache dos ícones play/pause no MusicCard; testes instrumentados básicos
- [ ] (So) `assets/bootanimation/` (desc.txt + frames gerados por script)

## P6 Vehicle API / NWD
- [x] Contrato JSON + Java + Python, paridade testada; OBD decoder; NWD bloqueado
- [ ] (So `toolkit-developer`) Obd2Provider real em Python (ELM327 via socket/serial) com transcrições simuladas
- [B] NwdVehicleProvider — aguarda APKs (H2)

## P7 Consolidação
- [x] Documentação obrigatória (§14) completa · NEXT_CONNECTION.md
- [ ] (So `code-reviewer`) Revisão completa do código antes da primeira conexão

## Bloqueios de hardware
| # | Atividade | Motivo | Desbloqueio |
|---|---|---|---|
| H1 | Mapa real de partições / bootloader | central offline | NEXT_CONNECTION §2 |
| H2 | Extração dos APKs NWD | central offline | NEXT_CONNECTION §2 |
| H3 | Teste do APK no hardware | central offline | NEXT_CONNECTION §5 |
| H4 | Backup e caminho de recuperação (FEL/SD) | central offline + acesso físico | NEXT_CONNECTION §3, RECOVERY_PLAN |

## Bloqueios de ambiente/autorização
| # | Item | Ação do usuário |
|---|---|---|
| E1 | Context Mode `setup` (hooks globais) | autorizar ou recusar |
| E2 | Find Skills (`npx skills add vercel-labs/skills --skill find-skills -a claude-code`) | executar manualmente com `! ...` ou liberar permissão |
| E3 | RTK hook global (`rtk init -g`) | opcional; hoje o uso é explícito |
| E4 | AOSP (estratégia C) | máquina Linux com ~400 GB |
