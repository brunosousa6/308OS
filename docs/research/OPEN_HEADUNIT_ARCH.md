# Open Headunit (OHU) — arquitetura, API de automação e plano da Etapa B

Análise somente-leitura (2026-12-04). Material não confiável: **nada foi compilado nem executado**; só leitura de código e wiki.
Classificação: **[C]** confirmado no código/wiki lido · **[P]** provável (inferência do código) · **[N]** não verificado (exige central/teste).

## 1. Fonte fixada
- Repositório: `https://github.com/andreknieriem/open-headunit` em `C:\308OS_ext\open-headunit` (fora do Git do projeto, clone raso `--depth 50`).
- **Commit: `388a2a2f293ba55c98af425cad65dbc198062c99`** (2026-12-04, "fix(carplaybox): prevent retiring reader thread...").
- Wiki: `open-headunit.wiki.git` em `C:\308OS_ext\open-headunit.wiki` (HEAD não fixado por ser só documentação; páginas Automation/Settings/Wireless lidas).
- versionName 4.2.0-beta1, versionCode 129 (`app/build.gradle.kts:99-100`). Licença **AGPL-3.0** (`LICENSE`) + `COPYRIGHT_MICHAEL_REID_GPLv3AFFERO.txt`.
- **Atenção a nomes:** o OHU é o fork de "Headunit Revived" de andrerinas e mantém `applicationId = com.andrerinas.headunitrevived` (`build.gradle.kts:96`),
  **diferente** do HUR atual do 308 OS (`gb.xxy.hr`, Emil Borconi). São apps distintos; o código Kotlin usa namespace `com.andrerinas.openheadunit`.

## 2. Compatibilidade de plataforma
| Item | Fato | Classe |
|---|---|---|
| minSdk | 16 (flavor `github`) / 21 (`playstore`); targetSdk 36 (`app/build.gradle.kts:97-98,122`) | [C] |
| ABIs | sem `abiFilters`; `jniLibs/armeabi-v7a` traz `libavcodec.so` (1,9 MB), `libavutil.so`, `libswscale.so`, `libusb1.0.so` | [C] |
| Nativo | CMake (`app/src/main/cpp/CMakeLists.txt`): `hur_aaudio`:6, `hur_xyauto`:14, `usbhelper`:30 (JNI de libusb), `hur_soft_video`:42 (decoder FFmpeg), `hur_time_stretch`:92. ARMv7 com `-mfpu=vfpv3-d16` (:48, :97). **Sem openssl próprio e sem aasdk**: o protocolo AAP está em Kotlin (`aap/`), TLS via `SSLEngine` + **Conscrypt** (AAR com BoringSSL nativo; `ssl/ConscryptInitializer.kt`, `AapSslContext.kt`; `AapSslNative.kt` está vazio) | [C] |
| Proto | `app/src/main/proto` + `protobuf-java 3.25.5` | [C] |
| API 25 | usa `AudioFocusRequest` (API 26) com ramo legado `requestAudioFocus(listener,...)` (`aap/AapAudio.kt:291-312`); AAudio só carrega quando existe (`CMakeLists.txt:6`, `decoder/audio/AudioOutputFactory.kt:9`) → em 7.1.1 valem `AudioTrack` legado (`PcmOutput.kt:192`) e `MediaCodec` | [P] |
| Rodar no T3/R40 (7.1.1, 2 GB) | nunca executado nesta máquina/central | [N] |
| Licença do FFmpeg pré-compilado (LGPL × GPL, flags de build) | não há script/NOTICE conferido | [N] |

