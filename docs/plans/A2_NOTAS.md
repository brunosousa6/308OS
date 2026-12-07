# A2 — notas P2-04 / P2-05 (2026-12-07)

## P2-04 cancelamento x liberacao (TimedConnect)
Causa reproduzida (harness do pacote): `call()` fazia `quietClose(socket)` na propria thread de coleta ao ser cancelada/expirar; com close() bloqueante (GOC) o coletor ficava preso mesmo com `armAbort()` retornando.
- Classe `TimedConnect.Release`: close uma vez so (CAS), `owed` (devido) e `done` (so true quando close() RETORNOU). `armAbort()` agora devolve a `Release` (idempotente): fechador do provedor e fechador da instancia nao duplicam.
- Uma unica thread fechadora por instancia (`Spawner`; fila; `THREAD_SPAWNER` em producao, `INLINE_SPAWNER` nos construtores de teste/legado). Teto: 1 thread de close + 1 worker por adaptador.
- `isBlocked()` = operacao viva OU close devido nao retornado OU close avulso (`closeDetached`) pendente. Novo connect/write: PENDING_BLOCKED; `BluetoothTransport.open` ja checava `isBlocked`. Nenhum socket novo para escapar.
- Fechamentos avulsos (BluetoothTransport.close/geracao velha, SppConnector em erro/recusa) vao por `closeDetached(c, waitMs)`; coleta espera no maximo `CLOSE_WAIT_MS=300 ms` (nao e prazo de connect; timeouts de connect/write inalterados).
- Mudanca de comportamento deliberada: nao ha mais close duplicado quando a operacao abandonada volta tarde (testes antigos esperavam 2 closes; agora 1). `abortForCall()` continua sincrono por contrato.
- Flake de CallAbortConnectTest: `waitUntil(isBlocked)` provava so "registrado"; com abort antes de a operacao rodar, `connects`/BLOCKED nao eram garantidos. Agora latch dentro do connect/acao falsa. Stacktrace do flake antigo NAO disponivel: causa atribuida por analise, nao por trace.
- Interleavings cobertos em `TimedConnectCloseDecoupleTest`: sem Flight/antes do preflight (connect=0), registrado nao iniciado (connect=0), connect, write (prazo real), close bloqueante, retorno tardio sem 2o close, transporte recriado na mesma TimedConnect, close avulso limitado.
- Nao coberto: GOC/BluetoothSocket real na central (exige captura fisica); `Obd2VehicleProvider` nao foi alterado (continua usando o handle `armAbortForCall`).

## P2-05 obd_goals (schema obd_goals/2)
Ver docstring de `tools/obd_goals.py`. Suficiencia fixada: janela >= 180 s (plano da visita: 300 s), 3 conexoes elegiveis e independentes (marcador spp_closed/released). Fixture aprovado regenerado (3x200 s + marcador) pois as antigas tinham ~80 s e caudas mudas. Metas numericas inalteradas.
Limite: logs de campo sem marcador de ACC/app => `acc_to_data`/`app_to_data` ficam INCONCLUSIVOS; `attempt_to_data` = ATZ->1o DATA.

## Interface proposta para P2-06
- Exportador (app) grava JSON/linhas com: `schema`, `apk`, `commit`, `profile`, `session_id`, `connection_id` (RFCOMM), `reinit_seq`, `window_start/end` epoch + monotonic, `provenance` (campo|sintetico|replay), por transacao `{seq, t_mono, cmd, cls, ms}`, `dropped`, e por periodo velocidade CAN/OBD `{source, age_ms, valid}`.
- `obd_goals` passa a ler `connection_id` quando existir (substitui inferencia por ATZ/marcador) e preenche `speed_availability`/`speed_fallback` do perfil `can_010d_reduced` (hoje INCONCLUSIVOS).
- Anel de 64 comandos nao e historico de 30 min: declarar `dropped`/cobertura.
