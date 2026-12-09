# FEL_RESEARCH: caminho de recuperação (T3 / R40, NWD K2001N)

- Data da pesquisa: 2026-11-30 (somente leitura; nada baixado, nada executado na central, sem ADB)
- Escopo: pesquisa web + leitura local de strings em `C:\308OS\firmware\extracted\S212101` (boot, recovery, system), sem extrair imagens
- Classificação: **confirmado** (fonte primária ou arquivo local verificado) · **provável** (fonte de família/outro SoC ou snippet) · **não verificado** (sem fonte, ou relato de outro modelo)
- Fontes descartadas: domínios de spam tipo `edx.ipeindia.org` (apareceram em buscas; não usados)
- Bloqueio: `linux-sunxi.org` retornou 403 ao indexador. Fatos do wiki vêm só de snippets de busca.

## Tabela de fatos

| # | Fato | Classificação | Fonte (URL / arquivo:linha) |
|---|---|---|---|
| 1 | Se nenhum meio de boot tem assinatura válida, o BROM entra em FEL (USB-OTG). Botão "FEL/U-Boot" força FEL; cartão SD com fel-sdboot também força | confirmado (família Allwinner) | https://github.com/u-boot/u-boot/blob/v2023.10/doc/board/allwinner/sunxi.rst (seção "Booting via the USB(-OTG) FEL mode") |
| 2 | ID USB em FEL: `1f3a:efe8` ("sunxi SoC OTG connector in FEL/flashing mode") | confirmado | mesma URL |
| 3 | Alguns boards (Pine64, TV boxes) não têm porta OTG separada; usa-se um USB-A ligado a USB0 com cabo A-A não padrão | confirmado (família). Na K2001N: **não verificado** (cabo A-A já falhou, RECOVERY_PLAN.md) | mesma URL |
| 4 | BROM lê boot no setor 16 (8 KB) do primeiro controlador MMC; SoCs a partir do H3 também olham setor 256 (128 KB) | confirmado (família). Aplicabilidade ao R40: provável | mesma URL |
| 5 | Ordem de boot: SD e eMMC antes de SPI NOR. Ordem exata SD antes de eMMC no R40: **não verificado** | SPI: confirmado (família); SD-antes-eMMC no R40: não verificado | mesma URL; Barebox cita SD antes de eMMC (snippet) |
| 6 | BROM pode bootar da área de dados do eMMC ou das partições de boot do eMMC (boot0/boot1) | confirmado (família) | mesma URL, seção "Installing on an eMMC boot partition" |
| 7 | Pino FEL do R40 seleciona método de boot: USB quando em nível baixo; ROM suporta download via USB OTG | provável (snippet do datasheet R40 v1.0, não aberto) | https://linux-sunxi.org/images/5/5f/R40_Datasheet_V1.0.pdf (snippet) |
| 8 | sunxi-tools reconhece R40: `soc_id 0x1701`, nome "R40", com entradas de SRAM, thunk e SID | confirmado (código-fonte) | https://raw.githubusercontent.com/linux-sunxi/sunxi-tools/master/soc_info.c (`soc_info_table`) |
| 9 | String `sun8iw11p1` não aparece em `soc_info.c` (busca no arquivo indexado) | confirmado (ausência no arquivo consultado) | mesma URL |
| 10 | U-Boot mainline tem configuração R40 com SPL: `Bananapi_M2_Ultra_defconfig` (`CONFIG_MACH_SUN8I_R40=y`, `CONFIG_SPL=y`) | confirmado (mainline; não é o BSP da central) | https://raw.githubusercontent.com/u-boot/u-boot/v2023.10/configs/Bananapi_M2_Ultra_defconfig |
| 11 | Relato de A40i/R40: `sunxi-fel -l` identifica R40; U-Boot travou no init de DRAM com defconfigs BPI-M2U/Berry | relato de terceiro, **não verificado** (snippet) | https://groups.google.com/g/linux-sunxi/c/VRsOTeZwEMk/m/kCnjoNb7AQAJ |
| 12 | Sintaxe: `sunxi-fel uboot u-boot-sunxi-with-spl.bin`; existe `sunxi-fel spiflash-write`. Gravação em eMMC via FEL: **não verificado** | sintaxe: confirmado; aplicação à central: não verificado | https://github.com/u-boot/u-boot/blob/v2023.10/doc/board/allwinner/sunxi.rst |
| 13 | UART0 do R40 em PB22/PB23 (pinmux de patch R40) | provável (patch U-Boot, não o board da central) | https://lists.denx.de/pipermail/u-boot/2017-March/283094.html (snippet); https://lore.kernel.org/all/20170301070447.20255-3-wens@csie.org/T/ (snippet) |
| 14 | Baud rate (115200) e tecla para interromper autoboot no R40/BSP: **não verificado** | não verificado | sem fonte nesta pesquisa |
| 15 | Kernel da central contém a string `console=ttyS0` | confirmado na sessão anterior (grep -a, linhas 103865 e 107781 do arquivo binário, em `boot_S212101/kernel`). Reconfirmação em `S212101/boot/kernel`: não feita | arquivo `S212101/boot/kernel` (grep -a) |
| 16 | Fingerprint do boot e do recovery: `Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys`. `ro.build.display.id=K2001N_NWD_S212909.20221228.121234` | confirmado (texto) | `S212101/boot/rd/default.prop:33`; `S212101/recovery/rd/default.prop:33,39`; `S212101/boot/rd/selinux_version:1`. Build 20221228 difere do label de firmware 20230220 |
| 17 | O init faz `chmod 0666 /sys/bus/platform/drivers/otg manager/usbc0.2/otg_role` (porta OTG controlada por `usbc0`) | confirmado (texto). Conector físico de `usbc0`: **não verificado** | `S212101/boot/rd/init.sun8iw11p1.rc:191` |
| 18 | Pontos de montagem USB no init: symlinks `/mnt/udiskh`, `/mnt/udisk3`; `/sys/kernel/nwdtest_common/udisk_check` | confirmado (texto) | `S212101/boot/rd/init.rc:100-101,712` |
| 19 | String de build com `K2001N ... 1024x600\update.zip` (nome de pacote de update) | confirmado (string em config). Aceite pela recovery via USB: **provável**, não testado | `S212101/system/config/app/Serial.ini:3` |
| 20 | Script usa `/cache/update.zip` | confirmado (texto) | `S212101/system/bin/memtester.sh:17-19` |
| 21 | Recovery verifica assinatura do pacote contra chaves em `/res/keys` do ramdisk; sideload não contorna essa verificação; test-keys são públicas | confirmado (doc oficial AOSP) | https://source.android.com/docs/core/ota/sign_builds (indexado, trecho "Sideloading does not bypass...") |
| 22 | Recovery da central tem `rd/res/keys` (chave pública RSA em formato libmincrypt). Se é a chave test-keys AOSP ou a release da NWD: **[atualizado 2026-12-09]** módulo RSA-2048 **idêntico** ao de `system/etc/security/otacerts.zip` (`testkey.x509.pem`, subject Android/Mountain View, serial `936EACBE07F201DF`) = chave pública de teste do AOSP **[provável]**; não comparada com cópia de referência; **aceitação do pacote pelo recovery: não verificado** | presença: confirmado; identidade: provável (`RECOVERY_READINESS.md` §2) | `S212101/recovery/rd/res/keys` |
| 23 | Recovery com `ro.secure=1`, `ro.adb.secure=1` e `ro.debuggable=1` (valores do default.prop) | confirmado (texto) | `S212101/recovery/rd/default.prop:4,6,8` |
| 24 | Relatos de unbrick por USB (K2001Q, Android 10): "renomear para update.zip, colocar na raiz do pendrive, FAT32; Settings > System update/MCU update" | **não verificado** para K2001N/7.1.1. O relato avisa que o pacote de outro K2001 pode não funcionar | https://forum.xda-developers.com/t/android-10-k2001q-t3-head-unit-update.4383535/post-86286823 (snippet); drive2 (snippets) |
| 25 | Recovery por teclado USB (Alt+PrintScreen+i) e por "Reset" | **não verificado** (modelo e firmware diferentes) | https://www.drive2.ru/ (snippets); https://media.halvacard.ru/auto/kak-obnovit-android-na-magnitole |
| 26 | PhoenixCard, LiveSuit, PhoenixSuit: ferramentas Windows fechadas; formato IMAGEWTY usado por elas | provável (análise de formato de terceiros) | https://uictorius.github.io/posts/imagewty-firmware-format-structure-and-analysis (snippet); https://wiki.pine64.org/wiki/PhoenixCard (snippet) |
| 27 | OpenixCard (Linux): dump, unpack e flash de IMG Allwinner | existe: confirmado. Suporte a T3/IMAGEWTY da central: **não verificado** | https://github.com/YuzukiTsuru/OpenixCard (snippet) |
| 28 | Modos "Product" e "Startup" do PhoenixCard no T3 | **não verificado** | sem fonte específica |
| 29 | Imagem de recuperação pública de T3/K2001 com IMAGEWTY ou pacote de fábrica | **não verificado**. Nenhuma fonte encontrada | pesquisa geral |
| 30 | `fastboot` ou `efex` no u-boot BSP da central | **não verificado**. U-Boot mainline (sunxi.rst) não cita fastboot. Bootloader não inspecionado | sunxi.rst; partição `bootloader` do backup (não lida) |
| 31 | Código de boot do BROM pode vir da área de dados do eMMC antes da primeira partição (setor 8 KB ou 128 KB), região que o backup by-name não cobre | **[atualizado 2026-12-09] confirmado no dado**: `eGON.BT0` em 0x2000 (setor 16) e 0x20000 (setor 256) dentro do `head_64MiB` (`backups/boot_regions_20261130_175057`, SHA-256 `ffbebbb8…7d54`); o by-name continua sem cobrir essa área; que a BROM **lê** dali nesta placa segue provável (sunxi.rst descreve setor 16 e setor 256 no MMC); a checagem é o primeiro setor da primeira partição em `partitions/proc_partitions.txt` versus o conteúdo do backup | sunxi.rst (seção SD card e eMMC); coleta `session_20261127_121524_full` |

