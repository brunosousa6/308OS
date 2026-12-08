# V6 A6 review final (G4) - 308OS

Escopo: `git diff` + nao rastreados (exceto `docs/308OS_*`). Leitura estatica; rodei so os testes Python
(`tests.test_apk_candidate_check`, `test_restore_vc27_vc32`, `test_v6_static_security`: 36 testes OK). Android NAO compilado nem
executado por mim (resultados JVM/AVD citados nos docs sao afirmacao do autor, nao verificada aqui).

**Veredito: SEM bloqueio ao release (nivel CANDIDATO_AVD/offline). Nenhum achado critico.** Nada aqui e PASSOU_CAMPO.

## Checklist (confirmado = li o fonte/grep)

| Item | Resultado |
|---|---|
| API > 25 | OK: unicos `SDK_INT >= 33` (KeyEventReceiver:55, NwdMediaMonitor:91, AndroidOpenHeadunitControl:90, NwdBroadcastReceiverLink:51) estao guardados; o diff so usa String/TextView/TextUtils/AtomicLong. |
| NwdTxGuard | OK: ALLOWED = {11,12,17,18,27,28} (NwdTxGuard.java:12-15); `NwdCanBinderLink:336 NwdTxGuard.require(code)` antes do transact. |
| transact(5) / ttyS4 / ACTION_DEBUG_CMD | OK em producao (grep: 0 ttyS4/ACTION_DEBUG_CMD em `main`). Ver V6F-05 sobre o `transact(cmd.tx)` da midia. |
| SteeringKeyMap.disabled() | OK: unico uso em `KeyEventReceiver.java:39`. |
| ObdGuard | OK: sem "04"; INIT usa ATSP0; ATSP1..9 so em FIXED_PROTO_LIST (opt-in por chave, pre-existente, nao e default). |
| Eval sem escrita global / NWD em onShow | Nada no diff toca; `SplitScreen.onShow` so le estado. |
| Main thread | OK: so montagem de strings em `onVehicle`/`update`. |
| PII docs/JSON | OK: sem MAC/IP/SSID/VIN/IMEI/caminho de usuario; so login publico do repo (URL de CI) e SHA-256 de certificado (nao e segredo). |
| Fixture androidTest no APK de producao | CONFIRMADO que nao vaza: `AaRaiseVisualFixture`/`Visual25Instrumentation` so em `src/androidTest`; nenhuma referencia em `src/main` nem em manifest de main; `sourceSets.main` so adiciona `simulation/twin/scenarios`; `-Pemu` so exclui jniLibs. PNGs em `diagnostics/*` e `*.apk` estao no .gitignore. |

## Achados

