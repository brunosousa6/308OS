# NWD com.nwd.can.setting — fluxo do pedido de viagem, destino dos dados, logs/upload (análise estática, offline)

Data: 2026-12-06. Escopo: delta sobre `docs/research/NWD_TRIPINFO_RE.md` e `docs/research/NWD_REVERSE_ENGINEERING.md` (não repetido: TripInfo não é exposto por AIDL/broadcast/Settings/Provider; ver TRIPINFO §1–§3). Sem ADB, sem rede, sem comandos à UART/CAN.
Classes: **C** = confirmado (código ou captura real), **P** = provável, **N** = não verificado.

## 0. Material analisado

- APK: `firmware/extracted/S212101/carconfig/app/.app/CanAllInOne.apk`, sha256 `351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3` = mesmo hash do APK puxado em `diagnostics/session_20261127_121524_full/apks/com.nwd.can.setting.apk` (`raw/com.nwd.can.setting.json`), `versionName v.26.01.27A_3.0[2600]`, `targetSdk 21`, `sharedUserId=android.uid.system` (C). O `system/app/CanAllInOne.apk` tem outro hash (`a7f72eb8...`, 16,5 MB) e **não** foi analisado (N; o anterior já concluiu que o em uso é o do `carconfig`).
- Fontes: jadx já existente, `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting/` (abrev. `J/`, `S/` = `J/sources/com/nwd/can/`, `A/` = `J/sources/com/nwd/alog/sdk/`). Manifest: `J/resources/AndroidManifest.xml` + `raw/com.nwd.can.setting.json` (`exported_effective`). Recursos (menus por carro): `apktool d -s` do mesmo APK para `C:/308OS_ext/re_cansetting/res` (fora do Git). `can.help`: `.../jadx/com.nwd.can.help/sources/com/nwd/` (abrev. `H/`).
- Evidência de campo reaproveitada (grep direcionado, sem ler logs inteiros): `diagnostics/session_20261206_101445/raise_logcat.txt`, `logcat_campo_0_5_5.txt`; `diagnostics/session_20261204_field040/logcat_full_2.txt`; `diagnostics/session_20261201_181554/logcat_live.txt`; `diagnostics/session_20261127_121524_full/nwd/logcat.txt`.

## 1. Fluxo exato ao abrir a tela de viagem

### 1.1 Cadeia (C, código)

| Passo | Onde | Evidência |
|---|---|---|
| Menu do carro Peugeot/raise carrega `headers_menus_peugeot` | `S/service/impl/carcase/peugeot_3008/raise/CanManager.java:253` | primeiro header = `feature_trip_settings` → `...ui.common.fragment.TripFragment` (`res/xml/headers_menus_peugeot.xml:4`, apktool) |
| Fragment é instanciado por nome (reflexão) | `S/setting/ui/app/cansetting/SettingFragment.java:651-671` (`Class.forName` `:664`, `setCurrentItem(0)` `:667`), `PageViewAdapter.java:11,47` (`FragmentStatePagerAdapter`, `Fragment.instantiate`) | não há referência estática a `TripFragment` fora de `AbsUiController`/`HeadUnitActivity`/`VESActivity`/`CarWheelFragment` (callbacks) |
| `onResume` da tela de viagem | `S/setting/ui/common/fragment/TripFragment.java:4750-4756`: `mCanSettingController.init()` (registra callback, `peugeot/CanSettingController.java:127-129`), `setOnTripInfoCallback`, **`queryInfo(3)`**, `CommonProtocalManager.queryInfo(22)` | `queryInfo(22)` só reentrega o `CarInfo` já em memória ao callback (`S/service/impl/manager/CommonProtocalManager.java:444-450`): sem UART (C) |
| Mapeamento 3 → 5 | `S/setting/ui/carcase/peugeot/CanSettingController.java:134-146` (`i==3 → b=5`), `:187` `canManager.queryInfo(b)` | |
| Pedido à caixa | `S/service/impl/carcase/peugeot_3008/raise/CanManager.java:328-331`: `requestHostSetting(...,51)`, `(...,52)`, `(...,53)`; depois `:332-334` reentrega `CanProtocalUtil.mTripInfo` (valor antigo) à UI | |
| Montagem do quadro | `S/service/impl/carcase/peugeot_3008/raise/CanProtocalUtil.java:560-567`: `generateNullProtocal(4,(byte)-113)` (= 0x8F), byte de dado = 0x33/0x34/0x35, `addCheckSumAndWriteData2Uart4CanBox` | |
| Resposta | `DataHandler.distribution` (`S/service/DataHandler.java:265-290`) → `mCanManager.receive` (`:288`) → `CanProtocalUtil.receive` → despacho `case 51/52/53` (`CanProtocalUtil.java:108-123`) → `responseTripInfo` (`:815-870`) → `onGetTripInfo` (`CanManager.java:84-88`) → `getCallBack4Ui().responseTripInfo` | |

