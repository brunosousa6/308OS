# NWD TripInfo / viagem / temperatura do motor — análise estática (offline)

Escopo: `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting` (jadx). Análise somente local, sem ADB.
Caminhos abaixo relativos a `.../jadx/com.nwd.can.setting/sources/com/nwd/can/` (abrev. `S/`), exceto o manifest (`.../jadx/com.nwd.can.setting/resources/AndroidManifest.xml`, abrev. `M`).
Classificação: **C** = confirmado (código mostra), **P** = provável, **N** = não verificado.

## Revisão de 2026-12-02: existe um caminho pelo log (a validar em campo)
A conclusão abaixo vale para AIDL/broadcast/Settings, mas não cobria o log nem a ROM própria.
- **C (código):** quadro `2E tipo 06 d0..d5 chk`, big-endian; `chk = soma(tipo..dados) ^ FF` (`RaiseCanProtocal2E`). 0x33 = instantâneo/10, autonomia, distância; 0x34/0x35 = Trip A/B: consumo/10, velocidade média, distância.
- **C:** `DataHandler.distribution` chama `CanLog.print(bArr)` para todo quadro (`DataHandler.java:266`). Só emite com `canapp_debug=1` lido no `init` do processo. A captura de 2026-11-29 ligou a chave com o processo já iniciado: não tem os quadros.
- **C:** a tela pede 51/52/53 por `queryInfo(5)` → `requestHostSetting` (0x8F, escrita na caixa). **N:** se a caixa também envia os quadros sem pedido.
- **C:** o APK em uso é `/nwdappconfig/app/.app/CanAllInOne.apk` (partição `carconfig`); assinatura é a da plataforma NWD (a mesma do `framework-res`), cuja chave privada não temos; `ro.debuggable=1`.
- **Atenção:** `LogConfig.isAutoUpload` é true por padrão: ao ligar `canapp_debug` a NWD grava log e pode tentar enviá-lo. Testar com a central sem internet e desligar depois.
- Unidade do consumo: **N** (o quadro não a traz).

Caminhos, em ordem: (1) confirmar no log; (2) Shell lê o logcat com `READ_LOGS` (permissão development, `pm grant`, ou priv-app), com o custo de log/gravação a medir; (3) na ROM, um leitor próprio na camada NWD (depende de alterar o APK sem a chave da plataforma ou de um proxy da serial): pesquisa, não prometido.

## Conclusão

**Não existe caminho só-leitura para um app externo receber TripInfo / autonomia / consumo médio Trip A/B / velocidade média / distância de viagem do serviço da NWD.** (C, dentro deste APK com.nwd.can.setting.)
O TripInfo é entregue apenas a callbacks em processo da própria UI da NWD. Nenhuma interface Binder/AIDL, broadcast, Settings.System ou ContentProvider carrega esses campos.

## 1. Para onde vai `getCallBack4Ui()` (C: só in-process)

- `service/abs/AbsCanManager.java:63,70-72` — `getCallBack4Ui()` devolve `mUiCallback` (campo `T`), preenchido por `registCallback` (`service/impl/carcase/peugeot_3008/raise/CanManager.java:361-367`).
- `peugeot_3008/raise/CanManager.java:84-88` — `onGetTripInfo` → `getCallBack4Ui().responseTripInfo(tripInfo)`. Nada mais é feito com o TripInfo (diferente de `onGetCarInfo`, linha 52-54, que chama `AbsSender.showCarInfo`, e de door/radar/SWC angle que também passam por `AbsSender`).
- Implementador do callback: `setting/ui/carcase/peugeot/CanSettingController.java:96-97` → `notifyTripInfo`; registrado em `:128` (`getCanManager().registCallback(this.mUiCallback)`).
- `setting/ui/AbsUiController.java:178-186` — `notifyTripInfo` itera `mOnTripInfoCallBackList` (CopyOnWriteArrayList, linha 364-371) chamando `TripFragment.OnTripInfoCallBack.onNotifyTripInfo` (interface Java simples, `setting/ui/common/fragment/TripFragment.java:569-571`). Consumidores: TripFragment, CarWheelFragment, VESActivity.
- UI e serviço estão no mesmo processo: `grep android:process` em `M` = 0 ocorrências. (C)
- `service/data/TripInfo.java:4` — `public class TripInfo` sem `Parcelable` (0 ocorrências): a classe nem consegue cruzar Binder. (C)
- `mTripInfo` é campo estático (`peugeot_3008/raise/CanProtocalUtil.java:23`) acessado só por `CanManager.java:333` e pela UI.