## Respostas às 5 perguntas

1. **Entrar em FEL no T3/R40.** Caminhos confirmados para a família: botão FEL/U-Boot na placa, cartão SD com fel-sdboot, ou ausência de mídia válida. A porta OTG da central **não está identificada**. Ponto de teste ou resistor na K2001N: **não verificado**.
2. **Ferramentas.** sunxi-tools tem entrada R40 (ID 0x1701, confirmado). Esperado que `sunxi-fel ver` identifique o SoC como R40 (**provável**, não executado: a central está em fase offline). Um `sunxi-fel uboot` exige um SPL com parâmetros de DRAM desta placa. Não há um público, e o relato da entrada 11 mostra o problema. Portanto **não verificado**. IMAGEWTY é formato fechado. PhoenixCard/LiveSuit com T3: **não verificado**. Modos Product/Startup: **não verificado**.
3. **Relatos de unbrick T3.** Só achados relatos de K2001Q (Android 10) e de guias genéricos de magnetola. Nenhum confirma procedimento para K2001N/7.1.1. Não há fonte que confirme gravação de partição individual sem IMAGEWTY.
4. **u-boot BSP e serial.** Fastboot/efex no BSP da central: **não verificado**. Interrupção de autoboot por serial: **não verificado**. UART0 do R40 em PB22/PB23: **provável**. Baud e pinos físicos na placa: não verificados.
5. **Pendrive.** O nome `update.zip` aparece como string na central (entradas 19 e 20, confirmado). Que a recovery aceita pacote assinado com test-keys: **não verificado**. [2026-12-09] A chave em `recovery/rd/res/keys` é a testkey (entrada 22 atualizada), mas há camadas NWD por cima da verificação AOSP (data mínima `ro.nwd.base-date.utc`, `skip_check_*`, `--security`); e `update.zip` no pendrive **não** é gatilho de entrada: o recovery exige `--update_package`/`--update_usb` vindos de `nwd_update_param.xml`, BCB ou `command` (`CACHE_UPDATE_ZIP_RE.md` §3.3-3.4).

