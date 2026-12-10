# NWD_REVERSE_ENGINEERING — serviços e apps NWD (análise estática local + coleta)

Atualizado: 2026-11-27 · fase offline · análise **local**: nada foi enviado à central nem a serviços externos.
Resumo compartilhável (só localizadores/nomes/ações): `docs/research/nwd_catalog_summary.json`.

## 0. Convenções

**Classes de evidência** (usadas em todas as afirmações):
- **OBS** — observado na coleta (`diagnostics/session_20261127_121524_full`: logcat, `fd_*.txt`, `getprop`, listagens).
- **EST** — encontrado estaticamente (manifest, ELF, código jadx). Não prova que o caminho executa na central.
- **INF** — inferido (junção de OBS/EST; a lógica está escrita, mas não é fato de arquivo).
- **PEND** — pendente de validação física (precisa de carro/CAN/MCU reais ou de arquivo não coletado).

**Localizadores.**
- `J/<pacote>/sources/<arq>:<linha>` = `diagnostics/nwd_re/session_20261127_121524_full/jadx/<pacote>/sources/<arq>:<linha>` (ignorado pelo Git).
- `L:<n>` = linha n de `diagnostics/session_20261127_121524_full/nwd/logcat.txt`; `FD:` = `.../nwd/fd_<pacote>_<pid>.txt`; `GP:` = `.../hardware/getprop.txt`; `V:` = `.../vendor/ls_*.txt`.
- Scripts de apoio (ignorados pelo Git): `diagnostics/nwd_re/deep/` (`frames.py`, `bcast_all.py`, `signals.py`, `make_summary.py`).

**Limites desta análise.** Nada aqui autoriza escrita em UART/Binder/broadcast de controle: ver §9 (superfícies de escrita) e a decisão pendente ao arquiteto (§11). Os logs da coleta têm redação parcial (`F<IMEI>`; ver §10).

## 1. Principais achados

1. **Enlace MCU↔Android (OBS+EST).** `com.nwd.kernel` (processo `com.nwd.kernel.setting`, pid 7268) mantém `/dev/ttyS3` aberto (`FD:fd_com.nwd.kernel.setting_7268.txt:31`) via `com.nwd.SerialPort` (JNI) e `UartWorker`; caminho/baud vêm de `/nwdappconfig/app/UartConfig.ini` (não coletado) com padrão `/dev/ttyS3` e 57600 (`J/com.nwd.kernel/.../KernelService.java:356-395`).
2. **Quadro serial do MCU converge** (EST+OBS): `F0 | L | tipo | subtipo | [byte4] | dados… | soma`, com `total = L+3` e soma módulo 256 dos bytes `[1..n-2]`. 3.178 quadros legíveis do logcat passam na checagem, 0 falhas (§3.3). Só a forma curta (L ≤ 250) converge; a forma longa **não converge** (§3.3).
3. **Sinais de carro não vêm pela UART do MCU nesta amostra (OBS):** nenhum quadro tipo 17 (CAN) nem tipo 3 legível; **ré** e **iluminação (ill_det_switch)** chegam por *uevent* de `switch` no framework (`system_server`, classes `com.nwd.app.NwdUEventObserver`/`NwdKeyManager`, **não coletadas**), que emitem o broadcast `com.android.action.ACTION_BACKCAR_STATE_CHANGE` (§5).
4. **CAN box em `/dev/ttyS4` (OBS)** aberto por `com.nwd.can.setting` (que **é** `/nwdappconfig/app/.app/CanAllInOne.apk`, coletado: `nwd_catalog.json` → `session_check.remote_path`). Há dezenas de famílias de protocolo de caixa CAN (cabeçalhos `0x2E`, `0xFD/0xFC`, `0xAA55`, `0x55A0`…) e *carcases* por marca/fornecedor; a configurada nesta central **não está identificada** (§4). Quadro TX observado (300×, período ≈5 s): `FD 06 A7 05 00 00 B2`, compatível com o formato `FD` (soma) de `RaiseCanProtocalFD`/`LuzhenCanProtocalFD`, mas não prova fornecedor (§4.3).
5. **Interfaces passivas utilizáveis** (leitura): broadcasts sem permissão (§8), `Settings.System` `mcu_*` (§8.2) e dois Binder exportados sem permissão (`KernelService`, `CanService`) com callbacks de leitura; **ambos expõem também escrita** (§9) — proibido sem ADR.
6. **HUR (`gb.xxy.hr`) é encerrado** por `ProcessManager` do kernel via `NwdManager.forceStopPackage` (framework) em varreduras de energia/sleep, **poupando** só quem consta em `/nwdappconfig/app/OneClearConfig.xml` (lista de proteção; coletada em `session_20261127_175531`; o HUR não consta); 3 ocorrências em 11-27 + 1 em 11-29 (§6.5; `docs/architecture/ANDROID_AUTO.md` §8.1).
7. **Projeção:** nenhuma lógica AOA/`UsbAccessory` nos APKs NWD; só gatilhos para `net.easyconn`, `com.zjinnova.zlink` e `com.huawei.hicar`, **não instalados** nesta central (`sys.nwd.support.hicar=false`, `zj.phonelink.type=none`) (§6.6).
8. **`libarm.so`** de `music.ui`/`video.ui` é um 7z (LZMA+BCJ) com bibliotecas de runtime de player (`libvplayer.so`, `libffmpeg.so`, `libOMX.*`, `libvvo.*`, …) — conjunto típico do **Vitamio** (INF por nomes) (§7).

## 2. Inventário de fontes (28 APKs)

Todos os pacotes vêm de `diagnostics/session_20261127_121524_full/apks` e batem com o tamanho/hash do manifesto da sessão. `completo` = jadx rc=0; `parcial` = jadx rc=3 (erros de decompilação por método; 78 no total) e/ou odex não coletado.

| Pacote | Versão | uid/processo | Caminho na central | Estado | Obs |
|---|---|---|---|---|---|
| com.android.car.setting | 1.0.1.3 | com.android.settings / com.android.car.setting | `/system/app/com.android.car.setting/com.android.car.setting.apk` | parcial |  4 erros jadx |
| com.android.launcher | 1.1.1.5 | - / com.android.launcher | `/system/app/com.launcher/com.launcher.apk` | parcial |  2 erros jadx |
| com.android.settings | 7.1.1 | android.uid.system / com.android.settings | `/system/priv-app/Settings/Settings.apk` | parcial |  odex não coletado |
| com.bt.bc03 | 2.0.7 | - / com.bt.bc03 | `/system/app/BC03BTService_AT+_HdLink_VP2.0.7/BC03BTService_AT+_HdLink_VP2.0.7.apk` | completo | debuggable  |
| com.nwd.android.music.ui | 1.0.0.0 | - / com.nwd.android.music.ui | `/system/app/com.nwd.android.music.ui/com.nwd.android.music.ui.apk` | parcial |  2 erros jadx |
| com.nwd.android.phone | 1.1.0.4 | - / com.nwd.android.phone | `/system/priv-app/com.nwd.android.phone.apk` | parcial |  2 erros jadx |
| com.nwd.android.video.ui | 1.0.0.1 | - / com.nwd.android.video.ui | `/system/app/com.nwd.android.video.ui/com.nwd.android.video.ui.apk` | parcial |  4 erros jadx |
| com.nwd.audioset | 20230131.1.1.3.4 | - / com.nwd.audioset | `/system/app/DspAdjust1_VP1.3.4/DspAdjust1_VP1.3.4.apk` | parcial |  2 erros jadx |
| com.nwd.auxin | 1.0.0.21 | android.uid.systemui / com.nwd.auxin | `/system/app/com.nwd.auxin/com.nwd.auxin.apk` | parcial |  2 erros jadx |
| com.nwd.auxin.rear | 1.0 | - / com.nwd.auxin.rear | `/system/app/com.nwd.auxin.rear/com.nwd.auxin.rear.apk` | completo | debuggable  |
| com.nwd.backcar | 1.6.9 | android.uid.system / com.nwd.backcar | `/system/app/A20CarkitBackcarService_VP1.6.9/A20CarkitBackcarService_VP1.6.9.apk` | completo | debuggable  |
| com.nwd.bt.music | 1.1.0.2 | - / com.nwd.bt.music | `/system/app/com.nwd.bt.music/com.nwd.bt.music.apk` | parcial |  2 erros jadx |
| com.nwd.can.help | H.22.10.20 | android.uid.system / com.nwd.can.help | `/system/app/CanHelp/CanHelp.apk` | parcial | debuggable 6 erros jadx |
| com.nwd.can.setting | v.26.01.27A_3.0[2600] | android.uid.system / com.nwd.can.setting | `/nwdappconfig/app/.app/CanAllInOne.apk` | parcial |  28 erros jadx |
| com.nwd.carad.service | v20.10.14 | - / com.nwd.carad.service | `/system/app/CaradService/CaradService.apk` | parcial | debuggable 4 erros jadx |
| com.nwd.carstore.service | v22.04.16 | - / com.nwd.carstore.service | `/system/app/CarStoreService/CarStoreService.apk` | parcial | debuggable 2 erros jadx |
| com.nwd.dvr.front | 1.0.2 | - / com.nwd.dvr.front | `/system/app/FrontView/FrontView.apk` | completo | debuggable  |
| com.nwd.factory.setting | 2.9.6 | - / com.nwd.factory.setting | `/system/app/New_Factory_Setting_VP2.9.6/New_Factory_Setting_VP2.9.6.apk` | completo | debuggable  |
| com.nwd.filemanager | v.22.05.18 | - / com.nwd.filemanager | `/system/app/FileManager/FileManager.apk` | parcial | debuggable 2 erros jadx |
| com.nwd.guidebookskin | 1.1.0.2 | - / com.nwd.guidebookskin | `/system/app/com.nwd.guidebookskin/com.nwd.guidebookskin.apk` | parcial |  2 erros jadx |
| com.nwd.kernel | 1.8.4 | com.nwd.kernel.setting / com.nwd.kernel.setting | `/system/app/8925_Carkit_KernelService_VP1.8.4/8925_Carkit_KernelService_VP1.8.4.apk` | completo | debuggable  |
| com.nwd.media.scanner | 1.0.7 | - / com.nwd.voice.analyze.scanner | `/system/app/CarkitMediaScanner/CarkitMediaScanner.apk` | completo | debuggable  |
| com.nwd.mycar | V.23.02.02 | - / com.nwd.mycar | `/system/app/MyCar.apk` | parcial | debuggable 6 erros jadx |
| com.nwd.radio | 1.1.0.3 | - / com.nwd.radio | `/system/app/com.nwd.radio/com.nwd.radio.apk` | parcial |  2 erros jadx |
| com.nwd.radio.service | 2.0.1 | - / com.nwd.radio.service | `/system/app/8925_Carkit_RadioService_VP2.0.1/8925_Carkit_RadioService_VP2.0.1.apk` | completo | debuggable  |
| com.nwd.setting.service | 3.3.8 | com.nwd.kernel.setting / com.nwd.kernel.setting | `/system/app/8925_Carkit_SettingService_VP3.3.8/8925_Carkit_SettingService_VP3.3.8.apk` | completo | debuggable  |
| com.nwd.voice.analyze | 1.2.5 | - / com.nwd.voice.analyze | `/system/app/CarkitVoiceAnalyze2.0ForOverser/CarkitVoiceAnalyze2.0ForOverser.apk` | parcial | debuggable 2 erros jadx |
| com.nwd.whole.machine | @0x7f07000b | android.uid.system / com.nwd.whole.machine | `/system/app/NWD_Whole_Machine_Test.apk` | parcial | debuggable 4 erros jadx |

Notas: (a) `com.nwd.kernel` e `com.nwd.setting.service` compartilham `sharedUserId=com.nwd.kernel.setting` e rodam no **mesmo processo** (pid 7268, uid u0_a17) — `J/com.nwd.kernel` manifest, OBS em `nwd_observe.json` e `FD:`. (b) Classes de biblioteca NWD (`KernelConstant`, `DeviceState`, `UartCommunication`, `CanDefineSender`…) são **copiadas** em vários APKs: só um ponto de **envio** real (`sendBroadcast`) faz do APK o emissor. (c) Nenhum `<permission>` NWD protege componentes: 7 permissões declaradas no total (launcher e `bc03`), 341 de 442 componentes exportados, 317 sem permissão (catálogo).

## 3. Cadeia MCU: `com.nwd.kernel` → JNI → `/dev/ttyS3`

### 3.1 Cadeia (confirmada em código; abertura da UART OBS)
1. `KernelService.onCreate` → `loadUartConfig()` → `new UartWorker(path, bitrate, 0, KernelProtocal)` (`J/com.nwd.kernel/.../service/KernelService.java:356-395`, `:390`). [EST]
2. `UartWorker(String,int,int,IUartProtocal)` → `UartCommunication.getInstance` → `new SerialPort(File,baud,flags)` (`.../android/utils/uart/UartWorker.java:108-111`; `UartCommunication.java:51-58`). [EST]
3. `com.nwd.SerialPort`: `System.loadLibrary("serial_port_nwd")` (`.../com/nwd/SerialPort.java:23`), `private static native FileDescriptor open(String,int,int)` (`:36`), `native void close()` (`:38`). [EST]
4. Bibliotecas: o APK do kernel contém `lib/armeabi/libserial_port.so` (5.172 B, sha256 `4bad84f2193ae60d0411a5e94380f129dbf191cfde414b69269c413be1f90865`, soname `serial_port.so`, exporta `Java_com_nwd_SerialPort_open/close`, 13 símbolos exportados no total; ELF 32-bit ARM) e o APK `can.setting` contém `lib/armeabi/libserial_port_nwd.so` (5.204 B, 5 símbolos exportados, sha256 `3976fa564a26863be0241b28a372a0ade6c7fb8e823aed8d4ff571f21c5b169b`). Strings do ELF indicam `open()` + `tcgetattr/tcsetattr` + "Invalid baudrate" (sem desassemblar). [EST, fato do arquivo]
5. **Lacuna:** o kernel chama `loadLibrary("serial_port_nwd")` mas seu APK só tem `libserial_port.so`; a central tem `/system/lib/libserial_port_nwd.so` e `libserial_port.so` de **37.888 B** cada (`V:ls_system_lib.txt`), diferentes das do APK; **qual .so é carregado e como mapeia baud/flags não está verificado** (binários de `/system/lib` não coletados). [PEND]
6. Nó aberto: `/dev/ttyS3` por pid 7268 (u0_a17) [OBS: `FD:fd_com.nwd.kernel.setting_7268.txt:31`]; `ro.nwd.config.path=/nwdappconfig` [OBS: `GP:225`]. Chave de config `key_kernel_uart` / `key_kernel_uart_bitrate` (`KernelService.java:62-63`); padrão `/dev/ttyS3` somente se `UartConfig.ini` vazio/ausente (`:365-369`) e 57600 (`:370`). O baud efetivo **não foi observado**. [EST; baud PEND]

### 3.2 Threads e buffers [EST]
`UartWorker`: leitura 4096 B por vez (`UartWorker.java:20`) → anel `CircleBuff(10240)` (`:10,96`) → thread de análise com `checkCompleteProtocal` byte a byte (`:39-77`) → fila (10) → thread de distribuição (`:78-95`). Escrita: `ArrayBlockingQueue(10)` com thread própria (`UartCommunication.java:22,25-47,59-60`). `testData`/`testReadData` (`UartCommunication.java:49,91-108`) é vetor de **teste simulado**, sem chamadores no kernel (grep) — não é tráfego real.

### 3.3 Estrutura do quadro — **encontrado estaticamente, pendente de validação física**
Fonte: `J/com.nwd.kernel/.../utils/KernelProtocal.java:51-87,109-115,158-181`.

| Offset | Campo | Evidência |
|---|---|---|
| 0 | `0xF0` (cabeçalho) | `:14,53` |
| 1 | `L` (1 byte) | `:109-111`; aceito `L≠0 ∧ L≤250`, `total = L+3` (`:58,67`) |
| 2 | tipo | `:89-91` |
| 3 | subtipo ("dataType") | `:97-99` |
| 4 | **sem significado atribuído no código** (observado 0x00 em TX e 0x00/0x01 em RX) | `:105-107` (payload começa em 5) |
| 5…n-2 | dados, `L-3` bytes | `:105-115` |
| n-1 | soma: `Σ bytes[1..n-2] mod 256` | `:175-181` |

- Mínimo de 6 bytes antes de validar (`:56`); `L==0` ou `L>250` contam erro e, após 5 erros, chamam `notifyProtocalError` (`:58-66`). Strings têm byte de codificação (GBK/UTF-16LE/UTF-16BE/UTF-8) (`:135-156`).
- **Forma longa não converge:** `generateNullProtocal` para `L>250` grava `data[1]=0` e comprimento em `[2..3]` (`:158-165`), mas `setProtocalType/DataType` sobrescrevem `[2..3]` (`:93-103`) e o verificador rejeita `L==0` (`:58`). Não usar como referência.
- **Validação OBS** (`diagnostics/nwd_re/deep/frames.py`, linhas `nwdapp_KernelService`/`nwdapp_UartCommunication` em hex iniciadas por `F0`): 3.178 quadros legíveis, **0 inconsistentes** (comprimento e soma). Separação por TID: 2.995 RX vindos da thread de distribuição UART (TID≠PID), 34 RX **injetados** via broadcast `EMU_RECEIVER_MCU_PROTOCAL` (TID=PID; não são tráfego do MCU), 149 TX legíveis. Não legíveis: 1.509 linhas TX e 46 RX com `F<IMEI>` (redação da coleta; ver §10). O tipo 3/subtipo 2 (rádio) **não é logado de propósito** (`KernelService.java:508`), então sua ausência no log não prova nada.
- Evidência independente: o código estático (`KernelProtocal`) e os 3.178 quadros reais do logcat com 0 falhas de comprimento+soma (as cópias da mesma classe em `setting.service`/`audioset`/`launcher`/`can.setting` **não** contam como evidência independente) → alta confiança no formato; **PEND**: significado do byte 4, baud, e comportamento com carro ligado.

### 3.4 Tipos/subtipos
Constantes de tipo: `KernelProtocal.java:16-43` (0 público, 1 ação, 2 init, 3 FM, 4 DVD, 7 AUX, 8 câmera, 11 background, 12 TPMS, 13 áudio, 14 setting, 15 radar, 17 CANBUS, 18 BT, 20 MHL, 21 DVR, 22 MP5, 23 atualização de driver de display, 24 atualização de config MCU, 32 passthrough, 111 atualização ARM, 122 atualização MCU, 123 factory). [EST]

Despacho de RX: `KernelService.distribution` (`:505-533`) → `MCUDeviceManager.receive` para tipos 0,1,2,3,4,7,13,14,17,122 (`MCUDeviceManager.java:405-439`); tipo 32 → broadcast `com.nwd.ACTION_MCU_UART_BAUD_RATE_RESULT` (`:525-530`); depois **todos** os quadros vão a `notifyCallback` (`:535-593`) para callbacks Binder cujos `getCanResponseType()` contenham o tipo. [EST]

Subtipos decodificados no kernel (RX):
- Tipo 0 (público) `PublicProtocalUtil.java:70-122`: 0 estado/boot do MCU (estado, fonte padrão) `:179-185`; 1 versão MCU; 3 status de dispositivos `:173-177`; **4 freio de mão** `:193-198`; **5 ré** `:187-191`; **6 luz** `:200-204`; 7 sinal de vídeo `:206-209`; 12 controlador atual; 15 ACK `:154-160`; 16 hora MCU; 20 versão DVD; 22 sleep do SO `:147-152`; **25 detecção de tensão** `:124-128`; 29 modo de software; 32 auto-wake; 36 versão IAP. [EST]
- Tipo 1 (ação) `ActionProtocalUtil.java:45-70`: 1 tecla `[tipoTecla, longa, valor]` `:86-96`; 2 mudo; 3 troca de fonte; 5 luz de fundo; 6 pedido de voltar ao Android; 7 pop de fonte; 19 rotação do dispositivo. TX: 0 toque (x,y) `:139-147`, 1 tecla `:72-78`. [EST]
- Tipo 17 (CAN): o kernel só decodifica o subtipo 2 (versão do CAN) `CanProtocalUtil.java:17-39`; **o resto do tráfego CAN só chega a assinantes Binder.** [EST]

**OBS (RX da UART, 2.995 quadros):** tipo 0 / subtipos 1 (12, string de versão do MCU), 15 (1.511 ACKs), 22 (4), 29 (43), **255 (1.421; sem `case` em `PublicProtocalUtil.receive` — função não verificada; payload de 8 bytes com campo que incrementa)**; tipo 1 / subtipo 16 (4; sem `case` em `ActionProtocalUtil`). **Não observados em RX:** tipos 17 (CAN), 3, 4, 7, 13, 14 e os subtipos 3/4/5/6/25 do tipo 0 (os subtipos 0/5/6 podem estar entre os 46 quadros redigidos — ver §10).
**OBS (TX, 149):** 0/15, 0/22, 0/33, 1/2, 1/4 (33×), 13/1, 13/241, 13/242 (tabelas DSP do `audioset`), 14/22, 18/1, 18/2, 18/3 (BT), 122/1 (4×; corresponde a `requestSendMCUUpdateFeature(feature,keyEvent)` do namespace de **atualização de MCU**, `J/com.nwd.setting.service/.../protocal/McuUpgradeProtocalUtil.java:84-90`; semântica não verificada). [OBS; semântica PEND]
Interpretação: nesta amostra a central estava em bancada (sem tráfego CAN/ré/freio vindo do MCU). [INF]

## 4. CAN box: `com.nwd.can.setting` → `/dev/ttyS4`

### 4.1 Cadeia
`CanService` (exportado, sem permissão; `ACTION_CAN_SERVICE`) → `DataHandler` cria `new UartWorker(canUartCode, bitrate, 0, mCanProtocal)` (`J/com.nwd.can.setting/.../can/service/DataHandler.java:363-370,393,445,483,583`), onde `canUartCode = UartTransfer.getCanUartCode()` lê `key_can_uart` de `UartConfig.ini` (`UartTransfer.java:107-144`; `CanConstant.java:26`) e o bitrate é `mCanProtocal.getProtocalUartBitrate()` (campo `mUartBitrate` da família escolhida, `AbsCanProtocal.java:14`, `LuzhenCanProtocalFD.java:75-77`; valor efetivo **não determinado**). `ttyS4` aberto por pid 7771 (u0=system) [OBS: `FD:fd_com.nwd.can.setting_7771.txt:38`]. Segundo UART opcional para TPMS (`key_tmps_uart`, "ttys5", `DataHandler.java:545-560`). [EST+OBS]
- **Passthrough via MCU** (tipo 32): quando a versão do MCU começa com `V6.4/V6.5/V6.6` (ou lista `uart_transfer_mcu`), os dados da caixa CAN são tunelados pelo MCU em vez de uma tty própria (`UartTransfer.java:109-122,146-173,220-242`; subtipos 1/2 do tipo 32). A versão de MCU observada é `V3.7…` (**não** V6.x) → o ramo não se aplica. [EST; INF; a string completa da versão está em `L:` mas não é reproduzida aqui]
- `com.nwd.can.setting` **é** `CanAllInOne.apk` (`/nwdappconfig/app/.app/CanAllInOne.apk`, versão `v.26.01.27A_3.0[2600]`); o app se auto-atualiza a partir de `/app/.app/CanAllInOne.apk` (`CanService.java:207-208`). [OBS+EST] Isto corrige a suposição de que o APK da caixa CAN estaria ausente.

