# C46 — A NWD abre a tela CAN sozinha e fecha o Spotify

Data: 19/12/2026. Pesquisa somente leitura e offline (sem ADB, sem rede, sem escrita na central). Nenhuma proposta foi aplicada.
Classificação: **confirmado** (evidência direta em log/código), **provável** (inferência sustentada), **não verificado**.

Siglas: **L** = `diagnostics/drive_20261218_1711/logcat.txt` (relógio da central = 12-18; horas citadas são as do log, iguais às do pedido). **J** = `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting/sources/com/nwd/can/service` (decompilado da NWD). **F** = `firmware/extracted/S212101` (firmware K2001N_LTDZ_S212101, o mesmo da central).

## 1. Fatos

**Abertura da tela CAN.** Quatro `ActivityManager: START ... cmp=com.nwd.can.setting/.ui.MainActivity from uid 1000`, sempre com `flg=0x10200000` (NEW_TASK | RESET_TASK_IF_NEEDED):

| Hora | Linha L | Quadro da caixa CAN antes do START | Stack do chamador (aviso `ContextImpl`) |
| --- | --- | --- | --- |
| 17:09:19.554 | 34960 | **não registrado** (L:34802 e L:34981 mostram `chatty ... can.setting expire 42/88 lines`: linhas descartadas) | L:34957, pid 8297 (processo do próprio can.setting): `AppStartHelper.startCanApp:10 <- CarKeyEventManager.handleKeyEvent:296 <- handleKeyEvent4Hiworld:46` |
| 17:16:24.859 | 46774 | `FD 04 02 20 26` às 17:16:24.851 (L:46767), 8 ms antes; solta `FD 04 02 00 06` às 24.878 (L:46784) | L:46771, mesma pilha |
| 17:16:26.057 | 47012 (stack) | `FD 04 02 20 26` às 26.052 (L:47008); solta às 26.092 (L:47026) | L:47012, mesma pilha |
| 17:16:55.869 | 48427 (stack) | `FD 04 02 20 26` às 55.865 (L:48423); solta às 55.886 (L:48440) | L:48427, mesma pilha |

O quadro `FD 04 02 20 26` aparece **só 3 vezes em todo o log** (`grep -c`), todas imediatamente antes de um START. Outras teclas da mesma família (tipo 0x02) aparecem sem abrir nada: `FD 04 02 14 1A`, `12 18`, `15 1B` (L:40460, 49034, 49387).
Duração do pulso do `0x20`: 21 a 40 ms entre pressão e soltura (L:46767/46784, 47008/47026, 48423/48440).
Logo antes de cada START dos três casos com log, o serviço CAN registra `isActivityOnTop ... activityStarting:br.os308.shell.MainActivity` (17:16:24.856, 26.056, 55.869): o Shell era a atividade no topo.

**Retorno do Shell (C12).** O Shell devolveu sua tarefa à frente 0,14 s depois: `am_new_intent br.os308.shell` com flags 268566528 = NEW_TASK | REORDER_TO_FRONT (17:16:25.001 e 17:16:55.986), `am_resume_activity` às 25.391 e 56.376. Isso é o `BcReturnPolicy` do 308 OS (`android/app/src/main/java/br/os308/shell/navigation/BcReturnPolicy.java:4-14`), não a NWD. A 2ª abertura (26.057) caiu 1,2 s depois do 1º retorno, dentro do `RETURN_COOLDOWN_MS` = 3000 ms (`BcReturnPolicy.java:35`), então a política não devolveu; o Shell reapareceu às 17:16:29.240 com `am_new_intent` de flags 270532608 (NEW_TASK | RESET_TASK_IF_NEEDED, estilo Home); origem **não verificada**. O Shell tem **duas tarefas**: 8223 (original) e 8225, criada às 17:09:19.855 (`am_create_task`, L:34993), logo após o 1º START do can.setting (L:34961, tarefa 8224); o retorno das 17:16:25 foi para a 8225, não para a 8223. Isso contradiz o "sem recriar" do comentário em `MainActivity.java:1005-1006` (ao menos no 1º retorno); **provável**, não verificado se foi o retorno C12.

