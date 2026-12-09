# K2001N — preservação da cadeia de boot (Prioridade C)

Estado em 2026-12-06. **Fase OFFLINE**: análise estática de arquivos já coletados + um boot.img de teste só em arquivo. Nada foi executado na central e nenhuma
imagem é gravável (D-01 segue). Legenda: **confirmado** = lido de arquivo real, desmontagem ou fonte citada; **provável** = dedução estática coerente sem execução em hardware;
**não verificado**. Bloqueios: A (offline), B (leitura viva somente-leitura), C (acesso físico), D (decisão do arquiteto) — mesma taxonomia do `DRAM_PMIC_REPORT.md`.
Ferramentas: `toolkit/fwlib/bootchain.py` (novo, somente leitura), `dramparams.py`, `armxref.py`, `arm-linux-gnueabihf-objdump -b binary -marm --adjust-vma=0x4a000000` (WSL).
Insumos reais (fora do Git): `backups/boot_regions_20261130_175057/mmcblk0_head_64MiB.img`, `backups/session_20261127_175531/{boot,env,bootloader}.img`.

## 1. Cadeia real (confirmado, salvo marcação)

`BootROM → boot0 (eGON.BT0, 32 KiB, SRAM) → TOC1 "sunxi-package" com 1 item u-boot → U-Boot 2014.07 NWD → boota → kernel 3.10`.

- **Layout do eMMC = layout de cartão SD sunxi**: boot0 em 0x2000 (setor 16) e cópia em 0x20000 (setor 256); TOC1 em 0xC00000 (setor 24576) e backup em 0x1004000 (setor 32800);
  `sunxi_mbr` (`softw411`; **[corrigido 2026-12-09]** bytes reais `softw411` em 0x1400008, 4 cópias com passo 0x4000; o texto antigo dizia "softw311") em 20 MiB = `card_boot.logical_start 0xA000` do DTB. Partições (nome/tamanho): bootloader 16, env 16, **boot 16**, nwdprivate 16, carconfig 96,
  Reserve0 16, persistent 8, nwdconfig 32, system 2048, misc 16, **recovery 32**, cache 1120, metadata 16, private 16, alog 80, UDISK (MiB). Offsets absolutos das partições: não calculados (base de `start` não verificada).
- **Dois U-Boot distintos** (mesmo banner `U-Boot 2014.07 (Dec 27 2022 - 15:56:28) Allwinner Technology`; mesma tabela de 78 comandos; diferem só em tabelas LCD/DTB):
  | TOC1 | item u-boot | SHA-256 do item | checksum do cabeçalho |
  |---|---|---|---|
  | 0xC00000 | +0x400, 0x170000 B | `365499dee1c52a45b9b4583edcdb0bac8d1ba66b2e0f66c760018b85202fe846` | 0x42f17bf1 (recalculado: confere) |
  | 0x1004000 | +0x400, 0x154000 B | `71fc1b6a2fafa86319f1356b747128e3329b0bddb28c4e8dcc720ab59c8a5b4a` | 0xb4d89d0f (confere) |
  Qual está ativo: **não verificado** (primário = o do setor 24576; backup só se a leitura falhar — provável).
- **Formato do item** (`parse_uboot_header`): `b #…` (0xea00018e) em +0, `uboot` em +4, checksum em +0xC (soma de palavras com o selo `0x5F0A6C39`), align 0x4000, length 0x170000,
  uboot_length 0x144000, versões "3.0.0"/"1.0.0", **endereço de execução 0x4A000000** em +0x2C. `boot_data` a partir de +0xB0 (run_clock 0x3f0 etc.). DTB embutido em +0xF6800 (`sun8iw11p1`,
  179194 B; `memory@40000000` declara só 1 GiB — o U-Boot corrige antes de passar: provável; `chosen/bootargs` vendor com `initcall_debug=1`).
- **Segurança**: o U-Boot tem `rotpk`/`sunxi_verify_rotpk_hash`/`bootsecure`/"secure mode, fastboot limited", mas `boota` **não** verifica assinatura do boot.img (desmontagem: valida
  `ANDROID!` em 0x4a01c9dc, copia, ajusta bootargs, salta; `boot-resignature` = "not implement"). O boot0 é **eGON.BT0** (não TOC0): sem cadeia de assinatura no BROM — confirmado pelo
  magic; o estado dos e-fuses `secure` não foi lido (**B**).