### 4.2 Famílias de protocolo da caixa CAN [EST]
Há dezenas de implementações `IUartProtocal` em `J/com.nwd.can.setting/.../can/service/protocal/<fornecedor>/` (ex.: `raise`, `hiworld`, `luzhen`, `binary`, `oudi`, `simple`, `xinbas`, `bitwell`, `jieyou`, `meitu`, …). Cabeçalhos por classe: `0x2E` (`*CanProtocal2E`), `0xFD/0xFC` (`RaiseCanProtocalFD`, `LuzhenCanProtocalFD`), `0xAA55` (`BitwellCanProtocalAA55`), `0x55A0` (`PndCanProtocal55A0`); outras famílias não foram lidas uma a uma.
- `RaiseCanProtocal2E`: `[2E][tipo][len][dados][~soma]`, `total=len+4`, `len≤100`, checksum = complemento de 1 da soma de `[1..n-2]` (`J/com.nwd.can.setting/.../protocal/raise/RaiseCanProtocal2E.java:13,18-23,32-52,105-107`). ACK = byte `0xFF` (`:56-57`).
- `RaiseCanProtocalFD` e `LuzhenCanProtocalFD`: `[FD|FC][len][tipo][dados][soma]`, `len = total-1`, soma módulo 256 de `[1..n-2]`, ACK `0xFF` (`.../protocal/luzhen/LuzhenCanProtocalFD.java:6-37,45-52`; `raise/RaiseCanProtocalFD.java:6-45`).
- *Carcases* Peugeot/PSA: `.../service/impl/carcase/peugeot/{binary,hiworld,luzhen,oudi,raise,simple,xinbas}`, `peugeot_3008/raise`, `peugeot_206to307/simple` (cada um com `CanManager`, `CanProtocalUtil`, `ProtocalConst`). Exemplo de códigos de tipo do carcase `peugeot/luzhen` (`ProtocalConst.java:32-53`): `0x20` SWC (teclas), `0x21` A/C, `0x29` ângulo do volante, `0x32` radar, `0x33-0x35` páginas de computador de bordo, `0x36` temperatura, `0x37` alertas, `0x38` central, `0x39` funções, `0x3A` diagnóstico, `0x71` versão da caixa. O carcase `peugeot/binary` define `IND_CAR_SPEED_INFO=22` e `IND_ENGINE_SPEED_INFO=23` (`ProtocalConst.java:41,50`). **Cada fornecedor tem códigos diferentes**; sem saber qual está configurado, **não** há tabela de decodificação utilizável. [EST; seleção PEND]

### 4.3 Quadro OBS no ttyS4 (pid 7771)
300 quadros TX idênticos `FD 06 A7 05 00 00 B2` entre 12:43:39 e 13:08:37 (primeiro em `L:32481`), período ≈5 s, e 12 ACKs `FF` (`nwdapp_UartCommunication`). Direção = **TX**: na cópia da classe em `can.setting` só `writeData` chama `LOG.print` (`J/com.nwd.can.setting/.../android/utils/uart/UartCommunication.java:128`); `readData` (`:65-71`) não loga. Logo RX da caixa CAN **não foi capturado** (os `FF` são ACKs que o app envia, indicando que houve ao menos 12 quadros recebidos — INF). Soma confere (`06+A7+05=B2`) e o comprimento `L=6=total-1` confere com a família `FD`. O tipo `0xA7` **não consta** em `ProtocalConst` de `peugeot/luzhen`; aparece como constante em outros carcases (besturn, bmw, changan, chery…). Conclusão: formato `FD` provável, fornecedor/carcase **não identificados**; nenhum dado de veículo observado (sem RX decodificado). [OBS; INF; PEND]
Também OBS: `CanReceiver` de `can.setting` recebe `ACTION_KEY_VALUE` (`keyValue：-2`, 9×; `J/.../service/receiver/CanReceiver.java:409`) e grava `can_door_show_state` em `Settings.System` ao mostrar/ocultar a UI de portas (`nwdapp_SettingTableKey`) — é estado de **tela**, não sensor de porta.

### 4.4 Binder de dados do carro (`ICanRemote4OuterFeature`) [EST; PEND]
`CanService.onBind` devolve `AbsFeature` (`J/com.nwd.can.setting/.../can/service/CanService.java:185-189`; `AbsFeature extends ICanRemote4OuterFeature.Stub`). Métodos de leitura (callbacks): `addCarInfoCallBack`, `addCanCarInfoCallBack`, `addDoorCallBack`, `addRadarCallBack`, `addSWCAngleCallBack`, `addAirCallBack`, `addCameraCallBack`, `addCanVolumeCallBack`, `addCanSettingCallBack`, `addCanDataCallBack`, `addCallBack4Outerface` (`.../sdk/outer/adil/ICanRemote4OuterFeature.java`; `AbsFeature.java:119-141`). O `CarInfo` (Parcelable, `.../sdk/data/CarInfo.java`) contém, entre outros: `mInstantanSpeed:101`, `mEngineSpeed:85`, `mAccStatus:14`, `mGear:94`, `mHandbrake:96`, `mLeftTurnSignal:105`, `mRightTurnSignal:126`, `mCoolantTemp:60`, `mstrOuttemp:155`, `mAverageOil:18`, `mOilLowWarning:115`, `mBatteryVoltage:31`, `mDoorOpen:66`, `mBrakeLight:35`. A velocidade tem **fallback para GPS** (`GpsSpeedParser`) conforme `CanConfigUtil.getSpeedSource` (`J/.../service/abs/AbsSender.java:500-575`). **Escrita no mesmo Binder:** `sendCanData`, `doCheckSumAndWriteData2Uart4CanBox` — proibidas (§9).

## 5. Ré, iluminação, freio de mão, ACC/energia

| Sinal | Caminho | Evidência |
|---|---|---|
| **Ré** | `/devices/virtual/switch/parking-switch` (uevent) + input `car_reverse.19` (scan 512/513) → `system_server` (`NwdUEventObserver`: "back car state", `NwdKeyManager` envia `com.android.action.ACTION_BACKCAR_STATE_CHANGE extra=1/0`) → `KernelService` receiver (`J/com.nwd.kernel/.../KernelService.java:192-203`) → `DeviceState.saveBackCarState` grava `Settings.System mcu_backcar_state` e **reenvia** o broadcast com `extra_back_state` (byte) (`.../source/DeviceState.java:204-214`; flag `0x10000000`) → `BackcarManager`/`CarCameraManager` | OBS: uevent `state: 1/0` em `L:16426/16445`, `16498/16514`, `20581/20629`, `23904/23943` (4 acionamentos); `NwdKeyManager send` em `L:16429,16450,16502,16519,20585,20633,23898,23949`; kernel loga `old mbackcarState = 0, new = 1` em `L:20589,20639,23902,23947`. EST: o resto |
| Ré (rota alternativa MCU) | tipo 0/subtipo 5 → `onGetBackcarState` → `EVENT_BACKCAR_STATE` + `DeviceState` (`MCUDeviceManager.java:600-603`) | EST; **não** observado na UART |
| Ré (rota CAN) | `CommonProtocalManager.java:130,248` (can.setting) envia o mesmo broadcast | EST |
| Ré (rota framework `Hardware`) | `Hardware.getReverseCarState` por reflexão; `/sys/kernel/backcar/status` (subplataforma 14) (`J/com.nwd.backcar/.../BackcarManager.java:~527-540`) | EST; framework ausente |
| **Iluminação (farol)** | `/devices/virtual/switch/ill_det_switch` (uevent; log do framework "high beam state") | OBS `L:16540-16541,16803-16804` |
| Iluminação (MCU) | tipo 0/subtipo 6 → `onGetLightState` → broadcast `com.nwd.ACTION_ILL_STATE_CHANGE` `extra_ill_state` (`MCUDeviceManager.java:613-620`); `OsBackLightManager.java:197` reenvia | EST; não observado em RX |
| **Freio de mão** | tipo 0/subtipo 4 → `Settings.System mcu_hand_break` + `com.nwd.action.ACTION_HAND_BREAK_STATE_CHANGE` `extra_hand_break_state` (`MCUDeviceManager.java:606-610`; `SourceMgr.java:398`; `SettingManager.java:1566,2511`) | EST; PEND |
| **ACC/energia** | tipo 0/subtipo 0 (estado MCU, fonte padrão) → `onGetMcuState` (`MCUDeviceManager.java:560-597`) → broadcast `com.nwd.action.ACTION_MCU_STATE_CHANGE` `extra_mcu_state` (`SourceMgr.java:344`); 'ACC_OFF' configurado por `com.nwd.ACTION_ACCOFF_UPDATE` (escrita, §9) | OBS: `L:20686` ("mcu state change, now state = 3"), `L:20887` ("state = 0, real shutdown"); significado numérico dos estados: INF (3 = entrando em sleep, 0 = desligado — `MCUDeviceManager.java:562-575`). Sem sinal "ACC" nomeado no MCU. |
| **Tensão** | tipo 0/subtipo 25 (`PublicProtocalUtil.java:124-128`); `com.nwd.action.ACTION_CAN_BATTERY_VOLTAGE` `extra_voltage_value` (`SettingManager.java:2456`) | EST |
| **Volume/mudo** | OBS: `NwdKeyManager` `arm_mute_fun` (scan 516/517) e `com.nwd.android.ACTION_OS_VOLUME_STATE_CHANGE extra=0/1` (41×); EST: `ACTION_VOLUME_STATE_CHANGE`, `ACTION_MUTE_STATE_CHANGE` `extra_mute_state`, `ACTION_SYSTEM_VALUE_CHANGE` `extra_type/extra_value`, `Settings.System mcu_mute_state` | OBS+EST |
| **Teclas do volante** | CAN box → `CarKeyEventManager.emuButtonProtocal` (can.setting `.../manager/CarKeyEventManager.java:276-332`) monta quadro 1/1 e o **injeta** por `EMU_RECEIVER_MCU_PROTOCAL` → `KernelService.distribution` → `ActionProtocalUtil.responseKeyStatus` (`:86-96`) → `SourceMgr.java:425-440`/`InputChangeSourceRule.java:146,282` → broadcast `com.nwd.action.ACTION_KEY_VALUE` (`extra_key_value`, `extra_key_type`) | EST. OBS apenas o consumo: `ACTION_KEY_VALUE` recebido por can.setting (9×) e `radio.service` (3×, `L:38911`); 34 quadros 1/1 injetados (tipo de tecla 2; valores 5/14/99) por remetente **não identificado** |
| **Velocidade / RPM / temperatura / combustível / portas** | `CarInfo` (§4.4); temperatura externa vira broadcast `com.nwd.android.ACTION_STATUSBAR_STRING` `extra_string` ("℃"/"℉") (`AbsSender.java:280-294`; `CanDefine.java:69,144`); portas/radar: `com.nwd.can.action_show_car_door` (`extra_car_door`,`extra_tpms`) e `com.nwd.can.action_show_radar` (`extra_radar`,`extra_radar_type`) — em `AbsSender.java:133-149` via **LocalBroadcastManager**/`sendBroadcast`, e reenviados globalmente pelas cópias `CanDefineSender` (`launcher`, `audioset`, `backcar`, `carad.service`: `launcher/.../CanDefineSender.java:259,361-467`) | EST; **nenhum dado real** (sem carro) → PEND |
| **Ângulo do volante / sinal de direção** | `com.nwd.action.steerwheel_angle` (`extra_angle`,`extra_rate`,`extra_steerwheel_angle`) e `com.nwd.action.360.lightsignals.state` (`extra_turnsignals`) (`CanDefineSender.java:538-657,711`; `CarCameraManager.java:298,329`) | EST; PEND |

## 6. Demais cadeias

### 6.1 Rádio
`MCUDeviceManager.requestChangeSource` inicia `com.nwd.radio.service.ACTION_RADIO_SERVICE` ao trocar para a fonte 4 (`J/com.nwd.kernel/.../MCUDeviceManager.java:453-457`) → `RadioService.onCreate` escolhe implementação (`J/com.nwd.radio.service/.../service/RadioService.java:150-172`): Sprd/AW/MTK/MCU conforme `PlatformUtils` e `Hardware.getMcuType` (reflexão, `:336-352`). `ro.product.nwd.platform=K20N` [OBS `GP:254`] → plataforma 3 (`J/.../android/utils/utils/PlatformUtils.java:60-75`). OBS: o serviço (pid 24430) loga `nwdapp_AWRadioManager` (`L:39079`) → ramo **Allwinner**, que chama a classe de **framework** `com.nwd.app.NwdFmManager` (`.../arm/allwinner/AWNative.java:18-75`; **não coletada**). No ramo MCU o serviço assina o tipo 3 do kernel (`RadioService.java:83`). `radio.service` não tem `.so` nem abre `/dev/tty*` (`FD:fd_com.nwd.radio.service_24430.txt`). Broadcasts: `com.nwd.action.ACTION_RADIO_STATE` (`nwd_radio_state`), `ACTION_SEND_RADIO_FREQUENCE(_NEW)` (`extra_radio_frequence`/`extra_band`,`extra_frequence`). [OBS+EST]

### 6.2 Áudio
Kernel inicia `com.nwd.setting.service.ACTION_SETTING_SERVICE` e `com.nwd.ACTION_DSP_SERVICE` (`KernelService.java:413-414`). `com.nwd.audioset` (`DspServices`, assinante tipo 13) envia tabelas DSP pelo Binder do kernel: `requestSet32PartAll` (tipo 13/subtipo 241) e `requestSetOtherAll` (13/242) (`J/com.nwd.audioset/.../dsp/utils/AudioProtocalUtil.java:252-256,440-444`) → `KernelService.request` → `/dev/ttyS3`; OBS TX 13/241 e 13/242 às 12:11:31 (`L:21073`). `com.nwd.setting.service` escolhe o IC de áudio: se existir `/sys/devices/virtual/misc/ak7604-dsp/user_dsp_exist` usa `AudioIc7735Utils`, senão `AudioIc3702Utils` que escreve em `/dev/asp-bd37033` (`.../audio/NewOsSystemVolumeManager.java:191-203`; `AudioIc3702Utils.java:5`; `AbsAudioIc.java:42-47`). Nós `/dev/asp-bd37033` e `/sys/.../ak7604-dsp` **não foram observados** (listagem de `/dev` não coletada). [OBS+EST; nó PEND] Volume/mudo: §5.

### 6.3 Bluetooth
`com.bt.bc03` (módulo BC03): duas implementações — `AtPlusBC03Feature` (`/dev/ttyS0`, 115200, `J/com.bt.bc03/.../feature/atplus/AtPlusBC03Feature.java:29`) e `AtPoundBC03Feature` (protocolo `AT#`, tty = `key_bt_uart` de `UartConfig.ini` ou `/dev/goc_serial`, padrão 57600, `.../atpound/AtPoundBC03Feature.java:50-58`; `AtPoundProtocal.java:10`). OBS: pid 7911 (`com.bt.bc03`) loga `nwdapp_AtPoundProtocalUtil` (235 linhas, `L:32797`) → família **AT#** em uso; **nenhum `fd_` coletado para bc03**, então o nó tty não foi observado. O kernel envia estado BT ao MCU com tipo 18 (`BtProtocalUtil.java:12`; OBS TX 18/1-3). Broadcasts `com.bt.ACTION_BT_*` carregam **número/nome/histórico de chamadas** (dado pessoal) — não escutar no 308 Shell. [OBS+EST]

### 6.4 Câmera de ré
`com.nwd.backcar` (`android.uid.system`, persistente): `BackcarManager` recebe `ACTION_BACKCAR_STATE_CHANGE` (`:404,2416-2426`), tem laço de verificação de estado com reflexão `Hardware.getReverseCarState` e nó `/sys/kernel/backcar/status` (subplataforma 14) (`:522-556`), e emite o mesmo broadcast com `extra_check_from=2` para "forçar saída" (`:554`). `persist.sys.nwd.hacamera.ctrl=pr2000` [OBS `GP:127`] (CI de câmera HD). [OBS+EST]

### 6.5 HUR (`gb.xxy.hr`) é encerrado pelo kernel
`ProcessManager` (`J/com.nwd.kernel/.../sendkey/ProcessManager.java:64-69,72-175`) percorre processos e **encerra os que não estão na lista** `/nwdappconfig/app/OneClearConfig.xml` (entradas `powernotkill…`/`*.*`), poupando o app em primeiro plano só quando `powerstate==1` (`:85-87`); chama `NwdManager.forceStopPackage` (`:166-169`, serviço de framework `nwdmanager`, **não coletado**). OBS: `ActivityManager: Force stopping gb.xxy.hr … from pid 7268` em `L:16648` (18:59:32), `L:20931` (08:30:18.234) e `L:23372` (12:21:05); o de 08:30 vem junto de `com.nwd.bt.music` e `com.nwd.can.help` (`L:20915-20932`) logo após "mcu power off" (`L:20693`) e "mcu state … 0" (`L:20887`) → varredura de **energia/sleep**, não troca de fonte isolada (INF). O framework também tem lista de "nwd protect package" (`L:15104`, ex.: `com.google.android.gms`). Para manter o HUR vivo seria preciso inclui-lo na lista (arquivo de `/nwdappconfig`) — mudança **na central**, fora desta fase e dependente de ADR (§11). [OBS+EST]

### 6.6 Projeção (CarPlay/HiCar/zlink/EasyConnect/AOA)
- Gatilhos no kernel: `net.easyconn` e `com.leauto.elink` (`ProcessManager.java:381-384,506,530`; `MCUKeyReceiver.java:86,325-326,414-436` ação `net.easyconn.app.open`); `com.zjinnova.zlink` (`SourceMgr.java:1543-1551`, via `zj.phonelink.type`, `:447-450`); `com.huawei.hicar` (`SourceMgr.java:426-428,1552`); chaves `Settings.System carplay_call_status` e `hicar_connect_state` (`SourceMgr.java:446-448`; `InputChangeSourceRule.java:74`). Em `com.nwd.setting.service`: `HiCarManager`, `CarplayManager`. `com.bt.bc03` emite `com.zjinnova.zlink.*` (`POWER_ON/OFF`, `BACKCAR_START/STOP`).
- **OBS:** `sys.nwd.support.hicar=false` (`GP:323`), `zj.phonelink.type=none` (`GP:344`); pacotes zlink/easyconn/hicar **não instalados** (`packages.json`); o único app de projeção é o HUR `gb.xxy.hr` (terceiros).
- **AOA/`UsbAccessory`/VID:PID `18d1:2d00`: sem ocorrência nos APKs NWD** (grep em todas as árvores; o único acerto `2d00` é um id de `R.java`). O tratamento de AOA ocorre fora do código NWD analisado (HUR + framework/kernel, não coletados). [OBS/EST; contexto em `docs/architecture/ANDROID_AUTO.md`]

### 6.7 Outros pacotes (apenas papel provável; análise parcial)
`com.nwd.whole.machine` (teste de máquina inteira, `android.uid.system`), `com.nwd.mycar` (info do veículo; `libbigNews.so`, 4 ABIs), `com.nwd.can.help` (ajuda/CAN, `android.uid.system`), `com.nwd.factory.setting` (v2.9.6; `McuDebugActivity`), `com.android.car.setting`, `com.android.launcher` (cópias de `CanDefineSender`/`KernelUtils`). [EST]

## 7. `libarm.so` de `music.ui` e `video.ui`

Ambos (`res/raw/libarm.so`) têm magic `37 7A BC AF 27 1C` (7-Zip). Listados localmente com `7z l -slt` (7-Zip 26.01) sem extrair conteúdo; extração do contêiner para `diagnostics/nwd_re/deep/libarm_{music,video}/` e listagens em `…/libarm_*_list.txt`.

| APK | Tamanho | sha256 | Contêiner | Entradas |
|---|---|---|---|---|
| `com.nwd.android.music.ui` | 4.879.552 | `1eb513582b48cc0e1476a0850fbd220214973d1a13dd8b9ffbad84e5a204c843` | 7z, LZMA:24 + BCJ, sólido, cabeçalho não criptografado | 60 (pastas `60,61,70,71` × 14 arquivos + 4 na raiz), 31,5 MB descompactado |
| `com.nwd.android.video.ui` | 11.676.138 | `1e2ce5daa128873e8d9adbfd67db3304764b7a1d114a494e4a3e51af781afe9a` | idem | 72 (pastas `50,60,61,70,71`), 54,2 MB descompactado |

Nomes por pasta: `libffmpeg.so`, `libOMX.{8,9,11,14,18}.so`, `libvplayer.so`, `libvscanner.so`, `libvvo.{0,7,8,9,j}.so`, `libvao.0.so`, `libstlport_shared.so`. **Inferência (INF, por nomes):** é o pacote de bibliotecas nativas do player **Vitamio** (pastas = variantes de CPU ARM; `libOMX.N` = camada por versão do Android), embarcado como recurso e extraído em tempo de execução. Não verificado: licenciamento/versão, e se `music.ui`/`video.ui` realmente referenciam `io.vov.vitamio` (não pesquisado). Irrelevante para o MCU/CAN.

## 8. Interfaces que o 308 Shell poderia **ouvir** passivamente (somente leitura)

Nenhum envio NWD analisado usa permissão: grep direto em kernel, setting.service, can.setting, backcar, audioset e radio.service não achou `sendBroadcast(intent, permissão)`; só `sendOrderedBroadcast(MEDIA_BUTTON, null)` (`SourceMgr.java:1052,1056`); 7 permissões declaradas no total, nenhuma sobre estas ações. **Exceção de conhecimento:** o broadcast de ré emitido pelo framework (`NwdKeyManager`) não pode ser avaliado (código ausente). Envios *sticky* achados: `ACTION_GET_EEPROM_DATA` (`MCUDeviceManager.java:670`, bytes de EEPROM) e `ACTION_AUX_OPEN_STATE` (`SettingManager.java:2251`); **nenhuma ação de estado do carro listada abaixo é sticky** (verificado por grep dirigido nas árvores acima, mas o extrator do JSON é heurístico e perde envios por Intent-campo como `DeviceState.java:81/214`): **registrar o receiver não devolve o estado atual**; para o estado inicial usar `Settings.System`. API 25: receivers dinâmicos recebem broadcasts implícitos; **não** validado em campo o efeito do flag `FLAG_RECEIVER_FOREGROUND` (`0x10000000`).

### 8.1 Broadcasts candidatos