## 2. Interfaces externas (C: nenhuma carrega viagem)

Conexão: `CanService` exportado, sem `android:permission` (`M:36-41`), actions `com.nwd.can.service.impl.carcase.ACTION_CAN_SERVICE` e `com.nwd.can.service.ACTION_CAN_SERVICE`; `service/CanService.java:185-189` `onBind` devolve `AbsFeatureFactory...getAbsFeature()` (= `CanRemote4AppFeature`, `service/outer/aidl/AbsFeatureFactory.java:41`). O app roda com `sharedUserId=android.uid.system` (`M:2`), mas o bind não exige permissão. `initSucess` já nasce `true` (`CanRemote4AppFeature.java:28`); `initSdkCfg` (`:394-402`) não bloqueia nada.

`ICanRemote4OuterFeature` (códigos de transação, `sdk/outer/adil/ICanRemote4OuterFeature.java:136-163`): sendCanData=1, initSdkCfg=2, addCallBack4Outerface=3/remove=4, doCheckSumAndWriteData2Uart4CanBox=5, generateNullProtocal=6, getProtocalStartOffset=7, getDataType=8, add/remove Air 9/10, Door 11/12, SWCAngle 13/14, Radar 15/16, CarInfo 17/18, CanVolume 19/20, Camera 21/22, CanData 23/24, CanSetting 25/26, CanCarInfo 27/28. Nenhum método de viagem/consumo/autonomia.

Payload das callbacks `ICanRemoteModelCallback` (`sdk/outer/adil/ICanRemoteModelCallback.java:22-26,31-32`): `onDistributeCanData(byte[])`=1 e `onDistributeCarInfo(CarInfo)`=2.

O que `CanRemote4AppFeature.handleData` distribui (`service/outer/aidl/CanRemote4AppFeature.java:89-383`): quadros com cabeçalho 110 (`sdk/outer/protocal/RemoteProtocal.java:5,46-53`) e tipo em `bArr[1]`: 1 AC, 2 CarInfo, 3 porta, 4 radar, 6 ângulo SWC, 7 câmera, 10 volume, 11 CanSetting. Os `pack*` em `sdk/outer/protocal/RemoteProtocalPack.java` (linhas 177-735) não incluem nenhum `packTrip`. `grep Trip` em `sdk/outer/protocal` e `sdk/outer/deal` = 0 ocorrências. (C)
O CarInfo empacotado só tem `mCanDriverMileage*`, `mOilSurplus`, `mInstantanOil`, `mAverageOil/2/3`, `mSingleMileage`, `mTRIPAMile` (`RemoteProtocalPack.java:329-446`; parse em `RemoteProtocalParse.java:213-379`). Não há velocidade média, consumo médio Trip A/B (nos campos do TripInfo) nem distância de viagem do TripInfo.

`ICanRemote4OuterCallback` (`addCallBack4Outerface`, `sdk/outer/adil/ICanRemote4OuterCallback.java:29-30`: onDistributeRawData=1, onDistributeCanData=2): o servidor só registra (`service/outer/aidl/AbsFeature.java:22,53-61`) e **nunca difunde** nesse `mCallbackList` (única referência além de add/remove = linha 22/54/236). Caminho morto: nenhum dado chega. (C)

`mCallbackCanDataList` (`addCanDataCallBack`) recebe quadros com `bArr[0] != 110` (`CanRemote4AppFeature.java:100-130`). Os `distribution(byte[])` do código são todos `RemoteProtocalPack.pack*`/CarInfo empacotado (cabeçalho 110), exceto um quadro de controle de AC (`service/protocal/raise/RaiseCommonCanProtocalUtil.java:688-692`, eco de comando de A/C, não viagem). Os quadros brutos da caixa entram por `service/DataHandler.java:265-290` → `CanManager.receive` e não são reexpostos. (C para o código; P para o eco de A/C ser não-110.)

### Atenção: caminhos de ESCRITA na mesma interface (não recomendados)
- `doCheckSumAndWriteData2Uart4CanBox` (transação 5; `service/outer/aidl/AbsFeature.java:175-181`) escreve bytes arbitrários na UART da caixa CAN; `sendCanData` (1) aceita tipos 36/39/40 (`CanRemote4AppFeature.java:415-429`). Isso permitiria, em tese, a um terceiro emitir o pedido de viagem (abaixo) — **violaria a regra de somente leitura (ADR-004) e exige ADR antes de qualquer uso.** Não foi proposto nem testado.

## 3. Broadcast / Settings.System / arquivo (C: nada de viagem)

