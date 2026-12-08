# Revisão independente: onda FE offline (3ee5c86..a67eea4)

Escopo: somente leitura. Nada foi compilado nem executado (sem Gradle, sem AVD, sem ADB). Revisão estática do diff.

## Resumo
CRITICO 0, IMPORTANTE 2, MENOR 6. Não há mudança de lógica de AA, roteamento, prefs, DriveMode, ré, chamadas ou áudio/NWD. Alterações em src/main são apresentação, rótulos de acessibilidade e fixture ausente.

## IMPORTANTE
1. tools/ui_probe_run.py:158,174,176 e 152 (`--label`, `cases`): sem sanitização. `--label ../../x` ou caso `../x` grava fora de diagnostics/ui_offline/ (a afirmação "não grava fora" não é imposta no código). Além disso, o caso entra sem aspas em `am instrument -e case %s` (linha 122), sendo interpretado pelo shell do emulador. Ficou restrito ao AVD pelo guard, mas o limite de escrita no host falha. Correção: `re.fullmatch(r"[A-Za-z0-9_.-]+")` para label e casos, e conferir `out.resolve().is_relative_to(base)`.
2. tests/test_fe_frozen_paths.py:164-168: se o commit-base não existir (clone raso, CI com fetch-depth=1) o teste inteiro vira SKIP e o congelamento passa em silêncio. Também não cobre os pontos mais sensíveis do requisito: DriveMode, câmera/ré, Prefs, ThemeSpec, projection/, AndroidManifest e HomeScreen/MainActivity (roteamento). O diff atual confirma que nada disso mudou, mas o guarda não o impediria no futuro. Correção: falhar (não pular) quando em CI; ampliar a lista.

## MENOR
1. HomeScreen.java:316-319: `setTextSize(16)` (sp sem fontScale) virou `ui.scaleText(..., 16)` (com fontScale), então os atalhos agora crescem com fontScale. Isso é coerente com o restante do app, mas é mudança de tamanho em 1.0 também ocorre só se fontScale!=1. Com fontScale 1.2 e rótulo >9 chars (13*1.2=15.6sp) ou <=9 (19.2sp) o texto pode quebrar em 2 linhas (maxLines 2, padding 2dp) e aumentar a altura da faixa. Verificar na sonda. `label.length()` depende de label não nulo (não verificado a origem).
2. SplitScreen.java:57,61-62: cabeçalho 50 para 56 dp e botão 44 para 56 dp (+6 dp de altura da página). Em 600 dp de altura (1024x600@160 dá density 1, 1 dp = 1 px) o conteúdo ganha 6 px a menos; o corpo usa weight, por isso não empurra para fora, mas os cartões ficam 6 dp menores. Sem evidência medida nesta revisão.
3. RadioScreen.java:131-135: botões fixos 120/110/60/60/70 dp + 5x6 margens = 450 dp mais o rótulo com weight; a 1024 dp cabe. A altura fixa (56) prevalece sobre `minHeight` 64 do `ui.button` em modo EXACTLY, então 56 dp são aplicados. "Renomear" a 18sp com fontScale 1.2 em 120 dp (padding 20) provavelmente corta (já existia antes; não piorou).
4. MusicCard.java:54,87: o ramo `large` (160 para 120, controles 80 para 72) só é usado por MusicScreen.java:37. Home (HomeScreen.java:162) e Dividido (SplitScreen.java:66) usam `compact` (52 dp), portanto não são afetados. O disco continua circular (raio 80 > metade de 120, o Android limita o canto). A redução libera altura; não há risco de corte novo em fontScale 1.2.
5. AaHomeCard.java:150-156: `state` e `stateWide` alternam por visibilidade; o texto exibido é idêntico ao anterior (assunto/subtitle). Se algum teste lê `state.getText()` sem sessão ativa receberá "" (os testes em src/test que citam AaHomeCard não leem o campo, conferido por grep). Comportamento do AA inalterado.
6. ThemeContrastTest.java:108: o mínimo de 3.0 para textDim (14 sp, texto pequeno) é mais fraco que WCAG AA 4.5; `known()` (linha 128) sempre retorna false, ou seja, não há afrouxamento, mas o comentário cita testes @Ignore que não existem no diff. PrefsPayloadPreservationTest testa round-trip real de toJson/parse com igualdade de listas e pontos; adequado. Não cobre prefs do SharedPreferences, só ThemeSpec.

## Respostas pontuais
- Tokens: FONT_TITLE 22, FONT_SECONDARY 14, FONT_BODY 17, FONT_METRIC 34, BUTTON 64 e `SPACE_SM+2`=10 reproduzem exatamente os literais substituídos em Ui.java (title/label/body, button minHeight 64, padding 10, big 34, padding 4). Sem drift. Constantes não usadas (CARD_TITLE, CLOCK, MD/LG/XL, TOUCH_PRIMARY parcial) são só definições.
- Vazamento: VisualProbe/Visual25Instrumentation/fixtures estão só em src/androidTest; grep em src/main e build.gradle não os referencia. A fixture `radio_favs` ("9810|;9990|;10170|") só é escrita pelo instrumentation e é salva/restaurada via SAVED. Launcher não afetado.
- Guard de serial: `avd_adb.cmd` impõe `-s emulator-5554`, rejeita connect/tcpip/-e/-d etc. por igualdade exata e `guard()` aborta se `adb devices` listar não-emulador. Robusto o suficiente; ressalva: `-s`/proibidos embutidos dentro de uma string de `shell` não são filtrados (irrelevante no emulador). `--apk` do script só é lido para hash.
- PNG preto: rejeitado (luma<2.0, amostra 1/4 dos pixels) e exige 1024x600; teste cobre preto, resolução e lixo. Fraqueza: imagem quase preta com poucos pixels claros em colunas não amostradas passa.
- API 25: nenhum uso de API >25 no diff. `Ui.labelIcon`/`minTouch`, setContentDescription, setMinimumWidth são API 1+. Lambdas já eram usados (desugar).
- Rótulos MainActivity.java:366: `setContentDescription(... : null)` para tipos desconhecidos é inofensivo.

## Veredito
Não bloqueia a integração do código de apresentação. Antes de usar o script de sonda e o guarda de congelamento como gate de release, corrigir os itens IMPORTANTE 1 e 2.
