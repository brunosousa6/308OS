# AUDIO_SOURCE_CAPABILITIES — o que o 308 OS controla no áudio, por fonte (R09-04)

**Data:** 2026-12-15 · **Fase:** OFFLINE (só leitura de código/docs já em disco; nada executado na central) · **Agente:** android-developer
**Para:** projeto da tela "308 Audio" (`04_308_AUDIO.md`, 1024x600). Este documento não altera código.

**Rótulos** (cada fato leva um):
- **CONFIRMADO_EM_FONTE** = lido em código do 308 OS ou no jadx da NWD (arquivo:linha).
- **CONFIRMADO_EM_CAMPO** = só com documento de campo citado. Fontes de campo usadas aqui: `F` = `diagnostics/campo_20261210_rom08/pacotes/p01_rodando_182122/settings.txt` (captura real, 2026-12-10); `VC48` = `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md:56-64` (2026-12-13); `ST` = `STATUS.md`, entrada "2026-12-15 08:01 · vc49 confirmada em campo" (reboot real, 2026-12-15).
- **PROVAVEL** = inferência forte, lacuna declarada.
- **NAO_VERIFICADO** = sem evidência. **Todo efeito AUDÍVEL de qualquer controle é NAO_VERIFICADO**: nenhum documento de campo registra o ouvido do usuário confirmando efeito.

**Siglas de caminho:** `APP` = `android/app/src/main/java/br/os308/shell`; `J` = `diagnostics/nwd_re/session_20261127_121524_full/jadx`; `SS` = `J/com.nwd.setting.service/sources/com/nwd/setting/service`; `MA` = `SS/audio/McuAudioManager.java`; `REPO` = `APP/media/NativeAudioStateRepository.java`; `GUARD` = `APP/media/NwdMediaGuard.java`.

**Não prometer EQ de 32 bandas.** Nada neste documento autoriza essa promessa (ver 2.4).

---

## 0. Cinco achados que mudam o desenho da tela

1. **O hardware tem UM ajuste global; não existe perfil nativo por fonte.** `mcu_current_source=0` cobre Android Auto, player e BT A2DP juntos (`docs/research/NWD_AUDIO_KEYS_CONTRACT.md:111`, CONFIRMADO_EM_FONTE; campo `F`: `mcu_current_source=0`; FM = 4). "Perfil nativo por fonte" só seria possível reenviando tx 6 a cada troca de fonte, isto é, um **segundo aplicador automático** (proibido por 04 §Persistência e por este documento, seção 4). Por fonte, só o DSP digital do app diferencia (e só em player e mídia do AA).
2. **Não há "Bass Boost" nativo.** O EqScreen atual rotula o tx 6 **tipo 7** (`mcu_heavy_bass`) como "Bass Boost" (`APP/screens/EqScreen.java:963` `CH_NAMES`; `APP/audio/EqScene.java:11` `TYPES={7,2,1,0,17}`; as cenas enviam o tipo 7 em `EqScreen.java:1185-1195`). O contrato 04 diz que "Grave pesado NWD" não é sinônimo de BassBoost, e `AudioCapability` não oferta `HEAVY_BASS_UNVERIFIED` (`APP/audio/AudioCapability.java:51`). A UI nova precisa renomear/ocultar. Bass Boost real = o shelf de graves do `:audiodsp` (só player e mídia do AA).
3. **O tom ATIVO é calculável sem transação nova.** Com `arm_ctrl_ic=1`, a NWD guarda em `Settings` o ajuste *personalizado* e, com preset 1..5, o preset recarrega outra tabela. Tabela `ASP_EQ` `[agudos, médios, graves]` (`MA:72`): preset 1 = 7/7/7, 2 = 5/11/5, 3 = 11/6/11, 4 = 10/6/5, 5 = 9/5/8 (CONFIRMADO_EM_FONTE). A leitura `getAudioParam` (tx 7, `J/com.nwd.setting.service/.../SettingFeature.java:188-193` → `MA:274-334`) devolve esse valor ativo, mas o app **não usa tx 7** e o guarda não a permite (ver 1.3). A tela deve mostrar "ativo (calculado pelo preset)" vs "personalizado gravado".
4. **Já existem três caminhos de envio/restauração e um coordenador de boot.** A UI nova deve **só se encaixar** neles (seção 4). Restrição dura: todo envio manual precisa passar por `NwdMediaControl.eqSet`/`eqSendAndWait`, porque é isso que chama `markManualEq` e aborta a janela de boot (`APP/media/NwdMediaControl.java:113-125,445-448`).
5. **O `:audiodsp` não é efeito de sessão Android.** No player é PCM em linha antes do `AudioTrack` (`ChainDspStage`); no Android Auto é o canal de mídia ID_AUD=6 dentro do mixer do processo `:aa` (`MediaDsp.kt`). `AudioEngine` (Equalizer/BassBoost do framework) é **código morto** (nenhum `new AudioEngine` em `android/app/src`; `open()` devolve `false` em `OWN_SESSION`, `AudioEngine.java:51`) e `LoudnessEnhancer` **não é usado em nenhum `.java`/`.kt` de `android/`** (grep em `src/**`, fora de `build/`). Única outra ocorrência de `audiofx` na saída de áudio: um `Equalizer` **dummy** na sessão do `AudioTrack` do AA, só se a pref `attach_hw_dsp_equalizer` (padrão `false`) estiver ligada (`aaengine/.../decoder/audio/PcmOutput.kt:66-68`, `utils/Settings.kt:900-903`); não é EQ do usuário. FM, BT A2DP e SCO não têm DSP do app no caminho (2.2, 2.3).

---

## 1. Controles nativos (`SettingFeature`, tx 6 tipo N)

### 1.1 Nomenclatura (evitar confusão tx × tipo)

`SettingFeature.java` (NWD): **tx 6** = `setAudioParam(type, value)` (`:181-187`); **tx 7** = `getAudioParam(type)` (`:188-193`); **tx 8** = `setGainParam` (`:194-200`); **tx 17** = `setMixedRatio` (`:248-252`, **não** é loudness); **tx 31** = `setDspAudio(byte band, byte value)` (`:322-328`); **tx 32** = `getDspAudio` (`:329-334`). Em "tx 6 tipo 17" o 17 é o *tipo* (loudness), não a transação. CONFIRMADO_EM_FONTE.

Caminho de escrita (CONFIRMADO_EM_FONTE até o `Hardware`): `SettingManager.setAudioParam` (`SS/SettingManager.java:1341-1343`) → `MA:490-508`: com `arm_ctrl_ic` verdadeiro chama `SettingManager.setAudioParamArm(type,value)` (reflexão `android.os.Hardware.setAudioParamArm`, `SettingManager.java:1041-1044`, exceções engolidas) e `saveAudioParamArm` (espelha em `Settings.System`, `MA:364-466`). **O que `Hardware.setAudioParamArm` faz depois (driver/PT2313) é NAO_VERIFICADO** (framework não coletado; `docs/research/AUDIO_NATIVE_PATH.md` §1).

### 1.2 Tabela de controles

