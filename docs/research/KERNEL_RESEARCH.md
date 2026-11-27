# KERNEL_RESEARCH — kernel para T3 (sun8iw11p1 / família R40)

**Evidência:** obs = observado na coleta (`diagnostics/session_20261127_121524_full/kernel/`) · est = encontrado
estaticamente (`config.gz`) · inf = inferido · pend = pendente de validação física.

## Kernel atual (obs)
- `Linux 3.10.65 #1 SMP PREEMPT`, gcc 4.6.3 Linaro 2012.02, compilado em 2022-12-28.
- 8 UARTs; `config.gz` coletado (21 KB).
- Módulos carregados: `xr829_*`, `gt9xx_ts`, `hyn_cst3xx_ts`, `semi_touch_driver`, `pt2313`, `tda7703`, `tef6851`, `si4754`,
  `rda5807m`, `qn8035`, `nwd_ad_key`, `gpio_sunxi`, `mali`.
- O SELinux **não está compilado** (sem `CONFIG_SECURITY_SELINUX`), por isso `Disabled` apesar de `enforcing=1` no cmdline.
- `DM_VERITY=y` está compilado; não se sabe se é usado.
- Device tree: `kernel/devicetree.txt` veio vazio (2 bytes). O `/proc/device-tree` não foi exposto, ou o kernel usa
  `sys_config.fex` (BSP 3.10). **Pend:** coletar `sys_config`/script.bin na próxima conexão.
- `dmesg` cobre só ~16 min (127 536–128 495 s), tomados por avisos `XRADIO_WRN`/`TXRX_WRN` (883 linhas).

## Requisitos para uma ROM ou kernel diferente

| Área | Hoje (BSP 3.10) | Requisito para trocar | Risco |
|---|---|---|---|
| Boot | boot0/U-Boot Allwinner + `boot` em `mmcblk0p6` (cmdline) | manter o boot0/U-Boot originais; kernel novo deve aceitar a mesma cadeia ou bootar por SD | alto: sem imagem de recuperação de fábrica |
| GPU/HAL | Mali-400 (blob) + `hwcomposer.t3`/`gralloc.sun8iw11p1` | 7.1: preservar os blobs. ≥ 8: Mesa lima + drm_hwcomposer + gralloc mesa (caminho GloDroid) | médio-alto |
| Vídeo/codec | CedarX (`libVE`, `libvdecoder`) | ≥ 8 mainline: Cedrus V4L2 stateless + v4l2_codec2 | médio |
| Áudio | codec interno sun8iw11 + chips externos (tda7703/pt2313?) por I²C, HAL `audio.primary.t3` | drivers ASoC/I²C dos chips existentes + HAL nova | alto (cadeia via MCU/amp ⚪) |
| Touch | GT9xx (módulo BSP) | driver mainline goodix | baixo |
| USB | EHCI/OHCI 0–2 + UDC0 (`sunxi_usb` manager) | `musb`/`ehci` mainline + papel host na porta do dongle | baixo-médio |
| Wi-Fi/BT | XR829 (`xradio` fora da árvore) + BC03 serial | driver xradio comunitário (qualidade variável) | médio |
| Integrações NWD | ttyS3/ttyS4, `nwd_ad_key`, `car_reverse`, rádio | portar os drivers BSP ou reescrever com base em evidência; protocolos ⚪ | alto |
| Requisitos Android | atende 7.1 | Android 8+ exige Treble/HIDL (kernel 4.4+ na prática); 12+ exige kernel ≥ 4.19/5.4 e Vulkan não é obrigatório no 7–11 | — |

## GPU e versões de Android (correção)

A Mali-400 MP2 sozinha **não** impede Android mais recente. Ela suporta só GLES 2.0, e isso limita apps e a composição,
mas o caminho GloDroid/lima mostra Android 11–13 em Mali-400 com desempenho limitado.

O que torna versões recentes improváveis **nesta central** é o conjunto:
- kernel BSP 3.10 sem port;
- integrações NWD proprietárias (MCU, CAN, áudio e rádio);
- ausência de recuperação comprovada;
- 2 GB de RAM.

O ADR-001 continua valendo:
- **D:** Android original agora;
- **A:** ROM 7.1 própria, só depois de recuperação comprovada;
- **C:** AOSP 10/11 mainline em pesquisa;
- **B:** alternativa de estudo.

## Mainline (referência)

| | BSP Allwinner (lichee) | Mainline Linux |
|---|---|---|
| SoC R40/T3 | completo | `sun8i-r40.dtsi`; DTS de placa T3 `sun8i-t3-cqa3t-bv3` |
| GPU | blob | Mesa lima (GLES 2.0) |
| Vídeo | CedarX | Cedrus para R40 desde 2020 ([patch](https://lists.infradead.org/pipermail/linux-arm-kernel/2020-August/595944.html)) |
| Display | disp2 | sun4i-drm; painel da central ⚪ |

## Fila objetiva de verificação (pend, próxima conexão autorizada)
1. Ler a versão do Mali: `cat /sys/module/mali/version`, ou o equivalente em `/sys`.
2. Ver se existe `/dev/cedar_dev` e testar o decode H.264 (o HUR depende dele).
3. Coletar o `sys_config` (`/sys/class/script/dump` ou o equivalente BSP) para descrever o DT da placa.
4. Mapear `/sys/bus/usb/devices` à porta física, com e sem o dongle.
5. Ler `boot0`/`mmcblk0boot*` só como leitura de identificação. A decisão de backup fica no D2.
