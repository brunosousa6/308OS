# Progresso — esteira pós-OBD estável (2026-12-10)

Pacote: `docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/`. Base pública auditada: `c68776c`. Gates: `ENTREGA_ROM_05/gates.json` (verificar com `python docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/scripts/check_gates.py --file ENTREGA_ROM_05/gates.json`).

Estados: PASSOU_OFFLINE · PASSOU_AVD · NÃO_TESTADO_CAMPO · FALHOU. Nada aqui foi testado no carro.

| ID | Estado | Evidência |
|---|---|---|
| C00 | PASSOU_OFFLINE | HEAD = origin/main = `c68776c` no início; worktree limpa salvo o pacote da esteira; baseline G00 OK (15 arquivos) |
| C01 | PASSOU_OFFLINE | `08113e7`: guarda da ROM 0.5 listava `vehicle/CanProfile.java` (nunca criado) → removido + teste de existência; `MIN_VC` 34→35 + teste. 812 testes Python OK; CI run 48546071005 verde |
| C02 | PASSOU_OFFLINE | `6e18faa`, `305cecc`: idade da viagem local pelo relógio monotônico; restaurada = "restaurado, sem dado novo"; `staleText` recusa idade negativa/>7 dias. 3 testes falhavam antes |
| C05 | PASSOU_OFFLINE (auditoria) | `docs/research/CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`; perfil EC5 2015 mantido (documento oficial) |
| C03/C04 | PASSOU_OFFLINE | `4686e9a`: `PidCapability` (21 testes) com bitmasks reais; "N válidas / M tentativas", "sem amostra" |
| C06 | PASSOU_OFFLINE | `3bb2b0f`: civil só carimba, monotônico integra/encerra; 24 testes |
| C07/C08 | PASSOU_OFFLINE | `032eb97`: replay Raise real de 06/12; `CanProfile` só leitura (Raise FD 38400) |
| C09 | PASSOU_OFFLINE (sem mudança) | nenhum comando novo de áudio/teclas/MCU; guardas estáticas verdes |
| C10 | PASSOU_AVD | `3002f10`: contraste ≥ 4,6:1, OBD cabe a 1024×600, sem redraw de texto igual |
| C11 | PASSOU_OFFLINE (doc) | `docs/field/MAPA_OFFLINE_IMPORTACAO.md`; mapa fora da `/system` |
| C12 | PASSOU_OFFLINE | `c1b269f` 0.9.0 vc35; APK `35_launcher_8ec317e21dab`; receitas `10d1e88` |
| C13 | PASSOU_OFFLINE | candidata `95571a49…`, APROVAVEL=SIM; controle negativo OK |
| C14 | PASSOU_OFFLINE / G14 BLOQUEADO | 3 pacotes assinados; `stage_05` corrigido (lia hash do original); recuperação sem Android não provada |
| C15 | parcial | pasta USB pronta; copiada para F: e conferida; falta ejetar/reconectar + verify (G13) |
| C16 | PASSOU_OFFLINE | este registro, `NEXT_TASK.md`, push |

**Resultado: `GERADA_NAO_AUTORIZADA_PARA_FLASH`.**
