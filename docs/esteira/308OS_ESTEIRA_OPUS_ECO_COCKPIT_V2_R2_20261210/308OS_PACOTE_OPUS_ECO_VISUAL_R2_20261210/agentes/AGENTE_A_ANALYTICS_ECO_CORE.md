# AGENTE A — Daily Analytics + ECO Core

- **Modelo:** Claude **Sonnet**, esforço **MÉDIO**. **Executor:** este agente, não Codex.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029`; executar sobre `BASE_EXECUCAO` reconciliada por Opus, no SHA da onda 1.
- **Onda:** 1, simultâneo somente com B.
- **Ownership exclusivo:** arquivos **NOVOS** `android/app/src/main/java/br/os308/shell/vehicle/{DailyEconomy,EcoScore,EcoPolicy}.java` e testes próprios em `android/app/src/test/java/.../vehicle/`. Não editar `MyTrip.java`, `TripStats.java`, `TripDbSchema.java`, `MyTripService.java` sem revisão do Opus. Sem Git commit/push.

## Entrada técnica

Ler só trechos pertinentes de `TripStats.java`, `MyTrip.java`, `TripSummaries.java`, `CalibrationLedger.java` e `02_PRODUTO_DADOS_ANALYTICS_E_ECO.md`. O motor calcula com combustível estimado, origem e cobertura; não refazer contabilidade.

## Trabalho

1. Implementar série de 7 dias locais para barras: `dayStart`, `nTrips`, km cobertos, litros válidos, L/100km e km/L ponderados, custo e parcialidade, confiança, método, exclusões e dia sem viagem.
2. Calcular baseline dos 7 dias completos D-7..D-1, só viagens fechadas reais elegíveis/comparáveis, sem a própria viagem. Definir método/fuel/calibração, cobertura, quantidade mínima, km mínimos; explicar exclusões.
3. ECO (`ECO_PLUS`, `NORMAL`, `ALTO_CONSUMO`, `SEM_REFERENCIA`, `AGUARDANDO_DADOS`) com `delta=(V/R-1)*100` em L/100; intervalo ±5% e histerese no estado exibido. Nenhum verde com insuficiência/blackout.
4. Tratar custo, combustível em marcha lenta, viagens acima de 00:00, fuso/DST, dado inválido/NaN, fonte/calibração mista. Sem inferir causa de consumo.
5. APIs puras Java 8/Android API25, valores numéricos crus e nulos para ausente. Sem Android View nem SQLite.

## Critérios de aceite

- 7 dias explícitos, `NaN/null` para dia sem viagem, baseline exclui hoje, soma ponderada exata; teste fixture `120km/12,07L -> 10,0583 L/100`.
- `9,50 L100 -> ECO+`; `10,40 -> NORMAL`; `11,10 -> ALTO_CONSUMO`; falta de histórico -> SEM REFERENCIA.
- Testes de troca de unidade e notas de comparabilidade e confiança. Não trocar funcionamento de `TripStats` existente.

## Retorno ao Opus

Arquivos criados, API proposta (assinaturas reais), testes dirigidos/resultado, riscos (qualquer dado não disponível), diff resumido. **Não fazer commit ou push**.