Whitelist do guarda: tipos 0, 1, 2, 5, 7, 12, 13, 17 (`GUARD:302-305`). Intervalo mínimo entre ajustes: 100 ms (`GUARD:61,344`). Leitura de volta usada pelo app = chave de `Settings.System` (somente leitura), via `NwdEqBaseline` (`APP/media/NwdEqBaseline.java:16-37`, `NwdMediaControl.readBaseline` `:525-536`). Faixa = o que o guarda aceita (`GUARD:315-323`).

| Nome (UI hoje) | tx 6 tipo | Chave `Settings.System` (readback) | Faixa no guarda | Valor em campo `F` | Readback existe? | Escrita usada hoje pelo app | NWD: grava/efeito (classe:linha) | Classe do fato |
|---|---|---|---|---|---|---|---|---|
| Agudos (treble) | 0 | `mcu_treble` | 0..`mcu_max_treble_tenor_bass_volume` (14 em `F`) | 10 | SIM, Settings (CONFIRMADO_EM_CAMPO `F`). tx 7 existe, **não usada** | `EqScreen.java:985` → `NwdMediaControl.eqSet:113`; `REPO:471` (apply/restore/boot) | `MA:370-376`: grava `mcu_eq=0` (força preset personalizado) + `mcu_treble`; `setAudioParamArm(0,v)` | CONFIRMADO_EM_FONTE (código); efeito audível NAO_VERIFICADO; elo PT2313 PROVAVEL |
| Médios (tenor) | 1 | `mcu_tenor` | idem (0..14) | 6 | SIM, Settings | idem | `MA:377-383` idem, grava `mcu_tenor` | NAO_VERIFICADO se o hardware tem banda de médios: o PT2313 não tem médios documentados (`docs/research/AUDIO_DSP.md:137`, PROVAVEL); `AudioCapability.MID_VENDOR_UNVERIFIED` não é ofertado (`:51`) |
| Graves (bass) | 2 | `mcu_bass` | idem (0..14) | 12 | SIM, Settings | idem | `MA:384-390` idem | idem agudos |
| Preset | 5 | `mcu_eq` | 0..5 (fixo no guarda, `GUARD:319`; combina com `ASP_EQ` de 6 linhas `MA:72`) | 1 | SIM, Settings | `EqScreen.sendPreset:1197-1201`; `REPO:520-536` | `MA:391-448`: recarrega `ASP_EQ[preset]` em 0/1/2 via `setAudioParamArm` e grava `mcu_eq`; 0 = tabela personalizada (`mcu_treble/tenor/bass`) | CONFIRMADO_EM_FONTE; nomes dos presets NAO_VERIFICADO (a UI atual diz "nomes não verificados") |
| Grave pesado (`mcu_heavy_bass`) | 7 | `mcu_heavy_bass` | 0..14 (o guarda usa a faixa dos tons, `GUARD:317`; faixa própria da NWD para o tipo 7 não foi vista, PROVAVEL) | **14 (= máximo)** | SIM, Settings | `EqScreen` rotula "Bass Boost" (`:963`, `CH_NAMES[0]`, faders `EqScene.TYPES[0]=7`); `REPO` no plano | `MA:449-452`: só `notifyAudioDataChange` + grava `HEAVY_BASS`; `initVolume` **não reenvia** ao hardware no boot: só 5, 17, 12 e 13 (`MA:596-599`; ver também `VC48:23` e comentário `REPO:658`) | efeito físico NAO_VERIFICADO (não é controle padrão do PT2313, `AUDIO_DSP.md:139`); valor em `F` está no teto |
| Fader (frente/trás) | 12 | `mcu_fader` | 0..`mcu_max_balance_fader` (14 em `F`) | 7 (centro) | SIM, Settings | `EqScreen.java:1110,1112` (SoundStageView envia 13 e 12) | `MA:453-456` grava `mcu_fader`; reset de boot = 7 (`MA:542`) | CONFIRMADO_EM_FONTE; elo PT2313 PROVAVEL |
| Balanço (E/D) | 13 | `mcu_balance` | idem (0..14) | 7 (centro) | SIM, Settings | idem | `MA:457-460`; reset de boot = 7 (`MA:543`) | idem. **Sentido L/R e frente/trás não conferido no carro** (a UI tem "Inverter lados/frente", `EqScreen.java:1153-1156`) |
| Loudness | 17 | `mcu_state_equal` (`SettingTableKey.java:32` = `EQUAL`; `NwdEqBaseline.K_LOUDNESS`) | 0..1 (fixo, `GUARD:320`) | 1 | SIM, Settings | `EqScreen.java:1118,1193` | `MA:461-464`; reset de boot = 0 (`MA:545,552`) | CONFIRMADO_EM_FONTE; efeito NAO_VERIFICADO; "loudness" no PT2313 = PROVAVEL (`AUDIO_DSP.md:136`) |
| Volume do sistema | **14** | `mcu_system_volume` | **fora da whitelist** (`GUARD:303-305`) | 19 | SIM, Settings | **nenhuma** | `MA:495-497` → `setSystemVolume`; faixa 0..`mcu_max_volume`=40 (`F`); NWD zera para o padrão no boot do serviço (`NWD_AUDIO_KEYS_CONTRACT.md:63`) | CONFIRMADO_EM_FONTE (que o 308 OS NÃO escreve). Ver 5 e 6 |
| Efeitos DSP da NWD (`mcu_dsp_trubass/speaker/definition/center/focus/space/srs`) | 18..24 (inferido de `mAudioParam[18..24]`, `MA:562-568`) | `mcu_dsp_*` | **fora da whitelist** | 0 em todos | SIM, Settings | nenhuma | só relevantes para o DSP AK7735/AK7604, **ausente** nesta central (`arm_ctrl_dsp=0`, `sys.nwd.hw.has.dsp=0`) | PROVAVEL não aplicável |
| Bandas 10 (`dsp_eq_32hz..16Khz`) | **tx 31** (não tx 6), bandas 11..20 | `dsp_eq_*` | `0..dsp_max_eq` — **`dsp_max_eq` ausente em `F`** | 2..6 (`AUDIO_NATIVE_PATH.md:14`) | Settings sim; `getDspAudio` tx 32 existe, não usada | **nenhuma** (`REPO:57-60` só lê; `NwdMediaGuard.Command.eqSetDsp` existe `:117` mas nada na UI o chama) | `SS/audio/DspAudioManager.java:104-144`: força preset 0, regrava as 10 bandas e recalcula graves/agudos = Σ·14/30, só `setAudioParamArm(0)` e `(2)` | CONFIRMADO_EM_FONTE. Efeito: tx 31 vira **2 controles** (graves/agudos), não 10. `dsp_max_eq`: só lido pelo audioset (`CommonAudioEffectFragment.java:176`, `CommonAudioStorageFragment.java:131`); nenhum escritor foi achado em `com.nwd.setting.service` nem `com.nwd.audioset` (NAO_VERIFICADO quem o publica) |
| Ganho de fonte | tx 8 `setGainParam` | — | **proibido** (`AudioPolicy.java:80-83`; guarda recusa tx ≠ 6/31, `GUARD:328`) | — | tx 8/9 `getGainParam` existe | nenhuma | vai ao MCU por `AudioProtocalUtil.requestSetGainParam` (`MA:510-512`) | CONFIRMADO_EM_FONTE; não oferecer |

