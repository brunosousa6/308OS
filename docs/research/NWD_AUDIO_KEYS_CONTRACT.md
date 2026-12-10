# NWD: contrato OEM de volume, mudo, fonte, teclas de volante, chamada, ré e ciclo ACC (evidência estática, offline)

Data: 2026-12-09. Agente `reverse-engineer`. Somente análise local do que já está extraído e decompilado: sem ADB, sem rede, sem UART, sem escrita fora deste arquivo. Não repete `NWD_REVERSE_ENGINEERING.md` (**RE**), `AUDIO_DSP.md` e `P2_14_PAINEL_VOLANTE.md`; quando o assunto já está lá, só aponta.

Classes: **C** confirmado (código decompilado, XML do firmware, `getprop`/Settings de campo); **P** provável (inferência de código com lacuna declarada); **N** não encontrado / não verificado.

## 0. Convenções e como regenerar

Prefixos de caminho (todos relativos a `C:\308OS`):

| Sigla | Caminho |
|---|---|
| `J` | `diagnostics/nwd_re/session_20261127_121524_full/jadx` (saída do jadx, fora do Git; regenerar com `python -m toolkit nwd-re <dir> --jadx` ou `tools/bin/jadx.cmd`) |
| `SS` | `J/com.nwd.setting.service/sources/com/nwd/setting/service` |
| `KC` | `J/com.nwd.setting.service/sources/com/nwd/kernel/utils/KernelConstant.java` (as linhas 77 e 85 são idênticas nas cópias de kernel, launcher, backcar, audioset etc.; as demais foram lidas nesta cópia) |
| `K` | `J/com.nwd.kernel/sources/com/nwd/kernel` |
| `STK` | `K/source/SettingTableKey.java` |
| `B3` | `J/com.bt.bc03/sources/com/bt/bc03` |
| `FW` | `firmware/extracted/S212101/system/config/app` |
| `GP` | `diagnostics/session_20261127_121524_full/hardware/getprop.txt` |
| `SM` | `diagnostics/session_20261129_122525/motor_ligado/settings_motor.json` (único dump de `Settings.System` com carro ligado) |
| `APP` | `android/app/src/main/java/br/os308/shell` |

Limite desta análise: o framework (`Hardware`, `NwdKeyManager`, `nwdmanager`) **não está no material extraído**; tudo o que passa por ele é **P** ou **N**. Nenhum valor de `mcu_system_volume` ou `mcu_mute_state` foi coletado em campo (`grep` em `SM` e nos diagnósticos: 0 ocorrências fora do jadx).

## 1. Resumo (as 7 perguntas)

| # | Resposta curta | Grau |
|---|---|---|
| 1 | **Existem** os dois receivers, e só em `com.nwd.setting.service` (`SettingManager`, receiver dinâmico **sem permissão**). `com.nwd.action.ACTION_SET_MUTE` (`extra_mute` boolean) e `com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME` (`extra_volume` int 0..40). O kernel só define as constantes e tem um emissor (`KernelUtils.requestSetMute`). Rota nesta central: ARM → `Hardware` (reflexão, framework ausente) **e** espelho em quadro MCU. Não é AudioManager. | C (receiver, extras, guardas); P (efeito físico, framework ausente) |
| 2 | Estado em `Settings.System`: `mcu_system_volume`, `mcu_bt_volume`, `mcu_mute_state`, `mcu_current_source`, `arm_volume`, `arm_volume_type`. Broadcasts: `com.nwd.action.ACTION_SYSTEM_VALUE_CHANGE`, `com.nwd.ACTION_MUTE_STATE_CHANGE`, `com.nwd.action.ACTION_CHANGE_SOURCE`, `com.nwd.action.ACTION_VOLUME_STATE_CHANGE` (este último **não** traz o nível). Tabela de fontes completa em §3.3. | C (código); N (valores de campo de volume e mudo) |
| 3 | `extra_key_type` é a **origem** da tecla (0 painel, 1 controle remoto, 2 volante), **não** descida/subida. Não há fase down/up no broadcast; a flag de pressão longa do quadro é descartada. A NWD já executa sozinha volume, mudo, ligar/desligar, BT música, rádio, MEDIA_BUTTON e DPAD (§4.4). | C |
| 4 | Ré: `Settings.System mcu_backcar_state` (0/1) + broadcast `com.android.action.ACTION_BACKCAR_STATE_CHANGE` (`extra_back_state` byte). Chamada: `key_bt_state` (HFP 0..5, escrito pelo `com.bt.bc03`) e `bt_phone_status` (0..3, escrito pelo kernel). | C |
| 5 | `mcu_state` (0 desligado, 1 ativo, 2 standby [P], 3 entrando em sono) e `ACTION_MCU_STATE_CHANGE`; ordem: gravação em Settings, broadcast, `ACTION_MCU_POWER_OFF`/retomada de fonte. Nenhum `ACTION_ACC*` de estado existe (só `ACTION_ACCOFF_UPDATE`, que é escrita). Receivers dinâmicos sem permissão: entrega a app comum é **P**. | C (código); P (entrega a terceiros) |
| 6 | `isArmDsp` = existência de `/sys/devices/virtual/misc/ak7735-dsp/user_dsp_exist` ou `ak7604-dsp/...`; persistido em `Settings.System arm_ctrl_dsp`. Nesta central é **falso** (`arm_ctrl_dsp=0`) e a plataforma `K20N` o força a falso no `McuAudioManager`. Falso **não** desliga o EQ da NWD: quem decide é `arm_ctrl_ic`. | C |
| 7 | Sem defeito de comportamento nos arquivos pedidos; 6 divergências de premissa/documentação e 1 risco de classificação de `mcu_state` (§8). | C/P |

## 2. Pergunta 1: receivers de volume e mudo

### 2.1 Onde existem (C)

