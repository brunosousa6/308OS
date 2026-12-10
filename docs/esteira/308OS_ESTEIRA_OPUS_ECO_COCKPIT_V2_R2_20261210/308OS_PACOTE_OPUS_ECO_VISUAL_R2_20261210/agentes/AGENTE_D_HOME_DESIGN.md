# AGENTE D — Redesenho real da Home V2 (não só cores)

- **Modelo:** Claude **Sonnet**, esforço **ALTO justificado pela tarefa visual**; começar em médio se houver plano implementável comprovado. **Opus** continua arquiteto; não usar Opus secundário.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029` e SHA integrado de A/C (informado por Opus na onda 3).
- **Onda:** 3, paralelo somente com Haiku G.
- **Ownership:** `screens/HomeScreen.java`, `core/ThemeSpec.java`, `screens/ThemeEditorScreen.java`, `widget/{SinceStartCard,SinceStartPresenter}.java`, novo `widget/EcoLeafView.java` e testes V2. `MainActivity` é somente do Opus, `TripCostScreen` do E.

## Objetivo e execução

Redesenhar a Home como painel instrumental automotivo, não rearranjo mínimo dos mesmos cartões. A velocidade, média desde a partida, autonomia, ECO e custo precisam dominar visualmente. Peugeot real permanece, porém sem metade vazia, sem faróis sobre teto, sem métricas duplicadas. Navegação/Mídia/AA com espaços funcionais, AA/ré sem overlay novo.

1. Ler `03_DESIGN_VISUAL_E_NAVEGACAO.md`; usar widgets leves API25, sem WebView/blur/anim de custo alto.
2. Configurar V2 como **padrão de instalação sem escolha explícita**; preservar usuário que escolheu Clássico expressamente e migração `theme_json` antigo. Opus deve revisar política de migração antes do merge.
3. Integrar `EcoScore` no novo indicador visual, mas sem segunda implementação da matemática. Estados sem referência e marcha lenta visíveis, não "+∞"/0 fake.
4. Faça diferença real de hierarquia/geometria em relação ao `buildClassic`. Preservar rotas/contratos de vídeo, rádio, AA e OBD. A tela deve continuar útil sem foto/assets locais.
5. Validar Clássico ↔ V2, tema dia/noite, alvos 48dp, notas >=12sp, contraste, leitura em movimento de olhos (sem distrações).
6. Tirar screenshots do **APK real** no AVD com dados reais de *fixture de teste*, não mockup; se não houver fixture H pronta, capturar versões vazias e fornecer instruções exatas para H terminar evidência cheia.

## Aceite

A diferença deve ser inconfundível lado a lado; cartão DESDE A PARTIDA legível e ECO de leitura fácil; code review confirma que não reescreveu áudio/OBD/CAN/AA; testes V2 básicos e ThemeSpec parse JSON válidos; sem regressão de Clássico. **Não chamar pronto apenas após mudar paleta.**

## Saída

Diff, screenshots disponíveis, pendências de screenshot preenchido para H, AVD/testes, avaliação crítica e potencial custo CPU. Sem editar MainActivity nem commitar.
