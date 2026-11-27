# HARDWARE — central multimídia do 308 OS

Fonte principal: `docs/diagnostico_inicial.md` (coleta ADB de 2026-11-26). ✅ confirmado · 🟡 provável · ⚪ não verificado

| Item | Valor | Classe |
|---|---|---|
| Veículo | Peugeot 308 (T9) 2015, branco | ✅ |
| Modelo | QUAD-CORE T3 k2001-nwd · device `t3-k2001-nwd` · board `exdroid` | ✅ |
| SoC | Allwinner T3 (`sun8iw11p1`, mesmo die do R40/V40), 4× Cortex-A7, Mali-400 MP2 | ✅ (die 🟡 pela fonte comunitária) |
| ABI | armeabi-v7a / armeabi (somente 32 bits) | ✅ |
| RAM | 2 GB (`MemTotal 2097152 kB`) | ✅ |
| Armazenamento | ~32 GB; `/system` 1,9 GB; `/data` 25 GB; sem `/vendor` separado | ✅ |
| Tipo de flash | NAND (`nand*`) ou eMMC (`mmcblk*`) | ⚪ → `03_map_partitions` |
| Tela | 1024×600, 160 dpi (mdpi), toque | ✅ |
| Android | 7.1.1 / API 25 / NMF27D; patch 2017-03-05 | ✅ |
| Firmware | `K2001N_LTDZ_S212101.20230220.092923`, build `user` com test-keys, `ro.debuggable=1` | ✅ |
| ADB | Wi-Fi TCP 5555, shell root (uid 0), intermitente | ✅ |
| Wi-Fi | XRadio XR829; só 2,4 GHz é provável | ✅ chip / 🟡 banda |
| Bluetooth | módulo serial `com.bt.bc03` (BC03?) | 🟡 |
| MCU | presente (`sys.nwd.mcu.state=1`, `ro.recovery.mode=mcu`) | ✅ existência / ⚪ protocolo |
| CAN | caixa CAN externa (Raise/Hiworld/outra?) ligada ao MCU | ⚪ |
| Câmera de ré | `com.nwd.backcar` (entrada CVBS, provável) | 🟡 |
| Rádio | `com.nwd.radio(.service)`; sintonizador no MCU/placa | 🟡 |
| Kernel | 3.10 (BSP Allwinner) | 🟡 → `06_analyze_kernel` |

## Pendências físicas
Fotografar a placa e as etiquetas, identificar a caixa CAN e o chicote (Quadlock/ISO), verificar se há botão de reset/FEL acessível e se há slot de cartão SD com boot.
