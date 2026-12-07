# P2-14 — Hora, "tela superior" e captura do volante (evidência estática, offline)

Data: 2026-12-07. Agente A6a (`reverse-engineer`). Somente análise local: sem ADB, sem UART, sem rede, sem escrita fora de `docs/`. Não repete `NATIVE01_PAINEL_ORIGINAL.md` (citado como **N01**), `NWD_CANSETTING_RE_2.md` (**CS2**) nem `NWD_TRIPINFO_RE.md` (**TI**). Classes: **C** confirmado (código/manifest/recurso/log de campo), **P** provável, **N** não verificado.

## 0. Material e como regenerar (a saída do jadx/apktool fica fora do Git e pode sumir)

| Variante | Arquivo | SHA-256 | Versão | Papel |
|---|---|---|---|---|
| **EM USO** | `firmware/extracted/S212101/carconfig/app/.app/CanAllInOne.apk` (= `diagnostics/session_20261127_175531/apks/com.nwd.can.setting.apk`) | `351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3` | `v.26.01.27A_3.0[2600]`, vc 26012726, targetSdk 21 | `codePath=/nwdappconfig/app/.app/CanAllInOne.apk` (`diagnostics/session_20261127_121524_full/packages/dumpsys_com.nwd.can.setting.txt:211,216-217`) (C) |
| **ALTERNATIVA** | `firmware/extracted/S212101/system/app/CanAllInOne.apk` (15,8 MB) | `a7f72eb844e668e9f6409333cb720b84e0d62237a5cdd1d92ec5d02702ea39fe` | `v.22.12.29A_3.0[14:45]`, vc 221229, targetSdk 19 | **Não é o instalado** (o dumpsys mostra só o caminho `/nwdappconfig`). Encontrar algo nela **não** prova Activity instalada. |

Regenerar (saída em pasta fora do Git): `tools\bin\apktool.cmd d -s -f -o <pasta> <apk>` e `tools\bin\jadx.cmd -d <pasta> --no-res <apk>` (jadx da alternativa terminou com 4 erros de método, sem impacto nas classes citadas). `J/` abaixo = `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting/sources/com/nwd/can/` (jadx do APK `351d63fc…`); `A/` = jadx do APK `a7f72eb8…` (regenerado; volátil); `R/` = `res/` do apktool do APK em uso.

SHA-256 (16 primeiros hex) dos arquivos citados: `peugeot/raise/CanManager.java` `8f7a5808c0aa695e`; `peugeot/raise/CanProtocalUtil.java` `bc63af71a3a437ab`; `peugeot_3008/raise/CanManager.java` `8bc602fe93a45519`; `R/xml/config_factory_carbands_info.xml` `36d90abbd93f0b4b`; `R/xml/headers_menus_peugeot.xml` (em uso) `737ba1e3c73e0cd2`, (alternativa) `fdcdbd8b139a6519`; `diagnostics/session_20261129_122525/motor_ligado/settings_motor.json` `5d1679776396be2b`.

## 1. Conclusão

1. **Hora (C):** o atalho "Hora e data" abre `com.android.settings/Settings$DateTimeSettingsActivity` = **hora da central Android**. Rotular assim. Nenhuma prova de que ela comande o relógio do painel do carro.
2. **Achado novo que corrige o N01 §3.2 (C no código, P no efeito):** o N01 diz que não há "emissor de hora à caixa nos caminhos Peugeot". Isso vale para a classe `peugeot_3008.raise.CanManager`, mas **existe** um emissor em outra classe Peugeot: `peugeot.raise.CanManager` (variante de carro `…_no_keep`) escuta mudança de hora do Android e envia à caixa Raise o quadro **tipo 0xA6** com ano/mês/dia/hora/minuto (`J/service/impl/carcase/peugeot/raise/CanManager.java:399-402,873`; `CanProtocalUtil.java:956-968`). **O carro em uso (`…_keep`) é roteado para `peugeot_3008.raise`**, que tem **0** emissores de hora (grep de `Calendar|DateUtil|IDateTimeManager|requestTimeSetting|setTime|clock` na pasta = 0). Logo, nesta configuração, a NWD **não** repassa a hora do Android à caixa (C no código; execução N).
3. **"Tela superior" (P, nova pista):** a chave de campo é `carversion_peugeot_308_2012_12_15_keep` (`settings_motor.json:18`) e as strings do APK dizem `carversion_keep` = "Keep screen" / "**Salvar TELA Pequena**" (pt) / "**保留小屏**" (zh, "manter a tela pequena") e `carversion_no_keep` = "No Car Screen" / "**不保留原车屏**" ("não manter a tela original do carro"). Interpretação (**P**): `_keep` = a central **mantém ativa a tela pequena original do carro**. A "tela superior" lembrada pelo usuário é, portanto, mais provavelmente **o visor original do painel/topo do carro, com menu e relógio próprios**, que **não é um app da NWD** — nenhuma Activity do pacote abre esse menu (confere com N01 §1.3: nenhum APK NWD tem página de hora do carro). Não verificado fisicamente (N).
4. **Nenhuma Activity de relógio/tela superior na árvore Peugeot, nos recursos nem no APK alternativo** (C no escopo grepado; ausência de string não prova inexistência do menu; ver §4).

