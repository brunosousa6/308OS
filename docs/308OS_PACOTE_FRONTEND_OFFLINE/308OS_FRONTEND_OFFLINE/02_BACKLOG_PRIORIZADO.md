# Backlog executável — melhorias de frontend offline

**Regra:** cada ID tem escopo limitado, evidência reproduzível, teste e captura de tela. 'Prioridade' indica ordem sugerida, não autorização para alterar módulo de veículo.

| ID | Prioridade | Entrega concreta | Arquivos-alvo / observação | Critério de aceite |
|---|---|---|---|---|
| FE-00 | P0 | Congelar baseline: HEAD, status, tests, APK Eval atual e capturas das telas em 1024×600 | `docs/ui/offline-2026-12/` novo | Evidências antes + hash + casos sem qualquer conexão física |
| FE-01 | P0 | Inventário de todas as telas e mapa de rotas, identificando repetição de comandos e telas sem estado vazio | `MainActivity`, `screens/`, `ThemeSpec` | Mapa completo, nenhuma rota perdida |
| FE-02 | P0 | Formalizar design tokens (espacamento, tipografia, tamanhos, cores, estados), com helpers leves e retrocompatíveis | `core/Ui`, `Palette`, `ThemeSpec` | Componentes novos não duplicam estilos; presets existentes funcionam |
| FE-03 | P0 | Padronizar botões, cards, chips, estados de selecionado/desabilitado, ícones, títulos e feedback ao toque | `Ui`, `widget/`, telas piloto | 48 dp mínimo (preferir 56–64 nos controles primários); texto não cortado |
| FE-04 | P0 | Otimizar densidade da barra superior, dock e faixa contextual | `MainActivity`, `SegmentBar` | Nenhuma navegação ou ação de sistema some; conteúdo útil cresce quando possível |
| FE-05 | P0 | Criar verificação automática de rotas, pais, retorno, panel/back/menu e prioridades de ré | testes Android/JVM | Navegar entre todas as telas sem tela vazia ou loop; nenhuma regressão de ré |
| FE-06 | P0 | Estados compartilhados de UI: loading/empty/unavailable/error/simulated/stale/held sem fabricar dados | widgets comuns, sem mudança em modelos | Mensagem e ação coerentes; fonte e idade fiéis ao modelo |
| FE-07 | P0 | Refazer hierarquia visual da Home (carro, alertas, quatro métricas, mídia/AA, atalhos) | `HomeScreen`, widgets usados | Sem cortes/overlap em 1024×600; quatro métricas com unidades; toque útil |
| FE-08 | P0 | Simplificar Fluxo Carro/Painel/Viagens: agrupamento por contexto e legibilidade de proveniência | `BordoScreen`, `TripScreen`, `HistoryScreen`, `TripAbScreen` | Consistência de unidades e estado; abrir detalhe sem perder navegação |
| FE-09 | P0 | Tratar modos visuais do Android Auto (inativo, conectando, minimizado, dividido, cheio) | `AutoScreen`, `AaTripColumn`, `SplitScreen` **apenas UI** | Sem tocar :aaengine/Surface; navegação e suspensão preservadas |
| FE-10 | P1 | Padronizar Música/BT/Player e mini-player com fonte atual e ações claras | `MusicScreen`, `BluetoothScreen`, `PlayerScreen`, `MusicCard` | Fonte e status verdadeiros; sem alterar roteamento ou DSP |
| FE-11 | P1 | Melhorar Rádio: presets, editar/remover/ordenar, frequências, feedback e alvos de toque | `RadioScreen` | Nenhuma ação de 46 dp; fluxos de favoritos demonstrados offline |
| FE-12 | P1 | Reorganizar Ajustes por categorias; simplificar estrutura visual sem mudar prefs, OBD nem backup | `SettingsScreen` e subcomponentes de apresentação | Cada configuração encontrada em no máximo 2 passos; sem mudar payload salvo |
| FE-13 | P1 | Melhorar Apps: tiles com altura constante, rótulos de 2 linhas, carregamento, lista vazia, erro | `AppsScreen` | Ícones não cortam, sem travar UI; fixar atalho ainda funciona |
| FE-14 | P1 | Refazer painel de controles rápidos com estados enabled/blocked e razões evidentes | `QuickSettingsPanel` | Eval permanece bloqueada para escrita global; visual não sugere ação executada |
| FE-15 | P1 | Unificar menus e overlays: toque fora, Back, ré, pausa/retorno, transições | `ImmersiveMenu`, `MainActivity`, telas | Painel não fica preso; close em ré; AA não é coberto indevidamente |
| FE-16 | P1 | Tipografia e acessibilidade: contraste, escalonamento, tamanhos, contentDescription, foco e estados | `Ui`, `Icon`, `screens` | Contraste 4.5:1 para textos comuns e 3:1 para texto grande quando aplicável; dimensões e orientação testadas |
| FE-17 | P1 | Modo leve: reduzir animação/re-render; controlar timers/listeners/threads em onShow/onHide | `Motion`, `HomeScreen`, `AutoScreen`, `AppsScreen` | Sem animação permanente inútil, sem callbacks duplicados ao alternar telas |
| FE-18 | P1 | Testes de layouts de 1024×600 e capturas antes/depois para estados chave | `androidTest`, ferramentas AVD existentes | Matriz de screenshots e verificações de bounds; sem dados fictícios de produção |
| FE-19 | P1 | Testes visuais para tema noturno, claro, fontes grandes, listas vazias, strings longas | UI test/fixtures | Nenhum texto ou ação essencial invisível; temas export/import preservados |
| FE-20 | P1 | Perfil de desempenho do AVD e contagem de atualizações/draws; otimizações pequenas | UI only | Regressão medida contra baseline, sem alegar FPS da central |
| FE-21 | P0 | Fechamento: testes, lint, builds, capturas, revisão independente e relatório de diferenças | `docs/ui/offline-2026-12/` | CI verde, riscos descritos e NENHUMA afirmação de homologação física |
| FE-22 | P2 | Editor de temas simplificado, presets recomendados e prévia antes de aplicar | `ThemeEditorScreen` | Reversão fácil; export/import compatível |
| FE-23 | P2 | Onboarding curto para funções da HOME / gestos / dados simulados no Eval | novo tutorial de UI | Só texto e demo, sem simular hardware no Launcher |
| FE-24 | P2 | Galeria estática e comparador de capturas para apresentação de evolução | documentação/ferramenta local | Conjunto de PNGs identificados por SHA e cenário |

