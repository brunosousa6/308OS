# AUDIO_SYSTEM — 308 Audio

**Evidência:** obs = observado na coleta (`diagnostics/session_20261127_121524_full/`, ignorada) · est = encontrado
estaticamente · inf = inferido · sim = testado com dados simulados · pend = pendente de validação física.

## 1. Cadeia de áudio (o que a coleta sustenta)

`Apps → AudioFlinger → audio.primary.t3.so → codec interno sun8iw11 (AUDIO_CODEC) + I²S (AUDIO_I2S) → ? → amplificador → alto-falantes`

| Fato | Evidência | Classe |
|---|---|---|
| Saídas ativas: codec interno + I²S | `audio.output.active=[AUDIO_CODEC,AUDIO_I2S]`, `audio.input.active=[AUDIO_CODEC]` (`hardware/getprop.txt`) | obs |
| A HAL escolhe a saída lendo a config I²S do kernel NWD | strings de `audio.primary.t3.so`: `/sys/kernel/nwdtest_common/i2s_config`, `audio_hw read i2s config : %s, set audio output as %s!` | est |
| A HAL fala com o rádio e com um nó NWD | `/dev/NwdRadio`, `/sys/devices/platform/nwd-device/codec_status`; `FM IC is si4753 set LINEIN Mixer volume(AUX_VOL)` | est |
| Os volumes da HAL ficam no mixer do codec | `LINEIN Mixer volume`, `FM gain volume`, `MIC1/MIC2 boost`, `digital volume`, `setLineInGain`, rotas `codec_paths*.xml` | est |
| Fase de áudio NWD | `persist.nwd.audiophase=0` | obs (significado ⚪) |
| Efeitos do sistema | `audio_effects.conf`: só AOSP (`bundle` = EQ/BassBoost/Virtualizer/Volume, `reverb`, `visualizer`, `downmix`, `loudness_enhancer`). **Sem** biblioteca ViPER. | est |
| ViPER4Android | app `com.pittvandewitt.viperfx` instalado (`packages.json`), mas o driver não aparece no `audio_effects.conf` | obs/inf: **provavelmente inativo** |

## 2. Chips citados (presença na placa NÃO assumida)

| Chip | Função típica | Evidência | Instalado? |
|---|---|---|---|
| TDA7703 | processador de áudio automotivo (I²C), com EQ/loudness/fader/balance | módulo `tda7703` carregado | ⚪: o driver carrega sem provar o chip (BSP genérico para várias placas) |
| PT2313 | processador de áudio de 4 canais (volume, graves/agudos, fader/balance, loudness) | módulo `pt2313` carregado | ⚪ |
| TEF6851 | sintonizador AM/FM (NXP) | módulo `tef6851` | ⚪ |
| Si4754 / Si4753 | sintonizador AM/FM | módulo `si4754`; string `si4753` na HAL | ⚪ |
| QN8035, RDA5807M | sintonizadores FM | módulos carregados | ⚪ |

**Conclusão (inferido):** o kernel BSP carrega drivers de várias placas. É preciso descobrir qual processador de áudio
responde no I²C. Isso fica para a análise do `com.nwd.audioset` (E1) e a observação física (D4). Não há leitura de
I²C na guarda e não haverá.

## 3. Capacidade por fonte

| Controle | 308 OS: EQ de sessão do app | Sessão global 0 | Processador NWD (TDA7703/PT2313?) | ViPER |
|---|---|---|---|---|
| EQ por bandas | ✅ `Equalizer(prio, sessionId)` no player próprio (sim) | ⚠️ depreciado; funciona no 7.1 em alguns HALs: pend | ⚪ via `com.nwd.audioset` | ⚪ driver inativo |
| Presets | ✅ `EqPresets` (10 bandas reamostradas, testado) | — | ⚪ | — |
| Graves/agudos | BassBoost (sessão) | depreciado | ⚪ provável no chip | — |
| Loudness | `LoudnessEnhancer` (sessão, API 19+) | — | ⚪ provável no chip | — |
| Balance/fader | ✗ (não existe no audiofx) | ✗ | ⚪ só no chip/MCU | — |
| Ganho / proteção contra clipping | ganho do `LoudnessEnhancer` limitado (sim); sem limitador real | — | ⚪ | — |
| Filtros HPF/LPF | ✗ | ✗ | ⚪ | — |

## 4. Política do 308 OS
- O EQ fica **ligado ao ID de sessão** do áudio que o app controla. Anexar efeitos à sessão global 0 é depreciado e não
  vira o padrão. Fica só como opção experimental marcada, validada na central antes de habilitar.
- Os controles do processador NWD (balance, fader, graves/agudos do chip) aparecem como **indisponíveis**. Sem `AmpBridge`
  até haver evidência estática + observação física, e mesmo assim com valores limitados e reversíveis.
- FM, Spotify, projeção e DSP externo não aparecem como funcionais sem evidência. Mostrar "disponível em app externo"
  quando houver intent pública.
- Simulação sempre identificada (faixa SIMULADO).

## 5. Contexto de integração (informado pelo usuário, não verificado)

| Item | Papel provável | Implicação |
|---|---|---|
| TS400 | amplificador externo (modelo/marca a confirmar) | se for ligado pela saída de alto-falante ou RCA da central, o EQ da central atua antes dele; o ganho do amp define o clipping |
| Audiophonic KN650 | kit de alto-falantes de 6,5" (2 vias) | crossover passivo do kit; evitar boost de graves extremo no EQ |
| JBL Club 522F | alto-falante coaxial | idem |

**Pend:** confirmar como o amplificador é alimentado (saída alto-nível ou RCA) e se há remote/ACC. Isso define se o
balance/fader da central é a única referência.

## 6. Próxima verificação
1. E1: `nwd-re` em `com.nwd.audioset` e `com.nwd.setting.service` (broadcasts, nós `/dev`, chamadas ao MCU).
2. Na central (autorizado, só leitura): ver se um efeito de sessão do app 308 altera o som no carro; confirmar que o ViPER está inativo.
