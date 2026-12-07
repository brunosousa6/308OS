# DATA-01 e TRIP-01: notas de implementação

Base: main 1f1526e (0.6.6, vc 27). Sem `git add`/commit. Nada tocado na central. Classificação: **confirmado** = lido no código/testado na JVM; **provável** = premissa de projeto; **não verificado** = depende de campo.

## DATA-01 (validade por sinal)

Causa (confirmada no código, não provada como causa dos 92,1 km x 68 km):
1. `NwdCarMerger.onCarInfo` renovava `at[i]` para qualquer quadro com o campo não nulo. O objeto do carcase leva velocidade/rotação/odômetro copiados pelo AbsSender, e um quadro disparado por outro campo leva o valor antigo dos demais.
2. O snapshot CAN não tinha carimbo por sinal; `BoardModel.Src.ageOf` caía na idade do snapshot (~0 s) e `direct()` tratava como LIVE um valor de até 30 s.

Correção:
- **Contrato por sinal** (velocidade): valor retido (`Signal.value`), origem (`NWD CAN · CarInfo`), recebido-em (monotônico; `Obs.carriedAgeMs`), observado-em (`Obs.ageMs`, o que vale para validade), medido-em: NÃO existe no provedor e não é inventado, qualidade ("observada" / "retida (sem nova observação)"), estado LIVE/STALE/ausente. Vai em `VehicleSnapshot.carSignals["speed_kmh"]` (mapa novo, separado de `signals` para não ativar a semântica "validade por sinal" do OBD em SensorCharts/EngineInfo).
- **Heurística de "nova observação"** (só campos `gated`; hoje só `SPEED`): renova (valor e instante) se (a) o campo não tinha valor, ou é o 1º quadro da origem e o valor difere; (b) o grupo do sub-tipo 3 (velocidade, velocidade média, mSpeedUnit) mudou em relação ao quadro anterior da MESMA origem; (c) o quadro repete por inteiro o anterior da mesma origem (objeto republicado). Caso contrário o quadro só "carrega" o campo (diagnóstico). 
- **Limite (provável, não verificado em campo)**: o serviço só publica na mudança, então velocidade constante com o resto do objeto mudando (rotação) não se distingue de "outro campo mudou" e envelhece após o limite; o OBD cobre, senão é lacuna. Quadros sem `raw` (testes) não têm o critério (c).
- **Limite por métrica**: velocidade = `NwdCarMerger.SPEED_LIMIT_MS` = 3 s (conservador; **PENDENTE DE CALIBRAÇÃO**: medir a cadência real do sub-tipo 3 com a central ligada). Demais campos continuam em `STALE_MS` = 30 s (só exibição; nunca integram). Campos lentos (odômetro, Trips, temperaturas, tensão) e por evento (ACC, setas, cintos) NÃO foram gated: ficam horas constantes e o serviço só publica na mudança; ACC precisa continuar conhecida (a ignição confiável do gravador depende dela).
- **Seleção de fonte**: CAN vencido -> `speedKmh` null + `stale` + `carSignals` STALE -> `BoardModel.direct()` cai para OBD (`Src.signalExpired` usa `limitMs`). Ambos ausentes: leitura não LIVE; `speedLive` null; `TripEstimator` não integra.
- **Relógios**: idade em monotônico (merger/provedor já eram). `BoardModel.update(wall, mono, ...)` integra a viagem local pelo monotônico; `MyTripRecorder.feed(wall, mono, ...)` roda no monotônico e converte para civil só ao gravar início/fim/checkpoint/trechos. `BoardFeed` passa `MonoClock.ELAPSED` (conta suspensão: sono longo = lacuna). Mudança do horário civil > 5 s incrementa `MyTrip.civilJumps`. Reboot: merger é limpo em `activate`/`onLinkLost`/serviço caído; nada compara monotônicos de boots diferentes; a viagem é retomada pelo horário civil do checkpoint.
- **Raise**: nenhum campo Raise teve `UNVERIFIED` alterado (RaiseTrip/RaiseConfidence/NwdTripStore intocados).
- **Bug 07e012c** (Trip A vencida trocada por viagem local) não foi recriado: `promoteRaise`/`promote` intocados.

## TRIP-01 (cobertura de combustível)

Causa do falso 100% (confirmada): `TripEstimator.fuelBaseKm` só cresce com km; parado (v=0) sem MAF não soma nada, então cobertura por distância ficava 10/10, `gapMs=0`.