- **Registro:** `SS/SettingManager.java:843-865`. Um único `IntentFilter` com `ACTION_KEY_VALUE` (`:845`), `ACTION_SET_MUTE` (`:847`), `ACTION_REQUEST_SET_SYSTEM_VOLUME` (`:852`) e outras; `registerReceiver(this.mReceiver, filter)` de **dois argumentos** (`:863`): sem `broadcastPermission`, sem handler. Qualquer app instalado pode enviar. Dentro de `try/catch` vazio.
- **Constantes:** `KC:77` `com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME`; `KC:85` `com.nwd.action.ACTION_SET_MUTE`; `KC:131` `EXTRA_MUTE = "extra_mute"`; `KC:148` `EXTRA_VOLUME = "extra_volume"`.
- **`com.nwd.kernel` (K) e `com.nwd.radio.service`:** só constantes e o emissor `KernelUtils.requestSetMute` (`K/utils/KernelUtils.java:230-234`: boolean `extra_mute`). Nenhum `addAction` dessas duas ações lá (grep dirigido em `J/com.nwd.kernel` e `J/com.nwd.radio.service`).
- **Observadores (não executam):** `CanVolumeManager` do `can.setting` (`J/com.nwd.can.setting/sources/com/nwd/can/service/impl/manager/CanVolumeManager.java:66-80,201-202`) só atualiza o cache de mudo/volume para os callbacks Binder de volume CAN (P: não leu o destino de `mListeners`). Cópias em `com.android.launcher` (`.../CanVolumeManager.java:62-66,207-208`) e `com.nwd.backcar` (`:60-64,198-199`) idem. **Não** são o caminho de execução.
- **Emissores da própria NWD (confirmam a forma):** `NWDAudioManager` em `com.nwd.voice.analyze` (`J/com.nwd.voice.analyze/sources/com/nwd/nwdapi/NWDAudioManager.java:23-61`): volume +/- por `ACTION_KEY_VALUE` com `extra_key_value` byte 14/15 (repetido N vezes), mudo por `ACTION_SET_MUTE` `extra_mute` true/false. Vídeo: `BaseInterface.java:318-320` (`com.nwd.android.video.ui`) e `CarKeyEventManager.onSetSysVolume` (`J/com.nwd.backcar/.../CarKeyEventManager.java:347-353`) enviam `ACTION_REQUEST_SET_SYSTEM_VOLUME` com `extra_volume` int.

### 2.2 Semântica (C)

| Ação | Extra | Padrão se ausente/erro de tipo | Efeito |
|---|---|---|---|
| `ACTION_SET_MUTE` | `extra_mute` boolean | `false` (`SettingManager.java:493`) | `McuAudioManager.setMute` (`:494`). **Ausente = desmutar.** |
| `ACTION_REQUEST_SET_SYSTEM_VOLUME` | `extra_volume` int | `-1` → relê o volume atual e **reaplica** (`SettingManager.java:507-511`) | `McuAudioManager.setAudioParam(14, volume)` |

Guardas confirmadas no caminho de execução:

- **Faixa:** só aplica `0 <= volume <= mDisplayMaxVolume`; fora disso ignora em silêncio (`SS/audio/OsSystemVolumeManager.java:591`). `mDisplayMaxVolume` = `mcu_max_volume` (`:521`), gravado como **40** (`:498`); campo: `mcu_max_volume: 40` (`SM:4`). Escala do IC: `mMaxVolume = 63` (`:495`), convertida por `transformArmVolume` (`:1246`).
- **Volume 0 vira mudo** (`:600-607`); volume > 0 com mudo ativo desmuta (`:609-620`).
- **ACC desligada ignora o volume:** `mcu_state` 3 ou 0 retorna sem fazer nada (`:595-599`). O desmudo do amplificador também é ignorado com `mcu_state` 0/3 e, em `mcu_state` 2 sem BT, ("power off so don't unmute", `:1467-1477`).
- **Mudo ignorado** quando `mcu_state != 1` (sem volume especial BT), em ré ou durante volume BT de chamada (`SS/audio/McuAudioManager.java:514-524`; `arm_volume` bit 1).
- **Em chamada** (`arm_volume` bit 1 = BT, `OsSystemVolumeManager.java:142-146`) o "volume do sistema" operado pelas teclas é o `mcu_bt_volume` (`:709-711`) e a tecla de mudo é ignorada (`:809`).
- **Ré:** a NWD **baixa o volume do hardware a 10** (se estava > 10) sem alterar `mcu_system_volume`, e restaura ao sair (`:184-241`). O Settings não reflete o nível real do hardware nesse intervalo.
- **Reset no boot do serviço:** `SettingManager.java:830-832` grava `mcu_current_source=0`, `mcu_system_volume=10`, `mcu_bt_volume=15`; `OsSystemVolumeManager.java:497,525-527` zera `mcu_mute_state` e regrava o volume padrão (`mcu_other_setting_default_volume`, `:542`, padrão 10) e chama `setSystemVolume`; `K/service/KernelService.java:288,298` também zera mudo e fonte. **A primeira leitura depois do boot é o padrão, não o último volume do usuário** (C no código; N em campo).

### 2.3 Rota (C no ARM e no espelho MCU; P no efeito físico)

`McuAudioManager` escolhe o gerenciador em `:106-117`: `misArmAudioIc = isArmDsp()` (falso aqui, §7); depois `isMcuSetVolume() && !isArmControlVolume()`; senão **`OsSystemVolumeManager`**. `isArmControlVolume = isNoAudioIc || isArmCtrlIc || isArmDsp` (`SettingManager.java:1037-1039`); campo: `arm_ctrl_ic: 1` (`SM:14`), `audio_ic: 1` (`SM:15`), `arm_ctrl_dsp: 0` (`SM:16`). Logo o gerenciador é o `OsSystemVolumeManager` no ramo "ARM controla o volume":

1. `setAudioIcVolume` / `setAudioIcMute` / `setHDMute`: **reflexão em `android.hardware.Hardware`** (`OsSystemVolumeManager.java:1418-1434,1467-1482`). Framework ausente: efeito físico **P**.
2. **Espelho em quadro MCU:** `sendToMcuVolume` chama `AudioProtocalUtil.requestSetAudioParam(kernelFeature, 14|16, volume)` com atraso de 300 ms (`:657-664,673-694`); `sendToMcuMute` chama `ActionProtocalUtil.requestSetMute(kernelFeature, muteState)` (`:696-704`). Conteúdo exato dos quadros não lido; a existência da chamada é C.
3. `AudioManager.setNwdMasterMute`/`setNwdStreamVolume` só no ramo "ARM **não** controla" (`:633-640,762-765`): **não** é o caminho nesta central.

**Classificação para o 308 OS:** as duas ações são **superfícies de escrita que terminam em quadro MCU** (e em hardware de áudio). Não há ADR para elas (ADR-008 cobre `tx 6/31` do `SettingFeature`; ADR-009 cobre `ACTION_REQUEST_CHANGE_SOURCE`). O `RE §9` não as lista; devem entrar lá. **Não propor uso sem ADR** (regra do projeto).

