# U1/U2 | Frontend 1024x600: correções de consistência e regressão

## Estado
V4: 20 cenários visuais em AVD API25 com Eval sintética. V5: correções verificadas de Home Eval por fonte, Rápidas bloqueadas, moldura vazia em Ajustes, menu imersivo e Voltar. A vc32 e os PNGs de V5 **não foram homologados na central**; capturas usam APK de laboratório x86_64, não o ARM assinado arquivado. Uma revisão final ainda detectou **falta de origem/grau do Raise na coluna AA e na tela Dividido**.

Arquivos: `screens/HomeScreen.java`, `screens/SplitScreen.java`, `screens/AutoScreen.java`, `screens/BordoScreen.java`, `screens/HistoryScreen.java`, `screens/MapScreen.java`, `screens/SettingsScreen.java`, `screens/QuickSettingsPanel.java`, `vehicle/HeroProvenance.java`, `widget/TripPresenter.java`, `widget/AaTripColumn.java`, `widget/ImmersiveMenu.java`, `MainActivity.java`, `core/DriveMode.java`.

## Solução focada

### U1 — Proveniência única para todos os cards
- Centralizar apresentação da leitura em lógica pura que recebe `BoardModel.Reading`, `RaiseTrip.Item`, fonte, idade, estado e flag simulado. Reutilizar `HeroProvenance`/`RaiseConfidence`; não criar uma segunda fórmula ad hoc no AA.
- Coluna AA e SplitScreen devem mostrar **fonte + grau + frescor** para consumo, autonomia, velocidade e Trip quando a fonte é Raise.
- Estado `vencido`/`retido` vem antes da origem no texto para não desaparecer por ellipsize. `SEM DADOS`, `PROVÁVEL`, `NÃO VERIFICADO`, `SIMULADO` não podem ser omitidos para economizar espaço.
- Um valor Raise não confirmado não pode herdar o grau confirmado de outra métrica do mesmo quadro. Corrigir apenas o consumidor que perde informação, não rebaixar todos os graus indiscriminadamente.
- Consumo km/L, L/100km, média MyTrip e total original devem estar com origem/unidade distinta.
- Não reduzir a fonte abaixo do legível só para “caber”; dar 2 linhas quando necessário, alvos de toque >=48dp para botões de uso.

### U2 — Ciclo de vida, condução e teclado
- `ImmersiveMenu`: fechar ao sair de tela, pausar Activity, destruir, receber ré confirmada e trocar modo AA. Testar `Voltar` uma vez fecha só o menu; segunda vez volta à Home. Não deixar PopupWindow sobre a câmera.
- Não permitir configurações e EQ durante condução em velocidade confiável; quando velocidade é desconhecida/não confiável, manter bloqueio conservador, sem inferir “estacionado”.
- `GlobalSettingsPort`: Eval bloqueia Wi-Fi/BT/volume/brilho/sessão0; Launcher mantém comportamento antigo. Ações NWD rádio/A2DP na Eval continuam sob consentimento explícito no toque (decisão V5A-01), nunca automáticas.
- Preservar temas e layouts personalizados do usuário. Padrão de abas (novos usuários) e versões com prefs antigas devem coexistir.
- App de mapas offline só desenha posição real quando há GPS; sem `.map` local, placeholder honesto, sem prometer navegação por rota interna. O SplitScreen é UI, não necessariamente split nativo de outro app.

## Testes visuais a executar no AVD API25 1024x600@160

| ID | Caso | Resultado exigido |
|---|---|---|
| UI01 | Home Launcher noite/dia, 1.0/1.2 de fonte | 76dp sem fonte falsamente inventada |
| UI02 | Home Eval com simulado | SIMULADO em todos os dados artificiais |
| UI03 | Home Eval com valor retido/vencido | Estado legível e antes da fonte |
| UI04 | AA conectado sintético, coluna Trip | Origem Raise e grau por variável |
| UI05 | Dividido mapa+dados+AA | Sem valor sem fonte, sem corte horizontal |
| UI06 | Ajustes todas categorias e Aparência | Nenhuma moldura vazia |
| UI07 | Ajustes texto ampliado 1.2 | Sem sobreposição/controles fora da tela |
| UI08 | Painel > Opções aberto, toque fora, Voltar | Sem barra Android e sem menu órfão |
| UI09 | Menu aberto + ré simulada | Menu fecha e tela de ré domina |
| UI10 | AA fullscreen/minimizado/dividido | Sem reconnect USB desnecessário |
| UI11 | Chamada durante AA e retorno | Voz preservada, foco correto |
| UI12 | QuickSettings Eval clique/deslize | Configurações globais idênticas antes/depois |
| UI13 | QuickSettings Launcher | Controles legados não somem |
| UI14 | História atual/fechada/legada/parcial | Classificação correta, sem dados sintéticos gravados |
| UI15 | Carro: portas sem evento, valores inválidos | Desconhecido, não “fechado” falso |
| UI16 | Mapa sem arquivo e sem GPS | Placeholder, sem posição fabricada |
| UI17 | DSP sobre FM/BT nativos | Selo SEM DSP, não ativo |
| UI18 | UI com ausência de CarInfo e OBD | “Sem dados”, sem último valor com rótulo atual |
| UI19 | Rotação de estado APP -> AA -> Home | Estado/menus restaurados corretamente |
| UI20 | AVD screenshot compare vc32 vs novo | Diferenças intencionais marcadas e revisadas |

As imagens V5 em `diagnostics/ui_v5/` são LOCAIS e fora do Git; não inventar que estão em `main`. Guardar novos PNGs em pasta local com manifest `hash`, resolução, pacote, git_sha, dados sinteticos e cenário; documentar nome e aprovação por revisão visual real.

## Gate
- 20/20 cenários previstos com evidência efetiva, **ou** relatar exatamente quais não puderam rodar e por quê.
- Nenhuma regressão de ré/chamada, bloqueio de condução e foco de AA.
- Sem alterar visual do launcher validado somente para embelezar Eval.
- Android API25: `PopupWindow`, `ScrollView`, layouts em Views Java; não introduzir SDK >25 por acidente.

## Fontes
- `docs/plans/v4/V5_UI_CAPTURAS.md`, `docs/reviews/V5_A6_ANDROID_REVIEW.md`, `docs/plans/v4/V5_RELATORIO_FINAL.md`.
- https://developer.android.com/topic/performance/issues/anr (main thread/anr)
