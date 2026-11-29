# ANDROID_AUTO — 308 Connect

> Fase 1B (2026-11-27). Fonte: `diagnostics/session_20261127_121524_full/` (pasta ignorada pelo Git).
> Classes de evidência: **observado na coleta** · **encontrado estaticamente** · **inferido** · **testado com dados simulados** · **pendente de validação física**.
> Números de série USB foram redigidos. Nenhum log bruto foi versionado.

## 1. Resposta curta

O caminho **Telefone → BT/Wi-Fi → Mini Ultra → USB → central → Headunit Reloaded** já tem os 3 primeiros estágios
**observados na coleta**. A coleta não tem dado que comprove imagem ou toque na tela; isso fica pendente de validação física.

| Estágio | Situação | Evidência | Confiança |
|---|---|---|---|
| 1. Plugado | segundo o usuário | relato do usuário | — |
| 2. Enumerado na USB host | **observado** | `nwd/logcat.txt` l. 16816 (07:57:55), 21443, 23161, 23993, 32320: `UsbHostManager: Added device /dev/bus/usb/002/…`, VID:PID `18d1:4ee1`, `mManufacturerName=Google`, `mProductName=VehiConn` | alta |
| 3. Associado a receptor | **observado** | l. 16824: `USB_DEVICE_ATTACHED → gb.xxy.hr/.activities.MainActivity`; l. 16940: o mesmo aparelho volta como `18d1:2d00`, com a configuração `Accessory` e a interface `Android Accessory Interface` (classe 255/255). É a troca para o modo AOA. | alta |
| 4. Telefone pareado ao dongle | **inferido** | após a troca para AOA, o HUR abre o `Player` (l. 16948) e recebe foco de áudio (`NwdBackgroundManagerService: upAudioFocusList [gb.xxy.hr, …]`, l. 16963) | média |
| 5. Projeção iniciada | **provável, não comprovada na coleta de 11-27; vídeo observado em 11-29** (decodificador 1280x720, §8.2) | `Player` ativo de 07:58:41 a 08:30:18 (~31 min) e o HUR alternando foco de áudio com o BT; não há log de quadro de vídeo, decoder ou toque | média-baixa |

**Quem é o "VehiConn"? (inferido, não confirmado).** `18d1` é o VID do Google. Um telefone em AOA aparece como `18d1:2d00`
com o próprio nome de produto. "VehiConn" não é nome de telefone. O mais provável é que seja o dongle se apresentando à
central como telefone AA, que é como os adaptadores sem fio funcionam. Fica **pendente** comparar a mesma porta com e
sem o Mini Ultra (roteiro no §6). Não atribuir este VID:PID genérico ao Mini Ultra sem essa comparação.

**Ciclos observados** (todos na mesma porta `002`):

| Horário | Sequência | Resultado |
|---|---|---|
| 11-26 18:12 | o HUR abre o `Player` (sem attach no buffer) | encerrado às 18:59 por force-stop do pid 7268 |
| 11-27 07:57–07:58 | 3× `4ee1`, depois `2d00` | `Player` por ~31 min; force-stop pelo pid 7268 às 08:30:18 |
| 11-27 12:11–12:12 | 2× `4ee1` | sem troca para AOA nesse trecho |
| 11-27 12:20 | 2× `4ee1`, depois `2d00`, depois `Player` | force-stop pelo pid 7268 após ~8 s (12:21:05), durante a coleta |
| 11-27 12:39 | `4ee1`, depois `2d00`, depois `Player` | o processo morre às 12:43:14 |
| 11-27 12:43 | `4ee1` e `MainActivity` | `HUR-WirelessBT: Could not create WiFi AP, wireless AA unsupported: P2P group info null`; morto às 13:03:33 (fim da coleta) |

- **Pid 7268:** o nome do arquivo `nwd/fd_com.nwd.kernel.setting_7268.txt` associa esse pid ao processo `com.nwd.kernel.setting`.
  - **Encontrado estaticamente + observado (E1):** o `ProcessManager` do `com.nwd.kernel` encerra via `NwdManager.forceStopPackage` os apps que **NÃO** estão em `OneClearConfig.xml` (a lista é de proteção, não de alvos; correção de 2026-11-29, ver §8.1), em varreduras de energia/sono e no botão de limpar. Exemplo: a ocorrência 08:30:18 (logcat l. 20931).
  - Não é a troca de fonte. Ver [NWD_REVERSE_ENGINEERING.md](../research/NWD_REVERSE_ENGINEERING.md).
  - Manter o HUR vivo exigiria incluí-lo no `OneClearConfig.xml` na central: escrita, fase online + ADR (alternativas na §8.1).
