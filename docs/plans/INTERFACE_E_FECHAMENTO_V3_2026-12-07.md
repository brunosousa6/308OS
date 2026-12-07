# Interface e fechamento — V3 (pacote 2026-12-07)

Pacote: `docs/308OS_PACOTE_CLAUDE_V3_INTERFACE_E_FECHAMENTO_2026-12-07/` (`VALIDAR_PACOTE.py`: íntegro, 33 hashes). Etapa anterior: `docs/plans/CONFIABILIDADE_APP_ETAPA2_2026-12-07.md`.
Estados finais: software corrigido offline · interface conferida no emulador · candidato gerado · instalação apta/bloqueada · campo pendente.

## V3-00 — estado inicial (2026-12-07, inventário mecânico pelo principal)
| Item | Valor |
|---|---|
| HEAD | `c3c0155ec207bb8475184ba84f7733df869a63a0` = base do pacote; `main` = `origin/main`; sem mudanças locais além do pacote |
| CI | `47883051690` success em `c3c0155`; `47882437277` failure em `3e8b163` (RaiseFdTest, relógio real) |
| Candidatos | vc28 0.7.0 e vc29 0.7.1 arquivados, não instalados; instalada esperada vc27 (confirmar no aparelho) |
| Claude Code | 2.1.337; `effort` por invocação disponível; `CLAUDE_CODE_EFFORT_LEVEL` não definido |
| AVDs | `os308_t3_71` (API 25, evidência principal), `os308_t3` e `CALC_Expenses_Android` (API 36, complementares); nenhum dispositivo conectado |
| Tipos de agente | android-developer, code-reviewer, test-runner, toolkit-developer, log-analyzer, research-assistant, reverse-engineer, firmware-engineer |
| H0 | inventário feito pelo principal por script (base = HEAD, sem delta a interpretar); H0/Haiku dispensado por não haver o que interpretar |
| Versão proposta | 0.8.0-alpha vc30 (livre: maior arquivado é vc29) |

## Donos (cessões registradas)
Conforme `02_AGENTES_E_ESFORCO.md` §4. Cessões: C1 recebe `PrepareUpdateReceiver`, `MyTripService` (só backup), `tools/prepare_check.py` e docs de atualização; C2b recebe `BoardModel`/`BoardFeed`/`VehicleApi` só se o consumidor da velocidade exigir; U0 recebe `MainActivity`/`Prefs` na onda 2 e devolve.

## Estado por tarefa
| ID | Estado | Evidência |
|---|---|---|
| V3-00 | concluída | este documento |
| V3-01…V3-17 | em execução | ondas 1–5 |
