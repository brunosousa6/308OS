# 02 — Especificação funcional: consumo diário, barras, ECO e insights

## 2.1 Experiência que o usuário deve ver

### Cockpit Home — durante uma viagem

- **DESDE A PARTIDA**: consumo médio atual em km/L (toque alterna L/100 km), km, litros, duração, custo aproximado com origem, confiança e preço usado. Se não há preço, `—`, nunca R$ 0,00.
- **ECO 🍃** ao lado/abaixo da média, em três estados relativos (ECO+, normal, acima da média), e estado `SEM REFERÊNCIA` quando não há dados comparáveis. Não usar verde para dado não confiável.
- Microtexto: `X% melhor que sua média recente` ou `X% acima da média`, com referência `7 dias anteriores` e `Estimado/sem calibração` quando aplicável.
- Marcha lenta: mostrar `L/h` e litros/custo acumulados, mas **não** km/L ou classificação ECO antes de km suficientes; nunca gerar “infinito” ou 0 km/L.
- O indicador não é coaching de direção: sem alertas intrusivos, sons, vibrações ou incentivos à condução imprudente.

### Tela `Viagens e Custos`

- Guia inicial: resumo 7 dias: consumo ponderado, total km, total L, custo conhecido (se parcial, com aviso), número de viagens e uma leitura de tendência.
- **Gráfico principal**: 7 barras por dia **em L/100 km ou km/L**, dias locais do calendário, uma linha horizontal com a **média de referência dos 7 dias COMPLETOS anteriores ao dia atual**. Renderizar cada dia (inclusive sem viagem). Seleção da barra mostra km cobertos, L contabilizados, nº de viagens, cobertura, origem e custo conhecido. Dia sem viagem = vazio/sem barra; não 0.
- Modo km/L é uma transformação de exibição por dia (`kmCoberto/L`, sem mudar a lógica do score). Em ambos, legenda deixa claro que **menor L/100 km é melhor; maior km/L é melhor**. A linha muda de escala na apresentação, nunca na comparação.
- Além das barras: gráfico de custo diário, tendência 7/30 dias, lista de viagens e detalhe. Reaproveitar os seis gráficos existentes, reorganizando prioridade; não criar 12 mini-gráficos ilegíveis.
- Filtros: Hoje, 7 dias, 30 dias, Tudo; custo parcial e cobertura/qualidade; atalho claro na Home e na área Carro.

## 2.2 Matemática correta e definição do período

- **Unidade interna canônica:** `litros_por_100km = 100 × Σlitros_validos / Σkm_cobertos_validos`.
- **km/L exibido:** `Σkm_cobertos_validos / Σlitros_validos = 100 / L100` (não fazer média simples de médias por viagem/dia).
- `MyTrip.fuelKm()` e `MyTrip.fuelL()` são a primeira referência da contabilidade; não usar `distKm` se a cobertura de combustível estiver incompleta para fabricar km/L. Preservar consumo de marcha lenta nos litros; nunca adicionar km parado.
- **Agrupamento diário R2:** data **LOCAL de início da viagem fechada**, como `TripStats.aggregate()` e `TripSummaries.group()` já fazem. Viagem cruzando 00:00 vai para o dia da partida. Colocar isso na ajuda do gráfico. Só migrar para divisão real por dia quando houver segmentos/ticks com timestamps verificáveis.
- Janelas por calendário local (timezone do aparelho) com tratamento de mudança de DST. Não calcular “dias” por `7×86.400.000` para agrupar barras; usar Calendar/periodStart. O baseline começa à meia-noite local de D-7 e termina antes de D (hoje). Não usar o dia atual para estabelecer o benchmark da própria viagem.
- **Viagens reais fechadas** entram no histórico. Viagem atual (aberta) é separada e marcada `PARCIAL`. Viagens sintéticas nunca entram na base de produção.

## 2.3 Política de elegibilidade — defaults conservadores, versionados

O agente de dados deve modelar estes limiares em uma classe explícita (`EcoPolicy`) com testes, e não espalhar `if` pelo layout. São *decisões de UX*, não parâmetros comprovados da ECU.

- Uma viagem é candidata a média ECO se: `!simulated`, fechada, possui litros e km cobertos positivos, `fuelKm >= 2 km`, `coverageDistance >= 0,70`, números finitos, e origem não `UNKNOWN`. Trips antigas com `legacyFuel`, dados mistos incompatíveis e calibração desconhecida exigem revisão; ideal excluir ou rebaixar e mostrar quantidade excluída.
- Referência semanal ECO: últimos **7 dias locais completos anteriores a hoje**, com **ao menos 3 viagens elegíveis em 2 dias distintos** e `ΣfuelKm >= 30 km`. Sem o mínimo = estado `SEM REFERÊNCIA`; não inventar comparação.
- Comparar somente fontes *compatíveis* (OEM medido x OEM medido; estimativa com método/calibração e combustível comparáveis); método/modelo/combustível não caracterizados → `SEM REFERÊNCIA` ou `ESTIMATIVA LIMITADA`, explicitamente. Calibração nova não requalifica viagens antigas automaticamente.
- Para viagem atual: ao menos `3 km` cobertos, pelo menos 5 min de motor e cobertura de distância >=70%; dados do consumo frescos, sem salto de relógio ou lacuna relevante. Antes disso: `AGUARDANDO DADOS`. Os limites podem ser ajustados depois da validação, sem publicá-los como fatos automotivos.
- Marcha lenta exclusivamente (km < 0,05): mostrar L/h e custo, ECO `AGUARDANDO DISTÂNCIA`.
- Viagens de baixíssima distância podem distorcer muito o score; nunca pintar ECO+/ALERTA por 500 metros.
- Se `fuelL` acumula marcha lenta, o consumo médio combinado considera esses litros para o dia, desde que válidos; se o dia só tem marcha lenta sem km coberto, **não existe** L/100km diário. A barra fica ausente, mas os litros/custo do dia permanecem contados nas estatísticas.
- Custo diário: somar somente custos completos/precificados, marcar valor parcial e a quantidade de viagens sem preço; nunca apresentar o parcial como total da semana.