**Spotify.**
- Aberto pelo launcher às 17:12:01.757 (L:37927); tocando em segundo plano: `PlaybackState {state=3 ...}` com `package=com.spotify.music` em `samples.txt:87` (amostra das 17:15:06).
- Foi para segundo plano às 17:12:14.961 (Shell recebe `am_new_intent`) e `am_pause_activity` do Spotify às 17:12:14.974 (L:38544).
- Bloqueios `skipService ... com.spotify.music/...ForegroundKeeperService ... because of activity not started!`: L:21539, 21583, 21775, 23691, 27497, 27498 e outros (16:57 a 17:02), antes de o app ser aberto.
- **17:16:25.899** `NwdBackgroundManagerService: force stop service: com.spotify.music` (L:46970), seguido de `ActivityManager: Force stopping com.spotify.music ... from pid 3047` e `am_kill ... adj 200` (L:46971-46973), 4 min 10,9 s depois de o Spotify ir ao fundo.
- Memória livre no minuto anterior: `readMemInfo: freeMem=567951360,threshold=150994944` (L:46560): **não foi falta de memória**.
- Dos 10 `force stop service:` do log, 4 têm `activity_starting` anterior no próprio log (os outros 6 não têm); nesses 4 o kill ocorreu **0,23 a 0,45 s depois** de um `nwdapp_SourceMgr: activity_starting` (16:56:36.209→.450, 16:56:56.890→57.122, 16:57:29.639→30.087, 17:16:25.457→25.899). Três desses kills (`com.didi365.miudrive.navi`) vieram de trocas para `com.android.settings`, sem relação com `com.nwd.can.setting`. Ou seja: **qualquer troca de atividade dispara a rotina**; a tela CAN não é condição necessária (provável).
- `upAudioFocusList` aparece só 4 vezes no log (L:4283, 26089, 26105, 27282) e **nunca com o Spotify**.

**Ajustes da central (coleta de 17/12).** `backups/canallinone_26.10.30A/settings_system.txt:24` `background_services_limit_count=1`; `:224` `kill_background_services=1`; `:279` `navigation_packagename=br.os308.shell`. Não existem `whitelist_packagename` nem `kill_background_services_list`. `getprop`: `persist.nwd.bms.enable=true`, `ro.nwd.config.path=/nwdappconfig` (`diagnostics/campo_20261210_rom08/pacotes/p01_rodando_182122/getprop.txt:97,223`).
Whitelist em tempo de execução (boot de 15/12): 66 entradas, sem Spotify, `mBackgroundServicesBlacklist=[]` (`diagnostics/session_20261215_073122/logcat_boot.txt:3613`); inclui `br.os308.shell` (via `navigation_packagename`), `com.nwd.can.setting`, `com.bt.bc03`, prefixos `android`, `com.android`, `com.google`.

## 2. Gatilho

**Confirmado (log + código):** a abertura é um `startActivity` explícito feito pelo próprio serviço CAN da NWD (processo `com.nwd.can.setting`, pid 8297), no tratamento de tecla. O caminho completo é:
`FD 04 02 20 26` (tipo 0x02, dado 0x20) → `CanProtocalUtil.receive` tipo 2 → `responseSWCKey` (J/impl/carcase/peugeot/raise/CanProtocalUtil.java:169-171, 4495-4510) → tabela `SWCKeyMap` 0x20→56 (J/.../raise/ProtocalConst.java:89; também 0x01, 0x19, 0x21, 0x22, 0x2A→56, linhas 72, 88, 90, 91, 94) → `CanManager.onGetSWCKey` (J/.../raise/CanManager.java:285-286) → `handleKeyEvent4Hiworld` (J/impl/manager/CarKeyEventManager.java:567-577) → `handleKeyEvent` `b==56 && b3==1` (CarKeyEventManager.java:454-459) → `AppStartHelper.startCanApp` (J/util/AppStartHelper.java:387-407: se a tela CAN já está no topo manda `ACTION_SWITCH_HEADER`, senão `startActivity` com `0x10000000|0x200000`, igual ao `flg=0x10200000` do log). As linhas do stack no log (296, 46, 10) diferem das do decompilado (versão em execução; já registrado em `docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md:5`).

**Descartados (confirmado para as 4 ocorrências, por stack; para o log, nas 3 com quadro):** os quatro START passam por `handleKeyEvent4Hiworld` (L:34957, 46771, 47012, 48427), inclusive o das 17:09:19, então não vieram de intent externo, porta, ré nem aviso do painel. Havia um segundo caminho no código, o aviso do painel: quadro tipo 0x3F (63) → `responseSpeedPopupInfo` (J/.../raise/CanProtocalUtil.java:243-248, 4543-4546) → `onGetSpeedPopupInfo` com bit 7 ou 6 ativo → `startCanApp("feature_diagnosis_settings")` (J/.../raise/CanManager.java:296-301); ele passaria por `CanManager`, não por `handleKeyEvent4Hiworld`, e não aparece no log (0 quadros `FD xx 3F`, 0 ocorrências de `feature_diagnosis_settings`). Quadros de outros tipos (ex.: `FD 05 7D 01 C0 43` com `CarCameraManager: openCamera4TurnLight:false`, L:48404, 17:16:55.538) passaram sem abrir a tela.

