# A5 - Android Auto, suspensao e audio (P2-11/12/13)

Classificacao: **C** confirmado por codigo/teste JVM (harness, relogio e motor controlados), **P** provavel, **NV** nao verificado (exige carro/central). Nada aqui e teste Android/USB real nem som medido.

## P2-11 - suspensao sustentada (:aaengine)
- Defeito (C, leitura): `setSuspend -> comm.pauseForSleep -> pauseAllAudio -> pauseForIdle` e pausa pontual: a cauda drena de proposito e o sink segue aceitando DATA (`AapAudio.process -> decode`); retornava cedo se a mascara fosse definida antes de `TransportStarted`.
- Correcao: `SuspendablePcmIngress` (novo, puro) e a porta unica do DATA de PCM em `AapAudio.process`. Suspenso: `offer` descarta (conta) e o ACK continua (esta no `finally` de `AapMessageHandlerType:124`; leitura USB/TLS intacta). Ao fechar: `discardQueued` = `restartAudio()` + liberar lease (jogou fora faixas e cauda; o proximo DATA reconstrui via `startAudioTrack`, que reaplica `pendingCsd`). `preparePlayback` (Start do protocolo) nao aquece saida nem toma foco enquanto suspenso.
- Persistencia: `CommManager.presentationAudioSuspended` (como `projectionVideoFocusSuppressed`) e reaplicado a todo `AapTransport` novo; `AaEngineService.setSuspend` agora o define ANTES do early-return por estado; ramo `TransportStarted` chama `pauseForSleep()` se a mascara ja era != 0 (video/mic/audio). `onEnded` zera mascara e portao (a mascara e por sessao).
- Janela conhecida: entre `onEnded` e a reafirmacao do Shell (onSuspended(0)/onState) o portao esta aberto; como audio so flui apos handshake+`TransportStarted` (centenas de ms), o Shell ja reafirmou (C por leitura; NV em campo).
- Minimizado/dividido/cheio nao tocam o portao (so ra/chamada via `suspendMask`) nem chamam disconnect/connect (teste). Nao ha reescrita do OHU alem desses pontos.
- Limitacoes (NV): efeito real do `restartAudio` no mixer/AudioTrack do T3, tempo de reconstrucao da faixa na retomada, que `applyVideoFocus(announce=true)` ainda envia VideoFocus gain com mascara != 0 (video fica pausado pelo `pauseForSleep` logo depois).

## P2-12 - mascara, chamada, geracao
- Reproducao 1 (ra + onEnded + mesmo Binder): `onBound` so reafirmava a ra com `wantReconnectBind`; `onEngineState` so reenviava a chamada. Agora `reaffirmSuspend()` (ra E chamada) em `onBound` incondicional e em `onEngineState`; `onEngineSuspended(mask)` converge pela divergencia (reafirma o que falta, solta o que o Shell ja soltou), sem RPC por tick.
- Reproducao 2 (ACTIVE velho/novo/UNKNOWN): `CallStateHub` guarda os ouvintes que receberam reentrega nao-fresca e os renotifica UMA vez no proximo `update` do mesmo enum. Sem renovacao, UNKNOWN segue 5 s (nao ha 600 s global). `EmbeddedAaProjection.sendCall` so faz RPC se o valor mudou.
- Intencao local: `isSuspended()` inclui `callSuspended` (toque/tecla/raise bloqueiam antes do ACK).
- Geracao de vinculo: `AaBindingGeneration` (puro) + `AndroidAaEngine` com callback e `DeathRecipient` por vinculo e `rpc()` carimbado; callback/morte de A apos B nascer e recusado. A classe e testada em JVM; o encaixe com o Binder real so por leitura (NV).
- Interface com A2: `CallGuard/CallMonitor` NAO foram tocados. `CallStateHub.update` agora pode notificar com o mesmo enum para quem tinha reentrega velha; `CallMonitor.publish` nao precisa mudar. Se A2 reordenar o publish, preservar `hub.update(state, observedAt)` a cada leitura valida.
- Interface com A4 (PREPARE_UPDATE): nao alterada; a politica de ra/chamada (preservar transporte) nao se aplica a atualizacao; `onUpdateHoldStarted/Released` e `blockedByHold` seguem iguais. Retomada reafirma as razoes ainda ativas via `onBound`.

## P2-13 - EQ recuperavel
- `NwdEqReference`: `captureIfAbsent` nao recaptura se ja ha imagem em memoria; `ensurePersisted()` repete a gravacao do MESMO texto com o instante original; `secureBeforeAdjust` e o portao do 1o ajuste (usado em `NwdMediaControl.runOne`: recusa "ajuste nao enviado: nao foi possivel gravar a referencia"). Decisao: leitura vazia (nenhuma chave publicada) NAO bloqueia o EQ (nao ha o que guardar; a UI ja mostra "sem referencia").
- Restauracao: `onRestore` nao apaga mais; `onRestoreVerified(restored, published)` so descarta se a leitura de volta coincide (readback ausente/vazio/divergente mantem a referencia gravada). Envio aceito != efeito.
- Mapa de controles por fonte (C, grep): 
  | Fonte | Controle efetivo | Quem escreve | Observadores |
  |---|---|---|---|
  | Player local | DSP PCM (`ChainDspStage`, `DspSettings`) | EqScreen/Audio Studio -> `DspSettings` | `ChainDspStage` le; sem envio a central |
  | Android Auto (midia) | DSP PCM no :aa (`MediaDsp`) | `DspSettings` -> `AndroidAaEngine.sendDsp` (unico encaminhador; bypass se config == defaults) | EqScreen so atualiza UI |
  | Bluetooth / Radio | EQ nativo NWD (Settings.System mcu_*) | `EqScreen -> NwdMediaControl.eqSet` (unica fila, `EqQueue`) | leitura de volta (`checkReadback`) e referencia; ninguem reescreve |
  | AA/AudioTrack | `Equalizer(0, session)` anexado em `AudioTrackPcmOutput` so se `attachHwDspEqualizer` (efeito de hardware, habilitado, sem escritor no app: NV se altera o som) | - | - |
  Nao ha dois observadores reescrevendo o mesmo ajuste.
- A/B (roteiro, NV): mesma fonte, mesmo trecho, mesmo volume, um parametro por vez, com a referencia gravada e Restaurar ao fim; comparar bypass efetivo vs DSP ativo (selo `SourceStatus`). Registrar solicitado / enviado / Settings / efeito percebido como provas diferentes; teste de PC nao decide qual timbre melhorou.

## Integracao cedida do A3
`AaTripColumn` (distancia + `retentionShort`, velocidade `v.speed`, `v.total` na dica) e `HomeScreen` (retencao no estado da viagem). `SplitScreen`/`AaHomeCard` nao exibem viagem MyTrip (usam BoardModel): sem mudanca.

## Patches para o principal (arquivos proibidos para A5)
Nenhum obrigatorio. Opcional: `MainActivity` pode, ao detectar `Activity.onPause/onResume`, nao chamar `disconnect/connect` por mudanca de modo (ja nao chama).