- **env.img** (SHA-256 `e807d20c0b01eb801eeae0274e887fe2a4f1b4b3d6766e5b45241fd7c3360e93`): CRC32 `0x2081020a` **confere** sobre 0x20000 B. Variáveis relevantes:
  `bootdelay=0`, `bootcmd=run setargs_nand boot_normal`, `boot_normal=sunxi_flash read 40007800 boot;boota 40007800`, `boot_recovery=sunxi_flash read 40007800 recovery;boota 40007800`,
  `boot_fastboot=fastboot`, `console=ttyS0,115200`, `mmc_root=/dev/mmcblk0p7`, `cma=300M vmalloc=384MB`, teclas `recovery_key_value 0x10–0x13`, `fastboot_key_value 0x2–0x8`.
  Sem env válido o U-Boot usa o default embutido (`4007f800`, `bootdelay=3`/`1`).
- **boot.img original** (SHA-256 `38a566e6cce5d63f7e2f4da8d3bdc956314fb6ee2ddef34f88788fecdf14adbe`, 16 MiB): v0, page 0x800, **kernel 0x40008000 (0xc698d8 B, Image 3.10 cru, não zImage)**,
  ramdisk 0x41000000 (0x276c2f B), second 0, tags 0x40000100, cmdline/nome vazios, **sem DTB** (o "fdt" em +0x9b4 é o literal de `head.S`). O DTB vem do U-Boot.

## 2. O que o `boota` do U-Boot NWD faz (desmontagem de 0x4a00d4ac; confirmado, exceto onde marcado)

1. Valida `ANDROID!`; lê do cabeçalho `kernel_addr`, `ramdisk_addr` e os tamanhos (`+12`, `+20`); copia kernel e depois ramdisk para esses endereços (memmove com tratamento de sobreposição, 0x4a00d02c). `second` não é lido.
2. Monta bootargs a partir do **env** (`setargs_*`) + `androidboot.*` (serialno, hardware, selinux=disabled, `androidboot.nwd.rotation/orientation`, `lcd_type`, `dram_750m`…) — `fdt_chosen` (0x4a012d58) e `fdt_initrd` (0x4a012b74: `linux,initrd-start/end`) atuam **no DTB do próprio U-Boot**.
3. **Copia o DTB do U-Boot (gd+0xc0, tamanho gd+0xd0) para 0x44000000**, valida com `fdt_check_header` (0x4a065310) e salta com **r0=0, r1=0xffffffff, r2=0x44000000** (0x4a00cfe0; `blx r4`).
4. `kernel_addr & 0xfffff == 0x80000` seleciona o ramo arm64 (provável: `sub/rsbs/adc` em 0x4a00d5a0-0x4a00d5ac).
- **Consequência (confirmada por duas fontes)**: um DTB mainline **não pode** vir pela `second` nem ser trocado via env; o único caminho é **DTB anexado ao zImage**. No fonte 6.12 (`arch/arm/boot/compressed/head.S:352-446`) o DTB anexado
  é sempre o usado (`mov r8, r6`), com `ARM_ATAG_DTB_COMPAT` só tentando mesclar ATAGs (r2 é DTB → `atags_to_fdt` devolve 1; depois tenta RAM+0x100, inofensivo sem `ATAG_CORE`). Logo `bootargs`, `linux,initrd-*`, `memory` e `androidboot.*` do U-Boot **se perdem**:
  o DTB anexado precisa trazer `/chosen/bootargs`, `linux,initrd-start/end` (= `ramdisk_addr`, `+size`) e `/memory` de 2 GiB. O `.config` do kernel pinado já tem `ARM_APPENDED_DTB=y`, `ARM_ATAG_DTB_COMPAT=y`, `AUTO_ZRELADDR=y`.
- **Comandos presentes (78, tabela em 0x4a0e1xxx, extraída por varredura de `cmd_tbl_t`)**: `boota bootm bootd bootelf bootvx go fatload fatls fatinfo mmc mmcinfo sunxi_flash fastboot usb efex sprite_test
  setenv printenv saveenv run md mw cp cmp crc32 …`. **Ausentes**: `bootz`, `ext4load`/`ext4ls`, `fdt` (só `fdt_test`), `source`, `tftp`. `bootm` aceita uImage legado + initrd + 3º argumento FDT ("Booting using the fdt blob at"), mas o env original nunca o chama.
