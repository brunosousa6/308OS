# C40 — Aprender um comando: gravar o que a tela da NWD envia

Data: 2026-12-18. Cartão C40 da esteira 1.1.0 REV02 (onda 6, P1, campo F21; depende do C39). Trabalho OFFLINE:
sem ADB, sem rede, sem rodar jadx (regra do card). Classes: **C** confirmado (código/hash/log de campo) ·
**P** provável · **N** não verificado. Nada abaixo vai para log, caixa-preta, exportação ou fixture.

## A. O que o app faz (e o que NÃO faz)

- O app **NÃO envia quadro nenhum** (Vehicle API somente leitura, ADR-004). O C40 é OBSERVAÇÃO: `CanLearnSession`
  (nova, `vehicle/`, lógica pura com relógio `MonoClock` injetado) lê o que **já chega** ao livro do C39
  (`RaiseFrameBook`, via `NwdTripLog.FrameTap`) e o log NWD, **separando o sentido**: caixa → NWD é o que a tag CAN
  entrega (RX do enlace serial da caixa, C em campo); NWD → caixa é o que sai na tag `nwdapp_UartCommunication`
  (C em campo para o 0xA6, 15/12/2026). A ponte da tela só rotula TX o tipo **0xA6** — o único com direção
  confirmada; nenhum outro tipo é rotulado TX sem evidência (não inventar).
- **Limitação honesta da fonte ao vivo (C):** o leitor atual lê só as tags CAN/Can → ao vivo a sessão enxerga
  apenas caixa → NWD. O TX de outros comandos só aparece em **captura de logcat no PC** ou replay de laboratório
  (sempre rotulado SIMULADO). A captura de um ajuste, portanto, se faz no PC; a tela conduz o roteiro e registra
  o que a caixa respondeu.
- Roteiro guiado na tela "Caixa CAN ao vivo" (cartão C40, existe só com a chave `canBoxEnabled` ligada):
  10 s de silêncio → mudar **UM** ajuste na tela da NWD → confirmar → 10 s de silêncio → desfazer → confirmar;
  **3 repetições**. O quadro é classificado pelo **instante da publicação** (`atMono`), não pelo refresh (1 Hz).
- **Candidato (regra do card):** o MESMO hex precisa aparecer nas 3 repetições, nas janelas ATIVAS (mudar/desfazer;
  o silêncio é o fundo), **nos dois sentidos em cada repetição**. Sem eco nos dois sentidos nada é afirmado; o TX
  visto nas 3 sem eco fica listado como **pista** para conferir na captura do PC — nunca como candidato.
- **Aceite 2:** sem NENHUM quadro NWD → caixa em janela ativa, o veredito é `NOTHING_SENT` e a tela registra
  **"por esta caixa não dá"** — com o aviso de que, ao vivo, o TX não passa pela tag CAN: antes de descartar de vez,
  capture o log no PC no momento do ajuste.

## B. Campo: como fechar o roteiro (a preencher na próxima visita)

1. Chave "Caixa CAN" ligada em Ajustes; leitor do log da NWD ativo (READ_LOGS + `canapp_debug`).
2. No PC, deixar um logcat rodando (mesma coleta da sessão `session_20261215_nativeexp_campo`), abrir a tela da
   NWD, executar o roteiro do cartão C40 para **UM** ajuste por vez — começando por:
   **zerar Trip A, unidade de consumo, luz de acompanhamento, idioma** (item 3 do card).
3. No PC, separar os sentidos: `grep -a "nwdapp_UartCommunication" <logcat>` para o TX NWD → caixa e as tags
   `CAN`/`Can` para o RX caixa → NWD; conferir com o que a sessão registrou.

| Ajuste (mudar e desfazer, 3×) | TX NWD → caixa visto? | RX caixa → NWD visto? | Candidato? | Observações |
|---|---|---|---|---|
| Zerar Trip A | (a preencher) | (a preencher) | (a preencher) | Se nada for enviado: registrar "por esta caixa não dá" |
| Unidade de consumo | (a preencher) | (a preencher) | (a preencher) | |
| Luz de acompanhamento | (a preencher) | (a preencher) | (a preencher) | |
| Idioma | (a preencher) | (a preencher) | (a preencher) | |

## C. Item 4 — a classe `peugeot.raise` relida (melhor evidência LOCAL)

O card manda reler a `peugeot.raise` do **CanAllInOne v26.10.30** (`diagnostics/session_20261215_nativeexp_campo/canapp_v26/CanAllInOne.apk`).
**A descompilação local dessa versão está INCOMPLETA**: `canapp_v26/jadx/` contém apenas `CarInfo.java`
(`com.nwd.can.sdk.data`, 143 campos — a usada pelo `NwdCarInfoParser`); **não há `peugeot/raise` da v26.10.30**.