**Quarta ocorrência (17:09:19):** o quadro não está no log (linhas descartadas pelo `chatty`), mas a pilha é idêntica (L:34957): **provável** que seja o mesmo `0x20`; outras teclas (0x01, 0x19, 0x21, 0x22, 0x2A) levam ao mesmo código 56, por isso **não verificado** qual byte.

**Origem física do `0x20`:** **provável** a haste/botão do computador de bordo (C05, `RE_WHEEL_BC_VOLUME_PATHS_20261216.md:11,14`); duas ocorrências em 15/12 com a mesma assinatura. **Não verificado:** que alguém tenha apertado o botão (pulsos de 21-40 ms contra 130 ms de uma tecla de volante comum, L:40460-40464, sugerem toque curto ou ruído); falta marcação do toque físico e o quadro CAN do veículo antes da caixa.

## 3. Regra de background

Classe `android.os.NwdBackgroundManagerService` (framework, system_server). Fonte local: dex embutido em `F/system/framework/arm/boot-framework.oat` (offset 8312, `dex\n037`, 10 181 824 bytes; checksum recalculado só na cópia de trabalho). **Limite:** o dex está "quickened" e o jadx falha nos corpos dos métodos (`Failed to decode insn`); foram extraídas apenas strings, chamadas e nomes de campos por método (script local). A lógica abaixo é **provável**, montada sobre essas referências; condições exatas **não verificadas**.

- **Rotina que matou o Spotify:** o texto `force stop service: ` pertence a `executeKillBackgroundCount` (confirmado pelas strings do método). Ela percorre os pacotes, ignora os da whitelist (`isWhitelistBackgroundTask`) e o app no topo (`isTopActivity`, com exceção especial para `com.nwd.backcar`) e faz `forceStopPackage` do resto. É chamada pelo `MainHandler.handleMessage` com o parâmetro `background_services_limit_count` (=1 neste aparelho). Outra rotina, `executeKillBackgroundTask`, mata por tempo ocioso (`persist.nwd.background.time.m`, valor padrão desconhecido).
- **Por que o Spotify:** não está na whitelist nem na blacklist; não é o app "navi". Fica de fora do `upAudioFocusList`.
- **`upAudioFocusList`:** `updateAudioFocusList(List)` só grava a lista e escreve o log `upAudioFocusList size=N[[...]]`; aparece no `dump` do serviço (seção `audiofocus`). Se a lista protege da morte **não verificado** (não há referência direta nas rotinas de kill). Em 17:00:58-17:01:06 continha só `com.bt.bc03` e `com.nwd.setting.service`. Há ainda uma lista `bgmusic`, alimentada pelo broadcast `com.android.bgmusic` (extras `key`, `pid`, `playing`); o Spotify não foi observado nela.
- **Gatilho temporal:** Os 4 kills com `activity_starting` precedente ocorreram 0,23-0,45 s após a troca (seção 1). O Spotify ficou 4 min 10 s em segundo plano sem ser morto e caiu na primeira troca de atividade depois disso (a do `can.setting`/Shell). O caminho por ociosidade não disparou: `executeKillBackgroundTask` registra `forceStopPackage: <pkg> idle Nms` sob o mesmo `DEBUG` e o log tem **0** ocorrências (`grep -c`); logo o kill veio de `executeKillBackgroundCount` (limite 1) na troca de atividade (**provável**: o guard de DEBUG vem só das strings). Por que justamente em 17:16:25 e não em 17:12:15 (quando o Spotify também ficou em segundo plano e o Shell foi ao topo): **não verificado**. A excursão do `can.setting` isoladamente é improvável como causa, pois `com.nwd.can.setting` está na whitelist (`logcat_boot.txt:3613`); a hipótese que sobra é o Shell estar em duas tarefas (8223 e 8225) e o retorno rápido alterar a contagem de pacotes/tarefas em segundo plano (não verificado). O teste de campo 1 abaixo separa as duas.

## 4. Configurável sem modificar o APK da NWD?

**Sim, provável** (por strings do serviço e pelo código do aplicativo de ajustes; efeito no kill não testado em campo):