- `sendBroadcast` em `service/abs/AbsSender.java` (linhas 133-871) usa `CanDefine.ACTION_SHOW_CAR_DOOR/RADAR/AIRCONDITION/360_VIEW_SETTING/RADAR_SOUND_SETTING/KEYCODE_STUDY/SHOW_VOLUME_STATUS/SHOW_CAR_WARNING_INFO/STATUSBAR_STRING`; vários via `LocalBroadcastManager` (só in-app). `sendOutsideTemperature` (`AbsSender.java:280-301`) transmite **só a temperatura externa** (`ACTION_STATUSBAR_STRING`, extra string; descarta valores contendo "-40", linha 281).
- `sdk/outer/broadcast/OuterBroadcastSender.java:10-54`: AIR_CONTROL_KEY, volume, mídia (play info/model/time/source). Sem viagem.
- `grep -E "putExtra\([^)]*(Trip|Oil|Mile|Fuel|Range|Speed)"` = 0 ocorrências em todo o código.
- `Settings.System.put*` fora de `carcase/`: `sdk/data/define/CanSettingTableKey.java:200-220` (chaves de configuração, p.ex. `can_ac_temp_offset`, `car_config_*`) e `service/impl/dev/feiyin/DeviceManager.java:620-682`. Nenhuma chave de viagem. (C para as chaves declaradas; a tabela de chaves é só de configuração.)
- `HeadUnitActivity.java:969-978,1169,1839-1840` (sendBroadcast): propriedades de câmera (`KernelConstant.EXTRA_PROP_*`), diálogo Bluetooth e fonte; nenhum de viagem. `service/util/ShareUtil.java` só usa SharedPreferences privado (`data_db`/`KEY_ENABLE_DB`: AC, AMP, lamp, warning JSON; linhas 84-251), ilegível por app de terceiro (dados privados do uid system) e sem TripInfo. Nenhum arquivo de viagem é escrito (`openFileOutput` = 0 em TripFragment/HeadUnitActivity/ShareUtil). (C)
- ContentProvider: único `<provider>` é `com.nwd.alog.sdk.LogInitProvider`, `exported=false` (`M:297`).

## 4. Temperatura do líquido de arrefecimento

- **Parser `peugeot_3008/raise` não trata temperatura do motor** (C): `peugeot_3008/raise/CanProtocalUtil.java:80-124` despacha os tipos 0x02 (tecla SWC), 0x08 (radar), 0x21 (A/C), 0x27 (idioma), 0x29 (ângulo), 0x38 (portas), 0x33/34/35 (viagem), 0x36 (temp. externa → `mCarInfo.mstrOuttemp`, `:758-771`). Não há campo de temperatura de água/arrefecimento aí, nem em `TripInfo` preenchido por `responseTripInfo` (`:815-871`, só mInstantOilConsumption, mCanDriverMileage, mDistanceMileage, mTripA/B_AverageOilConsumption/AverageSpeed/DriverMileage).
- **Há tratamento no parser genérico da Raise** (`service/protocal/raise/RaiseCommonCanProtocalUtil.java`): `receiveData` (`:431-443`) trata tipo 125 (0x7D) → `responseBasicInfo`; subtipo 9 (`:322-328`) preenche `mWaterTemp` (byte1), `mstrOuttemp` (byte2) e `mCoolantTemp` (byte3), cada um como `raw - 40` (helper `service/impl/carcase/byd/raise/CanProtocalUtil$$ExternalSyntheticOutline0.java:7-8`: `byteArrToInt(...) - i4`). (C)
- Verificação do caminho Parcelable: `mWaterTemp` e `mCoolantTemp` são gravados/lidos no parcel (`sdk/data/CarInfo.java:369,431,567,629`) e **não** são inicializados no construtor (`CarInfo.java:179-218...`; grep `mWaterTemp|mCoolantTemp` só acha declaração em 60/152 e parcel), ou seja o default seria 0,0 e não -40; não há literal `-40`/`-1024` em CarInfo. Além disso a própria NWD trata "-40" como valor inválido de temperatura (`AbsSender.java:281`, `str.contains("-40")`). (C)
- Logo, o **-40 observado = raw 0 - 40** nesse subtipo (P, forte): a caixa enviou 0 para água/arrefecimento. O painel mostra 90 °C por outra via (provavelmente não passa pelo quadro 0x7D/9 da caixa Raise). Origem real do dado do painel: N.
- O mesmo parser genérico (subtipos) explica os campos que o app 308 OS já vê no CarInfo (C pelo código; P que é a origem em campo): 3 → `mInstantanSpeed`/`mEquallySpeed` (`:267-273`); 4 → `mDrivingMile` (3 bytes), `mCanDriverMileage` (raw/10), `mTRIPAMile`, `mTRIPBMile` (raw/10) (`:274-281`); 7 → `mInstantanOil`/`mAverageOil` (raw/10, `:305-311`); 10 → `mEngineSpeed`; 11 → tensão da bateria. Isso explica `mTRIPAMile=8.0` e `mAverageOil` ausente: são do quadro genérico 0x7D/4 e /7, **distintos** dos quadros Peugeot 0x33/0x34/0x35 que alimentam o Trip A de 498 km. (P)

