# NWD TripInfo / viagem / temperatura do motor — análise estática (offline)

Escopo: `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting` (jadx). Análise somente local, sem ADB.
Caminhos abaixo relativos a `.../jadx/com.nwd.can.setting/sources/com/nwd/can/` (abrev. `S/`), exceto o manifest (`.../jadx/com.nwd.can.setting/resources/AndroidManifest.xml`, abrev. `M`).
Classificação: **C** = confirmado (código mostra), **P** = provável, **N** = não verificado.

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
