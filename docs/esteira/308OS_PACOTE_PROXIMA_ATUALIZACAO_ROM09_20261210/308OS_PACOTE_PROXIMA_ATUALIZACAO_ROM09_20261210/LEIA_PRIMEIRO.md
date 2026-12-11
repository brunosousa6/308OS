# 308OS — Pacote para a próxima atualização (ROM09)

## Objetivo
Este pacote orienta o **Claude Code** a executar a próxima atualização do 308OS com foco em:

1. **consolidar a leitura CAN/OBD**;
2. **corrigir o indicador de economia na Home**;
3. **melhorar o visual e a hierarquia das telas**;
4. **eliminar telas com corte/scroll desnecessário em 1024x600**;
5. **entregar uma revisão visual mais madura da Home e da área de viagens/gráficos**.

## Base a ser considerada
Antes de alterar o código, o Claude deve considerar:

- este pacote inteiro;
- o pacote anterior: `/mnt/data/308OS_PACOTE_OPUS_ECO_VISUAL_R2_20261210`;
- a receita anterior CAN/OBD2: `/mnt/data/308OS_RECEITA_IMPLEMENTACAO_CAN_OBD2_20261210.md`;
- os logs e capturas de campo: `/mnt/data/campo_20261210_rom08_unzipped/`.

## Resumo executivo do que foi constatado
- **OBD está funcional** e respondendo bem para RPM, velocidade, MAP, temperatura, carga, etc.
- **O stack nativo da central está vendo tráfego CAN**, com quadros `0x7D` e `0x33` aparecendo em tempo real.
- Há forte evidência de que **o `0x7D` está relacionado à velocidade**, com padrão compatível com valor em centésimos de km/h (ex.: 4900 ≈ 49,0 km/h; GPS observado ~47 km/h).
- Mesmo assim, há indícios de que **a publicação/consumo desse dado ainda não está fechada ponta a ponta**, pois em log nativo aparece `mInstantanSpeed=0` em momentos com tráfego presente.
- **O indicador ECO da Home não está funcionando**: aparece “Sem referência” / “Aguardando dados” apesar de existir histórico na tela de 7 dias.
- **Há melhora visual em relação às versões anteriores**, mas ainda existe:
  - excesso de informação comprimida;
  - hierarquia visual irregular;
  - telas com densidade alta;
  - risco de corte/scroll em 1024x600.
- **Performance geral é aceitável, mas não ideal**: amostras de jank entre ~11,7% e ~15,3%.

## Ordem recomendada
1. Instrumentar e consolidar CAN/OBD.
2. Corrigir engine analítica do ECO/Home.
3. Refatorar layout/safe areas/no-scroll.
4. Refinar Home e Gráficos.
5. Rodar testes e gerar evidências.

## Branch sugerida
`feat/rom09-can-home-layout`

## Entregável esperado do Claude
- código atualizado;
- evidências dos testes;
- relatório final curto;
- APK/instalável de teste, se o pipeline do projeto já suportar;
- sem deixar trabalho “parcial invisível”: tudo documentado no commit/report.