- **Código NWD não trata AOA nem UsbAccessory** (E1). O vínculo do attach com o HUR é só o intent-filter do próprio HUR.
- **Instabilidade (inferido):** a sequência repetida `4ee1 → 4ee1 → 2d00` e o `USB Audio Device Removed` entre os attaches
  indicam renegociação. Pode ser o próprio handshake do dongle ou energia/cabo. É pendente de validação física.

## 2. Inventário de receptores na central (observado na coleta)

| Item | Achado | Fonte |
|---|---|---|
| Headunit Reloaded | `gb.xxy.hr`, **V8.2** (tag de log `HU-TransportService_Headunit Reloaded V8.2 .0`), instalado em `/data/app/gb.xxy.hr-2`. **Em 2026-11-29 12:23:49 a Play Store o atualizou para V9.0.1** (versionCode 901, targetSdk 36; §8.4). O APK não foi copiado (fora dos 28). | `packages.json` third_party[6]; logcat l. 49160 |
| HUR integrado à NWD | `sys.nwd.mic.pkg=gb.xxy.hr` e `persist.sys.navi_set_by_app=gb.xxy.hr`: a NWD entrega o microfone e o papel de navegação ao HUR | `hardware/getprop.txt` l. 123, 318 |
| ZLink | só propriedades (`persist.zlink.bgconn.state=true`, `rw.zlink.channel=nuoweida`, `rw.zlink.bt.name`, `rw.zlink.hu.acc=false`). **Nenhum pacote zlink** entre os 80. | `getprop.txt`; `packages.json` |
| CarPlay / HiCar | `sys.nwd.support.carplay=false` e `sys.nwd.support.hicar=false`; o `nwdapp_SourceMgr` registra `carPlayState = none` e `hicarConnectState = 0` | `getprop.txt`; logcat l. 16980 |
| AutoKit / TLink / CarbitLink | **não encontrados** nos 80 pacotes | `packages.json` |
| `com.didi365.miudrive.navi` | app de terceiros com um `MiudriveLinkService`, morto e reiniciado na mesma hora do attach (l. 16951–16957). Função não verificada. | logcat |
| Filtro USB do `can.setting` | `com.nwd.can.setting/.ui.common.HeadUnitActivity` tem um intent-filter. Conteúdo a ver no E1. | `packages/dumpsys_com.nwd.can.setting.txt` l. 121 |

**HUR instalado ≠ HUR acionado:** aqui as duas coisas foram observadas, porque o attach USB abre o HUR por intent.

## 3. USB: host para projeção ≠ periférico para ADB

| Papel | Evidência | Classe |
|---|---|---|
| Host (projeção) | `android.hardware.usb.host.xml` e `usb.accessory.xml` em `/system/etc/permissions`; `libusbhost.so`; kernel com `CONFIG_USB_SUNXI_EHCI0/1/2` e `OHCI0/1/2`; o dongle foi enumerado no **barramento 002** | encontrado estaticamente + observado |
| Periférico (ADB/MTP) | `CONFIG_USB_GADGET`, `CONFIG_USB_SUNXI_UDC0`, `CONFIG_USB_G_ANDROID`, `CONFIG_USB_SUNXI_USB_MANAGER`; `init.sun8iw11p1.usb.rc` usa `android_usb` com VID `1f3a` (Allwinner); `sys.usb.state=mtp,adb` | encontrado estaticamente |
| Porta OTG exposta | **não identificada**. O teste com cabo A–A não enumerou no PC. Não repetir: liga dois hosts. | pendente de validação física |
| Três caminhos de mídia USB | `ro.nwd.usb1/2/3.path` = `udisk`, `udiskh`, `udisk3` | encontrado estaticamente |

**Inferido:** a porta do Mini Ultra é host (EHCI). A porta OTG/UDC0, usada por ADB/FEL, pode ser outra, interna ou
sem conector. **Lacuna:** o `dmesg` coletado cobre só ~16 min, tomados por avisos do XRADIO, e não tem a enumeração
das 12:43. O logcat é a única fonte da enumeração.

## 4. Wireless nativo (sem dongle)

- XR829: driver `xradio` (`CONFIG_XRADIO=m`, SDIO). A Allwinner o lista como 2,4 GHz.
- O HUR tentou o modo sem fio e falhou: `wireless AA unsupported: P2P group info null` (observado).
- O AA sem fio do Google exige 5 GHz. A coleta não tem `iw list` (`nwd/iw_list.txt` vazio: o `iw` não existe na central).
- **Conclusão: caminho nativo sem fio inviável com o hardware atual.** Prioridade baixa, sem gasto nesta frente.

## 5. Matriz de caminhos

