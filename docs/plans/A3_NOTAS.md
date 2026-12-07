# A3 — viagens, consumo e histórico (P2-07/08/09) — notas

Base abd6049 (= 217f1d7 + docs). Dados dos testes: sintéticos. Sem validação física.

## P2-07
- `MyTrip.fuelComplete()` é o predicado único de "completa": não legado, com combustível, `avgSufficient()` e lacuna efetiva (tempo <= 3 s = quantização de 1 Hz; km <= 0,05). `incomplete()`, `avgIsPartial()`, `cost()`, `fuelPartialKnown()`, CSV e resumos usam-no.
- `MIN_COVERAGE` (0,9) virou só suficiência (`avgSufficient()`): média parcial útil com rótulo "*"/"parcial"; nunca completude. Litros faltantes não são extrapolados.
- Resultado dos 3 probes do TripAudit: 95% do tempo = parcial, sem custo, CSV "parcial"; legado 100% da distância = sem custo, resumo `partial`+`anyLegacy`; mensal preserva a qualidade.
- Raise: líquido `max(0, obdL - raiseObdL)`; lacuna reconciliada limitada pela lacuna (`effectiveFuelGap*`); lacuna anterior à janela continua lacuna (teste). Limitações de `TRIP_AB_DELTA.md` mantidas (litros do Raise derivados de acumulados arredondados; VE 0,80 não calibrada; nada reescrito no passado).
- Assertivas existentes alteradas: `MyTripModelTest.trip()` agora é fixture v2 sem lacuna de tempo (antes legado; legado deixou de sustentar custo, por contrato); `csvNuncaChama...` indexa colunas por nome do cabeçalho (colunas novas ficam no fim). Nenhuma assertiva enfraquecida.

## P2-08
- `avgSpeedKmh()` = `distKm`/duração (base principal). Novo `totalAvgSpeedKmh()` = `totalKm()`/duração (estimado, número separado). 10 km + 2 km retidos/1 h: 10 km/h principal; total estimado 12 km/h.
- `TripPresenter`: `coverage()` não retorna cedo sem combustível; `retainedNote` inclui `retainedStoppedMs` (zero retido, 0 km); `MyTripView` ganhou `retention`, `total`, `speed`; `summary()` leva a marca de retenção; `retentionShort()` p/ colunas compactas.
- `HistoryScreen`: linha com retenção, detalhe com nota e total, resumos com Σ retenção, "parcial"/"inclui legado".
- CSV esquema 2 (`TripCsv` javadoc): 26 colunas antigas na mesma ordem; mudam de significado só `velocidade_media_kmh` (agora distância registrada/duração) e `qualidade` (novo valor `parcial`). Novas no fim: retencao_km, total_estimado_km, velocidade_media_total_estimada_kmh, movimento_retido_s, parado_retido_s, cobertura_temporal_pct, lacuna_combustivel_km, lacuna_raise_reconciliada_s, versao_calculo, qualidade_registro, parametros_combustivel, base_media_velocidade, esquema_csv. Vazio = desconhecido.
- `CALC_VERSION` 2 -> 3 (retenção contabilizada); `CALC_FUEL_MIN` = 2 é o discriminador de legado de combustível (`legacyFuel()`); `retentionKnown()` = `calcVersion >= 3`. Registros v2 anteriores: retenção vazia (desconhecida) no CSV, não somada nos resumos (`retentionUnknownTrips`). Sem coluna nova: A4 só precisa persistir `calcVersion` (já existe).

## P2-09
- E11 CONFIRMADO e reproduzido (`TripReliabilityV2Test.idleTimeoutFechaTempoELitrosDaMesmaJanela` falhava sem a correção): `IDLE_TIMEOUT` só descontava `tailStopped`/`tailGap`; ficavam `fuelKnownMs/GapMs/ZeroMs`, `obdFuelL` (litros da marcha lenta), `retainedStoppedMs` e movimento retido.
- Correção: no 1o tick sem movimento tira-se um marco (`snapshot`, 1x por parada, não por frame); `IDLE_TIMEOUT` fecha com o marco (tempo, litros, lacunas, retenção e Raise da mesma janela). Fallback antigo se não houver marco.
- Relógio civil alterado: duração vem do monotônico; `civilJumps` conta; sem duração negativa (teste). Retenção sobrevive à retomada e o ID não duplica (teste). Reboot/queda entre checkpoints/escrita falha/fechamento assíncrono: cobertos pelos testes existentes de `MyTripRecorderTest`/`TripPersistTest`; ordem de commits assíncronos fora de ordem é contrato do A4 (FIFO; nunca reabrir viagem fechada) — não verificado aqui.
- Boot: `MyTripService.isPlannedRestart(prepEl, prepEpoch, nowEl, nowEpoch)`; época = `currentTimeMillis - elapsedRealtime`, tolerância 10 s (`BOOT_EPOCH_TOL_MS`); marca sem época = não planejada (divide, não funde). `/proc/sys/kernel/random/boot_id`: NÃO VERIFICADO nesta ROM. Teste Android efetivo da política = P2-10.

## Patches para outros donos
- **AaTripColumn:160** (A5/principal): `t.avgSpeedKmh()` agora é a média principal (registrada); acrescentar `TripPresenter.retentionShort(t)` ao lado da distância e, se couber, `v.total`.
- **Home/SplitScreen** (principal/A5): usar `MyTripView.retention`, `.total`, `.speed`; litros/média com `*` quando `partial`; sem custo.
- **A4:** nenhuma coluna nova. Persistir `calcVersion` (3 em registros novos). Contrato de ordem: commit de fechamento nunca sobrescrito por checkpoint antigo.