| Ação | Extras (chave → tipo/valores no código) | Quem envia (EST: arquivo:linha) | Evidência |
|---|---|---|---|
| `com.android.action.ACTION_BACKCAR_STATE_CHANGE` | `extra_back_state` (byte 0/1), `extra_check_from` (int) | framework `NwdKeyManager` (**OBS** `L:16429`); `DeviceState.java:204-214` (kernel); `BackcarManager.java:554`; `CommonProtocalManager.java:130,248` (can.setting) | OBS+EST |
| `com.nwd.action.ACTION_HAND_BREAK_STATE_CHANGE` | `extra_hand_break_state` (bool) | `SourceMgr.java:398` (kernel), `SettingManager.java:1566,2511` | EST |
| `com.nwd.ACTION_ILL_STATE_CHANGE` | `extra_ill_state` (byte) | `MCUDeviceManager.java:617` (kernel), `OsBackLightManager.java:197` | EST |
| `com.nwd.action.ACTION_MCU_STATE_CHANGE` | `extra_mcu_state` (byte) | `SourceMgr.java:344`, `MCUKeyReceiver.java:728` | EST (+OBS do estado em log) |
| `com.nwd.action.ACTION_KEY_VALUE` | `extra_key_value` (byte), `extra_key_type` (byte) | `SourceMgr.java:433`, `InputChangeSourceRule.java:146,282` (kernel); `CarKeyEventManager.java:301,427,438` (can.setting) | OBS (consumo)+EST |
| `com.nwd.action.ACTION_VOLUME_STATE_CHANGE`, `com.nwd.ACTION_MUTE_STATE_CHANGE`, `com.nwd.action.ACTION_SYSTEM_VALUE_CHANGE` | `extra_mute_state`; `extra_type`,`extra_value` | `SourceMgr.java:903`; `SettingManager.java:1949`; `KernelUtils.java:258` | EST |
| `com.nwd.android.ACTION_OS_VOLUME_STATE_CHANGE` | `extra_volume_state` | framework `NwdKeyManager` (**OBS** 41×); `setting.service` | OBS+EST |
| `com.nwd.action.ACTION_CHANGE_SOURCE` | `extra_source_id` | `MCUDeviceManager.java:463`, `SourceMgr.java:470` | EST |
| `com.nwd.ACTION_AUTO_SLEEP_WAKE_STATE`, `com.nwd.action.ACTION_MCU_POWER_OFF` | `extra_sleep_wake_state/_reason` | `MCUDeviceManager.java:889`, `SourceMgr.java:157` | EST |
| `com.nwd.action.ACTION_CAN_BATTERY_VOLTAGE` | `extra_voltage_value` | `SettingManager.java:2456` (setting.service) | EST; PEND |
| `com.nwd.android.ACTION_STATUSBAR_STRING` | `extra_string` (temp. externa) | `AbsSender.java:290-292` (can.setting) | EST; PEND |
| `com.nwd.can.action_show_car_door` / `_4volkswagen`, `com.nwd.can.action_show_radar`, `com.nwd.can.action.ACTION_CAN_VOLUME`, `com.nwd.action.steerwheel_angle`, `com.nwd.action.360.lightsignals.state`, `com.nwd.can.action.action_show_car_warnning_info` | ver JSON (`extra_car_door`, `extra_tpms`, `extra_radar`, `extra_angle`, `extra_turnsignals`, …) | `CanDefineSender.java` (launcher/audioset/backcar/carad.service), `CarCameraManager.java:298,329` | EST; PEND |
| `com.nwd.ACTION_CAN_DOOR_STATE_CHANGE` | `extra_can_door_state` | `CarDoorView.java:251`, `DoorInfo4VolkswagenView.java:488` (UI do can.setting) | EST (estado de tela) |
| `com.nwd.action.ACTION_RADIO_STATE` / `ACTION_SEND_RADIO_FREQUENCE(_NEW)` | `nwd_radio_state`; `extra_radio_frequence`/`extra_band`,`extra_frequence` | `AWRadioManager.java:645,483,489` (radio), can.setting | EST |
| `com.nwd.ACTION_BACKCAR_VIDEO_SIGNAL_STATE` | `state` | `BackcarManager.java:2576` | EST |

Todas as ações (355 entradas, com remetentes por arquivo:linha e se a ação aparece no logcat) estão no JSON `broadcasts_sent`. Atenção: as ações `com.bt.ACTION_BT_*`/`ACTION_BT_SHORT_LETTER` expõem dados pessoais — fora do escopo do 308 Shell.

### 8.2 `Settings.System` (leitura sem permissão especial; `ContentObserver`)
Escritos pelo kernel via `SettingTableKey.writeDataToTable` → `Settings.System.putInt/putString` (`J/com.nwd.kernel/.../source/SettingTableKey.java:221-232`); chaves relevantes: `mcu_backcar_state:145`, `mcu_hand_break:168`, `mcu_state:177`, `mcu_current_source:150`, `mcu_mute_state:54`, `arm_hand_break_state:199`, `can_door_show_state` (can.setting), `carplay_call_status`, `hicar_connect_state`; 187 chaves no JSON `settings_system_keys`. **Valores não foram coletados** nesta sessão → [EST; PEND]. É a via recomendada para estado inicial (broadcasts não são *sticky*).

### 8.3 Binder (leitura) — requer decisão
- `KernelService` (`com.nwd.kernel.service.KernelService`, exportado, sem permissão): `registCallback(IKernelCallback)` entrega **quadros brutos do MCU** por tipo (`KernelService.java:114-120,535-593`); `registEventCallback(IEventCallback)` entrega `event_backcar_state`/`event_mcu_state` (`MCUDeviceManager.java:595,601`; `NwdServiceUtils.java:25-26`). O mesmo stub tem `request(byte[])` (escrita).
- `CanService` (`ACTION_CAN_SERVICE`): callbacks `CarInfo`/porta/radar/volante/ar-condicionado (§4.4). O mesmo stub tem escrita.
Usar Binder implicaria **decidir** se ligar um cliente a esses serviços é aceitável (afeta o comportamento da central: lista de callbacks, GC, tipos assinados). Proposta: tratar como fase posterior, via ADR (§11).

## 9. Superfícies de **escrita** encontradas (NÃO usar; sem ADR)

- `IKernelFeature.request(byte[])` → `ProtocalUtil.writeDataToMCU` (`KernelService.java:107-111`).
- Receiver dinâmico do kernel, sem permissão (`KernelService.java:151-235,313-319`): `com.nwd.action.EMU_SEND_DATA_TO_MCU` (escreve quadro arbitrário na UART, `:160-163`), `com.nwd.action.EMU_RECEIVER_MCU_PROTOCAL` (injeta quadro como se viesse do MCU, `:156-158`), `com.nwd.ACTION_ACCOFF_UPDATE` (`:205-227`), `com.nwd.ACTION_MCU_UART_BAUD_RATE` (`:228-233`), `com.android.action.ACTION_BACKCAR_STATE_CHANGE` (muda estado de ré do kernel, `:192-203`). Com `ro.nwd.super.speed.up=true` [OBS `GP:231`] também o `MCUKeyReceiver` (`com.nwd.ACTION_INJECT_KEY`, `ACTION_KEY_VALUE`, `ACTION_SET_IMEI/MEID`, `ACTION_SILENT_INSTALL_APK`, `ACTION_SET_AIRPLANE_MODE`, `net.easyconn.app.open`, …; `KernelService.java:323-344`, `MCUKeyReceiver.java:86-93`).
- `ICanRemote4OuterFeature.sendCanData` / `doCheckSumAndWriteData2Uart4CanBox`; `UartTransfer.sendUartProtocal/sendUartBaudRate` (`UartTransfer.java:199-242`).
- Namespace de **atualização de MCU** (tipo 122; `McuUpgradeProtocalUtil.java` em setting.service: dados de 128 B, `:101`) e atualização de CAN (`*CanUpdate.java`): nunca.
- Receiver dinâmico do `com.nwd.setting.service`, sem permissão (`SettingManager.java:843-863`): `ACTION_SET_MUTE`, `ACTION_REQUEST_SET_SYSTEM_VOLUME` (terminam em quadro MCU) e `ACTION_KEY_VALUE` (executa volume, mudo e **power**; sem o extra byte, o padrão é 0 = POWER). Contrato em `NWD_AUDIO_KEYS_CONTRACT.md`. `ACTION_REQUEST_CHANGE_SOURCE` e `ACTION_A2DP_CONTROL_COMMAND` também escrevem e só são usados sob ADR-009/ADR-008.
Aviso adicional: kernel e `setting.service` são `debuggable=true` (manifest). O broadcast de ré do kernel é **bidirecional** (o kernel também o consome), então um app terceiro que o **envie** altera estado; o Shell deve apenas receber.

## 10. Totais, ausentes e lacunas

**Totais do catálogo `308os.nwd-catalog/1`:** encontrados **28** · processados **28** · completos **9** (`bc03`, `auxin.rear`, `backcar`, `dvr.front`, `factory.setting`, `kernel`, `media.scanner`, `radio.service`, `setting.service`) · parciais **19** (jadx rc=3; **78** erros de decompilação por método no total: p.ex. `can.setting` 28, `can.help` 6, `mycar` 6; `com.android.settings` também sem odex) · falhos **0**. Código varrido pela análise de broadcasts: 12.655 arquivos Java únicos (cópias idênticas deduplicadas por hash).

**Ausentes (não coletados) e efeito:**
| Item | Efeito |
|---|---|
| APK/dados do **HUR** (`gb.xxy.hr`) | só OBS de logcat/`ps`; nada sobre AOA ou o que o app faz ao ser encerrado |
| **Framework NWD** em `/system/framework` (`NwdManager`, `NwdKeyManager`, `NwdUEventObserver`, `NwdFmManager`, `Hardware.getReverseCarState/getMcuType`) — só há `V:ls_system_framework.txt` | caminho de ré/iluminação/volume é OBS por log, sem código; não se sabe como o framework lê o switch/GPIO |
| `/nwdappconfig/app/UartConfig.ini`, `OneClearConfig.xml` (e `/config/app/*`) | **coletados** em `session_20261127_175531/vendor_files/nwdappconfig/app/` (ver `docs/architecture/ANDROID_AUTO.md` §8.1); `OneClearConfig.xml` é lista de **proteção** e o HUR não consta; baud efetivo e tty reais continuam não verificados |
| `/system/lib/libserial_port{,_nwd}.so` (37.888 B) | JNI real da UART não analisado; só as cópias de 5 KB dos APKs |
| Nós `/dev` (`/dev/asp-bd37033`, `goc_serial`, `ttyS0`), listagem de `/sys` | nós de áudio/BT não observados |
| `fd_` de `com.nwd.radio`, `com.bt.bc03`, `can.help`, `mycar`, `whole.machine`, `factory.setting` | só 10 processos NWD tiveram fd listado |
| Valores de `Settings.System` (`mcu_*`) e `dumpsys` de serviços | não se sabe o estado real das chaves |
| Dados de **carro real** (CAN/ré/freio/luz) | todos os sinais de §5 são EST/PEND |

**Lacunas de redação/coleta:** o redator da coleta troca linhas hex só com dígitos por `F<IMEI>` (1.509 TX e 46 RX do kernel; `L:` ex. `nwdapp_UartCommunication: F<IMEI>`), o que apaga quadros legítimos (ex.: tipo 0/subtipo 2 e parte de 0/0,0/5,0/6). Relevante para as contagens do §3.3 e **decisão ao arquiteto**: refinar a redação (somente 15 dígitos decimais isolados, não `F0…`).
**Lacunas de bibliotecas/símbolos:** (1) só 2 `.so` com JNI (`libserial_port*.so`); símbolos JNI `Java_com_nwd_SerialPort_open/close` (exports totais 13 no kernel e 5 no can.setting, segundo o catálogo); (2) `libbigNews.so` (mycar; 4 ABIs) sem análise de símbolos; (3) `libarm.so` é contêiner, conteúdo (ELF) **não** analisado; (4) sem desassemblagem; (5) baud/flags do JNI e mapeamento do código de baud (`UartTransfer.BAUD_RATE_9600…115200`, `UartTransfer.java:31-35`) não correlacionados com o `.so`.

## 11. Decisões e próximos passos
1. **ADR (leitura Binder):** permitir ou não ao 308 Shell ligar-se a `KernelService`/`CanService` só com callbacks de leitura. Até lá, apenas broadcasts + `Settings.System` (§8.1-8.2), sem tocar em `request`/`sendCanData`/EMU.
2. **Coleta adicional (somente leitura, na próxima janela):** `getprop`/`settings list system` (valores `mcu_*`), `ls -l /dev/tty* /dev/goc_serial /dev/asp-*`, `fd_` de `com.bt.bc03`/`com.nwd.radio`, cópia de `/nwdappconfig/app/{UartConfig.ini,OneClearConfig.xml}` e de `/system/lib/libserial_port*.so`, `/system/framework/*nwd*` (quando existirem).
3. **Validação com carro:** capturar RX por `logcat` com ré/freio/luz/portas/volante e registrar os quadros `F0…` tipo 0/17 e os do `ttyS4` para fechar §3.3/§4.3.
4. **HUR:** mudar `OneClearConfig.xml` é alteração na central — requer ADR e fase online.
5. Corrigir a redação de hex no coletor (§10).

## 12. Integração no Shell: BT, rádio, portas, câmera

Escopo: quais funções NWD o 308 Shell poderia **mostrar** (e, no limite, **comandar**) sem escrever no MCU e sem alterar apps de sistema. Só análise local; nada enviado a serviços externos. Regras: ADR-004 (Vehicle API somente leitura) e ADR-006 (só callbacks de leitura no `CanService`, lista de códigos `17/18/27/28`).

**Locadores adicionais desta seção** (além de §0):
- `MF/<pacote>:<n>` = `J/<pacote>/resources/AndroidManifest.xml` (decodificado com `tools/bin/apktool.jar d -s`; cópia local nesta etapa, ignorada pelo Git). Fonte durável dos mesmos dados: `diagnostics/nwd_re/session_20261127_121524_full/raw/<pacote>.json` → `inspect.manifest`.
- `L2:<n>` = linha n de `diagnostics/session_20261127_182421/nwd/logcat.txt` (coleta com carro, 27/11 tarde). `SV2:` = `.../nwd/services_nwd.txt`; `MS2:` = `.../nwd/media_session.txt`; `GP2:` = `.../nwd/getprop.txt`; `PS2:` = `.../nwd/ps.txt`. Quando o arquivo é um recorte por evento (`logcat_HHMMSS_<evento>.txt`) o nome vem escrito inteiro.
- Os logs do BT contêm dado pessoal (o `BTDefineSender` loga título/artista, números, nomes e SMS em claro: `BTDefineSender.java:43,119,126,199,232`). **Nenhum valor desses foi copiado para este documento**; citam-se só linhas.

**Resumo.**
1. **BT:** o módulo BC03 fala AT# por UART própria; **não há `MediaSession` nem `MEDIA_BUTTON` para o áudio BT** (OBS + EST). Estado sem dado pessoal sai por `Settings.System` e por broadcasts sem extras. Todos os comandos (discar, atender, play/pause) são proprietários; um deles ainda **troca a fonte** pelo kernel (escrita indireta no MCU).
2. **Rádio:** estado por broadcast/`Settings` e por Binder (leitura com efeito colateral). A sintonia pelo serviço da NWD **não toca o MCU no APK**, mas passa por código de framework não coletado.
3. **DoorInfo:** confirmado (tx 11/12, bits 7..2). O capô só existe se o analisador Peugeot **ativo** o preencher: `hiworld` não preenche; `raise`, `binary` e `simple` preenchem. **O analisador ativo não está determinado** (`STATUS.md:102,109` assume HiWorld, provável): o capô fica **não verificado**.
4. **Câmera:** Camera API v1 por `cameraserver` (ids 2 e 7 **confirmados** em log) em `SurfaceView` de janela do sistema. Terceiro poderia tentar, mas **disputa o recurso com a ré**: não recomendado.

### 12.1 Bluetooth (com.bt.bc03, com.nwd.android.phone, com.nwd.bt.music)

**Topologia (confirmada em código; uso observado).**
- Quem fala com o módulo é o `com.bt.bc03`: família AT# em UART dedicada (`/dev/goc_serial` ou `key_bt_uart`; 57600 padrão) via `UartWorker`/`AtPoundProtocal` (`J/com.bt.bc03/.../feature/atpound/AtPoundBC03Feature.java:50-60`). **Não é o MCU** (`/dev/ttyS3`, §3). OBS: `nwdapp_AtPoundProtocalUtil` ativo (§6.3). Existe também uma variante `feature/qualcomm` (pilha Android), **não** observada em uso.
- `com.nwd.android.phone` e `com.nwd.bt.music` são **só interface**: ligam-se ao Binder do bc03 e escutam os broadcasts dele. Prova OBS: `BtSearchFunc` (pid 9006, telefone) recebe `ACTION_BT_HFP_RELEASE` (`L2:34183`) e `BtMusicInterface` (bt.music) recebe `ACTION_A2DP_RELEASE` (`L2:34273`), `ACTION_AVRCP_MUSIC_ID3` (`L2:45512`) e `ACTION_BT_MUSIC_PAUSE` (`L2:33640`). O próprio kernel (`nwdapp_DeviceManager: mBtStatusReceiver`) recebe `com.bt.ACTION_BT_END_CALL` (33 ocorrências; p.ex. `L2:24828,25046,25297`).
- **Ressalva de semântica:** o `ACTION_BT_END_CALL` chega a cada ~96 s mesmo sem chamada (`L2:24828` → `L2:25046` → `L2:25297`; origem do reenvio **não investigada**, INF). O Shell deve tratá-lo como "ocioso" idempotente, nunca como "chamada terminou agora".

**Superfícies exportadas** (todas **sem permissão**; nenhum `checkCallingPermission`/`enforceCallingPermission`/`getCallingUid` nos pacotes `com/bt` do bc03, `com/nwd/radio` do radio.service e `com/nwd/can/service` do can.setting; grep dirigido):

| Superfície | Evidência | Exportada / permissão | Leitura × comando |
|---|---|---|---|
| Serviço Binder `com.bt.bc03/.BTService`, ação `com.bt.ACTION_START_SERVICE`, descritor `com.bt.BTFeature` (62 transações, `TRANSACTION_*` em `BTFeature.java:17-78`) | `MF/com.bt.bc03:30-34`; `BTService.java:112-118` (`onBind` devolve `BTManager extends BTFeature.Stub`, `BTManager.java:46`) | sim (filtro de intent), sem permissão | **ambos** (ver abaixo). Bind **não é passivo**: `onBind` chama `initData()` → 7 consultas AT# ao módulo (`BTManager.java:1200-1207`, lê também `NWDbc08.ini` em USB, `:1208-1226`) |
| Callback Binder `com.bt.BTPIMCallback` (`registPIMCallback`, tx 33) | `BTPIMCallback.java:13-17,152-158`: `onGetContact(nome,numero)`, `onGetCallLog(tipo,nome,numero,hora)`, `onGetSMS`, `onGetA2dpProgress(int,int)` | idem | leitura, **dado pessoal** (agenda, histórico, SMS). `getContact_CB`/`getCallLog_CB` disparam sincronização PBAP com o módulo (`BTManager.java:1501-1516`) |
| `ContentProvider` `com.nwd.bt.provider` (`/phonebook`) | `MF/com.bt.bc03:49`; `PhoneBookContentProvider.java:19-62`; colunas `PhoneBookTable.java:10-13`; tabela `:67` | `exported=true`, `readPermission=com.nwd.bt.PHONEBOOK_READ`; a permissão é declarada **sem `protectionLevel`** (`MF/com.bt.bc03:5-6`) → nível *normal* (EST: padrão do Android) = qualquer app que a peça no manifest a recebe. **Não há `writePermission`**: `insert/update/delete` ficam abertos (`:19-39,58-62`) | leitura (dado pessoal) + **escrita aberta** |
| `ContentProvider` `com.visualframe.btphone` (telefone) | `MF/com.nwd.android.phone:4`; `BluetoothDatabase.java:47,77-103` | `exported=true`, **sem permissão alguma**. `query` usa o *sortOrder* como **nome de tabela** (`:90`); `insert/update/delete` são *stubs* que não escrevem (`:51-66,107-109`). Tabelas `addr_<MAC com '_'>` com `datastyle`(0..7, `:20-27`), `phonenumber`, `phonename`, `CallTime`, `TalkTime`, `numbertype` (`:169-170,243`), até 60 registros (`:30`) | leitura (histórico, dado pessoal). `mDatabase` é fechado ao fim de `ConnectDevice` (`:252`) e `query` devolve `null` se nulo (`:86-88`): **não verificado** que a leitura funcione de fora |
| Serviço `com.nwd.android.phone/.FloatBar` (`exported=true`) | `MF/com.nwd.android.phone:15`; `FloatBar.java:64-70` | `onBind` devolve `null` | sem API |
| Serviço `com.visualframe.btphone.BtBroadcastReceiver` (ação `com.nwd.btbroad.service.ACTION_START`) | `MF/com.nwd.android.phone:21`; `BtBroadcastReceiver.java:442-445` | `onStartCommand` só devolve 1 | sem API; reemite estado (`QueryStatus`, `:487-520`) |
| `com.nwd.bt.music` | `MF/com.nwd.bt.music:10-14` | só um receiver da ação `com.nwd.ACTION_BACKGROUND_MEDIA_PLAY` que abre a UI (`GlobalBroadcastReceiver.java:15-25`) | sem API de dados |

**Metade de leitura do `BTFeature`** (mesmo Binder, `BTFeature.java:17-78`): *sem dado pessoal:* `isBlueToothPowerOn` 3, `isConnectDevice` 6, `isBTMusicPlaying` 24, `isConnectHFP` 35, `isConnectA2DP` 36, `isConnectAVRCP` 37, `getCallState` 52 (mapeia o `CallState` interno para 1/2/3, `BTManager.java:1669-1676`; valores não verificados), `getSpeakerVolume` 57, `isBtMusicMute` 59. *Dado pessoal:* `getLocalDeviceName` 10, `getPinCode` 12, `getRemoteDeviceName` 16, `getLocalDeviceAddress` 20, `getConnectDevice` 38 (`BTDevice`: MAC e nome), `getPairDeviceRecord_BC` 31. *Geram tráfego no módulo (não são leitura pura):* `getContact_CB` 25 e `getCallLog_CB` 26 (sincronização PBAP, `BTManager.java:1501-1516`). Pedido de reenvio **sem tráfego no módulo**: o broadcast `com.nwd.ACTION_QUERY_A2DP_ID3` (sem extras; `BTManager.java:60,349-355`) só reemite o título/artista **em cache** (`A2DPManager.java:431-433`): é o jeito de obter a faixa atual ao iniciar (leitura; não observado em log).

**Broadcasts de estado/dado do bc03** (`BTDefineSender.java:11-245`; todos `context.sendBroadcast(intent)` **sem permissão**; ações em `BTDefine.java:5-52`, extras em `:53-97`).
- *Sem dado pessoal (candidatos ao Shell):* `com.bt.ACTION_BT_INCOMING_CALL`, `..._OUTGOING_CALL`, `..._BEGIN_CALL_ONLINE`, `..._END_CALL` (sem extras); `ACTION_BT_HFP_ESTABLISHED/RELEASE`; `ACTION_A2DP_ESTABLISHED/RELEASE`; `ACTION_AVRCP_ESTABLISHED/RELEASE`; `ACTION_BT_MUSIC_PLAY/PAUSE`; `ACTION_BT_STATE_CHANGE` (`extra_bt_state`: 0 fechado, 1 fechando, 2 abrindo, 3 aberto, `BTDefine.java:89-94`); `ACTION_A2DP_VOLUME_STATE_CHANGE`; `ACTION_BT_SPEAKER_VOLUME_CHANGE`; `ACTION_BT_PIM_SYNC_FINISH`.
- *Metadado de mídia:* `ACTION_AVRCP_MUSIC_ID3` com `extra_avrcp_id3_title` e `extra_avrcp_id3_artist` (`BTDefineSender.java:42-48`). OBS: enviado e recebido (`L2:45505`, `L2:45512`). Só título e artista (sem álbum, posição ou duração).
- ***Dado pessoal (não escutar sem decisão de privacidade):*** `ACTION_BT_INCOMING_NUMBER/_NAME`, `ACTION_BT_OUTGOING_NUMBER/_NAME` (`extra_phone_number`, `extra_phone_name`), `ACTION_BT_CALLLOG_CHANGE`, `com.nwd.ACTION_BT_SHORT_LETTER` (nome, número, **conteúdo do SMS**), `ACTION_BT_CONNECTION_CHANGE`/`DEVICE_FOUND`/`ACTION_BT_ADDR`/`GET_PAIR_DEVICE_RECORD` (MAC e nome do aparelho), `ACTION_BT_PINCODE_CHANGE`.
- **Não há broadcast *sticky***: o receptor registrado depois não recebe o estado atual (§8). Para estado inicial, usar `Settings.System`.

