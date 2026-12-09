# K2001N — matriz de hardware (base do port Android 10)

Escopo: Allwinner T3 (`sun8iw11p1`), firmware `K2001N_LTDZ_S212101.20230220.092923`. Trabalho 100% offline sobre
arquivos já coletados. Complementa `docs/hardware/HARDWARE.md` (que continua válido; as correções estão em §14).

**Legenda de classe:** **confirmado** = rastro direto (input device, dmesg, serviço em execução, processo/fd, SDIO ID, sysfs);
**provável** = configuração, script, string de driver ou analogia com o BSP, sem rastro de probe; **não verificado** = sem evidência.
"Live" no `lsmod` **não** prova que o chip existe: o init carrega vários módulos incondicionalmente.

**Abreviações de fonte** (todas fora do Git exceto este documento):
`S/` = `diagnostics/session_20261127_121524_full/` · `R/` = `firmware/extracted/S212101/boot/rd/` (ramdisk do `boot.img`) ·
`K@off` = offset de arquivo em `firmware/extracted/S212101/boot/kernel` (kernel 3.10.65 sem compressão; `recovery/kernel` é idêntico, SHA-256 `140cdeca71abe9745c8f8b6d011192c297cf94a1ebe6f2692f003adb3ebbbca5`) ·
`C/` = `firmware/extracted/S212101/carconfig/app/` (extraído de `backups/session_20261127_175531/carconfig.img`) ·
`cfg:N` = linha N de `S/kernel/config.gz` descompactado (`python -c "import gzip;print(gzip.open('S/kernel/config.gz').read().decode())"`) ·
`mainline:` = árvore local `/root/k2001n/linux-6.12.120` (WSL), tag `v6.12.120`, commit `fa3ff5a9ce6f5ada4510bda0d8b891018a0be4b7`.
Dado pessoal omitido de propósito: CID do eMMC (contém o número de série), `Serial` do dmesg e MAC de BT.

## 0. Lacuna crítica: a descrição da placa (sys_config / DT) não está no backup

O ADR-011 e o rascunho `rom/a10/kernel/sun8i-t3-k2001n.dts` presumem um `script.bin`/fex no backup. **Ele não existe nos insumos.** Verificado:

| Verificação | Resultado | Fonte |
|---|---|---|
| `bootloader.img` (16 MiB, FAT16, rótulo `Volumn`, SHA-256 `d4dbd9d0…56f1`) | só `bootlogo.bmp`, `font24.sft`, `font32.sft`, `magic.bin` (512 B), `bat/*.bmp` (12) e `Android/data/com.spotify.music` (vazio). **Sem** `script.bin`, `sys_config.*`, `*.fex`, `*.dtb`. `7z l` aponta fim prematuro: o FS declara 128 MiB e a partição tem 16 MiB; os 17 arquivos listados estão intactos | `7z l backups/session_20261127_175531/bootloader.img` |
| FDT em `boot.img`/`recovery.img` (1 ocorrência de `d00dfeed` em cada) | **falso positivo**: está em `K@436`, dentro do cabeçalho do zImage; `totalsize`=16 793 940 (maior que o próprio kernel), `off_dt_struct`=0, `off_dt_strings`=0, `version`=0. Não há DTB anexado; `second_size`=0; o `tail` de 1 173 504 B é só zeros | `boot/bootimg.json`, `boot/tail` |
| `dram_clk` (×3), `lcd_x`/`lcd_dclk` (×3) em `boot.img` | **nomes de chave** dentro de strings de driver (`"%d_lcd_x"`, `"%d_lcd_dclk_freq"` em `K@9305393`; `dram_clk`/`dram_type`/`dram_zq` em `K@9278078` com o aviso `get [allwinner, dram] device node error`). Nenhum valor | `K@9278078`, `K@9305393` |
| `env.img` (SHA-256 `e807d20c…0e93`, CRC32 + variáveis U-Boot) | só argumentos de boot (§1); sem timings | `python` sobre `backups/.../env.img` |
| `S/kernel/devicetree.txt` | 2 bytes: **a coleta falhou** (arquivo vazio) | `S/kernel/devicetree.txt` |

**Conclusão (confirmado):** o kernel BSP é baseado em **device tree** (nós `allwinner,dram`, `allwinner,sun50i-ctp-para`/`-list` em `R/sw-device.ko`; nomes de dispositivos de plataforma por endereço: `soc.0/1c21800.ir`, `soc.0/1c2ac00.twi/i2c-0/0-0034`, `car_reverse.19`, `wlan.26`). O DTB (e a árvore de pinagem/painel/DRAM) é entregue pelo **U-Boot a partir do `boot_package`/`toc1` na área bruta do eMMC antes da partição 1**, região que o backup **não copiou** (`manifest.json: regions_outside_by_name` → `mmcblk0p3` 1 KiB, `mmcblk0boot0` 4 MiB, `mmcblk0boot1` 4 MiB, todos "NÃO incluída; aguarda decisão do arquiteto"; `S/partitions/proc_partitions.txt:21-22`). A localização exata do DTB nessa região é **provável**, não verificada.

**Por isso não foi escrito `toolkit/fwlib/fex.py`** (decodificador de `script.bin`): o formato não está presente nos insumos, então esta sessão optou por não construir decodificador para formato ausente (escolha do agente, **a validar pelo arquiteto**). Se a leitura de `boot0/boot1`/área bruta revelar um `script.bin` binário, o decodificador (formato público do `bin2fex`) é trabalho de ~1 h; se revelar um DTB, `dtc -I dtb -O dts` basta.

**SHA-256 completos dos insumos** (`backups/session_20261127_175531/*.img`, conferidos de novo nesta sessão e iguais aos do ADR-011):

| Insumo | SHA-256 |
|---|---|
| `bootloader.img` | `d4dbd9d09b09c53fa2f9abf9de217f796d3271a3ab9fab710b7b46101db956f1` |
| `env.img` | `e807d20c0b01eb801eeae0274e887fe2a4f1b4b3d6766e5b45241fd7c3360e93` |
| `boot.img` | `38a566e6cce5d63f7e2f4da8d3bdc956314fb6ee2ddef34f88788fecdf14adbe` |
| `recovery.img` | `a1488f447ac3ae67ecc69afdccd9aa12c6b52ea1b806f3128676ede0c377256d` |
| `carconfig.img` | `b6dedd5f8bcf4a98e37756d86e50268f5a5ad4bc063312930444b64866a63011` |
| `nwdprivate.img` | `92146d78d567aff3374e2c589faf8475ae96094fca77c9ea248d0592c5709527` |
| `S/kernel/config.gz` | `e218ae182df5d7db2997f26f9b3bac6ebff82c8f6266d99b4cb2970cd7330a8c` |
| `boot/kernel` extraído (= `recovery/kernel`) | `140cdeca71abe9745c8f8b6d011192c297cf94a1ebe6f2692f003adb3ebbbca5` |

**Coleta mínima somente-leitura para a próxima conexão (ADR-011 já prevê a leitura de `boot0/boot1`) — [reconciliado 2026-12-09] a leitura de `boot0/boot1` e dos 64 MiB iniciais do `mmcblk0` **já foi feita em 2026-11-30** (§0.1; `backups/boot_regions_20261130_175057/`, conferida com o manifesto em 2026-12-09); o que resta nesta lista é o restante dos itens (sysfs/proc) e `mmcblk0p3`; o `dd if=` de `boot0/boot1`/32 MiB abaixo não precisa ser repetido:**
`cat /sys/firmware/devicetree/base` (ou `/proc/device-tree`) com `find` + `hexdump`/`cat` por nó; `cat /sensors_cache/device.info` (escrito por `sw-device.ko`: chip e endereço do toque detectado); `ls /sys/bus/i2c/devices/*/name`; `cat /sys/class/graphics/fb0/modes`; `/sys/class/disp` (timings); `/proc/asound/cards`, `/proc/asound/pcm`; `/proc/bus/input/devices`; `/sys/devices/platform/sw-board-ctrl/hw_ver`; `cat /proc/iomem`, `/proc/interrupts`; `dd if=/dev/block/mmcblk0boot0` e `boot1` e os primeiros 32 MiB de `/dev/block/mmcblk0` **apenas leitura** (`if=`, nunca `of=` em dispositivo).