## Lacunas críticas (para o arquiteto)

- **Ambiguidade de gravação de partições:** o backup by-name não cobre boot0/boot1 do eMMC nem a região bruta antes da primeira partição (entrada 31). **[Atualizado 2026-12-09]** essas regiões foram lidas em 2026-11-30 (`backups/boot_regions_20261130_175057/`: boot0/boot1 = 4 MiB de zero; `head_64MiB` com boot0 `eGON.BT0` em 0x2000/0x20000, TOC1 e `sunxi_mbr` `softw411`; = manifesto); resta guardá-las em cópia independente. Ainda: FEL sozinho não restaura o boot sem SPL com DRAM da placa. É preciso um SPL funcional para esta placa, e ele não existe publicamente (entradas 10 e 11).
- **Identidade da chave da recovery:** [2026-12-09] igual à testkey do `otacerts` do `system` (provável AOSP); falta só a comparação com cópia de referência e, sobretudo, a aceitação (Q5, sem procedimento não destrutivo).

## O que verificar fisicamente na próxima visita (sem flash, sem ADB; placa desligada salvo indicação)

1. Identificar o conector ligado a `usbc0` (OTG). Ver se há porta micro-USB/USB-A separada ou se é uma das portas do painel. Medir continuidade de D+/D- com multímetro, com a placa desligada.
2. Procurar botão FEL/UBOOT na placa ou pontos de teste (silk "FEL", "UBOOT", "R53" ou resistor de pull). Fotografar a placa (ambos os lados), registrar data e revisão do PCB.
3. Verificar se há slot de microSD. Só serve para boot por SD se estiver ligado ao **primeiro controlador MMC** (entrada 4). Um slot em outro controlador não funciona para esse fim. Confirmar também se o eMMC é soldado.
4. Localizar pads UART0 (TX/RX/GND). Medir o nível em repouso com a placa alimentada, em bancada: esperado 3,3 V, **não verificado**. Não conectar nada sob tensão sem revisão.
5. Localizar a linha do botão FEL/UBOOT no conector, se houver, para checar em bancada que ele não está em nível fixo.