**Estado inicial/atual sem dado pessoal: `Settings.System`** (escrito pelo bc03 via `SettingTableKey.writeDataToTable` → `Settings.System.putInt/putString`, `J/com.bt.bc03/.../nwd/kernel/source/SettingTableKey.java:261,269`):
- `key_bt_state` (`HFPManager.java:40,475`): a própria NWD lê assim: **3 = chamada entrando, 4 = chamada saindo, 5 = em chamada** (`BtBroadcastReceiver.java:487-519`; `AtPoundBC03Feature.java:219-221` usa 5 como `CALL_ACTIVE`). OBS só o valor 0 (`L2:34216,34290,46472`). Valores 1 e 2 **não verificados** (INF: `hfpState <= 2` é tratado como "sem chamada" em `A2DPManager.java:143-148`).
- `key_bt_a2dp_state` (`A2DPManager.java:37,278`): OBS 2 e 0 (`L2:33634,34163`); significado dos níveis **não verificado** (INF: ≥2 = A2DP ativo, `AtPoundBC03Feature.java:231`).
- `key_call_num` (`HFPManager.java:41,400`) guarda o **número**: dado pessoal, não ler.
- `localaddr`, `bt_phone_name` (`BTManager.java:116,905`): MAC e nome do telefone: dado pessoal.
- Efeito colateral a considerar: com o Shell mostrando a chamada, a NWD **continua abrindo a janela flutuante dela** (`BtFloatingWindow`, `BtBroadcastReceiver.java:453-466`). Mostrar nossa UI não suprime a da NWD (EST; PEND).

**Comandos: padrão Android × proprietários.**
- **Padrão Android (`MediaSession`/`MEDIA_BUTTON`/`TelecomManager`): inexistente para o áudio BT desta central.**
  - O bc03 não contém `MediaSession`, `MEDIA_BUTTON`, `MediaButton` nem `KEYCODE_MEDIA` (grep em `com/` do bc03: sem ocorrências); o radio.service também não.
  - O `mMediaButtonReceiver` do bt.music (`BaseInterface.java:222-251`) é um nome enganoso: escuta a ação proprietária `com.nwd.ACTION_PLAY_BTMUSIC_CMD` (`:37,424`), registrada em `onCreate` da *Activity* e removida em `onDestroy` (`:403-428,555-579`): só funciona com a tela BT music viva.
  - OBS: `dumpsys media_session` tem **uma única sessão**, `HeadsetMediaButton` do `telecom` (`MS2:5-7`), `mediaButtonReceiver=null` (`MS2:9`), `active=false` (`MS2:10`); o último receptor de botão restaurado é o do Spotify (`MS2:40`). Logo, um `MEDIA_BUTTON` ou `dispatchMediaKeyEvent` **não chega ao áudio BT**.
  - Consequência: "play/pause/próxima" do BT **não tem caminho aceitável** pelas regras da tarefa. Só proprietário.
- **Proprietários** (todos **comando**, sem permissão):
  1. `BTFeature.playControl(int)` (tx 23), `dial_BC` (13), `answerCall` (14), `cancelCall` (15), `sendDTMF` (22), `connectA2dp`/`disconnectA2dp` (53/54), `setMute`/`setBtMusicMute` (58/39), `btReset` (61) etc.: viram AT# na UART do módulo BT (`AtPoundBC03Feature.java:217-250`). **Não é o MCU**, mas é escrita em hardware via serviço NWD: exige ADR (ADR-006 cobre só `CanService`).
  2. Broadcast `com.nwd.bluetooth.hfp.operation` (`BTManager.java:59,365-382`): `extra_hfp_operation` 1 = discar, 2 = atender, 3 = desligar; `extra_hfp_callnum` = número. O log do código diz "action from third app" (`:367`): é o ponto de entrada pensado para terceiros. Sempre registrado (`:1076`).
  3. Broadcast `com.nwd.action.OPT_CALL_EC` (`BTDefine.java:34`; `opt` 0 discar, 1 desligar, 2 atender, `BTDefine.java:95-97`; `number`; `extra_show_bt_ui`): só registrado se `BtEcarUtil.isEcarSupport()` (`BTManager.java:254-282,1069-1071`). Valor dessa configuração **não verificado**.
  4. **`com.nwd.ACTION_A2DP_CONTROL_COMMAND`** (`extra_command` → `playControl`, `BTManager.java:49,326-341`): **antes** de tocar, se a fonte atual não for 0, chama `KernelUtils.requestChangeSourceDirect(ctx, 0)` (`:329-332`), que envia `com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE` (`KernelUtils.java:171-175`); o kernel trata em `SourceMgr.java:534-537` e a troca de fonte termina em `ActionProtocalUtil.requestChangeSource(mUartCommunication…)` (`MCUDeviceManager.java:447-471`). Cadeia `changeSource → requestChangeSource` não percorrida linha a linha (`SourceMgr.java:1042-1047`, `:1121`): classificar como **escrita indireta no MCU (provável): proibido**. Não é "só comando de mídia".
  5. `com.nwd.ACTION_PLAY_BTMUSIC_CMD` (bt.music, só com a tela viva): `extra_command` 1 alterna play/pausa, 2 anterior, 3 próxima (`BaseInterface.java:227-248` → `playControl(0/3/2)` em `:666,680,694`).
  6. `com.nwd.action.ACTION_KEY_VALUE` é **consumido** pelo `A2DPManager` (teclas físicas → `playControl`, `A2DPManager.java:116-150`). É caminho de entrada do MCU; o Shell não deve emitir (§9).
- **Numeração de `playControl`: conflito, não verificado.**
  - Constantes: 0 STOP, 1 PLAY, 2 PAUSE, 3 NEXT, 4 PREVIOUS, 5 FORCE_PLAY (`BC03BTConstant.java:86-91`).
  - Uso real: a UI usa 0 para alternar play/pausa, 3 para anterior, 2 para próxima, 4 para "tocar" ao conectar (`BaseInterface.java:666,680,694,709`); o `A2DPManager` rotula 2 como "NEXT" e 3 como "PREVIOUS" (`A2DPManager.java:127-139`), contrariando as constantes.
  - Texto AT# enviado: 0→`MC`, 1→`MA`, 2→`MJ`, 3→`MD`, 4→`ME`, 5→`MS` (`AtPoundProtocalUtil.java:986-1006`; strings em `:23-27`). **Sem o manual do módulo não se pode dizer qual AT# faz o quê.**
- **Efeito colateral das chamadas:** `cancelCall`/`acceptCall` fazem `shortMute` (`HFPManager.java:241-243,278-281` → `BTManager.java:1873-1891`: `mSettingFeature.shortMute` ou broadcast `ACTION_REQUEST_SHORT_MUTE`); o bc03 também chama `KernelUtils.setBtVolumeState` ao mudar o estado da chamada (`HFPManager.java:100-103,481-484`). São ações **da NWD**, disparadas por qualquer origem; o Shell não escreve nada no kernel, mas o sistema toca o áudio/MCU por trás.

### 12.2 Rádio (com.nwd.radio.service; `com.nwd.radio` é só UI)

**Mecanismo.** `RadioService` (`MF/com.nwd.radio.service:17-21`, exportado, sem permissão, `debuggable=true` em `:3`) devolve em `onBind` o `mRadioFeature` (`RadioService.java:221-223`). Nesta central é `AWRadioManager extends RadioFeatureAbs extends RadioFeature.Stub` (`AWRadioManager.java:35`, `.../service/data/RadioFeatureAbs.java:9`; ramo Allwinner, `RadioService.java:160-163,334-338`). OBS: pid 24430 (uid `u0a16`) roda `nwdapp_AWRadioManager` e recebe `ACTION_KEY_VALUE`/`ACTION_APP_IN_OUT` (`L2:33405-33406,34781-34783`); `SV2:79-94`: serviço iniciado (`startRequested=true`), `IntentBindRecord` com `hasBound=false` (sem clientes agora).

**Binder `com.nwd.radio.service.RadioFeature`** (`RadioFeature.java:74`, tx em `:75-104`):
- *Leitura:* `getCurrentFrequency` 2, `getRadioState` 23, `getRadioType` 29, `getRtMessage` 28 (texto RDS), `getPTYType` 18, `getPrefabPTYType` 19, `getPrefabFrequency` 21 (lista de predefinições, `Frequency[]`), `getRadioPoint` 22 (limites e passo da faixa, `RadioPoint[]`), `getRDSState` 16, `getCurrentScanState` 30, `isNearOn` 9, `isStreroOn` 12, `isHasStrero` 10, `isRadioBackServiceOn` 14. `Frequency` e `RadioPoint` são `Parcelable` de classes **da NWD** (`.../service/data/Frequency.java:7`, `RadioPoint.java:7`): o Shell precisaria declarar classes com o **mesmo nome de pacote** para desempacotar.
- *Callback* `RadioCallback` (`registCallback` 24; descritor `RadioCallback.java:42`; tx `:43-56`): `notifyCurrentFrequency(byte banda, int freq, String ps, int)` (`:13`), `notifyState(byte)`, `notifyRtMessage(String)`, `notifyRDSStateChange`, `notifyCurrentIsTA`, `notifyCurrentPTYType`, `notifyPrefabFrequency(Frequency[])`, `notifyRadioPoint(RadioPoint[])`, `notifyRadioScanState(int)`, `notifyStereo/StereoOn/NearOn` (`:13-39`). Significado do 4º parâmetro de `notifyCurrentFrequency`: **não verificado**.
- *Comandos:* `setCurrentFrequency(int,byte,int)` 1, `seek` 3, `search` 4, `changeBand` 5, `AMS` 6, `INTRO` 7, `prefeb` 26, `saveCurrentFrequency` 20, `setNearOn` 8, `setStreroOn` 11, `setPTYType` 17, `setRDSState` 15, `setRadioBackServiceOn` 13, `sendRadioCommand(byte,byte)` 27 (`RadioFeature.java:13-71`).
- **Leitura com efeito colateral:** `registCallback` no ramo AW chama `InitFM()` e `InitRadioViewWhenBoot()` quando a fonte atual é 4 (`AWRadioManager.java:450-459`; fonte lida de `Settings.System` `mcu_current_source`). Além disso, a conexão do serviço ao kernel só ocorre em `onStartCommand` (`RadioService.java:187-194`): um `bind` sem `start` entrega um Binder sem kernel.

**Broadcasts de estado (leitura, sem permissão).**
- `com.nwd.action.ACTION_RADIO_STATE` com `nwd_radio_state` (int) **sempre** que o estado muda, mais `Settings.System nwd_radio_state` (`AWRadioManager.java:434-440`; `RadioConstant.java:6,18`). Bom para estado inicial.
- **Frequência: só quando a fonte atual é rádio** (`mSourceId == 4`, `AWRadioManager.java:590-602`):
  - `com.nwd.action.ACTION_SEND_RADIO_FREQUENCE` traz o extra `extra_radio_frequence` como **`Frequency` Parcelable** da NWD (`:593`) mais `extra_radio_prestore_num`. **Armadilha:** o Shell não consegue ler esse extra sem a classe (`BadParcelableException`/`ClassNotFoundException`).
  - `com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW` traz `extra_frequence` (int) e `extra_band` (byte) (`:598-601`; `RadioConstant.java:8-9,12-13`). **Usar este.**
  - Unidade (INF): FM em 10 kHz (8750 = 87,50 MHz; limites 8750-10800, `AWConstants.java:46`, `AWFMFeature.java:71-74`); AM em kHz (531 em `AWFMFeature.java:71`).
  - Pedido de reenvio: `com.nwd.action.radiowidget_request_frequence` (`RadioConstant.java:7`; `RadioService.java:141-147,179`) chama `notifyFrequencyChangeExtenal`, que também só emite com fonte 4. É um pedido de **leitura**.
- Nome de estação (PS), RT, PTY e lista de predefinidas **não têm broadcast**: só pelo Binder acima (e `SharedPreferences` privadas do serviço, `AWFMFeature.java:179,336`, inacessíveis).
- OBS: não há frequência nem broadcast de rádio na coleta (o rádio não foi usado): `PEND`.

**Sintonia sem escrita direta no MCU? (classificação, sem propor uso).**
- Caminho de sintonia: `com.nwd.action.ACTION_SET_RADIO_FREQUENCE` (`extra_radio_frequence` int; mantém a banda atual; `RadioService.java:121-139`, receptor dinâmico **sem permissão**) e o Binder `setCurrentFrequency/seek/search/AMS/prefeb/changeBand` (`AWRadioManager.java:285-320,470-473`) → `AWFMFeature.tuneStationAsync` (`AWFMFeature.java:521-540`) → `tuneStation` → `AWNative.setFrequency` (`:543-558`) → classe de **framework** `com.nwd.app.NwdFmManager` (`AWNative`/`AWFMFeature.java:25,1159`; **não coletada**).
- **Provável:** o sintonizador FM é do lado ARM (framework), **sem** quadro MCU no APK: `AWFMFeature` não referencia `IKernelFeature` (grep) e só `AWRadioManager.handlePanelKey` chama `RadioProtocalUtil.requestAction/requestSetRDSState` (`AWRadioManager.java:526,547,550,560,570`), alcançável por `ACTION_KEY_VALUE`/`ACTION_TEST_KEY` (`RadioService.java:99-115`), **não** pelo Binder. O que o framework faz por baixo: **não verificado**.
- **Riscos de efeito colateral (EST):** `tuneStation` liga o chip (`powerUp()`) se não estiver ligado (`AWFMFeature.java:563-566`) **mesmo com outra fonte ativa**; sintonizar chama `ShortMute()` só se a fonte for rádio (`:530,2102-2114`). Trocar a fonte para rádio exigiria `ACTION_REQUEST_CHANGE_SOURCE` (escrita MCU indireta, item 4 de §12.1): **proibido**.
- `sendRadioCommand(byte,byte)` (`AWRadioManager.java:476-487`) e `setNearOn/setStereo` ficam fora: efeito não verificado.

### 12.3 DoorInfo (com.nwd.can.setting)

**Confirmado: `addDoorCallBack` = tx 11 e `removeDoorCallBack` = tx 12; é registro de callback de leitura.**
- `ICanRemote4OuterFeature` (`J/com.nwd.can.setting/.../com/nwd/can/sdk/outer/adil/ICanRemote4OuterFeature.java`): descritor `:11`; `TRANSACTION_addDoorCallBack = 11` (`:144`), `removeDoorCallBack = 12` (`:160`); servidor `onTransact` `:678-685` (`readStrongBinder` → `ICanRemoteModelCallback.Stub.asInterface`, `writeNoException`); proxy `:293-305`.
- **Parcel de entrada (tx 11/12):** `writeInterfaceToken("com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature")` + `writeStrongInterface(callback)`; `transact(11|12, in, out, flags 0)`; resposta: só `readException()` (método `void`). Não há getter de porta no Binder.
- Binder de retorno `ICanRemoteModelCallback` (descritor `...adil.ICanRemoteModelCallback`, `ICanRemoteModelCallback.java:13`): **tx 1 `onDistributeCanData(byte[])`** (`:31,138`; proxy `writeByteArray`, `transact(1, …, flags 0)`, `:51-62`; stub `createByteArray`, `:108`) e tx 2 `onDistributeCarInfo(CarInfo)` (`:32,140`). A porta usa a **tx 1**. `flags 0` = chamada **síncrona**: o callback do Shell precisa retornar rápido, senão trava a thread do `CanService`.
- **Formato do quadro** (5 bytes): `RemoteProtocal.generateNullProtocal(1, 3)` (`.../sdk/outer/protocal/RemoteProtocal.java:46-53`): `[0]=110 (0x6E)`, `[1]=3` (tipo "porta"), `[2]=1` (tamanho), `[3]=dados`, `[4]=0xFF`. Dados: `FL<<7 + FR<<6 + BL<<5 + BR<<4 + Trunk<<3 + FrontCover<<2` (`RemoteProtocalPack.java:459-463`); bits 1..0 não usados. Decodificação no lado do SDK: `RemoteProtocalParse.java:393-403` (mesma ordem). `DoorInfo` tem ainda `mFrontLeftDoorLock` e `mSkyWindow` (`DoorInfo.java:13-19,49`) que **não** vão no quadro.
- Despacho: `CanRemote4AppFeature.handleData` lê `b = bArr[1]` (`CanRemote4AppFeature.java:132`) e, se `b == 3`, entrega o mesmo `byte[]` a cada callback da lista `mCallbackDoorList` (`:197-227`; lista em `AbsFeature.java:24`; registro `:130-138`). `CanService.onBind` devolve esse objeto (`CanService.java:185-189` → `AbsFeatureFactory.java:41`). `MF/com.nwd.can.setting:36-41`: serviço `exported=true`, ações `...ACTION_CAN_SERVICE`, **sem permissão**.
- **Não há snapshot ao registrar** (`AbsFeature.java:130-138` só registra) e a origem só envia **na mudança** (`AbsSender.java:129-137`, `isDoorStatusNotEquals`, `DoorInfo.java:49`). O Shell só conhece o estado após o 1º evento; antes disso é "desconhecido", nunca "fechado".
- **Cobertura pelo ADR-006:** a lista de permissão cobre `17/18/27/28`; **`11/12` não estão** e exigem ampliação explícita do `NwdTxGuard` (decisão ao arquiteto). Não há interface nova: os quadros de porta chegam na **mesma `onDistributeCanData` (tx 1)** que o provider já implementa, só é preciso interpretar o tipo 3; registrar apenas insere o callback na lista (`AbsFeature.java:130-138`), sem a troca de formato do tx 27. Quem chama o callback é o `com.nwd.can.setting` (uid 1000, `SV2:227`).

**Origem do dado (Peugeot; analisador ativo não determinado).**
- Há vários analisadores Peugeot em `.../carcase/peugeot/{binary,hiworld,luzhen,oudi,raise,simple,xinbas}` e **nenhum log identifica o ativo** (grep de `canprovider_`/`hiworld` no logcat: sem ocorrência; configuração `/nwdappconfig` não coletada). Só o TX `FD 06 A7 05 00 00 B2` (§4.3) é da família `FD`. Capô por analisador (EST): **`hiworld` não preenche `mFrontCover`** (`.../peugeot/hiworld/CanProtocalUtil.java:172-178,1068-1077`: tipo CAN 18, byte em `início+2`, FL/FR/BL/BR/porta-malas nos bits 7..3); `raise` preenche (`raise/CanProtocalUtil.java:1058`, bit 2), `binary` (`binary/CanProtocalUtil.java:462`) e `simple` (`simple/CanProtocalUtil.java:639`) preenchem pelo bit 1. O quadro do SDK **normaliza** tudo para os bits 7..2 (`RemoteProtocalPack.java:459-463`). Se a caixa for mesmo HiWorld (hipótese de `STATUS.md:102`, provável), **o capô nunca virá** e `STATUS.md:109` estaria errado; senão, vale o analisador real. **Não verificado.**
- Pós-processamento antes de empacotar: troca esquerda/direita configurável (`getCarFrontDoorReverse`/`getCarBackDoorReverse`) e **zera as traseiras se `getShieldedRearDoor`** (`AbsSender.java:118-128`). Esses valores de configuração **não foram coletados**: BL/BR/porta-malas pelo Binder ficam **provável, não verificado**.
- OBS que o canal é vivo e usado por um app comum: o **launcher** (pid 6649, `u0a37`, uid de app comum) e o `com.nwd.backcar` (pid 7891, uid 1000) são **clientes ligados ao `CanService`** (`SV2:231-239`). O launcher usa o mesmo SDK (cópia de `CanAppRemoteManager` no próprio launcher; `J/com.android.launcher/.../CanSpeadWidget.java:20-21,52`; código equivalente em `CanAppRemoteManager.java:199,465` do can.setting) e loga `cardoor.FL=…,FR=…` (`L2:40367,40388,40398,43554,44540`). Testes físicos (recortes): `logcat_184209_porta_malas.txt` `18:38:16 FL=1` (`:53494`), `18:38:20 FL=0` (`:53621`), `18:39:35 FL=0,FR=0` (`:54057`), `18:40:46 FL=1` (`:54994`), `18:41:14 FL=0` (`:55303`).
  - O launcher só imprime FL/FR: o evento sem mudança de FL/FR às `18:39:35` é **compatível** com a abertura traseira, mas os bits BL/BR/porta-malas **não foram vistos**. O `FL=1` às `18:40:46`, na janela do teste de porta-malas, **não é explicado** pelos logs (INF: outra abertura do motorista, ou mapeamento da caixa); **não verificado**.
  - O aviso na tela da NWD (`CarDoorView.notifyCarDoorState`, `.../ui/common/view/CarDoorView.java:249-254`) grava `Settings.System can_door_show_state` e envia `com.nwd.ACTION_CAN_DOOR_STATE_CHANGE` (`extra_can_door_state`): é visibilidade do aviso (some em ~5 s), **não** qual abertura (OBS: `logcat_184209_porta_malas.txt:53495-53627` mostra o ciclo mostra/esconde).

### 12.4 Câmera de ré (com.nwd.backcar)

**Mecanismo (confirmado em código e em log).**
- `BackcarManager` instancia `T3CvbsInCameraManager` quando `mPlatform == 3` (`BackcarManager.java:1235-1236`; plataforma 3 = K20N, §6.1). Abre a câmera por **`android.hardware.Camera` (API v1)**: `Camera.open(mChannel)` (`T3CvbsInCameraManager.java:187-202`); ramos alternativos por sub-plataforma 15 (`Hardware.setPr2000Channel` + `Camera.open(0)`, `:196-237`) e 10 (sobrecarga proprietária `Camera.open(id,1,larg,alt)` por reflexão, `:157-164,238-293`).
- **OBS (decide o ramo):** só `CameraService::connect … "com.nwd.backcar", camera ID 2 … Camera API version 1` (`L2:52557`) e `camera ID 7` (`L2:53007`); `OpenCamera start=2`/`start=7` (`L2:52556,53006`). Ids 2 e 7 excluem o ramo 15 (abriria o id 0) e **não há nenhum `setPreviewSize` no log** (0 ocorrências em `logcat.txt`), que os ramos 10 e 15 registram (`T3CvbsInCameraManager.java:230,291`): o caminho observado é o simples `Camera.open(mChannel)` (`:196-202`), **confirmado**. `mCameraId=2` (`L2:52905`); o id vem da configuração `camera_ccd` (`BackcarManager.java:925-932`) e é forçado a 5 se houver IC HD (`:987-992`): aqui valeu 2 (INF: config). O id 7 aparece junto de `switchFrontView=1` (`L2:52903`) = vista frontal (INF).
- **Renderização:** `setPreviewDisplay(SurfaceHolder)` (ou `setPreviewTexture`) e `startPreview` (`BackcarManager.java:1636-1641`; OBS `mSurfaceHolder=android.view.SurfaceView$4` `L2:52604`, `startPreview() end` `L2:52652`). A `SurfaceView` está numa janela adicionada ao `WindowManager` com tipo NWD `TYPE_TOP_LAYER_3` (`:1277`; OBS `addView mBackcarView start` `L2:52485`). **Não há "superfície de vídeo do CI pr2000" separada**: o `pr2000` (`GP2:127-128`: `persist.sys.nwd.hacamera.ctrl` e `hd_camera.ic`) é o CI de entrada; o app só enxerga uma câmera Camera API v1 servida pelo `cameraserver` (pid 1996, `PS2:97`).
- Antes de abrir, o app configura o padrão de vídeo por **`Hardware.setModeFmt`** (framework, por reflexão; `T3CvbsInCameraManager.java:363-371`; OBS `setModeFmt=3` `L2:52535`) e ajusta cor por `setAnalogInputColor` (`:326-340`): APIs **ocultas** de framework (não coletado).
- Há um *patch* do fabricante no `CameraService` (`NWD-WANGTAO getCameraOpenState camera[2] not exist!`, `L2:52553`; `set persist.sys.usdcam:com.nwd.backcar`, `L2:52558`).
- `com.nwd.backcar` é `android.uid.system`, `persistent`, `debuggable=true` (`MF/com.nwd.backcar:2-3`); o `BackcarService` exportado devolve `null` em `onBind` (`BackcarService.java:17-21`; `MF/com.nwd.backcar:28`): **sem API de imagem**. A ré dispara por `ACTION_BACKCAR_STATE_CHANGE` (§5; OBS `L2:52489`).

