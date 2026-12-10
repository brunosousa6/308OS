# S1/S2/S3 | Som, DSP, áudio NWD e Android Auto

## Problema raiz: “som” não é um único pipeline

| Origem | Caminho real conhecido no código | DSP próprio do 308OS? | Teste necessário |
|---|---|---|---|
| Player local | MediaExtractor -> MediaCodec -> DspChain -> AudioTrack | SIM quando motor DSP e faixa pronta | Fallback, clipping, underrun |
| Player local fallback | MediaPlayer | NÃO; app deve indicar | Codec não suportado e seleção de faixa |
| Android Auto música | Canal AA de mídia -> AudioMixer/MediaDsp -> AudioTrack | SIM, só canal de música | DSP on/off, ducking, pausa, chamadas |
| Android Auto guia/avisos/voz | Canais AA não-mídia -> mixer | NÃO pelo equalizador musical | Navegação + música + chamada |
| Rádio FM da NWD | Tuner, fonte 4, chip NWD | NÃO | Troca de fonte, sintonia, som real |
| Música Bluetooth A2DP NWD | BTManager/gocsdk, fonte 0, mixer NWD | NÃO | Mudo A2DP e controle real |
| Spotify/outros apps Android | AudioFlinger/sessões de outros apps | NÃO garantido | Não apresentar DSP próprio como ativo |
| EQ hardware NWD | SettingFeature -> processador/codec | Efeito separado e potencialmente sobre várias rotas | Capturar referência, aplicar, restaurar |

O `SourceStatus` já evita overclaim. Mantê-lo como fonte de verdade para o selo `DSP NO CAMINHO`, `BYPASS`, `SEM DSP`, `PREPARADO`, `DESCONHECIDO`.

## S1 — DSP e player próprio
Arquivos: `android/audiodsp/*`, `screens/EqScreen.java`, `audio/DspSettings.java`, `player/ChainDspStage.java`, `player/LocalPlayer.java`, `player/PlaybackSession.java`, `screens/audio/SourceStatus.java`.

1. Preservar a cadeia `pré-amp -> HPF/LPF -> graves -> 10 bandas -> paramétrico -> limitador -> soft clip`, rampas de parâmetros e bypass bit-exato.
2. Verificar que a config é gravada por **perfil**, não alterada a cada frame arrastando slider; telemetria só com tela visível.
3. Medir tempo de processamento p50/p95/p99 **na T3 ARMv7** para bloco de 10 ms em 48 kHz estéreo. Meta inicial de engenharia PROPOSTA: p99 <2 ms por bloco e sem xruns novos. Se inviável, registrar dado real e perfil DSP conservador; não confundir benchmark desktop com T3.
4. Testar 10 minutos áudio local com: DSP OFF, DSP ON plano, preset, bypass, música com picos elevados, troca de faixa, fallback MediaPlayer e mudança de perfil. `AudioTrack.getUnderrunCount()` existe desde API24 e pode fundamentar diagnóstico na API25.
5. Fallback MediaPlayer deve avisar “sem DSP nesta faixa”; nada de dois EQs em cascata por omissão.
6. `AudioEffect` global de session 0 continua desativado por padrão/depreciado; na Eval não pode ser acionado.

## S2 — EQ do hardware NWD e rádio/BT

Arquivos: `media/NwdMediaControl.java`, `NwdMediaGuard.java`, `NwdMediaBinderLink.java`, `NwdRadioCommands.java`, `NwdEqReference.java`, `NwdEqBaselineStore.java`, `NwdMediaMonitor.java`, `MusicScreen.java`, `RadioScreen.java`, `EqScreen.java`.

**Ajustes NWD somente com referência:**
- Guardar valores nativos antes da primeira alteração para cada tipo (agudos/médios/graves/preset/fader/balanço/loudness e bandas conforme contrato).
- Exigir `arm_ctrl_ic==1`, faixa original conhecida, referência persistida e atual. Sem qualquer campo necessário: `INCOMPLETE`, botão desabilitado.
- Enviar por guarda e receber estado de retorno. `Binder` aceitou transação não equivale a ajuste aplicado. Verificar leitura refletida pela NWD e, no carro, por audição.
- Restaurar manualmente o baseline e **reler**; sem leitura de retorno, informar “restauração enviada, não confirmada”.
- Não usar ganho/limitador da NWD com transação `setGainParam` proibida; não chamar I2C direto ao PT2313 (hardware/part number não comprovado).