Outros chamadores de `queryInfo(3)`: só `CarWheelFragment.java:155` (UI). `grep requestHostSetting|queryInfo(` em `S/sdk`, `S/service/outer`, `S/service/receiver`, `S/service/CanService.java`, `S/service/DataHandler.java` = **0** (C): **nenhuma transação AIDL, receiver ou serviço dispara o pedido 51/52/53 sem passar pela UI.** Não há temporizador/periódico do pedido (só `queryInfo` pela UI).

### 1.2 Confirmação em captura real (C, campo)

TX do próprio can.setting (tag `nwdapp_UartCommunication`, `JLog`, ligada por padrão; `UartCommunication.writeData` imprime todo TX em hex: `J/sources/com/android/utils/uart/UartCommunication.java:127-128`):

- `raise_logcat.txt:16339-16341`, 2026-12-06 10:33:32.960–.961: `FD048F33C6`, `FD048F34C7`, `FD048F35C8` (três quadros em ≤1 ms, mesma thread de UI). Respostas: `FD0E33FFFF008C199900000000007D` às 10:33:32.976 (`:16343`, +16 ms), `FD093400620032003D0E` às 10:33:32.988 (`:16347`), `FD093500A1001505F1EA` às 10:33:33.088 (`:16356`, +127 ms).
- Mesmo trio de TX em `logcat_full_2.txt:31753-31755` (12-04 17:35:24.669, pid 7922 = tid → thread principal), `:39386-39388`, e `logcat_live.txt:29772-29774` (12-01 18:24:20.578).
- Pedido isolado `FD048F38CB` (0x38, portas) em `raise_logcat.txt:16705`.
- Nuance (P): em `raise_logcat.txt` aparece 0x34 **sem** pedido imediato (`:15287` 10:33:23.6, `:15386` 10:33:25.2, `:20406` 10:34:52.5): a caixa também emite 0x34 espontaneamente de vez em quando. 0x33 e 0x35 só apareceram (1 vez cada) logo após o pedido. Amostra pequena; o padrão espontâneo de 0x34 não foi caracterizado (N). Em `logcat_campo_0_5_5.txt` há 0x33 (`:4411`) e 0x34 (10 ocorrências) sem TX 0x8F 0x33–0x35 na janela capturada (a tela provavelmente foi aberta antes do início da captura; N).

### 1.3 Componentes exportados que levam a esse fluxo

Manifest (`J/resources/AndroidManifest.xml`; `raw/com.nwd.can.setting.json`: `exported_effective`, `permission=null`; `targetSdk 21` e Android 7.1.1 ⇒ `intent-filter` sem `android:exported` = exportado). Nenhum componente declara `android:permission`; `grep <permission` no manifest = 0 (não há permissão própria nem `protectionLevel` a considerar). (C)

