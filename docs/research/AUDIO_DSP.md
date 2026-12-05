# AUDIO_DSP — DSP de áudio, rotas e processador PT2313 (308 OS)

**Data:** 2026-12-05 · **Agente:** research-assistant · **Fase:** offline (nada foi executado na central)
**Legenda:** **confirmado** = lido no código ou doc local (arquivo:linha) · **provável** = fonte secundária ou inferência forte · **não verificado** = não há evidência suficiente; não usar como base de decisão.

---

## 0. Escopo e limites

- Este documento não declara compatibilidade de nenhum DSP com a central. Não há medição no T3.
- Nada foi lido na central, nem por ADB, nem por I2C. Os comandos da seção 5 são **para o runbook**, não foram executados.
- Datasheet primário do PT2313 **não acessado** (HTTP 403 em promelec.ru e manualmachine.com). Os dados do chip vêm de resumos de busca e são **provável**.

## 1. Decisão (registrada pelo arquiteto; não é conclusão deste agente)

| Item | Decisão |
|---|---|
| Núcleo DSP | Próprio, módulo `:audiodsp`, em Java, escrito a partir do *RBJ Audio EQ Cookbook* |
| Referência de desenho | iir1 e DSPFilters (MIT): só como referência, sem copiar código além da licença permitir |
| JamesDSP / JDSP4Linux | Somente leitura. Não copiar código (licença incompatível ou não verificada, ver seção 7) |
| JNI / NDK | Só se o benchmark no T3 exigir (seção 6) |
| Fora do escopo | Magisk, recovery, troca de libs do sistema, `audio_effects.conf` |

## 2. Mapa de rotas de áudio

Cadeia confirmada no código: `AapAudio` → `AudioDecoder` → `AudioMixer` (48 kHz, estéreo, PCM16, ciclo de 10 ms = 480 quadros) → `PcmOutput` → `AudioTrack` (`AudioMixer.kt:38-43`; `AudioOutputPolicy.kt:7-8`: AAudio só com `sdk>=28` e `stream==3`, então no API 25 a saída é sempre `AudioTrack`).

### 2.1 Android Auto (motor embutido)

| Canal AA | Papel | Evidência | Passa pelo mixer Android? | DSP possível? |
|---|---|---|---|---|
| `ID_AUD` = 6 | Mídia (sink de mídia) | `Channel.kt:9`; `AudioDecoder.kt:196` (`isMediaSink = channel == ID_AUD`) | Sim: `AudioTrack` → AudioFlinger | **Sim**, no `AudioMixer`, só para `isMediaSink` |
| `ID_AU1` = 4 | Guia (navegação) | `Channel.kt:10`; `AudioConfigs.kt:30` (`ID_AU1 -> guidanceStream`) | Sim | Não (fora do escopo, seção 4) |
| `ID_AU2` = 5 | Sistema (avisos) | `Channel.kt:11`; `AudioConfigs.kt:31` | Sim | Não |
| `ID_MIC` = 7 | Microfone | `Channel.kt:12`; `MicRecorder.kt` | Captura, não é saída | Não processar |
| Voz / chamada | Canal de voz no AA | **não verificado**: o mapeamento de voz/telefonia não foi lido | — | Não processar (regra de projeto) |

**Modos de mixer (confirmado):**
- `staticAudioFocus` = true: um mixer compartilhado (`AudioDecoder.kt:172`) com `duckMediaForSpeech = true`. A mídia vai para `mediaBuffer` e recebe ducking (`AudioMixer.kt:326, 340, 355-378`).
- `staticAudioFocus` = false: um mixer por canal (`AudioDecoder.kt:181`), cada um com seu `AudioTrack`.

**Conclusão de projeto (confirmado no código):** o DSP deve ser chaveado pelo **canal de mídia** (`isMediaSink`), e não por instância de mixer, porque o modo de mixer muda conforme o foco de áudio.

**Caminho solo (confirmado, risco):** `renderCycle` tem um atalho em `AudioMixer.kt:318-324`. Quando há um só canal com ganho 1 e o limitador em repouso, ele devolve o bloco cru sem passar pelo laço de soma. Esse é o caso "só música tocando", o mais comum. Um DSP inserido só no laço de soma (`:339-348`) **não roda** nesse caso. A inserção precisa cobrir os dois caminhos.