**Um app terceiro poderia mostrar a câmera? Provável tecnicamente, não recomendado.**
- A favor (EST): é Camera API v1 por `cameraserver`, sem permissão NWD no manifest; nada indica caminho privado.
- Contra: (a) **exclusividade**: o backcar aborta se a câmera estiver aberta (`T3CvbsInCameraManager.java:192-195`, "camera is not release finish,please delay open!"). Se o Shell segurar o id 2 na hora da ré, **a imagem de ré falha**: função de segurança; (b) permissão `CAMERA` e política do `CameraService` modificado: **não verificado**; (c) enumeração: ids 2/7 podem não aparecer em `getNumberOfCameras` (`L2:52553` indica que o serviço consulta estado por id): **não verificado**; (d) padrão de vídeo/entrada configurados por `Hardware` (oculto): **não verificado** que a câmera entregue imagem sem esse passo.
- Conclusão: o Shell **não deve abrir a câmera**; deve só **detectar a ré** (§8.1) e ceder a tela ao backcar. Qualquer experimento exige ADR de segurança e janela online.

### 12.5 Tabela de viabilidade

Legenda: confirmado = código **e** log/OBS; provável = código sem OBS do dado; não verificado = falta arquivo/valor/carro. "Sem perm." = componente sem permissão no manifest e sem checagem de chamador.

| Função | Superfície | Leitura / comando | Exportado / permissão | Classificação |
|---|---|---|---|---|
| Estado da chamada (ocioso/entrando/saindo/em chamada) | `Settings.System key_bt_state` (3/4/5) | leitura | legível por qualquer app | provável (3/4/5 só por código; OBS só 0) |
| Eventos de chamada sem número | broadcasts `com.bt.ACTION_BT_INCOMING/OUTGOING_CALL`, `BEGIN_CALL_ONLINE`, `END_CALL`, `HFP_*` | leitura | `sendBroadcast` sem perm. | confirmado para `END_CALL`/`HFP_RELEASE` (`L2:24828`, `L2:34183`); demais provável. `END_CALL` repete (~96 s) |
| Número/nome na chamada, histórico, SMS | `ACTION_BT_*_NUMBER/_NAME`, `CALLLOG_CHANGE`, `SHORT_LETTER`; `BTPIMCallback`; provider `com.visualframe.btphone` | leitura, **dado pessoal** | sem perm. (provider do telefone sem perm.) | provável; **não implementar sem decisão de privacidade** |
| Agenda | provider `com.nwd.bt.provider/phonebook` | leitura, dado pessoal; **escrita aberta** | `readPermission` *normal* (`PHONEBOOK_READ`); sem `writePermission` | provável; conteúdo não coletado; não usar sem ADR |
| Estado A2DP/conexão BT | `Settings.System key_bt_a2dp_state`; `ACTION_A2DP_*`, `ACTION_BT_STATE_CHANGE` | leitura | sem perm. | provável (OBS valores 0 e 2) |
| Faixa BT (título/artista) e play/pausa | `ACTION_AVRCP_MUSIC_ID3` (+ pedido `ACTION_QUERY_A2DP_ID3`), `ACTION_BT_MUSIC_PLAY/PAUSE` | leitura (metadado de mídia) | sem perm. | confirmado (envio `L2:45505`, `L2:33636`; recepção por apps `L2:45512`, `L2:33640`). Só título e artista |
| Play/pausa/próxima/anterior BT pelo padrão Android | `MediaSession`/`MEDIA_BUTTON` | comando | não existe sessão BT (`MS2:5-10`) | confirmado (ausência de sessão BT: `MS2:5-10` + grep sem ocorrência no bc03) — **não disponível** |
| Play/pausa/próxima/anterior BT, proprietário | `BTFeature.playControl` (tx 23, Binder `BTService`) | comando → UART do módulo BT (não MCU) | exportado, sem perm. | provável; numeração **não verificada**; exige ADR |
| idem, por broadcast | `com.nwd.ACTION_A2DP_CONTROL_COMMAND` | comando + troca de fonte | sem perm. | provável (escrita indireta no MCU) — **proibido** |
| idem, por broadcast da UI | `com.nwd.ACTION_PLAY_BTMUSIC_CMD` | comando | só com a Activity bt.music viva | provável; inútil sem a tela da NWD |
| Discar/atender/desligar | `com.nwd.bluetooth.hfp.operation`; `OPT_CALL_EC`; `BTFeature.dial_BC/answerCall/cancelCall` | comando → UART BT + `shortMute` | sem perm.; `OPT_CALL_EC` só se `isEcarSupport` | provável; exige ADR; `isEcarSupport` não verificado |
| Estado do rádio (ligado/fonte) | `Settings.System nwd_radio_state`; `ACTION_RADIO_STATE` | leitura | sem perm. | provável (sem OBS de rádio ativo) |
| Frequência/banda atuais | `ACTION_SEND_RADIO_FREQUENCE_NEW` (int), só com fonte 4; **não** o extra Parcelable | leitura | sem perm. | provável; PEND |
| PS/RT/PTY, predefinidas, pontos de faixa | Binder `RadioFeature` (getters + `RadioCallback`) | leitura **com efeito colateral** (`InitFM`; bind sem start não conecta o kernel) | `RadioService` exportado, sem perm. | provável; exige ADR (ADR-006 não cobre) |
| Sintonizar/seek/predefinida | `ACTION_SET_RADIO_FREQUENCE`; Binder `setCurrentFrequency/seek/search/prefeb` | comando pelo serviço NWD; **sem quadro MCU no APK**; framework `NwdFmManager` não coletado | sem perm. | provável; efeitos (`powerUp` fora da fonte rádio) não verificados; exige ADR |
| Trocar para a fonte rádio | `ACTION_REQUEST_CHANGE_SOURCE` | comando → MCU | sem perm. | provável (escrita MCU pela cadeia `SourceMgr` → `MCUDeviceManager.java:471`) — **proibido** |
| Portas FL/FR/BL/BR/porta-malas | `CanService` Binder `addDoorCallBack` (tx 11/12), callback tx 1, quadro `6E 03 01 <bits> FF` | leitura (callback) | `CanService` exportado, sem perm.; cliente comum (launcher `u0a37`) ligado (`SV2:231-239`) | confirmado o canal e FL/FR (`L2:40367`); BL/BR/porta-malas provável, não verificado; **falta ampliar ADR-006 (11/12)** |
| Capô | bit 2 do mesmo quadro | leitura | idem | não verificado: depende do analisador Peugeot ativo (`hiworld` não preenche; `raise`/`binary`/`simple` preenchem) |
| Qual abertura, só pelo aviso da NWD | `can_door_show_state` / `ACTION_CAN_DOOR_STATE_CHANGE` | leitura | sem perm. | confirmado, mas só visibilidade do aviso |
| Detectar ré para ceder a tela | `ACTION_BACKCAR_STATE_CHANGE`, `Settings.System mcu_backcar_state` (§5, §8) | leitura | sem perm. | confirmado |
| Mostrar a imagem da câmera de ré | Camera API v1, ids 2/7 por `cameraserver`, `SurfaceView` | recurso exclusivo | `CAMERA` e política do `CameraService` não verificados | não verificado; **não recomendado** (disputa com a ré) |

### 12.6 Decisões ao arquiteto e lacunas desta seção