## 2. Os três atalhos (`core/NativeSettings.java:36-51`)

| Entrada | Alvos em ordem (`NativeSettings.java`) | Destino real (C) | Fallback é Android genérico? | Defeito de rótulo / ação para A6b |
|---|---|---|---|---|
| `CLOCK` (`:37-40`) | 1) `com.android.settings/com.android.settings.Settings$DateTimeSettingsActivity`; 2) `android.settings.DATE_SETTINGS`; 3) `Settings.ACTION_SETTINGS` com nota | 1 e 2: hora/data do **Android** (exportada, sem permissão; N01 §3.3: `PK/dumpsys_com.android.settings.txt:132,471,1053,1419-1421`; precedente da NWD `CalendarWidget.java:142-147`). 3: Configurações gerais, com aviso | Sim (todos) | `label="Hora e data"` → **"Hora da central (Android)"**. Alvo 2 sem `note`: aceitável após o rótulo. Alvo 3 já avisa. |
| `CAR` (`:42-44`) | 1) launcher de `com.nwd.can.setting` (`Apps.NWD_CAN`); 2) componente `…ui.MainActivity` | `MainActivity` (MAIN/LAUNCHER, singleTask; manifest `:53-58`; **instalada**: dumpsys). Os dois alvos resolvem a **mesma** Activity (redundância sem dano) | **Não** (se faltar, mensagem `missing`, sem abrir outra tela) | Rótulo correto. A aba aberta não é controlável (N01 §3.2: `initDefaultPage`); não prometer "Central". |
| `HEADUNIT` (`:46-49`) | 1) `com.android.car.setting/.home_horizontalActivity`; 2) launcher do pacote; 3) `android.settings.DISPLAY_SETTINGS` **sem `note`** | 1: ajustes da central NWD (abriu em campo: N01 §3.1, `logcat_campo_0_5_3.txt:41744-41745`); 3: **tela do Android** | **Alvo 3 sim, e silencioso** | **Defeito:** se 1 e 2 falharem, o alvo 3 abre "Tela" do Android sob o rótulo "Tela e ajustes da central (NWD)". Dar `note` ("Abrindo ajustes de tela do Android; não é o painel NWD") como o alvo 3 do `CLOCK`; manter o rótulo. |

Nenhum dos três é o menu do **painel/visor do carro**. O texto de `SettingsScreen.java:218` ("Ajustes do veículo (NWD)" para `car.setting`) segue **enganoso** (N01 §1.3-4); não alterado aqui.

## 3. Hora: evidência por variante Peugeot (todas no APK em uso, salvo indicação)