| Mecanismo | Quando é lido | Evidência | Observação |
| --- | --- | --- | --- |
| `Settings.System whitelist_packagename` = `[pkg1,pkg2]` | ao vivo (observer registrado em `systemReady`) | `reloadWhitelistSettings` (strings `whitelist_packagename`, `whitelist settings add ... to mBackgroundServicesWhitelist`); formato `[a,b]` e escrita pela tela "Lista branca" nativa: `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.android.car.setting/sources/com/visualframe/carsetting/WhiteListAPPSetting.java:83-127,148-166` | corrige `docs/architecture/ANDROID_AUTO.md:143` ("sem leitor"): o leitor é este serviço |
| `Settings.System background_services_limit_count` | ao vivo (observer) | `reloadBackgroundServicesLimitCount` | hoje 1; subir amplia o que fica vivo (consumo de RAM) |
| `Settings.System kill_background_services` (0 desliga tudo) | **só no boot** (`systemReady`; sem observer) | `systemReady` | valor atual 1 |
| `Settings.System kill_background_services_list` | ao vivo | `reloadKillBackgroundServiceslist` | lista de pacotes; semântica de "matar" ou "não matar" não verificada |
| `/nwdappconfig/app/BackgroundManager.ini` (`white:<pkg>`) | só no boot (`addPackageNameConfigIfNeed`) | cópia de fábrica em `F/carconfig/app/BackgroundManager.ini:1-57` (1706 B, igual ao tamanho de `backups/canallinone_26.10.30A/nwdappconfig_ls.txt:21`; hash do arquivo da central não conferido) | exige escrita em `/nwdappconfig` (root) e a gravação de ROM apaga essa partição (C44); **não recomendado** |
| Prop `persist.nwd.background.time.m`, `persist.nwd.bms.debug` | boot | `<clinit>` | não definidas em `F/system/build.prop`; só `persist.nwd.bms.enable=true` (linha 82) |

`SkipAppWhenAudioStart.ini` (35 pacotes) é outra lista (apps ignorados quando o áudio inicia), **não** é a de kill; Spotify também não está nela.

O disparo em si (tecla 56) **não** tem chave de desligamento localizada: `AppStartHelper.startCanApp` não consulta configuração; **não verificado** se o aprendizado de teclas (`getStudySwc`, CarKeyEventManager.java:384-394) permitiria remapear.

## 5. Proposta (nada aplicado)

1. **Spotify vivo (prioridade):** incluir `com.spotify.music` na "Lista branca" nativa da NWD (tela do próprio sistema, grava `whitelist_packagename`), sem root e sem alterar APK. Se o 308 OS quiser fazer isso sozinho, é escrita em `Settings.System` de uma chave da NWD: **precisa de ADR** (hoje o Shell só lê). Alternativa mais fraca: subir `background_services_limit_count` para 2 ou 3.
2. **Evento na tela Caixa CAN (F21):** o gatilho é quadro da caixa, então exibir "tecla 0x20 (FD 04 02 20 26) → NWD sobe com.nwd.can.setting" com hora e a marca de "Shell no topo / retorno do Shell (C12)". Os dados já existem no leitor `NwdTripLog`/`NwdTripFrame` (`android/app/src/main/java/br/os308/shell/vehicle/NwdTripFrame.java:62`, `VehicleBridge.java:74`), que lê as linhas `distribution--1------FD...`. Sem comandos ao MCU. Mostrar também o pulso (tempo entre `20` e `00`), útil para separar toque real de ruído. Contador por sessão e exportação no diário. Incluir na mesma lista o quadro tipo 0x3F (aviso do painel, abre `feature_diagnosis_settings`), que é o outro caminho conhecido do código para abrir a tela CAN e não foi visto no log.
3. **Teste de causa no carro (Pendências)** antes de mexer em configuração.
4. Não propor: desligar `kill_background_services` (afeta todos os apps, só no boot), editar `BackgroundManager.ini`, remapear a tecla.

## 6. Pendências de campo

1. Reproduzir sem tecla: Spotify tocando, Shell no topo, esperar mais de 5 min, abrir outro app nativo (ex.: Ajustes) e ver se o Spotify morre (separa "idade em segundo plano" de "excursão can.setting").
2. Repetir o toque no botão do computador de bordo com marcação de hora: confirma o `0x20` e a origem física; repetir **sem tocar** em nada por 10 min com o carro andando para ver se o `FD 04 02 20 26` aparece sozinho (ruído).
3. Com `adb` (somente leitura, quando houver central): `dumpsys` do serviço da NWD (seções `whitelist`, `recent`, `tasks`, `audiofocus`, `bgmusic`) para ver quem conta como segundo plano; `settings get system whitelist_packagename`; hash de `/nwdappconfig/app/BackgroundManager.ini`.
4. Aplicar a lista branca (item 1 da proposta) só após decisão e repetir o teste 1.
5. Capturar o log com `chatty` menos agressivo (ou filtrar por `CAN`) para registrar o quadro da ocorrência não coberta (17:09:19).
