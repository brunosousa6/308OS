# Correções da revisão REVIEW_20261207_ESTABILIZACAO (base 1490ead)

Nota: o relatório `docs/reviews/REVIEW_20261207_ESTABILIZACAO.md` só existe NÃO rastreado no checkout principal (C:\308OS); não está no worktree.
Classificação: confirmado = coberto por teste JVM; não verificado = depende de campo.

## 1. NwdCarMerger critério (c)
- `NwdCarMerger.onCarInfo`: (c) só renova se o quadro anterior da MESMA origem chegou há <= SPEED_LIMIT_MS (`repeatLive`). Reentrega idêntica após silêncio não renova (conta em `renewalsRejectedLate`).
- Contadores `renewalsA/B/C/RejectedLate()` (precedência a > b > c; só campos gated = velocidade); zerados em `clear()`. Não incluídos no `dump()`.
- Teste: `NwdSignalAgeTest.quadroIdenticoSoRenovaComFluxoVivo_reentregaAposSilencioNaoRenova`.

## 2. Velocidade CAN retida (sem OBD fresco)
- `BoardModel.retainedCanSpeed`: sinal CAN `speed_kmh` STALE com valor, idade <= 30 s (NwdCarMerger.STALE_MS), fonte CAN fresca e real; só quando nenhuma velocidade está LIVE (OBD fresco vence). Entregue via `TripEstimator.setRetainedKmh/retainedKmh` (NÃO integra nada no estimador) e `MyTripService.onTick -> MyTripRecorder.setRetainedKmh`. BoardFeed e NwdCanProvider não foram tocados.
- `MyTripRecorder.account`: retida > 1 km/h e passo <= 5 s: `movingMs` + `retainedMs` + `retainedKm` (distância SEPARADA, fora de `distKm`). Retida <= 1 km/h com ACC real ligada: `stoppedMs` + `retainedStoppedMs` (não é lacuna). Resto: lacuna como antes. Combustível (`fuelKnownMs/fuelGapMs/fuelGapKm`) inalterado; `TripFuelCoverageTest` segue passando.
- `MyTrip`: `retainedMs`, `retainedKm`, `retainedStoppedMs`, `totalKm()`, `measuredOnly()`; `avgSpeedKmh` usa `totalKm()`; descarte por curta usa `totalKm()`.
- Colunas aditivas `retained_ms`, `retained_km`, `retained_stopped_ms` (DEFAULT 0) em `TripDbSchema.EXTRA_COLS`.
- Regra noAcc: ACC=false com velocidade null (ou retida > 1) SEGURA `noAccMoveMs` (sem somar nem zerar) enquanto a última evidência de movimento tiver <= 30 s; velocidade viva ou retida <= 1 km/h reinicia; silêncio > 30 s expira o acúmulo.
- Testes: `TripRetainedSpeedTest`.
- Não verificado: UI/CSV ainda não mostram `retainedKm`/`measuredOnly()` (screens/ e TripCsv fora do escopo).

## 3. SqliteTripRepository
- `TripDbSchema.readableCols(have)`: v1 + extras presentes; `onOpen` calcula também em banco só-leitura; PRAGMA falho = v1. `query()` usa as colunas calculadas (campos novos = legado). Teste: `TripRetainedSpeedTest.leituraCaiParaV1...` (a parte SQLite real não roda em JVM).

## 4. KeyEventReceiver
- `parse(Extras)` + `onReceive` em try/catch RuntimeException; só o nome da classe da exceção vai ao log. Teste: `KeyEventReceiverSafetyTest`.

## 5. CallStateHub / AA
- `Snapshot.replayed/ageMs/fresh()` (reentrega com idade; `last` intacto; MonoClock injetável). `AndroidAaEngine` repassa `snap.fresh()`.
- `EmbeddedAaProjection.onCallState(state, confirmed)`: UNKNOWN depois de chamada confirmada mantém a suspensão até `UNKNOWN_CONFIRMED_HOLD_MS` = `CallGuard.UNKNOWN_CEILING_MS` (600 s) em vez de 5 s; chamada vinda de reentrega velha segue com 5 s. DESVIO da decisão ("não pode soltar"): há teto para não ficar presa se a leitura quebrar.
- `MediaCommandRouter`: contadores `AtomicInteger`. O teste de concorrência pode não falhar de forma determinística sem a correção.
- Testes: `ReviewFixesHubObdTest`, `AaCallStateTest` (2 novos; `unknownDuringCall_keepsOnlyForGraceThenReleases` renomeado para `..._releasesWhenTheTimerFires`, mesma asserção).

## 6. OBD
- `Obd2VehicleProvider.lastDataAt` volatile (teste por reflexão).
- `ObdRequestLog.mask`: pedido modo 09 com dígito na resposta (ou qualquer resposta contendo 49 02) vira `[modo 09 omitido N car]`; status do ELM sem dígito permanece. Possível falso positivo raro (diagnóstico).
