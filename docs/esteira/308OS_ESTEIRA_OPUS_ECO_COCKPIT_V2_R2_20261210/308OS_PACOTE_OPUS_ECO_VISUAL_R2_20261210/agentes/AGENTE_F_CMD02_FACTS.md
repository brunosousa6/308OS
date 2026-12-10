# AGENTE F — CMD02 + VehicleFacts somente observacional

- **Modelo:** Claude **Sonnet**, esforço **BAIXO inicialmente**, **MÉDIO** se a observação de sinais exigir integração Android delicada.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029` + SHA de integração após A, informado por Opus.
- **Onda:** 2, paralelo com C.
- **Ownership:** novos `screens/CommandStatusScreen.java`, `vehicle/command/VehicleFactsReadOnlyAdapter.java` (se viável), respectivos testes. Não editar `MainActivity`, `NwdTxGuard`, `NwdQueryGuard`, `VehicleCommandExecutor`, `RealModeGate`, nem ligar transportes.

## Entregar

- Tela técnica enumera `VehicleCommandCatalog` com maturidade, disponibilidade, por que TX não existe na ROM 0.6, status do simulador, falhas e proteção.
- Implementação `VehicleFacts` baseada em estados já disponíveis no projeto: `UNKNOWN` em sinal ausente/stale. Sem polling, Binder TX ou nova UART. Se identidade NWD não puder ser verificada sem efeitos colaterais, retornar UNKNOWN, documentar.
- Testes: ACC ausente, velocidade stale, chamada/reverse, serviço Binder morto, simulado versus real, permissivos conservadores; sem invocação de `requestTrio()` no app.
- Projetar rota a ser ligada pelo Opus no `MainActivity`, mas não tocar nesse arquivo.

## Saída

Classe(s), testes, contrato de integração, evidência de que nenhuma TX real foi habilitada, riscos/unknowns; sem commit.
