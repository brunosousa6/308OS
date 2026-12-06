# Revisão — estado de chamada + ciclo de vida Raise (`d4c810b`), 2026-12-06

Revisor: code-reviewer (Sonnet), somente leitura. Sem críticos. Correções parciais no branch `wip/2026-12-06-tarde` (não verificadas).

## Importantes
1. **Cancelamento não pegajoso (P0).** `Obd2VehicleProvider` (~767–775) + `BluetoothTransport` (125–128, 286–316). `abortPending()` só age com Flight registrado; o Flight nasce em `SppConnector.connect()`, após o preflight binder. Chamada detectada entre a checagem de época e `sock.connect()` → RFCOMM conecta com chamada ativa (gatilho do crash da GOC). Correção: época/flag de aborto volátil no transporte, conferida dentro do Flight imediatamente antes de `sock.connect()` (também no 2º connect inseguro). Teste com BluetoothTransport real + conector falso.
2. `NwdTripLog` `LogcatSource.open()/close()` no mesmo monitor; `open()` segura o reap (até 2 s) → `Loop.stop()` na UI thread bloqueia até 2 s. `close()` sem monitor.
3. `cancelForCall` na thread única do CallMonitor: `BluetoothSocket.close()` bloqueando na GOC para observer e polling. Thread curta dedicada + log da duração.
4. Testes não cobrem o ramo `BluetoothTransport` de `cancelForCall` nem a corrida do item 1.

## Menores
5. `begin()` chama `beginSession()` antes de checar `stop` → Loop antigo pode fazer o novo recusar todos os quadros.
6. `CallGuard`: carimbo mais novo ≠ leitura mais nova; chamada pode ser descartada como "tardia" por ≤2 s.
7. Religar "Pausar OBD durante chamadas" no meio da chamada não fecha o socket.
8. Relógios: CallGuard usa nanoTime (não conta sono); polling de 2 s roda mesmo com a chave desligada.

## Mapa item -> código -> teste (verificado em 2026-12-06, suíte JVM verde)
| # | Código | Teste |
|---|--------|-------|
| 1 | `TimedConnect.armAbort/call` (aborted checado em `call` e no corpo), `BluetoothTransport.armAbortForCall/open`, `SppConnector.connect` (fecha o socket novo também em CANCELLED) | `CallAbortConnectTest.chamadaDuranteOPreflightDoConnectSeguroNuncaChamaConnect` e `...InseguroNuncaChamaConnect` (BluetoothTransport real + SppConnector, latch no preflight; connect nunca chamado; o 2º connect passa por `flight.call`); `connectPresoCancelaMantemSingleFlight` (CANCELLED com aborto armado; após `rearmAfterCall` o single-flight dá PENDING_BLOCKED) |
| 2 | `NwdTripLog.LogcatSource.open/close` (monitor só no open; close sem monitor, `p` volatile) | `RaiseLifecycleTest.closeNaoEsperaOReapQueOOpenSegura` |
| 3 | `Obd2VehicleProvider.cancelForCall/closerLoop/ASYNC_CANCEL`, `lastCancelMs` | `ObdCallAsyncTest.fechamentoPorChamadaVaiParaOExecutorDedicadoEAParteRapidaEInline` |
| 4 | `Obd2VehicleProvider.cancelForCall` (ramo `BluetoothTransport`: `armAbortForCall` + `pendingSocks` + `closerLoop`); `TimedConnect.call` agora devolve CANCELLED também quando o aborto perde a corrida contra o fim da operação | `CallAbortConnectTest.provedorComBluetoothTransportRealCancelaConnectPresoEFechaPeloExecutor` (provedor real + BluetoothTransport real; aborto armado, socket pendente ao executor, nenhum connect novo) |
| 5 | `NwdTripLog.Loop.Feed.activate()` (sob o monitor de `stop()`), `run()` ativa só depois do `open()` | `RaiseLifecycleTest.leitorParadoAntesDeAtivarNaoSobeASessaoDoStore` |
| 6 | `CallGuard.onState` + `LATE_CALL_WINDOW_MS` | `CallGuardTest.eventoTardioNaoDesfazEstadoMaisNovo` (fora da janela: ignorada), `leituraDeChamadaDentroDaJanelaTardiaEAceitaConservadoramente`, `ObdCallAsyncTest.eventoTardioDeChamadaDentroDaJanelaRepausaMasRecuperaNoProximoIdle` |
| 7 | `Obd2VehicleProvider.setSuspendOnCall` (chave OFF zera `cancelledEpisode`; ON na chamada reaplica) | `ObdCallAsyncTest.religarAChaveNoMesmoEpisodioFechaOSocketQueSeAbriuComAChaveDesligada`, `religarSemTerDesligadoNaoRepeteOCancelamento` |
| 8 | `CallGuard(MonoClock)` com `MonoClock.ELAPSED` no teto de UNKNOWN; `CallMonitor.IDLE_POLL_MS` (sem leitura de Settings com chave OFF) | `CallGuardTest.activeNaoTemTetoMasUnknownTem` (relógio falso injetado), `ObdCallAsyncTest.estadoDesconhecidoDepoisDeChamadaMantemPausaAteIdleOuTeto` (Rig usa `new CallGuard(clk)`). O polling de 2 s do `CallMonitor` exige Android: NÃO coberto em JVM. |

### Trade-off aceito do item 6
Uma leitura de CHAMADA até 2 s mais velha que o IDLE já aplicado ainda é aplicada. Custo: um ACTIVE antigo que chega atrasado re-pausa o OBD brevemente. Recuperação limitada: o próximo IDLE confirmado libera e o OBD reabre após `SETTLE_MS` (10 s). Leitura de chamada mais velha que a janela, e IDLE/UNKNOWN velhos, continuam ignorados. Preferimos pausa a mais a tocar uma chamada real (P0).

### Achado extra (corrida em TimedConnect, corrigida)
`CallAbortConnectTest.abortPendingAcordaQuemEsperaESocketFecha` era intermitente: o close do socket pendente podia concluir a operação antes de o chamador acordar, e `call()` devolvia sucesso apesar do aborto. Agora `call()` fecha o socket e lança `Failure(CANCELLED)` se o aborto estava armado (em produção a geração do transporte já descartava o socket; o ganho é não depender disso e não cair no connect inseguro).