## 0.1 Lacuna fechada em 2026-11-30: DTB lido do eMMC

Leitura só-leitura com `scripts/11_read_boot_regions.ps1 -Authorize` (central ao vivo, 10.170.112.34). Saída em `backups/boot_regions_20261130_175057/` (fora do Git); DTS gerados com `dtc -I dtb -O dts` em `dtb/`.

| Achado | Valor | Classe |
|---|---|---|
| `mmcblk0boot0` / `boot1` | 4 MiB cada, **só zeros** (SHA-256 `bb9f8df6…3af8`, iguais; sha1 na origem = local) | confirmado |
| Boot0 (eGON.BT0) | `mmcblk0` offsets 8 196 e 131 076 (8 KiB e 128 KiB) | confirmado |
| `boot_package` (sunxi-package) | 2 cópias: 12 582 912 (12 MiB) e 16 793 600 (~16 MiB); dupla leitura dos 64 MiB idêntica (SHA-256 `ffbebbb8…7d54`) | confirmado |
| DTB completo (v17) | `fdt_13593600.dtb` (179 194 B, no 1º pacote) e `fdt_17804288.dtb` (180 673 B, no 2º; difere só por nós `nand0@0/1` extras e phandles). Qual o U-Boot usa: provavelmente o 1º | confirmado (existência) / provável (qual é o ativo) |
| `fdt_13003816` / `fdt_17214504` (20 707 B, `version` inválida) | não é DTB de kernel (provável estrutura auxiliar do pacote) | provável |
| `/sys/firmware/fdt`, `/sensors_cache/device.info` | não existem nesta central | confirmado |
| `model` / `compatible` | `sun8iw11p1` / `arm,sun8iw11p1` | confirmado |
| **Painel (`lcd0@01c0c000`)** | `lcd_if=3` (**LVDS**), single link (`lcd_lvds_if=0`), `lcd_lvds_mode=0` (NS), `lcd_lvds_colordepth=0` (8 bit/24 bpp, convenção sunxi), `lcd_frm=0`; **1024×600**, 150×94 mm; `dclk=52 MHz`; `ht=1344 hbp=20 hspw=10`; `vt=635 vbp=20 vspw=10` → **≈60,9 Hz**; sync/clk phase 0; `lcd_info="L_000_0000_2_000_01_N000_1_20210720"` | confirmado (valores do DT) |
| Backlight | PWM canal 0, 50 kHz, polaridade 1, `lcd_backlight=197`, máx. 255; `lcd_bl_en` = banco 7 pino 27 (PH27, provável) | confirmado (PWM) / provável (pino) |
| Pinos do painel (codificação `<pio banco pino mux pull drive data>`) | `lcd_rst_pin` PA8, `lcd_1v8_pwr_pin` PI17, `arm5v_ctrl` PE7, `lcd_fwit_pin` PC23; `lcd_power="vcc-lcd"` | provável (decodificação dos bancos) → convenção de banco **confirmada** contra o `gpio_debug` vivo (§0.2); `lcd_1v8_pwr_pin`=PI17 confirmado (gpio-273 out hi) |
| Painel alternativo `1_lcd_*` | 1024×768 LVDS, 57 MHz, `vt=806`, 6 bit + FRM (outra variante de placa) | confirmado (existe no DT); não usado aqui |
| DRAM | `dram_clk=648` MHz, `dram_type=7` (LPDDR3 na convenção Allwinner, provável), `dram_zq=0x3b3bfb`, `dram_odt_en=0x31`, `dram_para1=0x10e410e4`, `dram_para2=0x1000`, `dram_tpr13=0x040989d0` | confirmado (valores) / provável (tipo) |
| PMU | `pmu_id=2`, reguladores `axp221s_*` (AXP221s); `wlan_power_ext` em `axp221s_dldo3` | confirmado (DT) |
| Wi-Fi/BT | `allwinner,sunxi-wlan` em `wlan_busnum=3` (SDIO 3), `wlan_power="vcc-wifi"`; nó `allwinner,sunxi-bt` presente | confirmado (DT) |

**Coleta ao vivo só-leitura (2026-11-30 18:5x; `diagnostics/session_20261130_174049/hw_a10_readonly*.txt`):**

| Item | Valor | Classe |
|---|---|---|
| DT exposto pelo kernel | **não**: sem `/proc/device-tree` e sem `/sys/firmware/devicetree` (BSP 3.10) → qual dos 2 DTBs é o ativo continua provável (o 1º) | confirmado (ausência) |
| Tela em uso | `fb0` modo `U:1024x600p-60`, virtual 1024×1200 (duplo buffer); `disp`: saída LCD, **61,7 fps** medidos (DT calcula 60,9), backlight 193 | confirmado |
| Toque | **Goodix `gt9xx_ts` em I2C-2 0x5d, driver ligado** (variante exata do chip ainda não lida) | confirmado |
| PMU | `axp221s` em I2C-0 0x34, driver `axp22` ligado | confirmado |
| Rádio FM | **QN8035** em I2C-1 0x10 (driver ligado). `rda5807m`, `si4754`, `tef6851` registrados **sem driver ligado** (chips ausentes) | confirmado |
| Áudio | **PT2313** (processador de áudio) em I2C-1 0x44, ligado. `tda7703` (0x61) e `ak7604` (0x1c) **sem driver** (ausentes). Placas ALSA: `audiocodec` (codec interno sun8iw11) e `snddaudio0` (TDM0/I2S) | confirmado |
| Câmera/vídeo | `pr2000` em I2C-3 0x5c (ligado); `bt656_sensor1` em I2C-1 0x3c (ligado) | confirmado |
| Wi-Fi SDIO | `mmc2` (`1c12000.sdmmc`), SDIO ID **0x0a9e:0x2282** | confirmado (ID) |
| MMC | `mmc0`=`1c11000` (eMMC), `mmc1`=`1c0f000`, `mmc2`=`1c12000` (SDIO) | confirmado |
| USB do celular | Android Auto em modo acessório (`18d1:2d00`) na **EHCI2 `1c1c000`** (usb2) | confirmado |
| Revisão de placa | `sw-board-ctrl/hw_ver` = `0x40` | confirmado |
| Temperatura do SoC | 74 °C com o carro rodando | confirmado (amostra) |
| debugfs | montado: `gpio` (45 linhas) e `pinctrl/pinmux-pins` (185) salvos para cruzar offline com o DTB; `clk_summary` inexistente | confirmado |

Consequência para a trilha Android 10 (ADR-011): os timings para o painel `panel-lvds`/`simple-panel` do mainline e os parâmetros de DRAM do U-Boot passam a ser **confirmados pelo DT da própria central**. Próximo passo: levar esses valores para `rom/a10/kernel/sun8i-t3-k2001n.dts`. **Feito em 2026-11-30 (ver §0.2): DTS reescrito e compilado (só `dtc`, nunca bootado).**

## 0.2 GPIOs decodificados (2026-11-30)