**Equalizer já existente (confirmado):** `attachHwDspEqualizer` cria `Equalizer(0, track.audioSessionId)` (`PcmOutput.kt:66-67`). A sessão 0 é a mistura global, que atua depois do mix e alcança guia, sistema e mídia juntos. Não serve como EQ de mídia, por isso não é usado.

### 2.2 Player próprio (Shell: `LocalPlayer`)

| Item | Evidência | Classe |
|---|---|---|
| Usa `MediaPlayer` (framework) | `LocalPlayer.java:5, 68, 280` | confirmado |
| `ownSessionId()` devolve `NO_SESSION` fixo | `AudioEngine.java:24` (comentário: "o Shell só controla players externos") | confirmado (escolha de código) |
| `AudioPolicy.NO_SESSION = -1`; EQ fica indisponível sem sessão | `AudioPolicy.java:14, 23-33` | confirmado |
| `MediaPlayer` tem `getAudioSessionId()` (API 1), não usado | — | provável (API pública; não verificada no AOSP 7.1 da central) |

**Observação:** o comentário em `AudioEngine.java:23-24` descreve uma limitação que é **escolha do código**, não da plataforma. O `MediaPlayer` tem sessão. Registrado para o arquiteto (seção 8); nenhum código foi alterado.

**Caminho proposto (não implementado):** `MediaExtractor` → `MediaCodec` → DSP → `AudioTrack`. Bloqueado por: decodificadores de hardware do R40 não verificados (`sun8i-r40-video-engine` e `media_codecs` não avaliados aqui) e pela troca do player, que tem implicações de foco (`AudioPriority`, `PlaybackFocusPolicy`). **Não verificado.**

### 2.3 Apps Android (Spotify, rádio de app, etc.)

- Passam pelo AudioFlinger (`audio.primary.t3.so`, `AUDIO_CODEC` + `AUDIO_I2S`; `getprop.txt:1-2`, confirmado).
- DSP por app: **não possível** sem sessão. Só existe o Equalizer global de sessão 0 (seção 2.1), que é depreciado e afeta tudo.
- ViPER4Android: app instalado, mas o driver não aparece em `audio_effects.conf` (provável inativo; `AUDIO_SYSTEM.md` §1).
- Evidência de efeitos AOSP: `audio_effects.conf` tem só `bundle`, `reverb`, `visualizer`, `downmix`, `loudness_enhancer` (`AUDIO_SYSTEM.md` §1). **Sem** biblioteca de DSP de terceiros.

### 2.4 A2DP da NWD (gocsdk / XR829)

| Item | Evidência | Classe |
|---|---|---|
| SCO/áudio BT via tinyalsa dentro de `gocsdk_xr829` | `K2001N_HARDWARE_MATRIX.md:222` (`DT_NEEDED libtinyalsa.so`) | confirmado |
| Por isso o SCO **fica fora** do AudioFlinger e sem DSP | consequência direta da linha acima | provável |
| Existe `audio.a2dp.default.so` no pacote de vendor | lista de arquivos de vendor (ctx_index de `AUDIO_SYSTEM.md`/vendor) | confirmado (arquivo presente) |
| O A2DP da NWD **passa** pelo AudioFlinger? | **não verificado**: não inferir a partir do SCO | — |
| `key_bt_a2dp_state` (valores 0 e 2 observados) | `NWD_REVERSE_ENGINEERING.md:300` | confirmado (valores), significado não verificado |

**Teste discriminante (seção 5, item 1):** com música BT tocando, aparece uma track do uid do `gocsdk` no `dumpsys media.audio_flinger`? Se sim, passa pelo mixer; se não, o áudio sai por outro caminho.

### 2.5 Rádio FM

| Item | Evidência | Classe |
|---|---|---|
| Sintonizador presente na placa: **QN8035** em I2C-1 0x10 | `K2001N_HARDWARE_MATRIX.md:79` (driver ligado) | confirmado (matriz §0.1) |
| `rda5807m`, `si4754`, `tef6851` sem driver ligado | `K2001N_HARDWARE_MATRIX.md:79` | confirmado |
| Sintonia via `NwdFmManager` (ramo Allwinner) | `NWD_REVERSE_ENGINEERING.md:20, 41-42` | confirmado (fluxo), classes não coletadas |
| A HAL escreve "LINEIN Mixer volume (AUX_VOL)" e "FM gain volume" | `AUDIO_SYSTEM.md:14-15` (strings da HAL) | confirmado (strings) |
| String `si4753` na HAL | `AUDIO_SYSTEM.md:14` | **genérica do BSP**; não identifica o sintonizador instalado |

