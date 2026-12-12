# AUDIO_NATIVE_PATH — onde o EQ nativo é aplicado e por onde passa cada fonte (308 OS, Cockpit V3 §5)

**Data:** 2026-12-11 · **Fase:** OFFLINE (nada foi executado na central; só arquivos já em disco) · **Autor:** android-developer
**Legenda:** **confirmado** = lido em código/dump/arquivo local (arquivo:linha) · **provável** = inferência forte ou só strings de binário · **não verificado** = sem evidência offline; não usar como base.
**Abreviações de caminho:** `J` = `diagnostics/nwd_re/session_20261127_121524_full/jadx` (jadx dos APKs NWD) · `F` = `diagnostics/campo_20261210_rom08/pacotes/p01_rodando_182122` (captura de campo REAL, `session.json` `simulated:false`, 2026-12-10) · `V` = `diagnostics/session_20261127_121524_full/vendor_files/system` (arquivos da ROM; as sessões `*_simulate` NÃO foram usadas).

## 1. Respostas diretas

**Onde o EQ nativo é aplicado.** Não no Android. O caminho de controle é: app (NWD ou 308 OS) → `SettingFeature` (Binder, `com.nwd.setting.service`) tx 6 → `McuAudioManager.setAudioParam` → com `arm_ctrl_ic == 1` (campo: `F/settings.txt:100`) → `SettingManager.setAudioParamArm` = `android.os.Hardware.setAudioParamArm` por reflexão (+ `saveAudioParamArm`, que só ESPELHA o valor em `Settings.System`). Confirmado até o `Hardware.setAudioParamArm`; a classe do framework **não foi coletada**, então o que acontece depois (driver, chip) é **não verificado** (`docs/research/NWD_REVERSE_ENGINEERING.md:537`; as exceções do `Hardware` são engolidas, `SettingManager.java:1041-1047` citado ali). O AudioFlinger não tem cadeia de efeitos (`F/dumpsys_media_audio_flinger.txt:124` "0 Effect Chains"): o EQ nativo é **a jusante** do mixer Android (confirmado para o instante da captura). O elo provável com o hardware é o PT2313 (I²C-1 0x44, `docs/firmware/K2001N_HARDWARE_MATRIX.md:80`, confirmado no DTB), **sem prova** de que `setAudioParamArm` o escreva.

**Caminho de sinal.** Android (player local, Android Auto, A2DP do `com.bt.bc03`) → AudioFlinger (1 thread MIXER, 44,1 kHz, saída SPEAKER, `F/dumpsys_media_audio_flinger.txt:81-111`) → HAL `audio.primary.t3` (`F/getprop.txt:2` `audio.output.active=[AUDIO_CODEC,AUDIO_I2S]`) → codec interno/I²S → (não verificado: processador/MCU → RCA → Taramps). FM e SCO provavelmente **não** passam pelo AudioFlinger (§3).

