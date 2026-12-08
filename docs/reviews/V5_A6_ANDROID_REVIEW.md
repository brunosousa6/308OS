# V5 A6 — Revisão do diff Android da V5 (somente leitura, sem compilar, sem AVD), 2026-12-08

Escopo: `git diff -- android` (8 arquivos) + 6 arquivos novos (`ImmersiveMenu`, `HeroProvenance`, `GlobalSettingsPort` e 3 testes). Spec: `08_FRONTEND_EVAL_P0_P1.md`; capturas: `docs/plans/v4/V5_UI_CAPTURAS.md`. Não abri os PNGs nem executei testes.
Classificação: [C] confirmado (lido) · [P] provável · [N] não verificado.

## Resumo dos pontos pedidos
- **Estado global (Wi-Fi/BT/volume/brilho/EQ 0):** os 4 controles das Rápidas passam por `GlobalSettingsPort.Gated` fechado na Eval; botões sem listener, sliders desabilitados [C] (`QuickSettingsPanel.java:186-201,215-236,273-277`). Sessão EQ 0 bloqueada em `AudioEngine.java:32-43` e `AudioPolicy.java:51-53` [C]. Único código que toca `WifiManager`/`BluetoothAdapter`/`setStreamVolume`/`Settings.System.putInt` é `SystemPort` [C, grep em `src/main`]. Nenhum receiver novo no diff [C]; `KeyEventReceiver` usa `SteeringKeyMap.disabled()` (só log) [C]. Restam caminhos globais fora da lista da spec (V5A-01, V5A-07).
- **API 25 / AndroidX:** sem API > 25 nem AndroidX no diff; `static` em interface vale em minSdk 25; `Settings.System.canWrite` é API 23 [C].
- **Launcher:** Home e controles globais têm gate; `ImmersiveMenu`, `onBackPressed`, `CategoryLayout` e `AaTripColumn` alcançam o Launcher sem gate (V5A-02).
- **Proveniência:** valor e etiqueta vêm do mesmo `BoardModel` (`HomeScreen.java:380-392`, `HeroMetrics.metricOf`) [C]; risco de truncamento da etiqueta (V5A-03).

## Achados