| Componente | Linhas | Aciona a tela de viagem? |
|---|---|---|
| `ui.FragmentActivity` (action `android.intent.action.startFragmentActivity`, categoria DEFAULT) | manifest `:74-79` | **Sim, por nome**: `S/setting/ui/FragmentActivity.java:26-29,86-103,117-126`: extra `fragmentclass` → `Fragment.instantiate(this, str, null)`; com `fragmentclass=com.nwd.can.setting.ui.common.fragment.TripFragment` o `onResume` da seção 1.1 roda. O extra `key` sozinho cai em NPE (`:92` `string.equals` com `string==null`): ramo morto. Registra receiver dinâmico `com.nwd.intent.ACTION_CLOSE_AC` que dá `finish()` (`:105-107`). (C no código; **não executado**) |
| `ui.MainActivity` (MAIN, LAUNCHER) | manifest `:53-58` | Abre `SettingFragment` com a lista de abas (`MainActivity.java:77-93,138-151`); extra `idkey=feature_trip_settings` (`CanApp.java:24,35`) é lido (`MainActivity.java:84`, `onNewIntent :110-117`) mas `SettingFragment.initDefaultPage` termina com `setCurrentItem(tpmsViewPosition)` incondicional (`SettingFragment.java:427-433`): qual aba abre por padrão não foi verificado (P que a aba 0 = viagem; `setUpPageView :667`). |
| `service.CanService` (actions `ACTION_CAN_SERVICE`) | manifest `:36-41` | Não aciona a tela; é o bind AIDL já analisado (sem método de viagem). |
| Receivers dinâmicos `ACTION_CAN_DEBUG_CMD`, `ACTION_DEBUG_DOOR`, `ACTION_OPEN_DEBUG` | seção 3.4 | Não acionam o pedido; ver 3.4. |

### 1.4 Classificação (Q1)

- **Interface própria para leitura/atualização de viagem por app de terceiro: não existe** (C). Não há método, intent, broadcast, provider ou Settings que peça 0x33–0x35 e devolva o dado decodificado.
- **Acionamento indireto: existe, exige apenas o `startActivity` de um app comum (sem permissão, C no manifest/código), mas não é "apropriado e só leitura".** Efeitos: (a) a Activity da NWD vai para o primeiro plano e cobre o Shell; (b) a própria NWD **escreve** 3 quadros 0x8F na UART da caixa CAN (idêntico ao toque do usuário, mas continua sendo escrita à caixa disparada pelo 308 OS); (c) o dado só chega ao 308 OS pelo logcat com `canapp_debug` (seção 3). Classificação: **"opção, padrão desligado, decisão do usuário"**, e qualquer implementação exige **ADR** (disparo de escrita indireta, ADR-004). Nada foi testado.
- Se um dia aprovada: `FragmentActivity` + `ACTION_CLOSE_AC` fecharia a tela; o custo de UX (flicker, perda de foco do Shell, risco de a NWD manter o foco com `singleTask`) não foi medido (N).

## 2. Para onde vão os dados decodificados

`DataHandler.distribution(byte[])` (`S/service/DataHandler.java:265-290`):

| Destino | Evidência | Pode ser lido por terceiro? |
|---|---|---|
| **logcat** tag `CAN` via `CanLog.print(bArr)` (`:266`) → `Logger.d` (`S/service/util/CanLog.java:79-85`); só se `sPrintLog` | formato `arquivo--método--linha------HEX`; no campo: `D/CAN ( 7899): SourceFile--distribution--1------FD0E33FFFF00871999000000000078` (`logcat_campo_0_5_5.txt:4411`) e `...--156------distribution#nomal data  = is ok` (`:4412`, = `DataHandler.java:284`, note o espaço duplo) | sim, com `READ_LOGS` (já usado pelo 308 OS) |
| arquivo do ALog SDK (mesma chamada `Logger.d`) | seção 3.2 | `/sdcard/Android/data/com.nwd.can.setting/files/...`: ler exige acesso ao dado do app (N como acessível em 7.1.1 sem root) |
| `LogView` (overlay de debug em processo): `printLog` `:668-677,740-746` | só em processo; ligado por `ACTION_OPEN_DEBUG` | não |
| ACK à caixa: `writeACK2CanBox` (`:287`, `:303`) | escrita da própria NWD a cada quadro normal | n/a |
| `mCanManager.receive(bArr2)` (`:288`) → `CanProtocalUtil` → `mTripInfo` estático (`CanProtocalUtil.java:23`) → callback in-process da UI | `NWD_TRIPINFO_RE.md §1` | não (C) |