## Por que 51/52/53 não aparecem no CarInfo (P)

`peugeot_3008/raise/CanManager.java:328-337`: ao abrir a aba (queryInfo(5), disparado por `TripFragment.java:4754` → `peugeot/CanSettingController.java:134-187` (`queryInfo(3)` → `b=5`, linhas 143-146)) a NWD **envia** à caixa `requestHostSetting(...,51/52/53)` (`CanProtocalUtil.java:560-567`: `generateNullProtocal(4,(byte)-113)`, byte de dado = 51/52/53, via UART) e só depois recebe os quadros 0x33-0x35. O código mostra o pedido mas não prova se a caixa também empurra esses quadros espontaneamente (N). Mesmo se chegassem, só alimentam `mTripInfo` → UI (seção 1).

## Resumo de classificação

| Afirmação | Classe |
|---|---|
| TripInfo só vai a callbacks in-process da UI | C |
| Nenhum método/pack/broadcast/Settings/Provider carrega viagem | C |
| `addCallBack4Outerface` nunca recebe dados | C |
| TripInfo não é Parcelable | C |
| Parser peugeot_3008/raise não trata temp. do motor; parser genérico Raise 0x7D/9 trata (`raw-40`) | C |
| -40 no CarInfo = raw 0 enviado pela caixa (default do construtor é 0, não -40; NWD trata "-40" como inválido) | P (forte) |
| Quadros 51/52/53 só chegam após pedido do host | P |
| Outro APK NWD (launcher/painel/kernel) com outro caminho para viagem | N (não analisado aqui) |

## Opções para o arquiteto (nenhuma implementada)

1. Aceitar a limitação: usar do CarInfo apenas o que é confiável (velocidade, hodômetro, temp. externa) e mostrar viagem/consumo médio como "indisponível". (sem risco)
2. Abrir ADR para avaliar emitir o pedido 51/52/53 pelo `doCheckSumAndWriteData2Uart4CanBox` + decodificar os quadros 0x33-0x35 do lado do app — exige que o app receba os quadros brutos, o que o serviço **não** expõe (seção 2); portanto inviável apenas pelo AIDL conhecido, mesmo com ADR. (P)
3. Analisar outros APKs NWD da sessão (launcher/painel) para verificar se publicam viagem por outro canal. (N)

## Outros APKs NWD (2026-11-30)

Escopo: análise estática local (sem ADB/central) dos demais APKs já extraídos em `diagnostics/nwd_re/session_20261127_121524_full/jadx/` (abrev. `J/`): com.nwd.kernel, com.nwd.mycar, com.android.launcher, com.nwd.can.help, com.nwd.carstore.service, com.nwd.carad.service, com.nwd.whole.machine, com.nwd.setting.service, com.android.car.setting, com.nwd.factory.setting, com.nwd.audioset, com.nwd.backcar. Manifests: o jadx só gravou `AndroidManifest.xml` de 7 APKs; para os demais usei `diagnostics/nwd_re/session_20261127_121524_full/raw/<pacote>.json` (campo `inspect.manifest.components`, gerado pelo toolkit a partir do APK). Classificação: **C** confirmado (código mostra), **P** provável, **N** não verificado. Nenhum comando/protocolo foi proposto; qualquer escrita ao MCU/caixa CAN exige ADR (ADR-004).

### Conclusão

**Nenhum dos outros APKs NWD analisados recebe, exibe ou republica TripInfo (autonomia, consumo instantâneo/médio, distância, velocidade média Trip A/B) nem temperatura do motor por canal somente-leitura utilizável.** (C para o escopo grepado; limites na seção 6.) O TripInfo continua só in-process em com.nwd.can.setting (seções anteriores). O único canal cross-process novo, o IPC do com.nwd.kernel com o MCU, **não transporta os quadros da caixa CAN Raise** neste firmware (ela é lida diretamente em `/dev/ttyS4` por com.nwd.can.setting) e o kernel só interpreta, do módulo CAN do MCU, a versão do firmware da caixa.