Fonte: `DTB:N` = linha N de `backups/boot_regions_20261130_175057/dtb/fdt_13593600.dts` (fora do Git); `LIVE:N` = linha N de `diagnostics/session_20261130_174049/hw_a10_readonly.txt`. Codificação do BSP `<&pio banco pino mux pull drive data>`, banco 0=PA … 8=PI, **convenção confirmada**: nº do GPIO ao vivo = banco×32 + pino (ex.: `wlan_regon` gpio-4 = PA4; `wlan_hostwake` gpio-242 = PH18; `otg_id` gpio-274 = PI18). Confirmado = igual no `pinmux-pins`/`gpio_debug` vivo; provável = só no DTB.

| Função | DTB | Pino (mux) | Evidência ao vivo | Classe |
|---|---|---|---|---|
| `wlan_regon` (enable do XR829) | 7355 | PA4, saída | gpio-4 `wlan_regon` out hi (LIVE:293) | confirmado |
| `wlan_hostwake` | 7356 | PH18, mux 6 (EINT18) | gpio-242 `wlan_hostwake` in (LIVE:325) | confirmado |
| `bt_ldo_en` / `ap_wakeup_bt` | 7366 / 7367 | PA16 / PH10, saída | gpio-16 `bt-nPOEN`, gpio-234 `ap_wakeup_bt` out hi | confirmado |
| `bt_hostwake` (btlpm, `disabled` no DTB) | 7375 | PH2, mux 6 | — | provável |
| Wi-Fi SDIO (BSP `sdc3`, `1c12000`) | 2071 | PI4–PI9, mux 2 | pins 260–265 `1c12000.sdmmc sdc3` | confirmado |
| eMMC (BSP `sdc2`, `1c11000`) | 2059 | PC5–PC15, PC24, mux 3 | pins 69–79, 88 `1c11000.sdmmc sdc2` | confirmado (fecha §1 "controlador do eMMC") |
| Slot SD (BSP `sdc0`, `1c0f000`), `cd` | 2035, 2926 | PF0–PF5 mux 2; cd PI19 | pins 160–165; gpio-275 `1c0f000.sdmmc cd` in hi | confirmado (polaridade: provável) |
| UART0 console | 1579 | PB22/PB23, mux 2 | pins 54/55 `1c28000.uart` | confirmado (fecha §1 "Console") |
| UART1 (ttyS1, BT) | 1603 | PA10–PA13, mux 4 (TX/RX/RTS/CTS) | pins 10–13 `uart1` | confirmado (pinos); fluxo RTS/CTS provável |
| UART2 (ttyS2, GNSS) | 1627 | PA0–PA3, mux 4 | pins 0–3 `uart2` | confirmado |
| UART3 (ttyS3, MCU) | 1651 | PH0/PH1, mux 4 | pins 224/225 `uart3` | confirmado (pinos) / provável (função MCU) |
| UART4 (ttyS4, caixa CAN) | 1675 | PH4/PH5, mux 4 | pins 228/229 `uart4`; gpio-228/229 | confirmado (pinos) / provável (função) |
| UART5 / UART7 | 1699 / 1747 | PI10/PI11 mux 3; PA14/PA15 mux 3 | pinos reservados (`uart5`, `uart7`) | confirmado (pinos) / não verificado (uso) |
| I2C0 (PMIC, 400 kHz) | 1519 | PB0/PB1, mux 2 | pins 32/33 | confirmado |
| I2C1 (FM/áudio, 200 kHz) | 1531 | PB18/PB19, mux 2 | pins 50/51 | confirmado |
| I2C2 (toque, 200 kHz) | 1543 | PB20/PB21, mux 2 | pins 52/53 | confirmado |
| I2C3 (PR2000, 50 kHz) | 1555 | PI0/PI1, mux 3 | pins 256/257 | confirmado |
| Toque Goodix `ctp_int_port` | 6915 | PH21, mux 6 (EINT21) | PH21 **não** aparece reservado; irq 181 `NWD_TS` existe | provável |
| Toque `ctp_wakeup` (reset) | 6916 | PA6, saída, nível 1 | gpio-6 reservado, out hi | confirmado (reserva) / provável (função) |
| Toque alimentação `vcc-ctp` | 6913–6914 | `axp221s_ldoio0` 3,3 V | regulator ldoio0 3,3 V enabled (LIVE:535) | confirmado |
| `lcd_bl_en` | 3092 | PH27, saída | gpio-251 reservado mas `in hi` (direção diverge) | provável |
| `lcd_rst_pin` | 3090 | PA8, saída, nível 1 | gpio-8 reservado, `in hi` (direção diverge) | provável |
| `lcd_1v8_pwr_pin` | 3091 | PI17, saída, nível 1 | gpio-273 `lcd_1v8_pwr_gpio` out hi | confirmado |
| `arm5v_ctrl` | 3089, 7091 | PE7, saída | gpio-135 `arm5v_ctrl` out hi | confirmado (pino); carga alimentada: não verificado |
| `lcd_fwit_pin` | 3088 | PC23, mux 0 | PC23 não reservado | provável |
| Painel `lcd_power` | 3093 | `axp221s_dc1sw` 3,3 V | regulator dc1sw 3,3 V enabled (LIVE:537) | confirmado |
| LVDS0 | 1903 | PD0–PD9, mux 3 | pins 96–105 `lcd0 function lvds0` | confirmado |
| PWM do backlight | 1927, 3065 | PWM0 = PB2, mux 3 (`lcd_pwm_ch=0`) | pin 34 `pwm0` e pin 35 `pwm1` (PB3) ambos muxados | confirmado (pino/mux) / **canal do backlight disputado** (ver abaixo) |
| USB id do OTG | 2653 | PI18 | gpio-274 `otg_id` in lo | confirmado |
| USB VBUS dos hosts (`usb_drv_vbus_gpio`) | 2690, 2717 | PI15, **mux 0 (entrada)**, `usb_regulator_io="nocare"` | PI15 não reservado | **não verificado** (dados contraditórios) |
| `pr2000_rst` | 6872 | PI12, saída | gpio-268 `pr2000_rst` out hi | confirmado |
| GNSS `gps_power` / `gps_rst` | 7383 / 6998 | PA17 / PA9 | gpio-17 / gpio-9 out hi | confirmado |
| 4G `powerkey_4g` / `reset_4g` | 7095 / 7096 | PH22 / PH24 | gpio-246 / gpio-248 | confirmado |
| Ré / estacionamento / iluminação | 6963 / 7047 / 7046 | PH20 / PH19 / PH3, mux 6 | irq 180 `car-reverse`, 179 `parking_det`, 163 `ill_det` | provável (pino exato do EINT) |

**Mapa de rótulos BSP → mainline (v6.12.120):** BSP `sdc0/sdc2/sdc3` = `&mmc0/&mmc2/&mmc3` (por endereço). O **índice em tempo de execução** do BSP é outro: `mmc0`=eMMC (`1c11000`), `mmc1`=SD (`1c0f000`), `mmc2`=SDIO (`1c12000`) (LIVE:548-550); por isso o Wi-Fi "mmc2" da §0.1 é **`&mmc3`** no DTS e o eMMC "mmc0" é **`&mmc2`**. O DTS usa `aliases` para manter a ordem do BSP. `twiN` = `&i2cN`; `uartN` = `&uartN` (`serialN`).

**Divergências encontradas (não apagam o histórico acima):**
1. Backlight: `lcd0` diz canal 0 (PB2), mas a cmdline traz `pwm1_duty=212` (= `pwm1_para`, DTB:6926-6932), o sysfs do `disp` expõe `pwm1_*` (LIVE:255-277) e o mapa de fábrica da §2 aponta PWM1/PB3. Canal real: não verificado (leitura ao vivo de `/sys/class/disp` + `pwm` com a tela mexendo no brilho).
2. §2 "LCD_EN/LCD_RST = PH25/PH26" vem do teste de fábrica (pinos do conector); o DT e o pinmux vivo dão `lcd_rst_pin`=PA8 e `lcd_bl_en`=PH27. Vale o DT.
3. O DTB declara 1 GiB de RAM (DTB:7238); o iomem vivo mostra 2 GiB (`40000000-bfffffff`): o U-Boot corrige.
4. Reguladores: o DTB lista `vcc-pf` em `dldo4`, mas `dldo4` está desligado ao vivo com o banco PF em uso (cartão SD); `vcc-i2s-18` está em `ldoio1`, que ao vivo está em 3,3 V. Ambos ficam sem configurar no DTS.

