# HARDWARE — central multimídia do 308 OS

**Fontes:**
- `docs/diagnostico_inicial.md` (2026-11-26);
- coleta somente leitura `diagnostics/session_20261127_121524_full/` (2026-11-27, ignorada pelo Git). Abaixo, `S/` indica esse caminho.

**Evidência:**
- **obs** = observado na coleta;
- **est** = encontrado estaticamente (arquivo, config ou manifest coletado);
- **inf** = inferido;
- **pend** = pendente de validação física.

## Identificação

| Item | Valor | Evidência |
|---|---|---|
| Veículo | Peugeot 308 (T9) 2015, branco | usuário |
| Modelo | QUAD-CORE T3 k2001-nwd · device `t3-k2001-nwd` · board `exdroid` | obs `S/hardware/getprop.txt` |
| SoC | Allwinner T3 (`sun8iw11p1`, família R40/V40), 4× Cortex-A7 | obs `S/hardware/cpuinfo.txt`; mesmo die do R40: inf (fonte comunitária) |
| ABI | armeabi-v7a/armeabi, VFPv3 + NEON, só 32 bits | obs; est `CONFIG_VFPv3=y`, `CONFIG_NEON=y` |
| RAM | 2 GB | obs `S/hardware/meminfo.txt` |
| Armazenamento | **eMMC** `mmcblk0` de ~29 GB, 18 partições + `mmcblk0boot0/boot1` (4 MB cada) | obs `S/partitions/proc_partitions.txt` |
| Tela | 1024×600, 160 dpi | obs `S/hardware/wm_size.txt`, `wm_dens.txt` |
| Android / firmware | 7.1.1 / API 25; `K2001N_LTDZ_S212101.20230220.092923`, build `user`, test-keys | obs |
| Kernel | 3.10.65 SMP PREEMPT, gcc 4.6.3 Linaro 2012.02, compilado em 2022-12-28 | obs `S/kernel/version.txt` |

## Matriz de componentes

**Ação** se refere à ROM própria (ADR-001 A).

| Componente | Evidência | Dependência proprietária | Ação | Status | Teste faltante |
|---|---|---|---|---|---|
| CPU/ABI | obs cpuinfo; est VFPv3/NEON | — | preservar | ✅ | — |
| GPU | est módulo `mali` carregado (`S/kernel/modules.txt`), `libGLES_mali.so` em `/system/lib/egl`; Mali-400 MP2: inf (família R40) | blob Mali (GLES 2.0) | preservar na 7.1 | ✅ presença / inf modelo | versão do driver (`/sys/module/mali/version`) |
| Display | est `CONFIG_DISP2_SUNXI=y`; `hwcomposer.t3.so`, `gralloc.sun8iw11p1.so` | HWC/gralloc BSP | preservar | ✅ est | painel (LVDS/RGB) e timings: pend |
| Vídeo HW | est `libVE.so`, `libvdecoder.so`, `cedarx.conf` (CedarX); nenhuma opção `CEDAR` aparece no `config.gz` | CedarX (blob) | preservar | ✅ est | nó `/dev/cedar_dev` e decode H.264 via MediaCodec (necessário ao HUR): pend |
| Touch | obs input `gt9xx_ts` (módulo carregado); est também `hyn_cst3xx_ts`, `semi_touch_driver`, GSLX680, CYTTSP5, CHSC5XXX compilados | — | preservar | ✅ obs (Goodix GT9xx) | — |
| Armazenamento | obs eMMC; est `CONFIG_MMC_SUNXI`, `EXT4_FS`, `DM_VERITY=y` | — | preservar | ✅ | boot0/boot1 e área antes de `p1` (boot0/U-Boot Allwinner): pend, ver BACKUP_PLAN |
| Boot | obs cmdline: `partitions=bootloader@mmcblk0p2:env@p5:boot@p6:…`, `console=ttyS0,115200`, `enforcing=1` (mas o SELinux não está compilado → `Disabled`) | boot0/U-Boot Allwinner | preservar | ✅ obs | ordem de boot SD/FEL: pend |
| UART | obs 8 UARTs `ttyS0–7` (`S/kernel/tty_drivers.txt`); `ttyS0` = console; **ttyS3 aberto por `com.nwd.kernel.setting`**, **ttyS4 por `com.nwd.can.setting`** (`S/nwd/fd_*.txt`) | protocolo MCU/CAN NWD | preservar | ✅ obs (portas) / inf (funções MCU e CAN) | protocolo: E1 + D4 |
| USB host | est `usb.host.xml`, `libusbhost.so`, EHCI0–2/OHCI0–2; obs enumeração do dongle no barramento 002 | — | preservar | ✅ | mapa porta física ↔ barramento: pend |
| USB periférico | est `CONFIG_USB_SUNXI_UDC0`, `G_ANDROID`, `USB_SUNXI_USB_MANAGER`; `init.sun8iw11p1.usb.rc` com VID `1f3a` | — | preservar | ✅ est | conector OTG exposto: **pend** (o cabo A–A falhou, não repetir) |
| Wi-Fi | obs `xr829_core`/`xr829_mac`/`xr829_wlan`; est `CONFIG_XRADIO=m` (SDIO); `p2p0` presente | firmware XR829 | preservar | ✅ chip | bandas: `iw` ausente na central → pend (o fabricante lista 2,4 GHz) |
| Bluetooth | est `com.bt.bc03` (módulo serial), `CONFIG_BT_HIDP=y` | stack NWD/BC03 | preservar | inf | UART do BT: pend |
| Áudio | est `SND_SUNXI_SOC_INTERNAL_SUN8IW11_AUDIOCODEC`, `audio.primary.t3.so`; obs módulos `tda7703`, `pt2313`, `tef6851`, `si4754`, `qn8035`, `rda5807m` | HAL de áudio NWD | preservar | ✅ módulos | quais chips existem na placa: pend (ver AUDIO_SYSTEM) |
| Rádio | obs módulos `tef6851`, `si4754`, `qn8035` (FM TX?), `rda5807m` | `com.nwd.radio.service` | preservar | inf (drivers genéricos de várias placas) | sintonizador real: pend |
| Câmera de ré | obs input `car_reverse.19`; est `CONFIG_VIDEO_SUNXI_CAR_REVERSE`, `TVD`, `CSI_VFE`; cmdline `csi_config=0x05`, `camera_signal_fmt=0x03` | `com.nwd.backcar` | preservar | ✅ est | sinal de ré ↔ evento: D4 |
| Teclas | obs `nwd_ad_key`, `sunxi-keyboard`, `sunxi_ir_recv`, `axp22-powerkey` | — | preservar | ✅ | volante: D4 |
| Energia | est `CONFIG_AW_AXP22=y`; obs `axp22-powerkey`; governor padrão `performance` | — | preservar | ✅ est | ACC/sono: pend |
| MCU/CAN | obs `sys.nwd.mcu.state=1`; portas acima | firmware MCU (nunca atualizar) | preservar | inf | — |

## Pendências físicas
- Fotografar a placa e as etiquetas.
- Identificar a caixa CAN e o chicote (Quadlock/ISO).
- Localizar o conector OTG (UDC0) e um eventual botão de FEL.
- Verificar se existe slot SD com boot.
- Mapear as portas USB físicas aos barramentos (`/dev/bus/usb/00N`).