O que existe de `peugeot.raise` decompilada é da versão **v.26.01.27A** (a instalada até 14/12; P2_14 §0):
`diagnostics/re_tripbutton/can_carconfig_app__app/sources/com/nwd/can/service/impl/carcase/peugeot/raise/`.
Prova da versão: SHA-256 do `CanProtocalUtil.java` = `bc63af71a3a437ab…` e do `peugeot_3008/raise/CanManager.java`
= `8bc602fe93a45519…`, **idênticos** aos citados no P2_14 §14 para o APK `351d63fc…` (v.26.01.27A). O
`peugeot/raise/CanManager.java` local hash `85b6689fed2e4e9c…` difere do `8f7a5808c0aa695e` do P2_14 (outra
execução do jadx; mesmas classes). **Tudo abaixo foi lido na v.26.01.27A; em 2026-12-19 o `requestTripSetting` foi relido na v26.10.30A ativa e é igual (§G).**

O que a relida mostrou (C no código; execução/emissão em barramento N):

1. **`requestTripSetting` NÃO é vazio na `peugeot.raise`** — monta quadro tipo **0x82**
   (`generateNullProtocal(6, (byte) -126)`, `CanProtocalUtil.java:970-987`) e envia por
   `addCheckSumAndWriteData2Uart4CanBox`. Contraste: na `peugeot_3008.raise` o método do `CanManager` é vazio
   (docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md §C) — era isso que a pesquisa do reset tinha olhado.

   | `TripInfo.mSettingType` | byte de dado d0 | quadro resultante |
   |---|---|---|
   | 2 | 0x41 (65) | `FD 06 82 41 C9` |
   | 3 | 0x22 (34) | `FD 06 82 22 AA` |
   | 7 | `mPage` (0, 1, 2…) | `FD 06 82 <mPage> ck` |
   | **1, 4, 5, 6 (e qualquer outro)** | **—** | **return: NÃO envia NADA** |

2. **Quem preenche `mSettingType`** (UI comum, `ui/common/fragment/TripFragment.java:4691-4724`):
   `bt_page1_reset` → 1 · `bt_page2_reset` → 2 · `bt_page3_reset` → 3 · `bt_speed_reset` → 4 · `bt_oil_reset` → 5 ·
   `bt_ele_reset` → 6; `turnPage` (`:4758-4772`) → 7 com `mPage` = página − 1. O caminho até a caixa:
   `TripFragment` → `CanSettingController.sendTripCmd` (`ui/carcase/peugeot/CanSettingController.java:216-218`) →
   `CanManager.requestTripSetting` (`peugeot/raise/CanManager.java:1091-1094`) → `CanProtocalUtil`.
   **Consequência:** o botão da página 1 **não gera TX nenhum** nesta classe; só as páginas 2 e 3 (e a troca de
   página) mandam quadro 0x82. **Qual página é a Trip A: N** (não verificado — não inferir). Se "zerar Trip A" for
   o `page1_reset`, a NWD v.26.01.27A não envia nada ao zerar — caminho coerente com o aceite "por esta caixa não dá",
   a confirmar em campo (§B).

3. **Consultas ao abrir telas** (`peugeot/raise/CanManager.queryInfo:936-997`, via `requestHostSetting`,
   `CanProtocalUtil.java:792-799`, quadro `FD 04 8F <b> ck`): `queryInfo(1)` → 0x7F; `queryInfo(2)` → **0x38
   (ajustes do carro)**; `queryInfo(5)` → 0x33/0x34/0x35 (o trio de viagem conhecido; também zera
   `mResetPage2/3` localmente); `queryInfo(6)` → 0x3B/0x3D; `queryInfo(7)` → 0x21 (A/C). O trio `FD 04 8F 33/34/35`
   já era confirmado em campo (C18 §C); o `FD 04 8F 38 CB` (pedir os ajustes) é derivado, N no barramento.

4. **Ajustes da aba "Central"** (`requestCentralSetting`, `CanProtocalUtil.java:430-455`): quadro tipo **0x80**
   (`generateNullProtocal(5, (byte) -128)`), `FD 05 80 <sub> <valor> ck`, sub-comando por ajuste: 42
   (auto-lock), 15 (modo destravar), 33 (destravar sem chave), 27 (portão-malas automático), 36 (mala), 19… —
   o caminho NWD da aba que o menu Peugeot chama de "Central" (unidades/idioma do painel seguem N não
   localizados nesta passada).

5. **Hora** (`requestTimeSetting:956-968`): `FD 08 A6 aa mm dd hh mi ck` — o mesmo 0xA6 já CONFIRMADO em campo
   (C42; CAN_TRIPA §D), o que valida o roteamento da classe ativa.