- **Interface pública já decodificada para viagem: não existe** (C; confirmado de novo pelo caminho acima: o único ponto em que os quadros brutos saem do `DataHandler` é o log). `mTripInfo` não tem carimbo de tempo nem idade (`S/service/data/TripInfo.java`: só campos de valor, inicializados em `-1.0f`); valores inválidos viram `-1` por limites fixos (consumo/velocidade/range: `CanProtocalUtil.java:821,826,831,838,843,848,855,860,865`).
- `CanLog.print(Exception)` usa `Logger.w` (`CanLog.java:30-33`) e **não** é bloqueado por `sPrintLog` (ver 3.2).
- `UartCommunication`/`UartWorker` usam `JLog` (`nwdapp_*`): TX em hex sempre que `persist.sys.nwd.app.log.enable` ≠ false (`JLog.setPrint`, `J/sources/com/android/utils/log/JLog.java:43-47`; padrão do código = ligado); RX só imprime >874 bytes (`J/sources/com/android/utils/uart/UartWorker.java:118-119`). Campo: 1981 linhas `nwdapp_UartCommunication` em `session_20261127_121524_full/nwd/logcat.txt` com `canapp_debug` desligado (C).

## 3. Logs, privacidade, upload

### 3.1 Quem liga o quê

| Chave | Efeito | Evidência |
|---|---|---|
| `Settings.System canapp_debug == 1` | `CanLog.init` lê **uma vez** em `Application.onCreate` (`S/setting/ui/CanApplication.java:117` → `CanLog.java:18-28`); define `sPrintLog` (imprime `CanLog.print`) e o `storeEnable` do config novo | exige reiniciar o processo (C; já registrado antes) |
| `com.nwd.netapp.ACTION_DEBUG_DOOR` (dinâmico, sem permissão) | **muda `sPrintLog` em tempo de execução, sem tocar em `Settings.System` e sem reiniciar** | ver 3.4 (correção ao relatório anterior) |
| `persist.sys.nwd.app.log.enable` | desliga só os `JLog` (`nwdapp_*`) | `JLog.java:43-47` |
| arquivo-flag `/cache/nwdapplog` | sem ele o `FileLogUtils` (JLog→arquivo, `.../nwd_app_log/<processo>`, 2 MiB/arquivo, 50 MiB/pasta) fica desligado | `J/sources/com/android/utils/log/FileLogUtils.java:32-33,35-36,70-72`; estado no aparelho: N |

### 3.2 ALog SDK (`com.nwd.alog.sdk`): onde grava, rotação, retenção

