# TASKS — backlog de execução do 308 OS

Legenda: `[x]` concluído · `[~]` parcial · `[ ]` pendente · `[B]` bloqueado (motivo indicado)
Fase atual: **OFFLINE** — central indisponível; não conectar.
Última atualização: 2026-11-27

## P0 — Fundação do repositório
- [x] Estrutura de pastas (§13), `.gitignore` restritivo
- [x] README, CLAUDE.md, TASKS.md, ROADMAP.md, CHANGELOG.md
- [x] Primeiro commit local

## P1 — Pesquisa de firmware, BSP e atualização do Android
- [ ] FIRMWARE_RESEARCH.md (fontes, evidências, conclusões, pendências)
- [ ] FIRMWARE_CATALOG.md (catálogo com grau de confiança e status de compatibilidade)
- [ ] BSP_RESEARCH.md / KERNEL_RESEARCH.md (T3 = R40/A40i? lichee, mainline)
- [ ] ANDROID_COMPATIBILITY.md (matriz 7.1 → 14)
- [ ] ANDROID_UPGRADE.md (estratégias A/B/C/D + matriz de decisão)
- [B] Download/verificação de firmwares — bloqueado: disco com 17 GB livres e binários não confiáveis; apenas catalogar

## P2 — Laboratório de engenharia reversa
- [ ] `tools/setup_environment.ps1` (idempotente, relatório, opt-in para itens grandes)
- [ ] docs/research/LAB_TOOLS.md (procedência e licenças)
- [B] WSL2 Ubuntu — opt-in (espaço em disco)

## P3 — Scripts para a próxima conexão
- [ ] `scripts/lib/Adb308.psm1` (camada única: simulate / dry-run / guard destrutivo / timeout / retry)
- [ ] `scripts/01..09` + `run_diagnostics.ps1`
- [ ] Testes em modo simulação

## P4 — 308 OS Toolkit (Python)
- [ ] Device Manager, Device Inspector, Backup Manager
- [ ] Firmware Explorer, ROM Builder (arquitetura, experimental), Recovery Manager (sem flash)
- [ ] Simulation Mode + fixtures + testes
- [ ] Interface web local (faixa SIMULADO)

## P5 — Arquitetura e interface Android
- [ ] ARCHITECTURE.md
- [ ] App 308 OS Shell (API 25, Views nativas, 1024×600 mdpi)
- [ ] Telas: Home, Computador de bordo, Navegação, Música, EQ, Android Auto, Config., Diagnóstico, Boot, Notificações, Config. rápidas, Tela dividida
- [ ] Primeiro APK debug

## P6 — Vehicle API e módulos simulados
- [ ] VEHICLE_API.md (contrato)
- [ ] Implementação Java (app) + Python (toolkit), provedor simulado
- [ ] NWD_REVERSE_ENGINEERING.md + ferramenta de inspeção de APK

## P7 — Testes, docs e consolidação
- [ ] HARDWARE, BACKUP_PLAN, RECOVERY_PLAN, ROM_BUILD_PLAN, ANDROID_AUTO, AUDIO_SYSTEM, PERFORMANCE, SECURITY, TEST_PLAN
- [ ] NEXT_CONNECTION.md
- [ ] Revisão final do TASKS.md

## Bloqueios de hardware registrados
| # | Atividade | Motivo | Desbloqueio |
|---|---|---|---|
| H1 | Mapa real de partições / bootloader | Central offline | `scripts/03_map_partitions.ps1` na próxima conexão |
| H2 | Extração dos APKs NWD | Central offline | `scripts/04_collect_system_apps.ps1` |
| H3 | Teste do APK no hardware | Central offline | NEXT_CONNECTION.md |