| ID | Sev. | Arquivo:linha | Cenário | Correção |
|---|---|---|---|---|
| V5A-01 | IMPORTANTE (decisão do arquiteto) | `media/NwdRadioCommands.java:61`; `media/MediaHub.java:474-475` | Na Eval, Rádio/Música BT enviam broadcasts reais ao kernel/BT da NWD (troca de fonte, tirar mudo do A2DP, sintonia) e `dispatchMediaKeyEvent` a outros apps. Não há `IS_LAUNCHER` nesse caminho (grep: só MainActivity, HomeScreen, AudioEngine, VehicleApi). Não é Wi-Fi/ADB, mas é estado global da central acionado pela UI Eval. [C código; P efeito] | Decidir: gate Eval para comandos de escrita NWD (modo somente leitura) ou registrar como risco aceito. Teste de varredura estática (padrão `NwdReadOnlySweepTest`). |
| V5A-02 | IMPORTANTE | `BordoScreen.java:58-64`; `AaTripColumn.java:78-83`; `MainActivity.java:718`; `SettingsScreen.java:363-373` | A HOME vc27 validada no carro passa a usar `ImmersiveMenu` (Painel › Opções, menu de conteúdo da coluna AA), Voltar que consome o menu e `CategoryLayout` oculto. O doc admite que alcançam o Launcher. Sem evidência de Launcher nessas telas: só `launcher_home.png` e `launcher_rapidas.png`; AA não exercitado no AVD [C doc]. | Gate `BuildConfig.IS_LAUNCHER` mantendo `PopupMenu` no Launcher, ou ensaio Launcher AVD (Painel › Opções, AA) antes de promover. Nova versão de candidato (spec). |
| V5A-03 | IMPORTANTE | `HomeScreen.java:150-153,161`; `HeroProvenance.java:74,86,103` | Linha única, 10 sp, `ellipsize END`, ~140 dp (~25 caracteres) em 4 colunas. `NWD/RAISE — PROVÁVEL · retido` (~29) e `NWD/RAISE — NÃO VERIF. · vencido` (~32) cortam justamente o sufixo de estado: valor vencido ou retido aparece sem o rótulo. [P, cálculo; não vi o PNG] | Estado primeiro (`VENCIDO · NWD/RAISE`) ou abreviar (`RAISE prov.`), 2 linhas ou fonte >= 11 sp; teste JVM de comprimento máximo por etiqueta. |
| V5A-04 | IMPORTANTE | `AaTripColumn.java:78-83`; `MainActivity.java:424-426,678-706` | Só `BordoScreen.onHide` fecha o menu. `AaTripColumn` não tem dismiss, e `MainActivity` não chama `ImmersiveMenu.dismissOpen()` em `onPause/onStop/onDestroy` nem em `onReverseState` (só fecha `panel`). Menu aberto + ré/minimizar AA/Activity parada deixa o PopupWindow ligado à âncora (WindowLeaked em onDestroy; menu sobre a tela errada). A referência estática é fraca [C]; a janela não. | Chamar `dismissOpen()` em `onPause`, `onReverseState` e `AaTripColumn` ao ocultar/destruir. Teste AVD: menu AA aberto + ré simulada. |
| V5A-05 | MENOR | `ImmersiveMenu.java:21,41-58` | Slot estático único: abrir um segundo `ImmersiveMenu` não fecha o anterior (instâncias diferentes); o Voltar só fecha o último. | `show` chamar `dismissOpen()` antes de registrar. |
| V5A-06 | MENOR | `ImmersiveMenu.java:53-59` | Popup não focável: sem foco por D-pad/botões do volante/rotativo dentro do menu; toque fora passa ao botão de baixo (tocar de novo em "Opções" fecha e reabre). [P] | Documentar; opcional: toque no âncora com menu aberto apenas fecha. |
| V5A-07 | MENOR | `AutoScreen.java:255-256`; `SettingsScreen.java:248-249` | Na Eval, "Ajustes de Wi-Fi/Bluetooth" e "Configurações do Android" abrem o Settings do sistema, onde o usuário pode desligar o Wi-Fi (o app não o faz). | Esconder/avisar na Eval, ou aceitar e registrar. |
| V5A-08 | MENOR | `AudioPolicy.java:24-26` | `eqMode(int, boolean)` (2 args) continua público e sem gate; hoje só `AudioEngine` chama, com 3 args [C]. Regressão futura reabre a sessão 0. | Tornar o de 2 args package-private ou testar por varredura que só o de 3 args é usado. |
| V5A-09 | MENOR | `SettingsScreen.java:363-373` | `setVisibility(GONE)` no `CategoryLayout` sem opções devolve a largura à outra coluna (peso): categorias de um lado só mudam o layout para todos. Capturas só de Aparência (noite/dia/fonte 1,2). [P/N para as demais categorias] | Capturas de todas as categorias, ou fixar a largura da coluna e esvaziar só o fundo. |
| V5A-10 | MENOR | `GlobalSettingsPortTest`, `ImmersiveMenuTest`, `HeroProvenanceTest` | Testes faltantes: (a) nenhum teste JVM prova que `QuickSettingsPanel`/`AudioEngine` usam o `Gated` (só gate isolado com falso + prova AVD pontual); (b) etiqueta "retido" e comprimento máximo; (c) `ImmersiveMenu` testado só pelo registro estático falso (PopupWindow, toque fora, Voltar e AA sem teste; Bordo só no AVD); (d) `CategoryLayout` categoria vazia; (e) Launcher mantém controles habilitados (só PNG). Não executei os testes [N]. | Varredura estática de fontes + testes de comprimento/retido + teste Robolectric-free do contrato do menu (dismissOpen com 2 menus). |
| V5A-11 | INFO | diff completo | Confirmado: `SystemPort` replica o código antigo (Wi-Fi, BT, volume, brilho com fallback de janela), então o Launcher mantém o comportamento; leitura de estado (`isWifiEnabled`, `getStreamVolume`, `SCREEN_BRIGHTNESS`) continua nas duas variantes e é somente leitura [C]. |