- **Config capturada cedo** (C no código, P no efeito): `Logger.log` é estático (`A/Logger.java:8`); `ALog` guarda `Logger.getInstance().getConfig()` na inicialização do campo (`A/log/ALog.java:8`), momento em que `config==null` ⇒ `DEFAULT_CONFIG.config` (store=true, print=true, `A/LogConfig.java:87`, `A/Logger.java:44-47`). O `LogInitProvider` roda antes do `Application.onCreate` (`A/LogInitProvider.java:37-45`), logo antes de `CanLog.init(...)→setConfig(...)` (`Logger.java:57-62`). Consequência provável: **tudo que passa por `Logger.d/w/e` (fora do filtro `sPrintLog` de `CanLog.print`) é sempre gravado em arquivo e no logcat, qualquer que seja `canapp_debug`**; e `CanLog.setStoreLog(false)` (`CanLog.java:55-57`) altera outro objeto de config, sem efeito sobre `ALog`. Com `canapp_debug=1` os quadros brutos entram no mesmo fluxo. Verificação de campo sugerida (somente leitura): existência de arquivos em `files/nwdLog/ALog` com `canapp_debug=0`.
- **Diretórios** (C): `sdcardRootDir = context.getExternalFilesDir("nwdLog")` (`A/manager/StoreManager.java:159-191`) ⇒ `/sdcard/Android/data/com.nwd.can.setting/files/nwdLog/` com subpastas `ALog` (log geral, `:106-125`), `eLog` (exceções), `anr` (`:26-29`); zip temporário em `files/zip` (`:132-138`); fallback `cache/nwdLog` (`:145-155`, copiado e apagado por `CopyFileTask`, `A/network/CopyFileTask.java:19-30`). `ConfigInit.init` instala `CrashHandler` e `ANRMonitor` sempre (`A/ConfigInit.java:22-30`): exceções e travas gravam em `eLog`/`anr` **independente** de `canapp_debug`.
- **Formato**: `D/MM-dd HH:mm:ss.SSS\tTAG:mensagem` (`A/utils/LogUtils.java:22-43`); cabeçalho do arquivo com versão, `DeviceId`, versão do firmware e do MCU (`A/init/LogFileHeadHelper.java:16-33`). `DeviceId` = `ro.boot.emmc.cid.value` (CID do eMMC; `A/utils/DevicesUtils.java:21-24`): identificador único do aparelho.
- **Nome do arquivo e "rotação"** (C): `yyyyMMdd_HHmmss_SSS_<n>.txt` (`A/utils/FileNameUtils.java:44-59`); o nome só muda no início do processo ou quando o estado do MCU muda (`ConfigInit.java:33-40`, `FileNameUtils.java:69-71`). **Não há limite de tamanho por arquivo**: `FileUtils.writeQueue` só anexa (`A/utils/FileUtils.java:201-259`).
- **Buffer/gravação**: fila de 500 linhas, descarrega com ≥400 ou, ocioso, com ≥200 ou 60 s desde a última (`A/manager/IdleWriteLogMgr.java:60-68,69-79,102-113`); atraso típico até ~60 s; sobrecarga descarta linhas (`queue.offer`).
- **Retenção** (C): só avaliada **ao criar arquivo novo** (`FileUtils.java:213` → `deleteALogOldFile :119-127`): apaga arquivos mais antigos que `saveDuration` = 7 dias (`604800000`, `A/LogConfig.java:86`) e, do mais antigo ao mais novo, até a pasta caber em `logDiskSize` = 50 MiB (`52428800`, `:85`; `FileUtils.java:169-185`). `eLog` e `anr`: 10 MiB cada (`:129-137,159-167`).
- **Custo medido em campo** (C): em `logcat_campo_0_5_5.txt` (17 min) há 1222 linhas de tag `CAN` (≈108 KB), das quais só 25 são quadros `distribution` (10 de 0x34, 1 de 0x33); o resto são mensagens de GPS etc. O volume dos quadros da caixa Raise é baixo (guiado por evento).
- **`/sdcard/Logcat` não vem do ALog**: é o gravador do **com.nwd.can.help** (`H/can/help/constant/Constant.java:8`), gerado por ação manual do `LogView` (`H/can/help/view/LogView.java:83-93`, arquivo `ilogcat_<data>.txt`). O `SaveLogHelper` do mesmo APK usa `saved_logs` com limite de 8 MiB por arquivo e no máximo 10 arquivos (`H/logrecorder/helper/SaveLogHelper.java:278-280,403,409`). Gatilhos externos: receivers exportados `com.zxx.logcat.intent.SAVE`/`SHARE`, `com.nwd.ACTION_LOGVIEWSHOW` (`raw/com.nwd.can.help.json`, sem permissão). Origem dos arquivos que o usuário viu em `/sdcard/Logcat` não verificada (N).

### 3.3 Upload (C no código; execução em campo: N)

- **Destino** (só domínio): `www.nwdcloud.com`, por **HTTP sem TLS** (`A/network/UploadTask.java:56,273`). O mesmo domínio já aparece no tráfego do aparelho por outro componente (`session_20261127_121524_full/nwd/logcat.txt:48669,48966`, tag `OkGo`, processo não identificado aqui; o SDK `netapp` com esse domínio está embutido em audioset, can.help, can.setting, carad.service, carstore.service e mycar).
- **Disparos**:
  1. **Automático, a cada início do processo**: `LogInitProvider.onCreate` → `NetWorkHelper.startUpload()` com atraso de 60 s (`A/LogInitProvider.java:43`, `A/network/NetWorkHelper.java:35-37`) → `UploadTask(sdcardRootDir, false)`.
  2. **Manual forçado**: `CanLog.upload()` (`CanLog.java:59-61`) → `NetWorkHelper.enforceUpload` (`:23-29`); só pela UI: 8 toques rápidos na versão (`S/setting/ui/app/canupdate/CanUpdateVersionFragment.java:80-85`) ou botão `btn_log_upload` (`:31-32`), este visível só com `canapp_debug=1` (`:309`). Não alcançável por intent externo (a Activity `CanUpdateActivity` não é exportada, manifest `:80`).