- **mmc0 × mmc2**: o driver `[mmc]` aceita SDC0/1/2 (`mmc %d/2`) e SD (`cmd41`, `scr`, `sd high speed`). `sunxi_flash` lê a partição pelo nome ("o tamanho da partição" se o 3º parâmetro for omitido ⇒ lê 16 MiB para `boot`, 32 MiB para `recovery`).
- **fastboot**: subcomandos `getvar`, `download:`, `flash:`, `erase:`, `reboot`, `reboot-bootloader`, `oem`, `continue`; **não há `boot`** (RAM-boot) ⇒ não serve para teste sem gravação. Teclas `fastboot_key`, `efex` existem.
- **Watchdog**: o DTB embutido tem `watchdog@01c20ca0`, mas nenhum literal 0x01c20ca0 no código do U-Boot (varredura de palavras): armamento do watchdog **não verificado** (B/C: log UART).
- **Interrupção**: `bootdelay=0` ⇒ sem janela de console; o ingresso em recovery/fastboot é por tecla (LRADC) ou GPIO (`recovery_gpio0/1` = PH0/PH1 no DTB) — **mecanismo físico não verificado** (C).

## 3. Mapa de memória (R40, DRAM 0x40000000, 2 GiB)

| Região | Faixa | Origem |
|---|---|---|
| imagem lida pelo U-Boot | 0x40007800 + tamanho da partição (boot: →0x41007800; recovery: →0x42007800) | env |
| kernel 6.12 descomprimido + BSS | 0x40008000 → **0x41040ad0** (`_end-_text` = 0x1038ad0, System.map) | `out/build/System.map` |
| ramdisk do boot.img **original** | 0x41000000 | cabeçalho do boot.img |
| cópia do DTB do U-Boot | 0x44000000 (janela 1 MiB; DTB tem 0x2bbfa) | `boota` |
| U-Boot NWD | 0x4A000000 + 0x170000 + heap/pilha (janela conservadora 32 MiB, limite real **não verificado**) | cabeçalho |

**Achado**: o endereço de ramdisk **herdado do vendor (0x41000000) cai dentro da pegada do kernel 6.12** (termina em 0x41040ad0) — o verificador acusa `decompress-clobbers-ramdisk`. A PoC usa
`kernel_addr=0x42000000` (fora da pegada; o zImage não precisa se relocalizar) e `ramdisk_addr=0x43000000`; evita-se também 0x44000000 (FDT) e 0x4A000000 (U-Boot). Que o `boota` aceite `kernel_addr` ≠ 0x40008000: **provável** (nenhuma comparação na desmontagem; o salto usa o próprio campo), **não verificado** em hardware.

## 4. Matriz de compatibilidade

Risco = chance de a central não subir (A baixo … D alto). Bloqueios na taxonomia do projeto. "Intocado" = o que permanece byte a byte no eMMC.

| Caminho | Requisitos | Intocado no eMMC | Risco | Reversível | Bloqueios |
|---|---|---|---|---|---|
| **(a) boot.img Android com zImage 6.12 + DTB anexado** (PoC deste doc) | `ARM_APPENDED_DTB`; DTB com bootargs/initrd/memory; `kaddr/raddr` conforme §3; ≤ tamanho da partição | boot0, TOC1 ×2, env, MBR e todas as outras partições; só muda o conteúdo de **uma** partição (`recovery` recomendada, `boot` depois) | **B** na `recovery` (o Android vendor segue em `boot`); **C** na `boot` | sim: regravar `boot.img` (SHA-256 acima); com `recovery` o caminho normal nem é tocado | D (ADR de escrita), C (UART para ver falha), B (estado dos e-fuses, chave de recovery) |
| **(b) `bootm`/`bootz` via env alternativo** | gravar `env` (CRC) ou interromper o U-Boot; `bootz` não existe; `bootm` exigiria uImage + 3º arg FDT | boot0, TOC1, partições | **C** (o env é carregado no U-Boot: env inválido ⇒ default embutido; ainda boota) | sim, se o backup do env for gravado de volta | `bootdelay=0` impede o console; precisa gravar `env` (D); sem ganho sobre (a) |
| **(c) cartão SD** | slot SD0 acessível (BSP `sdc0` `1c0f000` com `cd` em PI19 — confirmado no DTB vivo; acessível ao usuário: **não verificado**) e BROM tentar SD antes do eMMC (comum no sunxi; R40 específico **não verificado**) | **todo o eMMC** | **A–B** se o BROM der prioridade ao SD e cair para o eMMC sem cartão; D se o U-Boot em modo "card" gravar o eMMC | sim (remover o cartão) | **O boot0 original contém o driver SD e o U-Boot NWD o `sunxi_card0_probe`/`card_boot` ⇒ não exige SPL próprio (Tipo D do relatório DRAM se aplica só ao SPL mainline)**; mas o U-Boot BSP em `card_boot` pode entrar em modo *sprite* (`sprite_gpio0`, `sunxi_sprite_*` presentes) e **gravar o eMMC**: avaliar antes (C: UART) |
| **(d) chainload de U-Boot mainline sem SPL** | U-Boot proper (`CONFIG_TEXT_BASE` ≠ 0x4a000000 — o `.config` pinado usa 0x4a000000 e **colide** com o NWD); empacotado como "kernel" de um boot.img (o `boota` salta para qualquer binário no `kernel_addr`) | boot0, TOC1, env, MBR | **D** | como (a) | `sunxi_board_init` (PMIC/AXP) só roda no SPL (`arch/arm/mach-sunxi/board.c:486-493`, dentro de `CONFIG_XPL_BUILD`) ⇒ o proper **não reescreve trilhos** (confirmado no fonte); mas o proper assume estado deixado pelo SPL (clock, `boot0` header +0x28) — **não verificado**; ganho: iterar kernel sem regravar o eMMC |

