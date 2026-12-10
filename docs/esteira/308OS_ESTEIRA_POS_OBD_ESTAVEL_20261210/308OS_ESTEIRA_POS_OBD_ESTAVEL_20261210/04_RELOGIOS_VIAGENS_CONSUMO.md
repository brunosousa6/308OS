# Corrigir relógios, viagens e consumo antes da ROM 0.5

## C02 — bug P0 identificado no GitHub

**Caminho real:** `BoardFeed.update()` calcula `long now = System.currentTimeMillis()` (hora civil) e `long mono = MonoClock.ELAPSED.nowMs()` e chama `BoardModel.update(now, mono, ...)`. Dentro de `BoardModel.update` o `TripEstimator.feed(monoMs, ...)` registra `lastSpeedMs` monotônico. Porém `BoardModel.estimateAvg(...,nowMs)` e `estimateTrip(...,nowMs)` chamam `localReading`, que faz `nowMs - trip.lastSpeedMs()`; mistura wall clock desde 1970 com tempo monotônico desde boot. Na foto 'vencido há 499126 h' é consistente com essa diferença.

**Correção esperada, sem criar bug lateral:**

1. Adicionar teste que falha na HEAD atual (`BoardModelTest` ou classe nova): `wallNow=2026-12-10 08:39`, `monoNow=...` em poucos minutos, duas amostras reais de velocidade, média estimada. A idade deve ser de segundos, não de décadas. Testar também `lastSpeedMs==-1` e dado sem renovação.
2. Passar `monoMs` explicitamente a `estimateAvg`, `estimateTrip` e `localReading`, ou unificar base via tipo/classe que impeça confusão. **NÃO** mudar a validação wall-clock dos snapshots do CAN/OBD nem a hora civil da viagem.
3. Buscar outras misturas em `BoardModel`, `TripEstimator`, `TripRecorder`, `NwdTripStore`, `MyTripRecorder`, `TripPresenter`; separar semântica `wall timestamp` para persistência/exibição e `elapsedRealtime` para TTL/duração.
4. Casos adversariais: reinicialização fria, suspensão/retomada, NTP/GPS salta +1h/-1h, `mono` reinicia em 0 após reboot, viagem restaurada, aparelho sem RTC, valor antigo já vencido, atualização de foto com APP abrindo.
5. Teste que nenhum valor obsoleto volta `LIVE` após reiniciar e que a UI exibe `indisponível` se a idade não pode ser calculada com segurança.

## C05 — consumo MAF vs. MAP Speed Density

O screenshot marca ~5,9–6,5 km/L, 11,8 km / 35 min / ~1,99 L / R$11,95. Os números são aritmeticamente coerentes entre si, mas isso NÃO os valida fisicamente. `BoardModel.airGs` prefere MAF medido e, quando MAF nulo, usa `SpeedDensity.airGs(MAP,RPM,IAT,cilindrada,VE)`. `TripEstimator.litersPerHour` converte ar com AFR/densidade de combustível; `VehicleProfile` contém VE inicial 0,80, tanque 60 L, presets de mistura. Sem MAF/sensor de fluxo de combustível, a estimativa é sensível a VE, AFR e teor de etanol.

Checklist técnico:

- Verificar o perfil real do veículo; o usuário já descreveu 308 **2013 1.6 manual**, mas o JSON do repositório é **2015 EC5 Flex**. Confirmar motor, combustível, capacidade tanque e origem das premissas antes de promover qualquer cálculo.
- Auditar filtros por idade em MAP, RPM, IAT, throttle e speed; nenhuma variável vencida entra em vazão nova. Se MAF não anunciado, não tratá-lo como falha técnica.
- Traçar origem `MODE01_MAP`/`RPM`/`IAT` → `MAP_SD` estimado → L/h estimado → km/L estimado → litros/custo estimados; nunca trocar etiqueta por `medido`.
- Revisar fuel cut-off para não declarar 0 L/h sem evidência. Revisar transições parado/movendo, zero divisors, saída de marcha lenta, gaps de sinal, limites numéricos, calibrador de VE.
- `Cobertura completa` = continuidade de dados suficientes para computar estimativa; não prova exatidão. Mostrar distintamente `Cobertura dos dados` e `Precisão não calibrada/estimativa`.
- Não substituir consumo do veículo por número fictício quando não houver validação. Maior confiança virá de comparação controlada com abastecimentos reais e Trip A/B original quando forem capturados.

## C06 — viagens e ignição

Na foto: `Gravando desde 08:03 · SEM ignição confiável (fim por tempo parado, confiança baixa)`. `MyTripRecorder` utiliza ACC real se existir; sem ACC usa movimento e timeout de inatividade, evitando fechar a viagem após perda breve de OBD. Isso já é uma estratégia conservadora: não a remover.

Testes exigidos usando relógios falsos e banco descartável:

- ACC válida 1→0 com velocidade <=1 km/h, fechamento após regra de confirmação.
- ACC ausente, movimento >5 km/h, início com `low confidence`, parada longa e fim por timeout.
- Perda de CAN/OBD durante parada no sinal: NÃO encerrar/fabricar movimento.
- Viagem anterior aberta em reinicialização (power loss) deve finalizar/retomar somente se os critérios forem cumpridos, sem viagens sobrepostas.
- Dois processos `launcher/eval` não podem possuir OBD ou gravar simultaneamente; manter `ObdOwnership` fail-closed.
- Histórico existente: migrar exclusivamente sobre cópia do SQLite; confirmar 29 viagens/198,9 km não serão duplicadas/alteradas por upgrade.
- Resumo diário não deve misturar registros antigos com cobertura desconhecida como se tivessem 100% de combustível válido.

Saídas: `tests/` + `android/app/src/test/`, diagnóstico pós-retomada, dump sanitizado de viagens sintéticas, documentação `docs/research/TRIPS_CLOCK_CONSUMPTION_20261210.md`.
