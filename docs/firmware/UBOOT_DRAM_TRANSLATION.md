# K2001N — tradução dos parâmetros DRAM/PMIC do BSP para o U-Boot mainline

Estado em 2026-12-05. Escopo: `rom/a10/uboot/`. Fase OFFLINE: nada foi gravado em dispositivo, nada foi executado na central.

> **Rótulo: BOOT EXPERIMENTAL NÃO COMPROVADO NA K2001N.** O U-Boot compila e a imagem passa nas verificações de formato
> (`verify_sunxi_image.py`), mas **não há evidência de que o SPL inicialize a DRAM da placa**. Não gravar.

Legenda: **confirmado** = lido de arquivo real (DTB, boot0, coleta viva) ou do código-fonte citado; **inferido** = dedução
nossa; **não verificado** = sem evidência.

Fontes: DTBs do BSP `backups/boot_regions_20261130_175057/dtb/fdt_13593600.dtb` (SHA-256 `7d149baf…d6f7`) e `fdt_17804288.dtb`
(SHA-256 `11b1e7c2…a0f1`); o nó `dram` é **idêntico nos dois** (30 linhas, `cmp`). Coleta viva
`diagnostics/session_20261130_174049/hw_a10_readonly.txt:525-546` (reguladores). `boot0` do eMMC em
`backups/boot_regions_20261130_175057/mmcblk0_head_64MiB.img` offset 8192 (`eGON.BT0`, tamanho 0x8000). U-Boot `v2026.10`, commit
`5508406582f6f7120dce0c4b3059819a41788db2`.

## 1. O driver mainline aceita LPDDR3 no R40?

**Sim, em compilação (confirmado):** `MACH_SUN8I_R40` seleciona `SUNXI_DRAM_DW`/`SUNXI_DRAM_DW_32BIT`
(`arch/arm/mach-sunxi/Kconfig:466-476`), e a escolha "DRAM Type and Timing" (`Kconfig:621-642`) oferece
`SUNXI_DRAM_LPDDR3_STOCK` (`dram_timings/lpddr3_stock.c`) para qualquer SoC desse driver. `mctl_set_cr()` escolhe
`MCTL_CR_LPDDR3 | MCTL_CR_1T` (`dram_sunxi_dw.c:395`). Os dois defconfigs compilam com 0 avisos
(`rom/a10/uboot/build_uboot.sh`).

**Mas é EXPERIMENTAL (confirmado no código):** `lpddr3_stock.c` é "a temporização LPDDR3 do boot0 stock da Allwinner" escrita para o
`dram_sunxi_dw` de SoCs que já têm LPDDR3 documentado; nenhuma placa R40 do mainline a usa (todas são DDR3). Os atrasos de
treinamento por linha (`SUN8I_R40_DX_READ_DELAYS` = 14, `DX_WRITE_DELAYS`, `AC_DELAYS`, `dram_sunxi_dw.c:777-791`) são os da
Bananapi M2 Ultra (DDR3), **não** da K2001N.

## 2. Tradução parâmetro a parâmetro

| Parâmetro do BSP (DTB, nó `dram`) | Valor | Destino no U-Boot | Classe |
|---|---|---|---|
| `dram_clk` | 0x288 = **648** MHz | `CONFIG_DRAM_CLK=648` (também é o padrão do R40, `Kconfig:736`; múltiplo de 24) | confirmado |
| `dram_zq` | 0x3b3bfb | `CONFIG_DRAM_ZQ=3881979` (= 0x3b3bfb; também é o padrão do R40, `Kconfig:767`; o driver usa `& 0xffffff`) | confirmado |
| `dram_type` | 7 | `CONFIG_SUNXI_DRAM_LPDDR3_STOCK=y` (variante `k2001n_defconfig`). **A enumeração é confirmada**: o próprio boot0 imprime `DRAM Type =%d (2:DDR2,3:DDR3,6:LPDDR2,7:LPDDR3)` (string no offset 25252 do boot0). O que **não** é confirmado é o chip soldado (ver §3) | enumeração confirmada / chip **não verificado** |
| `dram_odt_en` | 0x31 | `CONFIG_DRAM_ODT_EN=y` (booleano; os bits de 0x31 não são representáveis no mainline) | inferido |
| `dram_para1` | 0x10e410e4 | sem equivalente. O mainline detecta geometria (linhas/bancos/página/ranks) por teste (`mctl_auto_detect_dram_size`, `mctl_r40_detect_rank_count`). O boot0 tem como padrão 0x10e41104 (diferença no byte 1) | não traduzido |
| `dram_para2` | 0x1000 | sem equivalente (padrão do boot0: 0x8000001) | não traduzido |
| `dram_mr0` | 0x1840 | **não** configurável; o mainline fixa `mr[0]` (DDR3: 0x1c70; LPDDR3 stock: não escreve MR0) | referência |
| `dram_mr1` | 0x40 | fixo: DDR3 = 0x40 (**igual**), LPDDR3 stock = 0xc3 | referência |
| `dram_mr2` | 0x18 | fixo: DDR3 = 0x18 (**igual**, CWL=8), LPDDR3 stock = 0xa | referência |
| `dram_mr3` | 0x02 | fixo: DDR3 = 0x0, LPDDR3 stock = 0x2 (**igual**, 40 Ω) | referência |
| `dram_tpr0..13` | 0x48a192, 0x1b1a94b, 0x61043, 0xb47d7d96, 0, 0x198, 0x21000000, 0x2586c210, 0, 0, 0x08, `"DE"`, 0x9777, 0x40989d0 | **nenhum** é lido pelo U-Boot mainline: as temporizações são calculadas em ns por `*_timings/*.c` a partir de `CONFIG_DRAM_CLK` | não traduzido |
| tensão `vcc-dram` (dcdc5) | 1,5 V ao vivo | `CONFIG_AXP_DCDC5_VOLT=1500` | confirmado (vivo) |