## Ondas para desenvolvimento

**Onda A (P0):** FE-00/01 + FE-02/03 + FE-04/05/06. Revisar antes de qualquer tela grande.  
**Onda B (P0):** FE-07/08/09 — uma tela crítica por vez, com capturas e regressão.  
**Onda C (P1):** FE-10 a FE-15 — mídia, rádio, configurações e apps.  
**Onda D (P1):** FE-16 a FE-21 — qualidade visual e fechamento.  
**Onda E (P2):** FE-22 a FE-24 apenas quando A–D estiverem aprovadas.

## Regras para evitar reescrita desnecessária

- **Primeiro demonstrar um defeito visual** ou uma inconsistência reproduzível; depois alterar.
- Não criar novo framework de navegação. Extrair apenas componentes compartilhados que realmente eliminem duplicação comprovada.
- Uma onda de UI não altera simultaneamente `MainActivity` + `HomeScreen` + `AutoScreen` por agentes diferentes.
- Para a Home da versão Launcher, guardar screenshot antes de qualquer compactação: já há uma versão de referência validada em campo.
- Sem marcar FE-21 'concluído' com testes apenas do módulo: testes completos, lint e ambos APKs devem passar.

## Responsáveis (papéis, não pessoas)

- **Coordenador Claude Code:** planejar, particionar, integrar, revisar gates, documentar, commit.
- **Executor 1 — UI:** um bloco de telas por vez, sem conflitos de arquivo.
- **Executor 2 — testes/documentação:** fixtures, captures, regressão, relatório (não editar telas do Executor 1).
- **Revisor independente:** checar segurança de navegação, simulação, APIs, ausência de efeitos reais e orçamento de renderização.

Máximo sugerido: **2 executores concorrentes**; o coordenador permanece responsável por integração. Escolher modelos baratos para tarefas simples quando disponíveis, sem depender de créditos Codex inexistentes.