**Hipóteses (ambas não verificadas):**
- **H1:** o FM entra pela linha LINEIN do codec interno e passa pelo AudioFlinger como entrada. Nesse caso o DSP poderia atuar se o áudio entrar como track.
- **H2:** o FM entra direto no PT2313 (entrada analógica), sem passar pelo Android. Nesse caso o DSP do Android não atua, e só o PT2313 atua.

Não há evidência que escolha entre H1 e H2. Teste: seção 5, item 1 (FM tocando, ver se há track de entrada/loopback no `audio_flinger`).

### 2.6 Chamadas e instruções de navegação

- **Navegação (guia):** canal `ID_AU1` (seção 2.1). Confirmado que é canal próprio. Passa pelo mixer Android.
- **Chamadas:** **não verificado** qual canal do AA as carrega nem se passa por `VOICE_CALL`. Não processar.
- Decisão de projeto: nenhuma das duas recebe DSP (seção 4).

## 3. PT2313

### 3.1 Presença na placa

| Fato | Evidência | Classe |
|---|---|---|
| PT2313 em I2C-1 **0x44** (7 bits), ligado | `K2001N_HARDWARE_MATRIX.md:80` (§0.1, DTB lido do eMMC em 2026-11-30); `:185` | confirmado (matriz §0.1) |
| `tda7703` (0x61) e `ak7604` (0x1c) sem driver | `K2001N_HARDWARE_MATRIX.md:80` | confirmado (ausentes) |
| Módulo `pt2313` carregado incondicionalmente | `K2001N_HARDWARE_MATRIX.md:232`; `AUDIO_SYSTEM.md:25` | confirmado (módulo); presença no BSP genérico não prova o chip |

**Correção de documentos locais:** `AUDIO_SYSTEM.md` §2 e a linha 232 da matriz marcam a presença como ⚪/não verificado. A §0.1 da matriz (linha 80) confirma o PT2313 no DTB. Usar a §0.1 como autoridade.

### 3.2 Capacidades (datasheet, via resumo de busca)

| Capacidade | Fonte | Classe |
|---|---|---|
| Endereço de escrita **88H** (8 bits) = **0x44** (7 bits) | resumo do PT2313L (`https://www.scribd.com/document/457415796/PT2313L-pdf`) e de `https://monitor.espec.ws/download.php?id=109864` | provável (espelho de datasheet; consistente com a matriz) |
| Volume em passos de **1,25 dB** | mesmas fontes | provável |
| Clock máximo **100 kbit/s** | mesma fonte (`Max. Clock Speed=100K BITS/S`) | provável |
| Funções: volume, graves/agudos, balanço (L/R), fader frontal/traseiro, loudness, seleção e ganho de entrada | descrição geral do PT2313/PT2313L (`https://www.scribd.com/document/436226395/PT2313-Audio-Mixer-IC`) | provável |
| Faixa de graves/agudos **±14 dB** | **não confirmada** pela busca | **não verificado** |
| Número de passos e tabela de bits de cada controle | **não verificado** (PDF primário inacessível) | **não verificado** |
| Variantes PT2313 / PT2313L / PT2313H / PT2313E | pode haver diferença de registro | **não verificado**: confirmar o part number gravado na placa |

### 3.3 O que a NWD expõe × o que é recurso físico

Comandos do equalizador da NWD (`ADR-008.md:22`, aceito em 2026-11-29, validação física pendente):

| Tipo (tx 6) | Controle | Recurso físico do PT2313? |
|---|---|---|
| 0 | Agudos | Sim (provável) |
| 2 | Graves | Sim (provável) |
| 12 | Fader | Sim (provável: atenuadores frente/trás) |
| 13 | Balanço | Sim (provável: atenuadores esq/dir) |
| 17 | Loudness | Sim (provável) |
| 1 | Médios | **Não verificado**: o PT2313 não tem banda de médios documentada |
| 5 | Preset | **Não verificado**: o preset pode ser software da NWD |
| 7 | Grave pesado | **Não verificado** (não é controle padrão do PT2313) |
| tx 31, bandas 11..20 | Equalizador de bandas | **Não verificado**: o PT2313 não tem EQ paramétrico de 10 bandas |