## 5. Arquitetura recomendada

**BootROM → boot0 original → DRAM/PMIC originais → U-Boot NWD original (inalterado) → `boota` → zImage 6.12 com DTB anexado (caminho a)**, entregue pela partição `recovery` (**ressalva 2026-12-09:** `flash_recovery` regrava o recovery original a cada boot normal; ver §9 item 4) na primeira
validação (o Android vendor em `boot` fica como rede de segurança), e só depois por `boot`. Motivos: não toca boot0/DRAM/PMIC (os dois Tipo D abertos do relatório DRAM deixam de bloquear), não exige SPL, reaproveita a política PMIC real e o env.
(d) fica como evolução (iteração sem reflash) e (c) como alternativa sem gravação **se** o hardware do slot/BROM for comprovado. Compatibilidade de firmware, reconstrução e recuperação continuam **decisão do arquiteto**.

## 6. PoC (somente arquivo; não gravar)

`rom/a10/bootchain/build_poc.py` monta `boot_poc.img` (16 MiB): zImage 6.12.120 (SHA-256 `fc1c994e061b8a66849afe103940d8ea6b045e06313027bbe53ceb9464673db5`) + DTB `sun8i-t3-k2001n.dtb`
(`4c69d0810c419618c80cb63501f046598fc7b7a1257c82177e4917234de1dc6f`) anexado e editado (`fdt_set_chosen`: `bootargs="console=ttyS0,115200 earlycon=uart8250,mmio32,0x01c28000 loglevel=8 rdinit=/init clk_ignore_unused regulator_ignore_unused"`,
`linux,initrd-start/end=0x43000000/+352`), initramfs gzip de 352 B com um `/init` ARM estático **inerte** (escreve uma linha e fica em `pause`; sem mount/escrita; SHA-256 `9f7eb047…6272`),
`kernel_addr=0x42000000`, `ramdisk_addr=0x43000000`, page 0x800. **SHA-256 da saída `d340298b2f4a1ecbad3752d2c4dfeaf5f72cfa49e761c61f451b1dcd9e8f53a7`**; arquivo em diretório temporário do laboratório (fora do Git; escrita via `pathguard`).
- Verificador: `python -m toolkit.fwlib.bootchain verify <boot.img> [--footprint 0x1038ad0] [--partition-size 0x2000000]` (exit 2 se houver ERROR). Confere magic/tamanhos/partição, flag arm64, faixas de DRAM, ausência de DTB anexado, DTB (compatible, memory, bootargs, initrd),
  sobreposições (U-Boot, cópia do FDT, kernel descomprimido × ramdisk, origem × destino) e `verify_env_for_bootimg`. Sem `--footprint` a pegada é estimada (aviso). A PoC passa (só `INFO atag-fallback`); o boot.img **original** também passa (sanidade).
  Variantes que o verificador reprova: ramdisk em 0x41000000 com kernel 6.12 (`decompress-clobbers-ramdisk`), ramdisk em 0x44000000 (`overlap-ramdisk-fdt_copy`), kernel em 0x4A000000, flag arm64, initrd do DTB divergente.
- Testes: `tests/test_toolkit.py::BootchainTests` (14 testes, fixtures sintéticas: FDT, zImage e U-Boot montados no teste); `python -m unittest discover -s tests` = 412 OK (2 skipped, pré-existentes).