- **Seleção por modelo (C):** `R/xml/config_factory_carbands_info.xml:5821-5822` → `carversion_peugeot_308_2012_12_15_no_keep` → `peugeot.raise.CanManager` (`isPortraitSupport`, `isReverseControlSupport`); `:5824-5825` → `carversion_peugeot_308_2012_12_15_keep` → `peugeot_3008.raise.CanManager`, ambos `providerKey=canprovider_raise_fd`. Valor no aparelho em 2026-11-29: `…_keep` (`settings_motor.json:18`). Quem instancia: `AbsCanFactory.java:153,182` (`Class.forName(canConfig.canManagerClassName)`).
- **Emissor 0xA6 (apenas `no_keep`):** `peugeot/raise/CanProtocalUtil.java:956-968`: `generateNullProtocal(8, (byte)-90)` → array de 9 bytes `FD 08 A6 aa mm dd hh mi ck`; `aa=ano-2000`, `mm=mês+1`, `dd`, `hh`, `mi` (sem segundos e sem flag 12/24h; só `hiworld` acrescenta o byte 12/24h, `CanProtocalUtil.java:720`). Disparo: `onTimeChange()` (`CanManager.java:399-402`), registrado em `:873`. Formato derivado do código; **nunca observado em log** (N).
- **Variantes Peugeot com emissor (código): `hiworld` (`CanProtocalUtil.java:709-720`), `oudi` (`:617-627`), `peugeot/raise` (`:956-968`)**; `peugeot_3008/raise`, `peugeot_206to307/simple`, `simple`, `luzhen`, `xinbas`, `binary`: **0 arquivos** com `requestTimeSetting|requestDataTimeSetting|DateUtil` (verificado por pasta).
- **APK alternativo (`A/`):** emissores equivalentes em `peugeot/hiworld/CanProtocalUtil.java:953-960`, `peugeot/oudi/CanProtocalUtil.java:1046-1053`, `peugeot/raise/CanProtocalUtil.java:1160-1167`; `peugeot_3008/raise` = 0. **Não contém** nenhuma chave `…308_2012_15_keep`/`no_keep`: `carversion_peugeot_308_2012_12_15_all` → `peugeot.xinbas`/`peugeot.hiworld` (`A/res/xml/config_factory_carbands_info.xml:3047-3049`). Ou seja, é build anterior (2022-12-29) sem a entrada do carro em uso; **não serve de evidência do comportamento instalado**.
- **Menu Peugeot (C):** `R/xml/headers_menus_peugeot.xml` (em uso): Viagem, Central, Velocidade, Teclas (`PanelKeyFragment`), AMP, TPMS, Diagnóstico, Versão + atalhos A/C, 360, CD; **sem item de hora**. Alternativa (`fdcdbd8b…`): mesmas abas, sem Diagnóstico; **sem hora**. Falso positivo descartado: `fragment_central_settings.xml:63` casa `clock` só dentro de `mLock_LowerElectrolyticLock_cb` ("…ti**cLock**"). `feature_cartime_settings` continua só em `besturn`/`mazda` (`hippo` na alternativa).
- **Limite:** a UI "Central" mostra `mMeter_MeterColor` e idioma "aparece no painel" (N01 §3.2; `peugeot_3008/raise/CanManager.java:184-185`, `CanProtocalUtil.java:533-535,733`): é o único caminho NWD Peugeot que escreve em itens do painel. Nada lá é hora.

## 4. Pergunta física restante e roteiro para identificar a "tela superior" no carro

Nada do roteiro envia comando a MCU/caixa nem abre menu de fábrica da NWD (`com.nwd.factory.setting`, `FragmentActivity`, `ResetConfigReceiver`, troca de `can_carversion_key` ficam **fora**). Tudo é observação pelo usuário; onde há ação do usuário na central (item 3) ela é opcional e reversível.

1. **Registrar** (foto): hora na barra da central Android; hora mostrada no visor/painel original; modelo do visor (monocromático, colorido, quantas linhas).
2. **Menu próprio do carro:** com os comandos do próprio carro (haste/botões do painel, não a central), abrir o menu do visor e anotar os itens existentes (data/hora, idioma, unidades, luzes). Resultado esperado se P (§1.3): o ajuste de hora está **nesse** menu.
3. **(Opcional, decisão do usuário)** Depois de anotar a hora do visor, mudar a hora do Android em 1 minuto pelo atalho "Hora da central (Android)" e **voltar**; ver se o visor acompanhou. Esperado com `_keep`: **não acompanha** (nenhum emissor 0xA6, §3). **Ressalva (N):** não se sabe se a NWD repassa a hora ao MCU/RTC por outro caminho; se o usuário preferir não arriscar, pular este passo.
4. **Teste passivo no log já capturado ou na próxima captura:** procurar TX `FD08A6…` (tag `nwdapp_UartCommunication`, sem espaços) durante qualquer mudança de hora do Android: `grep -a "FD08A6" <logcat>`. **Presença** falsifica §1.2 (o carro estaria em `no_keep` ou noutra classe); **ausência** é consistente, não prova (janela curta).
5. **Na próxima visita (RUNBOOK, leitura):** confirmar `settings get system can_carversion_key` (leitura, sem alterar).
6. Resultado a registrar: (a) qual visor/menu contém a hora; (b) se o visor acompanha o Android; (c) se há outro item de "tela superior" (ex.: brilho/modo do visor).

## 5. Exportação da captura do volante (especificação para A6b)