## 3. Pergunta 2: como a NWD publica volume, mudo e fonte

### 3.1 O que o app comum pode observar sem efeito colateral (C)

| Dado | Via | Chave / ação | Tipo e valores | Escrita por |
|---|---|---|---|---|
| Volume do sistema | `Settings.System` (ContentObserver) | `mcu_system_volume` (`STK:55`) | int 0..40 | `OsSystemVolumeManager.java:650` (só se mudou, `:646`); reset `SettingManager.java:831` |
| Volume BT (chamada) | idem | `mcu_bt_volume` (`STK:16`) | int | `:648`; reset `SettingManager.java:832` |
| Máximo | idem | `mcu_max_volume` (`STK:53`) | int 40 | `:498,521`; campo `SM:4` |
| Mudo | idem | `mcu_mute_state` (`STK:54`) | int 0/1 (vontade do usuário; **não** reflete o mudo de amplificador de navegação/ASR/ré) | `:770`; reset `KernelService.java:288`, `OsSystemVolumeManager.java:497` |
| Mudo (evento) | broadcast `com.nwd.ACTION_MUTE_STATE_CHANGE` (`KC:58`) | `extra_mute_state` (`KC:132`) | **byte** 0/1 | `OsSystemVolumeManager.java:1549-1554` |
| Volume (evento) | broadcast `com.nwd.action.ACTION_SYSTEM_VALUE_CHANGE` (`KC:93`) | `extra_type` int (**sempre 1**, também para volume BT: `:654` contra `TYPE_BT_VOLUME=2` em `KC:156`) e `extra_value` int | só quando o valor muda (`:646-656`); também ao tentar passar do máximo (`:787-793`) | `OsSystemVolumeManager.java:653-656` |
| Canais ativos | broadcast `com.nwd.action.ACTION_VOLUME_STATE_CHANGE` (`KC:98`) + `Settings.System arm_volume` (`STK:141`) | **máscara de bits, não é nível**: bit 0 navegação, 1 BT, 2 TTS, 4 ASR, 8 RDS, 9 chamada (`OsSystemVolumeManager.java:132-176`) | int | `K/source/SourceMgr.java:902-903`; zerada na ACC ligada (`:202,724`) |
| Dono do áudio NWD | `Settings.System nwd_arm_volume_type` (`STK:142`) | `ArmVolumeType` 1 música, 2 vídeo, 4 BT música (`KC:185-189`); `> 0` = fonte NWD (`K/sendkey/MCUKeyReceiver.java:790-794`) | int | apps NWD (escritor não lido) |
| Fonte atual | `Settings.System` | `mcu_current_source` (`STK:150`) | int **com sinal** (§3.3) | `K/source/SourceMgr.java:469`, `MCUDeviceManager.java:462` |
| Fonte (evento) | broadcast `com.nwd.action.ACTION_CHANGE_SOURCE` (`KC:26`) | `extra_source_id` (`KC:142`) | **byte** | `SourceMgr.java:470-472` |

Regras de observação:

- **Settings.System** é leitura barata e sem efeito colateral. Valores chegam como texto: parse com tratamento de ausente/negativo.
- **Nenhum desses broadcasts é sticky** (RE §8): registrar o receiver **não** devolve o estado atual. Estado inicial = Settings.
- **Tipos importam.** Byte para mudo, fonte, ré, `mcu_state`; int para `extra_type`/`extra_value`. `getIntExtra` num extra byte devolve o padrão (a NWD também lê com `getByteExtra`).
- **Sem permissão e sem `setPackage`** nos envios (`OsSystemVolumeManager.java:656,1553`: `sendBroadcast` simples). Receiver dinâmico de app comum recebe (**P**: nenhuma restrição no código; não validado em campo para `ACTION_SYSTEM_VALUE_CHANGE`; validado para ré, `NwdBroadcastDecode.java:13-18`).
- **Evitar:** Binder `registCallback`, que muda o comportamento da central (RE §8.3).
- **Dessincronia conhecida:** o Settings não reflete o volume reduzido por ré (§2.2) nem o mudo temporário de navegação/ASR (`asrMute`, `OsSystemVolumeManager.java:883-905`).

### 3.2 Bits de `arm_volume`

Lidos em `OsSystemVolumeManager.java:132-176` (C): bit 0 navegação (`notifyNaviSound`), bit 1 BT, bit 2 TTS, bit 4 ASR (`asrMute`), bit 8 RDS, bit 9 chamada. Quem liga cada bit (apps de navegação, TTS) não foi rastreado (N).

### 3.3 Significado dos valores de fonte (`mcu_current_source`, C)

`K/source/SourceConstant.java:144-180` (bytes, **com sinal**; o Settings guarda `aSourceID` convertido a int, `SourceMgr.java:469`): 0 ANDROID, 1 DVD, 2 IPOD, 3 CDC, 4 RADIO, 5 TV, 6 TPMS, 7 AUX, 8 DVR, 9 DVD_SD, 10 DVD_USB, 11 CAN_USB, 12 CAN_MEDIABOX, 13 CAN_SYNC, 14 CAN_RADIO, 15 CAN_ONSTAR_PHONE, 16 CAN_BT_AUDIO, 17 MP5, 18 CAN_CD, 19 CAN_CDC, 20 CAN_AUX, 21 BT_AUDIO, 22 MHL, 26 AUX_REAR, 32 NAVI, 33 TV_AUX, **-128 MUSIC, -127 VIDEO, -125 BT, -48 FIRST_BOOT, -1 OTHER**.

Notas:

- **A fonte é grosseira:** 0 cobre tudo do lado ARM (Android Auto, música local, BT A2DP). Campo: `mcu_current_source=4` com FM tocando (`research/FIELD_ROOT_CAUSES.md:163`) e `=0` com carro ligado (`SM:24`). BT música usa fonte 0 (`NwdMediaGuard.java:47-50`).
- **Só grava se o MCU confirmou** a troca com sucesso e, para fonte 0, fora da janela pós-desligamento (`SourceMgr.java:466-476`).
- Apps de terceiros em primeiro plano disparam troca de fonte da NWD (`SourceMgr.java:546-555`, `notifyThirdAppIn`): a fonte pode mudar sem ação do usuário (P; não rastreado até o fim).