| Caminho | Produto / versão | Fonte | API/ABI | USB | Vídeo/áudio | Custo/licença | Manutenção | Próximo teste |
|---|---|---|---|---|---|---|---|---|
| Telefone → Mini Ultra → USB → HUR | Mini Ultra (SKU **desconhecido**) + HUR 8.2 | logcat (§1); a Carlinkit e os revendedores exigem AA **com fio** na central e Android ≥ 11 no telefone | HUR roda em API 25 (observado) | host, barramento 002 | o HUR decodifica H.264 via MediaCodec (decoder HW CedarX: **não verificado**) | dongle já comprado; HUR pago (já instalado) | HUR com versão 8.x ativa | §6, passos 1–4 |
| Telefone → cabo de dados → HUR | HUR 8.2 | Google: AA com fio precisa de cabo de dados | API 25 | host | idem | sem custo novo | idem | §6, passo 5 |
| AutoKit + dongle CCPA/CPC200 | não instalado | Carlinkit: linha CCPA para centrais Android | — | host | proprietário | compra; **sem compra nesta fase** | — | só referência |
| OpenAuto/AASDK | GPLv3, Linux/RPi | upstream f1xpl parado; forks (opencardev) com push até 03/2025 segundo indexador; **não verificado** | não roda em Android | — | — | GPLv3 | baixa | não reaproveitar agora |
| Telefone → Wi-Fi → central | — | HUR: `wireless AA unsupported` | — | — | — | — | — | descartado (§4) |

**O Mini Ultra "2025" é só nome comercial.** Os revendedores da linha Mini Ultra afirmam:
- funciona só onde a central já tem CarPlay/AA com fio;
- não converte entre protocolos (o requisito cabeado tem que ser AA para o telefone Android).

Aqui o HUR cumpre esse papel de AA com fio. O SKU exato (etiqueta/caixa) segue **pendente**.

## 6. Roteiro de bancada (próxima sessão autorizada, carro parado)

Também em [NEXT_CONNECTION.md](../../NEXT_CONNECTION.md) §4b. Somente leitura, sem instalar nem configurar nada.

1. Anotar o SKU (etiqueta/caixa) e a porta física do Mini Ultra.
2. Com o Mini Ultra na mesma porta: rodar `10_observe_nwd.ps1 -Snapshot dongle_on`. Esperado: `18d1:4ee1` → `2d00`, e o HUR aberto.
3. Remover o dongle (`-Snapshot dongle_off`) e reconectar (`-Snapshot dongle_again`). Comparar se o "VehiConn" some e volta.
4. Se a projeção abrir, verificar: imagem, toque, áudio de mídia, microfone (`sys.nwd.mic.pkg`), retorno da ré, estabilidade por 10 min, reconexão, e retorno após ACC off/on. Ver se o force-stop vem do pid de `com.nwd.kernel.setting`.
5. Comparar com o telefone direto por **cabo de dados**, na mesma porta, sem o dongle.
6. O LED do dongle indica só alimentação; não serve como prova de enumeração.

## 7. Integração no 308 Shell

- O `AutoScreen` mostra o estado da projeção por meio de um backend: `indisponível`, `simulado` ou `externo` (abre o HUR só por intent pública com fallback).
- Faixa SIMULADO quando o backend é simulado.
- O 308 OS **não reimplementa** o protocolo AA (licença Google) nem compõe o vídeo do AA em janela (depende do receptor, sem promessa).
- Estados testados em JVM: conectando, conectado, falha, desconectado e retorno (ver E5/E6 no STATUS).

## 8. Integração no Shell (2026-11-29)

> Escopo ético: só interoperabilidade. Nada do HUR foi descompilado nem copiado; usam-se apenas (a) o que o próprio Android publica sobre o pacote (`dumpsys package` coletado), (b) o comportamento visto no logcat e (c) o lado NWD (jadx dos APKs da central + configs coletadas). O 308 OS **não reimplementa** o protocolo Android Auto, certificados ou AOA.
> Esta seção está em `docs/architecture/ANDROID_AUTO.md` (o `docs/research/ANDROID_AUTO.md` pedido não existe; manter um só arquivo).
> Abreviações: **L9** = `diagnostics/session_20261129_122525/nwd/logcat.txt`; **L7** = `diagnostics/session_20261127_121524_full/nwd/logcat.txt`; **DP** = `diagnostics/session_20261129_122525/nwd/home_preferred.txt` (é um `dumpsys package` completo de 2026-11-29); **CFG** = `diagnostics/session_20261127_175531/vendor_files/nwdappconfig/app/`; **J** = `diagnostics/nwd_re/session_20261127_121524_full/jadx/`; **PM** = `J/com.nwd.kernel/sources/com/nwd/kernel/sendkey/ProcessManager.java`; **MK** = `.../sendkey/MCUKeyReceiver.java`; **SM** = `J/com.nwd.kernel/sources/com/nwd/kernel/source/SourceMgr.java`.
> Classes: **confirmado** (log ou código lido) · **provável** (correlação) · **não verificado**.