- **Condições do automático** (`UploadTask.doInBackground`, `:246-263`): (i) `ACache.getToDayUpload()`: >24 h desde o último upload **bem-sucedido** (`A/ACache.java:9,46-48`; `setUploadTime` só em sucesso, `UploadTask.java:311-312`); (ii) `getPattern()`: POST ao servidor com `equipment_code` (= CID do eMMC), `equipment_version` e `pattern="cansettings"` (`:66-68`); o servidor responde `data=true/false` (`:94`); (iii) só então comprime **toda** `files/nwdLog` (inclui `ALog`, `eLog`, `anr`) e envia por POST multipart (`:268-289`), com os mesmos campos mais o zip. **Sem rede, repete a cada início de processo.** `canapp_debug` **não** é condição do upload automático (C): o que vai é o conteúdo da pasta naquele momento (com `canapp_debug=1`, inclui quadros brutos e, pelo 3.2, o resto do log do processo).
- **Flags que o desligam**: **nenhuma no app**. `LogConfig.isAutoUpload` (padrão `true`, `A/LogConfig.java:18,79`) **não tem leitor**: só campo e par get/set (`grep isAutoUpload` = 0 usos além da definição; `LogConfig.java:117-119`). Não é chave que desligue o upload (corrige a nota "Atenção" de `NWD_TRIPINFO_RE.md`, que a tratava como controle). O único freio real é externo: sem rede/DNS para o domínio, ou o servidor responder `false`.
- **Evidência de campo** (P): linhas `I UploadTask: result: ` (vazias) em `diagnostics/session_20261127_182421/nwd/logcat.txt:43836,49360` vêm de `CopyFileTask.onPostExecute` (`A/network/CopyFileTask.java:33-36`, tag `UploadTask`), **não** de upload de rede; nenhuma linha `getPattern`/`isUpdate` nos logs do repositório (N: a ausência numa janela curta não prova que nunca ocorre; o início do processo + 60 s raramente cai na janela).
- **Canal separado, mesmo vendor**: `com.nwd.can.help` (`H/can/help/constant/NetConst.java:19`, domínio `www.nowada.com:8100`, HTTP). Em `BroadCastReceiver` (`H/can/help/broadcast/BroadCastReceiver.java:178-286,297-351`), com rede e ACC ligado, consulta o servidor (`requestReportError`) quando há estado de "feedback"/erro aberto (`ConfigUtil.getErrorOpen/getNeedReportResult`); `ExecFunction` trata comandos recebidos, incluindo envio de log (`UPLODA_LOG`, usa `LogRecordService`, `/mnt/sdcard/Nwdlog`, zip `/mnt/sdcard/NwdLog.zip`; `H/logrecorder/LogConstant.java:68`, `.../work/ZipWork.java:230`), instalação de APK e reinício (`H/can/help/protocal/ExecFunction.java`). O gatilho `com.nwd.can.ACTION_OPEN_CLOSE_FEEDBACK` é receiver exportado sem permissão. O fluxo completo servidor→comando não foi lido (OkGoManager); **P** de que só age com o modo feedback aberto. O `com.nwd.mycar` também embarca o mesmo `LogInitProvider` (`raw/com.nwd.mycar.json`): mesma cadeia de upload no próprio processo (P).

### 3.4 Receivers dinâmicos sem permissão em can.setting (impacto em log e integridade)

Registrados em `S/service/CanService.java:279-298` e `S/service/DataHandler.java:679-685` com `registerReceiver(...)` sem permissão (C):