## 4. Pergunta 3: `ACTION_KEY_VALUE` / `extra_key_value`

### 4.1 Contrato (C)

- Ação: `com.nwd.action.ACTION_KEY_VALUE` (`KC:50`); extras `extra_key_value` (`KC:126`) e `extra_key_type` (`KC:125`), ambos **byte**. Existe também `ACTION_OS_KEY_VALUE` (`KC:62`, `OsKeyValue`, `KC:342-353`), distinto; não lido.
- **Quadro do MCU:** `K/source/protocal/ActionProtocalUtil.java:86-96`: `keyType = data[0]`, flag de pressão longa `= data[1] == 1`, `keyValue = data[2]`. `MCUDeviceManager.notifyKeyPress(aKeyType, aKeyValue, isLongClick)` **descarta** a flag (`K/source/MCUDeviceManager.java:803-804` repassa só tipo e valor; `AbsDeviceManager.java:129-131`).
- **`extra_key_type` = origem da tecla:** `SourceConstant.java:100-102` (`KEYTYPE_PANEL=0`, `KEYTYPE_REMOTE_CONTROL=1`, `KEYTYPE_STEERING=2`); `FW/KeyRuleConfig.xml:17-20`; o `switch` do kernel só aceita tipos 0, 1, 2 (`K/source/rule/InputChangeSourceRule.java:44-51`). As constantes `KeyAndTouchEvent` (`KC:209-216`: UP 0, DOWN 1, LONGPRESS 2) **não são usadas** em nenhum caminho decompilado (grep em todos os APKs, fora o HID do launcher/BT).
- **Consequências:** não há down/up/repeat publicado; cada quadro do MCU gera no máximo um broadcast. Se o MCU repete quadros com a tecla pressionada: **N** (nunca capturado). O campo `type` visto em campo (valor 2, códigos 5/14/99, RE §5 linha "Teclas do volante") é coerente com origem volante.
- **O tipo nem sempre é a origem real:** nas teclas com `ExitMode=-2` o kernel reenvia com o `KeyType` do **XML** (`InputChangeSourceRule.java:220,275,280-283`, `FW/KeyRuleConfig.xml:26-28,41-43,76-83`), tipicamente 0.

### 4.2 Quem emite (C)

| Emissor | Quando | Evidência |
|---|---|---|
| Kernel, tecla sem regra de app | `KEY_VALUE_ITEM_MAP.get(key) == null` → reenvia o mesmo `(valor, tipo)` | `InputChangeSourceRule.java:72-82` |
| Kernel, `ExitMode=-2` | RADIO(4), PHONE(10), DVD_SD(67), DVD_USB(68) quando o app já está em primeiro plano | `InputChangeSourceRule.java:220,274-276,280-283`; `FW/KeyRuleConfig.xml:26,41,76,81` |
| Kernel, MODE(23) | antes de alternar a fonte | `InputChangeSourceRule.java:144-150` |
| Kernel, MCU "não rodando" (`mcu_state != 1`) | só teclas 21, 22, 10, 0, 2, 14, 15, 12 | `SourceMgr.java:430-438,705-713` |
| Apps NWD (sintéticas) | `setting.service` (21/22 com tipo 2: `SettingManager.java:466-469,483-486`), UI de telefone (`BtDialFunc.java:149-156`, `BtFloatingWindow.java:701-708,786-794`), `voice.analyze` (`NWDAudioManager.java:23-47`, `VoiceVolumeToolUtils.java:33,42`), `audioset`/`can.setting` (`CarKeyEventManager.java:301,427,438`, RE §8.1) | grep `ACTION_KEY_VALUE` em `J` (137 ocorrências) |
| Caixa CAN | `CarKeyEventManager.emuButtonProtocal` injeta quadro MCU por `EMU_RECEIVER_MCU_PROTOCAL` (RE §5, §9) | RE |

**Filtros antes de emitir (C):**

1. **Debounce de 100 ms** entre qualquer par de teclas que chegam a `getAction`: dentro da janela a tecla é descartada, **sem** reenvio (`InputChangeSourceRule.java:55-61`, usado em `:44-49`).
2. **Tela apagada engole a 1ª tecla:** `ensureBackLightOn()` liga o fundo e retorna `true`; o caminho de fonte/reenvio não roda (`SourceMgr.java:445,945-952`). **P:** a 1ª tecla de volume com a luz de fundo desligada não aplica volume.
3. **Em ré** (`arm_ctrl_ic == 1`, tecla não "de sistema"): só passam 10, 21, 22, 122 e teclas de ar-condicionado (`SourceMgr.java:414-425`); as demais viram `backcar ignore key` e **não** geram broadcast.
4. **Teclas que só abrem app não geram broadcast** (a menos que `ExitMode=-2`): lista em `FW/KeyRuleConfig.xml:26-127`: 4 RADIO, 11 NAVI, 3 DVD, 10 PHONE, 8 SETUP, 9 MENU, 23 MODE, 1 TONE, 30 EQ, 67, 68, 69 TV, 70 AUX, 71 CAN_SETTING, 74 TIME, 82 SCREEN_PROTECT, 97 MEDIA, 83 MUSIC, 84 VIDEO, 99 BT_MUSIC. Um observador nunca vê essas.

### 4.3 Tabela de códigos (`McuKeyValue`, `KC:218-340`, valores em byte com sinal)

Volante/mídia: POWER 0, TONE 1, **MUTE 2**, DVD 3, RADIO 4, **NEXT 5, PREVIOUS 6, PLAY 7**, SETUP 8, MENU 9, PHONE 10, NAVI 11, EJECT 12, LOUD 13, **VOL_UP 14, VOL_DOWN 15**, **SEEK_INCREASE 16, SEEK_DECREASE 17**, ANDROID_BACK 18, ANDROID_MENU 19, ANDROID_HOME 20, **ACCEPT_CALL 21, CANCEL_CALL 22**, MODE 23, ANDROID_UP/DOWN/LEFT/RIGHT/OK 24-28, EQ 30, NUM0-9 34-43, AM 73, FM 72, SPEECH 89, TURN_LEFT/RIGHT 92/93, AUX 70, BT_MUSIC 99, MEDIA 97, SEARCH_DECREASE/INCREASE 59/60, PREFEB_INCREASE/DECREASE 62/63, ANDROID_RECENT 96, START_SIRI **-105**, **-108 e -107** não têm nome em `McuKeyValue` (tratados como FORCE_PLAY e PAUSE em `B3/A2DPManager.java:121-128`). `SWITCH_ARM -15`, `SWITCH_CAN -14`, `INVALID -2`, `OS_GSENSOR_CRASH 117`.