Notas:
- **Neutro = 7** (padrão de fábrica de fader/balanço/tons: `MA:542-543,546-548`; preset 1 = 7/7/7, `MA:72`); a UI atual centra em `max/2` (`EqScene.center`, `EqScene.java:15`) = 7 com `max=14`. CONFIRMADO_EM_FONTE.
- `mcu_max_*=14` em `F` (CONFIRMADO_EM_CAMPO). Se `mcu_max_*` não for lido, o guarda recusa (`RANGE_UNKNOWN`, `GUARD:338`).
- Tipos 0/1/2 forçam `mcu_eq=0` (preset personalizado). Mudar um tom por slider **abandona o preset** — a UI precisa deixar isso explícito.
- Em `F` (`mcu_eq=1, mcu_bass=12, mcu_treble=10, mcu_tenor=6`) os três tons lidos **não** são o som ativo: com preset 1 a NWD aplica 7/7/7 e os três valores são só a memória do ajuste personalizado (`VC48:22`, CONFIRMADO_EM_CAMPO).

### 1.3 Leitura (readback) — o que existe e o que o app usa

| Via | Existe | Usada pelo app | Observação |
|---|---|---|---|
| `Settings.System` (chaves da tabela acima) | SIM | **SIM** (`NwdMediaControl.readBaseline:525`, `readSnapshot:422`, `readSetting:438`) | É o valor *gravado* pela NWD, não prova efeito. Com preset ≠ 0 os 3 tons lidos são do ajuste personalizado (`REPO:360-362`). |
| `getAudioParam` (tx 7) | SIM (`SettingFeature.java:188-193`) | **NÃO** | Para tipos 0/1/2 com `arm_ctrl_ic` devolve o valor ATIVO por preset (`MA:274-283` → `getAudioParamArm:285-334`). Usá-la exige liberar tx 7 no `NwdMediaGuard` (congelado, ver 5). |
| `Hardware.getAudioParam*` (hardware real) | NAO_VERIFICADO | NÃO | Não há leitura do chip; a NWD só reflete o que ela mesma gravou. |

### 1.4 Quatro níveis de prova por controle (já implementados)

`REPO:11-25`: solicitado → aceito pelo serviço → publicado de volta (Settings igual) → efeito confirmado (só o botão do usuário, `confirmEffect` `REPO:558`, persistido por valor em `nwd_native_effect`). `AudioCapability.Status` espelha: `UNAVAILABLE < AVAILABLE_UNVERIFIED < REQUESTED < PUBLISHED < EFFECT_CONFIRMED_BY_USER` (`AudioCapability.java:32`). A UI nova deve reutilizar os mesmos níveis e selos.

---

## 2. Matriz fonte × capacidade

### 2.1 Fatos de rota (base da matriz)

| Fato | Evidência | Classe |
|---|---|---|
| `arm_ctrl_ic=1`, `audio_ic=1`, `arm_ctrl_dsp=0` | `F` (`settings.txt:98-104`); `AUDIO_NATIVE_PATH.md:24` | CONFIRMADO_EM_CAMPO |
| AudioFlinger sem cadeia de efeitos ("0 Effect Chains") no instante da captura | `AUDIO_NATIVE_PATH.md:9,30` (`F/dumpsys_media_audio_flinger.txt:124`) | CONFIRMADO_EM_CAMPO (só para aquele instante) |
| EQ nativo está **a jusante** do mixer Android (tx 6 não passa pelo AudioFlinger) | `AUDIO_NATIVE_PATH.md:9` | CONFIRMADO_EM_FONTE (código) / PROVAVEL (campo) |
| PT2313 em I²C-1 0x44, ligado | `docs/firmware/K2001N_HARDWARE_MATRIX.md:80` (DTB lido do eMMC) | CONFIRMADO_EM_FONTE (DTB). Nota: a mesma matriz, linha 232, marca "presença: não verificado" (módulo carregado sem probe). Autoridade adotada: §0.1 linha 80, como em `AUDIO_DSP.md:112` |
| `Hardware.setAudioParamArm` escreve no PT2313 | — | **NAO_VERIFICADO** |
| FM: rota analógica (H1 via codec LINEIN no AudioFlinger **ou** H2 direto ao PT2313) | `AUDIO_DSP.md:80-94` (strings do HAL, QN8035 I²C 0x10) | NAO_VERIFICADO (H1/H2 abertas) |
| SCO/HFP: via tinyalsa dentro do `gocsdk_xr829`, fora do AudioFlinger | `K2001N_HARDWARE_MATRIX.md:222`; `AUDIO_DSP.md:72-73` | CONFIRMADO_EM_FONTE (`DT_NEEDED libtinyalsa`) / PROVAVEL (consequência) |
| A2DP: há track de `com.bt.bc03` no mixer (inativa na captura); que carregue o A2DP: PROVAVEL | `AUDIO_NATIVE_PATH.md:42` | CONFIRMADO_EM_CAMPO (track existe) / PROVAVEL |
| Android Auto: tracks de `br.os308.shell:aa` no mixer, 48→44,1 kHz | `AUDIO_NATIVE_PATH.md:44` | CONFIRMADO_EM_CAMPO |

### 2.2 Onde o `:audiodsp` é aplicado hoje (qual "sessão")

| Ponto | Mecanismo | Evidência | Classe |
|---|---|---|---|
| **Player local** (motor próprio `PlaybackSession`) | `MediaExtractor → MediaCodec → DspChain (PCM) → AudioTrack`; DSP em linha, **não** é efeito de sessão. O `AudioTrack` recebe o ID de `OwnAudioSession` (`LocalPlayer.java:385-386`, `ChainDspStage.Factory(DspSettings.get(app))`) | `APP/player/LocalPlayer.java:31-34,385-386` | CONFIRMADO_EM_FONTE |
| **Player local, fallback** `MediaPlayer` | **SEM DSP** (codec/formato não atendido; `dspActive()`/`dspNote()`) | `LocalPlayer.java:32-34`; `SourceStatus.player:52-64` | CONFIRMADO_EM_FONTE |
| **Android Auto — mídia** (canal ID_AUD=6, `isMediaSink`) | `MediaDsp.kt` dentro do processo `:aa`, em `AudioMixer.renderChannel`, antes do ganho/ducking/limitador do mixer. Config chega do Shell por Binder em JSON (`DspSettings` listener → `AndroidAaEngine.sendDsp`, `AndroidAaEngine.java:44,146`). **Sem config recebida = bypass bit-exato** | `android/aaengine/.../MediaDsp.kt:10-28,35-39`; `SourceStatus.androidAuto:67-91` | CONFIRMADO_EM_FONTE |
| **Android Auto — navegação/voz/sistema/chamada/mic** | não recebem DSP | `MediaDsp.kt:16-18`; `AUDIO_DSP.md:158` | CONFIRMADO_EM_FONTE (decisão) |
| **Sessão global 0 / outros apps (Spotify etc.)** | **nenhum DSP do app**. `AudioEngine` abriria `Equalizer`+`BassBoost` do framework só na sessão 0 experimental (`AudioEngine.java:52-57`, gate `GlobalSettingsPort.allowed(IS_LAUNCHER)` `:32`), mas **nunca é instanciado** | `AudioEngine.java:16-62`; grep `new AudioEngine` = 0 em `android/app/src` | CONFIRMADO_EM_FONTE |
| `android.media.audiofx.LoudnessEnhancer` | **não usado** em nenhum `.java`/`.kt` de `android/**/src` (grep 2026-12-15, inclui `aaengine` Kotlin) | — | CONFIRMADO_EM_FONTE |
| `android.media.audiofx.BassBoost` | só em `AudioEngine.java:55` (código morto) | — | CONFIRMADO_EM_FONTE |
| `android.media.audiofx.Equalizer` | `AudioEngine.java:54` (morto) e **dummy** no `AudioTrack` do AA com `attach_hw_dsp_equalizer=true` (padrão `false`; efeito: "forçar roteamento HW DSP", sem ajuste de banda) | `aaengine/.../PcmOutput.kt:66-68`; `Settings.kt:900-903` | CONFIRMADO_EM_FONTE (código); se a pref está ligada na central: NAO_VERIFICADO |
| `NoiseSuppressor`/`AEC`/`AGC` | só no microfone do AA (`MicRecorder.kt:13-15`), não na saída | — | CONFIRMADO_EM_FONTE |