**tx 31 × 31 pontos × 32 bandas.** **Não correspondem. Não foi interpolado nada.**
- tx 31 `setDspAudio(byte banda, byte valor)` = **10 bandas** (11..20 = 32 Hz, 64, 125, 250, 500, 1 k, 2 k, 4 k, 8 k, 16 kHz; confirmado `J/com.nwd.setting.service/.../audio/DspAudioManager.java:37-46`, chaves `dsp_eq_*` em `.../kernel/source/SettingTableKey.java:82-94`), valores `0..dsp_max_eq` (padrão 6 no código; observados 2..6 em campo, `F/settings.txt:231-240`).
- **No campo `dsp_max_eq` NÃO é publicado** (ausente em `F/settings.txt`): o guarda recusa tx 31 com `RANGE_UNKNOWN` na central real (`NwdMediaGuard.java:339-342`).
- O perfil do proprietário tem **31 pontos** (`NwdReferenceProfile.BANDS = 31`); a tela NWD é descrita com **32 bandas**. A tela de 32 bandas (`DspFrequencyDeliverFragment`, `J/com.nwd.audioset/.../fragment/`) **não usa SettingFeature tx 31**: envia 32 triplas (freq, Q, ganho) como quadro MCU tipo 13/0xF1 pelo Binder do kernel (`J/com.nwd.audioset/.../dsp/utils/AudioProtocalUtil.java:252-272`, `DspManager.java:568-594,607-626`) e guarda em arquivo (`DspConstant.java:23,30`, `…/app/eq_customize`, chave `key_7735_gain`).
- **Provável (não verificado):** nesta central a tela de 32 bandas é "falsa" (ASP): `mcu_version=V3.7-FF01-20220914-A02-CAN0000-00-00-DVD00000000-00` (`F/settings.txt:347`) → `getAudioType` calcula **255** (`DspManager.java:1582-1614`, campo 7 = "DVD…" ≠ "05"/"06"); com 255 **e** `eq_force_32_segment == 1` a tela sobe em modo "32 segmentos forçado" (`BaseActivity.java:64-67`) e, na inicialização do serviço, `initForce32Segment` colapsa 32 → 10 por médias (grupos de 4 ÷20 e de 3 ÷15) e chama `setDspAudio(11..20)` (`DspServices.java:82-95`, `DspManager.java:2058-2091`). O valor de `eq_force_32_segment` **não está coletado** (só referências de código, `NWD_APK_REPORT.md`). Não dá para provar offline.
- Mesmo as 10 bandas viram **2 controles** no ramo ARM-IC: tx 31 força preset 0, regrava as 10 bandas e recalcula graves = Σ(11..15)·14/30 e agudos = Σ(16..20)·14/30, chamando só `setAudioParamArm(0)` e `(2)` (confirmado `DspAudioManager.java:104-144`). Logo, a forma por banda **não chega** como tal ao hardware por este ramo. Cadeia provável: **tela 32 → 10 (tx 31) → agudos/graves**. A curva de 31 pontos não tem contrapartida nativa; não há conversão válida em 10 bandas nem em 3 controles de tom.

## 2. Evidência-base (resumo)

| Fato | Evidência | Classe |
|---|---|---|
| `arm_ctrl_ic=1`, `audio_ic=1`, `arm_ctrl_dsp=0`, `sys.nwd.hw.has.dsp=0` | `F/settings.txt:98,100,104`; `F/getprop.txt:309` | confirmado (campo) |
| EQ atual no campo: `mcu_eq=1` (preset 1), treble 10, tenor 6, bass 12, heavy 14, fader 7, balance 7, loudness 1; `mcu_max_*`=14 | `F/settings.txt:313-346` | confirmado (campo) |
| Com preset ≠ 0, `mcu_treble/tenor/bass` NÃO são o valor ativo (o preset recarrega a tabela) | `McuAudioManager.java:391-448` (só `setAudioParamArm`+notifica; grava só `mcu_eq`) | confirmado (código) |
| DSP dedicado (AK7604/AK7735) ausente; PT2313 em I²C-1 0x44 presente | `K2001N_HARDWARE_MATRIX.md:80,231` | confirmado (DTB/flag) |
| `Hardware.setAudioParamArm` → PT2313 | framework não coletado | **não verificado** |
| Serviço escreve `Settings.System` com `putInt` (valor ≠ efeito) | `SettingTableKey.java:259-265` | confirmado |
| `audio_effects.conf`: só bundle/reverb/visualizer/downmix/loudness_enhancer; 0 cadeias em execução | `V/etc/audio_effects.conf:26-39,88-98`; `F/dumpsys_media_audio_flinger.txt:124` | confirmado |
| `audio_policy_configuration.xml` padrão AOSP, 1 módulo `primary`, Speaker, 44,1 kHz estéreo | `V/etc/audio_policy_configuration.xml:21-31,43,68-69`; `F/dumpsys_media_audio_policy.txt:42-59` | confirmado |
| HAL `audio.primary.t3.so` (strings, extração por script): `AUDIO_CODEC,AUDIO_I2S`, `/sys/kernel/nwdtest_common/i2s_config`, `/sys/class/misc/ak7604-dsp/user_dsp_exist`, `/dev/NwdRadio`, `fm_play_route`, `FM mode, fmin to headset or speaker`, `FM gain volume`, `phone_play_route`, `com-ap-bt`/`com-bt-ap`, `media-aa-fmin` | `V/lib/hw/audio.primary.t3.so` (strings) | provável (só strings; não executado) |