Observação-chave: os MRs do BSP são **mistos** (mr1/mr2 = perfil DDR3 do mainline; mr3 = perfil LPDDR3). O boot0 stock da própria
placa traz um bloco de parâmetros padrão (boot0+0x40: clk 0x258, **type 3**, zq 0x3b3bfb, odt 0x31, para1 0x10e41104, para2
0x8000001, mr0 0x1c70, mr1 0x40, mr2 0x18, mr3 0) — exatamente os MRs do `ddr3_1333.c` do mainline — e **sobrepõe** isso com o nó
`dram` do DTB (type 7, mr0 0x1840, mr3 2). Strings do boot0: `hw_ver DDR_type = LPDDR3` / `= DDR3` e
`[ERROR DEBUG] auto scan dram type fail`, ou seja, o boot0 sabe lidar com os dois tipos.

## 3. Conflito de evidência: tipo 7 (LPDDR3) × 1,5 V (DDR3)

- LPDDR3 usa VDD2 = 1,2 V; DDR3 usa 1,5 V. O regulador `axp22_dcdc5` ("vcc-dram" no DTB) está **a 1 500 000 µV, enabled** ao vivo
  (`hw_a10_readonly.txt:542`). O DTB não traz a tensão da DRAM (só o nome `vcc-dram`).
- Hipóteses (nenhuma verificada): (a) o chip é DDR3/DDR3L e `dram_type=7` é um resíduo; (b) o chip é LPDDR3 e dcdc5 alimenta
  outro trilho; (c) o boot0 ajusta a tensão conforme o tipo detectado e a leitura ao vivo reflete o tipo real.
- Por isso há **duas variantes**: `configs/k2001n_defconfig` (LPDDR3, leitura literal do DTB) e `configs/k2001n_ddr3_defconfig`
  (DDR3-1333 do mainline, mesmo 648 MHz/ZQ/ODT). Nenhuma é recomendada; **decisão do arquiteto**: identificar o chip DRAM
  (marcação no PCB, ou ler o log do boot0 pela UART0, ou comparar `dram_type` real) antes de qualquer teste de bancada.

## 4. Tensões do PMIC programadas pelo SPL (SEGURANÇA)

O SPL sunxi programa o AXP221s a partir de `CONFIG_AXP_*_VOLT`. O `Bananapi_M2_Ultra_defconfig` define `DLDO4=2500` e `ELDO3=1200`
(placa dele); herdá-los na K2001N seria errado (ELDO3 = GNSS a 3,3 V ao vivo). Valores efetivos do `.config` de cada variante
(arquivo `effective_config.txt` do build) contra o vivo:

| Rail | U-Boot (`k2001n_*_defconfig`) | Vivo (`hw_a10_readonly.txt`) | Observação |
|---|---|---|---|
| DCDC1 | 3300 | 3 300 000 µV | igual |
| DCDC2 (vdd-cpua) | 1300 | 1 300 000 µV | igual; é o valor do BSP já em corrida, mais alto que o padrão do U-Boot (1100) |
| DCDC3 (vdd-sys) | 1160 | 1 160 000 µV | igual |
| DCDC5 (vcc-dram) | 1500 | 1 500 000 µV | igual; **perigoso se o chip for LPDDR3** (§3) |
| ALDO2 (VQMMC do eMMC) | 1800 | 1 800 000 µV | o padrão do Kconfig era **2500** (fora da faixa de 1,8 V do eMMC); corrigido para o vivo |
| ALDO3 (avcc/vcc-pll) | 3000 | 3 000 000 µV | igual |
| ALDO1, DLDO1, DLDO2, DLDO3, ELDO1, ELDO3 | **0 = o SPL DESLIGA** (`axp_set_*(0)` faz `clrbits` no bit de enable, `drivers/power/axp221.c`; `board/sunxi/board.c:614-643`) | **ligados**: aldo1 3,3 V, dldo1/2/3 3,3 V, eldo1 3,0 V, eldo3 3,3 V (`hw_a10_readonly.txt:525-546`) | **RISCO (confirmado no código e nos `.config` efetivos dos dois builds)**: seis trilhos ativos seriam desligados. **ERRATA**: a versão anterior desta linha dizia "0 (SPL não toca)", o que está errado |
| DCDC4, DLDO4, ELDO2 | 0 (desliga) | já desligados ao vivo | sem efeito |
| DC1SW, DC5LDO, LDOIO0/1, RTC | não chamados no AXP221 (`axp_set_sw` só em AXP809/818) | variam | não tocados pelo SPL |

**Bloqueio PMIC (Tipo D):** enquanto os `CONFIG_AXP_*_VOLT` dos trilhos acima forem 0, **nenhuma imagem deste diretório pode ser gravada**
(os defconfigs levam o cabeçalho `DEV-ONLY — NÃO GRAVAR`). `rom/a10/uboot/check_pmic_policy.py` lista, para cada variante, o que seria
desligado/alterado contra a leitura viva e sai com código ≠ 0 se houver risco; `build_uboot.sh` o executa e grava `DEV_ONLY_DO_NOT_FLASH.txt`
na saída. Proposta **experimental, não aplicada**: `patches/experimental/0001-axp221-negative-volt-means-do-not-touch.patch`
(valor negativo = "não tocar"). Sem esse patch, `-1` **não** é "não tocar": `axp221_mvolt_to_cfg` o prende ao mínimo e o trilho é **ligado**.

Estes são valores para **leitura/comparação**, não uma autorização de gravar. Se o arquiteto não confirmar §3, o bloco "BLOQUEIO DE BOOT"
permanece: nenhuma imagem deste diretório pode ser usada na central.

## 4b. Errata e extensão (2026-12-06) — análise do boot0

Análise estática do boot0 real (`docs/firmware/DRAM_PMIC_REPORT.md`) corrige/estende este documento:

- **§2, parágrafo "Observação-chave" (linhas 47-51):** o bloco `dram_para` do boot0 começa em **+0x38** (não +0x40) e o boot0 **não**
  "sobrepõe" nada com o DTB: o DTB está no TOC1, carregado depois da init da DRAM. O boot0 escolhe parâmetros por dois straps de GPIO
  (PB17, PH8), por tabelas fixas no código ou por autodetecção; ver o relatório.
- **§3:** o boot0 escolhe a tensão do DCDC5 **pelo tipo de DRAM** (tpr3: DDR3 1500 mV, LPDDR3/LPDDR2 1250 mV, DDR2 1800 mV; provável). O DCDC5 vivo
  em 1,5 V é, portanto, coerente com DDR3 (provável, não confirmado). A tabela LPDDR3 do boot0 roda a **576 MHz**, o defconfig usa 648.
- **§4:** registrador do DCDC5 é `0x25` (`AXP221_DCDC5_CTRL`), não 0x14.

## 5. Verificação da imagem (somente leitura)

`rom/a10/uboot/verify_sunxi_image.py` confere: `eGON.BT0` no offset 4, checksum BROM (stamp `0x5F0A6C39`), instrução inicial `b`,
assinatura `SPL` v0.2, tamanho do SPL bruto ≤ `CONFIG_SPL_MAX_SIZE` (0x5fa0), uImage legado em 0x8000 (CRC32 de cabeçalho e dados),
`load = entry = CONFIG_TEXT_BASE = 0x4a000000` e identidade com `u-boot.img`. Resultado dos dois builds: todas as verificações passaram
(`rom/a10/uboot/` + `firmware/builds/a10-bench-20261205/uboot/*/verify.txt`). **Isto prova formato, não funcionamento.**
