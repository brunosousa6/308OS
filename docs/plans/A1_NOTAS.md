# A1 — notas P2-01/02/03 (2026-12-07, worktree p2-a1, base abd6049)

Classificação: **código** = implementado e coberto por teste JVM; **reprodução** = defeito reproduzido em teste antes da correção; **campo pendente** = precisa da central.

## P2-01 — recepção × evidência (código + reprodução)
- Reprodução (antes da correção): 80 km/h em t1/t2/t20/t21 → `freshFloatAt(SPEED, 21_100)` devolvia 80 (falha: "replay em t21 não é observação nova expected null, but was 80.0"). Causa: `lastAt[o]` era atualizado também no quadro recusado e o critério (c) comparava com ele.
- `NwdCarMerger`: recepção (`lastAt`) separada da evidência (`evAt[o]`, só avança quando a velocidade renova). Critério (c) = quadro idêntico ao anterior da origem **e** `0 <= t - evAt <= 3 s`. Quadro fora de ordem não toca o estado da origem (`outOfOrderFrames()`). Limiar de 3 s inalterado.
- Decisão aceita pelo principal: a 1ª velocidade após `clear()`/rebind é guardada mas **não confirmada** (`Obs.unconfirmed`, estado STALE, `freshAt` = null) até evidência do grupo (b: velocidade/vel. média/mSpeedUnit mudou; c: quadro idêntico com fluxo vivo). Em movimento o `mSpeedUnit` oscila, então confirma rápido; parado a 0 km/h cai no fallback OBD até a 1ª mudança. Efeito colateral: 9 testes existentes que alimentavam um único quadro ganharam um 2º quadro de confirmação.
- `generation()` sobe em cada `clear()` (ativação, `onLinkLost`, serviço fora).
- Limite conhecido (não resolvido, depende de campo): sequência de quadros idênticos a < 3 s uns dos outros mantém a velocidade "viva" indefinidamente (critério c, herdado). Se o serviço republicar cache a 1 Hz, isso é indistinguível; o campo precisa medir.
- Relógio (E04, C1): `NwdCarMerger` e `NwdCanProvider` passam a `MonoClock.ELAPSED` por padrão; o provider repassa o seu relógio ao merger (antes criava `new NwdCarMerger()` com SYSTEM). `NwdCanBinderLink:375` e `BoardFeed:187` trocados para ELAPSED (cessão do principal; só essas duas linhas). Sono de 20 min com elapsed andando: teste `sonoDe20MinComElapsedNaoReviveCache`.
- `SpeedSample` (novo, `vehicle/SpeedSample.java`) e `NwdCanProvider.speedSample(monoMs)`. Estados VALID / RETAINED (inclui "aquisição não confirmada") / ABSENT; `generation`, `ageMs` = idade da última observação, `simulated` sempre false no provider NWD.

## P2-02 — idade de TripInfo atrasado (código)
- `Stamped.atMs` passa a ser a **estimativa monotônica da publicação** = `nowMono - (nowWall - horaDaLinha)`; novo `readMs` = quando o app leu; `wallMs` = hora civil da linha (publicação).
- `preSessao` vale sempre para linha com hora (backlog tardio continua backlog); sem hora só no aquecimento. Novos resultados `NO_TIME`, `FUTURE` (> agora + 1,5 s), `OUT_OF_ORDER` (linha mais velha ou repetida da última aceita do tipo), com contadores `noTime()/future()/outOfOrder()`. Nada é "corrigido para agora".
- Fuso/ano: linha em fuso 3 h atrás vira PRE_SESSAO, 3 h à frente vira FUTURE; virada de ano coberta. Salto civil: detector existente (5 s) inalterado.
- Teste `depoisDoAquecimentoOFluxoEAoVivoSemComparacaoCivil` (premissa errada) substituído por `backlogAnteriorASessaoEntregueDepoisDoAquecimentoNaoViraAoVivo`; novo `linhaLidaTrintaSegundosDepoisMantemIdadeDeTrinta` (10:40:05 lida 10:40:35 → idade 30 s) e geração velha do leitor não publica.
- `RaiseTrip` (ok sem edição): `age = now - s.atMs` já é a idade de publicação; `age < 0` → "relógio inconsistente".
- **Impacto em `TripRaiseDelta`/A3**: `TripRaiseDelta` não lê timestamps. O consumidor é `MyTripRecorder.obs` (A3): usa `arrival = now - max(km.ageMs, avg.ageMs)` para detectar quadro novo (`arrival > raiseArr + 1000`) e `age > RAISE_FRESH_MS` para ignorar quadro velho no meio da viagem. Com a nova semântica `arrival` = publicação (não leitura): uma linha lida 30 s tarde é tratada como velha (correto), e `raiseArr` deixa de andar com a hora de leitura; duas linhas publicadas na mesma ms não existem. A3 deve conferir `RAISE_FRESH_MS` (se < 30 s, quadros atrasados não entram no delta; é o comportamento desejado).
- Campo pendente: a hora da linha é a hora de **publicação no log**, não do barramento; `logcat -v time` usa o fuso do processo logcat (assumido igual ao do app).

## P2-03 — sonda e relatório (código)
- Sonda v2: canais speed/slow/trip33/34/35 com ID de sequência, descartes (overrun) e `mismatch`; estágios read → board(entrada) → model → layout → pixel. `onModelEnd`, `onLayout(ch,seq,t)`, `onPixel(ch,seq,t)` existem mas **não têm chamador** (layout/pixel = "não medido" no relatório). Resumo `fmt=v2 clk=elapsed`, `nome=nN/p50/p90/p95/max/tT`.
- Desligada: ganchos leem um `volatile boolean`; teste prova 0 consultas ao flag em 5000 eventos (só o `poll` de 10 s toca o arquivo).
- `tools/canlat_report.py`: critérios fixados e ecoados no JSON (limite 250 ms, N mín. 30 / 5, estágio final exigido = model, p50 por janela), proveniência (`--proveniencia`, padrão `desconhecida`), origem dos relógios, cobertura por canal/estágio, lacunas. Só cadência → inconclusivo; canal lento 800/900 ms → "lento em t0_t2_slow"; sem TripInfo → lacuna "ausente na captura"; formato v1 legado ainda lido (sem p95).

## Patch para o principal (não aplicado; arquivos dele)
1. **BoardFeed.onVehicle**, depois de `model.update(now, mono, s, obd, can);` (~linha 195):
   `if (CanLatencyProbe.on) CanLatencyProbe.get().onModelEnd(MonoClock.ELAPSED.nowMs());`
2. **VehicleApi:76** `CanLatencyProbe.get().poll(lastStepAt, now, MonoClock.ELAPSED.nowMs())` — pode ficar; só `lastStepAt` (SYSTEM) agenda o poll. Não trocar o relógio de `lastStepAt`/deadlines OBD.
3. **Produzir `SpeedSample`**: em `VehicleApi` logo após `lastCan = nwdCan.read(now)` (linhas ~85/119/125) guardar `lastSpeedSample = nwdCan.speedSample(MonoClock.ELAPSED.nowMs())` e expor `VehicleApi.speedSample()`; o scheduler OBD (A2) lê só isso (`valid()` = VALID com valor e não simulado). Gerações antigas (`generation` menor que a última vista) não valem. Só usar `VALID` para dispensar 010D.
4. A UI pode ligar `onLayout/onPixel` com `currentSeq(ch)` quando houver gancho; sem isso o relatório continua dizendo "nao medidos".