Correção (caminho existente, sem segundo gravador):
- `TripEstimator.fuelKnownMs()` / `fuelZeroMs()`: tempo com velocidade válida e combustível conhecido (vazão válida, ou motor parado COMPROVADO = rotação real atual < 1 rpm com o carro <= 1 km/h). ACC sozinha nunca prova.
- `MyTripRecorder`: lacuna de combustível por TEMPO (`fuelGapMs` = tempo sem informação, inclui lacunas de velocidade e intervalos grandes) e por DISTÂNCIA (`fuelGapKm`), separadas de `gapMs` (velocidade). `fuelKnownMs`, `fuelZeroMs` (zero comprovado).
- `MyTrip.incomplete()` = cobertura por distância OU por tempo < 90%. `cost()` null se incompleta. `avgKmPerL()` = `fuelKm/fuelL` (km cobertos / litros do mesmo intervalo; null com `fuelL<=0` ou `fuelKm<1`). `avgIsPartial()` = `incomplete()`.
- **Estados**: observado/derivado do Raise = `FuelBasis.MEASURED`; estimativa OBD (MAF ou MAP/VE) = `ESTIMATED` (continua estimada mesmo 100% coberta); zero comprovado = `hasProvenZero()`/`fuelZeroMs`; desconhecido = lacuna (`fuelPartialKnown()`), `FuelBasis.UNKNOWN`.
- **Reconciliação Raise**: `TripRaiseDelta.observe(..., fuelGapMs, fuelGapKm)`; cada janela VÁLIDA (critérios existentes: >= 5 km, arredondamento, distância compatível) devolve a lacuna acumulada entre seus extremos (`Result.fuelGapMs/Km`); `MyTrip.raiseGapMs/Km`. Lacuna efetiva = `fuelGapMs - raiseGapMs`. Litros não duplicam (já deduplicados por `raiseObdL/Km`). Premissa (provável): litros do Raise (km x média L/100) incluem o consumo em marcha lenta dentro da janela.
- **Método e parâmetros por viagem**: `fuelMethod` ("maf", "map_sd", "maf+map_sd"), `fuelParams` ("ve=0.80;fator=1.00;afr=..;etanol=.."; mudança no meio vira "|...") e `calcVersion`/`quality`. VE 0,80 padrão segue NÃO calibrada; nada ajusta fator automaticamente.
- **Retomada**: `resume()` restaura os contadores novos (a queda conta como lacuna de combustível); viagem legada retomada continua legada (`fuelGapMs=-1`). Id preservado, uma linha só.
- **Desconexão OBD/AA**: não são entrada do gravador; só ACC real, velocidade e timeouts existentes abrem/fecham. Testado: OBD perdido 30 min e tudo mudo 10 min com ACC ligada mantêm a mesma viagem. (Android Auto não tem nenhum caminho até o gravador: confirmado por leitura, sem teste dedicado.)
- Eventos de perda/retorno: aproveitados `gapMs`, `resumes`, `fuelGapMs`, `civilJumps` (sem tabela nova de eventos).

## Migração SQLite (sem subir VERSION)

`TripDbSchema.VERSION` continua 1 (a vc 27 lançaria `onDowngrade` com 2). `SqliteTripRepository.onOpen` (não somente leitura) lê `PRAGMA table_info(trips)` e aplica `TripDbSchema.addMissingColumns` (ALTER TABLE ADD COLUMN só das ausentes, em transação, idempotente). Colunas novas (todas `NOT NULL DEFAULT`): `calc_ver` 0, `quality` 'legado', `fuel_known_ms` 0, `fuel_zero_ms` 0, `fuel_gap_ms` -1, `fuel_gap_km` -1, `raise_gap_ms` 0, `raise_gap_km` 0, `fuel_method` '', `fuel_params` '', `civil_jumps` 0. Banco novo já nasce com elas (`DDL_TRIPS`); `DDL_TRIPS_V1` guarda o DDL antigo para teste.

Compatibilidade com a vc 27 (confirmado por leitura): `SqliteTripRepository.query` usa lista explícita de colunas (`TripDbSchema.TRIP_COLS` da época), então colunas extras são ignoradas; a gravação é `CONFLICT_REPLACE` só com colunas v1, e como as novas têm DEFAULT a linha reescrita volta a legado (sentido correto). `fromRow` de linha v1 = qualidade legada, `fuel_gap_ms=-1`, `incomplete()` só por distância (comportamento antigo), nunca "completa" retroativamente; `effectiveFuelGapMs()` = -1 (desconhecido).

**Não verificado**: o caminho real `SQLiteOpenHelper`/`PRAGMA table_info` não roda na JVM (sem Robolectric, sem dependência nova). Testado só a camada pura. Validar no aparelho/emulador com um banco criado pela vc 27 (abrir com o APK novo, conferir linhas e colunas; voltar à vc 27 e listar).

## Pendências / riscos
- Calibrar `SPEED_LIMIT_MS` com a cadência real do CAN (medir com central ligada).
- Parado sem nenhum quadro CAN novo por > 3 s a velocidade 0 envelhece: vira lacuna de velocidade (antes ficava "parado" até 30 s). OBD cobre se estiver ativo.
- Tempo de cobertura 90%: pode marcar viagens reais como parciais se o OBD tem lacunas curtas frequentes. Ajustar `MIN_COVERAGE` só com dado de campo.
- `engineOff` por rotação 0 depende de a rotação LIVE ser real (CAN rpm 0 ou OBD); provável, não verificado.
- Contratos para UI-01/OBD-01: ver o retorno do agente.
