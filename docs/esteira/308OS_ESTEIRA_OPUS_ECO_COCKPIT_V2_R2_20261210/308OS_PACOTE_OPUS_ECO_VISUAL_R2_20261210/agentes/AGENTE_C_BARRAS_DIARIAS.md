# AGENTE C — Gráfico diário de barras com referência semanal

- **Modelo:** Claude **Sonnet**, esforço **MÉDIO**.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029`, mais SHA da branch `work/308os-eco-cockpit-r2` **após integrar A** (Opus informa SHA específico, não presumir).
- **Onda:** 2; paralelo com F, ownership separado.
- **Pode editar:** NOVOS `screens/DailyConsumptionModel.java`, `screens/DailyConsumptionChart.java`; `screens/TripCostModel.java` se integração de dados exigir; testes dessas classes. **Não** `TripCostScreen`, `TripCostChart`, `HomeScreen`, `MainActivity`.

## Implementar

1. Consumir `DailyEconomy`/`EcoPolicy` do Agente A, manter sem lógica de agregação duplicada.
2. Renderizar **sete barras** por data local e **linha horizontal** de média semanal em escala apropriada. Exibir 7 rótulos legíveis; falta de dado = sem barra e detalhe `sem viagem`, jamais 0. Unidade selecionável km/L ou L/100 km, atualização sem trocar a interpretação do ECO.
3. Selecionar barra (tap >=48dp efetivos para região de seleção) e devolver modelo textual: data, viagens, km, litros, média, cobertura, custo conhecido/estimado e fonte.
4. Canvas sem novas alocações em `onDraw`, menos overdraw, descrição acessível e legenda; screenshot API25 1024×600 após integração feita por Opus/H.
5. Preservar seis gráficos existentes: o novo gráfico diário deve ficar principal na futura tela, os demais podem virar abas.

## Aceite

- Fixture D-4 sem barra e com dia identificado; horizontal baseline sempre coincide com score ECO; teste unidade invertida (km/L mais alto melhor), NaN, preços ausentes, 7 posições, escalas.
- Nenhum `invalidate()` em loop se dados idênticos; teste mínimo de geometria/responsividade.

## Saída

Diff, nomes de métodos, testes, status; **não** alterar `TripCostScreen` enquanto E não estiver atuando; **sem commit/push**.