1. **Ampliar o `NwdTxGuard` (ADR-006) com `11`/`12`** (callbacks de porta). Registrar que o callback é síncrono e que o dado vem só na mudança (sem snapshot).
2. **Novo ADR para Binders de leitura de BT e rádio**, se desejados: `BTFeature` (bind dispara 7 consultas AT# e leitura de USB) e `RadioFeature` (`InitFM`). Alternativa sem ADR: só `Settings.System` e broadcasts sem extras pessoais (§12.1, §12.2).
3. **Privacidade:** decidir se o Shell pode ler nome/número/histórico/SMS/MAC (hoje §6.3 manda não escutar). Os providers `com.nwd.bt.provider` e `com.visualframe.btphone` ficam fora até essa decisão. O logcat da central contém título de faixa, número e nome em claro: não exportar.
4. **Comandos de chamada/mídia** (`hfp.operation`, `playControl`) são escrita em hardware do módulo BT por serviço NWD; não estão cobertos por ADR e `ACTION_A2DP_CONTROL_COMMAND` fica proibido (troca de fonte → MCU).
5. **`STATUS.md:109` (capô):** só vale se o analisador ativo preencher `mFrontCover`; o `hiworld` não preenche. Descobrir o analisador ativo (configuração da caixa CAN em `/nwdappconfig`, não coletada) antes de prometer o capô. Portas traseiras e porta-malas também dependem de configuração não coletada (`getShieldedRearDoor`, reversões). `STATUS.md` **não** foi alterado aqui.
6. **Câmera:** o Shell cede a tela, não abre a câmera; qualquer teste exige ADR de segurança.
7. **Coleta adicional (somente leitura, próxima janela online):** valores de `Settings.System` (`key_bt_state`, `key_bt_a2dp_state`, `nwd_radio_state`, `mcu_current_source`); `/nwdappconfig/app/platform.xml` e as propriedades de configuração de câmera/CAN (`camera_ccd`, `getShieldedRearDoor`); `/system/framework/*nwd*` (`NwdFmManager`, `Hardware`); teste com a porta traseira e o porta-malas lendo o `byte[]` do Binder de porta (somente leitura) para ver os bits BL/BR/porta-malas.
8. **Errata de §8.1:** as linhas `AWRadioManager.java:645,483,489` citadas ali para os envios de rádio estão desalinhadas; os envios reais são `:434-440` (`ACTION_RADIO_STATE`) e `:590-601` (`ACTION_SEND_RADIO_FREQUENCE(_NEW)`).

## 13. Comandos de mídia/áudio via serviços NWD

Escopo (decisão do usuário, 2026-11-29): avaliar **só** chamadas que os próprios apps NWD fazem nos serviços NWD, para BT, rádio FM e equalizador funcionarem no launcher. Nada aqui monta quadro CAN/MCU; nenhuma superfície foi exercitada (análise estática + logs já coletados). Esta seção **não repete** §12; corrige-o onde indicado (13.8). Fica pendente o ADR-008 (13.7).

**Classificação usada.** *Confirmado* = código **e** observação em log; *provável* = código sem observação do dado; *não verificado* = falta arquivo/valor/teste.

**Locadores adicionais** (além de §0 e §12): `L3:<n>` = linha n de `diagnostics/session_20261129_122525/nwd/logcat.txt` (coleta de 29/11, com o Shell instalado); `L:` e `L2:` como em §0/§12. `J/<pacote>/…` como em §0. Nenhum número de telefone, nome, título de faixa ou MAC foi copiado; citam-se só linhas. Os logs do BT/telefone seguem sendo dado pessoal (`AtPoundProtocalUtil.java:1054` loga o número discado).

### 13.0 Resumo

1. **`playControl`: não há conflito, há duas camadas.** O Binder (tx 23) soma 1 antes de chegar ao módulo; o broadcast `ACTION_A2DP_CONTROL_COMMAND` não soma. §12 comparou camadas diferentes (13.2).
2. **BT música pelo Binder `BTFeature.playControl` não troca fonte, não toca o MCU**: vira `AT#..` na UART do módulo BC03. É o comando de menor risco desta seção. O broadcast equivalente **troca a fonte** quando ela não é 0 (escrita MCU indireta).
3. **Rádio: a sintonia em si não gera quadro MCU, mas o *start* do FM gera** (erro de §12.2): `InitFM` envia sozinho um quadro tipo 3/2 ao MCU pelo mecanismo `EMU_SEND_DATA_TO_MCU` (OBS). Entrar na fonte rádio é troca de fonte (MCU). O rádio dentro do Shell só é aceitável **se a fonte já for 4** (colocada pelo próprio app de rádio da NWD).
4. **EQ/graves/agudos/balanço/fader:** nesta central o caminho é o **IC de áudio controlado pelo ARM** (`arm_ctrl_ic`), via `SettingFeature` (Binder do `setting.service`, sem permissão); **não** gera quadro MCU nesse ramo (OBS `L2:43380`). Persistência em `Settings.System` `mcu_*`.
5. **Troca de fonte** tem 3 entradas públicas (mais gatilhos automáticos do kernel) e termina sempre no quadro MCU tipo 1/3. **Fora do ADR-008.** OBS: abrir o Shell não gerou quadro de fonte (`L3:22928-22942`), mas a fonte **já era 0** (BT music no topo): isso **não** reduz o risco do caso fonte 4 (13.1(a)).

### 13.1 Troca de fonte de áudio (item 5, vem primeiro porque condiciona o resto)

**Fim da cadeia (confirmado).** `MCUDeviceManager.requestChangeSource` (`J/com.nwd.kernel/.../source/MCUDeviceManager.java:447-473`) → `ActionProtocalUtil.requestChangeSource` (`.../protocal/ActionProtocalUtil.java:117-128`): quadro `[tipo 1, subtipo 3]` com dados `[sourceType, sourceId]` → `ProtocalUtil.writeDataToMCU`. Efeitos do mesmo método: grava `Settings.System mcu_current_source` e envia `com.nwd.action.ACTION_CHANGE_SOURCE` (`:461-466`); no primeiro envio com id 4 manda dados de rádio ao MCU (`sendRadioCurrentData/sendRadioPrestoreData`, `:448-452`) e dá `startService` no serviço de rádio (`:453-459`); só pula o quadro se `arm_ctrl_fxp=1` (`:467`; OBS: o quadro é enviado, logo é 0 aqui). `changeSource2Mcu` ainda envia um `MEDIA_BUTTON` STOP ao Android (`SourceMgr.java:1046-1051`; OBS `L2:25860`).
OBS (quadros, fonte→rádio e volta): `L2:25858-25859` (`F00501030000040D`, dados `00 04`), `L2:28443-28444` e `L2:28468-28469` (`F005010300000009`, dados `00 00`); decodificação confere com `ActionProtocalUtil.java:118-121` e soma módulo 256. Ao ativar o BT music (`Appid=15`, `SourceId=-125` lógico) o kernel envia **fonte MCU 0** (Android), mesmo vindo do rádio: `L2:28436-28444`, `L2:28461-28469`.

**Entradas** (todas sem permissão; quem envia no app NWD):

| Entrada | Formato | Uso pelos apps NWD (EST) |
|---|---|---|
| `com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE` | extra `extra_source_id` (byte) → `SourceMgr.java:534-538` | `KernelUtils.requestChangeSourceDirect`; BT music ao voltar (`J/com.nwd.bt.music/.../Playbtmusic/BaseInterface.java:730-731`); `BTManager.java:329-332`; `ProcessManager.java:503,537` |
| `com.nwd.action.ACTION_APP_IN_OUT` | extras `extra_app_id`, `extra_operation`, `extra_event` (int) → `notifyNwdAppIn` (`SourceMgr.java:512-522,1390-1403`; ignora se ACC≠ligado e appid≠4) | rádio ao abrir: `appStart(8)` (`J/com.nwd.radio/.../Playradio/BaseInterface.java:632`); BT music `appStart(15)` (`BTMusicHelper.java:15-16`); launcher NWD `appStart(4)` (`NwdUtils.java:26-27`, `Launcher.java:909`) |
| `com.nwd.action.ACTION_START_ACTIVITY` (**emitido pelo framework**, não achado em APK) | `extra_package_name`, `extra_class_name` → `notifyThirdAppIn` (`SourceMgr.java:524-532,1356-1386`), controlado por `key_is_third_switch_source` (padrão `true`, `NwdConfig.java:15,42`) | gatilho automático ao abrir qualquer app de terceiros |

**Automáticos do kernel:** `ACTION_STREAM_MUSIC` com som de app terceiro (`SourceMgr.java:546-559`; nenhum "switch source by third app sound" nos logs `L2`/`L3`: 0 ocorrências) e `ProcessManager.clearMCUSource` (limpeza de memória; `MCUKeyReceiver.java:313-314`, `ProcessManager.java:488-512`): se a app do topo não é de fonte MCU e a fonte ≠ 0, o kernel volta a 0 e, se o topo não é o BT music, **manda `ACTION_A2DP_MUTE`** (`:506-508`), que pausa e muda o BT (13.2).

**O Shell já é tratado como app de terceiros (confirmado).** Ao abrir `br.os308.shell` o kernel registra "start other app" com `Appid=255, SourceId=-1` (`L3:22928-22942`) e **nenhum quadro 1/3** na janela `L3:22925-22975` (só o batimento `F005000200000007`). O topo anterior era o BT music, cuja fonte MCU já é 0 (`L2:28436-28444`): **não havia o que trocar**. Logo: o Shell não precisa emitir comando de fonte para ser exibido a partir da fonte 0; **nada se sabe** sobre abri-lo vindo da fonte 4.

**Riscos (não verificados, exigem teste online):** (a) com a fonte em 4 e o Shell vindo ao primeiro plano, o caminho `notifyThirdAppIn` (`switchSource=true`) **provavelmente devolve a fonte a 0** (rádio mudo com o chip ligado); nenhuma coleta cobre esse caso; (b) o launcher NWD sempre emite `appStart(4)` ao voltar (`Launcher.java:909`); se o Shell for HOME, esse broadcast deixa de existir (INF: o retorno depende do caminho (a)); (c) `ACTION_APP_IN_OUT` e `ACTION_REQUEST_CHANGE_SOURCE` **são o que o app de rádio/BT da NWD enviam**, mas o efeito é escrita MCU por serviço NWD: o pedido do usuário ("só as mesmas chamadas que os apps NWD fazem") é satisfeito, o de "nunca quadro MCU" **não** — decisão ao arquiteto.
**Reverter:** só a própria NWD (HOME/app NWD) devolve a fonte; o Shell não deve tentar (loop com `ProcessManager`).
**Classificação:** cadeia até o quadro = **confirmado** (código + `L2:25858-25859`); retorno ao Shell = **não verificado**.

**Alternativa sem emitir broadcast de fonte:** `startActivity` do app NWD (`com.nwd.radio/.home_horizontalActivity`, MAIN/LAUNCHER, `J/com.nwd.radio/resources/AndroidManifest.xml:4-9`): é o próprio app que envia `appStart(8)` no `onResume`. É a chamada do usuário, não nossa, mas **tira o Shell de cena** (o rádio NWD fica no topo).

### 13.2 BT música: play/pause/próxima/anterior (item 1)

**Resolução da numeração (confirmado onde há OBS).**

| Chamador | Arg | Passa por | Código na camada IBC03 | AT# (`AtPoundProtocalUtil.java:22-28,986-1009`) | OBS do efeito |
|---|---|---|---|---|---|
| Binder tx 23 / UI bt.music | 0 | soma 1 (`A2DPManager.java:244-262`) | 1 (PLAY) | `MA` | não observado (UI usa 0 como alternar: `BaseInterface.java:666`, `:198`) |
| idem | 1 | → 2 (PAUSE) | | `MJ` | **`L3:44146-44151`**: `MJ` → `ON_NWDBT_PAUSE_MUSIC` |
| idem | 2 | → 3 (NEXT) | | `MD` | não observado (UI "próxima": `BaseInterface.java:694`) |
| idem | 3 | → 4 (PREVIOUS) | | `ME` | não observado (UI "anterior": `:680`) |
| idem | 4 | → 5 (FORCE_PLAY) | | `MS` | **`L:36243-36251`**: `autoPlay` chama `playControl(4)` (`BaseInterface.java:709`) → `MS` → `ON_NWDBT_PLAY_MUSIC`/`a2dp_Play`, "command = 5" |
| Broadcast `ACTION_A2DP_CONTROL_COMMAND` | `extra_command` (padrão **0**) | **direto** em `IBC03Feature.playControl` (`BTManager.java:92,333-337`) | = arg (0 STOP `MC`, 1 PLAY `MA`, 2 PAUSE `MJ`, 3 NEXT `MD`, 4 PREV `ME`, 5 FORCE `MS`; `BC03BTConstant.java:86-91`) | | `L3:44149`: "command = 2" → `MJ` (aqui disparado pelo próprio módulo, `A2DPManager.java:347-350`, na mesma camada IBC03) |

O conflito de §12 vinha de ler `BC03BTConstant` (camada de baixo) contra o uso da UI (camada de cima). Rótulos do `A2DPManager` (`:121-141`) são consistentes com a camada de cima. **Observação:** o chamador `A2DPManager` ignora comandos de tecla se o BT music está "mudo" (`:119`); o Binder **não** tem essa guarda (`BTManager.java:1495-1498`).

**Superfície preferida: Binder `com.bt.BTFeature` tx 23.**
- Formato: `writeInterfaceToken("com.bt.BTFeature")`, `writeInt(arg)`, `transact(23, in, out, 0)`; resposta `readException()` + `readInt()` (`J/com.bt.bc03/.../com/bt/BTFeature.java:16,757-770`). Intent de bind: ação `com.bt.ACTION_START_SERVICE` (`BTConstant.java:9`); exportado, sem permissão (§12.1).
- Efeito: `AtPoundBC03Feature.playControl` descarta o comando se `key_bt_state==5` (em chamada) ou HiCar (`AtPoundBC03Feature.java:218-225`); senão `AT#..` pela UART do módulo (**não** é o MCU, §3/§12.1). OBS dos bytes `AT#MS` no `L:36246-36248` e `AT#MJ` no `L3:44147-44149`.
- **Não troca fonte nem fala com `kernel`/MCU** (nenhuma chamada a `KernelUtils` nesse caminho: `BTManager.java:1495-1498` → `A2DPManager.java:244-262`).
- Risco: (a) o `bind` dispara `initData` (7 consultas AT# + leitura de USB, `BTManager.java:1200-1226`, §12.1); (b) `BTService` pode não estar rodando (o dump `services_nwd.txt` parece filtrado por "nwd" e não lista o serviço: **não verificado**); (c) com a fonte ≠ 0 o módulo pausa/muta o BT sozinho (`A2DPManager.java:77-88` → `pauseMusicAndMute`, `:347-350`), então o comando "toca" mas o áudio fica mudo; (d) estado de **mute A2DP** após o Shell vir ao topo: o kernel pode mandar `ACTION_A2DP_MUTE` (`BTManager.java:318-323`, `ProcessManager.java:506-508`) e `playControl` não desfaz o mute (só `ACTION_A2DP_CONTROL_COMMAND` envia o "unmute" `net.easyconn.a2dp.acquire`, `BTManager.java:333-336`, `A2DPManager.java:73-75`): **não verificado** se o BT audível depende disso; (e) `MS` (arg 4) é o "iniciar" da NWD ao conectar; usar só se `key_bt_a2dp_state>=2` e `isBTMusicPlaying()` (tx 24) for falso.
- Reverter: sem estado persistente; `arg 1` (pausa) é idempotente; não há "desfazer".
- **Classificação:** comando e caminho **confirmado** para args 1 e 4 (OBS); args 0/2/3 **provável** (AT# lido em código, efeito não visto); estado de mute **não verificado**.

**Broadcast `com.nwd.ACTION_A2DP_CONTROL_COMMAND` (não usar).** Antes de comandar, se `mcu_current_source != 0` chama `KernelUtils.requestChangeSourceDirect(ctx, 0)` (`BTManager.java:329-332`) = troca de fonte → quadro 1/3 (13.1). Com a fonte já em 0 não há quadro, mas há *corrida* entre ler a fonte e o receptor processar. Receiver dinâmico, sem permissão (`:1073`). **Provável; proibido** (escrita MCU condicional).
**`com.nwd.ACTION_PLAY_BTMUSIC_CMD`** só funciona com a Activity do BT music viva (§12.1): inútil. **`MEDIA_BUTTON`**: não existe sessão BT (§12.1); o kernel, aliás, **envia** um `MEDIA_BUTTON` STOP ao trocar para fonte MCU (`SourceMgr.java:1046-1051`), ou seja, o Shell não deve manter `MediaSession` ativa contando com teclas.

### 13.3 BT telefone: atender, recusar, desligar, discar (item 2)

- **App NWD usa o Binder `BTFeature`:** `answerCall` tx 14 (`J/com.nwd.android.phone/.../btphone/BtCallOnLineFunc.java:376`), `cancelCall` tx 15 (`:365`, precedido do broadcast interno `com.nwd.BluetoothEndCall` que só fecha a janela do próprio app: `:364`, receptor `BtBroadcastReceiver.java:252`), `dial_BC(String)` tx 13 (`BaseInterface.java:593`, `BtCallDetailFunc.java:247`). Formato: token `com.bt.BTFeature`, sem args (14/15) ou `writeString(número)` (13); resposta `readException()`+`readInt()` (`BTFeature.java:202-214,318-331`).
- **Alternativa desenhada para terceiros: broadcast `com.nwd.bluetooth.hfp.operation`** (`extra_hfp_operation` int 1 discar, 2 atender, 3 desligar; `extra_hfp_callnum` String). Receiver sempre registrado, sem permissão (`BTManager.java:365-381,1076`; log "action from third app", `:367`). **Não exige `bind`** (sem as 7 consultas do `initData`). Cai nos mesmos `HFPManager` que o Binder (`:370-377`, `BTManager.java:1430-1445`).
- **Efeito:** `HFPManager.acceptCall/cancelCall/dial` (`HFPManager.java:240-287`) → AT# na UART do módulo: aceitar `CE`, recusar `CF` (chamada entrando), desligar `CG` (em chamada/saindo; em `END_CALL` só na plataforma 3), discar `CW<número>` (`AtPoundProtocalUtil.java:22,31,39,80,1052-1054,1111-1123`; estados `HFPManager.java:143-147,245-271`). Na plataforma 3 (K20N, `GP2:254`) `cancelCall` fora de `END_CALL` e `acceptCall` com `CALL_IN` fazem `shortMute` (`HFPManager.java:241-243,279-281`) → `SettingFeature.shortMute` → neste ramo `arm_ctrl_ic` é mudo do amplificador por ~`ms` com `Thread.sleep(100)` (`OsSystemVolumeManager.java:1528-1545`), **sem quadro MCU** (com `arm_ctrl_ic=0` seria `requestShortMute`, MCU: ramo não aplicável aqui, 13.5).
- Risco: desligar na chamada errada; **o Shell não conhece o estado** sem `Settings.System key_bt_state` (3 entrando, 4 saindo, 5 em chamada; §12.1): usar como guarda (recusar só com 3; desligar só com 4/5; atender só com 3). A janela flutuante da NWD continua (§12.1). Discar envolve **dado pessoal** (número em claro no log do BT: `AtPoundProtocalUtil.java:1054`).
- Reverter: não há (chamada encerrada); recusa/atender são irreversíveis.
- **Classificação:** **provável** (código completo; **nenhuma chamada nos logs**: 0 ocorrências de `requestAcceptCall/CancelCall/Dial` em `L2`/`L3`); discar = não recomendado.

### 13.4 Rádio FM (item 3)

**Superfícies** (serviço `com.nwd.radio.service/.RadioService`, exportado, sem permissão, §12.2). Em OBS o serviço roda (`startRequested=true`, `SV2:79-93`) e é o ramo `AWRadioManager`.

| Comando | Superfície e formato exato | Referência |
|---|---|---|
| Sintonizar | Broadcast `com.nwd.action.ACTION_SET_RADIO_FREQUENCE`, extra `extra_radio_frequence` (int; FM em 10 kHz: 8750 = 87,50 MHz; faixa/passo por região `AWFmUtils.java:10-16,39-52`); mantém a banda atual | `RadioService.java:121-139`; `RadioConstant.java:11,16` |
| Sintonizar (banda/predefinida) | Binder tx 1 `setCurrentFrequency(int freq, byte banda, int prefIdx)`: token `com.nwd.radio.service.RadioFeature`, `writeInt`, `writeByte`, `writeInt` | `RadioFeature.java:74,341-349`; `AWRadioManager.java:285-290` |
| Seek ± (passo) | tx 3 `seek(boolean)` (`writeInt(1/0)`) → `tuneStationAsync(freq, subir)` | `RadioFeature.java:379-386`; `AWRadioManager.java:299-302`; `AWFMFeature.java:483-504` |
| Busca automática ± | tx 4 `search(boolean)` | `AWRadioManager.java:304-308` |
| Trocar banda | tx 5 `changeBand()`: FM1-3 = bandas 0..2, AM = 3..4 (`GetIsAvailableStation`, `AWRadioManager.java:681-691`) | `AWFMFeature.java:1236-1265` |
| Predefinida ±1 | tx 26 `prefeb(boolean)` (6 por banda) | `AWFMFeature.java:1643-1672` |
| **Evitar** | tx 6 `AMS`, tx 7 `INTRO`, tx 20 `saveCurrentFrequency`: **regravam as predefinidas** persistentes do serviço (`SavePreFrequencyData`, `AWFMFeature.java:252,962,1772`); tx 24 `registCallback` (dispara `InitFM`); `ACTION_KEY_VALUE`/`com.nwd.action.ACTION_TEST_KEY` (`RadioService.java:99-115`: teclas do painel, que chegam a `RadioProtocalUtil` → MCU, §12.2) | |

**O que o serviço faz por baixo (código; chip = `NwdFmManager`, framework, não coletado).**
- Sintonia: `ShortMute` (broadcast `com.nwd.ACTION_REQUEST_SHORT_MUTE`, **só** se a fonte for 4, `AWFMFeature.java:2102-2114`) → mensagem 15 atrasada → `tuneStation`: `powerUp()` **mesmo fora da fonte rádio** (`:563-566`), `AWNative.setFrequency`, e depois `setMute(false)` com `AWNative.setVolume(47)` (`:543-561,691-706`): o chip FM é **desmutado com volume próprio 47** independentemente da fonte. Fora da fonte 4 isso não deve sair no alto-falante, mas o roteamento do FM (HAL de áudio × MCU) **não foi verificado**.
- **`InitFM` escreve no MCU** (corrige §12.2): `SendRadioInitStateToMcuToMute(0)` e `(1)` (`AWFMFeature.java:211,241,2014-2018`) enviam o quadro tipo 3/2 `[mute]` com o broadcast `EMU_SEND_DATA_TO_MCU` (`:1958-1966`), condicionado a `GetIsT7ArmRadio` (plataforma 3 e API>23, `:1968-1970`). **OBS:** `L2:25877-25882` (`F0040302000009`, depois `F004030200010A`) logo após a troca de fonte (`L2:25858`). Gatilhos de `InitFM` (grep): `registCallback` com fonte 4 (`AWRadioManager.java:450-459`), `ACTION_APP_IN_OUT` appid 8 (`:64-73`), `ACTION_CHANGE_SOURCE` para 4 (`:104-110`), religamento do ACC com RDS ligado (`:93-100`) e mensagens 29/34 internas (`AWFMFeature.java:1157-1190`). Ou seja, **um `bind + registCallback` com a fonte em 4 já escreve no MCU** (pelo serviço, não por nós). O `bind` puro **não** chama `InitFM` (§12.2: só `registCallback`).
- Troca de fonte para rádio: **não** é feita pelo `RadioService`; é o app de rádio (`appStart(8)`, 13.1) → MCU. Saindo da fonte 4 o serviço faz `ExitFm` sozinho (`AWRadioManager.java:77-117`) e **pausa o BT** (13.2).
- Persistência: `SharedPreferences` privadas do serviço (predefinidas, última banda/frequência, `AWFMFeature.java:252-...`); **não** reversíveis de fora.
- Leitura (§12.2): continua valendo (`nwd_radio_state`, `…_FREQUENCE_NEW` só com fonte 4).

**Risco no carro:** (a) comandar com a fonte ≠ 4 liga o chip e o desmuta sem som útil e consome o sintonizador; (b) com a fonte em 4 e o Shell em primeiro plano, a fonte pode ser devolvida a 0 (13.1(a)); (c) `AMS`/`save` apagam as estações do usuário; (d) valor fora da faixa é **corrigido para a 1ª predefinida** (`AWFMFeature.java:546-549`), não rejeitado.
**Guardas do Shell (se aceito):** ler `Settings.System mcu_current_source==4` e `nwd_radio_state`; frequência dentro da faixa lida (`getRadioPoint` é leitura com efeito: usar a faixa FM padrão 8750-10800 apenas como limite **máximo**); intervalo ≥ 400 ms (a NWD usa atraso de `DelaySendTurnMsgTime`, `AWFMFeature.java:503`); **nunca** `registCallback`.
**Reverter:** voltar à frequência anterior (leitura prévia); a fonte só pela NWD.
**Classificação:** sintonia/seek/banda/predefinida pelo código = **provável** (OBS só da troca de fonte e do `InitFM`: `L2:25858,25877-25882`; nenhum log de sintonia); escrita MCU do `InitFM` = **confirmado**; roteamento do áudio FM = **não verificado**.

### 13.5 Equalizador e áudio (item 4)

**Quem aplica.** O app `com.nwd.audioset` é só UI; grava pelo Binder `SettingFeature` do `com.nwd.setting.service/.SettingService`:
- Serviço exportado por filtro de intent (`com.nwd.setting.service.ACTION_SETTING_SERVICE`), **sem permissão**, processo `com.nwd.kernel.setting` (`diagnostics/nwd_re/session_20261127_121524_full/raw/com.nwd.setting.service.json` → `manifest.components[0]`); `onBind` devolve o `SettingManager` (`SettingService.java:122-123`); **nenhuma** checagem de chamador no pacote (`getCallingUid` etc.: 0 ocorrências em `com/nwd/setting`).
- OBS: clientes ligados com uid comum: `com.nwd.audioset` (u0a29), `com.android.launcher:smallota` (u0a37) e `com.bt.bc03` (u0a18), `SV2:34-60`.
- Descritor `com.nwd.setting.service.SettingFeature`; tx em `J/com.nwd.setting.service/.../SettingFeature.java:91-129`.

**Formato (proxy do audioset, `J/com.nwd.audioset/.../setting/service/SettingFeature.java`).**
- tx 6 `setAudioParam(int tipo, int valor)`: `writeInt`, `writeInt` (`:269-282`). tx 7 `getAudioParam(int)` → `readInt` (`:67-79`).
- tx 31 `setDspAudio(byte tipo, byte valor)`: `writeByte`, `writeByte` (`:360-372`). tx 32 `getDspAudio(byte)` → `readInt` (`:83-95`).
- Tipos de `setAudioParam` usados por apps NWD: **0 agudos, 1 médios, 2 graves** (sentido pelos logs `TREBLE/TENOR/BASS`, `L2:43460-43465`, e `McuAudioManager.java:371-390`); chamados pelo app de ajustes da NWD, `J/com.android.car.setting/.../visualframe/carsetting/AudioSetting.java:61,65,69` (reset em `:87-89` com `mcu_max_treble_tenor_bass_volume/2`), **não** pelo `audioset`, que só usa 5, 7, 12, 13, 17 em tx 6 e as bandas DSP em tx 31 (varredura de `setAudioParam(` em todos os pacotes: `com.android.car.setting` usa 0,1,2,5,7,12,13,14,17; `audioset` 5,7,12,13,17; demais pacotes só 14, 12/13/7 em `whole.machine` e 17 em `radio`). **5 preset de EQ** (0 personalizado, 1..5 presets; `:391-444`; `CommonAudioEffectFragment.java:233,240`), **7 grave pesado** (`:449-452`; reset usa `max/2`, `CommonAudioEffectFragment.java:379-382`), **12 fader** e **13 balanço** (`CommonAudioStorageFragment.java:197-199`), **17 loudness** 0/1 (`CommonAudioEffectFragment.java:218`). **14 = volume do sistema** (`McuAudioManager.java:495-497`) e 16 = volume BT: fora do escopo.
- `setDspAudio`: bandas **11..20** (`McuAudioManager.java:196`, `DspAudioManager.java:107`; UI em `CommonAudioEffectFragment.java:253-283`).
- Faixas: balanço/fader `0..mcu_max_balance_fader`, padrão **14**, centro **7** (`MCUSoundSetting.java:20-22`; OBS `L2:42054-42055`); agudos/médios/graves: máximo `mcu_max_treble_tenor_bass_volume` (centro = max/2, `AudioSetting.java:85-89`; valor não coletado), OBS atuais `7/7/10` (`L2:43461-43465`), escala 0..14 apenas INF; bandas DSP: máximo `dsp_max_eq` (padrão 6, `CommonAudioEffectFragment.java:176-179`), valores observados 2..6 (`L2:43489-43501`). **Não há clamp no serviço** (`McuAudioManager.java:490-508`): o Shell tem de limitar.

**Caminho efetivo nesta central (confirmado).** `McuAudioManager.setAudioParam` (`:490-508`) escolhe por configuração: (i) `misArmAudioIc` (`arm_ctrl_dsp`; forçado falso se `ro.product.nwd.platform=K20N`, `McuAudioManager.java:106-109`, `GP2:254`); (ii) tipo 14 = volume; (iii) **`SettingManager.isArmCtrlIc` (`arm_ctrl_ic==1`, `SettingManager.java:99,986-988`) → `SettingManager.setAudioParamArm` = `android.os.Hardware.setAudioParamArm` por reflexão (framework, **não coletado**; exceções são engolidas, `:1041-1047`) + `saveAudioParamArm` (grava `Settings.System`, `McuAudioManager.java:364-466`)**; (iv) MCU "data through" ou `AudioProtocalUtil.requestSetAudioParam` (**quadro MCU tipo 13**, `AudioProtocalUtil.java:96-103`). OBS: `misArmCtrlIc=true` em `OsAudioManager` (`L2:43380`, mesmo getter) → ramo (iii), **sem quadro MCU**. Para `setDspAudio` o ramo `arm_ctrl_ic` é igual (`DspAudioManager.java:104-134`). **Com `arm_ctrl_ic=0` o mesmo Binder viraria quadro MCU 13/1 ou 13/16-18: a guarda do ADR deve ler `arm_ctrl_ic` e recusar se não for 1.** `setGainParam` tx 8 sempre vai ao MCU (`McuAudioManager.java:510-512`): proibido.
**Persistência:** `Settings.System` `mcu_eq`, `mcu_treble`, `mcu_tenor`, `mcu_bass`, `mcu_heavy_bass`, `mcu_fader`, `mcu_balance`, `mcu_state_equal` (+ `mcu_dsp_*`) (`McuAudioManager.java:374-389,444,451,455,459,463`; nomes em `J/com.nwd.audioset/.../kernel/source/SettingTableKey.java:13-57`); reaplicados no boot (OBS `L2:43459-43501`, valores `L2:42052-42062`). Efeito sobre BT/FM: o IC de áudio é do sistema (JNI `NwdAudioICManager`, `L:36237`), então o EQ valeria para todas as fontes (INF).
**Outros caminhos que não servem:** a UI "ARM" (`audio_ic==0`, `home_horizontalActivity.java:286-293`) só emite `com.nwd.ACTION_ANDROIDEQ_CHANGE` para o `Equalizer` do **player NWD** (`J/com.nwd.android.music.ui/.../AndroidEqSet.java:35-49`), sem efeito em BT/FM; `audio_ic` não foi coletado.
**Risco:** valores extremos (graves/grave pesado altos, loudness) distorcem ou ficam altos; fader/balanço nas pontas deixam um lado mudo; como o `Hardware.setAudioParamArm` falha em silêncio, `Settings.System` pode mostrar o valor sem que o hardware o aplique (**leitura de volta não prova o efeito**).
**Reverter:** ler antes (`getAudioParam` tx 7 ou `Settings.System`) e regravar; o "padrão" da NWD é `setAudioParam(5,1)`, `(7,max/2)`, `(17,0)` (`CommonAudioEffectFragment.java:378-382`).
**Lista proibida deste Binder:** tx 28 `requestOSFactoryReset`, 8 `setGainParam`, 10 `setMute`, 39 `shortMute`, 11 `setSystemFeature`, 33 `setAmplifierSwitch`, 20/21 vídeo, 22+ callbacks e tipos 14/16 de tx 6.
**Classificação:** caminho ARM e persistência = **confirmado** (OBS `L2:43380,43459-43501`); aplicação real no som e a faixa dos tipos 0..2 = **provável/não verificado** (framework `Hardware` ausente).

### 13.6 Tabela final

| Função | Superfície | Formato | Efeito | Risco | Classificação |
|---|---|---|---|---|---|
| BT play/pausa/próx./ant. | Binder `com.bt.BTFeature` tx 23 | token + `int` 0=MA 1=MJ(pausa) 2=MD 3=ME 4=MS | AT# na UART do BC03; **sem troca de fonte, sem MCU** | fonte ≠ 0 ou mute A2DP: sem som; `bind` faz 7 consultas AT# | confirmado (args 1, 4); provável (0, 2, 3) |
| idem por broadcast | `com.nwd.ACTION_A2DP_CONTROL_COMMAND`, `extra_command` (int, camada IBC03: 1 play, 2 pausa, 3 próx., 4 ant., 5 force, padrão 0 = stop) | broadcast sem permissão | se `mcu_current_source≠0`: `ACTION_REQUEST_CHANGE_SOURCE(0)` → quadro 1/3 | escrita MCU condicional; corrida | provável; **proibido** |
| Atender / recusar / desligar | broadcast `com.nwd.bluetooth.hfp.operation` (`extra_hfp_operation` 2 / 3) ou Binder tx 14/15 | int | AT# `CE`/`CF`/`CG` + `shortMute` (mudo do amplificador, ramo ARM) | irreversível; guardar por `key_bt_state` | provável (sem chamada observada) |
| Discar | `…hfp.operation` 1 + `extra_hfp_callnum` (String) ou tx 13 | String | AT# `CW<número>` | **dado pessoal** em log; discagem acidental | provável; não recomendado |
| Sintonizar | broadcast `com.nwd.action.ACTION_SET_RADIO_FREQUENCE`, `extra_radio_frequence` (int 10 kHz) | int | `tuneStation`: chip ligado/desmutado (vol. 47); sem quadro MCU na sintonia | com fonte ≠ 4: sintonizador ligado sem som; fora da faixa → 1ª predefinida | provável |
| Seek/busca/banda/predefinida ± | Binder `RadioFeature` tx 3, 4, 5, 26 (`com.nwd.radio.service.RadioFeature`) | `int`/vazio | mesmo; `changeBand` faz `shortmute(150)` sem checar fonte (`AWFMFeature.java:1255,1258`) | idem; usa `bind` | provável |
| Rádio: AMS/INTRO/salvar predefinida | tx 6, 7, 20 | vazio / byte | **regrava predefinidas persistentes** | perda de estações | provável; **proibido** |
| Rádio: `registCallback` | tx 24 | binder | `InitFM` → **quadro MCU 3/2 autônomo** se fonte 4 | escrita MCU via serviço NWD | **confirmado** (`L2:25877-25882`); evitar |
| EQ preset / agudos-médios-graves / grave pesado / loudness | `SettingFeature` tx 6 tipos 5, 0, 1, 2, 7, 17 | `int, int` | ARM: `Hardware.setAudioParamArm` + `Settings.System mcu_*`; **sem MCU** se `arm_ctrl_ic=1` | distorção/volume alto; falha silenciosa | confirmado (caminho); provável (efeito) |
| Balanço / fader | tx 6 tipos 13, 12 | `int, int` (0..14, centro 7) | idem | lado mudo | confirmado (caminho); provável (efeito) |
| EQ de bandas DSP | tx 31 `setDspAudio` bandas 11..20 | `byte, byte` | idem | idem | provável |
| Volume/mudo | tx 6 tipo 14/16, tx 10, tx 39 | | volume do IC/mudo do sistema; mudo é recusado em ré (`McuAudioManager.java:514-524`) | fica mudo / volume alto | provável; **fora do ADR-008** |
| Trocar fonte (rádio/BT/Android) | `ACTION_REQUEST_CHANGE_SOURCE`; `ACTION_APP_IN_OUT`; (auto) `ACTION_START_ACTIVITY` | byte; ints | **quadro MCU 1/3** `[tipo, id]` | fonte presa/rádio mudo; pausa e muta o BT; `MEDIA_BUTTON` STOP | **confirmado** (`L2:25858-25859`); **proibido** |
| Teclas do painel / injeção | `ACTION_KEY_VALUE`, `ACTION_TEST_KEY`, `EMU_SEND_DATA_TO_MCU` | | quadro MCU arbitrário | | **proibido** (§9) |

### 13.7 Recomendação para o ADR-008 (menor risco primeiro)

Premissas a registrar: (1) todos os itens **escrevem em hardware por serviço NWD** (módulo BT, IC de áudio, sintonizador), nenhum monta quadro MCU; (2) **nenhum** envia comando de fonte; (3) cada superfície é sem permissão e sem checagem de chamador, portanto o ADR precisa de **lista de permissão no `NwdTxGuard`** (descritor + tx + tipos), não de confiança no serviço.

1. **BT música (aceitável):** só `BTFeature` tx 23. Observados em log (args **1** pausa e **4** iniciar): aceitáveis já; args **0, 2, 3** (alternar, próxima, anterior) só **depois da validação (a)** abaixo, pois o AT# `MA`/`MD`/`ME` ainda não foi visto no módulo; `4` apenas se `isBTMusicPlaying()` falso. Guardas: `mcu_current_source==0`, `mcu_state==1`, sem ré (`mcu_backcar_state==0`), `key_bt_state!=5`, `key_bt_a2dp_state>=2`; intervalo ≥ 300 ms; sem `ACTION_A2DP_CONTROL_COMMAND`. Registrar: o `bind` faz 7 consultas AT#.
2. **Equalizador (aceitável com guarda):** `SettingFeature` tx 6 só com tipos `{0,1,2,5,7,12,13,17}` (0/1/2 são chamados por `com.android.car.setting`, `AudioSetting.java:61,65,69`; 5/7/12/13/17 também pelo `audioset`) e tx 31 só com `11..20`; **recusar se `arm_ctrl_ic!=1`**; limitar valores (0..14; DSP 0..`dsp_max_eq`); ler e guardar o estado antes (reversão); proibir o restante (13.5). Leitura-de-volta por `Settings.System` não prova efeito: exigir teste auditivo.
3. **Rádio (condicional):** sintonia por `ACTION_SET_RADIO_FREQUENCE` (sem `bind`) e seek/banda/predefinida por tx 3/4/5/26, **só** com `mcu_current_source==4`; nunca `registCallback`, AMS/INTRO/save. **Bloqueio antes de aceitar:** testar se o Shell em primeiro plano derruba a fonte 4 (13.1(a)); sem isso o "rádio dentro do Shell" pode ficar mudo.
4. **Atender/desligar (condicional):** broadcast `hfp.operation` 2/3 com guarda de `key_bt_state`. Discar: **não**, até haver decisão de privacidade (§12.6.3).
5. **Fora do ADR-008:** troca de fonte (qualquer via), volume/mudo, `registCallback`, teclas/EMU, `setGainParam`, `requestOSFactoryReset`. Se o usuário exigir entrar no rádio pelo Shell, abrir a Activity NWD (13.1) em vez de emitir broadcast de fonte, e tratar como ADR separado.

**Validação sugerida (online, somente leitura, ordem de custo):** (a) com o app NWD de BT music, apertar anterior/próxima/alternar e conferir os `requestPlayControl` no logcat (fecha `MA`/`MD`/`ME`); (b) `settings get system arm_ctrl_ic`/`audio_ic`/`mcu_current_source`; (c) abrir o rádio NWD, depois trazer o Shell, e observar `requestChangeSource`/`mcu_current_source` (fecha 13.1(a)); (d) um ciclo real de chamada para fechar 13.3; (e) coletar `/system/framework/*nwd*` (`Hardware`, `NwdFmManager`).

### 13.8 Correções a §12 e lacunas

- **§12.1 item "Numeração de `playControl`: conflito"** → resolvido em 13.2 (duas camadas; OBS para `MJ` e `MS`).
- **§12.2 "a sintonia … não toca o MCU"** continua valendo para a sintonia, mas **o `InitFM` escreve quadro 3/2** e a troca de fonte para rádio é MCU (OBS `L2:25877-25882`). **"OBS: … o rádio não foi usado"** (fim de §12.2) está **errado**: a fonte rádio foi selecionada em `L2:25858` e `L2:27559`. A linha "Sintonizar/seek/predefinida" de §12.5 ("sem quadro MCU no APK") deve ser lida com esta ressalva.
- **§12.1 "ACTION_A2DP_CONTROL_COMMAND … proibido"** mantido; acrescenta-se que sem troca de fonte (fonte já 0) o quadro não sai, mas a corrida e o desvio do Binder tornam o Binder preferível.
- **Lacunas:** `Hardware.setAudioParamArm`, `NwdFmManager`, `NwdAudioICManager` (framework) não coletados: efeito real do EQ e do FM não verificado; valores de `arm_ctrl_ic`, `audio_ic`, `arm_ctrl_fxp` e estado do `BTService` não coletados; MA/MD/ME sem OBS; retorno do Shell após fonte 4 sem OBS; nenhuma chamada telefônica nos logs.

## 14. Computador de bordo e dados do carro (analisador CAN ativo, quadros, caminhos de leitura)

Análise de 2026-11-29, **somente leitura e offline** (nada foi enviado à central; ADB não usado). Escopo: o que a caixa CAN pode entregar de computador de bordo, rotação, temperatura do motor, combustível etc., e como o Shell poderia ler **sem escrever**.

**Classificação** (pedido do usuário): **confirmado** = fato de arquivo (código lido ou linha de log citada); **provável** = decorre de confirmados mas falta o dado cru; **não verificado** = depende de coleta que não existe. Mantêm-se as tags OBS/EST/INF/PEND do §0.
**Localizadores novos.** `JC/<arq>:<linha>` = `J/com.nwd.can.setting/sources/com/nwd/can/<arq>:<linha>`. `L27:<n>` = `diagnostics/session_20261127_182421/nwd/logcat.txt` (linha n). `L29:<n>` = `diagnostics/session_20261129_122525/nwd/logcat.txt`. `UC:<n>` = `diagnostics/session_20261127_175531/vendor_files/nwdappconfig/app/UartConfig.ini`. Offset de dado `d<k>` = índice `3+k` do quadro `[FD|FC][len][tipo][d0][d1]…[soma]` (`JC/service/protocal/raise/RaiseCanProtocalFD.java:59-69,94-96`: `getProtocalStartOffset()=3`, `len=total-1`); `LE16/BE16` = inteiro de 16 bits (`JC/sdk/util/JavaDecode.java:9-21`: flag `true` = little-endian, `false` = big-endian).

### 14.1 Resumo e correções

1. **Evidência forte de que o analisador ativo NÃO é HiWorld**, ao contrário de `STATUS.md:158`, ADR-007 e §12 (linhas 268/406/417). Todo quadro TX da caixa é `FD…` (cabeçalho Raise/Luzhen/Simple-FD). `peugeot/hiworld` usa `HIWORLD_5AA5` (`JC/service/impl/carcase/peugeot/hiworld/CanManager.java:483`; `SOF=5A A5`, `JC/service/protocal/hiworld/HWCanProtocal5AA5.java:14-15`) e não poderia ter emitido `FD`. O quadro periódico `FD 06 A7 05 00 00 B2` coincide byte a byte com `requestCarTypeSetting(b=5, b2=0)` do carcase **`peugeot/raise`** (`JC/service/impl/carcase/peugeot/raise/CanProtocalUtil.java:393-401`) e do **`peugeot_3008/raise`** (`.../peugeot_3008/raise/CanManager.java:93,304`, tipo fixo `5`). **Classificação: provável** (só há TX; falta o JSON de configuração).
2. **A caixa fala um protocolo "comum" (provável: Raise tipo `0x7D`)**: o log (confirmado) mostra `openCamera4TurnLight` alternando a cada 0,4 s, e esse método só é chamado, no ramo Peugeot, por `CommonProtocalManager.onGetLightSignal` (§14.3). Que o protocolo comum seja o **Raise `0x7D`** (e não o comum do HiWorld, que também passa por `CommonProtocalManager`) apoia-se só na inferência do TX `FD` (§14.2). Esse protocolo comum preenche **no `CarInfo`** rotação, temperatura do líquido, consumo instantâneo/médio, odômetro, Trip A/B, velocidade, cintos, freio de mão, ACC e portas (§14.4-A). A caixa entregou **ACC=1 e temperatura externa** (STATUS.md:180) e o `-40` de `mCoolantTemp` só é produzível por `byte-40` com byte 0 nesse mesmo código. Logo, **o canal existe; o que falta provar é se a caixa envia rotação/consumo** (não observado).
3. **TripInfo (consumo/autonomia/Trip A/B do PSA, tipos `0x33-0x35`) fica só na UI interna** (confirmado de novo: `JC/service/impl/carcase/peugeot/raise/CanManager.java:304-307`; nenhuma classe de `sdk/`, `service/abs/` ou `service/outer/` menciona `TripInfo`). Mas o **mesmo conteúdo (consumo, média, autonomia, Trip A/B) existe também no `CarInfo`** pelo caminho comum (sub-tipos 3, 4, 7), que chega ao Shell por tx 17/27. O `NwdCarInfoParser` **já lê** esses campos do Parcel e **os descarta** (`android/.../NwdCarInfoParser.java:16-44,172-209`).
4. **Capô:** o `peugeot/raise` e o comum Raise preenchem `mFrontCover` (`raise/CanProtocalUtil.java:1058`; `RaiseCommonCanProtocalUtil.java:290`). A frase "capô não monitorado (HiWorld)" (STATUS.md:123, ADR-007) só vale se o analisador for HiWorld: **reclassificar o capô como "não verificado, provável disponível"** e testar abrindo o capô (§14.7).
5. **Correção a §4.3:** "o tipo `0xA7` não consta em `ProtocalConst` de `peugeot/luzhen`" é verdade, mas `0xA7` é `REQ_CARTYPE_SETTING` em `peugeot/raise`, `peugeot/oudi` e `peugeot_3008/raise` (`.../peugeot/raise/ProtocalConst.java:16`). O quadro periódico **não é "sem dono"**.
6. **Nenhum byte RX da caixa existe em log** (confirmado, §14.3). Toda afirmação sobre o que a caixa envia é indireta (ACK `FF` e efeitos colaterais).
7. **Há dois objetos `CarInfo` independentes, publicados de forma intercalada** (confirmado): o do carcase (`static mCarInfo`, `JC/service/impl/carcase/peugeot/raise/CanProtocalUtil.java:44`; só recebe `mstrOuttemp`, `:4455`) vai por `AbsSender.showCarInfo` (`AbsSender.java:501`, chamado em `peugeot/raise/CanManager.java:204-206`); o do protocolo comum (`RaiseCommonCanProtocalUtil.java:39,53`, instância própria) vai por `showCarInfo4CommonData` (`AbsSender.java:582`). Ambos são comparados com o **único** `AbsSender.mCarInfo` (`:559-560`, `:611-614`), então **cada quadro 0x36 e cada quadro 0x7D publica um `CarInfo` diferente**: o do carcase com todo o resto no valor inicial (`mCoolantTemp=0`, `mAccStatus=0`, `mEngineSpeed=-1`…) e o comum com o que já chegou. Só velocidade, rotação e odômetro são mesclados entre os dois (`mCom*`, `AbsSender.java:518-529`). **Consequência para o Shell:** um campo voltando ao valor inicial **não** significa que o valor foi zerado.

### 14.2 Como o analisador Peugeot é escolhido e qual está ativo

**Cadeia de escolha (confirmado, EST):**
1. `UartConfig.ini` só define porta e velocidade: `key_can_uart=/dev/ttyS4` (`UC:70`), `key_can_uart_bitrate=38400` (`UC:71`), `key_tmps_uart=/dev/ttyS5` (`UC:62`), caminhos de arquivos CAN `mcu_can_path`/`app_can_path` (`UC:86,89`). **Não há chave de fornecedor/carcase.**
2. A classe do carcase vem de `CanConfig.canManagerClassName` (`JC/service/abs/AbsCanFactory.java:139-182`), lida, em ordem, de: (a) `<ro.nwd.internal.path>/canconfig.xml` (= `/mnt/media_rw/sdcard`, `getprop.txt` das sessões 27 e 29) e `<ro.nwd.config.path>/app/canconfig.xml` (= `/nwdappconfig`) (`JC/service/util/XmlUtil.java:36,40`; `J/com.nwd.can.setting/sources/com/android/utils/utils/NwdConfigUtils.java:11-17`; o backup `nwdappconfig/app` **não tem** `canconfig.xml`, só `CanRuleConfig.xml` e `CanVoiceCommand.xml`); (b) `Settings.System` `can_config_app_cartype_json` (JSON `CanConfig`, `JC/sdk/util/CanConfigUtil.java:179-194`; chave em `JC/sdk/data/define/CanSettingTableKey.java:83`); (c) padrão `...carcase.wellcome.impl.WellcomeManager` (`JC/sdk/data/define/CanConfig.java:20`). Chaves auxiliares: `can_carversion_key` (`CanSettingTableKey.java:77`), `can_current_car_mode` (`:87`).
3. O protocolo de fio vem do carcase: `getCanProducer().getProtocalProducer()` (`AbsCanFactory.java:262-269`). Peugeot: `raise`=`RAISE_FD` 19200 (`.../peugeot/raise/CanManager.java:730-731`), `oudi`=`RAISE_FD` 19200 (`.../oudi/CanManager.java:294-295`), `peugeot_3008/raise`=`RAISE_FD` 19200 (`.../peugeot_3008/raise/CanManager.java:218-219`), `hiworld`=`HIWORLD_5AA5` 38400 (`:482-483`), `binary`/`simple`/`luzhen`/`xinbas` = `*_2E` 38400. A velocidade da UART é a **do protocolo** (`DataHandler.java:364-366`), não a do `UartConfig` (38400 vs 19200 para Raise: **não verificado qual vale no hardware**).
4. **Nenhum dos três locais acima foi coletado** (`can_config_app_cartype_json`, `canconfig.xml` e `can_carversion_key` vivem em `/data`, fora do backup de 12 partições: `backups/session_20261127_175531`). **Por isso a escolha é inferida, não lida.**

**Discriminação por TX observado (INF, provável):**

| Observado (L27) | Casa com | Não casa com |
|---|---|---|
| Cabeçalho `FD` em todos os TX (`L27:38784` e demais) | família FD: `peugeot/raise`, `oudi`, `3008/raise` (e `luzhen`/`simple` FD de outras marcas) | `hiworld` (`5A A5`), `*_2E` (`2E`) |
| `FD 06 A7 05 00 00 B2` a cada 5,0 s (263 vezes; `L27:38784` a `54447`; thread `can_req_data`, tid 8513) | `peugeot/raise` (`b=carType 5`, `b2=carVersion 0`, `raise/CanProtocalUtil.java:393-401`; carType 5 = chaves `*_KEEP`, `raise/ProtocalConst.java:150`; versão 0 = chave sem sufixo `_l/_m/_h`, `:168-176`) e `3008/raise` (tipo fixo 5) | `oudi` (`b2` fixo `2`, `oudi/CanProtocalUtil.java:279`) |
| Período 5 s | `CanReqDataManager.notifyCarType` reenvia a cada `mCarTypeTime*1000` ms (`JC/service/impl/manager/CanReqDataManager.java:214-224`; `can_app_set_cartype_time_key`; `CanRuleConfig.xml:27` traz `cartype_time_settings="255"` = inválido) | |
| `FD 04 8F 29` e `FD 04 8F 38` (21 e 5 vezes) | `REQ_HOST_SETTING=0x8F` (`raise/CanProtocalUtil.java:790-800`) | |
| `FD 07 09 0D 00 00 00` e `FD 05 09 0F 05` | tipo `0x09`: **não** consta em `peugeot/raise/ProtocalConst`; origem **não identificada** (`JC/service/impl/manager/CanMcuGainManager.java:132,177` usa `mSettingType=9` para ganho/AMP, mas a ligação com este quadro **não foi verificada**) | |

**Resta ambíguo:** `peugeot/raise` × `peugeot_3008/raise` (mesmo TX). Diferem em RX: o 3008 só aceita `{2,8,41,33,39,51,52,53,54,56}` (`.../peugeot_3008/raise/ProtocalConst.java:30`) contra 28 tipos do `peugeot/raise` (`.../peugeot/raise/ProtocalConst.java:65`). Para a **leitura do computador de bordo não importa**: os dois decodificam `0x33-0x35` com os mesmos offsets (`raise/CanProtocalUtil.java:4551-4627` e `3008/raise/CanProtocalUtil.java:815-870`; o 3008 não decodifica hora nem `mInstantSpeed`). Para o **capô/diagnóstico/alertas** importa. Fecha-se lendo `can_config_app_cartype_json` (§14.7-A).

### 14.3 Quadros RX da caixa vistos nos logs

**Fato central (confirmado):** a caixa CAN **não tem nenhum byte RX em log**. `UartCommunication.readData` não loga (§4.3); `DataHandler.distribution` só imprime o quadro com `CanLog.print`, que é **silencioso** (`sPrintLog` vem de `Settings.System canapp_debug`, padrão 0: `JC/service/util/CanLog.java:19-27,52,79-85`; `DataHandler.java:266`). O único RX impresso é o byte avulso rejeitado por `checkCompleteProtocal==-2` (`J/com.nwd.can.setting/sources/com/android/utils/uart/UartWorker.java:69-75`): `FE` (1 byte), em `L27:52580-52582` (18:25:16, junto do início da ré) e em `diagnostics/session_20261129_122525/radio_102_3/nwd/logcat.txt:39598`. `0xFE` não é cabeçalho FD/FC (`RaiseCanProtocalFD.java:11-12,31-33`): **ruído ou quadro desalinhado**, sem significado inventado.

**Contador indireto (confirmado):** cada quadro recebido, aceito **ou descartado**, gera um ACK `FF` impresso como `nwdapp_UartCommunication: FF` (`DataHandler.java:287,303,315`; `getIsWriteACK()=true` em `RaiseCanProtocalFD.java:84-86`; `writeACK2CanBox`, `AbsCanManager.java:277-282`). Logo `#FF` = nº de quadros RX (inclusive os que o analisador ignora).

| Janela (arquivo) | `FF` (RX) | Cadência | O que acompanha (log) | Leitura |
|---|---|---|---|---|
| 11-27 18:02:42 a 18:24 (`L27:40365-52425`; estado do motor **não registrado**) | 32 em ~22 min | esparso (13 no minuto 18:21) | nada | caixa **quieta** quando nada muda; **sem fluxo periódico** nessa janela |
| 11-27 18:25:15,002 a 18:25:23,189 (`L27:52426-52875`) | **82 em 8,2 s** | ≈10 Hz | `RadarViewNew: showBackCarView` (`L27:52493,52507`); `FD 04 8F 29` TX em `L27:52865` | rajada durante a ré (radar/câmera): **provável** quadros `0x32/0x31` (`raise/CanProtocalUtil.java:207-214`) |
| 11-27 18:31–18:41 (arquivo `logcat_184209_porta_malas.txt`) | pares de 2 `FF` a 0,2-1,0 s, ~30-40 s entre pares (18:34:02, 18:34:32, 18:35:12, 18:35:50) | evento | nomes dos arquivos (`volante_*`, `porta_*`) coincidem em ordem com os pares | cada ação (volante, porta, farol) produz **2 quadros** (aperta/solta): **provável**, associação só temporal |
| 11-29 12:16:31 a 12:18:36 (`L29:37756-38959`) | 313 em 126 s | **2,5 Hz constante** (25 por 10 s) | `CarCameraManager: openCamera4TurnLight:true:false` (142×) e `false:false` (143×), alternando a cada 0,4 s (`L29:37757-37771`); `can_gps_speed_range not found!` após cada quadro | **pisca ligado** (confirmado pelo log; o NWD decodificou `z=esquerda`, `z2=direita`; o lado físico **não foi verificado**) |
| 11-29 12:19:31-33 (`L29`, 24 `FF` em 3 s) | 24 | ≈8 Hz | | rajada tipo ré (**provável**) |

**Mapeamento quadro→efeito (confirmado por código):** pisca = `RaiseCommonCanProtocalUtil.responseBasicInfo` caso 1 (`.../protocal/raise/RaiseCommonCanProtocalUtil.java:248-263`) → `CommonProtocalCallback.onGetLightSignal` → `CommonProtocalManager.java:111-115` → `CarCameraManager.openCamera4TurnLight` (log em `CarCameraManager.java:1386`). No ramo Peugeot não há outro chamador (`grep openCamera4TurnLight` só acha `CommonProtocalManager` e carcases `proton`). `RaiseCanProtocalFD.isCommonData` (`:124-127`) devolve verdadeiro para o **tipo `0x7D` ou `0x7E`** (índice 2 do quadro); `0x7E` não tem tratamento em `receiveData` (`RaiseCommonCanProtocalUtil.java:431-443`): **descartado em silêncio**. **Conclusão (provável):** a caixa envia quadros `FD len 7D 01 <bits>` na cadência do pisca.

**Ciclo de decisão por quadro RX** (`AbsCanManager.responseDataFilter`, `JC/service/abs/AbsCanManager.java:206-230`; `DataHandler.java:265-316`): 1º `0x2E 0x69` = atualização de caixa; 2º tipo `0x7D/0x7E` = comum (`filtro 3`, vai a `CommonProtocalManager.receiveCanData`, `:303-306`); 3º tipo na lista `responseDataTypes` do carcase = tratado (`filtro 1`, `carcase.receive`); 4º **qualquer outro tipo = descartado** (`filtro 0`; só vira linha no `LogView`). Lista do `peugeot/raise`: `1,2,33,34,41,49,50,51,39,52,53,54,79,56,58,64,59,63,61,65,84,57,55,85,86,127,67,78`. **Sim: há quadros RX que o analisador descarta** (tudo fora dessa lista e de `0x7D`); como não há bytes, **não se sabe quais tipos chegam** (não verificado).

### 14.4 Decodificação por analisador

**A) Protocolo comum Raise, tipo `0x7D`, sub-tipo = `d0`** (`RaiseCommonCanProtocalUtil.java:206-366`; vai ao **`CarInfo`** → `AbsSender.showCarInfo4CommonData`, `JC/service/abs/AbsSender.java:582-624`). Divisão `/N` é **inteira** (`beiqi_ec/raise/CanProtocalUtil$$ExternalSyntheticOutline0.java`: `int/int`), então valores com decimais perdem a parte fracionária (**provável**; unidades não declaradas no código):

| sub (`d0`) | Campo `CarInfo` | Offsets/escala | Linhas |
|---|---|---|---|
| `1` | `mLeftTurnSignal`/`mRightTurnSignal`/`mHazardWarningSignal` | `d1` bit4=esq., bit3=dir.; ambos=pisca-alerta | `:248-263` |
| `2` | `mRainWipwerLevel` | `d1 & 7` | `:264-266` |
| `3` | `mInstantanSpeed`, `mEquallySpeed`, `mSpeedUnit` | `d1-2` LE16 `/100`; `d3-4` LE16 `/100`; `d5` | `:267-272` |
| `4` | `mDrivingMile`, `mCanDriverMileage`, `mTRIPAMile`, `mTRIPBMile` | `d1-3` LE24 (cru); `d4-5` LE16 `/10`; `d6-8` LE24 `/10`; `d9-11` LE24 `/10` | `:274-280` |
| `5` | `DoorInfo` (portas, **capô**) | `d1` bits 7=FR, 6=FL, 5=BR, 4=BL, 3=porta-malas, 2=capô | `:282-294` |
| `6` | `mSafetyBelt`, `mFrontRightSafetyBelt`, `mAccStatus`, `mBigLamps`, `mHandbrake`, `mGear` | `d1` bits 5,4,3,2,0; `d2`=código de marcha (`getGear`, `:401-423`) | `:295-304` |
| `7` | `mInstantanOil`, `mAverageOil`, `mOilConsumptionUnit` | `d1-2` LE16 `/10`; `d3-4` LE16 `/10`; `d5` | `:305-311` |
| `8` | ângulo do volante | `d1-2` LE16 com sinal | `:312-321` |
| `9` | `mWaterTemp`, `mstrOuttemp`, `mCoolantTemp` | `d1`-40; `d2`-40 (texto `"NN℃"`); `d3`-40 | `:322-328` |
| `10` | `mEngineSpeed` (rpm) | `d1-2` LE16 `/4` | `:329-333` |
| `11` | `mBatteryVoltage` | `d1-2` LE16 `/1000` (inteiro: volts inteiros) | `:334-338` |
| `12`/`13` | pulsos de pneu / travas e teto solar | | `:339-361` |
| `0x80`,`0x8F`,`0xF0`,`0xF1` | tecla do painel, versão da caixa (texto), central | | `:210-246` |

**B) `peugeot/raise` (tipos específicos PSA)**, decodificados em `.../peugeot/raise/CanProtocalUtil.java` (despacho `:164-266`):

| Tipo | Conteúdo | Offsets/escala | Destino | Linhas |
|---|---|---|---|---|
| `0x33` (51) TripInfo p.0 | consumo instantâneo, autonomia, distância, hora, velocidade | `d0-1` BE16 `/10` (>300 → -1) = `mInstantOilConsumption`; `d2-3` BE16 (>2000 → -1) = `mCanDriverMileage`; `d4-5` BE16 (>6000 → -1) = `mDistanceMileage`; `d6,d7,d8` = h:m:s (`0xFF`="--") em `mStartStopTime`; `d9-10` BE16 `/100` = `mInstantSpeed` | **só UI** (`onGetTripInfo`, `CanManager.java:304-307`) | `:4551-4593` |
| `0x34` (52) Trip A | consumo médio, velocidade média, distância | `d0-1` BE16 `/10` (>300 → -1); `d2-3` BE16 (>250 → -1); `d4-5` BE16 (>9999 → -1) | só UI | `:4594-4610` |
| `0x35` (53) Trip B | idem | idem | só UI | `:4611-4627` |
| `0x36` (54) temp. externa | `mstrOuttemp` | `d0`: bit7=sinal (valor `-(d0&127)`), senão `d0&127`, inteiro, `"NN℃"` | **`CarInfo`** (`showCarInfo`, `CanManager.java:204-206`) | `:4444-4457` |
| `0x38` (56) corpo | portas **e capô**, configurações | `d0` bits 7=FL, 6=FR, 5=BL, 4=BR, 3=porta-malas, 2=capô | `DoorInfo`, `CentralState` | `:1049-1108` |
| `0x37` (55) / `0x3A` (58) | alertas e diagnóstico PSA (mapas `mWarningMap`/`mDiagnosticInfoMap`) | | UI e popup (`AppStartHelper.startCanApp("feature_diagnosis_settings")`, `CanManager.java:296-301`) | `:53-170`, `:4368`, `:4632` |
| `0x3D`(61)/`0x3B`(59)/`0x3F`(63) | velocidade de cruzeiro/memória | | UI | `:4513-4546` |

Nenhum tipo do `peugeot/raise` preenche `mEngineSpeed`, `mCoolantTemp`, `mOilSurplus` (nível), `mOilLowWarning` nem `mDrivingMile` no `CarInfo`: **só o caminho comum (A)** o faz. O nível de combustível não é setado por **nenhum** analisador Peugeot (`grep mOilSurplus =` só acha VW/Audi/Renault).

**C) Alternativos** (só relevantes se a configuração real for outra; todos preenchem **só** `mstrOuttemp` no `CarInfo`, exceto `binary`):
- `peugeot/hiworld` (5AA5): TripInfo nos tipos `0x13/0x14/0x15` (19/20/21): `0x13` = `d0-1` BE16 `/10` (consumo instantâneo) e `d2-3` BE16 (autonomia); `0x14/0x15` = `d0-1` BE16 `/10` (consumo médio), byte `d3` (velocidade média, `0xFF` inválido), `d4-5` BE16 (distância) (`.../hiworld/CanProtocalUtil.java:1329-1384`); temp. externa vem do quadro de A/C `d11*0,5-40` (`:1037-1042`); **não** tem rpm. Comum HiWorld: tipos `0x1A/0xD7/0x5E` (`HWCanProtocal5AA5.java:141-144`, não lido em detalhe).
- `peugeot/binary` (2E): **único** com `mInstantanSpeed`/`mEngineSpeed` direto no `CarInfo` (`.../binary/CanProtocalUtil.java:446-448`; tipos `IND_CAR_SPEED_INFO=22`, `IND_ENGINE_SPEED_INFO=23`, `ProtocalConst.java:41,50`). Hipótese descartada pelos TX (`FD`).
- `oudi`, `simple`, `luzhen`, `xinbas`: TripInfo só UI; temp. externa em `CarInfo`.

