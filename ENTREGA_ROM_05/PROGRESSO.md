# Progresso — esteira pós-OBD estável (2026-12-10)

Pacote: `docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/`. Base pública auditada: `c68776c`. Gates: `ENTREGA_ROM_05/gates.json` (verificar com `python docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/scripts/check_gates.py --file ENTREGA_ROM_05/gates.json`).

Estados: PASSOU_OFFLINE · PASSOU_AVD · NÃO_TESTADO_CAMPO · FALHOU. Nada aqui foi testado no carro.

| ID | Estado | Evidência |
|---|---|---|
| C00 | PASSOU_OFFLINE | HEAD = origin/main = `c68776c` no início; worktree limpa salvo o pacote da esteira; baseline G00 OK (15 arquivos) |
| C01 | PASSOU_OFFLINE | `08113e7`: guarda da ROM 0.5 listava `vehicle/CanProfile.java` (nunca criado) → removido + teste de existência; `MIN_VC` 34→35 + teste. 812 testes Python OK; CI run 48546071005 verde |
| C02 | PASSOU_OFFLINE | `6e18faa`, `305cecc`: idade da viagem local pelo relógio monotônico; restaurada = "restaurado, sem dado novo"; `staleText` recusa idade negativa/>7 dias. 3 testes falhavam antes |
| C05 | PASSOU_OFFLINE (auditoria) | `docs/research/CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`; perfil EC5 2015 mantido (documento oficial) |
| C03/C04 | em andamento | subagente Sonnet: `PidCapability`, matriz de PIDs com bitmasks reais dos logs de campo, "N válidas / M tentativas" |
| C06 | em andamento | subagente Sonnet: relógios do `TripRecorder`/ACC/reboot |
| C07–C11 | pendente | |
| C12–C16 | pendente | ROM 0.5 ainda **CANDIDATA_NAO_GERADA** |