Capacidades do `:audiodsp` (`android/audiodsp/.../DspConfig.java`): EQ gráfico **10 bandas** 31/62/…/16k Hz, Q 1,41, ±12 dB (`:18-22`); até 8 filtros paramétricos (`:26`); pré-amp −12..+6 dB com pré-amp automática (`:23-24`, doc `:11-12`); **"Bass boost" = shelf de graves** de freq ajustável (padrão 90 Hz), máx. +6 dB (`:25,186-187,241`); HPF e LPF de 20..400 Hz, ordem 2 ou 4 (`:248-257`); limitador (teto padrão −1 dBFS, `:27,192`). **Não há "loudness contour"**: o preset "Loudness leve" (`DspPresets.java:16,20,43`) é só uma curva de EQ. Presets do DSP: Plano, Graves suaves, Voz, Rock, Clássico, Loudness leve (`DspPresets.java:20`). Tudo CONFIRMADO_EM_FONTE; qualidade/CPU no T3 NAO_VERIFICADO (`AUDIO_DSP.md:239`).

Persistência do DSP: `DspSettings` (`APP/audio/DspSettings.java:18`: arquivo `308os_dsp`, chave `dsp_cfg_<perfil>`; **perfil de motorista, não de fonte**; `save()` notifica player e ponte do AA, `:56-61`). Um único `DspConfig` vale para player **e** AA ao mesmo tempo.

### 2.3 Matriz

Legenda: **SIM** = há caminho de código e de sinal; **NAO** = não há caminho (ou é proibido); **NAO_VERIFICADO** = o app envia/aplica, mas o efeito/rota não foi provado. Colunas: **PT2313 nativo** (tx 6, 7 tipos, único ajuste global), **DSP digital** (`:audiodsp`), **EQ gráfico** (10 bandas do DSP; "nativo" = só tons).

| Fonte | Nativo PT2313 (tx 6) | DSP digital (`:audiodsp`: bass boost shelf, HPF/LPF, limitador, pré-amp) | EQ gráfico | Evidência |
|---|---|---|---|---|
| **FM** (NWD `radio`, `mcu_current_source=4`) | NAO_VERIFICADO: o app envia (guarda não filtra por fonte), mas sem prova de efeito; vale H1 e H2 (`AUDIO_DSP.md:91-92`) | **NAO**: o DSP do app nunca está no caminho (`SourceStatus.radio:97`, `AudioRouteState.java:19-20`) | **NAO** (10 bandas = só DSP). Nativo: só tons/preset, NAO_VERIFICADO | `SourceStatus.java:25,97`; `AudioRouteState.java:19-20`; `AUDIO_NATIVE_PATH.md:41` |
| **Música BT NWD** (A2DP `com.bt.bc03`, fonte 0) | NAO_VERIFICADO: mesmos controles globais, sem prova | **NAO**: sem DSP do app na rota (sem efeitos no AudioFlinger; DSP só em player e AA). Audio digital roteável por DSP **não provado** | **NAO** (idem) | `SourceStatus.bluetooth:94`; `AudioRouteState.java:19-20`; `AUDIO_NATIVE_PATH.md:42` |
| **Android Auto — mídia** | NAO_VERIFICADO (global); risco de EQ duplo com o DSP do app (DSP vem **antes**, nativo **depois**) | **SIM** no código (canal ID_AUD=6, bypass até receber config); "processado agora" só com telemetria `AaStats` recente | **SIM** via DSP (10 bandas + paramétrico); nativo = só tons | `MediaDsp.kt:10-28`; `SourceStatus.androidAuto:67-91`; `AudioCapability.defaults:55-59` |
| **Android Auto — navegação/voz** | NAO_VERIFICADO (segue o ajuste global) | **NAO** | **NAO** | `MediaDsp.kt:16-18` |
| **Player 308 OS** (motor próprio) | NAO_VERIFICADO (global) | **SIM** (DSP em linha, toda a faixa; **SEM DSP** no fallback `MediaPlayer`) | **SIM** via DSP | `LocalPlayer.java:31-34,385-386`; `SourceStatus.player:52-64` |
| **Chamada/SCO** | **NAO alterar** (contrato 04; `AudioCapability` deixa tudo `UNAVAILABLE`, `:48`; boot e envio bloqueiam em chamada, `NativeAudioBootCoordinator.Gate:336`) | **NAO** | **NAO** | `AudioCapability.java:48`; `AUDIO_DSP.md:99-100`; `K2001N_HARDWARE_MATRIX.md:222` |

Sobre o PT2313: o 04 espera "Volume/fader/balanço/bass/treble/loudness" do chip. Isso é PROVAVEL pelo datasheet resumido (`AUDIO_DSP.md:121`; ±14 dB e passos NAO_VERIFICADO, `:122-123`; variante PT2313/L/E NAO_VERIFICADO, `:124`). Médios, preset, grave pesado e as 10 bandas **não** são recurso físico documentado do PT2313 (`AUDIO_DSP.md:137-140`).

Atenção à doutrina da UI: `AudioRouteState.chain()` escreve "→ PT2313 →" como fato (`AudioRouteState.java:41`). O elo `setAudioParamArm → PT2313` é NAO_VERIFICADO; recomenda-se "(PT2313, provável)" no rodapé, sem mudar a política.

### 2.4 Resposta curta sobre "32 bandas" e "31 pontos"

- **tx 31 = 10 bandas** de oitava, 32 Hz..16 kHz (`DspAudioManager.java:37-46`, `SettingTableKey.java:82-94`), que no ramo ARM-IC viram 2 ajustes (graves/agudos). Bloqueado em campo por `dsp_max_eq` ausente (`GUARD:340-341` → `RANGE_UNKNOWN`). CONFIRMADO_EM_FONTE.
- A tela de 32 bandas da NWD (`DspFrequencyDeliverFragment`) **não** usa tx 31: manda 32 triplas por quadro MCU (`AudioProtocalUtil.java:252-272`) e é provavelmente "falsa" (colapsa 32→10) nesta central: `getAudioType` = 255 e `eq_force_32_segment` **não coletado** (`AUDIO_NATIVE_PATH.md:16-17`). PROVAVEL/NAO_VERIFICADO.
- O perfil do proprietário (`NwdReferenceProfile.BANDS = 31`, `NATIVE_CONTRACT_CONFIRMED = false`, `NwdReferenceProfile.java:27,33`) é **referência**: não há conversão válida para 10 bandas nem para 3 tons. A UI pode mostrá-lo como curva de referência e, no DSP digital, "aproximar" **só** se o usuário pedir e só no player/AA. Não prometer EQ de 32 bandas.

