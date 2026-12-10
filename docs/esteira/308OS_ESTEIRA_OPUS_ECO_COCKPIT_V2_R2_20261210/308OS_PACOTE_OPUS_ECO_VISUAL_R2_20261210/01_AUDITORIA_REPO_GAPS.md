# 01 — Auditoria dirigida ao código real em `028eeab` (10/12/2026)

> Escopo da revisão: módulos de UI, viagens, gráficos, CSV, integração e gates; **não** é uma auditoria linha a linha de todos os ~2.314 caminhos do repositório. Confirmado = arquivo lido diretamente no GitHub; pendência = ausência reconhecida ou oportunidade fundamentada; hipótese = precisa de teste.

| ID | Evidência encontrada | Problema/ação | Natureza |
|---|---|---|---|
| A01 | `ThemeSpec.defaults().layout = LAYOUT_CLASSIC`; `HomeScreen.build()` alterna `buildV2()/buildClassic()` | O V2 não é mostrado por padrão. Fazer V2 padrão em instalação sem escolha explícita; preservar preferência escolhida pelo usuário | Confirmado |
| A02 | `HomeScreen.buildV2()` reaproveita `CarHero`, `StageView`, `MusicCard`, `AaHomeCard`; composição carro à esquerda/cartões à direita herdada | Rework visual arquitetural, não só paleta; screenshots antes/depois no mesmo estado | Confirmado |
| A03 | `docs/ui/COCKPIT_V2_20261210.md` admite só Home/dock redesenhados; telas Carro/Mídia/Ajustes restantes | Linguagem gráfica coerente nessas telas e Motor, sem mexer nas APIs nativas | Confirmado |
| A04 | `TripCostModel.kmPerLChart()` é **linha por viagem** com médias móveis; `TripCostScreen` mostra seis gráficos, nenhum barra de consumo **diário** + linha da referência semanal | Criar visual diário explícito com agregação ponderada e baseline auditável | Confirmado |
| A05 | `TripCostChart` usa modo `bars` OU `lines`, série limitada a 3 e labels só início/fim | Preferir um novo `DailyConsumptionChart` (7 barras + linha de referência) ou ampliar componente sem regredir os seis atuais | Confirmado |
| A06 | `TripCostScreen.reload`: no modo `sim=true`, retorna lista vazia por desenho | Sem histórico de demonstração, teste visual só vazio; adicionar fixtures determinísticas em *debug/test*, sem gravar viagens falsas no banco real | Confirmado |
| A07 | `docs/ui/COCKPIT_V2_20261210.md`: cartão `DESDE A PARTIDA` preenchido **não foi capturado** | Gate de screenshot real do APK em AVD (com fixture de viagem em andamento) | Confirmado |
| A08 | `MyTripService.tripPrice()` retorna null se não configurado; `pricePerL()` retorna `DEFAULT_PRICE` para **Settings** | Configurações ainda apresenta R$ 6,00 `valor padrão` enquanto viagem nova não tem preço. Corrigir texto/ajuste de preço sem reinterpretar histórico legado | Confirmado |
| A09 | `TripCsv.SCHEMA = 2`, `HEADER` termina com `esquema_csv`; novos campos CALC 4 não exportados individualmente | CSV schema 3 aditivo com custo parcial, confiança, cobertura, base de preço/calibração, fontes e referência ECO quando disponível | Confirmado |
| A10 | `TripStats.aggregate()` considera viagens reais fechadas, agrupadas por **data de início**; `TripSummaries.group` faz o mesmo | Para diário, documentar agrupamento por dia da partida; cruzou meia-noite: fica no dia inicial até amostras por segmento existirem | Confirmado |
| A11 | `TripStats.current()` toma idade da velocidade para representar frescor; `MyTripRecorder` usa limiares 400 rpm/2 s/90 s não validados no carro | A ECO UI deve tratar stale/baixa cobertura, limites ficam configurados para testes offline e pendentes de campo | Confirmado |
| A12 | `vehicle/command/VehicleFacts.java` apenas interface; CMD02 falta; transações Raise reais **desligadas** | Adapter estritamente observacional com UNKNOWN fail-closed e tela de status **simulador** | Confirmado |
| A13 | `TripCostScreen` tem 5 cartões na mesma linha, 6 gráficos de 200dp em 2 colunas, tabela e detalhe | Risco de densidade excessiva à resolução 1024×600; medir corte/legibilidade e criar navegação limpa por visão geral/gráfico/detalhe | Hipótese visual, medir AVD |
| A14 | `TripStats.Aggregate.costBrl` soma apenas viagens com custo completo (e sinaliza `tripsWithoutCost`) | Não mostrar "gasto total" sem ressalva; distinguir custos conhecidos, parciais e não calculáveis | Confirmado |
| A15 | `TripStats.Aggregate.kmPerL` é Σkm cobertos / Σlitros; registros CALC antigos podem ter confiabilidade desigual; confiança geral não significa calibração absoluta | Comparações ECO precisam compatibilidade de método/combustível/calibração e cobertura mínima, sem misturar trajetos incomparáveis | Proposta de qualidade |
| A16 | `docs/ui/...`: chip "Faróis" pode sobrepor carro; botão "Viagens e Custos" só pelo cartão `DESDE A PARTIDA`/Histórico | Ajustar sobreposição; tornar tela facilmente visível; evitar esconder recurso atrás de gesto pouco óbvio | Confirmado |
| A17 | `ENTREGA_ROM_06/gates.json`: `G05, G06, G07, G11, G12, G13` pendentes/bloqueados | Não afirmar validação em campo; o escopo R2 é offline. G12 não será novo impedimento de UI | Confirmado |

