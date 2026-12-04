# Substitutos open source do HUR para Android Auto (308 OS)

- Data da pesquisa: 2026-12-04
- Responsável: agente `research-assistant` (Haiku)
- Método: leitura web apenas (README, LICENSE, `app/build.gradle.kts`, páginas de issues e commits indexadas via context-mode). Nenhum binário, APK ou repositório foi baixado ou executado. Nenhum acesso à central.
- Contagens de estrelas, forks e issues vêm de snapshot da página indexada em 2026-12-04; podem diferir do momento da leitura.
- Escopo: apenas os 3 repositórios pedidos.
- Classificação: **[C]** confirmado pela fonte, **[P]** provável (inferência a partir da fonte), **[NV]** não verificado.

## 1. Contexto do 308 OS verificado localmente

- `android/app/build.gradle`: `compileSdk 36`, `minSdk 25`, `targetSdk 34`, `ndk { abiFilters 'armeabi-v7a' }` (comentário: "sem código nativo; só documenta o alvo") [C, `C:\308OS\android\app\build.gradle:22-30`].
- `ProjectionHub` é Java puro, com `ProjectionBackend` como interface e seleção por id (`select`, `remember`) [C, `C:\308OS\android\app\src\main\java\br\os308\shell\projection\ProjectionHub.java:16-55`].
- Pesquisa anterior do repositório já cita o HUR (`gb.xxy.hr`) como único app de projeção no NWD, encerrado pelo kernel em varreduras de energia [C, `C:\308OS\docs\research\NWD_REVERSE_ENGINEERING.md:28,166-172`]. Não há comparação anterior com os 3 repositórios; não houve repetição.

## 2. Tabela comparativa

| Critério | open-headunit (andreknieriem) | openauto (f1xpl) | openhu (average-web-dev) |
|---|---|---|---|
| Licença | AGPL-3.0 [C, rodapé do README/GitHub; `COPYRIGHT_..._GPLv3AFFERO.txt`] | GPLv3 [C, seção License do README] | GPL-3.0 [C, README] |
| Permite APK próprio? | Sim, mas AGPL: obriga a liberar fonte do app combinado se o código for linkado/redistribuído [P, interpretação de licença; confirmar com arquiteto/jurídico] | Não para APK proprietário sem liberar fonte GPL [P] | Idem GPL-3.0 [P] |
| Plataforma | App Android (Kotlin/Java + CMake/NDK) [C, `build.gradle.kts`; README "Android app"] | C++/Qt5 + CMake, alvo Raspberry Pi 3 [C, README/topics] | Qt Quick (QML) + C++, Linux/Raspberry/Debian ou container; não é app Android [C, README] |
| minSdk | `minSdk = 16` no flavor github; 21 no playstore [C, `app/build.gradle.kts`]. README: "Android 4.1 e newer" [C] | N/A (não Android) [C] | N/A [C] |
| compileSdk/targetSdk | compileSdk 36, targetSdk 36 [C, build.gradle.kts] | N/A | N/A |
| API 25 (7.1.1) | Compatível pelo minSdk declarado [C]; funcionamento na central **NV** | N/A | N/A |
| ABI / código nativo | Tem código nativo: `externalNativeBuild` CMake (`src/main/cpp`), NDK 29 [C]. ABI armeabi-v7a: **NV** (`abiFilters` não localizado na indexação) | Compila nativo x86/ARM para Linux [C]; ABI Android N/A | Idem [C] |
| Decodificação H.264 | Decoder de vídeo próprio; opção de codec (H.264/H.265), "Force to Use Software decoder", "Force Legacy Decoder (synchronous mode)" [C, changelog v1.5.0/v1.6.1]. Uso explícito de MediaCodec: **NV** (API não citada no README). Software H.265 via ffmpeg [C, v3.1.1] | Aceleração via OpenMAX/ilclient (Broadcom, Raspberry Pi 3), até 1080p@60 [C, README/Readme] | Não verificado no README indexado |
| Áudio | Canais de áudio (mídia/sistema/voz) e mixer, AAudio opcional [C, changelog v2.3.1, README] | Áudio dos canais Media/System/Speech via RtAudio [C] | Via PipeWire/pactl (Linux) [C, README] |
| Microfone | "Mic: fix the uplink" e Bluetooth SCO mic [C, changelog]. Input de voz no AA: **P** | "Audio input for voice commands" [C] | NV |
| USB (AOA) | Conexão USB por botão no app, "USB stability overhaul" [C]. Uso de AOA/UsbAccessory explícito: **NV** | USB hotplug [C] | USB hotplug em Linux [C] |
| Sem fio | Wi-Fi Direct / Headunit Server / Native Mode (Bluetooth + Wi-Fi) [C]. Aviso: AA 17.4+ pode impedir o gatilho sem fio; workaround root [C]. Modo "Headunit Server" exige ativar opções de desenvolvedor do AA no celular [C] | Wireless via "head unit server" (oculto em configurações de desenvolvedor) [C] | Wireless via hotspot NetworkManager/BlueZ, Linux [C] |
| Último commit | 2026-12-03 (`feat(carplay)...`) [C, listagem de commits] | Último commit visível 2024-12-12 ("Update Readme.md") [P, listagem; topo não confirmado] | Último commit visível 2026-11-08 [C, listagem indexada; pode haver mais recente] |
| Estrelas / forks | ~3,6k estrelas, 374 forks [C] | ~3k estrelas, 545 forks [C] | 0 estrelas, 0 forks [C] |
| Issues abertas | 43 abertas no snapshot [C]. Exemplos: #1288 (taskbar some ao abrir app na lateral, criada 2026-11-16) [C]; #1272 (USB não detectado em unidade Android 4.4) [C]; #1359 "[Bug]: Music Stops" [C, listagem]. Quantas são de travamento: **NV** | Contagem de issues não obtida: **NV** | Contagem não obtida: **NV** |
| Dependências | Gradle/AndroidX (`androidx.test`, multiDex, vector drawables), CMake/NDK, SSL nativo (JNI) [C] | aasdk, Boost, Qt5, CMake, RtAudio, ilclient/OpenMAX [C] | Fork de aasdk (average-web-dev/aasdk, branch openhu), Qt Quick, BlueZ, NetworkManager, PipeWire [C] |
| Esforço para ProjectionHub | Médio-alto: app separado (intent) ou módulo; AGPL e nativo; ver §4 | Alto: não é Android; requer port ou reescrita | Muito alto: Linux/Qt; não reutilizável no Shell Java |