**Troca de fonte e mudo:**
- Rádio apenas na fonte 4. Seleção para fonte 4 por Broadcast aprovado pela ADR-009, depois comandos FM.
- Bluetooth NWD: a fonte 0 SOZINHA já deixou A2DP mudo na central. Caminho observado: `com.nwd.ACTION_A2DP_CONTROL_COMMAND` com arg permitido zero, que pede fonte 0, tira mudo e toca. Mantenha esse caminho sob guarda e intervalo >=2s.
- Testar ciclo `AA -> FM -> Bluetooth -> FM -> AA`, pausas, ré e chamada; conferir `mcu_current_source`, `key_bt_state`, resultado dos controles e audição, sem duplicar comandos.
- Na Eval vc32, ações EXPLÍCITAS de rádio/A2DP continuam permitidas por decisão V5A-01, mas ajustes globais Wi-Fi/BT/volume/brilho/EQ 0 são bloqueados; não assumir Eval “totalmente somente leitura”. Não deixar nenhum comando disparar automaticamente ao abrir tela.

## S3 — Android Auto
Arquivos: `android/aaengine/*`, `projection/EmbeddedAaProjection.java`, `projection/AaModeController.java`, `screens/AutoScreen.java`, `screens/SplitScreen.java`, `audio/AaDspTelemetry.java`, `decoder/audio/MediaDsp.kt`, `decoder/audio/AudioMixer.kt`.

- `:aa` deve isolar crash do motor da HOME. USB/Surface/Binder/decoder áudio/video devem ser monitorados sem tirar foco de ré.
- Modes minimizado, dividido e fullscreen mudam apresentação, não criam outra sessão USB. A preferência inicial ao conectar não deve ser sobrescrita pela escolha temporária no meio da sessão.
- Suspensão por chamada e ré usa razões independentes e “latched” até confirmação do fim; liberar uma razão não pode liberar a outra. Testes de race: AA conecta enquanto ré ativa; chamada durante swap; sessão cai e volta; rebind; áudio começa antes do ACK.
- DSP da mídia inserido antes de mixing, inclusive no caminho de renderização otimizado para uma fonte. Canal de voz/guia não passa pelo DSP musical. Comparar bypass e 1 preset conservador.
- Testar toque/USB, áudio, microfone, video FPS, memória PSS processo `:aa`, AA com mapa no dividido, fechamento de menu e retorno da câmera de ré. Manter HUR como fallback se motor próprio reprovar.
- Wi-Fi/AA wireless no XR829 não demonstrado; não investir nesta frente.
- Não mudar autenticação/TLS nem protocolo AAP sem defeito reproduzido, licença respeitada.

## Matriz de ensaios físicos — requer autorização e carro parado

| Etapa | Ação | Evidência |
|---|---|---|
| S01 | Arquivo PCM de referência, mesmo volume, DSP bypass vs plano/preset | Teste cego simples + xruns/CPU |
| S02 | AA música, guia Waze e mídia em sequência | Áudio de guia inteligível, mídia volta |
| S03 | AA música + chamada telefônica | Voz sem DSP musical, foco e retorno |
| S04 | AA + ré | Câmera imediatamente prioritária, AA mantém sessão |
| S05 | Rádio FM com seleção, seek e retorno | Frequência real, áudio FM, sem App NWD em primeiro plano inesperado |
| S06 | A2DP NWD após sair do app BT | Mudo removido, fonte 0, audição confirmada |
| S07 | EQ hardware: leitura->ajuste mínimo->restauração | Valor do baseline restaurado e comparado |
| S08 | Alternância FM/BT/AA/local 10 ciclos | Sem música sobreposta, comando perdido ou Volume alterado |
| S09 | AA prolongado com PSS/xruns/loop gaps | Estabilidade observada, sem ANR |
| S10 | Ré e chamada durante menu/Dividido | Menu fecha, nenhum bloqueio visual |

Metas de áudio: zero falhas graves de ré/voz; nenhum efeito de DSP sobre voz/guia; nenhum dado inventado. Metas p99/underruns são propostas até medir no dispositivo. Se o áudio estiver normal sem preset, preferir estabilidade ao processamento agressivo.

## Provas negativas
- Fonte FM/BT não recebe selo `DSP NO CAMINHO`.
- Alterar fader sem baseline persistido gera RECUSA, nenhuma transação.
- `arm_ctrl_ic !=1` recusa EQ hardware.
- `AudioPolicy` não usa sessão 0 na Eval; não há autoalteração de volume/brilho/BT/Wi-Fi.
- `MediaDsp` não toca guia/voz e bypass é bit-exato no caso puro.
- Ré e chamada simultâneas não liberam mídia quando uma termina.
- Abrir e fechar Audio Studio não envia mudanças ao hardware sem toque do operador.
- Bluetooth NWD mudo não é tratado como problema do DSP do player próprio.

## Fundamentação
- ADR-008/009/014/016; `docs/research/AUDIO_DSP.md`; `V5_A5_LOGS_DIAGNOSTICO.md`.
- https://developer.android.com/reference/android/media/audiofx/AudioEffect (sessão global 0 depreciada)
- https://developer.android.com/reference/android/media/AudioTrack (getUnderrunCount API24)
- https://developer.android.com/reference/android/media/session/MediaSession.Callback (eventos de mídia)