## 3. Mapa de módulos (caminhos relativos a `app/src/main/java/com/andrerinas/openheadunit/`)
| Módulo | Onde | Notas |
|---|---|---|
| Motor de projeção (AAP) | `aap/AapService.kt:177` (serviço em primeiro plano), `aap/AapTransport.kt:81`, `aap/AapControl.kt`, `aap/AapMessage*.kt`, `connection/CommManager.kt:94` | handshake, canais, estado; ~100 arquivos em `aap/` |
| USB (AOA) | `app/UsbAttachedActivity.kt:110` (USB_DEVICE_ATTACHED), `connection/usb/UsbAccessoryMode.kt:12,29` (switch AOA via libusb nativo), `connection/projection/{Standard,Libusb}UsbProjectionConnection.kt`, `cpp/usbhelper.c`, `res/xml/usb_device_filter.xml` | pilha do sistema ou libusb selecionável |
| Wi-Fi | `connection/wifi/` (modes, direct, scan, server), `SocketProjectionConnection.kt:25`; Nearby (`play-services-nearby`) | fora do escopo da fase USB |
| Sessão | `AapService.kt:1496-1517` (`emitSessionState`), `:1560-1620` (mapa de estados), `connection/ConnectionArbiter.kt`, `aap/AutomaticReconnect.kt` | reconexão e políticas de grace |
| Vídeo | `decoder/video/VideoDecoder.kt:51` (`MediaCodec.createByCodecName` :2179; H264 `video/avc` :783, H265 :784), software opcional `FfmpegVideoDecoder.kt` + `cpp/ffmpeg_video_decoder.cpp` (`VideoDecoderBackendPolicy.kt:39`) | HW por padrão [C]; HW real do T3 [N] |
| Render | `aap/AapProjectionActivity.kt:3387-3415` escolhe `TextureProjectionView` / `GlProjectionView` / SurfaceView por `Settings.viewMode` (**padrão 1 = TEXTURE**, `utils/Settings.kt:503,2699`); em travas escala TEXTURE→SURFACE (`AapProjectionActivity.kt:758,878`) | [C] |
| Áudio | `aap/AapAudio.kt` (foco :291-312, AudioTrack :503), `decoder/audio/` (61 arquivos: mixer, jitter, AAC por `MediaCodec` em `AudioTrackWrapper.kt:161`) | |
| Microfone | `decoder/audio/MicRecorder.kt:410` (`AudioRecord`, fonte configurável :274-279), `RECORD_AUDIO` | exige permissão em runtime |
| Toque | `aap/AapProjectionActivity.kt:2556` (`dispatchTouchEvent`), `:3059` (`sendTouchEvent`), `view/OverlayTouchView.kt` | multitoque [C] |
| Modo noturno | `utils/NightModeManager`, `AapProjectionActivity.kt:1483-1486` (`NightModeEvent`), serviço `ACTION_REQUEST_NIGHT_MODE_UPDATE` | |
| Automação | `automation/{AutomationReceiver,AutomationCommandPolicy,AutomationEffectRunner,IntentExtras}.kt`, módulo `contract/` (`HeadUnitIntent.kt`) | seção 4 |
| Dependências pesadas | AndroidX (appcompat, material, fragment, lifecycle, media, startup), Kotlin/coroutines, `bcprov-jdk18on 1.79`, **`play-services-nearby 19.3.0`** (`build.gradle.kts:78-96`) | conflita com ADR-003 |

