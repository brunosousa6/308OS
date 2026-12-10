# Diagnóstico do frontend atual e decisões recomendadas

## Constatações no código

| Área | Evidência observada | Consequência de UX / oportunidade | Direção |
|---|---|---|---|
| Shell | `MainActivity` constrói barra superior de 64 dp, faixa de abas de 64 dp quando aplicável e dock inferior de 64 dp; `SegmentBar` reúne até cinco subabas | A mesma navegação pode ocupar espaço vertical valioso em 1024×600; verificar telas com faixa interna + dock | Simplificar hierarquia sem remover rotas |
| Home | `HomeScreen` reúne herói 3D/2D do carro, abertura de portas, quatro métricas, navegação, música, AA, viagem e atalhos | Risco de excesso de informação, textos comprimidos e pesos visuais concorrentes | Separar prioridade de condução, entretenimento e detalhes |
| Proveniência | Home apresenta tags de fonte/idade na Eval mas as oculta no Launcher (diferença explícita no código) | Versões podem parecer igualmente confiáveis exibindo dados de níveis diferentes | Propor indicação compacta no Launcher **somente após** teste visual, sem alterar semântica |
| Ajustes | `SettingsScreen.java` tem ~700 linhas, seis categorias horizontais, duas colunas e formulários | Difícil localizar ações e preservar contexto ao alternar categorias | Criar grupos claros e componentes reutilizáveis, mantendo IDs/prefs |
| Rádio | `RadioScreen.java` usa controles de favoritos com `LayoutParams` de 46 dp | Verificar área real de toque: pode ficar abaixo da meta automotiva | Aumentar alvos e corrigir fluxo de edição |
| Apps | `AppsScreen` usa grade de 5 colunas e carrega ícones em thread; atualização da UI após retorno ao thread principal | Verificar compactação de rótulos, estado de carregamento e callbacks após mudança de tela | Tiles consistentes, estados vazio/carregando, medições de latência |
| Android Auto | `AutoScreen` já tem SurfaceView, modos MINIMIZED/SPLIT/FULL e botões com 64 dp; motor integrado funciona separadamente | Qualquer redesenho que altere Surface ou prioridade de ré é de alto risco | Alterar apenas chrome, painéis, rótulos e botões externos ao motor |
| Temas | `ThemeSpec`, `ThemeEditorScreen`, `Palette` já dão presets, escalas e cores | Há uma infraestrutura útil; recriar sistema de tema seria desperdício | Formalizar tokens e testar combinações de contraste |
| UI | `Ui.java` cria cartões, botões e textos nativos, botões padrão de 64 dp | Boa base, mas várias telas alteram manualmente texto, padding e alturas | Centralizar variantes e evitar estilos locais divergentes |
| Estado visual | Há tela de viagem, métricas e estados LIVE/STALE/MISSING no modelo | Sem estado coerente, a interface pode dar falsa sensação de dado em tempo real | Padrão de rótulo `origem + estado + idade` quando aplicável |

## Decisões de desenho

**D1 — Navegação.** Manter um dock primário com no máximo 5 destinos principais em configuração padrão: `Início`, `Carro`, `Android Auto`, `Música` e `Apps`; `Ajustes` permanece no topo. Não remover a personalização atual de abas: apresentar essa distribuição como **preset sugerido**. Ao usar um grupo com `SegmentBar`, verificar se todas as ações cabem sem cortar. Os destinos internos podem mudar apenas via adaptador de roteamento, com testes de ida/volta.

**D2 — Home.** Desenho orientado à direção, não a um dashboard analítico. No espaço disponível: carro e estado de alerta; quatro métricas selecionadas; um card principal contextual (AA/Música) e atalhos. Informações secundárias ficam em telas de detalhe. Preservar personalização `homeCards`, `heroMetrics` e atalhos.

**D3 — Sistema visual.** Base escura grafite com cor de acento editável; modo claro legível, sem brilho excessivo. Evitar gradientes pesados, blur e sombras caras no Mali-400. Ícones existentes antes de importar novas bibliotecas.

**D4 — Dados.** Nenhum rótulo 'online', 'em tempo real' ou 'confirmado' sem dados correspondentes. Utilizar os estados do modelo existente, não criar um relógio paralelo que altere timestamps. Comparar Eval e Launcher com o mesmo cenário, sem promover fixture para produção.

**D5 — Movimento.** Estado de direção e ré continuam controlados pela lógica atual. A reforma visual pode reduzir distrações, mas não pode modificar `DriveMode` nem tratar velocidade simulada como evidência física.

**D6 — Ajustes.** Fluxos de conexão, OBD, perfis, export/import e ajustes nativos ficam intactos; reorganizar **apenas apresentação**. Ações que exigem veículo parado devem conservar as mesmas restrições.

**D7 — Evolução conservadora.** Evitar migração para Compose/Flutter, reorganização massiva de pacotes ou alterações em lógica de domínio para resolver problema de layout.

## Wireframe conceitual em 1024×600 (não é uma nova tela implementada)

```text
+--------------------------------------------------------------------------+
| [LEAO] 308 OS                         12:34       -- C      [!!] [Ajustes] |
+--------------------------------------------------------------------------+
| MEU 308 / ESTADO                  | ANDROID AUTO / MIDIA                  |
|                                 |                                        |
|   [CARRO / ABERTURAS]            | [Mapa / projeto em miniatura           |
|   portas e alertas               |  ou capa e fonte ativa]               |
|                                 |                                        |
| [ Vel. ] [ Aut. ] [ Cons. ] [ T ]| [Abrir] [Dividir] [Minimizar]*        |
|                                 | [estado explicito]                     |
+--------------------------------------------------------------------------+
|                 [Início] [Carro] [AA] [Música] [Apps]                      |
+--------------------------------------------------------------------------+
* Somente quando uma sessão AA suportar; não simular uma sessão conectada.
```

Não fixar esse arranjo sem estudar a distribuição real em screenshots. O wireframe expressa hierarquia, não substitui o layout de produção.

## Proibições importantes

- Nunca mudar `SurfaceView`/viewport da projeção para 'ajustar visual' sem testes de geometria já existentes.
- Nunca exibir estado de CAN/OBD de teste sem o rótulo SIMULADO.
- Nunca assumir que controles NWD funcionam em AVD; apresentar indisponibilidade honesta.
- Não trocar banco de dados nem assinatura do APK em uma onda puramente visual.