## 3. Observações por repositório

**open-headunit (PRIORIDADE).** Único dos três que é app Android. README afirma suporte a Android 4.1+; o build Play Store exige Android 5.0+ [C]. Ativo: commits em dezembro/2026 [C]. Risco de manutenção: base grande (3.008 commits [C]) e 43 issues abertas [C]. O README tem avisos de que o AA 17.4+ pode quebrar o início sem fio e que alguns decodificadores de H.265 travam ("Stuck on Android Auto is starting") [C]. Para o 308 OS, o ponto a testar é o decoder em H.264, por software e por hardware, porque a central é ARMv7 Allwinner T3 e as notas do projeto não citam esse SoC (comportamento na T3 **NV**).

**openauto (f1xpl).** Projeto C++/Qt para Raspberry Pi 3 com aceleração OMX. Não serve como app Android. Serve como referência de protocolo e como base do openhu. Último commit visível em 2024 [P], o que indica manutenção baixa.

**openhu (average-web-dev).** Fork de openauto em Qt Quick para Linux. README traz aviso explícito: código "largely AI-generated, experimental", não revisado por auditoria, "não operar o veículo em movimento" e altera configurações do sistema (hotspot, país do Wi-Fi) [C]. Não é Android. Projeto com 0 estrelas [C]. Não recomendado para o 308 OS, exceto como referência de arquitetura de hotspot/Bluetooth em Linux.

## 4. Recomendação

1. **Testar primeiro: open-headunit (build `github`, não Play Store) como APK de teste isolado**, instalado separadamente do launcher 308 OS, sem código copiado para o Shell. Motivo: é o único Android nativo e tem mais uso [C]. Integração no ProjectionHub somente como `ProjectionBackend` que chama o app por intent, sem linkar código, para não contaminar o APK próprio com AGPL [P; decisão de licença ao arquiteto].
2. **Não testar** openauto nem openhu no 308 OS: plataforma diferente (Linux/Qt/RPi). Usar apenas como referência de estudo.
3. **HUR permanece como fallback até aprovação física.**