**Já existe (C)** — `keys/KeyEventLog.java:11-44,52-67` (anel de 64, teto 20/s, excedente só contado em `rateDropped`), `KeyEventAdapter.java:21-23,47-80` (`REPEAT_GAP_MS=350`, `DUP_MS=20`, `LONG_MS=600`; fases `FIRST/REPEAT/DUPLICATE`), `KeyEventReceiver.java:106` (tempo = `SystemClock.elapsedRealtime()`, **monotônico**). **Lacunas para a exportação (C):** `seq` é incrementado **antes** de `log.add` (`KeyEventAdapter.java:76-78`), então eventos descartados por taxa **deixam lacuna em `seq`** (usar para detectar descartes); o anel sobrescreve os mais antigos (`total - size` = sobrescritos); não há cabeçalho, origem real/sintética, nem campo de efeito nativo.

**Formato (JSON Lines, UTF-8; 1 objeto por linha; sem rede; arquivo local do app):**

Linha 1 — cabeçalho:
`{"kind":"header","schema":1,"app":"<versionName>","exportedWallMs":<epoch>,"exportedMonoMs":<elapsedRealtime>,"simulated":false,"origin":"REAL|SYNTHETIC_REPLAY","total":<KeyEventLog.total()>,"retained":<n>,"overwritten":<total-n>,"rateDropped":<rateDropped()>,"capacity":64,"maxPerSecond":20,"params":{"repeatGapMs":350,"dupMs":20,"longMs":600}}`

Linhas seguintes — um evento (`kind:"key"`), campos:

| Campo | Fonte | Observação |
|---|---|---|
| `seq` | `Record.seq` | lacunas ⇒ descartes (`rateDropped`) ou sobrescrita |
| `monoMs` | `Record.atMs` | `elapsedRealtime`; nunca relógio de parede |
| `action` | `Record.action` | string do Intent como recebida (`"?"` se nula) |
| `extras` | lista `[{"key":"extra_key_value","type":"Byte","value":"7"}, …]` | **tipos preservados** (hoje `Record.extras` é `String` e `codeText/typeText` são `Tipo:valor`/`ausente`; A6b pode manter o texto e acrescentar a lista estruturada a partir de `KeyEventReceiver`) |
| `code`, `type` | `codeText`, `typeText` | `"ausente"` quando nulo; `Integer` só se `Number` (`asInt`, `KeyEventAdapter.java:82-85`) |
| `phase`, `sinceFirstMs` | `phase`, `sinceFirstMs` | inferidos do tempo (a NWD não publica fase confirmada) |
| `activeSource` | `Record.activeSource` | fonte de áudio ativa no instante |
| `forwarded` | `Record.forwarded` | `-` ou `Resultado:Ação`; **mapa de produção vazio ⇒ sempre `-` até a captura física** |
| `origin` | novo | `REAL` (broadcast da NWD) ou `SYNTHETIC` (replay de fixture); em replay também `simulated:true` no cabeçalho e faixa SIMULADO na UI |

Efeito nativo observado **manualmente** é um registro **separado** (nunca embutido no evento nem inferido): `{"kind":"nativeEffect","seqRef":<seq>,"observedBy":"MANUAL","effect":"<texto livre curto: ex. volume+1, faixa seguinte, nada>","atWallMs":<epoch>}`. Replay de fixture não gera `nativeEffect`.

**Testes (JVM, `KeyEventAdapterTest`/novo):** (a) entradas malformadas (código nulo, tipo não numérico, `action` nula, `extras` nulos) não lançam e produzem `ausente`/`?`; (b) duplicata `<20 ms` do mesmo `code/type` ⇒ `DUPLICATE`, **não** encaminha (`KeyEventAdapter.java:53-55,70`); (c) **dois toques legítimos** da mesma tecla com ≥20 ms e ≤350 ms ⇒ ambos viram evento, o 2º como `REPEAT`, e **ambos encaminham o clique** quando o mapeamento não suprime repetição (`:72`); com `suppressRepeats` o 2º não dispara (documentar); (d) descartes por taxa deixam lacuna em `seq` e `rateDropped>0`; (e) exportação preserva ordem por `seq`, cabeçalho coerente (`overwritten=total-retained`), `origin=SYNTHETIC` ⇒ `simulated=true`; (f) volume/telefone sem dupla autoridade: o mapa de produção vazio não encaminha nada.

## 6. Lacunas exatas (o que só o carro responde)

1. Qual é o visor/menu que contém a hora do carro e se ele acompanha a hora do Android (§4).
2. Valor real de `can_carversion_key` hoje e se `_keep` realmente significa manter o visor pequeno (§1.3 é **P**: apoia-se em strings e roteamento, sem teste).
3. Se existe repasse de hora do Android ao MCU/RTC por caminho não coberto (N).
4. Código/tipo/efeito nativo de cada tecla do volante (captura física pendente, `03_ACHADOS` item sem fechamento físico).