### 8.1 Por que e quando a NWD encerra o HUR

**Correção de leitura.** `OneClearConfig.xml` é lista de **proteção**, não de alvos: cada `<ProcessItem PackName=...>` entra em `mXmlPackNameList` (`PM:303-305`), o processo que casa (nome exato ou prefixo `*.*`, `PM:88-116`) fica `bFind=true` e é poupado; **o que não casa recebe `forceStopPackage`** (`PM:154-174`). `gb.xxy.hr` **não está** no XML coletado (grep por `xxy` em todo `CFG`: 0 acertos; XML: `CFG/OneClearConfig.xml:1-360`). Confirmado. O prefixo `powernotkill.` é só tirado do nome na comparação (`PM:93-96,107-110`) e o comentário do XML diz que ele serve para "não ser encerrado ao desligar" (`CFG/OneClearConfig.xml:155`); em `ClearAllTask` **só** entradas com esse prefixo protegem (`PM:211`).

| # | Mecanismo / gatilho | Poupa | Efeito no HUR | Evidência | Classe |
|---|---|---|---|---|---|
| 1 | `OneKeyClear(0)`: estado do MCU vai a 0 (desligar/ACC) → `killAllApp(0)` (`MK:628-633`; `MK:364-377`) | lista do XML + launcher HOME (`PM:117-119`, `KernelUtils.java:354-367`) ; **sem** isenção do app de navegação | **encerrado** | L9:26345,26363,26413 (19:48:36); L9:30466,30487,30540 (20:32:26); L9:31488,31525 (20:38:34): `old mcu state = 3,new mcu state = 0` → `mcu_state = 0` → `Force stopping gb.xxy.hr ... from pid 7268` | confirmado |
| 2 | `ACTION_MEMORY_CLEAN` (`MK:313-317`, powerstate 1) | só o app do **topo** (`PM:84-87`) + XML | **encerrado** se não está no topo | L9:44025 (MEMORY_CLEAN), L9:44046-44047 (`removeTask`), L9:44114-44115 (`bFind=false gb.xxy.hr` → `forceStopPackage`). O remetente **não é logado**; `NwdBeepHelper: beep start` do systemui (pid 6665) vem 34 ms antes (L9:44020) e o painel de brilho da barra foi aberto em 12:20:20 (L9:44012) | gatilho: **provável** = toque do usuário no botão de limpar da barra NWD; efeito: confirmado |
| 3 | `killAllApp(3)` (MCU `mcuState=3`) | `nwd*`, `zhidao`, e **o app de navegação** (`PM:130-144`) | a **tarefa** é removida (`ClearAllTask`/`removeTask`: L9:39134-39135), mas o **processo é poupado** ("is navi not need kill": L9:39173; código `PM:138-143`) | L9:39068-39074; correto porque `navigation_packagename`=`gb.xxy.hr` (ver 8.1.1) | confirmado |
| 4 | `ForceSleepKill` do XML | n/a | `gb.xxy.hr` não consta (`CFG/OneClearConfig.xml:348-359`) | — | confirmado |
| 5 | **Não é a NWD**: saída própria do HUR | n/a | `HUR-NATIVE: failed to perform USB read: -4` (libusb `-4` = `NO_DEVICE`), `Projection session ended ... session_error` (L9:42494-42523), processo morre (L9:42562) junto de `DiDiSrv ... 18d1:2d00 remove` (L9:42557) | a causa da remoção física do aparelho **não** está no log | confirmado (sequência); causa: não verificado |
| 6 | **Não é a NWD**: atualização pela Play Store | n/a | `Force stopping gb.xxy.hr ... installPackageLI` (L9:49737) e `pkg removed` (L9:49862); `codePath -2 → -1` (L9:49739) | `installerPackageName=com.android.vending`, `lastUpdateTime=2026-11-29 12:23:49` (DP:10759,10758) | confirmado |
| 7 | Outras listas do framework (sem evidência de que matem o HUR) | — | `TaskWhitelist.xml` (matar o processo 5 s após sair do app, salvo os listados; liga com `sys.whitelist.enable`, **ausente** no `getprop`) (`CFG/TaskWhitelist.xml:3-11`); `BackgroundManager.ini` (`white:`/`black:` por falta de memória) (`CFG/BackgroundManager.ini:1-6`); "nwd protect package" (só `android` e `com.google.android.gms`: L7:15104 e demais) | HUR ausente nos três; **nenhum** `Force stopping` do HUR vem de outro pid que não 7268 (L9: 4 ocorrências com pid 7268 = L9:26413,30540,31525,44117; as outras 2 são a instalação, L9:49737,49862) | não verificado se ativos |