---

## 3. `com.nwd.audioset` e `com.nwd.setting.service`

Fonte dos fatos de manifesto: `diagnostics/nwd_re/deep/man_com.nwd.audioset.txt` e `man_com.nwd.setting.service.txt` (resumos gerados). A pasta `resources/` do jadx destes dois pacotes está **vazia**; o `AndroidManifest.xml` bruto não está no disco. Portanto "nenhum provider **listado no resumo**" ≠ "não há providers" (PROVAVEL que não haja).

### 3.1 `com.nwd.audioset` (v20230131.1.1.3.4, processo próprio)

| Tipo | Componente | Exportado | Permissão | Intent-filter | Fonte |
|---|---|---|---|---|---|
| Activity | `com.nwd.audioset.home_horizontalActivity` | sim | nenhuma | `android.intent.action.MAIN` | `man_com.nwd.audioset.txt:4` |
| Service | `com.nwd.dsp.utils.DspServices` | sim | nenhuma | `com.nwd.ACTION_DSP_SERVICE` | `:5` |
| Service | `com.nwd.audioset.spectrum.StartLockService` | sim | nenhuma | `com.nwd.ACTION_DSP_StartLockService` | `:6` |
| Receiver | `com.nwd.audioset.utils.StartReceiver` | sim | nenhuma | `BOOT_COMPLETED` | `:7` |
| Activity | `com.nwd.audioset.wxapi.WXEntryActivity` | sim | nenhuma | — | `:8` |
| Provider | nenhum listado no resumo | — | — | — | — |

Permissões pedidas: WRITE_SETTINGS, MANAGE_ACTIVITY_STACKS, RECEIVE_BOOT_COMPLETED, INTERNET, READ_PHONE_STATE, etc. (`:2`). CONFIRMADO_EM_FONTE (resumo).

**Comportamento no boot (importante):**
- `StartReceiver.onReceive` inicia `DspServices` (`J/com.nwd.audioset/.../utils/StartReceiver.java:16-21`).
- O **kernel** também inicia `com.nwd.ACTION_DSP_SERVICE` junto com `ACTION_SETTING_SERVICE` (`J/com.nwd.kernel/.../service/KernelService.java:413-414`, `startServiceSafely`) e na ligação do MCU se `isDspAudioIc` (`MCUDeviceManager.java:583-584`). CONFIRMADO_EM_FONTE.
- `DspServices`: lê o tipo de áudio; se `audioType == 255` **e** `eq_force_32_segment == 1`, roda `initForce32Segment` (colapsa 32→10 e chama `setDspAudio(11..20)` = tx 31; `DspServices.java:78-97`); se 5 ou 6, `init()`. Ao voltar do ACC (`mcu_state` 0→1) roda `init()` (`:116-129`). CONFIRMADO_EM_FONTE.
- **Risco:** `eq_force_32_segment` não foi coletado; se for 1 nesta central, o `audioset` mexe no preset/tons no boot e **concorre** com o restaurador do 308 OS (a corrida do agudo na vc48 foi o `init audio` da NWD sobrescrevendo, `VC48:64` CONFIRMADO_EM_CAMPO; a causa não foi atribuída ao `audioset`). NAO_VERIFICADO.

### 3.2 `com.nwd.setting.service` (v3.3.8; o resumo registra `uid com.nwd.kernel.setting` e `debuggable=True`, sem o manifesto bruto para confirmar sharedUserId)

| Tipo | Componente | Exportado | Permissão | Intent-filter | Fonte |
|---|---|---|---|---|---|
| Service | `…setting.service.SettingService` (Binder `SettingFeature`) | sim | nenhuma | `com.nwd.setting.service.ACTION_SETTING_SERVICE` | `man_com.nwd.setting.service.txt:4` |
| Receiver | `…tips.TipsReceiver` | sim | nenhuma | `com.nwd.ACTION_TIPS_*` (INSERT_DISK/SD/USB, CONNECT_IPOD, STOP_360_RECORD) | `:5` |
| Service (não exportados) | `MemorySettingService`, `PresetMcuUpdateService`, `UpdateResetService`, `GPSMonitorService` | não | — | — | `:6-9` |
| Receiver **dinâmico** | `SettingManager` (registrado em código): `ACTION_KEY_VALUE`, `ACTION_SET_MUTE`, `ACTION_REQUEST_SET_SYSTEM_VOLUME` etc., **sem permissão** | (em código) | nenhuma | — | `NWD_AUDIO_KEYS_CONTRACT.md:42` (`SettingManager.java:843-865`) |
| Provider | nenhum listado no resumo | — | — | — | — |

Permissões: WRITE_SETTINGS, MODIFY_AUDIO_SETTINGS, REBOOT, INSTALL_PACKAGES, DELETE_PACKAGES, DEVICE_POWER etc. (`:2`).

### 3.3 Quem depende deles

| Dependente | Em quê | Fonte | Classe |
|---|---|---|---|
| `com.nwd.radio` | `startActivity` **explícito** em `com.nwd.audioset.home_horizontalActivity` (botão EQ do rádio), em `try/catch` com fallback para `com.android.car.setting` (`ref0=setAudioEq`) | `J/com.nwd.radio/.../Playradio/BaseInterface.java:1360-1374`; `LogicManager.java:2275-2287`; grafo `NWD_DEPENDENCY_GRAPH.md:257-261` | CONFIRMADO_EM_FONTE |
| `com.nwd.android.video.ui` | idem (botão EQ do vídeo), com o mesmo fallback | `J/com.nwd.android.video.ui/.../nwdvideo/BaseInterface.java:336-349` | CONFIRMADO_EM_FONTE |
| `com.android.launcher` (launcher NWD) | recurso `launcher_audioset`; lista `sUiApks` do atualizador inclui a propriedade `com.nwd.audioset` | `jadx/com.android.launcher/.../R.java:1401`; `SmallPackageUpdater.java:556` | CONFIRMADO_EM_FONTE (referência); uso/efeito PROVAVEL (OTA de APKs de UI) |
| `br.os308.shell` | 4 botões que abrem a Activity: `EqScreen.java:237,785`; `SettingsScreen.java:85,253` via `Apps.launch` → `getLaunchIntentForPackage` (`APP/core/Apps.java:24,40-41`) | arquivos citados | CONFIRMADO_EM_FONTE |
| `com.nwd.kernel` | inicia o `DspServices` do audioset (3.1) | `KernelService.java:413-414` | CONFIRMADO_EM_FONTE |
| **TONE/EQ do volante** abrindo o audioset | não encontrado: nenhuma referência a `audioset` em `com.nwd.carad.service`, `com.nwd.kernel/source` nem em `SteeringKeyMap` | grep 2026-12-15 | **NAO_VERIFICADO** (não achar ≠ não existir; o caminho passa por `MCUKeyReceiver`/framework não coletado) |

`com.nwd.setting.service`:

| Dependente | Em quê | Fonte | Classe |
|---|---|---|---|
| `br.os308.shell` | `bindService` com ação `ACTION_SETTING_SERVICE` e pacote `com.nwd.setting.service` (tx 6, leitura de estado) | `APP/media/NwdMediaBinderLink.java:83,102` | CONFIRMADO_EM_FONTE |
| `com.nwd.can.setting` | **bind** com componente explícito (`CanVolumeManager`) | `NWD_DEPENDENCY_GRAPH.md:411` | CONFIRMADO_EM_FONTE |
| `com.nwd.backcar`, `com.nwd.radio` | referência a pacote (`FactorySettingManager`, `SettingController`) | `NWD_DEPENDENCY_GRAPH.md:413-415` | CONFIRMADO_EM_FONTE |
| `com.nwd.kernel` | inicia o serviço no boot | `KernelService.java:413` | CONFIRMADO_EM_FONTE |
| Qualquer app via broadcast | volume e mudo (`ACTION_REQUEST_SET_SYSTEM_VOLUME`, `ACTION_SET_MUTE`) | `NWD_AUDIO_KEYS_CONTRACT.md:30,42` | CONFIRMADO_EM_FONTE |

### 3.4 O que quebra: ocultar a Activity × remover o pacote

| Cenário | Efeito | Classe |
|---|---|---|
| **Ocultar só a Activity do launcher** (ex.: desabilitar o componente `home_horizontalActivity`; ensaio e rollback exigidos) | `DspServices`, `StartReceiver`, `StartLockService` continuam. Em `com.nwd.radio` e `video.ui`, o `startActivity` explícito falha (`ActivityNotFoundException` por componente desabilitado — comportamento padrão do Android) e cai no fallback `com.android.car.setting` (EQ do botão do rádio abriria **outra** tela, não o 308 Audio). Os 4 botões do 308 OS passam a receber `null` de `getLaunchIntentForPackage` e `Apps.launch` precisa tratar. Nada é perdido de áudio nativo. | PROVAVEL (fallback é código; comportamento exato de componente desabilitado em 7.1.1 NAO_VERIFICADO na central) |
| **Remover/desabilitar o pacote `com.nwd.audioset`** | Some o `DspServices` (kernel usa `startServiceSafely`, falha silenciosa). Se `eq_force_32_segment==1`, some o `initForce32Segment` do boot (talvez **bom** para o restaurador, talvez mude o som base); some o `init()` na volta do ACC. Os mesmos fallbacks do rádio/vídeo. O `OTA` do launcher cita o pacote. | PROVAVEL; efeito sonoro NAO_VERIFICADO |
| **Remover/desabilitar `com.nwd.setting.service`** | **Destrutivo:** some tx 6 (todo o áudio nativo do 308 OS, `NativeBackendStatus.nativeAudioWritable`), volume/mudo por teclas e broadcasts, o bind do `can.setting` e referências do `backcar`/`radio`; o kernel tenta iniciá-lo no boot. **Nunca remover.** | CONFIRMADO_EM_FONTE (dependências) |

Decisão já registrada no repositório: "`com.nwd.audioset` mantido como fallback oculto; backends NWD não são removidos" (`APP/connections/NativeBackendStatus.java:6-7,18`). Consistente com 04 §Migração 2.

---

## 4. Restaurador de boot: quem aplica o perfil hoje

**Não criar um segundo restaurador.** Existem hoje **três** caminhos de envio e **um** coordenador automático, todos passando pelo mesmo `NativeAudioStateRepository` / `NwdMediaControl` / `NwdMediaGuard`.

### 4.1 Boot automático (opt-in, desligado por padrão)

| Etapa | Classe:método | Linha |
|---|---|---|
| Gatilho | `MainActivity.onCreate` → `NativeAudioBootCoordinator.get(ctx).onLauncherReady()` (idempotente; desligado = nada) | `APP/MainActivity.java:138`; `NativeAudioBootCoordinator.java:117-127,545` |
| Janela única (máx. 90 s, executor próprio) | `runWindow` → `window` | `:238-297` |
| Trava de processo exclusiva | `Env.tryLock` (`LocalServerSocket`) | `:241,609` (`:566`) |
| Decisão | `NativeAudioBootPolicy.evaluate`: ≥15 s de uptime, 3 leituras iguais espaçadas 2 s, `mcu_state=1`, `arm_ctrl_ic=1`, sem ré, sem chamada confirmada, serviço da NWD de pé, atestado válido, **`resetSeen`** (preset 1 **e** loudness 0), uma tentativa por boot, sem intervenção manual | `NativeAudioBootPolicy.java:10-15,86-88,92-114` |
| Marca durável **antes** do 1º tx 6 | `prefs.saveAttemptedToken` (commit) | `NativeAudioBootCoordinator.java:350` |
| Aplicação | `NativeAudioStateRepository.applyAfterBoot(gate)` → `bootSender` = `NwdMediaControl.eqSendAndWaitBoot` (não marca manual, não captura referência) | `REPO:689-738`; `NwdMediaControl.java:454,500-503` |
| Trava antes de **cada** tx 6 | `Gate.beforeSend`: manual, opt-out, `mcu_state`, ARM, ré, chamada, fonte e valores inalterados | `NativeAudioBootCoordinator.java:329-344` |
| Pós-envio | espera `SETTLE_MS=10 s` e relê; "revertido pela central" se a NWD desfez | `:29`, `settle(...)` |

**Ordem real de envio (do código; é a que a UI deve seguir):** `PRESET, TREBLE, TENOR, BASS, HEAVY, FADER, BALANCE, LOUDNESS` (`REPO:520-521`, `buildPlan`); com preset ≠ 0 os 3 tons não vão (`REPO:538`); no **boot**, `HEAVY` é reenfileirado para o **fim** quando `noChange` (a NWD não o reenvia ao hardware, `REPO:658-664`); intervalo 150 ms (`GAP_MS`, `REPO:34`) e leitura de volta após 1500 ms (`READBACK_MS`, `:36`). (`AUDIO_NATIVE_PATH.md:53` descreve a ordem dos tons de outro modo; vale o código.)

**Prefs/arquivos usados (todos próprios, nenhum no `Prefs` congelado):**
- `native_audio_boot_prefs` (`NativeAudioBootPrefs.Impl`, `NativeAudioBootPrefs.java:45`): chaves `native_audio_auto_enabled`, `last_boot_token`, `manual_boot_token`, `boot_seen_elapsed`, `boot_seq`, `last_attempt_result/detail/wall_ms` (`:46-48`).
- `nwd_native_mine` (Meu som capturado), `nwd_native_prev` (cópia manual antes de aplicar), `nwd_native_effect` (efeito confirmado por valor), `nwd_native_attest` (atestado "ouvi e confirmei", hash SHA-256 + build), `nwd_native_boot_before` (cópia antes de envio automático) — `NwdMediaControl.java:504-506`, via `NwdEqBaselineStore.Prefs`. Persistem por **compilação** (`Build.FINGERPRINT`); outro build invalida (`NwdEqBaseline.parse`, `:74-105`).
- A referência "como estava" (`NwdEqReference`) é separada e só é capturada por ato do usuário (`secureEqReference`, `NwdMediaControl.java:111`; `confirmHeard`, `NativeAudioBootCoordinator.java:135-141`).