## 2.4 Estados ECO (relativo à sua própria média)

Com referência válida `R = L100_baseline`, viagem atual válida `V = L100_atual`, `delta = (V/R - 1)×100`:

| Estado | Condição | Ícone/estilo | Texto |
|---|---|---|---|
| `ECO_PLUS` | `delta <= -5%` | folhinha verde | `5%+ abaixo do consumo típico` / `X% melhor` |
| `NORMAL` | `-5% < delta <= +5%` | folhinha contorno neutra | `Dentro da sua média (±5%)` |
| `ALTO_CONSUMO` | `delta > +5%` | folha âmbar / gota | `X% acima da sua média` |
| `SEM_REFERENCIA` | falhou regra baseline/comparabilidade | folha cinza vazada | `Ainda sem histórico comparável` |
| `AGUARDANDO_DADOS` | atual curto/stale/incompleto | folha cinza | `Aguardando dados da viagem` |

- **Histerese de display**: evitar piscadas ao redor de ±5%. Exemplo `enter ±5%, exit ±3%` após 2 amostras estáveis e atualização no máximo a cada 20–30 s. Testar bordas e reinício; não atrasar medição do consumo por causa da animação.
- Cor não pode ser único indicador: ícone + texto + número e origem. Sem mensagens de culpa, punição ou “conduza mais rápido para melhorar”.
- Mostrar `Estimativa comparada com seu histórico`, não selo de eficiência absoluta nem “percentual de eco da ECU”.

## 2.5 Insights úteis e honestos

- `Média dos últimos 7 dias: X km/L` somente com dados suficientes e compatíveis.
- `Hoje: N viagens / Y km / ~R$ Z contabilizados` (qualificar parcial/sem preço).
- `Seu consumo atual está X% acima/abaixo da referência` quando ECO avaliável.
- `Marcha lenta consumiu L litros` **somente** se o gravador registrar essa subdivisão de modo auditável; não inferir o valor a partir de tempo parado multiplicado por constante arbitrária. Se não houver campo separado, mostrar só “tempo parado / combustível total da viagem”.
- `Melhor dia recente` com mínimo de quilometragem/cobertura e mesma base de comparação; excluir dias com dados insuficientes.
- Sem inventar causas: NÃO atribuir piora a trânsito, pneus, ar-condicionado ou estilo de direção sem sinais específicos validados.

## 2.6 Contratos de classes sugeridos

Reusar `TripStats`, `MyTrip`, `TripSummaries` e `TripCostModel` antes de criar novas abstrações. Não modificar DTO persistido se puder trabalhar na camada pura.

- `vehicle/DailyEconomy.java`: `build(List<MyTrip>, nowMs, TimeZone, ledger, policy)` retorna 7 pontos ordenados, baseline com proveniência/limites, excluídos, distâncias/litros e flags de parcial.
- `vehicle/EcoScore.java`: `evaluate(TripStats.Current, DailyEconomy.Baseline, EcoPolicy)` retorna `state`, `deltaPct`, motivo, `referenceL100`, `confidence`, `displayAge` sem dependência Android.
- `screens/DailyConsumptionModel.java`: formata séries com dias e linha de referência (retorno `NaN` para lacunas), unidade selecionada e rótulos. Nunca converte `NaN` em 0.
- `screens/DailyConsumptionChart.java`: 7 barras com labels e linha horizontal, sem alocação no `onDraw`, interface para seleção via toque, conteúdo acessível em texto.
- `widget/EcoLeafView.java` (ou composto leve): apresenta estado puro, sem buscar dados no banco nem receber `byte[]` CAN.

## 2.7 Exemplos com fixture sintética (não são dados do Peugeot)

`fixtures/semana_eco_sintetica.csv`: dias D-7..D-1, soma `120 km / 12,07 L` = `10,0583 L/100 km` ou `9,9420 km/L`; dia D-4 sem viagem. Para viagem com `9,50 L/100 km`, `delta=-5,55%` ⇒ ECO+; `10,40` ⇒ NORMAL; `11,10` ⇒ ALTO_CONSUMO. Testar L/100 e km/L exibidos com os mesmos estados ECO. A fixture NÃO deve ir ao banco real.
