# K2001N — relatório DRAM / PMIC (boot0 + U-Boot SPL)

Estado em 2026-12-06. Fase OFFLINE: nada foi executado na central; análise estática de arquivos já coletados. Legenda: **confirmado** =
lido de arquivo real ou do código-fonte citado; **provável** = dedução estática coerente, sem execução; **não verificado**.
Ferramentas: `arm-linux-gnueabihf-objdump -D -b binary -marm` e `-M force-thumb` (WSL), `toolkit/fwlib/armxref.py` (xref de literais/LDR PC-relativo),
`toolkit/fwlib/dramparams.py` (`python -m toolkit dram-params <imagem>`). Nenhum blob foi copiado para o repositório; os testes usam fixtures sintéticas.

## 1. Correções ao enunciado e ao material anterior (confirmado)

- `backups/boot_regions_20261130_175057/mmcblk0boot0.img` e `mmcblk0boot1.img` são **4 MiB só de zeros** (SHA-256 `bb9f8df6…d3af8`, iguais). O boot0 real
  está em `mmcblk0_head_64MiB.img` nos offsets **0x2000** e **0x20000** (duas cópias idênticas, 32 KiB, SHA-256 `36f4cde5a92b0f01179bdc11369a4f67a684b2dd9ba22768790153cbb4ff38ca`).
- Cabeçalho: `b 0x338` em +0, `eGON.BT0` em +4, checksum com selo `0x5F0A6C39` **fecha**, length `0x8000`. Carga em SRAM A1 (base 0) é coerente: as
  strings e literais do código resolvem como `base + offset` com base 0 (184 coincidências) (confirmado); o `CONFIG_SPL_TEXT_BASE` do BROM do R40 não foi relido aqui.
- `bootloader.img` (session_20261127_175531) é **FAT16** (`FAT16` em +0x36), sem `eGON.BT0` nem `sunxi-package`: não é U-Boot.
- Os dois TOC1 ("sunxi-package", magic `0x89119800`) estão em **0xC00000** (1 item `u-boot`, 0x170000 B, válido 0x174000) e **0x1004000**
  (1 item `u-boot`, 0x154000 B, válido 0x158000): **dois U-Boot distintos**; ambos trazem um DTB com o mesmo nó `dram`.
- O bloco `dram_para` do boot0 começa em **+0x38** (24 palavras: clk, type, zq, odt_en, para1, para2, mr0-3, tpr0-13), não +0x40. O U-Boot só recebe o
  DTB depois da init da DRAM: **o boot0 não lê o DTB** (confirmado pelo fluxo: `init_DRAM(0, 0x38)` em 0x5df6-0x5df8 usa a estrutura em SRAM).
- `UBOOT_DRAM_TRANSLATION.md:77` ("0 (SPL não toca)") estava errado; corrigido (ver §5).

## 2. Seleção do tipo de DRAM no boot0

Função principal em **0x5bec** (chamada de 0x378). Xrefs (Thumb `LDR Rd,[PC,#imm]` → literal → string; `armxref.xref_all`):

| String (offset) | Usada em |
|---|---|
| `hw_ver DDR = 0.75G` (0x63bc) / `= 1G` (0x63d0) | 0x5cc4 / 0x5cce |
| `hw_ver DDR_type = LPDDR3` (0x63e1) / `= DDR3` (0x63fb) | 0x5cfa / 0x5d04 |
| `auto scan dram type fail` (0x6190), `rank&width` (0x61ba), `size` (0x61ea) | 0x595a / 0x596e / 0x597c (função 0x5948) |
| `DRAM Type =%d (2:DDR2,3:DDR3,6:LPDDR2,7:LPDDR3)` (0x62a4), `DRAM CLK` (0x6292), `zq` (0x62d5), `SIZE` (0x6304) | 0x5a2e / 0x5a26 / 0x5a36 / 0x5a60 |
| `ddr voltage = %d mv` (0x6636) | 0x12ae |
| `unable to read/set dcdc5` (0x65e7 / 0x660f) | 0x1282 / 0x12a2 |

**Straps de GPIO (confirmado no código; interpretação física = provável).** Em 0x5c9e-0x5d0c o boot0 lê duas entradas com pull-up interno habilitado
(PIO base `0x01C20800`, bloco por porta = n·0x24):

- **PB17** (`0x1C2082C` CFG2 bits 6:4 = 0, `0x1C20844` PULL1 = pull-up, dado `0x1C20834` bit 17): 1 → imprime "0.75G" (flag r4=1); 0 → "1G" (r4=0). Os rótulos
  não correspondem aos 2 GB da central; **não deduzir o ramo pelo tamanho da RAM**.
