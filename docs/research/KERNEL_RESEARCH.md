# KERNEL_RESEARCH — kernel para T3 (sun8i-r40)

Classificação: ✅ confirmado · 🟡 provável · ⚪ não verificado

## Duas linhas de kernel

| | BSP Allwinner (lichee) | Mainline Linux |
|---|---|---|
| Versão | 3.10 🟡 (confirmar `uname -r`) | 6.x ✅ |
| SoC R40/T3 | completo | ✅ `sun8i-r40.dtsi`; DTS de placa T3 `sun8i-t3-cqa3t-bv3` |
| GPU Mali-400 MP2 | blob proprietário (fbdev/UMP) | ✅ Mesa **lima** (OpenGL ES 2.0) — 🟡 qualidade em Android |
| Vídeo HW | CedarX (blob) | ✅ **Cedrus** (V4L2 stateless) para R40 desde 2020 ([patch](https://lists.infradead.org/pipermail/linux-arm-kernel/2020-August/595944.html)) |
| Display | disp2 (blob/driver BSP) | sun4i-drm: 🟡 R40 TCON/HDMI com suporte; painel LVDS/RGB da central ⚪ |
| Áudio | BSP + amplificador da placa | codec interno R40 🟡; caminho do áudio via MCU/amp ⚪ |
| Wi-Fi XR829 | driver BSP | ⚪ fora da árvore (há drivers xradio comunitários, qualidade variável) |
| Bluetooth | módulo BC03/serial (`com.bt.bc03`) | ⚪ |
| MCU/CAN | UART + serviço NWD | qualquer UART funciona; protocolo ⚪ |
| Requisitos Android | atende 7.1 | Android 12+ exige kernel ≥ 4.19/5.4 para lançamento (GKI); mainline atende |

## Conclusões
- Android ≥ 8 com **kernel BSP 3.10** é inviável na prática (Treble/HAL exigem 4.4+; os blobs Mali/CedarX/HWC são para 7.1). 🟡
- Android recente exige **kernel mainline + Mesa lima + drm_hwcomposer + Cedrus** (caminho GloDroid). Viável para SoC; para placa, depende de:
  DT da tela, PMIC, áudio, XR829, BT e UART do MCU. Esforço alto. 🟡
- Testes de kernel mainline devem ser feitos **booting de cartão SD**, sem tocar na eMMC — se a ordem de boot permitir (⚪).

## Pendências (dependem da central)
`uname -a`, `/proc/config.gz`, `/proc/device-tree` ou `sys_config`, `lsmod`, `/dev/tty*` → `scripts/06_analyze_kernel.ps1`.