### 4.4 O que a NWD já executa sozinha (o 308 OS **não** deve reexecutar) (C salvo nota)

| Código | Executor nativo | Condição | Evidência |
|---|---|---|---|
| 14, 15 (volume +/-), 2 (mudo) | `SettingManager` → `McuAudioManager.handlePanelKey` → `OsSystemVolumeManager` (`+1`/`-1` por evento, mudo alterna) | qualquer broadcast; ignorado com ACC 0/3 e (mudo) em chamada BT | `SettingManager.java:397-401`; `McuAudioManager.java:644-652`; `OsSystemVolumeManager.java:780-825` |
| 0 POWER, 12 EJECT | `SettingManager` (com `arm_ctrl_ic`: alterna standby/ligado por `sendPowerOn`, **não** em ré) | `mcu_state` 1 ou 2 | `SettingManager.java:402-430,2721-2731` |
| 22 CANCEL_CALL | sem chamada (`key_bt_state <= 2`) e `keyType != 1`: vira **mudo** (`handlePanelKey(2)`) quando `arm_ctrl_ic`/`isArmDsp` | só se `mSpecialFxp==0` e sem HiCar | `SettingManager.java:431-441` |
| 10, 21, 22 | UI de telefone da NWD (atender/desligar/alternar) | durante chamada | `J/com.nwd.android.phone/.../BtFloatingWindow.java:80-105`, `BtCallOnLineFunc.java:127-131` |
| 5/16 próxima, 6/17 anterior, 7 play/pause, -108 tocar, -107 pausar, -105 Siri | `A2DPManager` (BT música) | música BT não "muda"; Siri só sem ré e sem chamada | `B3/A2DPManager.java:116-154` |
| -108, -107, 5, 6 e outros | app de música NWD (`MediaPlaybackService`) | só com player NWD inicializado | `J/com.nwd.android.music.ui/.../MediaPlaybackService.java:503-545` |
| 4 banda, 5/60 busca+, 6/59 busca-, 16 seek+, 17 seek-, 44 estéreo, 46 AMS, 61 INTRO, 62/63 predefinida, 72 FM, 73 AM, 90 TA, 91 AF | `AWRadioManager.handlePanelKey` | **só com `mcu_current_source == 4`** | `J/com.nwd.radio.service/.../AWRadioManager.java:499-570` |
| 18 BACK, 19 MENU, 20 HOME | `MCUKeyReceiver` → `nwdmanager.injectKeyEvent` (KEYCODE 4, 82, 3) | `ro.nwd.super.speed.up=true` (campo: `GP:231`) | `K/service/KernelService.java:84,323-348`; `K/sendkey/MCUKeyReceiver.java:139-150,194-197,503-505` |
| 24-28 DPAD, 92/93 | idem (KEYCODE 19-23, 102/103) | `Settings.System nwd_enable_android_key != 0` (padrão 1) | `MCUKeyReceiver.java:136,151-192` |
| 5, 6, 7, -108, -107 | `MCUKeyReceiver` → `MEDIA_BUTTON` (KEYCODE 87 próxima, 88 anterior, 85 play/pause, 126 tocar, 127 pausar; par down/up) | `mcu_current_source == 0` **e** `nwd_arm_volume_type == 0` | `MCUKeyReceiver.java:198-226,776-788,790-794` |

Observações críticas:

- `MCUKeyReceiver.sendMediaButton` usa **`sendBroadcast` simples** (`:786`), não `dispatchMediaKeyEvent`: se o player do 308 OS recebe o `MEDIA_BUTTON` depende de ele ter receiver de botão de mídia no manifesto. O manifesto do 308 OS **não** declara nenhum (`android/app/src/main/AndroidManifest.xml:54-72`). Efeito sobre o 308 OS: **N**.
- A NWD ainda envia `MEDIA_BUTTON` KEYCODE 86 (STOP) ordenado em cada troca para fonte MCU (`SourceMgr.java:1042-1057`). Pode parar o player do 308 OS ao entrar no rádio (P).
- **Perigo de envio:** `SettingManager.java:398` lê `getByteExtra("extra_key_value", 0)`. Um `ACTION_KEY_VALUE` sem o extra, ou com `int`, é lido como **0 = POWER** e dispara `sendPowerOn` (`:402-424`). Mais um motivo para o 308 OS nunca emitir essa ação (ADR/§9 do RE).

## 5. Pergunta 4: chamada e ré

### 5.1 Chamada (C)

| Chave | Valores | Escrita por | Evidência |
|---|---|---|---|
| `Settings.System key_bt_state` | **0** pronto, **1** conectando, **2** conectado, **3** chamada entrando, **4** saindo, **5** ativa | `com.bt.bc03` `HFPManager.onGetHFPState` | `B3/BC03BTConstant.java:40-47`; `B3/HFPManager.java:471-476` |
| `Settings.System bt_phone_status` (`STK:146`) | **0** fim, **1** entrando, **2** saindo, **3** em linha (`BtStatus`, `KC:191-196`) | kernel `MCUDeviceManager.mBtStatusReceiver` a partir dos broadcasts `com.bt.ACTION_BT_INCOMING_CALL` / `_OUTGOING_CALL` / `_BEGIN_CALL_ONLINE` / `_END_CALL` (`J/com.nwd.kernel/sources/com/bt/BTDefine.java:13,22,26,35`) e `com.nwd.ACTION_CARPLAY_CALL_ON/OFF` | `K/source/MCUDeviceManager.java:244-267,294-302`; `K/source/DeviceState.java:88-91` |

As codificações **diferem** (3/4/5 contra 1/2/3). `key_bt_state` é o estado HFP bruto; `bt_phone_status` é o espelho do kernel e **inclui chamada CarPlay/HiCar** (`MCUDeviceManager.java:259-262`), que **não** passa por `key_bt_state`. O 308 OS usa `key_bt_state` 3/4/5 (`NwdMediaDecode.java:54-64`): coerente com `BC03BTConstant`. Chamada do Android Auto (celular): nenhum dos dois (N).

### 5.2 Ré (C)