## 3. Matriz fonte × estágio

Estágios (spec §5.7): **A** app/fonte → **B** AudioFlinger ou rota NWD → **C** HAL T3 → **D** mixer/codec/I²S → **E** processador nativo/MCU (onde o EQ nativo atua) → **F** saídas RCA → **G** Taramps TS 400x4. Cada célula: classe + evidência.

| Fonte | A → B (entra no AudioFlinger?) | C HAL T3 | D mixer/codec/I²S | E processador/MCU (EQ nativo) | F RCA / G Taramps |
|---|---|---|---|---|---|
| **Player local** (Shell `LocalPlayer`, `MediaPlayer`) | **provável** — `MediaPlayer`→AudioTrack (`AUDIO_DSP.md:52`); sem track do processo do Shell no dump p01 (não tocava) | **confirmado** o único módulo é `primary` (`F/dumpsys_media_audio_policy.txt:42-59`; flinger `:109`) | **confirmado** `AUDIO_CODEC,AUDIO_I2S` (`F/getprop.txt:2`); qual dos dois leva o sinal: **não verificado** | **provável** — EQ nativo a jusante (0 cadeias, `flinger:124`); elo ao PT2313 **não verificado** | **não verificado** / **não verificado** |
| **Rádio FM** (NWD `radio`, sintonizador QN8035 I²C-1 0x10) | **não verificado** — captura com `mcu_current_source=0` (`F/settings.txt:317`), rádio não tocava; H1/H2 abertas (`AUDIO_DSP.md:90-94`) | **provável** — strings de rota analógica FM (`fm_play_route`, `FM mode, fmin…`, `FM gain volume`, `/dev/NwdRadio`) | **provável** — mixer analógico do codec (LINEIN) sem track no AudioFlinger (H1); FM direto ao PT2313 (H2) não descartado | **provável** — qualquer das hipóteses termina a jusante do Android, no mesmo estágio de EQ (`NWD_REVERSE_ENGINEERING.md:538`, "INF") | **não verificado** / **não verificado** |
| **Bluetooth música (A2DP)** (`com.bt.bc03`) | **confirmado** que há track do `com.bt.bc03` no mixer (`F/dumpsys_media_audio_flinger.txt:121`, stream 3, 44,1 kHz, inativa na captura; `F/ps.txt:146`); que ela carrega o A2DP ao tocar: **provável** | **confirmado** primary (idem) | **provável** codec/I²S (mesmo `audio.output.active`) | **provável** — igual ao player local | **não verificado** / **não verificado** |
| **Bluetooth chamada (SCO/HFP)** | **provável** fora do AudioFlinger: SCO via tinyalsa no `gocsdk` (`K2001N_HARDWARE_MATRIX.md:222`); rotas `phone_play_route`/`com-ap-bt` no HAL (strings) | **provável** (strings) | **provável** rota BT↔AP no codec | **não verificado** | **não verificado** / **não verificado** |
| **Android Auto** (`br.os308.shell:aa`) | **confirmado** — tracks do `br.os308.shell:aa` no mixer (`F/dumpsys_media_audio_flinger.txt:122-123`; `F/ps.txt:132`; 48 kHz → mixer 44,1 kHz) | **confirmado** primary | **confirmado** `AUDIO_CODEC,AUDIO_I2S` | **provável** — EQ nativo a jusante. **Risco de EQ duplo:** o DSP do 308 OS (AudioMixer do motor AA, `AUDIO_DSP.md:32`) vem ANTES; o nativo (graves/agudos) DEPOIS | **não verificado** / **não verificado** |

Notas: (1) RCA e Taramps são hardware externo/de bancada: nenhuma evidência offline em nenhuma linha. (2) A coluna E só é "confirmada" até `Hardware.setAudioParamArm`; o efeito físico exige teste de audição em campo (nível 4 do repositório). (3) "Mesma etapa para todas as fontes" é inferência (a NWD aplica o IC de áudio do sistema, `NWD_REVERSE_ENGINEERING.md:538`), não medição.

