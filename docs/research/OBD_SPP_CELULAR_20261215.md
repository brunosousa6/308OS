# OBD trava quando o celular conecta pelo Bluetooth (2026-12-15)

Status: **causa raiz provável identificada; correção NÃO aplicada** (decisão do usuário: só documentar).
Evidências (fora do Git): `diagnostics/session_20261215_073122/` (`logcat_0748.txt`, `logcat_boot2.txt`, `logcat_ini.txt`) e logs de 2026-12-01 (`session_20261201_160628/nwd/`, `session_20261201_173549/`, `session_20261201_181554/`). Endereços abreviados: celular `…3320`, adaptador OBD `…8DC5` (configurado na NWD como `obdaddr`).

## Sintoma
- Com OBD lendo e o celular entrando no Bluetooth da central (HFP + A2DP), o OBD cai e não volta: o app fica em `transport_error` (tempo esgotado ao conectar → `BLOCKED`).
- `OBD_RELEASE`/`OBD_RESUME`, `force-stop` do app e até a instalação da vc50 (processo novo) **não** recuperam. Só o reboot da central recupera (08:02 → OBD lendo às 08:04:23). **confirmado**

## Linha do tempo (2026-12-15, após reboot das 07:34)
| Hora | Evento (`nwdbt`) | Leitura |
|---|---|---|
| 07:36–07:39 | OBD conectado na instância SPP 0, lendo | OBD ok |
| 07:38:01 | `handle_hfp_disconnectInd` (celular sai) | — |
| 07:39:40 | `hfp_connect addr(…3320)` | celular volta |
| 07:39:53 | `cmDmSwitchRoleMoreThanOneAclHandler`, `numofacl(2)` | dois enlaces (OBD + celular) |
| 07:39:56.871 | `handleAvConnectCfm …3320` | A2DP do celular conectado |
| **07:39:57.226** | `SPP_CONNECT_IND … on_spp_connected spp_num=1 …3320` / `spp connected with no socket` | **o celular abre SPP de entrada** |
| 07:39:57.726 | `lost sppdata [1] ATST19` | a NWD injeta comando ELM no SPP do celular |
| **07:39:57.955** | `on_spp_disconnected spp_num=1 …3320` / `socket_on_spp_disconnected spp disconnected 1 So close socket` | SPP do celular cai; **o nwdbt fecha o socket do nosso OBD** |
| 07:40:28.684 | `connect_spp already connected : 0` (para `…8DC5`) | enlace SPP com o adaptador continua "conectado" no nwdbt, sem socket; a reconexão do app nunca completa |
| 07:39:59.571 | `handleAvOpenInd` (abre fluxo de áudio) | **depois** da queda: não é a causa |

## Causa raiz (provável)
1. Toda vez que o celular conecta, ele abre um SPP de entrada com a central (provável: serviço de link da NWD, `nwdapp_HdLinkManager onSppConnnected`). **confirmado** (padrão repetido em 2026-12-01 16:03, 17:34, 18:14 e 2026-12-15 07:39)
2. A própria NWD injeta um comando ELM (`ATST19` ou `ATZ`) 0,5 s depois de **qualquer** SPP novo — é a sondagem OBD de fábrica (`obdaddr`). O app nunca envia `ATST19` (`ObdGuard.INIT_SEQUENCE` usa `ATSTC8`). **confirmado** (código do app + logs)
3. O SPP do celular cai ~0,6 s depois (provável: o celular recusa o lixo AT). **confirmado** (tempo) / provável (motivo)
4. No `socket_on_spp_disconnected`, o nwdbt fecha o socket local errado (o do OBD), mas mantém o enlace SPP com o adaptador na instância 0. **provável** (único socket existente; o OBD morre no mesmo milissegundo)
5. A partir daí o nwdbt responde `already connected : 0` a cada nova conexão do app e não liga o socket novo à instância: impasse até o reboot. **confirmado** (log) / provável (mecanismo)

Não é o áudio Bluetooth em si: de manhã (07:29) o celular conectou **antes** do OBD, não abriu SPP depois, e os dois conviveram (OBD lendo de 07:29 a 07:34 com A2DP tocando). **confirmado**

## O que não foi verificado
- Contraexemplo: nenhum log mostra o celular abrindo SPP com o OBD vivo **e** o OBD sobrevivendo. Uma ocorrência com OBD do app ativo (07:39:57); as de 01/12 envolvem outro aparelho (`…3603`) e precisam ser relidas.
- Se um fechamento limpo do app (OBD vivo) faz o nwdbt soltar a instância 0 (`on_spp_disconnected …8DC5`). Nenhum log tem esse caso. O `OBD_RELEASE` das 07:50:35 foi feito com a instância já presa e não a soltou.
- O que o celular faz com o SPP (qual serviço do aparelho) e se dá para desligar isso no celular.
- Caminho de desconexão pela pilha da NWD (`com.bt.BTFeature` tx 48 `SppDisConnect` → `VH<índice>`): ver seção "Engenharia reversa" abaixo.

