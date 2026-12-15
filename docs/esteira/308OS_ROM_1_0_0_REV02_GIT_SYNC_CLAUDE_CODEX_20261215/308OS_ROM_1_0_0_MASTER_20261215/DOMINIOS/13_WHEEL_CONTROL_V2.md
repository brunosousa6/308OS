> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Wheel Control 1.0 — teclado fisico de verdade

### Problema confirmado no codigo
NWD `InputChangeSourceRule` filtra eventos em ~100ms; `KeyEventAdapter` considera REPEAT ate 350ms e so envia FIRST com suppress=true para 5/6/7; `CommManager/KeyDebouncePolicy` tem fallback 600ms para midia sem identity. `IAaEngine.sendKey(int)` perde `downTime`; `AaEngineService.doKey` gera press+release com `downTime=null`. A NWD pode executar o mesmo comando via A2DP/RADIO/MEDIA_BUTTON. Portanto nao basta mudar constantes.

### Dono unico e contratos
Criar `[NOVO] keys/WheelEvent.java`, `WheelEventNormalizer.java`, `WheelRouteCoordinator.java`, `WheelEventFeed.java`, `WheelLearnSession.java`, `WheelProfileStore.java`. O normalizador recebe: origem `MCU_FRAME`/`NWD_BROADCAST`/`ANDROID_KEYEVENT`, codigo e tipo (5/6/7 tipo2 comprovado), timestamp mono, `downTime` se existe, id da pressao, flags e source-state. Uma entrega por fonte pode representar o mesmo botao; correlacionar por **identidade fisica quando existe**. Eventos NWD sem down/up devem ser tratados como *cliques independentes* por padrao; nao declarar dois cliques a 200ms duplicatas da mesma rota. Dedupe entre ROTAS para mesmo evento e comprovacao por log.

### Roteamento por fonte
`CALL`/`REVERSE`: teclas nao audio nao devem alterar navegação; telefone e volume ficam na NWD. `RADIO` e `BT_NATIVE`: NWD ja recebe NEXT/PREV/PLAY; Shell observa e NAO reenvia. `AA`: Shell envia apenas se OEM NAO enviou a mesma acao via A2DP/MediaSession; fator `oemAlreadyHandled` descoberto por telemetria e perfil, nao inferir do fato do BT estar conectado. `LOCAL_PLAYER`: `MediaSession` ou Hub unico, sem MEDIA_BUTTON duplo. Fonte UNKNOWN: nao disparar acao sensivel.

### AIDL e motor
Adicionar ao FINAL de `IAaEngine.aidl` (append only) `oneway void sendWheelKey(int code, long pressIdentity, long monoMs);` com contrato versionado e validacao no `AaEngineService`. Do lado `EmbeddedAaProjection` interface compat, novo `AndroidAaEngine.sendWheelKey` envia ao `:aa`; em `CommManager.sendKey` receba `downTime=pressIdentity` nao nulo, desde que identidade fisica valida. Quando NWD broadcast nao tem identidade real, criar correlator no Shell que gere id monotonic POR CLIQUE depois de unir fontes, mas nao disfarcar id sintetico como capturado; logar `identitySource=CORRELATED`.

### Chave de origem NWD
`ACTION_KEY_VALUE` `extra_key_value` e `extra_key_type` sao `byte`; `type=2` indica VOLANTE, nao press/release. Captura continua via `KeyEventReceiver` dinamico, mais opcional daemon ponte MCU no futuro. NUNCA reenviar `ACTION_KEY_VALUE`: extra ausente pode ser interpretado como POWER na NWD.

### Aprendizado
Tela `308OS Wheel Control`: ouvir cada tecla em carro parado; mostrar codigo, fonte, fase, evento bruto, acao nativa vista e destino. Mapeamento curto/duplo/longo so quando distinta a identidade; se OEM ja consome o botao, mostrar 'Nao substituivel por APK' e oferecer politica NWD apenas. Firmware MCU `data[1]==1` tem flag LONG, mas descartada na NWD antes do broadcast; ponte precisa provar acesso ao evento sem abrir UART em concorrencia.

### Testes essenciais
40 cliques duplos fisicos (intervalos 150/200/300/500ms), 100 simples, 20 press-hold se suportado, 20 trocas de fonte, 10 ciclos AA desconectar/reconectar, 5 chamadas e 5 re. Somente 1 proximo por pressionamento, em AA sem pulo duplo; NWD radio funciona normalmente; volume/mute e telefone seguem nativos. Testar reais e sinteticos separados. Ref puro em `CODIGO_REFERENCIA/java/WheelRoutePolicy308.java`.