**Resolvido por DT + coleta (ver também §15):** pinos de UART1–4 e I2C0–3; controlador do eMMC; origem do enable/host-wake do XR829 (PA4/PH18); timings do painel (§0.1); alimentação do toque (`ldoio0`). **Segue em aberto:** canal PWM do backlight, polaridades de `lcd_rst`/`lcd_bl_en`, 5 V dos hosts USB (PI15), variante do Goodix, função de `arm5v_ctrl`, e tudo que depende de driver ausente (TCON-LCD, PWM do R40, USB0/OTG, XR829).

## 1. SoC, CPU, memória, armazenamento e cadeia de boot

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| SoC | Allwinner **T3**, plataforma `sun8iw11p1`; no mainline o T3 usa a cadeia `qihua,t3-cqa3t-bv3` → `allwinner,sun8i-t3` → `allwinner,sun8i-r40` | `S/hardware/getprop.txt:220` (`ro.hardware`), `cfg` `CONFIG_ARCH_SUN8IW11P1`; `mainline:Documentation/devicetree/bindings/arm/sunxi.yaml:833-836` | confirmado (SoC) / confirmado (compat mainline) (DT do BSP: `model` `sun8iw11p1`; ver §0.1) |
| CPU | 4× Cortex-A7 (`CPU part 0xc07`, rev 5), ARMv7, Features `vfpv4 neon idiva idivt` (corrige o "VFPv3" de HARDWARE.md); `NR_CPUS=4` | `S/hardware/cpuinfo.txt:4,8`; `cfg:415` | confirmado |
| ABI | `armeabi-v7a`, só 32 bits (`abilist64` vazio); `HIGHMEM`, `VMSPLIT_3G` | `getprop.txt:240`; `cfg:432,411` | confirmado |
| Governor | `performance` como padrão do kernel | `cfg:493` | confirmado |
| RAM | 2 GiB (`MemTotal` 2 097 152 kB) | `S/hardware/meminfo.txt:1`; `getprop.txt:258` (`ro.ramsize=2048M`) | confirmado |
| DRAM tipo/clock/ZQ | **648 MHz, tipo 7, ZQ 0x3b3bfb (ver §0.1, DT lido em 2026-11-30)**; o kernel lê `dram_clk`, `dram_type`, `dram_zq` do nó `allwinner,dram` e há devfreq de DRAM; `androidboot.dram_750m=0` na cmdline | `K@9278078`; `cfg:3029`; `S/kernel/cmdline.txt`; `backups/boot_regions_20261130_175057/dtb/` | confirmado (valores) |
| eMMC | `mmcblk0` 30 539 776 KiB (~29 GiB) + `mmcblk0boot0/1` 4096 KiB cada; 16 partições nomeadas (mapa em `partitions=` da cmdline) | `S/partitions/proc_partitions.txt:3,21,22`; `S/kernel/cmdline.txt` | confirmado |
| Controlador do eMMC | SDC2 (`1c11000`), **por eliminação**: SDC0 `1c0f000` e SDC1 `1c10000` são cartões removíveis (fstab) e SDC3 `1c12000` é o SDIO do Wi-Fi (dmesg) | `R/fstab.sun8iw11p1:7,19`; `S/kernel/dmesg.txt:1893,1903` | provável → **confirmado** (DT `sdc2` + pinmux vivo, resolvido em §0.2) |
| Cadeia de boot | boot0 → U-Boot Allwinner; `bootcmd=run setargs_nand boot_normal`; `boot_normal=sunxi_flash read 40007800 boot;boota 40007800`; `bootdelay=0`; `boot_recovery=sunxi_flash read 40007800 recovery;boota 40007800`. Teclas ADC: recovery para valor `0x10–0x13`, fastboot `0x02–0x08` (semântica pelo nome das variáveis) | `backups/session_20261127_175531/env.img` (var. `bootcmd`, `boot_normal`, `recovery_key_value_*`, `fastboot_key_value_*`) | confirmado (variáveis) / provável (semântica das teclas) |
| Endereços do `boot.img` | kernel `0x40008000`, ramdisk `0x41000000`, page 2048, cabeçalho v0, Android 7.1.1, patch 2017-03 | `firmware/extracted/S212101/boot/bootimg.json` | confirmado |
| Cmdline completa | `console=ttyS0,115200 earlyprintk=sunxi-uart,0x01c28000 root=/dev/mmcblk0p7 … cma=300M vmalloc=384MB panel_id=0 androidboot.lcd_type=0 androidboot.hardware=sun8iw11p1 csi_config=0x05 camera_signal_fmt=0x03 pwm1_duty=212,50,50,50,50,0 csi1_mclk_flag=open uart0_rx_open=1 en_360view=0x00 dvd_config=0x00 usb_type=0x00 avdd_val_config=315 boot_type=2` (CID e serial omitidos). Nota: `root=/dev/mmcblk0p7` na cmdline é o `nwdprivate` pelo mapa, mas o rootfs real é o ramdisk do `boot.img`; semântica de `root=` aqui: não verificada | `S/kernel/cmdline.txt` | confirmado (texto) |
| SELinux | **desabilitado no kernel** (`# CONFIG_SECURITY is not set`) apesar de `enforcing=1`/`androidboot.selinux=disabled`; `S/kernel/selinux.txt` = `Disabled` | `cfg:3368`; `S/kernel/selinux.txt` | confirmado |
| Console | UART0 a 115200 (pinos PB22/PB23 no mainline; no BSP: não verificado) | `S/kernel/cmdline.txt`; `mainline:sun8i-r40.dtsi:696` (`uart0_pb_pins`) | confirmado (porta) / provável (pinos) → pinos **confirmados** em §0.2 (resolvido) |