Contagem: IMPORTANTE 4, MENOR 6, INFO 1, CRÍTICO 0.

## Veredito
Nenhum caminho da Eval altera Wi-Fi, BT, volume, brilho ou EQ sessão 0 por código do app [C]. Pendentes antes de candidato: V5A-02 (Launcher), V5A-03 (etiqueta truncável), V5A-04 (ciclo de vida do menu) e decisão sobre V5A-01. O que as capturas AVD não provam: AA, ré com menu aberto, Launcher em Painel/Ajustes e o carro.

## Decisões do arquiteto (sessão principal, 2026-12-08)

- **V5A-01: aceito e documentado.** Na Eval, os comandos de fonte, rádio e A2DP para a NWD e o `dispatchMediaKeyEvent` só disparam por ação explícita do usuário. São reversíveis pela própria UI ou pelo painel original e não derrubam o ADB. O ensaio futuro de rádio e áudio da Eval depende deles. São diferentes de Wi-Fi, BT, brilho e volume (bloqueados em V5). Reavaliar se o ensaio de campo mostrar efeito colateral.
- **V5A-07: aceito, menor.** Abrir o app de Ajustes do Android é uma navegação explícita para o sistema. Qualquer mudança feita ali é decisão do operador fora do Shell. Fica registrado no roteiro de campo: não mexer em Wi-Fi nos Ajustes do Android durante o ensaio.
- **V5A-02:** o código fica igual. As correções de moldura, popup e Voltar também valem para o Launcher. A evidência de Launcher no AVD fica pendente para a rodada de capturas.
- **V5A-03, V5A-04, V5A-05 e V5A-09:** corrigidos pelo A3 (ver o relatório final V5).

---

# Revisão final V5-14 (HEAD 4ba07e4) — A6, somente leitura, sem compilar, sem AVD/adb

Base: commits 3358ba1 (Eval), 6a0b0f4 (snapshot), 4ba07e4 (docs). Lido: `HeroProvenance`, `ImmersiveMenu`, trechos de `MainActivity`, `AaTripColumn`, `HomeScreen`, `legacy_snapshot.sh`, `avd_adb.py`, `legacy_snapshot_check.py` (db_canonical), `test_avd_adb.py`, JSON AVD definitivo, V4-13 e V5_BACKUP_DIAGNOSTICO.
Executado: `python -m unittest tests.test_legacy_snapshot tests.test_avd_adb` no Windows = **69 OK, 2 skips** [C]. WSL e JUnit/Android **não executados nesta passagem** [N] (WSL deu 58/58 na revisão anterior). Classificação: [C] confirmado · [P] provável · [N] não verificado.

## Status por item