**Regra:** não deduzir para onde vão médios, grave pesado e as bandas. Podem ser processados em software da NWD, em outro chip, ou não ter efeito. Pendência para o firmware-engineer.

**Não é recurso físico independente:** qualquer efeito que o app consiga por tx 31 ou tipos 1, 5 e 7 depende da NWD. O app não tem como garantir o que o chip faz com esses valores.

### 3.4 Relação com o caminho do app

- ADR-008 **permite** enviar tx 6 e tx 31 para a NWD, com `arm_ctrl_ic == 1` (confirmado na central em 2026-11-29: `arm_ctrl_ic=1`, `audio_ic=1`, `arm_ctrl_dsp=0`; `ADR-008.md:12`).
- Portanto já existe um caminho de EQ/fader/balanço **pela NWD** (ARM, `Hardware.setAudioParamArm`, lado ARM por `arm_ctrl_ic=1`, `ADR-008.md:9, 12`).
- Um DSP próprio no AA **soma-se** a esse caminho. A ordem entre os dois e o efeito combinado são **não verificados**. Decisão de arquitetura (seção 8).

## 4. Integração no Android Auto

| Item | Decisão / evidência |
|---|---|
| Ponto de inserção | `AudioMixer.renderChannel` (saída do canal) **antes** do ganho do canal e da soma, **só** para `state.isMediaSink` (`AudioMixer.kt:331-348`, `:385+`). Cobrir o caminho solo (`:318-324`) |
| Ordem sugerida | DSP → ganho do canal (`:342-348`) → ducking (`:355-378`) → limitador (`:380`) |
| Não processar | Guia (`ID_AU1`), sistema (`ID_AU2`), voz/chamada (não verificado), mic (`ID_MIC`) |
| Limitador | Um só: `MixerSoftClipper` (`AudioMixer.kt:110`). **Não** criar segundo limitador |
| Risco de clipping no caminho solo | O limitador só liga com `activeChannels > 1 || boosted` (`AudioMixer.kt:351`), e `boosted` só vale para `gain > 1f` (`:336`). Se o DSP der ganho positivo (EQ com reforço) e o canal estiver sozinho com ganho 1, o caminho solo devolve o bloco cru e o `clamp16` corta. **Requisito:** o DSP precisa sinalizar `boosted`, ou aplicar pré-ganho negativo igual ao maior reforço do EQ. Não compressão de música sozinha (comentário em `AudioMixer.kt:379`) |
| Latência algorítmica | Biquad sample a sample: ~0 amostras além do buffer. Linear-phase FIR de N taps: N/2 amostras (N=1024 → 512 amostras ≈ 10,7 ms a 48 kHz). O buffer adaptativo domina a latência (`AdaptivePcmBuffer`, não medido aqui) |
| Ganho por canal | `setGain` (`AudioTrackWrapper.kt:120`) e `mediaVolumeOffset` (`AapAudio.kt:39`) já atuam no mixer |

## 5. Verificações de campo para o runbook (NÃO EXECUTAR AGORA)

Só na fase de campo autorizada, com o usuário ouvindo o resultado. Não executar na fase offline.

1. **Rotas por fonte:** com BT (música), AA (mídia), player próprio, FM e um app, rodar `dumpsys media.audio_flinger` e listar tracks/sessões ativas e o uid de cada uma. Resolve H1/H2 (FM) e o A2DP (seção 2.4).
2. **Equalizer global:** confirmar que o `Equalizer(0, ...)` de sessão 0 aparece (ou não) no dump e se altera o som.
3. **A/B com volume igualado:** mesma faixa com DSP ligado e desligado, volume medido por microfone ou por leitura do ganho. Sem leitura ao vivo de I2C.
4. **CPU e underruns:** `top`/`/proc/stat` durante reprodução de AA com DSP; contagem de underruns do `AudioTrack` (`AudioMixer` já tem `observedUnderruns`, `AudioMixer.kt:86`).
5. **Config do sistema:** `getprop audio.output.active`, `persist.nwd.audiophase`, `/proc/cpuinfo` (núcleos e frequência do R40 — **não verificado** no projeto).
6. **Part number do PT2313:** leitura visual da marcação do chip na placa (sem I2C).

## 6. Avançados posteriores e desempenho