## 2. Display (LCD, backlight, saída de TV)

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| Resolução/densidade | 1024×600, 160 dpi, `ro.sf.lcd_density=160` | `S/hardware/wm_size.txt`; `getprop.txt:266` | confirmado |
| Subsistema | BSP `disp2` (`CONFIG_DISP2_SUNXI`, `HDMI_DISP2`, `TV_DISP2`), G2D, DI; **sem `CONFIG_DRM`** | `cfg:2330-2332,1666,1658`; `cfg:2299` (`# CONFIG_DRM is not set`) | confirmado |
| Interface do painel | **LVDS provável** (o kernel tem `lcd_lvds_colordepth`, `lcd_lvds_io_polarity`, clocks `lvds0/lvds1`); RGB/CPU também suportados pelo driver (`lcd_hv_*`, `lcd_cpu_*`) — qual é usada aqui: não verificado | `K@9305998` | provável → **LVDS confirmado** (`lcd_if=3`, pinmux vivo PD0-PD9 `lvds0`; §0.1/§0.2) |
| Painel específico | **não identificado**. O kernel embute uma tabela de drivers de painel selecionada por `nwd_lcd_type` (`androidboot.lcd_type=0`, `panel_id=0`): `yt101ibnk12001`, `and101ta40`, `m101005bc40a1`, `m080011bc40a1`, `yt090ibnk12009`, `wd101hbm30ae_s1_20`, `wd101hhm30ar_a0`, `yt097ibexl001_c/002_a`, `yt101ibnk12007`, `wd090hbm30tf_a0`, `sat101bo30i30r13`, `tcd0686tm1206_1`, `wd101hbm30ar_a3`, … (todos 9–10″, também há `mipicommon`/`xhs_mipi_panel`, irrelevantes: o R40 não tem DSI) | `K@9310702`; `getprop.txt:230` (`ro.nwd.set.lcdtype.eanble=true`) | confirmado (tabela) / **não verificado** (qual) |
| Timings (clock de pixel, porches, sync) | desconhecidos (vivem no DT/`sys_config`) | §0 | não verificado → **resolvido em §0.1/§0.2** (52 MHz, 1344×635; no DTS) |
| LCD_EN / LCD_RST | PH25 / PH26 (mapa de teste de fábrica, pinos 3 e 5 do conector) | `C/gpio_test.ini:2` | provável (**contradito pelo DT: `lcd_rst`=PA8, `lcd_bl_en`=PH27; ver §0.2**) |
| Backlight | PWM, provavelmente **PWM1** em PB3 (`VCOM_PWM1`); `pwm1_duty=212,50,50,50,50,0` na cmdline; HAL `lights.t3.so`; `CONFIG_PWM_SUNXI_NEW` | `C/gpio_test.ini:15`; `cmdline`; `cfg:3036`; `system/lib/hw/lights.t3.so` | provável (canal PWM0 vs PWM1 em disputa: ver "Divergências" em §0.2) |
| Atraso de init do LCD | `key_delay_init_lcd=900` ms, `ips_delay_time=2300` ms (config de fábrica NWD) | `C/FactoryConfig.ini` (chaves `key_delay_init_lcd`, `ips_delay_time`) | confirmado (valor do arquivo) |
| Saída CVBS/TV | habilitada (`cvbs_out_enble=1`), padrão PAL; serviço `tve_control` | `C/FactoryConfig.ini`; `getprop.txt:135`; `R/init.sun8iw11p1.rc` (`tvout_*`) | confirmado (config) |
| HDMI | driver compilado; uso na central: não verificado | `cfg:2331` | não verificado |
| GPU | Mali-400 (`mali.ko`, `ro.opengles.version=131072` = GLES 2.0, `libGLES_mali.so`); número de pipes (MP2) não verificado | `S/kernel/modules.txt:15`; `getprop.txt` | confirmado (família) |

## 3. Toque e I2C

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| Controlador ativo | **Goodix GT9xx** (input `gt9xx_ts`, `Phys=input/goodix-ts`, 1 único dispositivo de toque, `PROP=2`) | `S/kernel/input_devs.txt:84-95` | confirmado |
| Variante exata (GT911/927/9271…) | desconhecida | — | não verificado |
| Seleção de driver | `persist.nwd.touch_chip_type=0` ⇒ `touch_driver_insmod.sh` carrega `gt9xx_ts`, `hyn_cst3xx_ts` e `semi_touch_driver` juntos; só o Goodix criou input | `getprop.txt:103,313`; `R/init.rc:613,674`; `system/bin/touch_driver_insmod.sh` | confirmado |
| Barramento/endereço | **TWI2 (`1c2b400`, `i2c-2`), endereço `0x5d`** (caminho de sysfs usado pelo script de ESD) | `system/bin/touch_driver_insmod.sh` (`/sys/devices/soc.0/1c2b400.twi/i2c-2/2-005d/cts`) | provável (caminho vem do script, não de sysfs observado) → **confirmado** ao vivo: `2-005d gt9xx_ts` ligado (§0.1) |
| Rotação do toque | `ro.sf.nwdrotation=0`; chave `%d_tp_rotation` no DT | `getprop.txt`; `K@9305393` | provável |
| Outros I2C | **TWI0 `1c2ac00`** = PMIC AXP22x em `0x34` (confirmado); **TWI3** em PI0/PI1 (`TWI3-SCK/SDA`, pinos 1–2): ocupante não identificado; TWI1/TWI4: sem evidência | `S/kernel/input_devs.txt:63` (`0-0034`); `C/gpio_test.ini:1` | confirmado (TWI0) / não verificado (resto) → **resolvido em §0.1/§0.2**: TWI1 = QN8035 0x10, PT2313 0x44, bt656_sensor1 0x3c; TWI3 = PR2000 0x5c; TWI4 sem dispositivo |

## 4. UARTs (`ttyS0–ttyS7`, 8 portas SUNXI)

`S/kernel/tty_drivers.txt:8` (`uart /dev/ttyS 250 0-7`); `R/ueventd.sun8iw11p1.rc` dá `0777 system` a `ttyS1–S7`.

| Porta | Uso | Fonte | Classe |
|---|---|---|---|
| ttyS0 | console do kernel 115200 8N1 (PB22/PB23 no mainline) | `S/kernel/cmdline.txt`; `mainline:sun8i-r40.dtsi:696` | confirmado |
| ttyS1 | **Bluetooth do XR829** (`gocsdk_xr829 /dev/ttyS1 1500000`, serviço `running`) | `R/init.sun8iw11p1.rc:221`; `getprop.txt:49` | confirmado (uso) / provável (HCI do combo XR829) |
| ttyS2 | **GNSS ZKW AT6558R** (`ComDeviceName=/dev/ttyS2` em `zsgps.conf`; `chmod 0777 /dev/ttyS2` no init) | `system/etc/zsgps.conf:2`; `R/init.sun8iw11p1.rc:79`; `getprop.txt:126` | confirmado |
| ttyS3 | **MCU NWD**: `com.nwd.kernel.setting` mantém `/dev/ttyS3` aberto (`ro.recovery.mode=mcu`, `sys.nwd.mcu.state=1`). Protocolo não documentado | `S/nwd/fd_com.nwd.kernel.setting_7268.txt:31`; `getprop.txt:259,316` | confirmado (porta aberta) / provável (função MCU) |
| ttyS4 | **caixa CAN Raise**: `com.nwd.can.setting` mantém `/dev/ttyS4` aberto; no teste de fábrica UART4 = PH4/PH5 | `S/nwd/fd_com.nwd.can.setting_7771.txt:38`; `C/gpio_test.ini:6` | confirmado (porta) / provável (função) |
| ttyS5 | sem evidência | — | não verificado |
| ttyS6 / ttyS7 | UART6 = PA12/PA13 e UART7 = PA14/PA15 no teste de fábrica; `uart_fun_mode=2` (modo de UART auxiliar, ex.: TPMS/OBD — significado do 2 não verificado); nenhum processo as abre na coleta | `C/gpio_test.ini:4,5`; `C/FactoryConfig.ini` (`uart_fun_mode`) | não verificado |
| CAN nativo | **não existe**: `# CONFIG_CAN is not set`; o R40 tem controlador CAN (nó `sun8i-r40-can` no mainline) mas a central só lê CAN pela caixa serial | `cfg:961`; `mainline:sun8i-r40.dtsi:980` | confirmado |

## 5. USB

| Controlador | Papel observado | Fonte | Classe |
|---|---|---|---|
| `1c13000.udc-controller` (UDC0/OTG) | dispositivo/OTG; volume `usbhost`; `otg_role` em `usbc0.2` | `R/fstab.sun8iw11p1:21`; `R/init.sun8iw11p1.rc` (`otg_role` em `usbc0.2`); `cfg:2712` | confirmado (existe) / não verificado (conector físico e VBUS) |
| `1c14000` EHCI0/OHCI0 | host, volume `udisk` (`/mnt/media_rw/udisk`) | `fstab:22-23`; `getprop.txt` (`ro.nwd.usb1.path`) | confirmado |
| `1c19000` EHCI1/OHCI1 | host, volume `udiskh` (`usb2.path`); `HOST1_PWREN` = PI15 | `fstab:24-25`; `C/gpio_test.ini:9` | confirmado (host) / provável (PI15) |
| `1c1c000` EHCI2/OHCI2 | host, volume `udisk3` (`usb3.path`) | `fstab:26-27` | confirmado |
| Gadget | `g_android`/ADB/MTP, VID `1f3a`; `ttyGS0-3` | `S/kernel/tty_drivers.txt:5`; `init.sun8iw11p1.usb.rc` | confirmado |
| Mapa porta física ↔ controlador | desconhecido | — | não verificado |

