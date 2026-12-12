# Agente C — Seta acima do Peugeot no Cockpit V3

**Modelo:** Claude Sonnet · **Esforço:** médio-alto · **Branch/worktree:** `feat/vc48-home-navigation-arrow`.

## Pré-requisito
Contrato `NavigationUiPolicy` (T06) e callback tipado AA (T05) já integrados ou congelados. Não iniciar mudanças em `HomeScreen` enquanto Opus integra o AIDL.

## Arquivos exclusivos

- `android/app/src/main/java/br/os308/shell/widget/NavigationArrowView.java` (novo)
- `android/app/src/main/java/br/os308/shell/widget/CockpitVehicleStage.java`
- `android/app/src/main/java/br/os308/shell/screens/CockpitV3Layout.java`
- `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java`
- testes pure UI, `Visual25Instrumentation` com posse após QA se for editar.

## Receita

1. Em `CockpitVehicleStage` usar `FrameLayout carFrame` já existente. Adicionar camada pequena de View Canvas **depois de `CarHero`**, no topo `Gravity.TOP | CENTER_HORIZONTAL` com espaço reservado dentro do palco sem deslocar o carro.
2. `NavigationArrowView` Canvas: `Path`/`Paint` pré-alocados, tamanho máximo proporcional ao palco; ícones esquerda/direita/reto/rotatória, UNKNOWN neutro sem seta.
3. Animação de evento apenas quando manobra/destino mudam (fade+scale 180–300 ms), sem animação contínua; respeitar modo leve e visibility.
4. `CockpitV3Layout` expõe `stage.setNavigation(UiState)` e mantém 27/40/33 colunas, ECO/velocímetro e AA/viagem intocados.
5. `HomeScreen` recebe novo `NavigationSnapshot` a partir de `EmbeddedAaProjection` e atualiza na main, com ciclo `onShow/onHide`, sem listener vazando.
6. A seta tem rótulo acessível e toque para abrir split AA ou tela de navegação, seguindo guardas de ré/chamada.
7. Ao acabar rota, mostrar HIDDEN sem atraso; com rota ativa e tipo UNKNOWN pode mostrar `Navegação ativa` sem ícone lateral inventado.
8. Validar capturas 1024x600 com as páginas/cenários: AA OFF, sem rota, 300m esquerda, 100m direita, rotatória, stale, desconectado, ré, chamada.

## Critérios de rejeição

- seta ocupa o centro do CarHero ou o oculta;
- empurra barra de navegação inferior;
- mostra seta baseada em `contains("direita")`/texto localizado;
- animador rodando enquanto Home está escondida;
- texto longo quebra layout;
- exibe radar sem dado verificado.