## 4. API de automação (confirmada em `contract/src/main/java/.../contract/HeadUnitIntent.kt`, `AndroidManifest.xml:336-338` e wiki Automation)
Comandos: broadcast **explícito** a `com.andrerinas.headunitrevived/com.andrerinas.openheadunit.automation.AutomationReceiver`
(`exported=true`, sem permissão; `HeadUnitIntent.kt:15,179`). **Dois prefixos**: ações de comando `com.andrerinas.openheadunit.` (`:181`), broadcast de estado `com.andrerinas.headunitrevived.` (`:308`).
| Ação (`com.andrerinas.openheadunit.` + …) | Extras | Efeito | Linha |
|---|---|---|---|
| `ACTION_CONNECT` | `ip`,`mac`,`device_name`,`no_ui` (opcionais) | sem extras = checagem de USB (`AutomationCommandPolicy.kt:167-171`); com `ip` abre soquete :5277 | 184 |
| `ACTION_DISCONNECT` | — | encerra a sessão (serviço continua) | 185 |
| `ACTION_STOP_SERVICE` (`ACTION_EXIT`) | — | encerra sessão e serviço | 195,198 |
| `ACTION_SET_NIGHT_MODE` | `state`=`day`/`night`/`auto` | **grava** `settings.nightMode` do OHU (`AutomationEffectRunner.kt:88-100`) | 199,261 |
| `ACTION_RAISE_PROJECTION` | — | traz a projeção à frente | 232 |
| `ACTION_QUERY_STATE` | — | resposta JSON só no `resultData` de broadcast **ordenado** (`AutomationReceiver.kt:46-49`; chaves `connected`,`wireless`,`state`=nome de classe,`versionName`,`commit`; `AutomationEffectRunner.kt:200-210`) | 241 |
| `ACTION_CHECK_USB`, `ACTION_REFRESH_SENSORS`, `ACTION_RESTART_AUDIO`, `ACTION_SCREEN_ON/OFF`, wireless/Nearby/self-mode | — | existem; fora do escopo da Etapa A | 187-232 |
| `ACTION_SET/GET/RESET_SETTINGS`, `*_LOG*` | `json`/`path`/`level` | **recusadas** a menos que o usuário ligue "Allow external configuration" (`AutomationCommandPolicy.kt:68-77,108-112`); formato do JSON não lido | 245-252 |
Estado: broadcast implícito `com.andrerinas.headunitrevived.SESSION_STATE`, sem permissão, **não sticky** (`AapService.kt:1514`), extras `state` (`connecting|connected|projecting|disconnected|failed`), `transport` (`usb|wifi|self|unknown`), `reason` (string aberta), `uptime_ms` (`HeadUnitIntent.kt:311-342`).
Outros contratos: `ACTION_KEYPRESS`/`ACTION_MEDIA_KEYPRESS`, `LOCATION_UPDATE`, `NAVIGATION_UPDATE` (assinatura `permission.NAVIGATION_UPDATE`, `:169`) — não usados.
**Lacunas [C]:** sem comando de início automático (só `Settings.autoStartOnUsb/OnBoot`, `Settings.kt:1777-1783`, padrão false), sem comando de retorno ao app chamador, sem estado sticky.
Permissões do OHU (manifesto): `RECORD_AUDIO`, `SYSTEM_ALERT_WINDOW`, `ACCESS_FINE_LOCATION`, Bluetooth, `WRITE_SETTINGS`, `READ_LOGS`, `ACCESS_SUPERUSER`… (`AndroidManifest.xml:66-114`). O 308 OS **não** precisa de permissão nova para usar a API.

## 5. Etapa A (implementada)
`projection/OpenHeadunitProjection.java` (sem `android.*`) + `AndroidOpenHeadunitControl.java` (PackageManager, broadcast explícito com `FLAG_INCLUDE_STOPPED_PACKAGES`, receiver de runtime do SESSION_STATE).
Faz: detecta pacote **e** AutomationReceiver exportado (versões antigas sem API → UNAVAILABLE); `connect` = `ACTION_CONNECT` sem extras (USB); `disconnect` só com sessão; estado por SESSION_STATE
(`connecting`/`connected`→CONNECTING, `projecting`→CONNECTED); sondagem `QUERY_STATE` só do booleano `connected`; modo noturno; `RAISE_PROJECTION`; timeout de 20 s do `connect` sem telefone.
Indisponível (sem ação pública): início automático, retorno ao 308 OS, Wi-Fi/Nearby. Prioridade do hub sem escolha gravada: OHU → HUR (`gb.xxy.hr`, intacto) → indisponível. Testes: `OpenHeadunitProjectionTest` (16) + `ProjectionTest` (8).