## 6. Wi-Fi e Bluetooth

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| **Wi-Fi: XRadio XR829** (SDIO) | `SDIO_ID=0A9E:2282`; `nwd set wifi module : xr829`; `wlan.hardware.info=xradio:xr829`; `XRADIO_HW_REV 1.0`; driver `XR_V02.16.77_HT40_01.31` (2022-12-28); firmware `XR_C09.08.52.75_DBG_02.135 2GHZ HT40`; **somente 2,4 GHz**; SDC3 (`1c12000`), 4 bits, 50 MHz, `wlan.26`; módulos `xr829_core/mac/wlan` | `S/kernel/dmesg.txt:1894,1895,1900,1903,1909-1923`; `getprop.txt:343`; `S/kernel/modules.txt:1,6,7` | **confirmado** |
| Wi-Fi: Realtek/Broadcom | **não presentes**: `8189es/fs`, `8723bs/bu`, `bcmdhd.ko`, `init.wireless.realtek.rc` e firmwares `rtl8*` são suporte multi-SKU do mesmo ROM; nenhum rastro de probe | `system/vendor/modules`; `system/etc/firmware/` | confirmado (ausência de rastro) |
| Reset/enable do Wi-Fi | `sunxi-wlan` (rfkill do BSP); GPIO não identificado | `dmesg.txt:1887-1888` | não verificado (GPIO) → **resolvido em §0.2**: enable `wlan_regon`=PA4, host-wake PH18, BT LDO PA16, `ap_wakeup_bt` PH10 |
| Firmware XR829 | `boot_xr829.bin`, `fw_xr829.bin`, `etf_xr829.bin`, `sdd_xr829.bin`, `fw_xr829_bt.bin`, `fw_xr829_bt_sco_hci_uart.bin` (também XR819) | `system/etc/firmware/` | confirmado (arquivos) |
| **Bluetooth** | do **combo XR829** por UART: serviço `gocsdk_xr829 /dev/ttyS1 1500000`, módulos XR829 carregados com `persist.sys.bluetooth_goc=1`, firmware `fw_xr829_bt_sco_hci_uart.bin`, `persist.bt.sco.uart=true`, `libbt-vendor_uart.so`; kernel **sem** `BT_HCIUART` ⇒ a pilha BT não é o HCI do kernel, é `gocsdk` em userspace. O app `com.bt.bc03` é só a UI/serviço (corrige a leitura "módulo BC03 dedicado" de HARDWARE.md) | `R/init.sun8iw11p1.rc:221,232-235`; `getprop.txt:49,95,107`; `cfg:973` | confirmado (serviço/UART) / provável (BT do próprio XR829, sem dmesg de boot) |
| SCO/áudio BT | via tinyalsa no próprio `gocsdk_xr829` (`DT_NEEDED libtinyalsa.so`) | `system/bin/gocsdk_xr829` | confirmado |

## 7. Áudio

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| Saída/entrada ativas | `audio.output.active=AUDIO_CODEC,AUDIO_I2S`; `audio.input.active=AUDIO_CODEC` | `getprop.txt:1,2` | confirmado |
| Codec interno Allwinner | `SND_SUNXI_SOC_INTERNAL_SUN8IW11_AUDIOCODEC` + máquina `SUN8IW11_AUDIO_CODEC`; HAL `audio.primary.t3.so` (tinyalsa) | `cfg:2403`; `system/lib/hw/audio.primary.t3.so` | confirmado (driver) / provável (rota analógica real) |
| I2S (DAUDIO0) | pinos PB5 MCLK, PB6 BCLK, PB7 LRCK, PB8 DO, PB12 DI; `cfg` `SND_SUNXI_SOC_DAUDIO0_MACHINE`; `persist.sys.i2s=0`, `i2s_config=` vazio na cmdline (chave de fábrica "I2S" = 0 por padrão) ⇒ **I2S externo desligado nesta unidade** (provável) | `C/gpio_test.ini:11-13`; `cfg:2408`; `getprop.txt:115` | provável |
| DSP AK7604 | driver compilado (`SND_SOC_AK7604`) e nós sysfs previstos (`ak7604-dsp`), mas `sys.nwd.hw.has.dsp=0` ⇒ **ausente** | `cfg:2415`; `R/init.sun8iw11p1.rc:148-154`; `getprop.txt:312` | confirmado (ausente por flag) |
| Processadores TDA7703 / PT2313 | módulos carregados incondicionalmente (`R/init.sun8iw11p1.rc:196,198`); sem rastro de probe | `modules.txt:8,10` | não verificado (presença) |
| Amplificador | desconhecido; o kernel tem driver `nwdpower` com `arm_mute` (pino de mute) e `beep` (bip de 30 ms observado no dmesg); GPIO não identificado | `dmesg.txt:184-185` | confirmado (driver e atividade) / não verificado (GPIO) |
| Microfone | duplo (`persist.sys.nwd.double.mic=1`), `MIC-SW` em PH13 (teste de fábrica), `key_mic_gain=4` | `getprop.txt:125`; `C/gpio_test.ini:3`; `C/FactoryConfig.ini` | provável |
| Alto-falante dual | `ro.spk_dul.used=false` | `getprop.txt:269` | confirmado |

## 8. Rádio FM/AM

**Chip real: não verificado.** O init carrega `si4754`, `tef6851`, `tda7703`, `rda5807m` e `pt2313` sem condição (`R/init.sun8iw11p1.rc:193-198`), todos aparecem "Live" (`modules.txt:8-12`) e nenhum deixou rastro de probe. O serviço `com.nwd.radio.service` não mantém nenhum `/dev/*` aberto (`S/nwd/fd_com.nwd.radio.service_24430.txt`), o que sugere comando por outra via (MCU/ttyS3 ou módulo). `FactoryConfig.ini`: `key_radio_type=0`, `rds_open=1`. Suporte upstream não cobre nenhum dos chips (§13). O candidato mais provável para a K2001N, a confirmar pelo DT/`/sys/bus/i2c/devices/*/name`, é um dos sintonizadores I2C acima; **não decidir pelo nome do módulo.**

## 9. Câmera de ré e vídeo de entrada

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| Decodificador AHD/CVBS | **PR2000** (decodificador AHD/CVBS): `persist.sys.nwd.hd_camera.ic=pr2000`, `persist.sys.nwd.hacamera.ctrl=pr2000`; serviço `hd_camera_d` disparado por essa propriedade; driver NWD **embutido** no kernel (`pr2000_i2c_txdata`, `pr2000_reg_store`, `pr2000_color_control_store`) | `getprop.txt:127,128`; `R/init.sun8iw11p1.rc:598-605`; `K@7739012` | **confirmado** |
| Alternativas aceitas pelo firmware | `tp9950`, `xs9950`, `pr1000`, `nvp6114`, `nvp6124`, `nvp-two` (`camera_standard.ini`, strings do kernel) | `C/camera_standard.ini:1-3`; `K@9335629` | confirmado (suportadas) / descartadas para esta unidade |
| Formatos | `AHD720P-25/30Hz, AHD1080P-25/30Hz, TVI720P-30Hz, CVBS NTSC/PAL`; `key_hd_backcar_standard=1` (AHD), `camera_signal_fmt=0x03`, `csi_config=0x05` | `C/camera_standard.ini:3`; `C/FactoryConfig.ini`; `cmdline` | confirmado (config) |
| Caminho no SoC | **CSI1** provável (`csi1_mclk_flag=open`; `force_csi1_mclk_*` no driver); TVD (CVBS analógico) também compilado (`CONFIG_VIDEO_SUNXI_TVD`); qual alimenta `car_reverse` nesta unidade: não verificado | `cmdline`; `K@7739039`; `cfg:2228` | provável |
| Evento de ré | input `car_reverse.19` (`Phys=input/backcar`, `KEY=3`) + `CONFIG_VIDEO_SUNXI_CAR_REVERSE`; GPIO de ré: não identificado | `S/kernel/input_devs.txt:12-21`; `cfg:2231` | confirmado (driver/evento) / não verificado (GPIO) |
| Sensores CMOS (`ar0330`, `gt2005`, `hi253`, `imx214`, `t8et5`) | módulos de outras SKUs; `hi253.ko` é carregado incondicionalmente em `init.device.rc` | `R/init.device.rc`; `vendor/modules` | confirmado (carga) / sem uso real (provável) |
| 360°/DVR | `en_360view=0x00` (desligado), `com.nwd.preview360` instalado | `cmdline`; APK | confirmado (desligado) |

