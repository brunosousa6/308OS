# ADR-016 — Motor do Android Auto incorporado ao 308 OS (Etapa B)

**Status:** aceito (2026-12-04, arquiteto; diretriz do usuário: Complemento 2, Etapa 02) · **Relaciona:** ADR-003, ADR-015

## Contexto
- O usuário quer o Android Auto **dentro** da experiência do 308 OS, não só um atalho para outro app. O HUR segue como fallback.
- Open Headunit (OHU), commit `388a2a2f` (4.2.0-beta1, AGPL-3.0; `docs/research/OPEN_HEADUNIT_ARCH.md`):
  - protocolo AAP em Kotlin, TLS via Conscrypt, USB por libusb (JNI) e AOA;
  - vídeo por MediaCodec H.264/H.265 (TextureView padrão, SurfaceView alternativo), FFmpeg por software como reserva;
  - `jniLibs/armeabi-v7a` presentes;
  - depende de AndroidX, Material e Kotlin; o Wi-Fi usa `play-services-nearby` (proprietário).
- ADR-003: o Shell é Java puro, sem AndroidX, por memória e tempo de inicialização na central de 2 GB.

## Decisão
1. **Módulo Gradle próprio `:aaengine`**, derivado do OHU no commit fixado. Leva só o motor: AAP, transporte USB, sessão, vídeo, áudio, microfone e entrada. **Fora:** UI do OHU, Material e `play-services-nearby`.
2. **Processo separado `:aa`** no mesmo APK. O motor roda num `Service` desse processo. A tela do Android Auto é uma `SurfaceView` do Shell, cuja `Surface` (Parcelable) vai ao serviço por Binder, e o MediaCodec decodifica direto nela.
   - Toque e teclas do volante vão do Shell ao serviço por Binder.
   - Um crash ou vazamento do motor não derruba a Home, e a memória do Android Auto se mede à parte (PSS do `:aa`).
3. **Exceção ao ADR-003 restrita a `:aaengine`:** Kotlin stdlib e os artefatos AndroidX que o motor exigir, carregados só no processo `:aa`. O processo principal continua sem AndroidX. Medir o tamanho do APK e o PSS antes e depois.
4. **Renderização:** SurfaceView, que compõe por overlay de hardware, é o padrão na Mali-400. TextureView fica como opção de diagnóstico.
5. **Transporte:** USB primeiro. O Wi-Fi fica **indisponível** até existir um caminho sem `play-services-nearby` (Wi-Fi Direct/hotspot próprio, a pesquisar).
6. **Prioridades:** ré e chamada vencem a projeção. A sessão sobrevive à troca de tela, porque o serviço não depende da Activity; quando a `Surface` some, o vídeo pausa e volta ao reaparecer.
7. **Licença:** o APK combinado (Shell + `:aaengine`) fica sujeito à **AGPL-3.0**.
   - Uso pessoal: sem distribuição não há obrigação de entregar código; o repositório privado já contém o código correspondente.
   - Se um dia houver distribuição ou acesso por rede de terceiros: publicar o código completo correspondente sob AGPL.
   - Preservar `LICENSE`, avisos de copyright e a atribuição ao OHU em `android/aaengine/`.
8. **Segurança do Android Auto:** não alterar certificados, autenticação nem restrições. O módulo usa os mesmos mecanismos do OHU, sem modificar o handshake.
9. **Reversão:** chave `aa_backend` em Ajustes com as opções motor próprio / OHU externo (ADR-015) / HUR. Sem o motor validado no carro, o padrão de fábrica continua sendo o HUR.

## Consequências
- O APK cresce (FFmpeg/libusb armeabi-v7a, Kotlin). O tamanho entra no pacote da visita.
- Validação física obrigatória antes de virar padrão: H.264 por hardware no T3, áudio, microfone, toque, PSS do `:aa`, reconexão e 50 ciclos de ré durante a projeção.

## Atualização 2026-12-04 noite — Etapa B implementada (não validada no carro)
- `:app` depende de `:aaengine`; `AaEngineService` em `android:process=":aa"` (exported=false). Sem classes duplicadas (checkDuplicateClasses OK). APK debug: ~2,7 MB → ~10,6 MB (Kotlin, protobuf, coroutines, conscrypt, libusb).
- **AIDL v2** (`PROTOCOL_VERSION = 2`): comandos de fluxo `oneway` (attachSurface, toque/multitoque, tecla, connect/disconnect, suspend); `detachSurface` e `registerCallback` síncronos. Callback: onProjectionRequested, onHomeRequested, onNavigation, onNavigationEnded.
- Serviço novo e simplificado em vez de portar o `AapService` do OHU (4885 linhas): USB/AOA, reconexão com backoff de 2 a 10 s; sem recuperação de acessório obsoleto, bloqueio de dispositivo nem CarPlay.
- O motor embutido só entra por seleção explícita na tela Auto; ausente/morto → comportamento anterior e volta à Home (linkToDeath).
- Lacunas conhecidas: sem foreground service (LMK pode matar o `:aa`); sem RECORD_AUDIO (microfone do AA); sem teclas de volante nem sinal de chamada no app; Surface só na área de conteúdo, não em tela cheia; ré só pelo sinal confirmado; lint do AGP 8.12 lê metadados Kotlin até 2.2 (o módulo usa 2.4.20; só avisos).

## Atualização 2026-12-04 noite (2) — etapa 3: robustez do `:aa`
- Foreground service enquanto a sessão está em CONNECTING/RUNNING (`ForegroundPolicy`); canal `aa_engine` só em API ≥ 26. Backoff de reconexão 2/3/5/8/10 s (`ReconnectBackoff`). 7 testes JVM no módulo.
- Permissões novas mescladas no app: `RECORD_AUDIO` (perigosa, pedida em runtime pelo Shell) e `FOREGROUND_SERVICE` (normal; ignorada em API 25). Sem `foregroundServiceType`: o alvo real é API 25; se a central passar a API 34, declarar o tipo.
- Sem microfone concedido, o vídeo e o áudio seguem e só o microfone fica mudo (`MicRecorder` → `ERROR_NO_PERMISSION`). `IAaEngine.isMicPermissionMissing()` adicionado; `PROTOCOL_VERSION` continua 2.
- Kotlin alinhado em 2.2.21 (o lint do AGP 8.12 lê metadados até 2.2); os avisos de metadados sumiram.
