> **REV02 — leitura subordinada ao Git HEAD dc2b3e36:** Codigo 0.9 nativeexp (patch, inject, staging), 308 Audio (Undo/TX7), TripCalibrationMath/Sampler e tela Conexoes ja existem. NAO seguir instrucoes de reimplementacao dessas partes. Resolver so os deltas listados em `06_BACKLOG_EXECUTAVEL.csv`; o Claude pode usar Codex conforme `07_CLAUDE_CODEX_EXECUCAO.md`.

# GUIA PRATICO — arquivos e metodos para o Claude abrir primeiro

Este documento e um indice de implementacao direto em codigo, extraido do GitHub `main` auditado (SHA d27f55a) em 2026-12-15. Linhas podem mudar; use nomes de classes/metodos, nao ajuste cego por numero de linha. `NOVO` significa arquivo ainda nao criado.

## P0. Wheel — ordem precisa da mudanca

### 1. Ler eventos existentes
- `android/app/src/main/java/br/os308/shell/keys/KeyEventReceiver.java`: `ACTION = com.nwd.action.ACTION_KEY_VALUE`, `EXTRA_VALUE` e `EXTRA_TYPE`, `onReceive` gera record por `adapter.onEvent` com `SystemClock.elapsedRealtime`.
- `keys/KeyEventAdapter.java`: `REPEAT_GAP_MS=350`, `DUP_MS=20`, `LONG_MS=600`. Em `onEvent`, se `SteeringKeyMap.production()` mapeia click com suppressRepeats, o segundo evento mesmo codigo em 350ms nao envia. Nao interpretar `extra_key_type` como down/up; e origem e tipo 2 e volante.
- `keys/SteeringKeyMap.java`: pares (5,2)=NEXT, (6,2)=PREVIOUS, (7,2)=PLAY_PAUSE. NWD faz VOL+ 14, VOL- 15, MUTE 2; manter OEM. Nao enviar `ACTION_KEY_VALUE` do Shell: sem extras corretos, NWD pode interpretar POWER=0.
- `keys/KeyEventLog` e `KeyEventExport`: manter, adicionar decisao normalizada, id correlacao, destino e motivo, com FIELD/REPLAY distinto.

### 2. Mudar ownership antes de debounce
- `media/MediaCommandRouter.java` `dispatch` e `lastRoute`. Quando c.origin=STEERING, `MediaHub.activePolicy` chama `MediaSourcePolicy.resolveSteering`. NWD FM/BT ja consome, AA recebe so se sessao viva.
- `[NOVO] keys/WheelRouteCoordinator` retorna OWNER NWD, AA, LOCAL ou NONE, com reason; nunca decide apenas pela existencia de link A2DP se audio esta atualmente no AA. Registrar a decisao no Blackbox.
- `[NOVO] keys/WheelEventNormalizer` agrupa origens por identidade/downTime se existe e por origem cruzada em janela calibrada; dois eventos NWD sucessivos da mesma tecla sao cliques distintos, nao podem ser eliminados so por 350ms. `CODIGO_REFERENCIA/java/WheelRoutePolicy308.java` e inicio testado.

### 3. Corrigir a passagem ao motor AA (gargalo real)
- `android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java`: `sendMediaKey` -> `MediaCommandRouter.dispatch`, AA sink `engine.sendKey(codeOf(action))`; hoje *nao ha identidade*.
- `projection/AndroidAaEngine.java`: wrapper `sendKey(int code)` chama `IAaEngine.sendKey(code)`.
- `android/aaengine/src/main/aidl/br/os308/aaengine/IAaEngine.aidl`: ultima funcao existente e `setSurfaceless(int)` (AIDL v5 na interface, engine protocol atual tem outras versoes de callbacks). Acrescentar `oneway void sendWheelKey(int code, long gestureId, long monoMs);` ao FINAL, sem mexer em transaction indices. Atualizar `EngineState.PROTOCOL_VERSION` e contratos correspondentes.
- `android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt`: metodo `doKey()` gera `comm.sendKey(code,true,null,"shell")` e `false`; isso cai na janela fallback do AA. Implementar rota `doWheelKey(code,id,mono)` com validacao do codigo e estado, encaminhando `downTime`/id positivo ao `CommManager` e duas fases coerentes (DOWN+UP).
- `android/aaengine/src/main/java/com/andrerinas/openheadunit/connection/CommManager.kt`: `sendKey` -> `sendLogicalKey` -> `MediaKeyRoutingPolicy.shouldForward` -> `KeyDebouncePolicy.decide`. Para evento `shell-wheel` previamente alocado ao AA, pular apenas a redecisao de ownership MediaKeyRoutingPolicy; nao desarmar `KeyDebouncePolicy` globalmente. Passar identity do gesto ao downTime para distinguir duas teclas fisicas rapidas. Registrar fonte e razao.
- `android/aaengine/.../input/MediaKeyRoutingPolicy.kt`: manter comportamento para outras fontes/painel que nao passaram pelo WheelRouteCoordinator. Nao converter tudo em ALWAYS.