## 10. Teclas, IR e botões

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| Volante / painel (ADC) | `nwd_ad_key` (módulo `nwd_ad_key`, "sunxi-gpadc driver", input `nwd_ad_key`, `KEY=80000000`); tabelas de teclas AD em `C/panel/*.txt` (ex.: `A20_64PIN_GB_New.txt`: POWER, HOME, BACK, VOL±, SEEK±, MUTE, EQ…, canais AD `0x0e`/`0x0f` para os encoders) — **não são o LCD** | `S/kernel/input_devs.txt:74-82`; `C/panel/A20_64PIN_GB_New.txt`; `C/FactoryConfig.ini` (`panel=…`) | confirmado |
| LRADC do SoC | `sunxi-keyboard` (input), usado por U-Boot para recovery/fastboot | `input_devs.txt:42-51`; `env.img` | confirmado |
| Receptor IR | `sunxi_ir_recv` em `1c21800.ir` (IR0) | `input_devs.txt:52-61` | confirmado |
| Botão de energia do PMIC | `axp22-powerkey` | `input_devs.txt:63-72` | confirmado |
| `ipod_detect`, `arm_mute_fun` | inputs virtuais NWD (MFi / mute do ARM) | `input_devs.txt:22-41` | confirmado |

## 11. GPIOs e sinais do carro

| Sinal | O que se sabe | Fonte | Classe |
|---|---|---|---|
| ACC / ignição | a central **não** lê ACC por GPIO identificado no ARM: o ciclo de energia passa pelo MCU (`ro.recovery.mode=mcu`, `sys.nwd.mcu.state=1`, `sys.nwd.power.on`); GPIO: nenhum | `getprop.txt:259,316` | provável (via MCU) / não verificado (GPIO) |
| Ré | input `car_reverse.19`; GPIO desconhecido; no dtsi do BSP o nó existe | `input_devs.txt:12` | confirmado (evento) / não verificado (GPIO) |
| ILL (iluminação) | **sem evidência** nos insumos (nenhum `illum`/`ill` em getprop, rc ou teste de fábrica) | — | não verificado |
| Mute do ARM / bip | `nwdpower` (`arm_mute_store`, `beep_work_*`), input `arm_mute_fun` | `dmesg.txt:184-185`; `input_devs.txt:32` | confirmado (driver) / não verificado (GPIO) |
| Mapa de teste de fábrica (pino do conector ↔ GPIO) | TWI3 PI0/PI1; LCD_EN/RST PH25/PH26; MIC-SW PH13; EINT29 PH11; UART6 PA12/13; UART7 PA14/15; UART4 PH4/5; EINT12/14/15/16/17/19/20 = PH12/14/15/16/17/19/20; HOST1_PWREN PI15; I2S PB5-8,PB12; INT1/INT2 PH9/PH10; PWM1 PB3; PWM2 PH6 | `C/gpio_test.ini:1-15` (e `gpio_test_T3L.ini`) | confirmado (conteúdo do arquivo) / provável (significado dos nomes) |

## 12. Energia, térmico e demais blocos

| Item | Valor | Fonte | Classe |
|---|---|---|---|
| PMIC | **AXP22x** em TWI0, endereço `0x34` (input `axp22-powerkey` em `0-0034`); `CONFIG_AW_AXP22`; variante (AXP221/221s/227): não verificado. `nwdpower` ajusta DCDC1 (`nwd_set_dcdc1_vol`) | `input_devs.txt:63`; `cfg:1853`; string `nwd_set_dcdc1_vol` no kernel (grep em `boot/kernel`) | confirmado (existe) / não verificado (variante) |
| Térmico | `sunxi-ths` (input0), `SUN8IW11P1_THERMAL`, gerência step-wise | `input_devs.txt:2`; `cfg:1994` | confirmado |
| RTC | `RTC_DRV_SUNXI`; wakealarm via MCU | `cfg`; `R/init.common.rc` | provável |
| Ethernet | `SUNXI_GMAC` compilado; sem uso observado | `cfg:1272` | não verificado |
| Versão de hardware da placa | `sys.nwd.gps-hw.version=0x40` (lido de `/sys/devices/platform/sw-board-ctrl/hw_ver`) ⇒ placa "hw 0x40" | `getprop.txt:311`; `system/bin/check_and_start_gps.sh` | confirmado (valor) |
| GNSS | **ZKW AT6558R** em ttyS2, `gps.zkwAT6558R.so`; (laço de CPU do serviço já observado em outro relatório) | `getprop.txt:126`; `system/etc/zsgps.conf` | confirmado |
| Modem 3G/4G | suporte a vários modems USB (`WM_3G` configurado; `rild` desabilitado) — sem modem ligado | `getprop.txt:131`; `R/init.sun8iw11p1.rc` | confirmado (configuração) |
| iPod/MFi | `ipod`, `mfi_det` (desabilitados) | `R/init.sun8iw11p1.rc` | confirmado |

## 13. Correlação com o suporte upstream do R40 (`mainline:` v6.12.120, árvore local)

Árvore pinada em `rom/a10/kernel/build_kernel.sh` (tag `v6.12.120`, commit `fa3ff5a9…`). Fonte: `arch/arm/boot/dts/allwinner/sun8i-r40.dtsi` (1328 linhas) e drivers citados. **Nada abaixo foi buscado na web**; o link oficial do dtsi está em `docs/308OS_FIRMWARE_ANDROID_RECENTE_CLAUDE_CODE.md` §Referências.