- **`com.nwd.netapp.ACTION_DEBUG_DOOR`** (`CanService.java:297`): `CanReceiver.java:521-531`: com `ext_appkey=canapp` e `ext_cmd=business_debug` (`S/sdk/netapp/debug/DebugDoor.java:7-10,23`), `ext_cmd_data` ≠ `"0"` liga `CanLog.setPrintLog(true)` e `setStoreLog(true)`; `"0"` desliga. **Muda o filtro do `CanLog.print` em tempo de execução, sem `Settings.System` e sem reiniciar o processo.** Isso **corrige** a afirmação anterior de que o log de quadros só liga lendo `canapp_debug` no `init` (`NWD_TRIPINFO_RE.md` revisão de 2026-12-02 e REVERSE_ENGINEERING §14.7-E: "Nada grava canapp_debug"): existe um segundo caminho de ativação, volátil (perde-se ao reiniciar o processo). Classificação: **opção, padrão desligado, decisão do usuário** (aciona componente da NWD por broadcast; não foi testado).
- **`com.nwd.can.ACTION_DEBUG_CMD`** (`DataHandler.java:88-148`, filtro `:683`): extras `can_data`/`can_data_no_check` (hex) são injetados em `distribution(...)` como se viessem da caixa; para quadro "normal" isso também chama `writeACK2CanBox` (escrita na UART). **Caminho de escrita e de falsificação de dados; fora de escopo, não usar.** Implicação de integridade (P): um app qualquer poderia fazer aparecer no logcat `CAN` quadros falsos com o mesmo formato; o `Logger.d("test ACTION_CAN_DEBUG_CMD:...")` da linha `:92` (sempre gravado, ver 3.2) precede o quadro e permitiria detectar a injeção. O 308 OS deve validar checksum (`chk = soma^FF`, `NWD_TRIPINFO_RE.md`) e a faixa de valores.
- **`com.nwd.action.ACTION_OPEN_DEBUG`** → `LogView.instance().showView()` (`CanReceiver.java:462-464`): overlay de debug na tela da NWD; sem utilidade para o 308 OS.
- **`com.android.action.ACTION_NOTE_APP_FACTORY_RESET` / `ACTION_TEST_FACTORY_RESET`** (receiver estático `ResetConfigReceiver`, manifest `:47-52`, exportado sem permissão): efeito não analisado (N); registrado só como superfície de risco, não usar.

### 3.5 Resumo (Q3)

| Pergunta | Resposta | Classe |
|---|---|---|
| Onde grava com `canapp_debug=1` | logcat (tag `CAN`) + `files/nwdLog/ALog/*.txt` do com.nwd.can.setting; `/sdcard/Logcat` é outro app (can.help, manual) | C / origem em campo N |
| Rotação | por início de processo/mudança de estado do MCU, sem teto por arquivo | C |
| Limite/retenção | 7 dias e 50 MiB (ALog), 10 MiB (eLog/anr), avaliado só ao criar arquivo | C |
| `isAutoUpload` | sem leitor; não controla nada | C |
| Upload | automático ≥1×/24 h por início de processo (+60 s) condicionado ao servidor; manual pela UI; destino `www.nwdcloud.com` (HTTP) com CID do eMMC | C (execução N) |
| Flag que desliga | nenhuma; só bloqueio externo (rede/DNS) | C |
| Log sempre ativo mesmo com `canapp_debug=0` | `Logger.*` (P), `JLog` TX (C), exceções/ANR (C) | misto |

## 4. Esboço de provider dedicado para a ROM futura (somente leitura)

Não existe interface apropriada na NWD (seções 1–2). Para a ROM própria, proposta de provider **do 308 OS** (nome ilustrativo; **exige ADR**; nada implementado):

