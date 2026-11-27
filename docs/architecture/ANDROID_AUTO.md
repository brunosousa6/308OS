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
| 5. Projeção iniciada | **provável, não comprovada** | `Player` ativo de 07:58:41 a 08:30:18 (~31 min) e o HUR alternando foco de áudio com o BT; não há log de quadro de vídeo, decoder ou toque | média-baixa |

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
  - **Encontrado estaticamente + observado (E1):** o `ProcessManager` do `com.nwd.kernel` encerra os apps listados em `OneClearConfig.xml` via `NwdManager.forceStopPackage`, em varreduras de energia/sono. Exemplo: a ocorrência 08:30:18 (logcat l. 20931).
  - Não é a troca de fonte. Ver [NWD_REVERSE_ENGINEERING.md](../research/NWD_REVERSE_ENGINEERING.md).
  - Manter o HUR vivo exigiria editar o `OneClearConfig.xml` na central: escrita, fase online + ADR.
- **Código NWD não trata AOA nem UsbAccessory** (E1). O vínculo do attach com o HUR é só o intent-filter do próprio HUR.
- **Instabilidade (inferido):** a sequência repetida `4ee1 → 4ee1 → 2d00` e o `USB Audio Device Removed` entre os attaches
  indicam renegociação. Pode ser o próprio handshake do dongle ou energia/cabo. É pendente de validação física.

## 2. Inventário de receptores na central (observado na coleta)

| Item | Achado | Fonte |
|---|---|---|
| Headunit Reloaded | `gb.xxy.hr`, **V8.2** (tag de log `HU-TransportService_Headunit Reloaded V8.2 .0`), instalado em `/data/app/gb.xxy.hr-2`. O APK não foi copiado (fora dos 28). | `packages.json` third_party[6]; logcat l. 49160 |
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

## Fontes públicas
- [Google — requisitos do Android Auto](https://support.google.com/androidauto/answer/6348019?hl=pt-BR)
- [Carlinkit Mini Ultra (loja)](https://carlinkitcarplay.com/products/carlinkit-mini-ultra-wireless-carplay-android-auto-adapter) · [Mini Ultra 6](https://carlinkitcarplay.com/collections/carlinkit-wireless-carplay-adapters/products/carlinkit-mini-ultra-6) · [revendedor (requisito cabeado)](https://www.oomipood.ee/en/product/carlinkit_mini_ultra_juhtmevaba_carplay_ja_android_auto_adap)
- [Allwinner XR Series](https://www.allwinnertech.com/index.php?c=product&id=134) · [Headunit Reloaded](https://play.google.com/store/apps/details?id=gb.xxy.hr)
- [OpenAuto (f1xpl)](https://github.com/f1xpl/openauto) · [indexador do fork opencardev](https://awesome.ecosyste.ms/projects/github.com%2Fopencardev%2Fopenauto)