## 4. O que o código novo faz com isso

`media/NativeAudioStateRepository.java` embrulha `NwdEqBaseline` (leitura de `Settings.System`, só leitura), `NwdMediaGuard` (tx 6 tipado, `arm_ctrl_ic == 1`, faixas `mcu_max_*`, intervalo ≥ 100 ms) e `NwdMediaControl`/`NwdMediaBinderLink` (envio). Quatro níveis por controle: **solicitado** (comando montado) → **aceito** (transact sem recusa; não prova hardware) → **publicado** (leitura de volta igual) → **efeito confirmado** (só o botão "Confirmei no som", persistido por valor; some se o valor publicado mudar, se recapturar ou reaplicar).
- **Sem tx 31.** Bandas 11..20 aparecem como **leitura** (`dsp_eq_*`) com motivo: sem `dsp_max_eq` no campo, tx 31 força preset 0 e recalcula agudos/graves, e o portão de referência (`NwdEqReference.requiredKeys(-1)` = sem cobertura) já recusaria. O guarda **não foi alterado**.
- Apenas tx 6 pela `NwdMediaControl.eqSendAndWait` (recusa qualquer outra transação); o `Reader` do repositório não tem método de escrita; nada roda no boot, na construção ou em `onShow`.
- Ordem = a do `NwdEqBaseline.restorePlan()` (teste compara): preset OU graves/médios/agudos, depois grave pesado, fader, balanço, loudness. Com preset ≠ 0 só o preset é enviado (tons "definidos pelo preset"); com perfil personalizado e preset ativo ≠ 0 os três tons são reenviados mesmo que o Settings já tenha o valor (o lido é do ajuste personalizado).
- Cópia persistente "som anterior" gravada ANTES do primeiro envio (arquivo próprio, nunca o da referência "como estava"); sem cópia gravada nada sai. "Restaurar som anterior" reenvia essa cópia e não a apaga. Se nada difere, não envia nem sobrescreve a cópia.
- "Meu som — Peugeot 308" = leitura real capturada (nunca o perfil de 31 pontos; `NwdReferenceProfile.NATIVE_CONTRACT_CONFIRMED` continua `false`).

## 5. Prova de software × pendente de hardware

| Item | Estado |
|---|---|
| Lógica (níveis, recusa sem cópia/sem perfil/sem ARM, só tx 6 e só suportados, intervalo, ordem = `restorePlan`, restauração, confirmação por valor, nenhuma escrita) | **provado em JVM**: `app/src/test/.../media/NativeAudioStateRepositoryTest.java` (29 testes) contra `FakeCentral`, **SIMULADO** (guarda REAL; Settings fictício) |
| nwdsim (flavor Setting) | tx 6: reflete o valor na chave de Settings (`nwdsim/src/setting/.../SettingSimService.java:28-42`, `SettingsBridge.put` `:39`) = readback existe, mas só em **emulador** (Parcel/Settings reais; `SettingContractTest` só confere o descritor). tx 31: só memória/log, **sem readback** (`:43-52`) e semeia `dsp_max_eq=14` (`SimMaps.java:45`) enquanto a central real não publica. **Pendente:** rodar ler→aplicar→readback no AVD API 25 com a UI nova (rotular SIMULADO). |
| Efeito sonoro do tx 6 na central | **não verificado**: exige audição em volume controlado (botão "Confirmei no som") |
| `Hardware.setAudioParamArm` → PT2313/driver | **não verificado** (framework não coletado; pedir no runbook de campo, sem executar agora) |
| FM/BT/AA/local mantêm funcionamento após aplicar; sem EQ duplo; sobrevive a reinício | **não verificado** (campo) |
| Valor de `eq_force_32_segment`; `dsp_max_eq`; AudioFlinger com FM e A2DP tocando | **não coletados** — itens para a próxima visita (leituras apenas) |

Reaplicação automática no boot: implementada na vc48 (`NativeAudioBootCoordinator`), **desligada por padrão**. Exige perfil ouvido e confirmado pelo usuário, uma tentativa por inicialização. Sem prova em campo: ver `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md`.