### 4.2 Caminhos manuais (mesmo repositório/guarda)

| Caminho | Classe:método | Efeito |
|---|---|---|
| Ajuste de um controle | `NwdMediaControl.eqSet` (`:113-116`) → `markManualEq` → `NativeAudioBootCoordinator.noteManualEq` (aborta/impede o boot neste boot, `:168-173`) | usado por `EqScreen.sendNext:985` |
| "Aplicar meu som" / "Restaurar som anterior" | `NativeAudioStateRepository.apply/restorePrevious` (`REPO:421-424`) via `eqSendAndWait` (também marca manual, `NwdMediaControl.java:445-448`) | grava `nwd_native_prev` antes de enviar |
| "Restaurar como estava" | `NwdMediaControl.eqRestore` (`:133`) com `NwdEqReference` | `EqScreen.java:1158` |
| Liga/desliga restauração ao ligar | `NativeAudioBootCoordinator.setEnabled` (`:148-165`) exige perfil OK + atestado + referência | `EqScreen.java:464-491` |

### 4.3 Estado de campo do restaurador

- **CONFIRMADO_EM_CAMPO** (`VC48:64`, 2026-12-13): a NWD faz `init audio` no boot e volta ao preset 1 / 7-7-7 / fader 7 / balanço 7 / loudness 0 (H1); a vc48 enviou o agudo 0,45 s **antes** do `init audio` e o perdeu no hardware (`Settings` correto).
- **CONFIRMADO_EM_CAMPO** (`ST`, entrada 2026-12-15 08:01, vc49): reboot com o carro andando, `init audio` com reset às 07:35:44.097; o app aplicou 0,4 s depois; `Settings` finais = perfil. **Efeito sonoro não verificado de ouvido.** Ao acordar do sono (sem reboot) a própria NWD reenvia o perfil salvo; o reset só ocorre em boot completo.
- Por que a NWD reseta (CONFIRMADO_EM_FONTE): `mFirstInit` nasce `true` e `audio_param_memory` não existe no `UartConfig.ini` da central (`VC48:11-17`; `MA:540-552`). Alternativa "na origem" (gravar `audio_param_memory=1`) é proposta **não executada**, fora do escopo APK (`VC48:41-43`).
- **Lacuna do gatilho `resetSeen`:** é preset 1 **e** loudness 0 (`NativeAudioBootPolicy.java:86-88`). Um perfil nativo cujo estado "padrão" já seja preset 1 + loudness 0 (p. ex. um futuro preset "Equilibrado" = preset 1) é indistinguível do reset e pode reabrir a corrida da vc48. PROVAVEL (dedução do código); a UI nova não deve oferecer perfis nativos que terminem nessa assinatura sem revisar o gatilho.

### 4.4 O que a UI 308 Audio deve (e não deve) fazer

Deve: ler por `NwdMediaControl.nativeAudio()` (`NativeAudioStateRepository.state()`), enviar **só** por `eqSet`/`apply`/`restorePrevious`, reusar `capture`/`confirmHeard`/`setEnabled`/`revalidate`, e ler o `NativeAudioBootCoordinator.lastStatus()` para o selo de boot. Não deve: criar `BroadcastReceiver`/`Service`/thread que envie tx 6 sozinho, trocar perfil nativo por fonte automaticamente, ou usar outro arquivo de perfil que o `nativeAudio()` ignore.

---

## 5. Arquivos congelados (`tests/test_fe_frozen_paths.py`, `BASE=6530044`)

Congelados (conforme o teste): `android/aaengine/`, `android/audiodsp/`, `android/nwdsim/`, `android/version.properties`, `AndroidManifest.xml`, e em `APP`: `audio/AudioEngine.java`, `audio/AudioPolicy.java`, `media/NwdMediaGuard.java`, `core/Prefs.java`, `core/DriveMode.java`, `core/OverlayPolicy.java`, `widget/AaModeGate.java`, mais os `vehicle/*` listados (`test_fe_frozen_paths.py:17-27`). **Obs.:** a tarefa citou só parte; `aaengine/` e `nwdsim/` também estão congelados.

### 5.1 Como fazer a 308 Audio SEM tocar neles (somente arquivos novos ou não congelados)

| Necessidade | Solução sem tocar congelados |
|---|---|
| Nova tela | Alinhado ao 04 §Migração 1: **evoluir o `EqScreen`** (não congelado; hoje 1260 linhas, 5 abas) tornando-o a UI primária e **extrair painéis novos em `screens/audio/`** (padrão de `GraphicPane`/`StudioHost`). Uma subclasse nova de `Screen` também serve. Sem Activity nova ⇒ **sem** mudar o `AndroidManifest`. Mudar a classe base `Screen`, `VehicleApi` ou `MediaHub` = escalonar (seção 7). |
| Estado nativo e envio | `MediaHub.get(host).control().nativeAudio()` (`NativeAudioStateRepository`) e `NwdMediaControl.eqSet` — como o `EqScreen` já faz (`EqScreen.java:274,985`). |
| Capacidades por fonte e rodapé | `AudioCapability` + `AudioRouteState` (já commitados em `fc4c2fd`, pure) + `SourceStatus` (`screens/audio`). |
| DSP digital (graves, HPF, limitador, EQ) | Montar `DspConfig` via `Builder` e `DspSettings.get(ctx).save(cfg)` (`DspSettings.java:56`): player e AA recebem pelo listener, sem editar `audiodsp` nem `aaengine`. HPF (20..400 Hz) já existe no `DspConfig` (`:248-250`); `AudioCapability.defaults()` o deixa `UNAVAILABLE` (`:57`) e pode ser habilitado com `enable(...)` (código não congelado). |
| Persistência de perfis (nativo + DSP, com hash/versão e reversão) | Novos arquivos de prefs próprios (padrão de `NativeAudioBootPrefs`/`DspSettings`/`NwdEqBaselineStore`); nunca `core/Prefs`. Perfil nativo = `nwd_native_mine`/`NwdEqBaseline` (já tem hash em `profileHash`, `REPO:772`); perfil DSP = `DspConfig.toJson` (já versionado com `"v"`). |
| Textos honestos (substituir `AudioPolicy.nwdStatusActive/NWD_CONTROLS`) | Nova classe de textos (ex.: `Audio308Texts`); `AudioPolicy` continua intacta (ainda referenciada). |
| Substituir os botões "Som da central (NWD)"/"Abrir áudio NWD" | `EqScreen`/`SettingsScreen` não são congelados; tratar `Apps.launch` = `false` quando a Activity estiver oculta. |
| Selo "ativo/indisponível nesta fonte" | `SourceStatus` + `AudioRouteState.canChange` (`:45-49`); não afirmar "ativo" sem `AaStats` recente (`SourceStatus.RECENT_MS=2500`). |

### 5.2 O que exigiria mexer em arquivo congelado

