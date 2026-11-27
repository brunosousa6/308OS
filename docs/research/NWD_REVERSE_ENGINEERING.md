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
6. **HUR (`gb.xxy.hr`) é encerrado** por `ProcessManager` do kernel via `NwdManager.forceStopPackage` (framework) em varreduras de energia/sleep, usando a lista `/nwdappconfig/app/OneClearConfig.xml` (não coletada); 3 ocorrências observadas (§6.5).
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
Aviso adicional: kernel e `setting.service` são `debuggable=true` (manifest). O broadcast de ré do kernel é **bidirecional** (o kernel também o consome), então um app terceiro que o **envie** altera estado; o Shell deve apenas receber.

## 10. Totais, ausentes e lacunas

**Totais do catálogo `308os.nwd-catalog/1`:** encontrados **28** · processados **28** · completos **9** (`bc03`, `auxin.rear`, `backcar`, `dvr.front`, `factory.setting`, `kernel`, `media.scanner`, `radio.service`, `setting.service`) · parciais **19** (jadx rc=3; **78** erros de decompilação por método no total: p.ex. `can.setting` 28, `can.help` 6, `mycar` 6; `com.android.settings` também sem odex) · falhos **0**. Código varrido pela análise de broadcasts: 12.655 arquivos Java únicos (cópias idênticas deduplicadas por hash).

**Ausentes (não coletados) e efeito:**
| Item | Efeito |
|---|---|
| APK/dados do **HUR** (`gb.xxy.hr`) | só OBS de logcat/`ps`; nada sobre AOA ou o que o app faz ao ser encerrado |
| **Framework NWD** em `/system/framework` (`NwdManager`, `NwdKeyManager`, `NwdUEventObserver`, `NwdFmManager`, `Hardware.getReverseCarState/getMcuType`) — só há `V:ls_system_framework.txt` | caminho de ré/iluminação/volume é OBS por log, sem código; não se sabe como o framework lê o switch/GPIO |
| `/nwdappconfig/app/UartConfig.ini`, `OneClearConfig.xml` (e `/config/app/*`) | baud efetivo e tty do kernel/CAN/BT e lista de poda do HUR não verificados |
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