### 1. com.nwd.kernel (MCU): único canal cross-process novo, mas sem viagem

- **Serviço bindável sem permissão** (C): `raw/com.nwd.kernel.json` → `KernelService`, `exported=null` com intent-filter `com.nwd.kernel.service.KernelService` (`exported_effective=true`), `permission=null`, `sharedUserId=com.nwd.kernel.setting`. `onBind` devolve `mBinder` sem checar uid/permissão (`J/com.nwd.kernel/sources/com/nwd/kernel/service/KernelService.java:96-144,499-502`; `grep getCallingUid|checkCallingPermission` = 0).
- **AIDL** `com.nwd.kernel.aidl.IKernelFeature` (`aidl/IKernelFeature.java:11-21`): `registCallback`, `unRegistCallback`, `registEventCallback`, `unRegistEventCallback`, `transmissionEvent`, **`request(byte[])`**. `request` escreve bytes no MCU (`KernelService.java:107-110` → `ProtocalUtil.writeDataToMCU`): **caminho de ESCRITA, não usar sem ADR**. `IKernelCallback` (`aidl/IKernelCallback.java:11-15`): `getCanResponseType()` (lista de tipos de quadro desejados), `response(byte[])`, `responseSourceState`.
- **O que o callback recebe** (C): todo quadro vindo da UART do MCU (`/dev/ttyS3` @57600: `firmware/extracted/S212101/system/config/app/UartConfig.ini:3-4`; chave lida em `KernelService.java:62-63,365-372,390`) passa por `distribution` (`KernelService.java:505-533`) e por `notifyCallback(type, aData)` (`:535-553`), que entrega o quadro bruto a cada callback cujo `getCanResponseType()` contenha o tipo. Ou seja, um app de terceiros poderia, em tese, assinar quadros brutos do MCU (leitura); não há filtro por uid.
- **Mas o MCU não carrega viagem aqui** (C no código): `MCUDeviceManager.receive` (`source/MCUDeviceManager.java:405-438`) só trata os tipos 0, 1, 2, 3, 4, 7, 13, 14, 17 e 122; o tipo 17 (módulo CAN) vai para `CanProtocalUtil.receive` (`:432-434`), que só reconhece `DATATYPE_CANBUS_CAN_VERSION = 2` e extrai a **string de versão do firmware da caixa CAN** (`source/protocal/CanProtocalUtil.java:10,17-24,26-38`; callback em `MCUDeviceManager.java:687-690` → `saveCANBUSVersion`). O tipo 32 é tratado como resultado de baud rate (`KernelService.java:525-530`). `grep -iE "trip|oil|fuel|mileage|coolant|remain"` em `com/nwd` e `com/android/utils/uart|gps` do kernel = 0 ocorrências. Se o MCU emitisse outros subtipos do tipo 17, só chegariam a um callback bruto, mas **nada no kernel indica que emita viagem** (N para o que o MCU realmente transmite na UART).
- **A caixa Raise não passa pelo MCU** (C código, P config): em com.nwd.can.setting a caixa CAN é aberta em UART própria. `UartTransfer.getCanUartCode` lê `key_can_uart` (`J/com.nwd.can.setting/sources/com/android/utils/uart/UartTransfer.java:107-128`); `.../com/nwd/can/service/DataHandler.java:441-454` cria `UartWorker(canUartCode, bitrate, ...)` e entrega via `distribution` (`:265-290`). `UartConfig.ini:70-71` (`key_can_uart=/dev/ttyS4`, `key_can_uart_bitrate=38400`) e `:62` (`key_tmps_uart=/dev/ttyS5`); `firmware/extracted/S212101/carconfig/app/UartConfig.ini` é idêntico (`cmp`); sha256 de `system/config/app/UartConfig.ini` = `08a8658c514dbeb58fa9e58e2619fd6b845fe95caf598553f324172fac9a48eb`. O ramo que redireciona o CAN para `/dev/ttyMSM0` só vale com `MCU_VERSION` V6.4/V6.5/V6.6 (`UartTransfer.java:109-113`); o MCU_VERSION real e o `getPlatform()` desta central não foram verificados aqui (N), nem o ponto de montagem do `UartConfig.ini` no aparelho (`NwdConfigUtils.getConfigPath()+"/app/UartConfig.ini"`, `J/com.nwd.kernel/.../utils/KernelConstant.java:178`; N, mas as duas cópias do firmware são idênticas).
- **Apenas o kernel abre a UART do MCU**: no catálogo (`raw/*.json`, `source_hits.serial_port`) todos os APKs trazem as classes de lib `UartCommunication`/`SerialPort`, mas o uso efetivo no kernel é `KernelService.java:390` (e `bc03`/`bt.music` para AT do Bluetooth; `whole.machine` `TestConstant`, teste de bancada). (C no catálogo)
- **Cliente do canal kernel em can.setting**: `service/KernalServiceController.java:28-47` e `UartTransfer.java:64-92` registram `getCanResponseType()={32}` (UART transparente via MCU); `DataHandler.java:545-555` só usa `UartTransfer.connect()` para o dispositivo de **pneus/TPMS** ("MCU device") quando `isUartTransferMcu`, não para a caixa CAN. (C)
- **Ler `/dev/ttyS4` diretamente por outro processo** não é canal viável nem inócuo: a porta é mantida aberta por com.nwd.can.setting (`DataHandler.java:445-452`) e uma segunda leitura competiria por bytes; permissões do nó não verificadas (N). Não proposto.
- Receivers de teste do kernel (`ACTION_EMU_RECEIVER_MCU_PROTOCAL`, `ACTION_EMU_SEND_DATA_TO_MCU`, `KernelService.java:151-165,313-319`) injetam/escrevem quadros: escrita, fora de escopo.
- **Barramento de eventos do kernel** (`registEventCallback`/`transmissionEvent`, `IEventCallback.notifyEvent(event, paramName, paramValue)`; `KernelService.java:123-143,595-608`; também bindável sem permissão e sem checagem de uid): os únicos produtores são `source/MCUDeviceManager.java:105,595,601` e as constantes de evento são só `EVENT_MCU_STATE` e `EVENT_BACKCAR_STATE` (`J/com.nwd.kernel/sources/com/nwd/kernel/utils/NwdServiceUtils.java:25-26`). Nenhum APK chama `transmissionEvent` (grep em todos os `jadx/*`, fora de `aidl/`: 0) e as cópias de `NwdServiceUtils` nos demais APKs (incl. can.setting `:31-54`) só consomem. Nenhum evento de viagem/consumo/CAN. (C)
- Broadcasts do kernel com tema CAN: apenas porta/radar (`J/com.nwd.kernel/.../utils/KernelConstant.java:22-23`: `ACTION_CAN_DOOR_STATE_CHANGE`, `ACTION_CAN_RADAR_STATE_CHANGE`). `SettingTableKey` do kernel usa `Settings.System` (`source/SettingTableKey.java:221-273`); `grep trip|oil|fuel|mile|range|consum|coolant|water|engine|speed|temp` no arquivo = 0.