| Pedido | Arquivo congelado | Por quê |
|---|---|---|
| Volume nativo por tx 6 tipo 14 (coluna esquerda do 04) | `NwdMediaGuard.java:303-305` (whitelist) | tipo 14 fora da lista; escrita de volume também colide com o reset do boot e com as teclas do volante |
| Volume nativo **sem** tocar congelado (opção, **não recomendada**) | nenhum (broadcast `com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME`, extra `extra_volume` int 0..40; receiver dinâmico sem permissão, `NWD_AUDIO_KEYS_CONTRACT.md:30,42,50-62`) | fura o guarda e o ADR-008, e o 308 OS hoje é somente leitura de volume (`NwdSystemState`); exige decisão do arquiteto + ADR. Faixa e regras da NWD: ignora fora de 0..40, 0 vira mudo, ACC desligada ignora, ré rebaixa a 10 |
| Ler o tom **ativo** por `getAudioParam` (tx 7) | `NwdMediaGuard` (só aceita tx 6/31, `:328`) | precisa nova transação e novo contrato (ADR) |
| Habilitar as 10 bandas (tx 31) | `NwdMediaGuard.java:339-341` (`dsp_max_eq`) | `dsp_max_eq` ausente ⇒ `RANGE_UNKNOWN`; qualquer padrão assumido (6 no código NWD) é decisão do arquiteto + ADR; semântica: vira graves/agudos |
| Ganho de fonte (tx 8 `setGainParam`) | `NwdMediaGuard`, `AudioPolicy.java:80-83` | proibido por política |
| Activity/alias/intent-filter para TONE/EQ ou atalho de launcher, nova permissão | `AndroidManifest.xml` | congelado; também exige provar o volante (04 §Migração 3) |
| Prefs novas dentro de `Prefs` | `core/Prefs.java` | evitar; usar arquivo próprio |
| Efeito Android (`BassBoost`/`LoudnessEnhancer`/`Equalizer`) em sessão global | `AudioEngine.java`, `AudioPolicy.java` | são o caminho morto/proibido hoje; só seria reativar o experimental (launcher) — não recomendado: pode conflitar com o DSP e com ViPER |
| Loudness-contour digital, crossover, compressor no DSP | `android/audiodsp/` | novo processamento = mudança no módulo congelado |
| Mudar o DSP da mídia do AA (ordem, limitador, telemetria) | `android/aaengine/` | congelado |
| Testar tx 7/tx 31 com readback no emulador | `android/nwdsim/` (`SettingSimService`: tx 31 sem readback `:43-52`; semeia `dsp_max_eq=14`, `SimMaps.java:45`) | simulador congelado; rotular SIMULADO |
| Bump de versão | `android/version.properties` | congelado |

---

## 6. Lacunas e testes de campo necessários (somente leitura; ensaios com carro parado)

| # | Lacuna | Como fechar | Prioridade para a UI |
|---|---|---|---|
| L1 | Efeito audível de cada controle (graves, agudos, fader, balanço, loudness) — **nenhum** foi confirmado de ouvido | Por controle: ler → aplicar → ouvir → "Confirmei no som" → restaurar (`REPO:558`); registrar diferença Settings × som (04 §Testes) | alta (selo `controle confirmado`) |
| L2 | Médios (tipo 1), grave pesado (tipo 7) e preset (tipo 5): existe efeito físico? | Ensaio de audição/medição; manter fora da oferta até medir (`AudioCapability`) | alta (rótulo "Bass Boost" a corrigir) |
| L3 | Sentido do balanço L/R e fader frente/trás | Ouvir com canais isolados (`EqScreen` já tem inversão, `:1153-1156`) | média |
| L4 | `Hardware.setAudioParamArm` → PT2313? | pedir `framework` (`android.os.Hardware`) no runbook; confirmar part number da placa (PT2313/L/E) | média |
| L5 | FM: H1 (AudioFlinger) vs H2 (direto ao PT2313) | `dumpsys media.audio_flinger` com FM tocando (`AUDIO_DSP.md:164-170`) | alta p/ fonte FM |
| L6 | A2DP passa pelo AudioFlinger tocando? Há track ativa do `com.bt.bc03`? | idem, com BT tocando | alta p/ fonte BT |
| L7 | Valor de `eq_force_32_segment` e quem publica `dsp_max_eq` | leitura de Settings/`UartConfig.ini` coletado; ver se o `DspServices` roda `initForce32Segment` no boot | alta (concorrência com o restaurador) |
| L8 | Tecla TONE/EQ do volante e botão EQ do rádio: o que abrem de fato | ensaio com volante; só depois trocar o destino (04 §Migração 3) | média |
| L9 | Componente desabilitado: fallback do rádio/vídeo se oculta a Activity | ensaio com rollback (`pm` **só** em fase de campo autorizada; nada aqui) | média |
| L10 | EQ duplo no AA/player (DSP 308 + tons nativos) | medir resposta com tom/sweep; manter DSP em "Plano" quando o nativo estiver ajustado, ou vice-versa | alta |
| L11 | Persistência após reboot frio, ACC-sleep e 5 reinícios, por fonte (FM→BT→AA→FM) | roteiro do 04 §Testes + `VC48:45-54` | alta |
| L12 | Gatilho `resetSeen` com perfil "preset 1 + loudness 0" | simulado em JVM no `NativeAudioBootPolicyTest` antes de oferecer esse perfil | média |
| L13 | Sem equalização dupla com chamada, navegação e ré | 04 §Testes: nunca alterar durante `PHONE_SCO` e ré; guarda e boot já bloqueiam | alta |
| L14 | O DSP do app em FM/BT não existe; "Bass Boost digital" só em player/AA | selo "indisponível nesta fonte" (04 §Testes) | já coberto por `SourceStatus`/`AudioRouteState` |
| L15 | `getAudioParam` (tx 7) em campo | só com guarda atualizado e ADR; ler-apenas | baixa |

**Ordem sugerida de ensaio no carro:** L5/L6 (rotas, só leitura) → L7 (somente coleta) → L1/L3 (aplicar/ouvir/confirmar) → L2 → L10 → L11. Nenhum item acima foi executado nesta etapa.

---

## 7. Resumo para o desenho (decisões que cabem ao arquiteto)

1. Aceitar que **perfil por fonte** só existe no DSP digital (player/AA) e que o **nativo é global**; "perfil nativo por fonte" = novo aplicador automático (não recomendado agora).
2. Renomear "Bass Boost" (tipo 7) para "Grave pesado (experimental)" ou ocultar até medir; chamar "Bass Boost" apenas o shelf do `:audiodsp`.
3. Mostrar tom **ativo** (calculado por `ASP_EQ` e preset) separado do **personalizado gravado**.
4. Volume nativo e leitura tx 7: decisão de abrir o guarda (ADR) ou aceitar leitura/volume só pela NWD.
5. HPF dos falantes de porta (~90 Hz): oferta digital só em player/AA; **não** é a chave física do Taramps (04 §Loudness item 4).
6. Verificar `eq_force_32_segment` **antes** de ocultar/remover o `audioset`.
7. Mudança na base `Screen`, em `VehicleApi` ou em `MediaHub` (p. ex. expor `nativeAudio()` de outro jeito) é escalonamento; a proposta acima não precisa disso.
8. Volume nativo por broadcast `ACTION_REQUEST_SET_SYSTEM_VOLUME` (5.2): possível sem tocar congelado, mas fura o guarda; só com ADR.
9. `eqSetDsp` (tx 31) existe em `NwdMediaGuard.java:117` e **nenhum** código em `android/app/src/main` o chama (grep 2026-12-15).