### Plano de teste na central (fase online; não executar agora)

Pré-requisitos: autorização explícita do usuário para a fase online (o runbook define o protocolo); nenhum ADB/flash/root sem essa autorização.

| Item | Critério de aceite | Como medir |
|---|---|---|
| API 25 / ARMv7 | App instala e abre em 7.1.1 armeabi-v7a sem crash | `logcat` filtrado (grep de `FATAL`, `AndroidRuntime`) |
| H.264 | Vídeo 800x480/1024x600 sem tela preta por 15 min | Vídeo visível + `logcat` do decoder; registrar se HW ou SW |
| Áudio | Mídia e alerta de voz audíveis; troca de fonte sem travar | Teste manual + `dumpsys audio` (grep) |
| Microfone | Comando de voz reconhecido | Teste manual |
| USB (AOA) | Detecção do celular na 1ª conexão e na reconexão | Log + teste manual |
| Sem fio | Início via Wi-Fi/BT sem intervenção; AA 17.4+ documentado | Teste manual, versão do AA registrada |
| Memória | PSS do processo de projeção < limite a definir pelo arquiteto (2 GB de RAM) | `dumpsys meminfo <pkg>` (grep de TOTAL PSS), 3 amostras |
| Estabilidade | 30 min de projeção sem queda; contagem de reconexões | Registro manual + logs |

Cada resultado deve ser registrado como **real** (com data e versão do AA) ou **simulado** (faixa SIMULADO). Nunca misturar.

## 5. Riscos

- **Licença AGPL-3.0 (open-headunit):** se o código for incorporado ao APK do 308 OS, o APK inteiro passa a ser obrigado a AGPL. Mitigação: app separado, sem linkagem. Decisão ao arquiteto.
- **Google/AA:** AA 17.4+ quebra o início sem fio em vários fluxos; workaround root exigiria alterar a central, fora desta fase [C].
- **Maturidade:** 43 issues abertas e bugs de USB em Android antigo [C]. Estabilidade na T3 **NV**.
- **Segurança:** openhu declara não ter auditoria de segurança [C]; open-headunit usa SSL nativo (JNI) [C]; revisão de código por terceiros pendente.
- **Marca:** Android Auto, Google e Apple são marcas registradas; os projetos têm avisos de não afiliação [C]. Não usar nome/logo nos materiais do 308 OS.
- **Compatibilidade:** nenhuma compatibilidade com a central é declarada aqui. Tudo que se refere à T3 é **NV**.

## 6. Bloqueios e lacunas

- Não verificado: ABI real do `abiFilters` do open-headunit (não localizado na indexação); uso de MediaCodec; uso de AOA/UsbAccessory; contagem de issues de travamento; data exata do último commit do openauto; compatibilidade real com Allwinner T3.
- Não houve download do código para inspeção local (regra da tarefa). Essas lacunas exigem leitura de fonte local em outra etapa, sem clone grande.

## 7. Decisões para o arquiteto / firmware-engineer

1. Aprovar a regra de licença: app separado (intent) e não linkado.
2. Definir o limite de PSS para a central.
3. Decidir se o teste na central entra no runbook (`docs/RUNBOOK_CENTRAL.md`) como etapa com autorização.
4. Confirmar que o HUR segue como fallback e que nenhuma troca de projeção é feita antes da aprovação física.

## Fontes

- https://github.com/andreknieriem/open-headunit (README, Stars/Forks, Issues)
- https://raw.githubusercontent.com/andreknieriem/open-headunit/main/README.md
- https://raw.githubusercontent.com/andreknieriem/open-headunit/main/app/build.gradle.kts
- https://github.com/andreknieriem/open-headunit/commits/main/
- https://github.com/andreknieriem/open-headunit/issues
- https://github.com/f1xpl/openauto (README, Readme.md)
- https://github.com/f1xpl/openauto/commits/master/
- https://github.com/f1xpl/openauto/issues
- https://github.com/average-web-dev/openhu (README)
- https://raw.githubusercontent.com/average-web-dev/openhu/main/README.md
- https://raw.githubusercontent.com/average-web-dev/openhu/main/docs/installation.md
- https://github.com/average-web-dev/openhu/commits/main/
- https://github.com/average-web-dev/openhu/issues