- **PH8** (`0x1C20900` CFG1 bits 2:0 = 0, `0x1C20918` PULL0 = pull-up, dado `0x1C2090C` bit 8): 1 → "LPDDR3" (r5=1); 0 → "DDR3" (r5=0).
- `hw_ver=0x40`: **não há** comparação com 0x40 nesse trecho. Ao vivo, PH8 é `gpio-232 hw3_ver_gpio … in lo`, PH7 `hw2_ver_gpio`, PB15 `hw1_ver_gpio`, PB14 `hw_ver_gpio`
  (todos `in lo`, `hw_a10_readonly.txt:304-305,320-321`); o kernel expõe `hw_ver=0x40` (`K2001N_HARDWARE_MATRIX.md:85`). Que o 0x40 seja derivado desses pinos é **não verificado**.
  PB17 (pin 49) está livre no kernel (`MUX/GPIO UNCLAIMED`).

**Ramos (confirmado no código):**

| Condição | Parâmetros usados | Origem |
|---|---|---|
| PB17=1, PH8=1 | clk 0x240 (**576**), type **7**, mr0 0x1840, mr1 0x40, mr2 0x18, mr3 2, para1 0x10f410f4, para2 0x83000000, tpr0 0x48a192, tpr1 0x1b1a94b, tpr2 0x61043, tpr6 0x100, tpr7 0x28854240, tpr10 8, tpr11 "DE", tpr12 0x9777, tpr13 0x40929d1 | tabela fixa no código (0x5d10-0x5d78; literais 0x5ed8-0x5ef4) |
| PB17=1, PH8=0 | clk 576, type **3**, mr0 0x1c70, mr1 0x40, mr2 0x18, mr3 0, para1 0x10f110f2, para2 0x83001101, tpr0 0x48a152, tpr1 0x1b1a94d, tpr2 0x7204f, tpr11 0x33330000, tpr12 0x7777, tpr13 0xc40969d3 | tabela fixa (0x5d7a-0x5db8; literais 0x5ef8-0x5f10) |
| PB17=0 e type do cabeçalho = 6 | clk 432 (0x1b0), tabela LPDDR2 (tpr13 0x40939d0) | 0x5dba-0x5df0 |
| PB17=0 (demais) | **o bloco padrão do cabeçalho (+0x38)**: clk 600, type 3, zq 0x3b3bfb, odt 0x31, para1 0x10e41104, para2 0x8000001, mr0 0x1c70, mr1 0x40, mr2 0x18, mr3 0, tpr13 0xc40989d0 | cabeçalho do boot0 |

Em todos os ramos o type do cabeçalho/tabela é só o ponto de partida: **autodetecção** (função 0x5948 → 0x55d8) roda quando `tpr13` bit0 = 0 (0x5a14-0x5a22), com
bit13 = pula a busca de tipo, bit14 = pula rank/largura, bit15 = pula tamanho (0x594c-0x5988). Pelos `tpr13` acima: os dois ramos PB17=1 **pulam toda a autodetecção**
(bit0=1); o cabeçalho padrão (0xc40989d0) **roda** busca de tipo e de rank/largura e pula só o tamanho. Ordem da busca de tipo (0x55d8-0x5740): **LPDDR3 (7) → LPDDR2 (6) → DDR3 (3) → DDR2 (2)**;
para cada candidato chama a função de tensão (0x4304) e testa a DRAM; se nenhum passa, imprime `auto scan dram type fail`.

**O nó `dram` do DTB (type 7, 648 MHz) não é lido pelo boot0.** Ele coincide com a tabela fixa LPDDR3 em tpr0/1/2/3, tpr10-12 e mr1/mr2, mas **difere** em clk (648 × 576), para1 (0x10e410e4 × 0x10f410f4), para2 (0x1000 × 0x83000000),
tpr4-7 (o DTB repete os valores do cabeçalho padrão) e tpr13 (0x40989d0 × 0x40929d1); mr0=0x1840 e mr3=2 são iguais. Origem do DTB: provável derivação do sys_config do BSP para o kernel/U-Boot; não verificado.

## 3. Tensão do DCDC5 no boot0

- Função **0x4304** (tipo → mV): `[param+4]` = tipo; tabela `tbb` (0x430e): tipo 3 → byte `[param+0x34]`, 7 → `+0x35`, 6 → `+0x36`, 2 → `+0x37`, tipos 4/5 → falha;
  mV = byte × 10. Com `tpr3 = 0xb47d7d96` (igual no cabeçalho, nas duas tabelas e no DTB): **DDR3 = 1500, LPDDR3 = 1250, LPDDR2 = 1250, DDR2 = 1800 mV**.
- Função **0x1240**: só age se o PMU for AXP221 (ID 0x16 lido por TWI no endereço 0x34, reg 0x03, 0x11c2); limita 1000..2550 mV, lê e escreve o **registrador 0x25**
  (`AXP221_DCDC5_CTRL`, `u-boot/include/axp221.h:41`) com `(mV-1000)/50` — mesma fórmula de `axp221_mvolt_to_cfg(…,1000,2550,50)`. **Não** é o reg 0x14.