### 2. Cliente do SDK CAN nos demais APKs (bind em ACTION_CAN_SERVICE): só 24 transações, sem viagem

- Cópia antiga do SDK embutida em com.android.car.setting, launcher, music.ui, phone, video.ui, auxin, bt.music, filemanager, radio (mesmo hash `920bc112`), can.help (`6f7c0104`) e mycar (`34712d4a`): `ICanRemote4OuterFeature` com **24 transações**; backcar 22; `outerfaces/ICanRemote4OuterFeature` legado com 8 (launcher, audioset, backcar, carad, factory.setting) e 8 no SDK do carstore. O serviço atual de can.setting tem **28** (`J/com.nwd.can.setting/.../sdk/outer/adil/ICanRemote4OuterFeature.java`, 811 linhas). `ICanRemoteModelCallback` cliente: 1 transação (`onDistributeCarInfo`); servidor: 2. Nenhuma versão declara método de viagem/consumo/autonomia. (C; contagem de `static final int TRANSACTION` por arquivo)
- **Quem de fato usa o SDK** fora de `com/nwd/can/*`: só o launcher (`J/com.android.launcher/sources/com/visualframe/volume/FloatBarCallbackManager.java:132-133` → `registerCanVolume`; `com/visualframe/canspeadwidget/CanSpeadWidget.java:392` → `registerCarInfo`). Nenhum outro APK referencia `CanAppRemoteManager|CanSysRemoteManager|CanRemoteManager` fora do próprio SDK (grep em todos os `jadx/*`: 0). (C)
- **O que o launcher lê de CarInfo** (C): `CanSpeadWidget.java:190-236` usa apenas `mInstantanSpeed` (`:194-196,233-234`), `mEngineSpeed` (`:210-211`), `mHandbrake` (`:218-219`), `mSafetyBelt` (`:222-223`). Grep de `mInstantanOil|mOilSurplus|mAverageOil|mCanDriverMileage|mSingleMileage|mTRIPAMile|mWaterTemp|mCoolantTemp` em todos os APKs, excluindo SDK/parsers/can.setting: nenhum consumidor de UI; as únicas ocorrências (`NwdProtocalParser.java:128-130` no launcher/carad/audioset) são o parser da biblioteca CAN legada embutida (abaixo).
- **Biblioteca legada embutida no launcher/carad/audioset/backcar/factory.setting** (pacotes `com/nwd/can/service`, `com/nwd/can/setting/service`, `com/nwd/can/outerfaces`): no launcher há `com/nwd/can/setting/service/CanService.java:81` (`onBind`) e `CanData4Outer`, mas **nenhum componente CAN consta no manifest do launcher** (`raw/com.android.launcher.json` `inspect.manifest.components`: 18 componentes, nenhum com `can`), logo não é iniciável/bindável por terceiros (C pelo manifest-inspect). `CanSpeadWidget.java:402` usa `CanData4Outer.registerCarInfo` in-process (P de que o resto seja código morto). A versão legada difunde `ACTION_CARINFO_APP_PORTRAIT` (`com.nwd.can.carinfo_portrait`, extra `CarInfo` parcelable) em `CanDefineSender.showCarInfo` (`J/com.nwd.backcar/.../com/nwd/can/service/CanDefineSender.java:30-36`), mas é o CarInfo básico (já conhecido) e a ação **não é emitida por com.nwd.can.setting** (`grep carinfo_portrait|action_can_info_warning` em can.setting = 0).