O pid 7268 é o `com.nwd.kernel.setting` (mesmo pid dos logs `nwdapp_SourceMgr`/`nwdapp_ProcessManager`; L9:40562, 44037).

**O Shell também é alvo.** Quando o `br.os308.shell` (eval) não era HOME, o mesmo pid o encerrou: L9:26173 e L9:30211 (`Force stopping br.os308.shell ... from pid 7268`). Como HOME, `OneKeyClear` o poupa (o pacote do HOME resolvido é isento: `PM:75,117-119`), **mas** `ClearAllTask` não tem essa isenção e protege só `powernotkill.*` (`PM:197-262`): em estados 0/3 a **tarefa** do Shell pode ser removida (provável; **não verificado** com o Shell como HOME, porque o último log de varredura é anterior ao H5: L9:44103 `launch packname com.android.launcher`).

#### 8.1.1 Existe forma suportada pela UI da NWD?

| Caminho (UI `com.android.car.setting`) | O que grava | Protege o HUR? | Evidência | Classe |
|---|---|---|---|---|
| Launcher padrão (`DefaultSetting`) | `persist.nwd.launcher.default` (`DefaultSetting.java:290`; lista `:385-406`) | **Não** é para o HUR; protege o **Shell** de `forceStop` ao ser o HOME resolvido | `getprop`: `persist.nwd.launcher.default` (`session_20261127_175531/hardware/getprop.txt:101`); `PM:117-119` | confirmado |
| App de navegação (`NavigationSetting`) | `Settings.System navigation_packagename` (`NavigationSetting.java:32,177`) | **Parcial**: só no estado 3 (`PM:138-143`); **não** nos estados 0 e 1 (linhas 1 e 2 da tabela). Já está definido como `gb.xxy.hr`: o kernel o trata como navegação (`check gps app start`, `Appid = 1`: L9:40564-40568; `persist.sys.navi_set_by_app=gb.xxy.hr`: `getprop.txt:123`) | confirmado |
| "Lista branca" (`WhiteListAPPSetting`) | `whitelist_packagename`, `whitelist_appname`, `appautorun_packagename` (`WhiteListAPPSetting.java:28-35,125-127,175-177`) | **Não verificado**. Nenhum leitor em `com.nwd.kernel` (grep); o `LauncherModel` as lê só para um diálogo ao instalar app, ligado por `show_white_list_dialog_on_app_installed` do `UartConfig.ini` (`LauncherModel.java:642-657,686-696`). O nome ("autorun") sugere inicialização, não proteção | não verificado |
| Qualquer tela que edite `OneClearConfig.xml` | — | **Não existe**: grep de `OneClear\|powernotkill\|forceStop` em `com.android.car.setting` = 0 acertos relevantes | grep | confirmado |

**Fora da UI (escrita na central: fora do escopo atual; exige ADR e fase online):**
- **Pacote de atualização pequeno da NWD** (`SmallPackageUpdater` no launcher da NWD): o `_config.ini` do pacote aceita `need_add_oneclearconfig_packagename`, que acrescenta `<ProcessItem PackName="powernotkill.<pacote>" />` ao `OneClearConfig.xml` (`J/com.android.launcher/sources/com/nwd/updater/util/ConfigMerger.java:18,175-178`); também `need_add_whitelist_packagename` → `TaskWhitelist.xml` (`:179-182`) e `need_add_skip_audip_packagename` → `SkipAppWhenAudioStart.ini` (`:183-192`). Disparo, formato e assinatura do pacote: `SmallPackageUpdater.java:939-940,1008-1009` **não analisados**. Não verificado.
- **Edição direta do arquivo**: `/nwdappconfig/app` é `drwxrwxrwx` e os XML são `-rwxrwxrwx` (`session_20261127_175531/vendor/ls_nwdappconfig.txt:4,52`), isto é, qualquer processo escreveria. É escrita na central, sem guarda e sem rollback: **não recomendado**.
- **Lado do Shell (sem tocar na central):** abrir o HUR a partir do Shell o deixa no topo; no estado 1 o topo é poupado (`PM:84-87`). Na prática, "não tocar em Limpar memória durante o AA" e "o HUR morre ao desligar a ignição" são limites aceitos até haver ADR.

### 8.2 Como o HUR é acionado e qual fonte de áudio a NWD lhe dá

