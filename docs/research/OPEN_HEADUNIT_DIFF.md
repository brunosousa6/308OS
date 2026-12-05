# Open Headunit: diferenças do módulo `android/aaengine` (frente A5)

Data: 2026-12-05. Escopo: sessão velha, descarte (drain), enquadramento (framing), ByeBye e reconexão. Base do módulo: commit `388a2a2f293ba55c98af425cad65dbc198062c99` (OHU 4.2.0-beta1, ADR-016).
Classificação: **confirmado** = verificado por comparação de arquivos ou leitura do código; **provável** = inferido; **não verificado** = precisa de teste na central/carro.

## 1. Método e fontes

- Clone `C:/308OS_ext/open-headunit`: o `HEAD` é o próprio `388a2a2` (nenhum commit posterior no clone). **confirmado**
- Histórico upstream posterior à base: consultado pela API pública do GitHub (somente leitura, sem enviar dado do projeto), lista de commits e de arquivos de cada um. **confirmado** (consulta de 2026-12-05).
- Comparação arquivo a arquivo (fins de linha normalizados) de todo `aaengine/src/main/java/com/andrerinas/openheadunit`: 384 idênticos, 18 diferentes, 5 novos. **confirmado**
  - Diferentes: `App`, `AppComponent`, `aap/AapControl`, `aap/AapNavigationHelper`, `aap/AapTransport`, `aap/HandshakeFrameReader`, `aap/MediaSessionStatePolicy`, `aap/protocol/messages/ServiceDiscoveryResponse`, `connection/CommManager`, `connection/projection/SocketProjectionConnection`, `connection/usb/UsbDeviceCompat`, `connection/usb/UsbDeviceIdentityPolicy`, `connection/wifi/direct/WifiBandCapability`, `decoder/audio/AudioMixer`, `utils/AppLog`, `utils/HeadUnitScreenConfig`, `utils/ScreenPower`, `utils/Settings`.
  - Novos (308 OS, não existem no OHU): `aap/StaleUsbDrain`, `aap/VersionResponseResync`, `connection/wifi/modes/nativeaa/HotspotBandPreference`, `contract/LocationUpdateIntent`, `decoder/audio/MediaDsp`.

## 2. Já presente (idêntico ao OHU na base)

Nenhum destes foi tocado pela integração; vêm do upstream e valem como estão:

| Arquivo | Função relacionada a sessão velha / enquadramento / encerramento |
|---|---|
| `aap/AapReadRecoveryPolicy` | Leitura curta = fluxo sem fronteira conhecida: desconectar (EOF, ocioso no socket, DESYNC); nunca "seguir em frente". |
| `aap/AapMessageFraming`, `AapReadSingleMessage`, `AapReadMultipleMessages`, `AapMessageReassembler` | Enquadramento e FIFO com `mark/reset` (não descarta bytes). |
| `aap/HandshakeFrameReader` (base) | Lê só os bytes restantes do quadro; descarta quadros cifrados antigos por comprimento (flags 0x08..0x0f) durante a versão; falha fechada em cabeçalho em claro inválido. |
| `aap/HandshakeMessagePolicy`, `GalFinalVersionRequest`, `AapVersionNegotiation` | Resposta de versão tardia/terminal, até 3 VersionRequest no USB, 1 no TCP. |
| `connection/TeardownGuard`, `EndCausePolicy`, `UsbRecoveryAdmission`, `ConnectionArbiter`, `SettingsRestartRecovery` | Teardown em duas fases (o fechamento da conexão sempre acontece), causa do fim, admissão de recuperação do USB. |
| `AapTransport.stop()` + `CommManager.doDisconnect` | ByeByeRequest (USER_SELECTION) e espera de ~150 ms; depois `quit`, `awaitTermination`, `videoDecoder.stop`, `closeAudio`, `connection.disconnect`. |

## 3. Removido ou trocado na integração (ADR-016)

Do diff de `CommManager` (46 linhas), `AapControl` (8) e `AapTransport` (81, parte local abaixo):

- Notificação de segundo plano (`BackgroundNotification`) e `AppLauncher` (ação `LaunchApp` ignorada).
- `killOnDisconnect`: o OHU fechava atividades, parava o `AapService` e o processo. Agora só `AaHost.dispatch { onKillOnDisconnectRequested }`; a decisão é do Shell. Mesmo para `AapControl` (minimizar/voltar à Home, pedido de modo noite).
- Ramo `NearbySocket` neutralizado (Wi-Fi/Nearby inalcançável).
- Segunda tela (`SecondScreenHub`, RTP, MS912x): `auxLane()` devolve `null`; o cleanup "second screen" saiu.
- Removidos do módulo (lista completa em `android/aaengine/NOTICE`): modos Wi-Fi, SoftAp, MCU Adayo, `UsbPermissionResultReceiver`, `AppPermissions`, etc.
- Consequência para o escopo desta frente: nada removido afeta drain, framing, ByeBye ou reconexão por USB. **confirmado** (arquivos idênticos).

## 4. Local do 308 OS (não vem do upstream)