### 3. Demais APKs pedidos

| APK | Componentes externos relevantes | Dado de viagem/consumo/autonomia/temp. motor? |
|---|---|---|
| com.nwd.mycar | só Activities + FileProvider `exported=false` + `MessengerUtils$ServerService` de lib utilitária (`raw/com.nwd.mycar.json`) | Não. App de versões/atualização: `fragment/MyCarFragment.java:57-67,112-152` mostra versões (app, MCU, BT, CAN, modelo); `fragment/RemoteFragment.java:191-197` faz bind em serviço de terceiros ("WEIWEI"); `operation/MenuOperation.java:380` lê `Settings.System canapp_debug`. Não usa CarInfo (grep 0). |
| com.nwd.can.help | `HelpStartActiviy` exportada, receivers de boot/log | Não. Só inicia `com.nwd.can.setting.ui.MainActivity`/`CanFactoryActivity` (`activity/StartCanActivity.java:24`, `util/AppStartHelper.java:19`) e envia `ACTION_CLEAR_CAN_DATA` (`MainActivity.java:124`). |
| com.nwd.carstore.service | `CarStoreService` exportado (`ACTION_CARSTORE_SERVICE`), `DownTaskProvider` exportado | Não. AIDL `Frature4Remoter` = loja de apps (download/instalação, `service/outer/Frature4Remoter.java:42-98`). |
| com.nwd.carad.service | `CaradService` exportado (`ACTION_CARAD_SERVICE`) | Não. Anúncios (`manager/AdCarManager.java`); "CarInfo" ali é `showAdCarInfos...` (falso positivo). |
| com.nwd.whole.machine | `StartTestService`/`AssisTantService`; `sharedUserId=android.uid.system` | Não (teste de bancada: câmera/MCU; `camera/test/CameraTestManager.java:651,1060`). |
| com.nwd.setting.service | `SettingFeature` AIDL (39 métodos) | Nenhum método CAN/carro/viagem; só `canbus/CanUpdateManager.java:121` (receiver de atualização da caixa CAN). |
| com.android.car.setting | n/d | `visualframe/carsetting/LogicManagerNew.java:1103-1105` (`StartCarInfoApp`) só navega para telas de ajuste (`GotoCarSet`). |
| com.nwd.audioset / backcar / factory.setting | bibliotecas CAN legadas, sem uso de oil/trip | Não. |

### 4. Algum outro app exibe autonomia/consumo? (C no escopo grepado)

Não. Grep por identificadores `OilConsum|InstantOil|AverageOil|OilSurplus|FuelConsum|FuelLevel|RemainingRange|DrivingRange|CruisingRange|TripInfo|TripA|TripB|AverageSpeed|CoolantTemp|WaterTemp|EngineTemp|OilTemp` em kernel, mycar, launcher, can.help, carstore, carad, whole.machine, setting.service, factory.setting, car.setting, audioset, backcar e voice.analyze (excluindo SDK CAN, parsers legados e libs de terceiros): 0 ocorrências reais (5 falsos positivos `mStripBitmap` em audioset). Grep de literais (`oil|fuel|trip|mileage|odometer|range|consum|coolant|油耗|续航|里程|水温`) só acha ruído (`HttpNet` "RANGE", `ID3v1Genres`, zip4j, `RangeMinMax` de skins). `system_properties` e `settings_keys` do catálogo (`raw/*.json`, 27 APKs fora de can.setting) com padrão oil/fuel/trip/mile/consum/coolant/water/engine/carinfo: 0 hits. O único lugar que exibe autonomia/consumo/Trip é a UI de com.nwd.can.setting (`TripFragment`), de onde nenhum outro app lê.