## 7. Evidência de emulador (QEMU 10.2 `bpim2u` = R40; **não é evidência de hardware**)

- **boot0 + TOC1 originais em SD (cópia do head de 64 MiB)**: o QEMU copia 32 KiB do offset 8 KiB para a SRAM e executa o boot0 original. Resultado: executa a leitura/configuração de PB (escritas em PIO 0x2c/0x3c/0x44, coerente com o strap PB17 do relatório DRAM) e **trava num loop de atraso** lendo o contador AVS do bloco de timers
  (`a10_pit_read: Bad offset 0x84`, 28 milhões de ocorrências em 25 s; também `allwinner_r40_ccu_write: unimplemented write offset 0x02d8/0x006c`). Sem saída serial: o emulador não implementa esse registrador; **não avança até a DRAM/TOC1**. Só um QEMU modificado (não permitido: sem build/download) permitiria seguir.
- **Kernel da PoC**: `-kernel` (zImage+DTB anexado) `-initrd` (ramdisk da PoC), `-m 1G`: `Machine model: Peugeot 308 K2001N (NWD) - 308 OS`, `earlycon: uart8250 at MMIO32 0x01c28000`, cmdline vinda do DTB, `Unpacking initramfs`, `Run /init as init process`, linha `308OS PoC init: inert`.
  Valida o artefato do lado do kernel (DTB anexado, bootargs, initramfs, init); **não** valida o U-Boot NWD, endereços 0x42000000/0x43000000 sob `boota`, nem DRAM/PMIC reais (QEMU rejeita 2 GiB).

## 8. Bloqueios

- **A (resolvidos offline)**: formato/checksums do item U-Boot e env; comandos e fluxo do `boota`; mapa de memória e colisão do ramdisk vendor; verificador + testes; PoC e validação em QEMU.
- **B (leitura viva somente-leitura, "central ligada")**: e-fuses/`secure` e modo de armamento do watchdog; qual TOC1 está ativo; `cat /proc/iomem` (confirmar 2 GiB e reservas CMA 300M); tabela de partições viva (`/proc/partitions`, base dos `start`); se há `/sys/.../sdc0` com `cd` utilizável.
- **C (acesso físico)**: UART0 (boot0 + U-Boot + falha do kernel); slot SD acessível e prioridade BROM SD×eMMC; tecla/GPIO de recovery e FEL/`efex` como saída de emergência; marcação do chip DRAM (herdado do relatório).
- **D (arquiteto)**: ADR para qualquer gravação (inclusive `recovery`); escolha entre (a)/(c)/(d); manter ou não o `bootdelay=0`; aceitar o risco do `kernel_addr` ≠ 0x40008000; política de recuperação (docs/recovery).

## 9. Procedimento futuro de validação física (NÃO executar sem ADR + "central ligada")

1. **Pré**: UART0 ligada e log gravado; hashes dos backups conferidos (boot.img, env.img, bootloader.img, head 64 MiB); `verify` da imagem com o `--footprint` do build exato e `--partition-size` da partição-alvo; confirmar `recovery_key`/GPIO de entrada em recovery e a saída de emergência (efex/FEL).
2. **B**: leituras vivas da seção 8 (sem escrita) e comparar com este documento.
3. **Opção sem gravação**: SD0 com boot0+TOC1 (cópias) + `sunxi_mbr` com partições mínimas e a PoC em `recovery`; **antes**, provar na UART que o U-Boot não entra em *sprite*/não toca o eMMC (`sprite_gpio0`, `next_work=0`).
4. **Opção com gravação (só após ADR)**: gravar a PoC **só na `recovery`** (**[reconciliado 2026-12-09]** atenção: o serviço `flash_recovery`/`install-recovery.sh` do Android regrava o `recovery` original em todo boot normal se o SHA-1 divergir, então a PoC seria sobrescrita no primeiro boot do Android; a PoC só sobrevive se o próximo boot for o próprio recovery, ou se o serviço for tratado, o que exige ADR própria), ler de volta e comparar SHA-256; acionar recovery; observar UART: `Booting Android Image`, saída do `earlycon`, `/init` inerte. Critério de sucesso: linha `308OS PoC init: inert`. Reverter regravando o backup da `recovery`.
5. Só então: initramfs de bancada (rede/ADB), mover para `boot`, e reavaliar (d). Nunca tocar boot0/TOC1/env/MBR nesta fase.