| ID | Sev. | Arquivo:linha | Cenario | Correcao |
|---|---|---|---|---|
| V6F-01 | Importante (nao bloqueia) | `SplitScreen.java:173-183`; chamada em `MainActivity.java:571-580` | Fonte/grau/frescor da media no Dividido so e recalculada em `onVehicle`. Se os snapshots param (provedor parado, ignicao off) o rotulo continua "ao vivo" e nunca vira "vencido ha X": a linha de proveniencia nova sugere frescor que nao e atualizado. Pre-existente para o valor, agravado pelo texto novo. Frequencia de `onVehicle` sem mudanca: NAO VERIFICADO. | Recalcular tambem em tick (1 Hz em onShow/Handler) ou via `BoardFeed`; ou cenario AVD UI-22 com snapshots parados. |
| V6F-02 | Menor | `NwdTripFrame.java:100`; `V6_PROVAS_JVM.md:12` | 0x1999 como sentinela do CONSUMO e inferencia (nos quadros reais aparece so no 3o campo, `RaiseFdTest`). O doc diz "DEFEITO REAL (655,3 -> ~0,15 km/L)" sem quadro de campo com raw=0x1999: e PROVAVEL, nao confirmado. O ramo FD nao tem teto de plausibilidade (o 2E corta em 300 L/100 km, `upTo`): raw 0x1000 (409,6) ainda passa. Comentario de `oil` diz "(0, 0xFFFF)". | Reclassificar como "provavel"; aplicar teto 300 no ramo FD (teste raw 3001 -> null); atualizar comentario. |
| V6F-03 | Menor | `BoardProvenanceTest.java:67`, `:123`, `:102-115` | Testes que passam por construcao: (a) `splitAndAaShareTheSameSourceText` compara `sourceTag` com `board().tag`, que agora chama `sourceTag` (tautologia; so divergiria com `estimated`); (b) `heldTag(t).length() <= TAG_MAX_CHARS + 9` e sempre verdadeiro dado o assert anterior (heldTag soma 9 caracteres); (c) `worstCaseRestoredAndHeldFit` monta "restaurado ha" por literal, sem `RaiseNote.stateText`; o limite de 52 nao passa por caminho real de "restaurado". | (a) valores literais esperados; (b) limite real ou remover; (c) construir o item restaurado via RaiseTrip (V6R-02 ja admite a limitacao). |
| V6F-04 | Menor | `V6_PROVAS_JVM.md:8-13,19-22` | Dos 14 testes novos so o C2 "falhou antes"; os demais passaram de primeira (documentado). Sao guardas de regressao, nao reproducoes: nao contam como CORRIGIDO_OFFLINE pela regra da spec. | Manter a coluna "Falhou antes?" e nao elevar nivel de O1/V1/V2 por eles. |
| V6F-05 | Menor | `tests/test_v6_static_security.py:144-152`; `NwdMediaBinderLink.java:153` | `test_transact_sem_codigo_5` so resolve literais/constantes; para `transact(cmd.tx,...)` (midia) e `transact(code,...)` (CAN) `value()` da None e o teste passa vazio. CAN e protegido em runtime por `NwdTxGuard.require` (confirmado); a midia nao e coberta estaticamente. O guard de midia aceita tx 5 = "banda" do radio (`NwdMediaGuard.java:270,375`), outra interface, pre-existente e fora do diff. | Documentar que a regra vale para o descritor CAN; opcional: falhar se `value()` der None em `transact` fora dos dois arquivos conhecidos. |
| V6F-06 | Menor | `tests/test_restore_vc27_vc32.py:152-158` | `skipTest` silencioso se o commit `1f1526e` nao existe (clone raso de CI): proveniencia da DDL vc27 fica verde-por-skip. | Falhar quando `CI` definido; `fetch-depth: 0`. |
| V6F-07 | Menor | `V6_UI_CAPTURAS.md:7-16`; `AaRaiseVisualFixture.java:104-108,49-52` | Numeros sem fonte reproduzivel ("~25 caracteres/linha a 16 sp", "pior tag 52 cabe em 3 linhas"); PNGs fora do Git sem SHA-256/dimensoes; UI-22 aceita variante `held` sem captura nem sentido no Dividido. Quadros gravados como NAO simulados em store isolado: so se sustenta se `BoardFeed.refresh` nao persistir (nao verificado). | Registrar SHA-256 dos PNG e metodo; restringir UI-22 a live/stale. |
| V6F-08 | Menor | `android/version.properties`; `V6_CANDIDATO_vc32_check.json` | version.properties em vc33/0.8.3, mas os APKs verificados sao vc32 (sem U1/C2, `git_sha: null`). Sem manifesto/CI de vc33. Risco: entregar vc32 achando que contem U1/C2. | Gerar vc33, rodar `apk_candidate_check.py --git-sha` e registrar CI do HEAD antes de qualquer pacote. |

## Falsos verdes / afirmacoes
- Nenhum doc novo afirma PASSOU_CAMPO/HOMOLOGADO (grep). "69 testes"/"40/40" (`V6_00_BASELINE.md:47`) vem de baseline anterior, nao reverificado aqui.
- `V6_CAN_CATALOGO_AJUSTES.md:9` admite que a secao C3 da spec nao foi conferida: lacuna honesta.
- Aviso de CRLF nos fontes alterados (git normaliza para LF): diff ruidoso, nao e defeito funcional.

## Re-revisao pos-V6F (leitura estatica; sem compilar; testes Python 7/7 OK em test_v6_static_security)

**Sem bloqueio.**
- V6F-01 (fechado, com ressalva): o tique de 1 s do `SplitScreen` (`tick`/`refreshAvg`, so entre onShow e onHide, postado no `root`/UI) chama apenas `BoardModel.readingAt` -> `aged`, funcao pura: nao chama `update`, viagem, MyTrip, `BoardFeed` nem grava; `updatedMono` so e escrito dentro de `update` (nao renova evidencia). `aged` reusa `NwdTripStore.TTL_MS`, `OBD_SNAPSHOT_MAX_AGE_MS`, `SNAPSHOT_MAX_AGE_MS`, `HOLD_MS`, `RaiseTrip.HOLD_FD_MS`; so rebaixa LIVE para STALE/MISSING (estados ja existentes) e usa o mesmo relogio `MonoClock.ELAPSED` do `BoardFeed`. Nada de Launcher/Home alterado (diff main: SplitScreen, BoardModel [so adicoes], NwdTripFrame, AaTripColumn, TripPresenter). Ressalva menor (V6F-09): leitura que ja nasce STALE do `update` nao envelhece no tique (idade e hold congelados ate o proximo `update`); aceitavel, e conservador.
- V6F-02 (fechado): `NwdTripFrame.java:128` usa `upTo(raw/10f, 300f)` + sentinelas 0 / 0xFFFF / 0x1999; comentario marca 0x1999 como PROVAVEL. Linha com dois `//` encadeados (cosmetico).
- V6F-03: literais no `BoardProvenanceTest` (linha tautologica +9 e comparacao sourceTag==board().tag verificadas por grep).
- V6F-05 (fechado): `test_v6_static_security.py:158-160` rejeita `transact()` nao literal fora de arquivos com NwdTxGuard/NwdMediaGuard; observar que a condicao e por arquivo (basta mencionar o guard no texto), nao por fluxo.
