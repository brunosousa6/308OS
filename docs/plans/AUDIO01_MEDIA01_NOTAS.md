# AUDIO-01 / MEDIA-01 — notas de implementação (offline)

Classificação: **C** confirmado por código/teste JVM, **P** provável, **NV** não verificado (exige captura física).
Nada aqui foi medido na central: teste JVM não prova som nem comportamento do volante.

## 1. Matriz por fonte (AUDIO-01)

| Fonte | Volume | EQ / tom | Ganho | Foco | Saída |
|---|---|---|---|---|---|
| **AA** (motor `:aa`) | Volume do stream do sistema (`AudioMixer` usa `STREAM_MUSIC` ou o stream alternativo do catálogo: `AudioMixer.kt:27`, `AudioStreamCatalog.kt:88-98`) **C**. O Shell nunca altera volume (`NwdMediaControl.java:19`). | DSP próprio SÓ na mídia do AA (canal 6), antes da soma (`MediaDsp.kt:11-28`) **C**; bypass enquanto o Shell não enviou config ou ela é igual ao padrão (`AndroidAaEngine.dspPayload`, linhas 44-49) **C**. EQ de hardware NWD (mcu_*) vem depois: **NV** se atua sobre STREAM_MUSIC. | Preamp do DSP + ducking/limitador do mixer (`MediaDsp.kt:25-27`) **C** | Foco GAL do protocolo AA dentro do `:aa` (não `AudioManager`) **P**; suspensão por ré/chamada = máscara do motor (`AaEngineService.kt:693-700`) **C** | `AudioTrack` do mixer, `STREAM_MUSIC` **C** |
| **Player local** | idem (stream do sistema) | DSP próprio quando `dspActive` (`SourceStatus.player`) **C**; HW NWD depois **NV** | DSP | `requestAudioFocus` API 25 (`LocalPlayer.java:524`); chamada pausa via `btInCall` (`LocalPlayer.java:95`) **C** | `AudioTrackSink` USAGE_MEDIA (`AudioTrackSink.java:43-45`) |
| **Bluetooth nativo** | MCU/NWD (rota própria) | EQ de hardware NWD (`mcu_eq`, treble/tenor/bass...). DSP do app **nunca** no caminho (`SourceStatus.bluetooth`) **C** | NWD | NWD (fonte 0 + A2DP) | Rota NWD→amplificador **P** |
| **FM** | MCU/NWD | idem; DSP do app fora do caminho (`SourceStatus.radio`) **C** | NWD | NWD (`mcu_current_source==4`) | Rota NWD **P** |
| **Chamada** (HFP) | NWD | NWD | NWD | NWD; Shell só observa `key_bt_state` 3/4/5 (**P**, nenhuma chamada observada em campo): pausa o player local (`LocalPlayer.java:95`), agora também suspende o AA (MEDIA-01) | NWD |

Chamada, volante e volume continuam nativos: nenhum caminho novo escreve neles.

## 2. O que mudou — AUDIO-01

- **Leitura de volta (solicitado / refletido / indisponível / não confirmado)**: `NwdMediaOutcome.Reflection` (novo) preserva `State`, `isReflected()`, `waiting()` e os textos antigos. `NwdMediaControl.checkReadback` relê o Settings aos 800 ms e ao fim da espera (`WAIT_MS+200`): igual = refletido (só Settings), chave ausente = indisponível, outro valor = não confirmado (sem veredito se um ajuste mais novo do mesmo tipo substituiu o outro). Nenhuma delas prova efeito sonoro.
- **Preset nativo**: após a leitura de volta, `EqScreen.syncFromPublished()` relê o EQ e reposiciona faders, loudness e rótulo do preset sem enviar nada (não mexe se há fila de envio). Rótulo local deixou de se passar por publicado: "(solicitado)" até a leitura de volta.
- **Referência persistida**: `NwdEqReference` + `NwdEqBaselineStore.Prefs` (arquivo próprio `nwd_eq_reference`, `commit()` síncrono na thread do executor, antes do primeiro comando). Formato `v=1;build=<Build.FINGERPRINT>;at=<ms>;chaves`. Não é sobrescrita por ajustes posteriores nem recapturada já alterada após reiniciar o processo. Outra versão de formato ou outra compilação = ignorada. Restauração só por botão; limpa apenas se todos os comandos foram aceitos; parcial mantém e informa "N de M". Depois, conferência de leitura de volta.
- **DSP preparado x PCM**: `MediaDsp.statsJson` ganhou `blocks` (blocos ativos acumulados, sem contar o esvaziamento de silêncio) e `ageMs` (idade calculada no `:aa`, -1 = nunca). `AaStats`/`SourceStatus` têm `Level.READY` ("DSP PREPARADO"): estágio alocado sem PCM recente (> 2,5 s) ou motor antigo sem as chaves = nunca "ativo". Medidor do AA só com PCM recente. `PROTOCOL_VERSION` inalterado (JSON tolerante).