- **Gatilho: `USB_DEVICE_ATTACHED`, não `USB_ACCESSORY_ATTACHED`.** A central é o **host** USB; o aparelho aparece como dispositivo (`18d1:4ee1`, depois `18d1:2d00`) e o sistema lança `gb.xxy.hr/.activities.MainActivity` com `from uid 1000`: L9:27117 (`mVendorId=6353 mProductId=20193`), L9:27125-27126, L9:27132 (`mProductId=11520`). O filtro está no manifesto do HUR (DP:580-583). **O mesmo filtro é declarado por outros dois apps** (`org.prowl.torque`, `OCTech...TouchScan`; DP:580-583). O código NWD não trata AOA nem `UsbAccessory` (`NWD_REVERSE_ENGINEERING.md:172`). `UsbAccessory`/`ACTION_USB_ACCESSORY_ATTACHED` são do lado do telefone e não se aplicam aqui. Confirmado.
- **Sequência de 11-29** (L9): 11:52:23 `4ee1` → 11:52:24 `2d00` (L9:32979-33004), `Player` iniciado pelo próprio HUR (`START ... Player from uid 10059`, L9:40543 em 12:19:30), decodificador criado, `1280 x 720`, foco de vídeo `PROJECTED_NO_INPUT_FOCUS` (L9:40610-40625,40688). **A projeção de vídeo aconteceu** (isto supera o "não comprovada" da §1) e durou ~18 s até o item 5 da tabela 8.1.
- **Fonte atribuída pela NWD.** O `Player` entra no `SourceMgr` como `activity_starting` → `start other app` → `check gps app start` → `changeSource ... Appid = 1, SourceId=0, packagename=gb.xxy.hr` (L9:40562-40568; repetido em L9:43442-43448). Motivo: `notifyThirdAppIn` compara com `navigation_packagename` e, se igual, usa `Appid=1` (navegação) (`SM:1356-1374`, trecho `:1362-1367`). O topo anterior continuou "rádio" (`Appid = 8,SourceId=4`: L9:40570) e **nenhum quadro MCU 1/3** seguiu o início (o último `F005010300000009` é L9:40220, 12:19:26, antes do HUR).
- **A central troca a fonte só quando o app faz som.** `key_is_third_switch_source=0` (comentário: "0 = só depois que o app emite som; 1 = ao entrar") e `key_response_audiofocus=1` (`CFG/UartConfig.ini:289-291`). Caminho: `ACTION_STREAM_MUSIC` com estado 1, fonte atual > 0 e topo sem "nwd" → `notifyThirdAppIn(..., true)` (`SM:546-559`). Isso corrige a nota anterior de que o padrão seria `true` (`NWD_REVERSE_ENGINEERING.md:449`): nesta central é `0`. Nenhum log tem "switch source by third app sound". Classe: **confirmado** (config + código) / **não verificado** (efeito real com a fonte em rádio).
- **Foco de áudio do Android:** o HUR entra na lista de foco do `NwdBackgroundManagerService` (`upAudioFocusList size=3[[gb.xxy.hr, com.nwd.setting.service, com.bt.bc03]]`: L9:33101) e sai quando morre (L9:42554). O microfone é entregue ao HUR por `sys.nwd.mic.pkg=gb.xxy.hr` (`getprop.txt:318`).
- **O áudio sai mudo ou precisa de fonte? Não verificado.** Em 11-29 a fonte do MCU já era 0 (Android) quando o HUR abriu (L9:40194-40220) e `mcu_mute=0` no fim (`session_20261129_122525/nwd/mcu_mute.txt`), mas não há teste auditivo nem sinal de áudio do HUR no log. **Hipótese a testar:** abrindo o HUR com a fonte em rádio (4), o som deve ficar mudo até o HUR emitir áudio, e a troca depende de `SM:546-559`. Não afirmar mudo nem funcional até a visita.

### 8.3 O que o Shell pode fazer só com APIs públicas