| Item | Estado | Classe |
|---|---|---|
| Compressor / limitador de faixa | Depois do núcleo; reutilizar `MixerSoftClipper` | — |
| Alinhamento temporal (delay por canal) | Não iniciado; depende de latência medida | não verificado |
| FIR (linear-phase) | Avançado; custo e latência (seção 4) | não verificado |
| Plataforma | Mixer roda em 48 kHz/estéreo/PCM16 no API 25; saída é sempre `AudioTrack` (AAudio exige API 28) (`AudioOutputPolicy.kt:7-8`) | confirmado |

**Estimativa de orçamento (não medida):** 12 biquads × 48 000 amostras/s × 2 canais ≈ 1,15 M operações de biquad/s. Em Java/ART num Cortex-A7 (ARMv7), com 20 a 50 ciclos por amostra de biquad, fica entre 2% e 6% de um núcleo. A estimativa depende de frequência e do JIT, então é **provável** só como ordem de grandeza. **Benchmark no T3 é obrigatório** antes de decidir JNI.

## 7. Bibliotecas externas

| Projeto | URL | Licença | Linguagem / dependências | ARMv7 / NDK | O que oferece | Como serve ao 308 OS |
|---|---|---|---|---|---|---|
| iir1 | https://github.com/berndporr/iir1 | **MIT** (confirmado: "MIT license" no GitHub) | C++ templates, header-only, CMake; sem malloc | **não verificado** para Android/ARMv7. Há pacote PPA para ARM (Raspberry Pi), que não garante Android | Butterworth, RBJ, Chebyshev; passa-baixa, passa-alta, passa-banda, notch, shelves; `setup` por frequência normalizada | Referência de desenho (API `setupN`, ordem por template). Não usar como dependência sem decisão de JNI |
| DSPFilters | https://github.com/vinniefalco/DSPFilters | **MIT** (confirmado: "Source code is provided under the MIT License"). A demo JUCE tem licença separada | C++ | **não verificado** | "Complete implementation of all RBJ Biquad Cookbook filter formulas"; Butterworth, Chebyshev, Elliptic, Bessel, Legendre; shelves; interpolação suave de parâmetros | Melhor referência para as fórmulas RBJ e para interpolação de parâmetros (evita estalo ao mexer no EQ) |
| JamesDSPManager | https://github.com/james34602/JamesDSPManager | **Não verificado.** O GitHub não exibe LICENSE. SourceForge diz GPL V2 (`https://sourceforge.net/p/jamesdspmanager/code`); AlternativeTo diz GPL-2.0 (`https://alternativeto.net/software/jamesdsp/about`). **Divergência com o enunciado (que diz GPL-3)** | C/C++ (engine, `libjamesdsp.so`) + app Android | **não verificado** | App de efeitos de sistema: EQ, convolução, FIR/IIR, DRC (README) | **Só leitura.** Instalação exige `/system/lib/soundfx` + `audio_effects.conf` + reboot, ou recovery/Magisk (README, seção de instalação: `https://github.com/james34602/JamesDSPManager`). Excluído pelas regras de sistema |
| JDSP4Linux | https://github.com/Audio4Linux/JDSP4Linux | **GPL-3.0** (confirmado na página: "licensed under GPLv3") | Linux; PipeWire/PulseAudio (GStreamer) | Não aplicável (Linux desktop) | Pipeline de efeitos Linux: EQ, convolução, DRC, crossfeed | **Só leitura**. Não copiar código (GPL-3 incompatível com o projeto, se o projeto não for GPL) |

**Ressalva:** a licença do projeto 308 OS não está nesta pesquisa. A decisão de não copiar código de GPL depende disso.

## 8. Conflitos e pendências (encaminhar)