| Bloco da K2001N | Mainline v6.12.120 | Situação para a K2001N |
|---|---|---|
| CPU/GIC/timers/PMU | `cpu0-3`, `gic-400`, `armv7-timer`, `cortex-a7-pmu` no dtsi | pronto |
| Clock/reset (CCU), pinctrl, DMA, RTC, WDT | `sun8i-r40-ccu`, `-pinctrl`, `-dma`, `-rtc` | pronto |
| UARTs 0–7, I2C 0–4, SPI 0–3 | 8× `snps,dw-apb-uart`, 5× `sun6i-a31-i2c`, 4× `sun8i-r40-spi` | pronto (pinmux de UART1/6 e I2C: conferir) → **conferido** (§0.2): UART1-4 e I2C0-3 exigem grupos novos para UART1/2/3/4 (feitos no DTS); I2C usa os do dtsi |
| eMMC / SD / SDIO | `sun8i-r40-mmc` (SDC0/1/3) e **`sun8i-r40-emmc`** (SDC2 `1c11000`) | pronto; reguladores do PMIC por definir → **definidos no DTS** com as tensões lidas ao vivo (§0.2); eMMC = `&mmc2`, SD = `&mmc0`, SDIO = `&mmc3` |
| PMIC AXP22x | `axp20x.c` (AXP221/223), regulator `axp20x-regulator.c`; precedente: `sun8i-t3-cqa3t-bv3.dts` usa `x-powers,axp221` | pronto (variante a confirmar) |
| USB host EHCI/OHCI | só **`ehci1/ohci1` (`1c19000`) e `ehci2/ohci2` (`1c1c000`)** | **falta** o host 0 (`1c14000`) e o **OTG/UDC0 (`1c13000`)**: nenhum nó `musb`/`usb_otg` no dtsi (o driver `musb/sunxi.c` não tem entrada `r40`); precisa de nós novos |
| USB PHY | `sun8i-r40-usb-phy` (`1c13400`, 3 PHYs) | pronto |
| Display Engine 2 (mixer0/1, DI) | `sun8i-r40-display-engine`, `de2-mixer-0/1`, `deinterlace`; driver `sun8i_mixer.c` | pronto; **G2D**: sem nó no dtsi |
| **TCON-LCD (LVDS/RGB do painel)** | **ausente**: o dtsi só tem `tcon-top` e **2× `tcon-tv`**; `sun4i_tcon.c` não tem entrada `sun8i-r40-tcon-lcd` (só `a83t-tcon-lcd`, `d1-tcon-lcd`…) | **falta o bloco mais importante**: precisa nó `tcon-lcd` do R40 + quirk no driver `sun4i_tcon.c` + painel LVDS no DT (o driver `sun4i_lvds.c` existe) |
| HDMI | `sun8i-r40-dw-hdmi` + `hdmi-phy` | pronto (não usado) |
| GPU Mali-400 | nó `sun8i-r40-mali` (`arm,mali-400`) + `drivers/gpu/drm/lima` (`lima_drv.c:478`) | pronto em kernel; userspace Mesa `lima` ([docs.mesa3d.org/drivers/lima.html]) — desempenho/estabilidade no Android: não verificado |
| Decodificação de vídeo | `sun8i-r40-video-engine` + `staging/media/sunxi/cedrus` (`variant sun8i_r40`) | pronto em kernel (staging); codecs úteis (H.264/MPEG-2/H.265?): não verificado |
| Rede cabeada | `sun8i-r40-gmac` + `dwmac-sun8i.c` | pronto (não usado) |
| Térmico | `sun8i-r40-ths` + `sun8i_thermal.c` | pronto |
| IR | `sun8i-r40-ir` (×2) + `sunxi-cir.c` | pronto |
| I2S | 3× `sun8i-r40-i2s` (fallback `sun8i-h3-i2s`) + `sun4i-i2s.c` | pronto |
| **Codec de áudio interno** | sem nó no dtsi e sem compat `r40` em `sun4i-codec.c` (lista A10/A31/A20/A23/H3/V3s); se o codec do R40 é compatível com o do A20 por fallback: **não verificado** | **provável falta** (ou usar só I2S + amplificador externo, caso a placa tenha) |
| **LRADC/KEYADC (teclas do volante via `nwd_ad_key`/`sunxi-keyboard`)** | sem nó no dtsi; `sun4i-lradc-keys.c` lista A10, A83T-R e R329, sem `r40`; reutilizar o compat `sun4i-a10-lradc-keys` por fallback: **não verificado** | **provável falta** (nó novo, compat a validar no hardware) |
| **GPADC** | sem nó no dtsi (só THS); `sun4i-gpadc-iio.c` lista só `a33-ths` | **provável falta** |
| PWM (backlight) | sem nó PWM no dtsi do R40; `pwm-sun4i.c` lista A10/A10s/A13/A20/H3/A64/H6, sem `r40`; fallback A20: **não verificado** | **provável falta** (nó novo) |
| **CSI/TVD (câmera de ré)** | `csi0` (`sun8i-r40-csi0` → `sun7i-a20-csi0`, driver `sun4i-csi`, só 1 canal parallel); **sem CSI1 e sem TVD** | **falta**: CSI1 e o TVD (CVBS) não existem upstream; o decodificador **PR2000** não tem driver no mainline (`drivers/media/i2c` só tem `tvp*`, `adv*`, `tw99*`, `saa71*`, `isl7998x`…). Maior bloco novo |
| Toque Goodix GT9xx | `drivers/input/touchscreen/goodix.c` (GT911/927/9271…) | pronto (endereço/IRQ/reset via DT) |
| Wi-Fi XR829 | **nenhum** driver `xradio`/`xr829` na árvore (verificado por busca) | **falta**: portar o driver GPL do BSP (fonte não obtida) |
| Bluetooth do XR829 | `gocsdk_xr829` userspace; kernel sem HCI UART | **falta** pilha (HCI UART + `fw_xr829_bt*.bin`) |
| Rádio FM/áudio externo | `radio-si476x`, `si4713`, `tef6862`, `tea5764`, `tda7419` — **nenhum** dos chips do BSP (`si4754`, `tef6851`, `tda7703`, `rda5807m`, `pt2313`, `qn8035`) | **falta** (e a presença real ainda é desconhecida) |
| MCU NWD (ttyS3) / CAN (ttyS4) | só UART genérica: o protocolo é userspace | sem driver de kernel |
| Placas T3 de referência | `sun8i-t3-cqa3t-bv3.dts` (T3 + AXP221, eMMC 8 bits em mmc2, HDMI) | boa base do DTS; **sem painel LCD** |

## 14. Correções às tabelas anteriores

1. `HARDWARE.md` "VFPv3 + NEON": o `cpuinfo` mostra **VFPv4**, `idiva/idivt`.
2. `HARDWARE.md` "Bluetooth: com.bt.bc03 módulo serial": o BT é o **combo XR829** em `ttyS1` (§6); `BC03` é nome de app.
3. ADR-011 / rascunho DTS: "descrição da placa vem do script.bin do backup" — **não procede** (§0); a placa só se descreve com a leitura da área bruta/DT.
4. `rom/a10/kernel/sun8i-t3-k2001n.dts`: o eMMC em `mmc2` (SDC2) fica como **provável** (§1); o rascunho está coerente com isso. → **Confirmado** pelo DT e pelo pinmux vivo (§0.2); o DTS foi reescrito com o DTB real.
5. A cmdline mostra `selinux=permissive` no `env.img` e `androidboot.selinux=disabled` na cmdline real; o kernel nem tem SELinux (`cfg:3368`).

## 15. Lacunas ordenadas por impacto no primeiro boot de bancada

1. DTB/boot_package (pinagem, DRAM, painel, TCON): **bloqueia** console→tela→toque. **[resolvido em 2026-11-30, §0.1/§0.2]**
2. TCON-LCD do R40 ausente no mainline. **[parcial, 2026-11-30: patch 07/12 + nó `tcon_lcd0` em `rom/a10/kernel/sun8i-r40-tcon-lcd.dtsi` compilam (DTB/zImage, A10_BUILD.md §4.1); NUNCA bootado, painel não testado]** Seguem ausentes: PWM do R40 (backlight; sem driver no 6.12), USB0/OTG, driver XR829.
3. Painel exato e timings. **[timings resolvidos, §0.1; modelo exato do painel segue não verificado]**
4. Pinos de UART1/2/3/4 (a pinagem do BSP pode diferir do mux padrão do mainline). **[resolvido, §0.2: PA10-13, PA0-3, PH0/1, PH4/5, todos mux 4, confirmados ao vivo]**
5. Chip de rádio, amplificador, GPIOs de ré/mute/ACC/ILL. **[parcial: chips I2C identificados em §0.1; GPIOs de ré/estacionamento/ILL prováveis em §0.2; ACC segue sem GPIO]**
6. Origem do reset/enable do XR829 e do 5 V dos hosts USB. **[XR829 resolvido: enable PA4, host-wake PH18 (§0.2); 5 V dos hosts segue não verificado: PI15 contraditório]**
