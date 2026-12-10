# Frente FUEL-LEVEL — nível real do tanque via Peugeot BSI / CAN

## Fato de partida

A ECU KWP2000 deste 308 **não anuncia** o PID SAE `012F` (`docs/research/ECU_PIDS_REAIS_20261210.md`). A NWD conhece um campo `mOilSurplus`/`oilSurplus` em `CarInfo`, mas o analisador Peugeot/raise inspecionado **não preenche esse campo** (`NwdCarMerger.java`, `NwdCarInfo.java`); no `NwdCanProvider` `fuel_level_pct` pertence à lista `NOT_DECODED`. Portanto não é possível simplesmente exibir a propriedade e afirmar porcentagem real.

A caixa Raise envia indicadores traduzidos à central, não um espelho completo do CAN de carroceria. **Trip 0x33 contém autonomia**, não necessariamente litros ou porcentagem do tanque. É incorreto converter autonomia em nível direto usando consumo estimado e chamá-lo de sensor.

## Plano progressivo, com pesquisa ativa mas baseada em evidência

**F01 — Inventariar entradas/rotas:** identificar a família exata de BSI/painel no Peugeot 308 Active T7/T71 EC5 2015, sem VIN pessoal em logs públicos. Cruzar codificação de `com.nwd.can.setting`, `RaiseCommonCanProtocalUtil`, frames `FD` 0x02/0x36/0x38/0x7D e todos os **142 campos** do `CarInfo`. Separar **dados reais observados** de nomes de campos genéricos.

**F02 — RX passivo com correlação física:** em campo, registrar dados CAN/NWD existentes antes/depois de variações reais de nível (marcador de painel e abastecimentos) e em diferentes estados ACC/motor. Não procurar `0x2F` repetidamente. Desenhar matriz `sinal ⇄ momento ⇄ raw ⇄ unidade ⇄ origem ⇄ grau de confiança`; descartar coincidência temporal insuficiente. Não alterar o chicote nem adicionar interface externa sem necessidade.

**F03 — Diagnóstico BSI OEM de LEITURA:** se a Raise não transportar nível, identificar ferramenta/canal de diagnóstico compatível com **nosso carro e ECU/BSI**. Obter capturas reais de tela/trace de ferramenta OEM/PSA contendo **leitura de parâmetros** de tanque/litros/posição do sensor, sem telecodificação. Traduzir apenas mensagens reconhecidas/validadas e com endereço/protocolo confirmados em trace do próprio T7; começar com parser offline e testes. Separar escrita diagnóstica de **solicitação de leitura**. Nenhum fuzz/scan amplo em BSI/airbag/freios.

**F04 — Pesquisar projetos externos criticamente:** `fdittgen-png/tankstellen#1401` documenta candidatos PSA **0x6FA / 0x21 0x51** e quadro **0x0E6**, mas o próprio texto fala em famílias mais modernas 308/3008/508 de arquitetura PSA2/EMP2 e adaptadores CAN/STN. **NOSSO CARRO ESTÁ EM KWP2000 (A5) NO OBD GENÉRICO**, e o 308 T7 pode ter módulos/gateway diferentes. Usar esse projeto como pista de pesquisa e exemplo de parser **não como comando validado**. Não codificar `AT SH 6FA`, `21 51`, `0x0E6`, offsets ou escala em produção sem captura do mesmo carro e análise do roteamento.

**F05 — Modelo de nível com qualidade:** quando houver dado válido, criar `FuelLevelSource` com `{value,unit,source,module,age,measured,confidence}`; distinguir porcentagem **do painel** (não necessariamente escala linear de litros) de litros calculados. Se só autonomia original estiver disponível, exibir `Autonomia OEM` e `Tanque: não disponível`. Se o usuário informar abastecimentos, mostrar separadamente `Nível calculado (estimado)` com barra/range de incerteza, nunca `sensor`.

## Critérios para declarar nível do tanque real

1. Campo obtido de BSI/CAN ou ECU por leitura com rastreabilidade a frame/parametro e descrição do protocolo.
2. ≥3 estados físicos diferentes (ex.: baixo, médio, alto ou abastecimento) correspondem à leitura, incluindo um aumento conhecido após abastecimento.
3. Unidade e escala verificadas (%, litros ou passo de painel), monotonicidade e comportamento de estabilização.
4. Falhas do link/timeout não persistem leitura stale como LIVE e nenhuma substituição silenciosa por autonomia.
5. Na ausência, UX honesta: `— / Não disponibilizado pela fonte` e tarefa permanece INVESTIGANDO.

**Entrega:** `docs/research/BSI_TANQUE_MATRIZ_REAL.md`, `modelos/MATRIZ_FONTES_TANQUE_ETANOL.csv` atualizado, decoder puro se houver dados, replay/testes e plano de ensaio físico. Não bloquear Cockpit V2 nem a construção da ROM porque o dado não está disponível.