- **Chave:** `Settings.System mcu_backcar_state` (`STK:145`), int 0/1; escrita **só se mudou** por `DeviceState.saveBackCarState` (`K/source/DeviceState.java:204-210`). Campo: `0` (`SM:26`); o valor 1 só por código.
- **Broadcast:** `com.android.action.ACTION_BACKCAR_STATE_CHANGE` (`KC:16`), `extra_back_state` **byte** (`KC:101`), reenviado pelo kernel com flag `0x10000000` e **só** quando `mcu_state` não é 3 nem 0; com ACC off só reenvia o "sem ré" (`DeviceState.java:211-218`).
- **Quem escreve:** (1) framework `NwdKeyManager` envia a ação ao detectar o uevent da chave de ré (campo: `NwdBroadcastDecode.java:13-18`; framework ausente); o `KernelService` a consome (`K/service/KernelService.java:192-203,316`) e chama o mesmo `saveBackCarState`; (2) quadro MCU tipo 0 subtipo 5 → `onGetBackcarState` → `AbsDeviceManager.onBackcarStateChange` (`MCUDeviceManager.java:600-603`; `AbsDeviceManager.java:155-157`); (3) caixa CAN e `BackcarManager` (RE §5).
- **Bidirecional:** o kernel **consome** a mesma ação; um app terceiro que a **envie** altera o estado. O 308 OS só recebe.
- **`extra_check_from == 2`** é o watchdog do `BackcarManager`, não o sensor (`NwdBroadcastDecode.java:16-17`).
- **Efeitos NWD em ré:** teclas filtradas (§4.2), volume reduzido a 10 (§2.2), mudo condicionado ao bit 2048 do `mcu_System_setting_state` (`OsSystemVolumeManager.java:188-208`).

## 6. Pergunta 5: ACC, suspensão e entrega a apps

### 6.1 Estados de `mcu_state` (`STK:177`, C salvo nota)

| Valor | Significado | Evidência |
|---|---|---|
| -16 (0xF0) | inicial, antes do 1º quadro | `K/source/AbsDeviceManager.java:71`; `DeviceState.java:79` |
| 0 | desligado ("real shutdown": `sync`) | `MCUDeviceManager.java:568-575` |
| 1 | **ativo**; campo: `1` (`SM:25`) | `SourceMgr.java:340,353`; `CanVolumeManager.java:58-61` |
| 2 | standby / tela apagada (**P**: o `POWER` alterna 1↔2 por `sendPowerOn(2/1)`) | `SettingManager.java:411-421`; `OsSystemVolumeManager.java:1474-1477` |
| 3 | entrando em sono (apaga a luz de fundo, habilita acordar por tempo) | `MCUDeviceManager.java:562-567`; `SettingManager.java:2260` |

Os valores 0, 2 e 3 são tratados como "ACC off" em `SourceMgr.java:351-352` e `accOff`. Não existe sinal "ACC" nomeado no MCU (RE §5).

### 6.2 Ordem dos eventos (C no código; campo parcial)

Transição com quadro do MCU tipo 0 subtipo 0:

1. `MCUDeviceManager.onGetMcuState` (`:560-597`): conforme o estado, broadcast `com.nwd.ACTION_SET_OS_BACK_LIGHT_STATE` (3), `sync` (0), `turnOnDevicePower` + serviço DSP ao sair de 0; evento Binder `EVENT_MCU_STATE` (`:595`).
2. `AbsDeviceManager.onGetBootState` (`:149-153`) → **grava `Settings.System mcu_state`** (`DeviceState.java:134-137`).
3. `SourceMgr.notifyBootState` (`:334-348`): broadcast **`com.nwd.action.ACTION_MCU_STATE_CHANGE`** (`KC:53`), `extra_mcu_state` **byte**, flag `0x10000000`.
4. `accOff` (`:147-160`): broadcast **`com.nwd.action.ACTION_MCU_POWER_OFF`** (`KC:52`); `setting.service` salva o áudio se `!isArmDsp` (`SettingManager.java:375-379`). `accOn` (`:162-204`): retoma fonte (`ACTION_CHANGE_SOURCE`), liga a luz de fundo, `arm_volume = 0`; `ACTION_INIT_FINISH` reinicia o áudio (`SettingManager.java:375-376`).

Antes de dormir, com `mcu_state == 0` e `ACTION_FRAMEWORK_CLEAN_SUCCESS`, a NWD para outros apps/varredura de mídia/desmonta USB e só então avisa o MCU "pronto para dormir" (`MCUDeviceManager.java:132-157`). O que o framework faz com apps de terceiros nessa fase: **N** (framework ausente).

Campo: ao acordar, `mcu_state` vai 0→1; ~3 s depois a `gocsdk` reinicia e o SPP só termina ~8 s mais tarde (`APP/vehicle/GocSppGate.java:6-10`, CONFIRMADO 2026-12-05).

### 6.3 Broadcasts e chaves ACC

- Estado: `ACTION_MCU_STATE_CHANGE`, `ACTION_MCU_POWER_OFF`, `ACTION_AUTO_SLEEP_WAKE_STATE` (`MCUDeviceManager.java:889-894`, RE §8.1).
- **Escrita (não usar):** `com.nwd.ACTION_ACCOFF_UPDATE` (`KernelService.java:317`, RE §9), `ACTION_OS_SLEEP/WAKE_UP` (`MCUDeviceManager.java:124-131`, deprecated).
- `Settings.System mcu_state` é a fonte de verdade para o estado inicial.

### 6.4 App em `/system/app` recebe `BOOT_COMPLETED` e os broadcasts NWD?

