# 08 — RECEITA UI: seta acima do Peugeot no palco central

## Resultado esperado

A Home vc47 já tem as 3 colunas corretas; o novo recurso é um **indicador contextual de navegação sobre o palco do Peugeot**. Não refazer o velocímetro, ECO, mini-player, viagem, fundo e dock.

### Composição (sem seta: visual vc47 intacto)

```text
┌── esquerda 27% ──┬──────── centro 40% ────────┬──── direita 33% ────┐
│  velocímetro     │   Em 320 m  ↱             │ [capa] Spotify ...  │
│                  │   Av. República            │ ▶  ━━━━━── 3:02     │
│  ECO             │      [ PEUGEOT 308 ]       │ Minha viagem        │
│                  │    Portas · Faróis         │ 8,9 km/L  32 km    │
└──────────────────┴────────────────────────────┴──────────────────────┘
```

Quando não há rota comprovada, a área do topo **não exibe seta falsa nem ocupação visual permanente**. O carro continua centralizado; se o placeholder estiver sempre reservado, mantê-lo invisível para evitar salto do layout.

## Arquivos exatos

- `android/app/src/main/java/br/os308/shell/widget/CockpitVehicleStage.java` — palco central; `carFrame` é local do construtor, contém `Glow`, `CarHero` e painel de estado abaixo.
- `android/app/src/main/java/br/os308/shell/screens/CockpitV3Layout.java` — expõe `final CockpitVehicleStage stage`, sem recalcular navegação.
- `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java` — `buildV3()`, `bindTripNow()`, `onShow/onHide`, já observa `EmbeddedAaProjection`.
- `android/app/src/main/java/br/os308/shell/widget/AaHomeCard.java` — já exibe texto do AA, manter.
- **NOVO** `android/app/src/main/java/br/os308/shell/widget/NavigationArrowView.java` — desenho vetorial.
- **NOVO** `android/app/src/main/java/br/os308/shell/navigation/NavigationUiPolicy.java` — estados puros.

## PASSO U1 — stage com overlay sem realocação

No `CockpitVehicleStage`, manter `carFrame` com `FrameLayout.LayoutParams` existentes. Acrescentar camada de orientação como último filho do frame ou em uma faixa superior do palco que NÃO reduza a altura do CarHero, após rever screenshot real do estágio.

Exemplo de inserção estrutural (esquemático, não colar sem conferir imports/dimensões):

```java
// Depois de inserir o CarHero, sobrepor o visual de navegação no topo do carFrame.
navArrow = new NavigationArrowView(ui.ctx(), p);
FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
    FrameLayout.LayoutParams.MATCH_PARENT, ui.dp(64), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
nlp.leftMargin = ui.dp(10);
nlp.rightMargin = ui.dp(10);
carFrame.addView(navArrow, nlp);
navArrow.setVisibility(View.INVISIBLE); // preserva a geometria sem evento
```

A seta NUNCA deve cobrir portas, faróis, status de travamento nem a imagem principal do carro. Se ocupar o capô, mover o topo do CarHero verticalmente por inset estático e validar o uso de espaço, sem colapso dinâmico.

## PASSO U2 — API de apresentação

Adicionar `public void bindNavigation(NavigationUiModel model, boolean foreground)` no `CockpitVehicleStage`. O modelo deve conter:

- `visible`, `label`, `distanceText`, `maneuver`, `tone`, `source`, `isStale` e `contentDescription`;
- `simulated` flag explícita (chip SIMULADO no AVD);
- `eventKey` que identifica mudanças reais de manobra.

Atualizar a view **apenas se o modelo mudou**. Não chamar `requestLayout()` para cada tick de velocidade ou GPS. Não ler `EmbeddedAaProjection` dentro da view.

## PASSO U3 — desenho vetorial

No `NavigationArrowView extends View`:

- `Paint`/`Path` alocados uma vez no construtor (ANTIALIAS_FLAG).
- `onDraw()` só `Canvas` e propriedades pré-calculadas; não criar Bitmap, Drawable, Path ou objeto texto a cada frame.
- `onSizeChanged()` calcula escala uniforme e coordenadas (não distorcer desenho em tela estreita).
- contorno 3–4dp (em unidade UI) e brilho azul/âmbar discreto;
- animação de transição por `ValueAnimator` de 280ms quando muda `eventKey` (sem looping infinito);
- se `Motion.light()`, `animator_duration_scale=0`, view fora da Home ou `onDetachedFromWindow()`, cancelar animação e mostrar último estado estático válido.

**Não criar pseudo-3D/GL shader**, em nome da compatibilidade Mali-400.

## PASSO U4 — label e distância sem perder o carro

Na área do indicador:
- distâncias menores que 1km: `Em 320 m`;
- acima de 1km: `Em 1,2 km`;
- desconhecido: `Próxima manobra` ou `Navegação ativa`, sem número falso;
- rua nomeada: até 1 linha e elipse terminal; rua desconhecida: omitir;
- cor não é canal único (texto e ícone juntos).

Para manobra ativa, permitir toque expandir AA dividido; toque não permitido se ré ativa/chamada ou UI bloqueada por DriveMode.

## PASSO U5 — binding no lifecycle

`HomeScreen` já tem `aaWatched`, `aaListener`/`infoTick` e `v3.stage`. Usar esses callbacks, não criar nova assinatura permanente:

1. `onShow`: ligar listener existente, aplicar snapshot atual e configurar stage como visível.
2. `infoTick`: obter snapshot tipado de `EmbeddedAaProjection`, aplicar `NavigationUiPolicy`, atualizar stage; o refresh não pode bloquear thread AA.
3. `onHide`: cancelar animação, remover listeners como já faz com `AaHomeCard`.
4. `onEngineNavigationEnded`/`clearInfo`: `NavigationUiPolicy` devolve HIDDEN; a Home não renderiza último texto por engano.
5. Se AA não conectado: estágio exatamente como vc47.

## PASSO U6 — demonstração local

No flavor eval: adicionar cenários do `MODELOS/cenarios_navegacao.json`. Deixar `SIMULADO` visível; não invadir banco de viagens, não alterar estado real de Bluetooth/AA. Capturas obrigatórias com o usuário clicando em:

- Waze/AA sem rota: carro sem seta;
- esquerda, direita, rotatória, reto, curva suave, distância longa;
- evento desconhecido: sem seta errada;
- rota terminada: seta sumiu;
- AA cai durante a manobra: seta sumiu;
- ECO verde e player com capa + seta: sem qualquer sobreposição/corte.

## PASSO U7 — critério de aceite visual

O carro continua no centro; o mini-player continua funcionando, as capas persistem por faixa e a coluna direita mantém os 3 blocos de Minha viagem. A seta é **legível no primeiro olhar** mas não rouba a cena dos dados de condução. Critério 1024×600: todos os valores e botões fundamentais visíveis sem scroll.