| Item | Origem | Estado |
|---|---|---|
| `StaleUsbDrain` + uso em `AapTransport` (janela de 500 ms estendida até 3 s enquanto chegam bytes) | commit `0f9519d`, campo 2026-12-04 | o caso (a) persistiu em campo (relato de 2026-12-05, ~50-55 s); **não verificado** se o telefone ainda despeja depois dos 3 s |
| `ByeBye` no `onDestroy` (`GracefulShutdown`, `ByeByePolicy`) | commit `0f9519d` | funciona só se o `onDestroy` rodar; reinstalar o APK mata o processo sem ele (motivo do item 2) |
| `VersionResponseResync` + `HandshakeFrameReader.resyncVersionResponse` + `InvalidCleartextHeaderException` | **esta etapa** | ver seção 6 |
| `UpdatePrepare`, `UpdateHold`, `IAaEngine.prepareForUpdate`, `PrepareUpdateReceiver` | **esta etapa** | ver seção 7 |

## 5. Upstream posterior à base (`388a2a2`..2026-12-05): o que é relevante

Nenhum commit posterior trata de sessão velha, drain, framing, ByeBye ou reconexão. Decisão: **nada portado**; não atualizar a dependência.

| Commit(s) | Assunto | Arquivos de `aap/`, `connection/`, `usb/` | Relevância |
|---|---|---|---|
| `e8aad3a`, `391c05e`, `ea29e13`, `e4d97bd` (#1399/#1388) | Pedido automático de permissão USB (padrão ligado) | `UsbDeviceCompat`, `UsbPermissionAskPolicy` | Baixa. O motor já tem `UsbPermissionAsks` próprio; revisar numa etapa de USB, não aqui. |
| `8ae6e71`, `a9190b8` (#1397/#1398) | Permissão `NAVIGATION_UPDATE` sob o prefixo do applicationId | só teste | Nenhuma (o módulo não declara essa permissão; navegação vai por callback). |
| `ce858a4` (#1387) | Tipo de veículo pelo Bluetooth do carro | `AapService`, `CarLinkPolicy`, `ServiceDiscoveryResponse`, `CommManager` | Nenhuma para a sessão; mexe no service discovery. Não portar. |
| `25bacfe` (#1336, Self Mode) e commits `e18509d`, `e80b891`, `4af7ff5`, `0027624`, `368683b` | Modo "self" (AA no próprio aparelho) | `AapAudio`, `AapControl`, `AapTransport`, `ServiceDiscovery...` | Nenhuma (fora do escopo USB do carro). |
| `3c3d228` (#1394), `7852736`, `a6701c3`, `e57cbfd` | Car Mode / "Exit stops everything" | `AapService`, `AapProjectionActivity`, `CarModeSessionPolicy` | Nenhuma (classes de UI/serviço do OHU, fora do módulo). |
| `4924352`, `f444d04` (#1396) | Foco de áudio do CarPlay Box | `CarPlayBoxSinks`, `AapService` | Nenhuma (CarPlay indisponível, ADR-016). |
| demais (`638042f`, `0df18d6`, `61d4d62`, `bffd17a`, `578f86e`) | testes, CHANGELOG, README | - | Nenhuma. |

Código de imersão do OHU (`AapProjectionActivity`/`SystemUI`/`LegacyImmersivePolicy`): o único trecho reaproveitável é o padrão "ao perder as flags, reaplicar depois de 2000 ms" (hoje só API < 19 no OHU). Portado como ideia (generalizado para API 19+, com limitador), não como código: `AaImmersive`.

## 6. Recuperação de sessão velha (caso de campo a)

Mecanismo do problema (**provável**, a partir do código e do log de campo): o telefone mantém a sessão antiga e despeja vídeo cifrado. O drain (`StaleUsbDrain`, teto 3 s) pode terminar no meio de um quadro; o VersionRequest sai com o fluxo desalinhado; a resposta é lida fora de fronteira ("Invalid cleartext handshake header"); o OHU falha fechado, reabre o USB e repete, ~50 s no total.

O que foi acrescentado:

1. Ao receber `InvalidCleartextHeaderException` na leitura da resposta (USB, abertura da versão, uma vez POR TENTATIVA de VersionRequest), o leitor varre o fluxo à procura do VERSION_RESPONSE (`VersionResponseResync`): canal 0, flags 3, comprimento 8..1024, type 2, major 1..255, minor 0..255 (status livre: telefones devolvem status != 0 em sessões que funcionam) e, por fim, `AapVersionNegotiation.parse`. Semeado com os 4 bytes que o leitor já consumira.
2. Limites: a janela da tentativa (`recvDeadline`: 2 s nas duas primeiras, o restante dos 10 s na última) e 16 MiB varridos. Janela esgotada sem achar: segue para a próxima tentativa do OHU (novo VersionRequest; o USB pode perder pedidos, por isso o OHU tem 3). Qualquer outro fim (erro de leitura, limite de bytes, retirado): comportamento do OHU (falha fechada e reabertura).
3. Leitura sem excesso: nunca pede mais que `wanted()` (<= 12 bytes) por vez; nenhum VERSION_RESPONSE tem menos de 12 bytes, logo a leitura não passa do fim do quadro e os bytes seguintes ficam no buffer interno da conexão para a fase TLS (que cria outro leitor em `AapSslContext`). As conexões USB servem leituras parciais do buffer de 16 KB (**confirmado** em `StandardUsbProjectionConnection.recvBlocking`). O mesmo vale para `LibusbProjectionConnection` (**não verificado**).
4. Diagnóstico novo: aviso quando o drain bate o teto de 3 s com bytes ainda chegando; log do resync (tempo, bytes varridos e descartados).

Testes (`VersionResponseResyncTest`, 13 casos, fixtures sintéticas): resposta depois de 500 B de lixo; com opções; em leituras de 1 byte; candidatos falsos (major 0, comprimento 4/enorme, flags e canal errados); limite de comprimento; limite de bytes; 2 MiB pseudoaleatórios sem falso positivo e sem ler além do quadro; semente de 4 bytes; 300 KB de lixo; prazo; limite de bytes; exceção tipada.

Limites do que isto prova: os testes provam o analisador e o contrato de leitura. **Não verificado**: se o telefone responde ao VersionRequest enquanto ainda despeja vídeo velho, e quanto tempo isso leva. Se ele só responder depois de esgotar o despejo, o resync não encurta a espera, apenas evita reabrir o USB. A falha que o resync não cobre: um byte de lixo que caia em flags 0x08..0x0f faz o leitor tratar o lixo como quadro cifrado e pular um comprimento arbitrário (até 64 KB), podendo engolir a resposta; o resultado é timeout da tentativa e o laço de tentativas existente (até 3 VersionRequest) segue valendo (o resync também é permitido uma vez por tentativa). Decisão para o arquiteto: o comentário do OHU em `AapTransport` ("depois do VersionRequest, uma fronteira desconhecida deve falhar fechada") passa a ter uma exceção limitada, validada pelo parse e só no USB. TLS e autenticação não foram tocados.

## 7. Preparação para atualização (item 2)

Ver `PrepareUpdateReceiver` (comando e resultado) e `UpdatePrepare`. Fluxo: retenção no Shell (`AaUpdateHold`) e no `:aa` (`UpdateHold`, expira em 10 min) -> `endSessionPolitely()` (ByeByeRequest) -> espera limitada do teardown (`awaitDisconnectComplete`, 500..6000 ms, padrão 4000) -> OBD pelo mesmo `ObdReleaseReceiver.applyObd` -> linha de resultado. Durante a preparação o `:aa` não faz `stopSelf` (`preparing`): um bind sem `BIND_AUTO_CREATE` não mantém o serviço vivo e o `onDestroy` correria com o teardown; o estado final (`Disconnected` e sem conexão em andamento) é conferido depois da espera, e uma conexão USB disparada antes da retenção é aguardada e encerrada de novo. Todos os caminhos de teardown do `CommManager` (`disconnect`, `transportedQuited`, link perdido) publicam `_disconnectJob` antes do estado `Disconnected` (**confirmado**, `CommManager` linhas ~1327, 1714, 1933), então `awaitDisconnectComplete` cobre todos. `EngineState.PROTOCOL_VERSION` passou de 3 para 4 (método novo ao fim da AIDL). Em timeout, USB e áudio saem como `unconfirmed`. Que o fim do teardown libera USB e áudio é **confirmado por leitura** de `CommManager.doDisconnect`; que a central e o telefone se comportam assim ao vivo é **não verificado**.

## 8. Chamadas Binder síncronas (item 5)

| Chamada | Estado | Decisão |
|---|---|---|
| `detachSurface` (síncrona; `surfaceDestroyed`) | contrato da Surface exige soltar antes de retornar | mantida síncrona; a seção crítica no `:aa` encolheu para soltar a Surface do decodificador e zerar `surface`; o `VideoFocusEvent(gain=false)` agora sai fora do `lock` que `doTouch` segura (ainda antes de retornar, para um ganho de foco posterior nunca ser ultrapassado por uma perda atrasada) |
| `attachSurface`, toque, tecla, noite, `connectUsb`, `disconnect`, `suspend*`, `setDspConfig`, `resetDspStats` | `oneway` | nada a fazer |
| `IAaEngineCallback` | `oneway` | nada a fazer (o serviço nunca bloqueia no Shell) |
| `getDspStats` | síncrona, já chamada fora da main (`EqScreen`, executor) | nada a fazer |
| `isMicPermissionMissing` | síncrona, sem chamador no Shell | nada a fazer |
| `protocolVersion` + `registerCallback` em `onServiceConnected` e `unregisterCallback` em `unbind` | síncronas na main | **mantidas**: são rápidas (o callback é oneway). Movê-las para fora da main criaria corrida (o `unregisterCallback` atrasado pode remover o registro de uma religação imediata, pois o `cb` é o mesmo objeto, e o primeiro evento de estado poderia chegar antes de `live` ser publicado). Pendência para uma etapa com teste instrumentado. |