## Checagens offline (sem ADB, só leitura do backup ou de cópia)

6. ~~Ler a partição `recovery` (cópia) com grep `-a`~~ **[feito 2026-12-09: módulo de `/res/keys` = `otacerts` testkey; ver entrada 22]** Ler a partição `recovery` (cópia) com grep `-a` para confirmar a identidade da chave em `rd/res/keys` e a cadeia de assinatura. Comparar com o certificado de teste AOSP (`build/target/product/security/testkey.x509.pem`), sem extrair para o toolkit.
7. Extrair do backup da partição `bootloader` (cópia, somente leitura) as strings `efex`, `fastboot`, `sprite`, `Hit any key`, `FEL`, `uboot`.
8. **[feito 2026-12-09: `head_64MiB` cobre boot0/TOC1/MBR; entrada 31]** Comparar o primeiro setor da primeira partição em `partitions/proc_partitions.txt` com o conteúdo do backup (entrada 31).

## Ações com autorização (ciclo de coleta específico, não na fase offline)

9. ~~Ler boot0/boot1 do eMMC e a região bruta antes da primeira partição.~~ **Já feito em 2026-11-30** (`backups/boot_regions_20261130_175057/`; reconciliado 2026-12-09). Resta `mmcblk0p3`. Requer acesso ao sistema da central (ADB root). Isso é proibido na fase offline e precisa de autorização explícita do usuário.

## Decisões para o arquiteto / firmware-engineer (não concluídas aqui)

- Qualquer procedimento de FEL ou gravação na K2001N é **provável ou não verificado** e precisa de decisão técnica antes do uso.
- Definir se a segunda unidade ou placa de mesmo SoC (BPI-M2U) será o ensaio em bancada, conforme RECOVERY_PLAN.md.
- Definir se o toolkit terá leitura de `rd/res/keys` e de strings do bootloader (somente leitura).
- ~~Decidir se o backup precisa incluir boot0/boot1 e a região bruta do eMMC~~ já incluídos (2026-11-30); decidir apenas sobre `mmcblk0p3` e a cópia independente (entrada 31).

## Fontes consultadas

- https://github.com/u-boot/u-boot/blob/v2023.10/doc/board/allwinner/sunxi.rst (indexado)
- https://raw.githubusercontent.com/linux-sunxi/sunxi-tools/master/soc_info.c (indexado)
- https://raw.githubusercontent.com/u-boot/u-boot/v2023.10/configs/Bananapi_M2_Ultra_defconfig (indexado)
- https://source.android.com/docs/core/ota/sign_builds (indexado)
- https://linux-sunxi.org/FEL/USBBoot (403 ao indexador; sem conteúdo)
- https://linux-sunxi.org/images/5/5f/R40_Datasheet_V1.0.pdf (snippet)
- https://groups.google.com/g/linux-sunxi/c/VRsOTeZwEMk/m/kCnjoNb7AQAJ (snippet)
- https://forum.xda-developers.com/t/android-10-k2001q-t3-head-unit-update.4383535/post-86286823 (snippet)
- https://uictorius.github.io/posts/imagewty-firmware-format-structure-and-analysis (snippet)
- https://github.com/YuzukiTsuru/OpenixCard (snippet)
- https://media.halvacard.ru/auto/kak-obnovit-android-na-magnitole (snippet)
