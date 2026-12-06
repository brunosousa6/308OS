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