| # | Pendência | Para quem |
|---|---|---|
| 1 | **Relação entre o EQ da NWD (ADR-008, ARM via `setAudioParamArm`) e o DSP do AA.** Ordem, soma e prioridade são não verificados. Decidir se o DSP do AA convive, se substitui, ou se fica desativado quando a NWD atua | Arquiteto |
| 2 | **Sessão do `LocalPlayer`:** `AudioEngine.java:24` fixa `NO_SESSION`, mas `MediaPlayer` tem sessão. Escolha de código, com comentário desatualizado. Não alterado | Arquiteto / android-developer |
| 3 | **I2C1 a 200 kHz** (`K2001N_HARDWARE_MATRIX.md:111`) × **clock máximo de 100 kbit/s** do PT2313 (resumo do datasheet). Discrepância não resolvida; não concluir nada | firmware-engineer |
| 4 | **Endereço do PT2313:** 88H (8 bits) = 0x44 (7 bits), consistente com a matriz. Classe **provável** (espelho de datasheet) | firmware-engineer |
| 5 | **Médios, preset, grave pesado e bandas 11..20** (ADR-008, tx 6 tipos 1/5/7; tx 31): destino físico não verificado | firmware-engineer / reverse-engineer |
| 6 | **Presença do PT2313 em documentos antigos:** `AUDIO_SYSTEM.md` §2 e `K2001N_HARDWARE_MATRIX.md:232` dizem ⚪. A §0.1 confirma (linha 80). Atualizar `AUDIO_SYSTEM.md` | research-assistant (próxima tarefa) |
| 7 | **Sintonizador FM:** `si4753` na HAL é genérico do BSP. O instalado (QN8035, I2C 0x10) é confirmado pela matriz §0.1 | — |
| 8 | **Licença do JamesDSPManager:** não verificada; divergência GPL-2 × GPL-3 | Arquiteto (decisão de licença) |

## 9. Fontes

Locais (lidas com grep/leitura parcial):
- `docs/architecture/AUDIO_SYSTEM.md` (§1–§6)
- `docs/firmware/K2001N_HARDWARE_MATRIX.md:79-80, 111, 185, 222, 228-232, 316`
- `docs/hardware/HARDWARE.md:45`
- `docs/research/NWD_REVERSE_ENGINEERING.md:20, 41-42, 300, 393`
- `docs/research/NWD_BT_SPP_OBD.md:28`
- `docs/research/KERNEL_RESEARCH.md:24`
- `docs/decisions/ADR-008-comandos-de-midia-via-servicos-nwd.md:3, 9-29`
- `android/aaengine/.../decoder/audio/AudioMixer.kt:26-43, 48-111, 306-383`
- `android/aaengine/.../decoder/audio/AudioDecoder.kt:162-201`
- `android/aaengine/.../decoder/audio/PcmOutput.kt:40-69`
- `android/aaengine/.../decoder/audio/AudioOutputPolicy.kt:7-8`
- `android/aaengine/.../decoder/audio/AudioStreamCatalog.kt:1-30`
- `android/aaengine/.../aap/protocol/Channel.kt:9-12`; `aap/protocol/AudioConfigs.kt:30-31`
- `android/app/.../shell/audio/AudioEngine.java:14-51`; `AudioPolicy.java:14-33`
- `android/app/.../shell/player/LocalPlayer.java:5, 68, 280`
- `android/app/.../shell/media/NwdEqBaseline.java` (chave `arm_ctrl_ic`)

Externas (busca e `ctx_index`; WebFetch bloqueado por hook):
- iir1: https://github.com/berndporr/iir1 — MIT; C++; Butterworth/RBJ/Chebyshev; PPA ARM
- DSPFilters: https://github.com/vinniefalco/DSPFilters — MIT; "all RBJ Biquad Cookbook filter formulas"
- JamesDSPManager: https://github.com/james34602/JamesDSPManager — licença não exibida; instalação por `/system/lib/soundfx` ou Magisk/recovery
- JamesDSPManager (licença de terceiros): https://sourceforge.net/p/jamesdspmanager/code (GPL V2); https://alternativeto.net/software/jamesdsp/about (GPL-2.0)
- JDSP4Linux: https://github.com/Audio4Linux/JDSP4Linux — GPL-3.0
- PT2313 (resumo de busca): https://www.scribd.com/document/457415796/PT2313L-pdf; https://monitor.espec.ws/download.php?id=109864; https://www.scribd.com/document/436226395/PT2313-Audio-Mixer-IC
- PT2313 (PDF primário): **inacessível** (HTTP 403): https://www.promelec.ru/fs/sources/c0/ee/ec/cc/4f5519337709fc5509152367.pdf; https://manualmachine.com/datasheet/pt2313/3816041-datasheet-ptc

**Não verificado nesta pesquisa:** datasheet primário do PT2313 (tabela de bits, ±14 dB, passos de tom); compatibilidade ARMv7/NDK de iir1 e DSPFilters com Android; mapeamento de voz/telefonia do AA; roteamento real de A2DP e FM na central; CPU real do T3.