### 4. Testes que devem falhar antes, passar depois
`NEXT,NEXT` 180ms mesmo receptor NWD -> duas acoes; os dois eventos NWD/ANDROID do mesmo tap -> uma acao; AA A2DP concorrente sem skip duplo; FM/BT nao provocam AA key; chamada e re ganham. Se um toque nao chega a nenhum receiver por filtro NWD 100ms, logar que foi perdido no OEM e avaliar ponte ROM, nao fabricar segundo clique.

## P0. Firmware Bluetooth
- `tools/re/gocsdk/emulate_104f0.py` recebe binario original e `--write-lab`; `docs/rom09/BT_ROOT_CAUSE.md` §9.5+10 define janela e hash. Script deste pacote `apply_gocsdk_dualpass.py` aplica SOMENTE a copia, depois do SHA completo correto.
- `rom/inject_plan.py` valida `replace_system_binary` e monta replacement, mas `rom/inject.sh` possui recusa explicita de `replace_binary.tsv`. Remover a recusa SOMENTE no ramo validado de recipe 1.0 NATIVE, usar `debugfs -w` na OUT.part, read-back do binario e preservar mode/uid/gid/SELinux.
- `rom/recipe_guard_09.py` limita stage a COMPAT e prefixo 0.9; criar guarda 100 propria, nao soltar flags 0.9. `rom/ota/stage_09.py` build/verify/copy como base. `rom/ota/update-binary.sh` verificacao modelo real antes de writes.

## P0. Audio
- `screens/audio/Audio308Pane.java`: `applyPreset`, `undo` (por volta de 788), `saveProfile` (por volta de 812). `undo` deve incluir mcu_eq e loudness em ordem que respeite preset nativo.
- `screens/audio/AudioProfileStore.java`: grava nativo e DSP em separadas `SharedPreferences`. `media/NativeAudioStateRepository.java`: possui stores `mine/prev/bootBefore` e `NativeAudioBootCoordinator` le outro. Fazer transacao de perfil com `current, previous, pending` e ponteiro final, migrar formatos vc51, testar rollback de falha parcial.
- `media/NwdMediaControl.java`: leitura Settings snapshot; investigar tx7 read-only para ativo vs publicado. Evitar sinal de efeito hardware por somente valor Settings.
- `aaengine/location/SpeedVolume.kt` e `SpeedVolumePolicy.kt`: ja ajustam volume por GPS; se SmartAudio assumir, desativar esse autor por fonte e compartilhar offset. `audio/AudioPolicy.java`: fontes AA PCM e LOCAL usam DSP, FM/HFP NWD NAO.

## P1. Trip/CAN
- `vehicle/NwdTripFrame.java` parser 0x33/34/35, `NwdTripLog.java`, `TripRaiseDelta.java` compara deltas e bloqueia janela curta. `TripNowSource`, `FuelMeter`, `CalibrationLedger`, `TripRepository` integram historico.
- `vehicle/command/NwdTripQueryTransport` e `NwdQueryGuard`: TX 0x8F 0x34 e CONSULTA. Reset Trip A ainda nao tem TX comprovado, coletar reset fisico primeiro, verificar TripB preservada. Pilotar com comando novo so com transporte real.
- `docs/research/P2_14_PAINEL_VOLANTE.md`: 0xA6 de data/hora emitido em variante `no_keep`, o perfil observado do 308 utiliza `keep`. Nao trocar `can_carversion_key` como workaround.
- `0142` OBD nao respondeu em campo; nenhum painel de tensao pode tratar ausencia como 0V.

## P1. Blackbox e app
- `MainActivity.java` inicia `MediaHub.get(this).start`, `VehicleApi` e AA. `diagnostics` deve assinar eventos sem bloquear as threads dessas fontes. Ring 5min +60s do incidente, limites, redacao e export somente local. Novo `BlackBoxScreen` entra no menu `DriveMode` e bloqueia export quando dirigindo.
- `screens/HomeScreen.java`/`widget/CockpitV3Layout.java`: preservar hero Peugeot, Speed/ECO, AA e trip. Reduzir somente cortes e falhas; `NavigationUiPolicy` ja mostra seta rica.

## Finalizacao
Assim que integrar, realizar merge, versionCode monotonic, build APK real, sign, injetar ROM, ler GOC da imagem, gerar OTA, instalar campo conforme `RELEASE/` e registrar `v1.0.0` apos todas provas. Os snippets e scripts do pacote nao significam que as alteracoes estao aplicadas ao GitHub; Claude deve efetivamente codificar e enviar commits.