- **Autoridade/URI**: `content://<pkg-308os>.vehicle/trip` (uma linha por escopo: `inst`, `trip_a`, `trip_b`).
- **Permissão**: `<pkg-308os>.permission.READ_VEHICLE`, `protectionLevel="signature|privileged"` (somente apps assinados com a chave da ROM ou privilegiados em `priv-app` com `privapp-permissions`). `android:exported="true"` com `android:readPermission` e **sem** `writePermission`; `grantUriPermissions="false"`. `insert/update/delete/call` lançam `UnsupportedOperationException` (sem canal de escrita nem de "pedido de atualização": um `call("refresh")` que dispare 0x8F é escrita e precisa de ADR próprio).
- **Colunas** (todas anuláveis; `NULL` = inválido/desconhecido, nunca `-1`):
  - Identificação: `scope` (inst/A/B), `source_frame` (0x33/0x34/0x35), `simulated` (0/1; regra "simulado nunca é real").
  - Valores: `consumption_raw10` (inteiro, décimos; **unidade do consumo não verificada**, mantida em `consumption_unit = 'UNKNOWN'`), `avg_speed_kmh` (A/B), `distance_km` (A/B/inst), `range_km` (só inst); limites como no código da NWD: consumo ≤300,0; range ≤2000; distância inst ≤6000; velocidade média ≤250; distância A/B ≤9999 (`CanProtocalUtil.java:821-866`).
  - Idade/validade: `rx_elapsed_ms` (relógio monotônico do último quadro daquele `source_frame`), `rx_wall_ms`, `age_ms` calculado na consulta, `last_request_elapsed_ms` (só informativo: 0x33/0x35 não são periódicos, ver 1.2) e `valid` (0 quando `age_ms` > limite definido por quadro, p.ex. 0x33 e 0x35 sem prazo implícito: **o prazo é decisão de projeto, não fato do protocolo**).
  - Auditoria: `checksum_ok`, `raw_hex` opcional (desligado por padrão: pode revelar dado do veículo).
- **Fonte dos dados na ROM** (a decidir; **nenhuma opção está aprovada**): (a) alterar o APK da NWD para publicar exige reassinar com a chave de plataforma, que não temos: **não proposto**; (b) leitor próprio exclusivo da `ttyS4` (a NWD mantém a porta aberta, `DataHandler.java:445-452`; dois leitores competem): pesquisa; (c) enquanto isso, o Shell já decodifica o log (`canapp_debug=1` + `READ_LOGS`) e pode expor o mesmo esquema internamente.
- Política de privacidade da ROM: sem uso de `Logger/ALog` da NWD como fonte persistente; ver decisões abaixo.

## 5. Impacto no 308 OS (resumo operacional)

1. Leitura por log continua o único caminho de leitura confirmado. Custo baixo (≈6 KB/min de linhas `CAN` medido), mas com `canapp_debug=1` os quadros também vão para `files/nwdLog/ALog` e, potencialmente, para o upload do ALog (3.3).
2. O pedido 0x33–0x35 só ocorre ao abrir a tela de viagem da NWD (C, campo); 0x34 pode aparecer espontaneamente (P). O Shell deve tratar idade (`*_ts`) e nunca apresentar valor sem validade como atual.
3. Dois caminhos novos registrados como opções (padrão desligado): `FragmentActivity`+`fragmentclass` (aciona a tela de viagem) e `ACTION_DEBUG_DOOR` (liga o filtro `CanLog.print` sem reiniciar). Ambos aciona componente da NWD; nenhum testado; ambos dependem de decisão do usuário.

## 6. Pontos não verificados

- Se o `canapp_debug=0` realmente deixa `ALog` gravando em arquivo (3.2) e qual é o conteúdo real de `files/nwdLog` no aparelho.
- Se o servidor da NWD responde `true` ao `getPattern` desta central; se o upload já ocorreu.
- Aba padrão da `MainActivity`; comportamento visual da `FragmentActivity` com `TripFragment` (foco/flicker).
- Origem dos arquivos em `/sdcard/Logcat`; efeito do `ResetConfigReceiver`; fluxo completo de comandos do servidor no can.help.
- `system/app/CanAllInOne.apk` (hash diferente) não analisado.
- Frequência real de 0x34 espontâneo e se 0x33/0x35 existem sem pedido.

## 7. Comandos executados (todos locais)

- `apktool d -s -f -o C:\308OS_ext\re_cansetting\res firmware\extracted\S212101\carconfig\app\.app\CanAllInOne.apk` (via `tools/bin/apktool.cmd`; saída fora do Git).
- `grep`/leitura dirigida do jadx existente e dos logcats listados em §0. Nenhuma conexão à central, nenhum envio externo.