## 6. Plano da Etapa B — incorporar o motor como módulo Gradle
Pré-requisito: Etapa A validada fisicamente (USB, H.264 HW, áudio, mic, toque, reconexão — ADR-015). **Bloqueios para o arquiteto:**
1. OHU depende de AndroidX/Material/Kotlin/coroutines (ADR-003 proíbe AndroidX no Shell) e de **`play-services-nearby`** (proprietário; incompatível com a promessa de código-fonte AGPL e provavelmente sem GMS na central). Exige módulo recortado (sem Nearby/Wi-Fi/CarPlay/second-screen) ou APK separado.
2. Licença: ver 6.3.

| Critério | Processo único | Processo separado (`android:process=":projection"`) |
|---|---|---|
| Estabilidade | queda/ANR do motor derruba o Shell | Shell sobrevive; o serviço AAP reinicia sozinho [P] |
| Memória (2 GB, OHU usa `largeHeap`) | heap compartilhado, GC do decoder afeta a UI | heap próprio; custo fixo de um 2º processo [P] |
| Desempenho | menor latência de IPC | IPC só para estado/comandos (intents/Messenger); vídeo/áudio ficam no processo do motor [P] |
| Integração | mesma `Activity`/janela possível | tela de projeção como Activity própria; o Shell comanda e consome estado |
**Recomendação [P]:** processo separado (`:projection`), módulo `:ohu-engine` recortado, contrato = a mesma API de automação internalizada (sem exportar o receiver). Incorporar a projeção na janela do Shell (`allowEmbedded`, `AndroidManifest.xml:145`) é **[N]**: `ActivityView` não é API pública no 7.1.

**6.1 SurfaceView × TextureView (Mali-400 MP2, GLES 2.0) [P]:** preferir **SurfaceView** (o `MediaCodec` escreve direto na camada de hardware, sem cópia por GPU nem `SurfaceTexture`); TextureView compõe pela GPU, custa banda/fillrate na Mali-400 e acumula latência; o padrão do OHU é TEXTURE (`Settings.kt:503`) e o próprio código recua para SurfaceView em travas (`AapProjectionActivity.kt:878`); o changelog do wiki cita SurfaceView "abaixo do Android 7". Forçar `viewMode=SURFACE` no módulo, validar no carro. GLES (`GlProjectionView`) só para decoder por software (YUV).
**6.2 Decoder:** `OMX.allwinner.*` H.264 real do T3 [N]; software FFmpeg (ARMv7 sem NEON garantido, flags `vfpv3-d16`) só como contingência; níveis/perfis/resoluções anunciados ao telefone [N].
**6.3 Obrigações AGPL-3.0 (não é parecer jurídico):** (a) uso pessoal sem distribuir não exige publicar nada [P]; (b) distribuir o APK (inclusive a terceiros) exige oferecer o **código-fonte correspondente completo** (§6) e manter avisos de copyright/licença e o arquivo `COPYRIGHT_MICHAEL_REID_GPLv3AFFERO.txt`;
(c) **incorporar código do OHU no APK do 308 OS torna o conjunto "obra derivada": o APK combinado fica sujeito à AGPL-3.0 (§5c)**, inclusive o código do Shell; processo separado no mesmo APK **não** muda isso [P]; APK separado comunicando por intents tende a ser programa distinto, mas é questão de direito [N];
(d) §13 (usuários remotos pela rede): o modo Wi-Fi/servidor do OHU pode acioná-lo se houver versão modificada [N]; (e) componentes de terceiros mantêm licença própria (Conscrypt/AndroidX Apache-2.0, protobuf BSD, BouncyCastle MIT; FFmpeg [N]; Nearby proprietário: remover).
**6.4 Não tocar (sem análise):** `ssl/NoCheckTrustManager.kt`, `ssl/SingleKeyKeyManager.kt`, `res/raw/cert`, certificados/autenticação do Android Auto, o "root workaround" do Android Auto 17.4+ (`README.md:20`) e `keystore.jkc` (nunca copiar).