### 14.5 Caminhos de leitura para o Shell (somente leitura)

| # | Caminho | O que entrega | Veredito |
|---|---|---|---|
| a | `ICanRemote4OuterFeature` tx 17/27 (`addCarInfoCallBack`/`addCanCarInfoCallBack`), já na lista de permissão (ADR-006) | `CarInfo` completo (Parcel de ~100 campos). Com tx 27 registrado, `isNewCanCarInfo()` (`AbsFeature.java:213-216`) faz o serviço enviar o objeto (`CanRemote4AppFeature.java:58-87`, `onDistributeCarInfo`); sem ele, bytes legados `0x6E 0x02…` por `onDistributeCanData` (`:89-196`) | **confirmado** como canal (e, por inferência do log, **não suprimido**: o código alcança `can_gps_speed_range` depois de ler `can_config_obd_speed`, `can_config_speed` e `can_config_speed_source` com `getIntValue` sem padrão, que registra `"X not found!"` quando a chave falta, `CanSettingTableKey.java:180-186`; nenhuma dessas três aparece como ausente em L27/L29, então as chaves existem e as duas flags de OBD não valem 1); **só emite quando o `CarInfo` muda** (`CarInfo.isEquals`, `AbsSender.java:610-614`) e **não** quando `can_config_obd_speed==1` ou `can_config_speed==1` (o caminho comum retorna antes, `:591-593`) |
| b | `TripInfo` | só `responseTripInfo` → UI | **sem caminho remoto** (confirmado) |
| c | `onDistributeCanData` com tipos além de 3 | `handleData` roteia `bArr[1]` = 1 A/C, 2 CarInfo, 3 portas, 4 radar, 6, 7, 10, 11; `bArr[0]!=0x6E` vai a `addCanDataCallBack` (`CanRemote4AppFeature.java:100-130,132-197`). **Todos os `distribution(byte[])` do serviço são saídas de `RemoteProtocalPack`** (greps em `AbsSender`, `CarCameraManager`, `CommonProtocalManager`); **o quadro FD cru não é encaminhado** | **não há bytes crus pelo Binder** (confirmado) |
| d | Broadcast/Settings/ContentProvider de computador de bordo | `Settings.System` só traz configuração (`can_*`); nenhum broadcast de consumo/rpm no catálogo; `can_door_show_state`/`ACTION_CAN_DOOR_STATE_CHANGE` são estado de tela (§4.3) | **não encontrado** |
| e | logcat com quadros crus | só com `canapp_debug=1` (`CanLog.java:19-27`; `DataHandler.java:266`) | **exige escrita em `Settings.System`**: fora do somente-leitura, precisa de autorização/ADR (§14.7-E). Nada grava `canapp_debug` em nenhum APK NWD (grep) |
| f | `LogView` (tela de depuração da NWD) mostra hex por categoria (`DataHandler.printLog`, `:668-677,740-745`) | quadros RX com a categoria (`getDataCategory`, `raise/CanManager.java:736-775`) e os descartados (filtro 0) | abre-se pelo botão `btn_debug` em `CanFactoryActivity.java:1008` e pelo diálogo de falha de `CanHelpActivity.java:251`. **Ação do usuário na UI da NWD**, sem comando nosso; **risco:** a mesma tela tem botões que alteram tipo de dispositivo (`onDeviceTypeChanged`, `:1000-1003`), então só pressionar `btn_debug` (**não verificado** se pede senha) |
| g | `ACTION_CAN_DEBUG_CMD` | injeta quadro falso em `distribution` (`DataHandler.java:88-121`) | **superfície de escrita: PROIBIDO** (contaminaria o `CarInfo` com dado falso) |