### 5. Broadcast / Settings / Provider / arquivo nos outros APKs (C no escopo grepado)

- Broadcast de saída com tema CAN: só `J/com.nwd.mycar/.../fragment/SettingFragment.java:88,165` (`ACTION_KILL_CAN_SERVICE`, `ACTION_CAN_FLOAT_MENU_BUTTON_SHOW`), `can.help/.../MainActivity.java:105,124` e kernel (porta/radar). Nenhum carrega viagem.
- `Settings.System`/`Global`: só `SettingTableKey`/`CanSettingTableKey` (configuração; ver seção 3 do relatório anterior). A cópia de `CanSettingTableKey` em mycar (154 linhas) só tem chaves de configuração (unidades, offsets, velocidade OBD/GPS).
- ContentProvider: `LauncherProvider` (exportado, workspace `com.android.launcher2.settings`), `DownTaskProvider` (carstore), FileProviders; `ApplicationContentProvider` do kernel (lista de apps, `source/provider/ApplicationContentProvider.java:26-135`, sem componente declarado no manifest-inspect). Nenhum com dados de veículo (C para o código; conteúdo do banco do launcher não inspecionado, N).
- Arquivos/sockets: nenhum arquivo de viagem nem socket relevante achado; a UART do MCU é o único canal serial (seção 1).

### 6. Limites e pontos não verificados (N)

- Estático apenas: não confirmei em campo que o MCU não emite quadros tipo 17 com viagem, nem o MCU_VERSION/`getPlatform()` da central, nem as permissões de `/dev/ttyS4`.
- `com.nwd.voice.analyze` (txznet, ofuscado), `com.nwd.radio.service`, `com.nwd.dvr.front`, `com.bt.bc03`, `com.nwd.guidebookskin` só foram grepados (sem identificadores relevantes; sem uso do SDK CAN); código ofuscado pode escapar do grep.
- Componentes dos APKs sem manifest no jadx vêm de `raw/<pacote>.json` (extração do toolkit), não do XML.
- A hipótese "a caixa empurra 0x33-0x35 espontaneamente" segue N (seção anterior); mesmo que empurre, só chega ao can.setting via `ttyS4`.

### 7. Resumo de classificação

| Afirmação | Classe |
|---|---|
| Nenhum outro APK NWD analisado exibe autonomia/consumo/Trip A/B/temp. motor | C (grep, escopo acima) |
| Nenhum outro APK republica viagem por broadcast/Settings/Provider/arquivo | C (grep + catálogo `source_hits`) |
| SDK cliente nos outros APKs tem 24 transações, sem viagem | C |
| `KernelService`/`IKernelFeature` é bindável sem permissão e entrega quadros brutos do MCU por tipo | C |
| `IKernelFeature.request(byte[])` e receivers EMU do kernel escrevem no MCU | C (não usar; ADR) |
| Kernel só decodifica tipo 17 / datatype 2 (versão do firmware da caixa CAN) | C |
| Barramento de eventos do kernel só transporta `event_mcu_state`/`event_backcar_state`; ninguém chama `transmissionEvent` | C |
| Caixa CAN Raise lida por UART própria `/dev/ttyS4`@38400, não pelo MCU/kernel | C (código) / P (config em campo) |
| MCU emite viagem em algum quadro que o kernel apenas repassa | N |
| Biblioteca legada no launcher (CanService/CanData4Outer) não acessível externamente | C (manifest) / P (código morto) |

### 8. Impacto nas opções do arquiteto (nada implementado)

A opção 3 do relatório anterior está concluída com resultado negativo: não há canal somente-leitura adicional. A opção 1 (aceitar a limitação; mostrar viagem/consumo médio como "indisponível") permanece a única sem risco. Um assinante de `IKernelFeature` para quadros do MCU seria somente-leitura em tese, mas **não entrega o que se procura** (Raise fora do MCU) e o mesmo binder expõe `request(byte[])` de escrita; qualquer uso exigiria ADR e validação em campo (fora da fase offline).
