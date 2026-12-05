# K2001N — matriz de portabilidade de drivers/firmware (Frente C, port mainline)

Estado em 2026-12-05. Fase OFFLINE. **Nenhum item abaixo foi bootado ou executado na central.** "Compilado" = build verificado
no WSL com a toolchain `arm-linux-gnueabihf-gcc 15.2.0`; não implica funcionamento.

Status: **Pesquisado** (fonte lida, nada implementado) · **Implementado** (código/DT escrito, sem build) · **Compilado** (build ok)
· **Bloqueado** (depende de decisão/dado que falta). Artefatos binários: `C:/308OS/firmware/builds/a10-bench-20261205/` (fora do Git;
`SHA256SUMS` + `BUILD_INFO.txt` com o rótulo "BOOT EXPERIMENTAL NÃO COMPROVADO NA K2001N").

| Componente | Fonte | Commit / versão | Licença | Build | Testes | Status |
|---|---|---|---|---|---|---|
| U-Boot SPL + proper (R40, `sunxi-with-spl`) | `github.com/u-boot/u-boot`, tag `v2026.10` | `5508406582f6f7120dce0c4b3059819a41788db2` | GPL-2.0+ | `rom/a10/uboot/build_uboot.sh` (`-j4`, 0 avisos) | `verify_sunxi_image.py`: eGON.BT0, checksum BROM, SPL 19 952 B ≤ 24 480, uImage em 0x8000 com CRC32, load=entry=0x4a000000 | **Compilado** (boot não comprovado) |
| DRAM LPDDR3 stock no R40 (`k2001n_defconfig`) | `arch/arm/mach-sunxi/dram_timings/lpddr3_stock.c` (mesmo commit) | idem | GPL-2.0+ | idem; `SUNXI_DRAM_LPDDR3_STOCK`, 648 MHz, ZQ 3881979 | só formato; **sem treinamento DRAM real** | **Compilado, EXPERIMENTAL**; tipo do chip **não verificado** (`UBOOT_DRAM_TRANSLATION.md` §3) |
| DRAM DDR3-1333 no R40 (`k2001n_ddr3_defconfig`) | `dram_timings/ddr3_1333.c` | idem | GPL-2.0+ | idem | só formato | **Compilado, EXPERIMENTAL** (coerente com dcdc5 = 1,5 V; contraria `dram_type=7`) |
| Tensões do PMIC no SPL (AXP221s) | Kconfig `AXP_*_VOLT` do U-Boot × coleta viva `hw_a10_readonly.txt:525-546` | idem | GPL-2.0+ | no `.config` | comparação por tabela (`UBOOT_DRAM_TRANSLATION.md` §4) | **Implementado** (valores = vivos); **Bloqueado** p/ uso: dcdc5 depende de §3 |
| DTS mínimo do U-Boot (UART0 + eMMC) | `rom/a10/uboot/dts/sun8i-t3-k2001n.dts` (dtsi upstream do U-Boot) | idem | GPL-2.0+ OR X11 | compila com o U-Boot | — | **Compilado** |
| PWM do R40 (controlador 0x01c23400) | DTB do BSP (nó `allwinner,sunxi-pwm`, offsets por canal) + `pwm-sunxi-new.c` do Tina `r40-v1.y` (`46f73ef4efcb4014b25e5ad1eca750ad62a1d0ff`) + RFC lkml de hao_zhang, 2018-01 (`1801.1/04208`, `04210`) | driver novo `rom/a10/kernel/patches/0003-pwm-sun8i-r40-*.patch`; nó no dtsi `0004-*` | GPL-2.0 (driver); binding GPL-2.0-only OR BSD-2-Clause | built-in (`PWM_SUN8I_R40=y`) no kernel 6.12.120, `W=1`: **0 avisos** | **nenhum teste de execução** (sem emulação do bloco; QEMU não foi usado); só compilação + símbolos no `System.map` | **Compilado** (nunca rodou) |
| Binding YAML `allwinner,sun8i-r40-pwm` | idem (parte do 0003) | idem | GPL-2.0-only OR BSD-2-Clause | `dt_binding_check` **indisponível** (sem `dtschema` no apt; pip fora da lista) | revisão manual | **Implementado** |
| `pwm-backlight` + `&pwm` no DTS da K2001N | `rom/a10/kernel/sun8i-t3-k2001n.dts` | — | GPL-2.0+ OR X11 | `dtc -W` (W=1): 1 aviso herdado (`graph_child_address`, não é do PWM) | — | **Compilado, `status = "disabled"`**; **Bloqueado**: PB2/PWM0 (DTB) × PB3/PWM1 (cmdline), `lcd_bl_en` PH27 [prov] |
| TCON-LCD do R40, linha de base | série de Ryan Walklin 07/12 (2025-07-20) + binding do Jernej Skrabec (2026-11-26); `patches/0001`, `0002` | v6.12.120 `fa3ff5a9ce6f5ada4510bda0d8b891018a0be4b7` | GPL-2.0 | `build_kernel.sh` | só compilação | **Compilado** (nunca rodou; baseline) |
| TCON-LCD do R40, série de 2026-11-26 (04, 05, 06 + binding 01) | `lists.openwall.net/linux-kernel/2026/11/26/{3091,3092,3093,3096}` (obtidos 2026-12-05) | base linux-next `3dd8c790a7b7`; patch 05 reposicionado à mão no 6.12 | GPL-2.0 | `TCON_VARIANT=2026-11 build_kernel.sh` | só compilação | **Compilado, variante EXPERIMENTAL separada** (`patches-experimental/tcon-2026-11/`) |
| Lima (Mali-400), Wi-Fi XR829, USB0/OTG, codec, CSI/TVD, G2D | `K2001N_HARDWARE_MATRIX.md` §13; `A10_REUSE_MATRIX.md` | — | — | — | — | **Pesquisado** (sem trabalho novo nesta rodada; **XR829: ver as 4 linhas seguintes**) |
| XR829 Wi-Fi (SDIO 0x0a9e:0x2282), módulo `xr829.ko` | `github.com/Sakura-Pi/Xradio-XR829`, branch `5.15` (v2.18.13); escolha e comparação em `XR829_PORT.md` §1 | `b7a426f0b95bf07831186e99441c6a90f5a58b8f` (pin em `rom/a10/drivers/xr829/wifi/SOURCE.pin`, tree-hash SHA-256 conferido) | GPL-2.0 (arquivo `license`) | `rom/a10/drivers/xr829/wifi/build.sh` (`-j4`; 10 patches; usa o mac80211 do kernel, sem o fork `umac/`) contra 6.12.120 ARMv7; `xr829.ko` sha256 `b4591cda…68274`; vermagic `6.12.120 SMP mod_unload ARMv7 p2v8`; alias `sdio:c*v0A9Ed2282*` presente; 0 erros, 979 avisos (956 `empty-body`, 22 `missing-prototypes`, 1 `misleading-indentation`) | só compilação/`modinfo`; **nunca carregado, nem em SDIO simulado** | **Compilado, NÃO VALIDADO**; semântica de vários trechos portados não verificada (`XR829_PORT.md` §4) |
| XR829 firmware Wi-Fi/BT (blobs NWD) | cópia local da firmware NWD `S212101` (fora do Git) | hashes em `wifi/fw_expected.sha256` (driver NWD `XR_V02.16.77`, firmware `XR_C09.08.52.75_DBG_02.135`) | proprietária (NWD/Xradio) — **nunca versionar** | `wifi/fw_check.sh` verifica e separa (`--stage`, recusa destino dentro do repo) | hashes conferem | **Verificado (só hashes)**; compatibilidade do blob NWD com o driver 2.18.13 **não verificada** |
| XR829 Bluetooth — inicializador de bancada (`xr829_btinit`) | `github.com/Sakura-Pi/Xradio-XR829-Bluetooth`, branch `bluez-5.54-xradio`, `hciattach_xradio.c` (só leitura; análise em `docs/research/XR829_BT_INIT.md`) | `d7a793ae529de0c27ebd91867636485877c22ef8` | GPL-2.0+ (BlueZ) | `make -C rom/a10/drivers/xr829/bt test` (host, `-Wall -Wextra -Werror`, ASan/UBSan) e `make arm` (`arm-linux-gnueabihf-gcc 15.2.0`, ARMv7 estático) | 136 verificações, 0 falhas, **contra chip SIMULADO** (`xr829_fakechip`); binário ARM não executado (sem qemu-user) | **Compilado e testado só no host, NÃO VALIDADO**; só aceita `/dev/pts/N` (UART real exige `-DXR829_ALLOW_REAL_UART` + ADR); protocolo vem do fonte do hciattach, **não** confirmado em hardware |
| XR829 — nós de DT (`&mmc3`, `mmc-pwrseq-simple`, host-wake PH18) | `rom/a10/kernel/sun8i-t3-k2001n.dts`; pinos em `K2001N_HARDWARE_MATRIX.md` | — | GPL-2.0 | `dtc` sem erro (1 aviso herdado) | só compilação do DTB | **Implementado, `status = "disabled"`**; polaridade do reset PA4 (`GPIO_ACTIVE_LOW`) **NÃO CONFIRMADA**; antes o `&mmc3` estava `okay` (mudança a decidir pelo arquiteto) |