- **NWD:** 6 dos APKs NWD declaram `BOOT_COMPLETED` (`bc03`, `phone`, `backcar`, `bt.music`, `can.setting`, `radio`; ex. `J/com.nwd.backcar/resources/AndroidManifest.xml:3,33-37`); o `backcar` é `android.uid.system` e `persistent=true` (`:2,21`), isto é, **não depende** de `BOOT_COMPLETED` (os demais manifestos não foram conferidos quanto a isso). `BOOT_COMPLETED` padrão do Android 7.1.1: **P** para o 308 OS (nada impede; não validado).
- **308 OS:** o manifesto **não** tem receiver de `BOOT_COMPLETED`, nem serviço, nem `persistent` (`android/app/src/main/AndroidManifest.xml:29-73`; flavor `launcher` acrescenta `HOME`, `src/launcher/AndroidManifest.xml:8`). Como HOME o sistema sobe o processo sem `BOOT_COMPLETED`.
- **Broadcasts NWD:** nenhum é protegido por permissão (RE §8); `registerReceiver` dinâmico de app comum recebe (**P**; ré validada em campo; `ACTION_KEY_VALUE` nunca validado em app de terceiros, `APP/keys/KeyEventReceiver.java:19`).
- **Política de início durante o sono (framework ausente, só o XML):** `FW/AllowSleepAppSelfStart.xml:4-7,15-19` permite iniciar processo em sono apenas a `android`, `com.android.*`, `com.google.*`, `com.nwd.*` e poucos outros; `FW/DisableWakeAppSelfStart.xml:3-9,33` com `package_all_third value="yes"` impede auto-início de apps de terceiros ao acordar "se não foi clicado nem iniciado por startActivity"; `FW/BackgroundManager.ini` lista apps `white:` (**P**: pelo cabeçalho do arquivo, em GBK ilegível, são os poupados quando falta memória; `br.os308.shell` não consta). O pacote do 308 OS **não** é coberto por nenhuma lista. **N**: se isso se aplica ao 308 OS em `/system/app`, se mata o processo na suspensão, se bloqueia o `HOME` ao acordar. Teste de campo, só leitura: registrar `elapsedRealtime` e `mcu_state` do Shell antes e depois de um ciclo ACC.

## 7. Pergunta 6: `isArmDsp`

### 7.1 Origem (C)

Teste de **arquivo** `/sys/devices/virtual/misc/ak7735-dsp/user_dsp_exist` ou `/sys/devices/virtual/misc/ak7604-dsp/user_dsp_exist`: `K/source/MCUDeviceManager.java:938-951`; `SS/audio/McuAudioManager.java:1048-1062`; `J/com.nwd.audioset/sources/com/nwd/dsp/utils/DspManager.java:2050-2056` e `DspConstant.java:19-20,276-282`; `J/com.nwd.factory.setting/.../FactorySettingManager.java:3471-3482`; `J/com.android.launcher/.../IconCache.java:67-72`. Variante restrita: `B3/HFPManager.java:768-772` exige `ak7604` **e** `ro.product.nwd.platform == K20Q`.

O `McuAudioManager.isArmDsp()` ainda **persiste** o resultado em `Settings.System arm_ctrl_dsp` (`:1059`; chave em `SettingManager.java:98`), que `SettingManager.isArmDsp(context)` relê (`:994-996`). Na central: `arm_ctrl_dsp: 0` (`SM:16`) e log "isArmDsp=false" (`docs/field/AUDIO_BORDO_2026-12-08.md:53`). Plataforma `ro.product.nwd.platform=K20N` (`GP:254`).

### 7.2 O que `isArmDsp == true` mudaria (C pelas ramificações lidas; demais só por grep)

- `McuAudioManager.java:106-111`: usa `NewOsSystemVolumeManager` e `setAudioParam` vai ao gerenciador DSP (`:491-494`). **Mas** em `K20N` a variável é forçada a `false` (`:107-109`), então mesmo com o chip a NWD usaria `OsSystemVolumeManager`.
- Não salva o áudio ao receber `ACTION_MCU_POWER_OFF` (`SettingManager.java:377`); tecla 22 trata mudo (`:436`); `EepromDataReceiver.java:533` (K20N).
- No `audioset` ramifica a UI/protocolo DSP (`DspManager.misArmDsp`, `DspManager.java:165,586,618,649,714,751,882,1585`; `AudioProtocalUtil.java:168,485`): ramos não lidos.
- Nesta central é falso: o caminho ativo é **ARM-IC** (`arm_ctrl_ic == 1`), `SettingManager.setAudioParamArm` via `Hardware` (`McuAudioManager.java:499-502`). **`isArmDsp=false` não desabilita o EQ/fader/balanço da NWD**; o que libera os ajustes do 308 OS (ADR-008) é `arm_ctrl_ic == 1` (campo `SM:14`).

## 8. Pergunta 7: confronto com o código do 308 OS (nada foi editado)

Escopo lido: `media/{NwdMediaControl,NwdMediaGuard,NwdMediaBinderLink,NwdRadioCommands,NwdMediaMonitor}.java`, `keys/{KeyEventReceiver,SteeringKeyMap,KeyEventAdapter}.java`, mais `NwdMediaDecode`, `GocSppGate` e o manifesto.

**Coerente (C):**

- Decodificação de chamada `key_bt_state` 3/4/5 e A2DP 0..3 (`NwdMediaDecode.java:54-86`) contra `BC03BTConstant.java:40-47`.
- Fonte 0 e 4 e extra **byte** (`NwdMediaGuard.java:41-45`, `NwdRadioCommands.java:21-24`) contra `SourceMgr.java:534-538` e `SourceConstant.java:144,174`; `setPackage("com.nwd.kernel")` (pacote, não processo) coerente com receiver dinâmico do kernel.
- Guardas `mcu_state == 1`, ré != 1, sem chamada 3/4/5 (`NwdMediaGuard.java:192-194,211-213`) coerentes com o que a NWD faz (§2.2, §4.2).
- `mcu_current_source == 4` e negativos (`NwdMediaDecode.java:43-52,88-92`).
- Nada no 308 OS envia `ACTION_SET_MUTE`, `ACTION_REQUEST_SET_SYSTEM_VOLUME` nem `ACTION_KEY_VALUE`; `KeyEventReceiver` é passivo e o `SteeringKeyMap` nasce vazio (`SteeringKeyMap.java:38-39`), o que é correto dado §4.4.

**Divergências e riscos (cada uma com arquivo:linha):**