- Único outro uso do helper de escrita (0x122c): tabela de 7 pares em 0x12d8, executada **só se PMU = AXP209** (ID 0xd1). **O boot0 não liga/desliga nenhum outro trilho no AXP221**
  (provável: a busca cobre chamadas diretas; não cobre chamadas indiretas).
- Consequência: DCDC5 vivo = 1500 mV (`hw_a10_readonly.txt:542`). Isso é o valor que o boot0 programa para **DDR3** e **exclui** o ramo LPDDR3 (1250 mV), salvo reescrita posterior
  pelo kernel (não verificado). PH8 vivo = `lo` coincide com o ramo "DDR3" (provável: o pull-up interno do boot0 é fraco, mas o kernel pode ter mudado a configuração do pino).
  **Conclusão: o boot0 terminou em DDR3 (provável). O chip soldado continua não confirmado** (marcação no PCB ou log UART0 do boot0 resolveriam). O parâmetro padrão do boot0 não confirma o chip.
- Qual trilho físico o DCDC5 alimenta: o DTB só traz o nome `vcc-dram`; no mainline e no boot0 ele é o regulador da DRAM. Placa/esquema não vistos → **não verificado**. O BSP Tina não foi clonado (não necessário
  para a pergunta de tensão por tipo, respondida pelo próprio boot0).

## 4. Política de PMIC do SPL contra o vivo (confirmado)

`board/sunxi/board.c:614-643` chama `axp_set_<rail>(CONFIG_AXP_<RAIL>_VOLT)` por `#ifdef`; DLDO1 cobre DLDO1+2, DLDO3 cobre 3+4, ELDO1 cobre ELDO1-3. `axp_set_*(0)` = `clrbits` no enable.
Com os `.config` efetivos de `uboot-out/{lpddr3,ddr3}` (idênticos nos 15 símbolos AXP), `check_pmic_policy.py` lista como **DESLIGA trilho ligado ao vivo**: **aldo1, dldo1, dldo2, dldo3, eldo1, eldo3** (exit 2).
DCDC4, DLDO4, ELDO2 = 0 já estão desligados ao vivo (sem efeito). DC1SW não é tocado (`axp_set_sw` só em AXP809/818). dcdc1/2/3/5, aldo2/3 são iguais ao vivo.
Patch experimental `patches/experimental/0001-axp221-negative-volt-means-do-not-touch.patch` (`git apply --check` OK no commit pinado; **fora do glob `patches/*.patch`**, não entra no build padrão):
valor negativo = não tocar. **Sem o patch, `-1` liga o trilho no mínimo.** Mesmo com o patch, "não tocado" ≠ "igual ao vivo": o estado vivo reflete boot0 + U-Boot BSP + kernel; o checker só emite AVISO.

## 5. Classificação de bloqueios

- **Tipo A (resolvido offline):** parser/extração DRAM, política PMIC, errata de documentação, xrefs.
- **Tipo B (leitura viva somente-leitura, depende de "central ligada"):** níveis de PB17/PH8 e configuração de pull no kernel; DCDC5 ao reler após boot a frio; frequência real da DRAM (clk/devfreq do kernel).
- **Tipo C (acesso físico):** marcação do chip DRAM no PCB; log UART0 do boot0 (`DRAM Type =%d`, `hw_ver DDR_type =`) — o `uart0_rx_open=1` do vivo sugere UART acessível (não verificado).
- **Tipo D (decisão do arquiteto):** qual variante manter (`ddr3` coerente com 1,5 V; clk 648 do defconfig × 576/600 do boot0); política de PMIC (trilhos a 0 e aplicação do patch `-1`); tabelas de atraso de treinamento do mainline não são as da K2001N. **Nenhuma imagem pode ser gravada.**

## 6. Decisões do arquiteto (2026-12-06)
- **Variantes:** as duas (`k2001n_defconfig` LPDDR3 e `k2001n_ddr3_defconfig`) **permanecem**, sem seleção, conforme a diretriz (Complemento 5). DDR3 passa a ser a hipótese **preferida (provável)** por três evidências independentes: ramo PH8=0 do boot0 × PH8 vivo `lo`; DCDC5 vivo 1,5 V = valor que o boot0 escolhe para DDR3 (LPDDR3 seria 1,25 V); `dram_type=7` do DTB não é lido pelo boot0. Nada disso é confirmação física (C-01).
- **Clock:** não alterar os defconfigs; registrar 576/600 MHz (boot0) × 648 MHz (mainline) como divergência Tipo B a resolver só com o chip identificado.
- **Patch "-1 = não tocar":** fica em `patches/experimental/`, fora do build padrão. A arquitetura da Prioridade C (reaproveitar boot0 + PMIC originais) dispensa o SPL mainline; o patch só importa se um dia o SPL for necessário.
- **Nenhuma imagem SPL/U-Boot gravável** (D-01 segue).