| Recurso | API pública | Estado no Shell / ajuste | Evidência | Classe |
|---|---|---|---|---|
| Atalho/tile "Android Auto" abre o HUR | `PackageManager.getLaunchIntentForPackage("gb.xxy.hr")` + `FLAG_ACTIVITY_NEW_TASK` | **já existe** (`android/app/src/main/java/br/os308/shell/projection/AndroidLauncher.java:13-26`; `ExternalReceiverProjection.java:46-56`; `<queries>` em `android/app/src/main/AndroidManifest.xml:13-18`). Não fixar o nome da activity: o launcher da NWD abre `MAIN ... cmp=gb.xxy.hr/.activities.DispatcherActivity` (L9:24002), e é o que `getLaunchIntentForPackage` produz | L9:24002,26926,30913 | confirmado |
| Detectar aparelho USB presente | `UsbManager.getDeviceList()` (somente leitura) + `BroadcastReceiver` **dinâmico** para `ACTION_USB_DEVICE_ATTACHED/DETACHED` | **não existe**. Mostrar só "aparelho 18d1:xxxx presente/removido". **Não** chamar `requestPermission`/`openDevice`, **não** ler número de série, **não** declarar `<intent-filter>` USB no manifesto (já há 3 apps; mais um geraria seletor e atrapalharia a abertura automática do HUR, L9:27125). `2d00` presente = modo acessório (provável AA ativo); `4ee1` = antes da troca | DP:580-583; L9:27117,27132 | confirmado (eventos); uso: provável |
| Voltar ao Shell ao sair | HOME resolve para o Shell (`DP:5490-5497`, `mAlways=true`; candidatos: launcher NWD, Shell, `FallbackHome`; **HUR não é candidato**) | O sistema já devolve o HOME quando o HUR morre: L9:42590 (`am_resume_activity ... Launcher`; hoje seria o Shell). `MainActivity.java:368` chama `onReturnedToShell()` | L9:42562,42590 | confirmado (com o launcher NWD) / provável (com o Shell) |
| Mostrar estado "rodando / não" | sem permissão: `UsbManager` (acima). Já tem acesso a notificações e `MediaSessionManager` (`media/NotificationService.java`, `media/MediaHub.java`): sessão de mídia ativa do `gb.xxy.hr` e/ou notificação dele | O HUR declara `MediaButtonReceiver` (DP:4016,5398), então **provavelmente** publica `MediaSession`; **não verificado** (em `media_session.txt` só havia a do telecom, sem AA ativo). Manter `CONNECTING` "aberto no receptor, estado desconhecido" até validar (`ExternalReceiverProjection.java:5-8,52`). Evitar `getRunningAppProcesses` (inconclusivo em API 25 para outros apps) | DP; `media_session.txt` | provável / não verificado |
| Teclas do volante durante o AA | nada a fazer no Shell | `MCUKeyReceiver` converte `ACTION_KEY_VALUE`: `5/6/7/-108/-107` → `MEDIA_BUTTON` (próx., ant., play/pause) **só se** `current_source==0` e fonte não-NWD (`MK:198-225`, `MK:776-788`); setas/OK/giro → `injectKeyEvent` na janela do topo (`MK:151-197`); HOME (`20`) → keycode 3 (`MK:147-150`). Com o HUR no topo, o MEDIA_BUTTON chega ao receptor dele (DP:4016,5398). O Shell **não** assina `ACTION_KEY_VALUE` hoje (grep em `android/`: 0). **Se o "modo aprender" for feito:** desligar a captura enquanto a projeção estiver ativa (evitar duplicidade) e **não** ativar `MediaSession` própria com `setActive(true)` durante o AA (a mais recente recebe o botão no 7.1) | `MK` | confirmado (código) / não verificado (efeito com o HUR) |

**Script 04 (`scripts/04_collect_system_apps.ps1`): o que ajustar (só proposta; não alterado).**
1. Hoje apps de terceiros são só **listados** (`$third`, linha 25) e nunca recebem `dumpsys` (a coleta usa `$targets` de `$sys`, linhas 24, 28, 33-37). O HUR aparece em `packages.json:286-287` (`/data/app/gb.xxy.hr-2/base.apk`; hoje `-1`).
2. Acrescentar `-ThirdPartyPackage @('^gb\.xxy\.hr$')` aplicado a `$third` e, para cada um, só `dumpsys package <pkg>` (permitido pela guarda: `Adb308.psm1:168-169`) salvo em `packages/dumpsys_<pkg>.txt`. Isso entrega filtros de intent, permissões, versão e instalador **sem APK**. Já temos isso para 11-29 em DP (falta só o `meta-data` do filtro USB).
3. Cópia do APK de terceiros: **opcional**, sob `-PullThirdParty` (padrão desligado); o caminho vem de `pm list packages -f -3` (não fixar `-1/-2`); fica em `diagnostics/` (fora do Git). Para o escopo ético basta o `AndroidManifest.xml` (nunca `jadx` do HUR). Não é necessário para as perguntas desta seção.
4. A guarda permite só `dumpsys package <p>`, `dumpsys activity services [p]`, `dumpsys media_session`, `settings get system <chave>` (`Adb308.psm1:168-172,187`): na visita, com o AA ativo, coletar `dumpsys activity services gb.xxy.hr`, `dumpsys media_session` e `settings get system navigation_packagename`. `dumpsys notification/usb/audio` **não** são permitidos: seriam mudança de guarda (decisão do arquiteto).
5. Nota: o script 05 já coleta **todo** `/nwdappconfig/*.ini|xml|conf` (`scripts/05_collect_vendor_files.ps1:27`; arquivos em `session_20261127_175531/vendor_files.json:167-…`); logo `NWD_REVERSE_ENGINEERING.md:28,239,251` ("não coletada") estão desatualizados.

### 8.4 Riscos