| Item | Status | Evidência |
|---|---|---|
| V5A-03 etiqueta | CORRIGIDO | `HeroProvenance.java:12-18,31`: estado ("vencido · ", "retido · ") vem primeiro; `MAX_CHARS=50`; `HomeScreen.java:152` `setMaxLines(2)` + ellipsize END; faixa 104 dp só na Eval, Launcher fica GONE/76 dp (`HomeScreen.java:154,158`). `HeroProvenanceTest.everyTagFitsAndKeepsStateFirst` cobre as combinações (lido, não executado) [C]. Resíduo: V5A-12. |
| V5A-04 ciclo de vida | CORRIGIDO | `MainActivity.java:386` (troca de tela), `:427` (ré confirmada), `:682` (onPause), `:706` (onDestroy), `:722` (Voltar); `AaTripColumn.java:45-48` fecha o menu em `onViewDetachedFromWindow` [C]. |
| V5A-05 slot único | CORRIGIDO | `ImmersiveMenu.java:42-43`: `show()` chama `dismissOpen()` e `dismiss()` antes de abrir [C]. Resíduo: V5A-13. |
| A6-28 `max_freeze_s` 1..3 | CORRIGIDO | `legacy_snapshot.sh:25` (`1|2|3`, rc 2 nos demais); verificador também rejeita fora de 1..3 (V4-13) [C]. AVD: pausas de 3,0 s sem `am_anr`; controle manual de 8 s deu ANR (head age 5772 ms) [C, JSON]. |
| A6-29 `avd_adb` | CORRIGIDO | `avd_adb.py:35-50`: `ValueError` (não `assert`), recusa `connect/disconnect/tcpip/-e/-d/-H/-P/-L/pair/mdns` em qualquer posição, `-s` imposto, serial `emulator-N`; `cmd()` valida antes de `guard()` [C]. Resíduo: V5A-14. |
| A6-30 labwriter | CORRIGIDO | `tests/test_avd_adb.py:75-84` varre `settings.gradle*` e o módulo `:app` [C]. |
| A6-32 `db_canonical` | CORRIGIDO | `legacy_snapshot_check.py:209-211` + `test_a6_32_*` (ausente, `..`, base diferente) [C]. |
| JSON AVD definitivo × documentos | CONFERE | min/mediana/máx 130/245/620 (maxf 2) e 110/150/330 (maxf 3), 25/25 threads, pausas 0,1/2,0/3,0 s, retomada 0,09/0,06/2,39 s, ANR 5772 ms, 2 rejeições por orçamento, "40 snapshots" = 20+20: iguais no JSON, em V5_BACKUP_DIAGNOSTICO e no V4-13 [C]. A6-27 fechado. |
| `script_sha256` do JSON | CONFERE | `790e002c9801feddac9f8294dd30c822e78c50ce9c373e78e99d07afbf67f3ee` = sha256 de `tools/legacy_snapshot.sh` na árvore e no HEAD [C]. |
| Privacidade do JSON/docs | LIMPO | Sem usuário, IP, e-mail, SSID ou serial físico (revisão anterior; arquivos regenerados contêm apenas PIDs, nomes de thread e logcat sintético) [C/P]. |

Não reavaliados nesta passagem (continuam como na revisão anterior, todos IMPORTANTE/MENOR): V5A-01 (comandos NWD globais na Eval: decisão do arquiteto), V5A-02 (mudanças que alcançam o Launcher sem gate), V5A-06 a V5A-10.

## Achados novos (todos MENORES)

| ID | Sev. | Arquivo:linha | Cenário | Correção |
|---|---|---|---|---|
| V5A-12 | MENOR | `HomeScreen.java:152`; `HeroProvenance.java:15` | 50 caracteres em 2 linhas de ~25: a quebra por palavra pode gerar 3 linhas e o ellipsize END corta o fim; no pior caso (`retido · vencido · NWD/RAISE — NÃO VERIF.`, ~41) o grau "NÃO VERIF." some, mas estado e fonte continuam visíveis. Eval apenas. [P; não medi a largura] | Aceitável; ideal: `setMaxLines(3)` ou abreviar `NÃO VERIF.` -> `n/v`. |
| V5A-13 | MENOR | `ImmersiveMenuTest.java:31` | O teste só exercita o registro estático com menu falso; nada na JVM prova que `show()` fecha o menu anterior (código de PopupWindow). Nome do teste ("other instances untouched") descreve a semântica antiga. | Renomear/ajustar o teste e cobrir `show()` no AVD quando liberado. |
| V5A-14 | MENOR | `avd_adb.py:35,43` | O filtro é por igualdade exata; formas coladas (`-P5038`) não casam; `ADB_SERVER_SOCKET` do ambiente não é neutralizado. O alvo continua `-s emulator-N` e `guard()` aborta com serial não-emulador visível; sem caminho para a central por IP. [P] | Rejeitar prefixos (`startswith("-P"/"-H"/"-L")`) e remover `ADB_SERVER_SOCKET` do ambiente do subprocess. |

## Resultado
- **CRÍTICO aberto: nenhum** (nenhum crítico foi aberto nesta revisão; V5A-01 e V5A-02 seguem IMPORTANTES, com decisão do arquiteto).
- **Bloqueio ao push: NÃO há.** Pendências não bloqueantes: V5A-01/02 (decisão e ensaio Launcher antes de promover o candidato), V5A-12/13/14.
- Evidência de UI continua sendo só AVD; o carro (Eval vc32, Launcher, AA, ré com menu aberto) só o campo prova.