## 3. O que mudou — MEDIA-01

- **Roteador único**: `media/MediaCommand` (ação, origem, destino, seq), `MediaCommandRouter` (sinks por destino, nunca redireciona), `MediaSourcePolicy` (fonte ativa, pura). `MediaHub.playPause/next/previous` = origem CARD_GENERIC, destino ACTIVE. `EmbeddedAaProjection.sendMediaKey` (usado por `widget/AaHomeCard.java:101`, que não foi tocado) = CARD_AA→AA explícito; sink recusa se a sessão não está de pé ou está suspensa; sem sink (AA deselecionado) = NO_SINK.
- **Política ACTIVE**: chamada > sessão tocando > AA tocando (e NWD fora do rádio) > rádio > BT **tocando** > sessão pausada > BT só conectado (só cartão) > tecla de sistema (só cartão genérico). Volante nunca abre app, nunca acorda BT parado, nunca age em chamada. Diferença deliberada de `NwdMediaDecode.control`: BT tocando antes de sessão local pausada (igual a `pick`).
- **Logger passivo** `keys/` (pacote novo; `media/` e `vehicle/` são varridos por `NwdReadOnlySweepTest`, que proíbe a string da ação de tecla): receiver dinâmico (manifesto intocado, nenhuma permissão), anel de 64 registros e teto de 20/s. Registra ação, `extra_key_value`/`extra_key_type` com a classe real, extras (até 8), fase inferida (FIRST/REPEAT/DUPLICATE), duração inferida e fonte ativa. Mapa de produção **vazio** (`SteeringKeyMap.disabled()`): nada é encaminhado. `KeyEventAdapterTest.keysPackage_isPassiveReceiveOnly` compensa a varredura (sem send*Broadcast, abort, Settings.put, startService, bindService, transact, EMU, dispatchMediaKeyEvent).
- **Comparação com o OHU 388a2a2f** (clone local `C:\308OS_ext\open-headunit`, lido por grep): `CarKeyBroadcastReceiver.kt:199-201` lê só `getByteExtra("extra_key_value")` e trata como clique único; ignora `extra_key_type`. Não copiado. `:aa` não tem `MediaSessionCompat` ativo (só `MediaSessionActivationPolicy.kt`), então nenhuma sessão captura MEDIA_BUTTON; nenhuma `MediaSession` foi criada neste pacote.
- **Chamada**: `media/CallStateHub` (snapshot com `known` + carimbo monotônico; entrega o estado atual no `addListener`; pede leitura nova ao observador). `CallMonitor` publica SEMPRE no hub e só alimenta o `CallGuard` do OBD quando `Needed` (comportamento anterior; padrão de `Needed` agora é falso até o `VehicleApi` registrar o seu — o `VehicleApi` sempre registra antes de qualquer leitura, então o OBD não muda). `AndroidAaEngine.bind` inicia o monitor e inscreve o ouvinte (entrega em main); `EmbeddedAaProjection` retém `callSuspended`, reenvia em `onBound` (antes do retorno antecipado) e em todo `onEngineState` (o `:aa` zera a máscara em `onEnded`, `AaEngineService.kt:515`), solta no IDLE sem a janela de 10 s do OBD (`CallGuard.SETTLE_MS` preservado para o OBD), e UNKNOWN com suspensão ativa só segura por 5 s.

## 4. Pendências (exigem captura física ou decisão)

1. Evento real de volante (action/extras/tipos/down-up/repetição) com o logger; só então habilitar códigos em `SteeringKeyMap` e conferir que a NWD nativa (`MCUKeyReceiver`, ver ANDROID_AUTO.md) não duplica a ação. As tabelas 5/6/7/-108/-107 e 0x05/0x11/0x07 divergem: **NV**.
2. A NWD entrega a ação de tecla a receiver dinâmico de app comum? **NV**.
3. Chamada real (`key_bt_state` 3/4/5 só provável) e se o `:aa` honra a máscara pré-definida quando a sessão começa DURANTE a chamada (`AaEngineService.kt:599-620` trata a Surface; áudio não confirmado): **NV**.
4. A/B acústico (som nativo x AA em bypass x DSP) com mesmo arquivo/fonte/volume: não feito.
5. Reverso: o `:aa` também zera a máscara de ré em `onEnded`; o Shell só reenvia a ré em `onBound`. Fora do escopo; vale conferir em campo (ré durante troca de sessão).
