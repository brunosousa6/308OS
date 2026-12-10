# Relógios, viagens e consumo (C06, 2026-12-10)

Regra: **hora civil** (carro/GPS/NTP, ~1,7969e12 ms em 2026) só carimba o que é gravado/exibido (início, fim, checkpoint);
**monotônico** (`SystemClock.elapsedRealtime`, zera no boot) integra, mede duração e dispara timeouts. Hora civil de snapshot CAN/OBD
(validade/idade) não mudou.

## O que cada relógio faz, por classe
| Classe | Civil | Monotônico |
|---|---|---|
| `BoardModel.update(nowMs, monoMs)` | idade dos snapshots CAN/OBD (inalterado) | `trip.feed`, `recorder.feed` (novo), `meter.feed` (novo) |
| `TripRecorder` (histórico antigo) | `startMs`, `endMs` emitidos, `save()/restore()` (formato `R1` inalterado) | `est.feed`, `END_IDLE_MS`, fim por ACC; fim = início civil + duração monotônica |
| `MyTripRecorder` ("Minha viagem", foto 10/12) | `t.startMs`, `checkpointMs`, `endMs`, segmentos | tudo o mais (dt, timeouts, confirmação de ACC) |
| `FuelMeter` | nenhum | dt entre ticks |

## Defeitos achados e corrigidos (teste falhava antes do patch)
1. **`TripRecorder` e `FuelMeter` recebiam hora civil** (`BoardModel:393/397`). Salto +1 h dirigindo: `nowMs - lastMovingMs > END_IDLE_MS`
   fechava a viagem falsamente; −1 h: `nowMs < lastMovingMs` também fechava. Duração do histórico absorvia o salto.
   Falhavam: `trSaltoDeUmaHoraParaFrente/ParaTras...`, `trSaltoDuranteAEspera...`, `boardModelSaltoDoCivil...` (km do recorder 1,98 vs 3,98).
   Correção: `BoardModel` passa `monoMs`; `TripRecorder.feed(nowMs, monoMs, ...)` (forma antiga = relógio único, compatível).
2. **`MyTripRecorder` usava o offset ATUAL (civil−mono) para carimbar o fim**, mas o do início para `startMs`: salto +1 h no meio
   inflava `endMs-startMs` em 1 h (4.203.000 ms em vez de 603.000); salto −1 h caía no clamp e a viagem ficava com 1 ms; idem para
   fim por tempo parado (3.779.000 ms em viagem de ~3 min). Falhavam: `mySaltoDeUmaHoraParaFrente/ParaTras...`,
   `myTrintaMinParadoSemAccComSaltoNoMeio...`. Correção: `tripOffset` (referencial civil da viagem) usado em segmentos, checkpoint e fim,
   e **reancoragem do início** a cada salto detectado (`civilJumps++`), também no `movingMark`. Idem em `TripRecorder`.
   Obs.: `MyTrip.durationMs()` já vinha dos contadores monotônicos; o defeito era o carimbo `endMs`.
4. **Salto + reboot na mesma viagem** (sem a reancoragem): a órfã/restaurada fechava num carimbo do referencial antigo e a viagem nova
   (hora civil real) nascia ANTES do fim dela (sobreposição, −1 h) ou a retomada era recusada (+1 h, queda de ~1 h). Falhavam os 4
   `*SaltoNoMeioEDepoisReboot*` ao desligar a reancoragem; passam com ela. Decisão de projeto: o "Gravando desde" passa a refletir a
   hora civil nova (antes ficava fixo e fim−início absorvia o salto); `TripFuelCoverageTest.relogioCivilAlterado...` foi ajustado de
   acordo (`startMs` = original − 1 h líquida após +1 h e −2 h).
3. A lógica interna de `MyTripRecorder` (dt, timeouts, ACC) já era monotônica: sem mudança.

## Cenários cobertos (`TripClockC06Test`, 24 testes, relógios falsos independentes, só `MemoryTripRepository`)
ACC real 1→0 parado fecha após confirmação (My e TR, com e sem salto); sem ACC + >5 km/h inicia com confiança baixa e fecha por tempo
parado (29 min aberta / 31 min fechada, fim = último movimento); perda de CAN/OBD parado (velocidade null, 5–10 min) não encerra nem
soma km/movimento; salto NTP ±1 h dirigindo, parado e na espera (mesma distância e duração do controle sem salto); reboot (mono volta a 0)
com viagem aberta: retoma dentro da janela (mesmo id, sem duplicata), fecha como queda de energia fora dela, civil para trás não retoma
nem duplica a órfã, tempo parado pré-boot continua contando no timeout; salto + reboot na mesma viagem (TR e My, +1 h/−1 h, retomada e fecho, sem sobreposição); resumo diário não trata registro legado
(`fuelGapMs<0`, `calcVersion 0`) como completo (`anyLegacy` e `partial`). Gradle: `testEvalDebugUnitTest testLauncherDebugUnitTest` verdes.

## Decisão de projeto (reboot de `TripRecorder`)
Entre boots só existe a hora civil gravada: a lacuna é conferida **uma vez** em civil no primeiro dado real (voltou ou >10 min = fecha
no último movimento; senão retoma e ancora o monotônico preservando o tempo parado já decorrido). `lastMovingMs` salvo agora é
`início + duração monotônica` (nunca < início, evita `restore` recusado após salto −1 h).

## Fica para o campo / pendências
- **Qual relógio civil está certo** (sem RTC, GPS/NTP corrige depois) não é verificável offline: a reancoragem assume que o relógio
  novo é o correto; `civilJumps` marca a viagem. Trechos já gravados antes do salto (segmentos/checkpoints antigos no banco) ficam no
  referencial antigo até o próximo checkpoint (≤15 s).
- Reboot SEM salto detectado, mas com civil anterior ao último checkpoint (RTC zerado no boot): a viagem nova pode ter `startMs`
  menor que o `endMs` da órfã (sobreposição só de carimbo; ids distintos, sem duplicata). Só o campo confirma o RTC da central.
- Spec pede também "dump sanitizado de viagens sintéticas" e "diagnóstico pós-retomada": não feitos nesta tarefa.
- `MyTripService.onTick` conferido: `BoardFeed:221` passa `(now, mono)`; o overload antigo passa `(now, now)`. Sem mudança.
- `TripRecorder.finish(now)` (BoardFeed, "Zerar viagem") continua recebendo hora civil e converte pelo offset do último tick.
- **29 viagens / 198,9 km reais**: sem cópia do SQLite no repositório; nenhuma mudança de schema ou de persistência do histórico foi feita
  (sem migração nova). Validação com o banco real fica para cópia descartável quando houver. `ObdOwnership` fail-closed: já coberto por
  `ObdOwnershipFailClosedTest`, não alterado.