## D. Hex derivados (C no código, N nunca observados no barramento)

`ck = soma(len..payload) & 0xFF` (moldura FD confirmada em campo 2026-12-06): `FD068241C9` · `FD06822AA` ·
`FD0682<página>ck` (troca de página) · `FD048F38CB` (consultar 0x38) · `FD048F7F12` · `FD0580 2A <valor> ck`.
Estes hex alimentam os testes do `CanLearnSessionTest` como fixtures declarados — **nenhum foi capturado do carro**.

## E. Pendências

1. ~~**v26.10.30 (ativa) sem leitura**~~ — **RESOLVIDA em 2026-12-19 (§G):** a `peugeot.raise` da v26.10.30A
   (APK `5d5eb076…`, coletado da central) foi decompilada fora do repo e o `requestTripSetting` é o mesmo da
   v.26.01.27A (tabela §C.1 vale para a versão ativa).
2. **Campo (§B):** rodar o roteiro C40 para os 4 ajustes com captura de logcat no PC; separar TX/RX por tag;
   preencher a tabela. Zerar Trip A com Trip B preservada (critério do C18 §C) se um comando aparecer.
3. ~~**Roteamento**~~ — **RESOLVIDA em 2026-12-19 (§G):** `can_carversion_key` lido na central em 18/12 é
   `carversion_peugeot_308_2012_12_15_all_host_m` (não `…_all_m`) e roteia para `peugeot.raise`.

## G. Classe ativa com o modelo `{1-81-98}` (C44 parte 2 (c)/(d), 2026-12-19, offline)

Fonte: coleta de 18/12 em `backups/canallinone_26.10.30A/` (fora do Git) e o APK ativo
`CanAllInOne.apk` SHA-256 `5d5eb076a125f1b5d172e458a1929074b26870635fb74ba1c296fc809e7087a1` (v.26.10.30A, vc 26103024).
Detalhes e linhas em `docs/field/CANALLINONE_26_10_30A_20261218.md` ("Parte 2 (c)").

- **Classe ativa: `com.nwd.can.service.impl.carcase.peugeot.raise.CanManager` (C).** Não é `peugeot_3008.raise`.
  Evidência: `settings_system.txt:57` (`can_config_app_cartype_json.canManagerClassName`, `canProviderKey=canprovider_raise_fd`,
  `carTypeCmd=5`, `carVersionKey=carversion_peugeot_308_2012_12_15_all_host_m`, `carversionName=Mid`); `settings_system.txt:52,82,98`;
  tabela do próprio APK `res/xml/config_factory_carbands_info.xml:6432-6435` (`caryear_peugeot_308_2012_2018_keep_host` →
  `peugeot.raise.CanManager`, `carTypeCmd=@integer/hex5`).
- `peugeot_3008.raise` só roteia outros modelos na v26.10.30A (`config_factory_carbands_info.xml:6671`, Peugeot MPV; `:7048`).
  Seu `CanManager.requestTripSetting` continua vazio (`peugeot_3008/raise/CanManager.java:406`, jadx do APK ativo): não é a
  classe da central do Bruno.
- **`requestTripSetting` da v26.10.30A (C, código):** `peugeot/raise/CanProtocalUtil.java:955-972` — `generateNullProtocal(6, (byte) -126)`
  (0x82); `mSettingType` 2 → d0 `0x41`, 3 → `0x22`, 7 → `mPage`; **qualquer outro (1, 4, 5, 6) retorna sem enviar**. Idêntico à
  v.26.01.27A (§C.1): zerar Trip A pela tela da NWD continua sem TX se o botão for `bt_page1_reset` (tipo 1); qual página é a
  Trip A segue **N** (a medir no carro, sessão do C40).
- **`{1-81-98}` não identifica o modelo.** `1` = provider `raise` (`AppUtil.getProviderNumber`); `81-98` são dois bytes de chaves
  de estado (`AppUtil.getCanStateString`: `81` = câmera direita + sinal de vídeo 1; `98` = radar de ré 0x80 + trilha 0x10 + linha-guia
  0x08 [P]). Muda se esses ajustes mudarem. Para identificar a classe, usar `can_carversion_key` / `canManagerClassName`, não o
  sufixo `{…}`.
- O decompilado não foi copiado para o repo (fica no scratchpad da sessão); para repetir: `tools/bin/jadx` + `apktool d -s` sobre o APK
  acima, saída fora do Git. Sem mudança de código nem de teste nesta parte.

## F. Regras respeitadas (não mudaram)

Somente leitura; simulado nunca é real; candidato só nas 3 × dois sentidos; nada da sessão vai para cockpit,
BoardModel, Trip A/B, log, caixa-preta, exportação ou fixture; nome/número/texto de mensagem nunca saem da tela.