## Notas

- **PWM — o que existe no 6.12.120 (confirmado por busca na árvore):** só `pwm-sun4i.c` (layout A10: controle em 0x0, períodos em 0x4/0x8),
  que não casa com o bloco do R40 (controle por canal em `0x60 + 0x20·ch`, período em `0x64 + 0x20·ch`, habilita em 0x40, clock por
  par em `0x20`). Não há `pwm-sun20i` nem `sun8i-r40-pwm` na árvore. `pinctrl-sun4i-a10.c` já descreve PB2 mux 3 = "pwm" (PWM0) e
  PB3 mux 3 = "pwm" (PWM1), então nenhum patch de pinctrl foi necessário.
- **PWM — procedência do layout e do comportamento:** offsets/larguras por canal vêm do DTB do BSP (confirmado); semântica
  (`ACT_STA = 1` para polaridade normal, `ENTIRE_CYCLE = período − 1`, `ACT_CYCLE = duty`, `DIV_M` como potência de 2, `K+1` como
  divisor) vem do `pwm-sunxi-new.c` do BSP (confirmado no código-fonte, **não** em hardware). O RFC de 2018 confirma registradores e o
  `compatible`, mas o cálculo de duty parece incorreto (por isso o driver foi reescrito, não portado). Número de canais: 8 (RFC 2018 e
  funções `pwm` até PWM7 no pinctrl); o DT do BSP lista 7 (`pwm-number = 7`) — só PWM0/PWM1 interessam.
- **Backlight (decisão do arquiteto):** H1 = PWM0/PB2, 50 kHz, `lcd_pwm_ch=0` no nó do painel (DTB:3064-3068, confirmado no DTB);
  H2 = PWM1/PB3, cmdline `pwm1_duty=212,…`, `gpio_test.ini` (provável). Nenhuma das duas medida no hardware; o nó
  `backlight` usa H1 só como ponto de partida e permanece `disabled`, sem `enable-gpios` nem `power-supply`.
- **Sem `regulator-always-on` novo** em nenhum DTS desta rodada; nenhum nó elétrico incerto (VBUS, backlight, amplificador, reset
  do LCD) foi habilitado.