**(b) A caixa envia rpm/temperatura do motor?** **Não verificado, e sem dado cru.** Indícios: (1) o caminho comum existe e chega (pisca, ACC); (2) `rpm=-1` é o valor **inicial** do `CarInfo` (`JC/sdk/data/CarInfo.java:202`), então rpm=-1 significa "o sub-tipo 10 nunca chegou"; (3) `mCoolantTemp` não tem valor inicial (float 0) e só é gravado por `byte-40` (`:324-326`). **Leitura mais simples do "clt=-40/0" do STATUS.md:181 (provável):** são os **dois objetos `CarInfo` alternando** (item 7 de 14.1): o comum com `-40` (sub-tipo 9 chegou com o byte do líquido = 0) e o do carcase com `0` (nunca preenchido). Alternativa: `-40`/`0` serem `mCoolantTemp`/`mWaterTemp` do mesmo objeto (o dado cru e a ordem de chegada não foram guardados); (4) ACC=1 só é gravado pelo sub-tipo 6 (`:300`): se o ACC=1 veio do `CarInfo`, o sub-tipo 6 chegou (cintos, freio de mão, marcha vêm juntos). **A caixa parece mandar o quadro de temperatura (com o líquido zerado) e não mandar o de rotação.** Isto é coerente com uma caixa Raise genérica que só preenche o que o carro expõe no barramento ligado a ela (não verificado qual).

### 14.6 Alternativas se a caixa não enviar (OBD e reconstrução)

**OBD ELM327 (padrão SAE J1979 / ISO 15031-5), já no repositório:** PIDs `0x04,0x05,0x0C,0x0D,0x0F,0x10,0x11,0x2F,0x42,0x46` (`android/.../Obd2Decoder.java:40-49`; `toolkit/obd_elm.py:29-31`; lista de comandos permitida `ALLOWED_COMMANDS`, `:30`): carga, temp. do líquido (`A-40`), rpm (`(256A+B)/4`), velocidade, temp. de admissão, **MAF** (`(256A+B)/100` g/s), TPS, **nível de combustível** (`A*100/255`), tensão do módulo, temp. externa. **Tudo padrão.** Não é padrão: consumo instantâneo/médio, autonomia e Trip A/B **do painel PSA**, que são calculados no BSI/painel e circulam em quadros proprietários do barramento do carro (a própria caixa Raise os decodifica, `0x33-0x35`). Não há PID padrão; identificadores/DIDs PSA **não estão no repositório e não devem ser inventados**.

**Reconstruir o computador de bordo no Shell a partir de OBD padrão (estimativa, rotular como tal):**
- **Distância** = integral de `v` (PID `0x0D`, inteiro km/h; amostrar ≥1 Hz) **ou** GPS; **tempo** = soma dos intervalos; **velocidade média** = distância/tempo (o PSA pode contar só tempo em movimento: **não verificado**).
- **Consumo instantâneo:** `L/h = MAF[g/s]*3600 / (AFR*ρ)`. **Só vale para gasolina estequiométrica** (AFR≈14,7; ρ≈0,72-0,76 kg/L, valores de engenharia gerais, **não verificados nesta sessão**). `L/100 km = (L/h)/v*100` (indefinido parado: mostrar L/h). **Flex:** AFR depende da mistura (o resultado erra); **diesel:** funciona em mistura pobre, a fórmula por MAF **não vale**: usar taxa de combustível do motor (PID `0x5E`, `L/h=(256A+B)/20`, SAE J1979:2012, **só se a ECU declarar suporte**). O repositório **não registra o motor do carro**: **não verificado**.
- **Consumo médio** = soma de litros/soma de km desde o último "zerar" (estado **do Shell**, não do carro; não lê nem zera o Trip do PSA).
- **Autonomia** = (`0x2F` × capacidade do tanque) / consumo médio recente. **A capacidade do tanque não está no repositório** (pedir ao usuário; não inventar). Nível PID `0x2F` muitas vezes é lento/oscilante.
- **Fontes:** SAE J1979 / ISO 15031-5 (tabela de PIDs; resumo público em en.wikipedia.org/wiki/OBD-II_PIDs, **não consultado** aqui; fórmulas dos PIDs implementados conferem com `Obd2Decoder.java`).
- **PIDs suportados:** medir primeiro `0100/0120/0140/0160` (bitmaps); o `obd_elm.py` só permite `01xx` dos PIDs conhecidos (`:29-31`).

**"Reconstruir e interpretar o CAN" (rota do usuário):** duas variantes, **nenhuma disponível hoje**:
1. **Pelo que a NWD já decodifica** (preferida): obter o `CarInfo` completo (§14.5-a), os campos já saem interpretados (rpm/consumo/Trip) sem tocar no CAN. Falta só **provar que a caixa os envia** (§14.7).
2. **Sniffer passivo no barramento do carro** (OBD pinos CAN, ELM327 em modo monitor `ATMA`/`STMA`, ou transceiver externo em modo "listen only"): exigiria (i) **ADR novo** (modo monitor não está em `ALLOWED_COMMANDS`, `obd_elm.py:30`); (ii) saber **qual barramento e taxa** (o esquema elétrico do 308 e a topologia do gateway **não estão no repositório**: **não verificado**; o OBD do PSA pode ou não expor o barramento onde o painel publica o trip); (iii) correlação manual quadro↔painel. Não recomendado antes de 14.7.

### 14.7 Plano de captura em campo (SOMENTE LEITURA)

**Pré-requisito comum:** o usuário religa o ADB Wi-Fi; só comandos de leitura (`settings get`, `dumpsys`, `logcat -d`), nunca `settings put`/`setprop`/`am broadcast`/`input`. Com **motor ligado e carro andando**, em local seguro e com um passageiro anotando o painel.

**A. Fechar o analisador ativo (rápido, parado):** com os scripts `10_observe_nwd`/`settings get system` (padrão já usado): `can_config_app_cartype_json` (contém `canManagerClassName`, `carVersionKey`, `canUartBitrate`), `can_carversion_key`, `can_current_car_mode`, `can_app_set_cartype_time_key`, `can_config_speed_source`, `can_config_speed`, `can_config_obd_speed`, `can_gps_speed_range`. **Resultado esperado:** classe `...carcase.peugeot.raise.CanManager` (ou `peugeot_3008.raise`/`oudi`/outra). Também: `ls` do armazenamento interno por `canconfig.xml` (somente listagem). **Fecha 14.2 e o capô.**

**B. Dump cru do `CarInfo` (o passo que fecha a pergunta rpm/consumo):** com o provider `nwd_can` (tx 17/27, já permitido), registrar **todos** os campos do Parcel (hoje `NwdCarInfoParser.parse` guarda 12 e descarta o resto, `:172-209`) e salvar, a cada mudança, `timestamp + valores brutos` **sem decodificar nem filtrar sentinelas** (`-1`, `0`, `-40` ficam visíveis). **Pedido ao `android-developer`** (fora do escopo desta análise; **atenção ao item 7 de 14.1**: gravar a **ordem de chegada** e aplicar regra de "último valor não-sentinela por campo", senão `coolantC` do Shell alterna entre `-40` e indisponível): ampliar o parser para reter `mDrivingMile`, `mCanDriverMileage`, `mTRIPAMile`, `mTRIPBMile`, `mInstantanOil`, `mAverageOil`, `mOilConsumptionUnit`, `mEquallySpeed`, `mWaterTemp`, `mSafetyBelt`, `mBigLamps`, `mBatteryVoltage` e exibir/gravar um **dump bruto** na tela Diagnóstico (marcado como dado real, nunca simulado). Rodar: (1) parado, motor desligado/ACC; (2) motor ligado em marcha lenta (~700 rpm); (3) 2000-2500 rpm parado; (4) andando, velocidade constante e variando; (5) trocar a página do computador de bordo no painel do carro e anotar valores.
- **Critérios:** `mEngineSpeed` sai de `-1` e acompanha o painel → a caixa envia rpm (sub-tipo 10); se continuar `-1` → **não envia** (OBD). `mCoolantTemp`/`mWaterTemp` seguindo o painel (90 °C) ou ficando `-40/0`. `mInstantanOil`/`mAverageOil`/`mTRIPAMile`/`mDrivingMile` mudando com a direção.

**C. Contadores de `FF` (somente logcat, sem mexer em nada):** capturar `logcat -d -v threadtime` filtrado por `nwdapp_UartCommunication`, `CarCameraManager`, `GpsSpeedParser`, `W can` durante B. Medir `#FF`/s por situação (parado, rpm 2000, andando, pisca, ré). Se **andando** os `FF` surgirem em cadência (ex.: 1-10 Hz) **sem** pisca, a caixa **envia** fluxo (qual tipo, ainda desconhecido). Se não houver `FF` além dos eventos, a caixa **não envia fluxo periódico** de rpm/velocidade. Observação adicional: `can_gps_speed_range not found!` aparece após cada quadro comum **enquanto a velocidade CAN é 0** (substituição por GPS, `AbsSender.java:599-606`); **sumir** com o carro andando indica velocidade CAN >0 chegando, **mas só se `can_config_speed_source != 2`** (com `2` o GPS é usado sempre, `AbsSender.java:599-600`): ler primeiro 14.7-A.

**D. Tela de depuração da NWD (ação do usuário, sem comando nosso):** tela de fábrica da CAN (`CanFactoryActivity`, botão `btn_debug`, `CanFactoryActivity.java:1008`; o **caminho de menu até ela não foi verificado**); fotografar a lista hex com o filtro `todos`, andando e parado. Cada linha traz a **categoria** (`title_trip`, `title_out_temp`, `title_radar`…; `raise/CanManager.java:736-775`) e os quadros **descartados** (filtro 0). Dá os **bytes RX reais** por tipo. Registrar também a **página "versão da caixa"** (`responseCanVersion`, `raise/CanProtocalUtil.java:1045`) e a página de computador de bordo da NWD (`TripFragment`), que mostra os mesmos valores já decodificados. Cuidado: não tocar nos controles de tipo/dispositivo da mesma tela.

**E. Se (D) não bastar (exige decisão/ADR):** gravar `Settings.System canapp_debug=1` por ADB faria `CanLog.print` imprimir **cada quadro RX em hex** no logcat (tag `CAN`, `DataHandler.java:266`). É **escrita de configuração** (reversível: voltar a 0), portanto **só com autorização explícita do usuário/ADR**; **não** usar `ACTION_CAN_DEBUG_CMD`.

**F. Capô/portas (1 minuto):** abrir o capô e cada porta, com o `DoorCallBack` (tx 11/12, ADR-007) ligado e o dump B; se `DoorInfo` bit 2 variar, o analisador preenche o capô (confirma raise/comum).

### 14.8 Tabela campo → origem → caminho de leitura → classificação

Legenda do caminho: **CarInfo** = tx 17/27 (somente leitura, já permitido); **UI-só** = sem caminho remoto; **OBD** = ELM327 padrão. "Decodificação" = o que o código da NWD faz; "A caixa envia?" depende do dump B/D.

| Campo | Origem na NWD (tipo; offset; escala) | Caminho de leitura | Decodificação | A caixa envia? | Observado |
|---|---|---|---|---|---|
| Velocidade | comum sub 3 `d1-2` LE16/100 (`RaiseCommon…:267-272`); `0x33 d9-10` BE16/100 (UI) | CarInfo (`mInstantanSpeed`); pode ser **substituída por GPS** (`AbsSender.java:546-552` (carcase) e `:599-606` (comum)) | confirmado | não verificado | Shell recebe valor; origem (CAN×GPS) ambígua |
| Rotação | comum sub 10 `d1-2` LE16/4 (`:329-333`); `binary` tipo 23 | CarInfo (`mEngineSpeed`) ou OBD `0x0C` | confirmado | **provável que NÃO** (`-1` com motor ligado) | `-1` a 2000 rpm (STATUS.md:181) |
| Temp. do líquido | comum sub 9 `d3`-40 e `d1`-40 (`:322-328`) | CarInfo (`mCoolantTemp`/`mWaterTemp`) ou OBD `0x05` | confirmado | **provável que chega zerado** (`-40`) ou dois objetos alternando (14.1-7) | `-40/0` com 90 °C no painel |
| Temp. externa | `0x36 d0` (sinal bit7, int °C) (`raise/CanProtocalUtil.java:4444-4457`); comum sub 9 `d2`-40 | CarInfo (`mstrOuttemp`) | confirmado | **confirmado** | 18 °C = painel (STATUS.md:180) |
| Consumo instantâneo | `0x33 d0-1` BE16/10 (UI); comum sub 7 `d1-2` LE16/10 | **UI-só** (TripInfo); CarInfo `mInstantanOil` | confirmado | não verificado | nunca lido (parser descarta) |
| Consumo médio | `0x34/0x35 d0-1` BE16/10 (UI); comum sub 7 `d3-4` | UI-só; CarInfo `mAverageOil` | confirmado | não verificado | idem |
| Autonomia | `0x33 d2-3` BE16 (>2000 inválido) (UI); comum sub 4 `d4-5` LE16/10 | UI-só; CarInfo `mCanDriverMileage` | confirmado (nome; unidade km **provável**) | não verificado | idem |
| Distância/viagem atual | `0x33 d4-5` BE16 (UI) | UI-só | confirmado | não verificado | idem |
| Trip A/B (média, distância) | `0x34/0x35 d2-3,d4-5` BE16 (UI); comum sub 4 `d6-8,d9-11` LE24/10 | UI-só; CarInfo `mTRIPAMile`/`mTRIPBMile` (**só distância**) | confirmado | não verificado | idem |
| Velocidade média Trip | `0x34/0x35 d2-3` BE16 (>250 inválido) (UI); comum sub 3 `d3-4` | UI-só; CarInfo `mEquallySpeed` | confirmado | não verificado | idem |
| Tempo stop-start | `0x33 d6-8` (h,m,s) (UI) | UI-só | confirmado | não verificado | idem |
| Odômetro | comum sub 4 `d1-3` LE24 (cru, unidade não declarada) | CarInfo `mDrivingMile` | confirmado; unidade **não verificada** | não verificado | idem |
| Nível de combustível | **nenhum analisador Peugeot/comum o grava** (`mOilSurplus`) | OBD `0x2F` | n/a | **provável que NÃO** | — |
| Aviso de reserva | `mOilLowWarning` não gravado; alertas PSA em `0x37` (UI/popup) | UI-só; OBD `0x2F` (limiar nosso) | n/a | não verificado | — |
| Tensão da bateria | comum sub 11 `d1-2` LE16/1000 (**divisão inteira**) | CarInfo `mBatteryVoltage`; OBD `0x42` | confirmado | não verificado | — |
| Luzes de pisca | comum sub 1 `d1` bits 4/3 (`:248-263`) | CarInfo; efeito observável em `CarCameraManager` | confirmado | **confirmado** (log: o NWD decodificou "esquerda"; o lado físico não foi verificado) | L29:37757-38959 |
| Faróis | (MCU) `ACTION_ILL_STATE_CHANGE`; comum sub 6 bit2 `mBigLamps` (farol alto?, **não verificado**) | broadcast MCU (confirmado); CarInfo | MCU confirmado | MCU sim; CAN não verificado | STATUS.md:140 |
| Cintos | comum sub 6 `d1` bits 5,4 | CarInfo `mSafetyBelt`/`mFrontRightSafetyBelt` | confirmado | **provável** (se ACC veio do CarInfo) | sem dump |
| Freio de mão | comum sub 6 `d1` bit0 | CarInfo `mHandbrake` | confirmado | **não verificado** (o `mcu_hand_break` do MCU ficou 0; o CarInfo não foi inspecionado) | 2 `FF` na troca (L27, provável) |
| ACC | comum sub 6 `d1` bit3 | CarInfo `mAccStatus` | confirmado | **provável** | ACC=1 (STATUS.md:180) |
| Marcha/ré | comum sub 6 `d2` (`getGear`) | CarInfo `mGear`; ré por MCU (confirmado) | código NWD, não PSA | não verificado | — |
| Portas | comum sub 5; `0x38`; ambos com **capô** | DoorCallBack tx 11/12 (ADR-007) | confirmado | portas sim; **capô não verificado** | FL/FR reais |
| Alertas/diagnóstico PSA | `0x37`, `0x3A` | UI-só | confirmado | não verificado | — |
| Ré/radar | `0x31/0x32`; comum tipo 37 | DoorCallBack-like (`addRadarCallBack`, fora da lista de permissão) | confirmado | **confirmado** (82 `FF` em 8 s) | L27:52426-52875 |

### 14.9 Lacunas e decisões

1. **Decisão ao arquiteto:** reclassificar "caixa HiWorld" (STATUS.md:158, ADR-007, §12) como **hipótese refutada pelo TX** (provável Peugeot Raise-FD) e o capô como "não verificado, provável disponível". **Não editei** STATUS/ADR.
2. **Pedido de código:** reter e gravar todos os campos do `CarInfo` (§14.7-B). Sem isso, rpm/consumo permanecem "não verificado".
3. **Dado que decide tudo:** os três itens de §14.7-A, o dump B e (opcional) as fotos de D.
4. **Risco de leitura incorreta:** divisão inteira em consumo e tensão (resolução baixa), velocidade podendo vir do GPS, `0` ambíguo (não preenchido × valor).
5. **Baud 19200 × 38400** e origem dos tipos `0x09` TX: não verificados.
