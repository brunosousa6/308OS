# Revisao independente: estabilizacao (git diff 1f1526e..1490ead -- android/)

Escopo: somente leitura do intervalo imutavel. Nenhum arquivo do app alterado. Nao foi executado build/teste.
Classificacao: confirmado = lido no codigo; provavel = depende de comportamento da NWD nao verificado.

## Confirmacoes (sem achado)
- Guardas NwdTxGuard / ObdGuard / NwdReadOnlySweepTest: nenhum arquivo de guarda no diff (git diff --name-only). Confirmado.
- keys/KeyEventReceiver: so registerReceiver (ACTION com.nwd.action.ACTION_KEY_VALUE), le extras e loga; mapa SteeringKeyMap.disabled(); nenhum sendBroadcast/transact. Confirmado: somente recepcao.
- API > 25: nenhuma API acima de 25 nas linhas adicionadas (java.util.function.BooleanSupplier e API 24; minSdk 25).
- Migracao: sem subir user_version; colunas aditivas com DEFAULT legado (-1/0/'legado'); idempotente; vc 27 le por lista explicita de colunas (premissa do autor, nao testada por mim contra o APK 27).
- CallMonitor.Needed padrao false: AA recebe estado via hub independentemente do OBD; VehicleApi substitui `needed` (CallMonitor.start sobrescreve quando n != null). OK.

## IMPORTANTE
1. NwdCarMerger.java:234,245 criterio (c) "quadro repete por inteiro o anterior" renova a velocidade.
   Cenario (provavel): o servico NWD reentrega o ultimo objeto em cache (rebind do provider, reinicio do receiver, reenvio por evento sem mudanca) com bruto identico a lastRaw[o]: repeat=true, a velocidade retida (ex.: 80 km/h, vencida) volta a FRESH com receivedAtMs novo, mesmo com o carro parado. E exatamente o "dado velho tratado como novo" que o DATA-01 quer eliminar. A premissa "objeto republicado = entrega real" nao esta verificada.
   Correcao: exigir (c) so quando receivedAtMs - lastAt[o] for compativel com a cadencia observada, ou desligar (c) ate haver captura de campo; no minimo registrar contador de renovacoes por (c) no log para calibrar.
2. Velocidade CAN constante sem OBD (NwdCarMerger.SPEED_LIMIT_MS=3 s; NwdCanProvider.speedSignal; BoardModel.signalExpired:214-216 e direct():536).
   Degrada de forma honesta (Reading "vencido", speedLive=null, sem inventar), mas ha efeitos colaterais reais:
   a) TripEstimator.feed:97 e MyTripRecorder.account:156 nao seguram a ultima velocidade: em cruzeiro com controle de velocidade a distancia integrada vai a ~0 apos 3 s (cai em gapMs). Distancia/tempo em movimento da viagem ficam subestimados; so gapMs sinaliza.
   b) Todo semaforo sem OBD: velocidade 0 muda a assinatura uma vez e vence em 3 s; parado vira gapMs, nao stoppedMs; viagem fica incomplete() por tempo (MyTrip.incomplete usa coverageTime), custo some.
   c) MyTripRecorder.feed:169-172 (ACC=false com movimento): speed null cai no else e zera noAccMoveMs; viagem sem ACC confiavel pode nunca abrir enquanto a velocidade piscar entre FRESH e vencido.
   d) Piscar de STALE na Home: nao verificado (UI fora do diff), mas o gatilho existe: cada variacao de +-1 km/h revalida por 3 s.
   Viagem fechando por isso: nao encontrado (timeouts usam lastMovingMs e 30 min / 6 h).
   Correcao: manter speedLive "retida" para integrar por ate N s marcada como estimada, ou so declarar lacuna se o OBD nao cobre; documentar na UI "velocidade CAN sem nova observacao" em vez de "vencido"; calibrar SPEED_LIMIT_MS em campo antes de entregar.
3. SqliteTripRepository.java:49-86 (+TripDbSchema.TRIP_COLS). Se addMissingColumns falhar (disco cheio, banco aberto somente leitura: o `if (!db.isReadOnly())` pula a migracao) o SELECT com TRIP_COLS novas falha e o historico aparece vazio, as escritas falham e `failed=true`. Nao perde dados, mas parece perda.
   Correcao: no fallback, ler com TRIP_COLS_V1 (colunas ausentes = legado) quando table_info nao tiver as extras.

## MENOR
4. KeyEventReceiver.java:60-69 onReceive sem try/catch; Bundle.get/keySet pode lancar BadParcelableException (extras com Parcelable desconhecido) na thread principal: derruba o app por um logger passivo. Envolver em try/catch RuntimeException.
5. TripEstimator/MyTripRecorder.account:148: reset do estimador local (cumKnown < prevKnown) faz dKnown=0 e o tick inteiro vira lacuna de combustivel. Um tick; aceitar ou reancorar via markBase.
6. TripCsv.java:35 e HistoryScreen.java:413,524: viagem legada (calc_ver 0) sai "completa" quando cobertura por distancia >= minimo, apesar de cobertura temporal desconhecida; a nova API avgIsPartial/fuelPartialKnown/coverageTime/hasProvenZero nao e usada por UI/CSV. Mostrar "legado" no CSV e marcar media parcial.
7. CallStateHub.addListener:75 entrega `last` possivelmente velho (chamada terminou sem ouvintes e sem OBD): AA suspende ate a leitura do refresher chegar; com leitura UNKNOWN fica ate UNKNOWN_GRACE_MS (5 s). EmbeddedAaProjection:onCallState: UNKNOWN por mais de 5 s durante chamada real solta a suspensao (audio do AA por cima da chamada).
8. MediaCommandRouter.java:86 `delivered++/dropped++` em volatile nao e atomico (chamadas de UI e Binder); so diagnostico. Usar AtomicInteger.
9. Obd2VehicleProvider.layers() sem chamadores no codigo de producao; lastDataAt (long nao volatil, linha 160) lido de outra thread pode rasgar em ARM32 quando for usado.
10. ObdRequestLog guarda resposta sanitizada (48 chars) incl. possivel VIN de modo 09 em memoria; sem E/S hoje. Nao exportar sem filtro.