## Opções de correção (NÃO aplicadas; para decisão)
1. **Detectar e avisar** (barato, sem escrita na NWD): tempo esgotado ao conectar após uma queda com `BLOCKED` → mensagem "OBD preso na central — reinicie a central" no cartão/Diagnóstico, sem novas tentativas inúteis.
2. **Prevenir** (só se o teste 2 abaixo passar): ao detectar o celular conectando (HFP/A2DP pelo `key_bt_state`/eventos que o app já lê), o app solta o OBD de forma limpa antes do SPP do celular, e reabre depois de assentar (~10 s), igual à liberação em chamada já existente em `ObdLink`.
3. **Recuperar pela pilha da NWD** (escreve no Bluetooth da NWD): exige ADR e decisão do usuário (`docs/research/NWD_BT_SPP_OBD.md`).
4. **Sem código:** adaptador OBD Wi-Fi (`TcpTransport` já existe) tira o OBD do nwdbt; ou áudio pelo Android Auto/USB (o celular continua abrindo SPP ao conectar o HFP, então não resolve sozinho).

## Testes de campo propostos (carro parado)
1. Reprodução: OBD lendo → desligar e ligar o Bluetooth do celular → esperar `on_spp_connected …3320` → `So close socket` → OBD trava? Repetir 3×.
2. Release limpo: OBD lendo → `OBD_RELEASE` → procurar `on_spp_disconnected …8DC5` no `nwdbt` → `OBD_RESUME` reconecta? Se sim, a opção 2 é viável.
3. Ordem inversa: celular conectado primeiro, OBD depois, e o celular **sem** reconectar: OBD estável por 20 min?

## Engenharia reversa (análise estática, 2026-12-15; base `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.bt.bc03/sources/com/bt/`)
- **`SppDisConnect` (tx 48) não é stub** (ao contrário do `SppConnect`, `HdLinkManager.java:69-72`). **confirmado** (código). Cadeia: `BTFeature.java:1345` → `bc03/BTManager.java:1624-1625` → `HdLinkManager.java:74-76` → `feature/atpound/AtPoundBC03Feature.java:479-481` → `AtPoundProtocalUtil.java:1219-1222`, que envia `AT#VH<sppConnectedIndexNumber>`.
- O índice é um `static String` que começa em `"0"` (`AtPoundProtocalUtil.java:166`) e só muda com a indicação `SPC<n>` (`:344-346`). **O `VH` desconecta o último SPP que gerou `SPC`, não a instância presa.** Neste bug, o último SPC pode ter sido do celular (instância 1). **confirmado** (código)
- Binder sem permissão: só `enforceInterface`; `BTService` exportado com `com.bt.ACTION_START_SERVICE` (`AndroidManifest.xml:30-32`, `BTService.java:112-118`). Um app comum com o AIDL `com.bt.BTFeature` pode chamar a tx 48. **confirmado** (código); efeito real **não verificado**. É escrita na pilha BT da NWD: **exige ADR e decisão do usuário**.
- Provável: `AT#VH0` vai por `/dev/goc_serial` ao `gocsdk_xr829`, tratado como desconexão de instância ("Disconnecting SPP instance %d"); supõe `bt_module=0`, não verificado na central.
- **`ATST19` vem do binário nativo** (`gocsdk`/`gocsdk_xr829`, offset `0xf5f04`), não do Java da NWD nem do app. O binário tem tratamento especial de OBDII ("zj 5.0", "Disconnect current Devices is OBDII", `obdaddr`, `get_last_obd_addr_from_config`). **confirmado** (strings) / provável (lógica)
- Strings: "spp disconnected %d So close socket", "spp connected with no socket", "already connected : %d" (índice da instância), "sppAppInst == NULL || spp_num == 0xff", "spp_socket error:all clients are connected": SPP indexado por instância e socket local por instância/fd; coerente com fechar o socket sem desfazer o enlace RFCOMM. Mapeamento exato **não verificado**.
- `BTManager.disConnectDevice_BC()` derruba HFP/A2DP/HID/SPP: **não serve** (desconecta o celular). Binder `com.bt.hd.link.BluetoothAPI` também tem `SppDisConnect` (tx 9): não rastreado. Sockets `goc_control`/`goc_data`/`goc_spp`: protocolo não verificado (nada inventado).
- Próximo offline: desmontar (ARM32) o handler de desconexão SPP e a rotina que injeta `ATST19` no `gocsdk_xr829`.