## Coisas que NÃO devem ser refeitas

- Motor CALC 4 das viagens (início por RPM, marcha lenta, preço sem default para novas viagens, calibração versionada) está implementado e testado offline: reutilizar, só corrigir falhas demonstradas.
- Consulta Raise `0x8F 33/34/35` tem catálogo e guards offline; `BUILD_ALLOWS_REAL=false`, `raise_trip_query=off`, sem chamada ao transporte na ROM 0.6: preservar.
- ROM 0.6 candidata e hashes existentes: preservar. Não desperdiçar disco construindo outra imagem para validar UX.
- Android 7.1 / API25, ARMv7, RAM 2GB, 1024×600, ré/AA/OBD/BT/volante: interfaces compatíveis e regressões obrigatórias.

## Arquivos de entrada para agentes

- UI: `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java`, `TripCostScreen.java`, `TripCostModel.java`, `TripCostChart.java`, `TripScreen.java`, `ObdScreen.java`, `MusicScreen.java`, `ThemeEditorScreen.java`, `android/app/src/main/java/br/os308/shell/core/ThemeSpec.java`.
- Viagens: `vehicle/{MyTrip,MyTripRecorder,MyTripService,TripStats,TripSummaries,TripCsv,CalibrationLedger}.java`.
- Comandos: `vehicle/command/{VehicleFacts,VehicleCommandCatalog,VehicleCommandExecutor,RealModeGate}.java`.
- Testes: `android/app/src/test/java/`, `android/app/src/androidTest/java/`, `tests/`.
- Documentação: `docs/ui/COCKPIT_V2_20261210.md`, `ENTREGA_ROM_06/{RESUMO_EXECUTIVO,gates.json}`, `docs/STATE_MATRIX.md`.

**Fonte:** conteúdo no repositório `https://github.com/brunosousa6/308OS/tree/028eeab548e25737bcb5ff691a912f79da38a029` e arquivo de auditoria da mesma revisão. Constatações sobre screenshots são baseadas no documento do projeto: as capturas AVD estão em `diagnostics/` fora do Git e **não foram diretamente abertas** nesta auditoria.