| # | Onde | Divergência | Grau | Ação sugerida (não aplicada) |
|---|---|---|---|---|
| D1 | `SteeringKeyMap.java:9-10`, `KeyEventAdapter.java:17-18`, `KeyEventReceiver.java:19` | Afirmam que `extra_key_type` "não tem semântica confirmada". Agora: **origem** (0 painel, 1 remoto, 2 volante), sem fase down/up (§4.1). O mapa deve chavear por `(código, origem)` e não esperar down/up; REPEAT/LONG continuam heurística de tempo válida só se o MCU repetir quadros (N). | C | Atualizar comentários; capturar com o carro se o MCU repete quadros em tecla pressionada. |
| D2 | `KeyEventAdapter.java:21-23` | `DUP_MS = 20` está abaixo do **debounce de 100 ms** da NWD (`InputChangeSourceRule.java:55-61`); entregas duplicadas em < 100 ms não existem no caminho do kernel. Pode ser inócuo; a janela de repetição (350 ms) é compatível. | P | Rever com a captura física. |
| D3 | `SteeringKeyMap.java:13-15`; `docs/testing/VALIDACAO_FISICA_T71.md:44`; `STATUS.md:726` | As tabelas "divergem entre si": na NWD, **7 = PLAY** (`KC:301`, `A2DPManager.java:139-142`), não "fonte" (MODE é 23, `KC:279`); **0x11 = 17 = SEEK_DECREASE** (`KC:314`), que `A2DPManager` trata como anterior (`:134-138`) mas `MCUKeyReceiver` **não** converte em MEDIA_BUTTON (só 5/6/7/-108/-107, `:198`). Também a conversão nativa em MEDIA_BUTTON exige `source==0` e `nwd_arm_volume_type==0` e `ro.nwd.super.speed.up=true` (`GP:231`). | C (tabela NWD); N (o que o carro envia) | Corrigir o nome de 0x07; validar o que a Peugeot envia por tecla. |
| D4 | `NwdMediaControl.java:19`, `NwdMediaGuard.java:21` | Texto "não troca fonte / nada de troca de fonte" **desatualizado**: o código tem troca de fonte (ADR-009: `NwdMediaGuard.java:36-45,125,181,203-217`; `NwdRadioCommands.java:21-24`) e A2DP (`:25-28`). Só documentação. | C | Atualizar o texto. |
| D5 | `NwdMediaGuard.java:14` | Texto diz `key_bt_state != 5`; o código bloqueia 3, 4 e 5 (`:194,213`). Só documentação; o código está mais restrito e correto. | C | Atualizar o texto. |
| D6 | `APP/vehicle/GocSppGate.java:93` (`isStandby = mcuState == 0`) e `:85-86` | Só o 0 é "espera". A NWD agrupa **0, 2 e 3** como ACC off (`SourceMgr.java:351-352`; `OsSystemVolumeManager.java:595-599,1469-1477`). Com 2 ou 3 o gate trata como "ativo" e conecta o SPP. | P (2 = standby é P; 3 = entrando em sono é C no código, nunca visto em campo) | Decisão do arquiteto (§10). |
| D7 | `docs/field/AUDIO_BORDO_2026-12-08.md:53` | "isArmDsp=false... Sem arm_ctrl_ic = 1, a ADR-008 mantém... indisponíveis" mistura duas chaves. `isArmDsp=false` não gateia o EQ; o gate é `arm_ctrl_ic`, que em 2026-11-29 era 1 (`SM:14`, `AUDIO_DSP.md:148`). Se na visita de 08/12 o `arm_ctrl_ic` não foi relido, o texto pode estar errado ou incompleto. | C (lógica); N (valor em 08/12) | Reler `arm_ctrl_ic` na próxima leitura de campo. |
| D8 | `APP/media/NwdMediaMonitor.java:93`, `NwdMediaDecode.java:25-27` | O monitor observa só `key_bt_state`, `key_bt_a2dp_state`, `mcu_current_source`; **não** observa `mcu_backcar_state`, `mcu_state`, `mcu_system_volume`, `mcu_mute_state`; o snapshot do Guard os lê só no instante do comando (`NwdMediaControl.java:396-398`). Coerente com "só precondições", mas há corrida entre leitura e envio. | C | Aceitável; registrar. |
| D9 | `NwdMediaDecode.java:54-64` | Não considera `bt_phone_status`, que inclui chamada CarPlay/HiCar (§5.1). Para o escopo atual (AA) não é defeito. | P | Documentar. |
| D10 | `docs/research/NWD_REVERSE_ENGINEERING.md:222-228` (§9) | A lista de superfícies de escrita **omite** `ACTION_SET_MUTE`, `ACTION_REQUEST_SET_SYSTEM_VOLUME`, `ACTION_KEY_VALUE` (executa volume/mudo/power) e `ACTION_REQUEST_CHANGE_SOURCE`/`ACTION_A2DP_CONTROL_COMMAND` (estas duas já são usadas sob ADR-009/008). | C | Acrescentar ao §9 do RE. |

Nenhum **defeito de comportamento** foi encontrado nos 8 arquivos pedidos; D6 é o único risco funcional (e só com valores de `mcu_state` nunca observados).

## 9. O que só o carro responde (somente leitura, sem comando)

1. Valores de `mcu_system_volume`, `mcu_bt_volume`, `mcu_mute_state`, `arm_volume`, `nwd_arm_volume_type` com carro ligado (`settings get system <chave>`; hoje fora de `SM`).
2. Captura de `ACTION_KEY_VALUE` no logcat por tecla: valor, tipo, se há quadros repetidos em tecla pressionada, e o **efeito nativo** observado (volume, faixa, nada). Isso fecha D1-D3.
3. Se o Shell recebe `ACTION_MCU_STATE_CHANGE`, `ACTION_SYSTEM_VALUE_CHANGE`, `ACTION_MUTE_STATE_CHANGE` como receiver dinâmico de terceiros; e se continua vivo, reiniciado ou morto após um ciclo ACC (política de §6.4).
4. Valor que a Peugeot leva a `mcu_state` entre standby e ACC (2 e 3 aparecem?).
5. Se o `MEDIA_BUTTON` nativo (§4.4) chega ao player do 308 OS.
6. `arm_ctrl_ic` relido (D7).

## 10. Decisões para o arquiteto

1. **ADR para volume/mudo?** `ACTION_SET_MUTE` e `ACTION_REQUEST_SET_SYSTEM_VOLUME` existem, são abertos a qualquer app e terminam em quadro MCU e hardware de áudio. Recomendação: **não usar**; se o produto exigir volume pelo Shell, abrir ADR própria (faixa 0..40, mudo explícito com `extra_mute` obrigatório, ACC/ré/chamada bloqueados, intervalo mínimo) antes de qualquer código.
2. **Classificação de `mcu_state` 2 e 3** em `GocSppGate` (D6): tratar 0/2/3 como espera, ou manter 0 apenas até haver captura.
3. **Atualizar premissas de teclas** (D1-D3) e o `RE §9` (D10) numa tarefa de documentação separada.
4. **Política de início do 308 OS no sono** (§6.4): validar em campo antes de assumir que o Shell permanece vivo.
