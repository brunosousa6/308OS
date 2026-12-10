# CMD02: VehicleFacts somente observacional e tela de status (R2, agente F)

Status: implementado offline, SIMULADO. Nenhuma transmissão real habilitada (`RealModeGate.BUILD_ALLOWS_REAL = false`, inalterado).

## Peças (todas novas)
- `vehicle/command/VehicleFactsReadOnlyAdapter`: implementa `VehicleFacts` a partir do último `VehicleSnapshot` que o app já recebeu. Sem polling, thread, Binder ou UART novos.
- `vehicle/command/CommandStatusFactory`: fachada só simulada. `simulatedOnly(facts, clock)` não recebe transporte; `simulateTrio()` usa apenas o simulador interno, política de taxa, parada de emergência e auditoria. Não usa o executor porque `CommandWiringGuardTest` proíbe qualquer chamada ao método de disparo do trio dentro do pacote.
- `screens/CommandStatusScreen`: lista o catálogo (maturidade, simular/real, execução, risco, bloqueios se fosse real), fatos do carro e botão "Simular consulta (trio)". Faixa fixa SIMULADO.

## Regras dos fatos (confirmado = regra de código; valores de campo não verificados)
| Fato | TRUE/FALSE somente se | Caso contrário |
|---|---|---|
| ACC | snapshot real recente (<= 3 s), `accOn` presente, não vencido, evidência mantida ou idade <= 30 s | UNKNOWN |
| Parado | sinal `speed_kmh` LIVE, dentro do limite do próprio sinal, valor < 1 km/h; fontes CAN/OBD LIVE discordantes = UNKNOWN | UNKNOWN (velocidade 0 sem carimbo nunca é "parado") |
| Ré | `reverse` presente, evidência válida, coerente com a marcha (R) | UNKNOWN |
| Chamada, Binder | só se o chamador informar (`observePhoneCall`, `observeBinder`) há <= 5 s | UNKNOWN (a tela atual não alimenta: sem fonte ligada) |
| Identidade APK NWD | nunca (exigiria ler pacote/hash em runtime) | sempre UNKNOWN |
| Simulado | TRUE se snapshot simulado; FALSE se real e recente | UNKNOWN |

Snapshot simulado => ACC/parado/ré UNKNOWN (dado simulado nunca é fato do carro).
O adaptador não autoriza TX: com o melhor caso, identidade e RX continuam bloqueando (testado).

## Integração (Opus)
Chave de tela sugerida: `cmdstatus`. Em `MainActivity`: `screens.put("cmdstatus", new br.os308.shell.screens.CommandStatusScreen(this, ui));` e pai de navegação `trip` (junto de `diag`/`rom`). Nenhum outro ponto precisa tocar o pacote de comandos.

## Riscos / não verificado
- Caminho simulado paralelo ao executor (duplica política/auditoria mínimas). Alternativa: liberar no guard uma chamada sobre executor com `real=null`.
- Frescor de ACC/ré depende dos carimbos `evidence` do `NwdCanProvider` (não validado em campo).
- Chamada e Binder sem fonte ligada: ficam "desconhecido" na tela.