| Risco | Situação | Evidência | Classe |
|---|---|---|---|
| O HUR agir como launcher/HOME | **Não**: o HUR não está entre os candidatos de HOME (`Selected from:` lista launcher NWD, Shell e `FallbackHome`) e o HOME preferido é o Shell | DP:5490-5497 | confirmado (V9.0.1, em 11-29) |
| O HUR tomar a frente sozinho | **Sim, por desenho**: ele próprio dá `START Player from uid 10059` ao conectar, mesmo com outro app no topo; tem `REORDER_TASKS` e `SYSTEM_ALERT_WINDOW` e inicia no boot (`TransporterService` com `BOOT_COMPLETED`/`QUICKBOOT_POWERON`) | L9:40543; DP:10768,10774,4293,5079 | confirmado. O Shell deve tolerar `onPause` sem tratar como falha |
| Conflito USB/AOA com o Shell | Baixo **se** o Shell só listar (8.3). Conflitos reais já presentes: 3 apps com `USB_DEVICE_ATTACHED` (DP:580-583) e o daemon root **`didisrv`** (MiuDrive, 2019) que registra inserção/remoção de `18d1:4ee1/2d00` (L9:42557,43399,43429; `init.sun8iw11p1.rc:142-146,583-587`; ligado por `persist.sys.nwd.support.didisrv=1`; roda de `/data/local/tmp/.lib/didisrv`: `session_20261127_121524_full/nwd/ps.txt:107`). Papel dele: **não verificado** | idem | confirmado (existência) / não verificado (papel) |
| Renegociações repetidas `4ee1→2d00` | observadas em todos os ciclos (L9:32209-33004) | L9 | confirmado |
| NWD encerrar o HUR (8.1) | ignição/desligamento e botão "limpar" | 8.1 | confirmado |
| NWD remover a tarefa do Shell (HOME) | provável em estados 0/3; sem log pós-H5 | `PM:197-262` | não verificado |
| Versão nova do HUR sem observação | todo o comportamento de 8.1/8.2 foi visto na V8.2; a central está na **V9.0.1** (`versionCode=901 minSdk=21 targetSdk=36`, `DP:10744-10745`; flags `LARGE_HEAP`, `PARTIALLY_DIRECT_BOOT_AWARE`) | DP:10744-10760 | confirmado (versão) / não verificado (comportamento) |
| Memória (2 GB) | HUR tem `LARGE_HEAP`; o Shell no HOME + HUR + serviços NWD | DP:10749 | não verificado |

### 8.5 Recomendações

1. **Manter o backend `external`** (já existe) e adicionar, em ordem: (a) detector USB passivo (8.3), (b) estado por `MediaSession`/notificação do HUR só depois de validar na central; nenhum deles abre o dispositivo USB.
2. **Não tentar proteger o HUR pelo Shell.** A única proteção por UI já em uso (app de navegação = HUR) cobre só o estado 3. Para cobrir os estados 0 e 1 é preciso o `OneClearConfig.xml` → **ADR + fase online** (opções em `decisoes_para_arquiteto` do relatório: nenhuma; edição direta; pacote `_config.ini` da NWD).
3. **Visita seguinte (somente leitura):** `dumpsys package gb.xxy.hr` (V9.0.1, incl. `meta-data` USB); `settings get system navigation_packagename`; durante o AA `dumpsys media_session` e `dumpsys activity services gb.xxy.hr`; teste de áudio do HUR com a fonte do MCU em 0 **e** em 4 (rádio), com rótulo `-Snapshot`; apertar HOME durante o AA e ver se a sessão sobrevive; ciclo ACC off/on com o Shell como HOME e conferir `ProcessManager ... br.os308.shell` (`removeTask`?); tocar em "limpar" **uma vez, rotulado**, para fechar o remetente de `ACTION_MEMORY_CLEAN`.
4. Atualizar `TASKS.md`/`STATUS.md` pelo agente principal (este agente só tocou `docs/architecture/ANDROID_AUTO.md` e uma correção em `docs/research/NWD_REVERSE_ENGINEERING.md`).

## Fontes públicas
- [Google — requisitos do Android Auto](https://support.google.com/androidauto/answer/6348019?hl=pt-BR)
- [Carlinkit Mini Ultra (loja)](https://carlinkitcarplay.com/products/carlinkit-mini-ultra-wireless-carplay-android-auto-adapter) · [Mini Ultra 6](https://carlinkitcarplay.com/collections/carlinkit-wireless-carplay-adapters/products/carlinkit-mini-ultra-6) · [revendedor (requisito cabeado)](https://www.oomipood.ee/en/product/carlinkit_mini_ultra_juhtmevaba_carplay_ja_android_auto_adap)
- [Allwinner XR Series](https://www.allwinnertech.com/index.php?c=product&id=134) · [Headunit Reloaded](https://play.google.com/store/apps/details?id=gb.xxy.hr)
- [OpenAuto (f1xpl)](https://github.com/f1xpl/openauto) · [indexador do fork opencardev](https://awesome.ecosyste.ms/projects/github.com%2Fopencardev%2Fopenauto)
