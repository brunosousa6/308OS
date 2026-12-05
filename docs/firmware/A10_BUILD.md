# A10 — Trilha Android 10: primeiro alvo compilável (kernel mainline para o R40)

Estado em 2026-11-30. Escopo: `rom/a10/`. Fase OFFLINE: nada aqui foi executado na central nem gravado em dispositivo.

> **Rótulo do resultado: kernel mainline compilado, NUNCA bootado na K2001N.**
> Os `.dtb` e o `zImage` são artefatos de build. Não há evidência de que bootem na placa.

## 1. Estratégia

- Não existe BSP Android 10 verificável para a K2001N (ver `docs/308OS_FIRMWARE_ANDROID_RECENTE_CLAUDE_CODE.md` §2). A trilha é, portanto, um **port**: kernel + definição de hardware (DTS) + (futuro) device tree do AOSP.
- Primeiro alvo reproduzível e barato: **kernel Linux mainline para o R40** (o Allwinner T3 usa o mesmo SoC; o mainline já traz `sun8i-r40.dtsi` e uma placa T3 de referência, `sun8i-t3-cqa3t-bv3.dts`).
- AOSP completo **não foi sincronizado** (ver §6, bloqueio de disco).

## 2. Escolha da versão e da base (decisão pendente do arquiteto)

**Versão escolhida para o primeiro alvo: `v6.12.120`** (série LTS 6.12). Tag anotada `365082d7753d7bc2c5abe62252acfc50e1aaf8d7`, **commit `fa3ff5a9ce6f5ada4510bda0d8b891018a0be4b7`** (`git rev-parse HEAD` e `v6.12.120^{}` conferidos iguais; o script aborta se divergir). Fonte: `git.kernel.org/pub/scm/linux/kernel/git/stable/linux.git`. Também existe a série 6.18 (última tag vista: `v6.18.66`); não foi avaliada além da existência. Datas de fim de suporte não foram verificadas e não são citadas.

Justificativa de 6.12: LTS recente, compila limpo com o GCC 15.2 do Ubuntu 26.04 (0 avisos no log), e traz na árvore `sunxi_defconfig`, `sun8i-r40.dtsi`, `DRM_LIMA`, `DRM_SUN4I/SUN8I_MIXER/TCON_TOP`, `ANDROID_BINDER_IPC/BINDERFS` e `DMABUF_HEAPS` (verificados nos Kconfig e no `.config`).

### Comparação medida das duas bases

Árvore Android inspecionada: `android.googlesource.com/kernel/common`, branch `deprecated/android-4.19-q-release`, HEAD `39793952000376f86462e9cfc33766da2aa57084` (Makefile: 4.19.71; só a lista de arquivos foi obtida, sem checkout completo).

| Item | mainline 6.12.120 | android-common 4.19-q |
| --- | --- | --- |
| `sun8i-r40.dtsi`, CCU R40, `sun8i_tcon_top`, `sun8i_mixer` | sim (confirmado) | sim (confirmado) |
| `drivers/gpu/drm/lima` (Mali-400 open source) | **sim** (confirmado) | **não** (0 arquivos lima/panfrost) |
| `drivers/staging/android/ashmem.c` | **não** | **sim** |
| ION (`staging/android/ion`) | **não** | **sim** |
| Binder / binderfs | sim | binder sim (binderfs: não verificado) |
| Placa T3 de referência (`sun8i-t3-cqa3t-bv3`) | sim | não verificado |

Consequência (provável: o userspace do Android 10 usa `/dev/ashmem` e ION; **não verificado nas fontes do AOSP 10**, que não foram baixadas):

- Mainline = base de **hardware** (GPU via Lima, display do R40) que **perde a ABI de kernel do Android 10** (ashmem, ION). Seria preciso portar ashmem para fora da árvore e substituir/ajustar ION (DMABUF heaps) — trabalho não estimado.
- android-common 4.19 = base **Android** (ashmem/ION nativos) que **não tem driver livre para a Mali-400**: o caminho seria o driver Mali proprietário do BSP 3.10 (não disponível/verificado) — não viável hoje.
- O kernel GKI do Android 10 não existe para 32 bits (GKI é arm64/x86_64; provável, não verificado nesta sessão). O R40 (ARMv7) usa kernel "legado" de qualquer forma.

**Recomendação (provável, para o arquiteto confirmar):** começar pelo **mainline 6.12 como base de hardware** para o bring-up (boot, console, eMMC, USB, tela via Lima), tratando a camada Android (ashmem/ION ou gralloc com DMABUF heaps) como um segundo passo separado. Se o AOSP 10 exigir ashmem/ION de forma inegociável, reavaliar a trilha com Android 11+ (userspace com memfd/DMABUF heaps — não verificado).

## 3. O que foi compilado

| Item | Valor |
| --- | --- |
| Alvo | ARM 32 bits, `sunxi_defconfig` + `rom/a10/kernel/k2001n.config` (`ARM_LPAE` desligado; 2 GB usam HIGHMEM) |
| Toolchain | `gcc-arm-linux-gnueabihf 4:15.2.0-5ubuntu1` (`arm-linux-gnueabihf-gcc 15.2.0`, Ubuntu 26.04.1), `dtc 1.7.2` |
| Tempo | build do zero: **366 s** (`make -j8`, 16 CPUs / ~7 GB RAM; só `zImage` + `dtbs`, sem módulos) |
| Espaço (disco do WSL) | árvore `/root/k2001n/linux-6.12.120` 1,9 GB; saída de build 339 MB; artefatos ≈ 6,7 MB |
| Reprodutibilidade | `KBUILD_BUILD_TIMESTAMP/USER/HOST` fixos; tag + commit fixos; checagem dos símbolos do fragmento no `.config` final |

SHA-256 (corrida 1; `SHA256SUMS` completo em `firmware/builds/a10-kernel/`, ignorado pelo Git):

```
d1ab734ed9315459272459952e26c55b08060c5dfaf9a2796a9529d9c32f28f9  zImage
f3dda6e1a31fbe5a0d365ebeec23d6006ab170a1f20d99c76f7878b3bb2bd19a  sun8i-r40-bananapi-m2-ultra.dtb
1e18e39196d7f1df9ef397329ee4e842dc50d806bba66a314d0f799eb8788548  sun8i-r40-oka40i-c.dtb
3d3355a15793605f742c6a74d964db21569e4875676e0ec49d017c6827f9232b  sun8i-t3-cqa3t-bv3.dtb
853943e12f0428d307712cfacd8378f1aa393cb08d6917466cb31d0422852488  sun8i-t3-k2001n.dtb
bdd1bad4038a2f5f6882d55dbcbf008375272c64beb82cba16eef2db83f3e86c  config-6.12.120-k2001n
```

`BUILD_INFO.txt` contém o tempo de build e muda a cada execução; fica fora da comparação de reprodutibilidade.

### 3.1 Reprodutibilidade

Segunda compilação do zero (mesmo caminho `/root/k2001n/out/build`, mesma máquina, 375 s) gerou **SHA-256 idênticos** para `zImage`, todos os `.dtb` e o `config`. A reprodutibilidade foi comprovada só nesse cenário (mesmo caminho/toolchain); em outra máquina ou caminho não foi testada.

### 3.2 Notas sobre o fragmento de config

- ashmem e `CONFIG_ANDROID` **não existem** no 6.12; o fragmento usa `ANDROID_BINDER_IPC`, `ANDROID_BINDERFS`, `ANDROID_BINDER_DEVICES`, `MEMFD_CREATE`, `DMABUF_HEAPS*`, `CMA`, cgroups, `PSI`, `SECURITY_SELINUX` etc.
- `CFG80211`/`MAC80211` só entram com `WIRELESS`/`WLAN` ligados: a primeira execução do script falhou por isso (o merge descartou os símbolos em silêncio), o que mostrou a utilidade da checagem. O chip Wi-Fi da K2001N **não é verificado**.
- Só o suporte de kernel ao SELinux foi ativado; nada de enforcing validado.

## 4. DTS da placa (rascunho)

`rom/a10/kernel/sun8i-t3-k2001n.dts` — **NÃO BOOTADO**. Compila com o `dtc`. **Reescrito em 2026-11-30** com o DTB real lido do eMMC e a coleta ao vivo (ver `K2001N_HARDWARE_MATRIX.md` §0.1/§0.2); cada pino/valor no DTS traz a linha do DTB e a classe (conf/prov/nv).

- Inclui: memória 2 GiB, console UART0, UART1–4 (BT/GNSS/MCU/CAN), I2C0–3, AXP221 (`x-powers,axp221`, variante "s" não existe no mainline) com reguladores nas tensões lidas ao vivo, Goodix em I2C-2 (`goodix,gt911`, variante não verificada), eMMC em `&mmc2`, SD em `&mmc0`, SDIO do Wi-Fi em `&mmc3` (sem driver XR829), EHCI/OHCI 1 e 2.
- Numeração MMC: o BSP chama o eMMC de `mmc0` e o SDIO de `mmc2`; no mainline são `&mmc2` e `&mmc3` (por endereço). Os `aliases` mantêm a ordem do BSP.
- **Painel LVDS** (timings reais) agora **ligado no DT** (ver §4.1); **backlight** segue comentado: não há compatible do R40 em `pwm-sun4i.c` do 6.12.120 (nem nó `pwm` no `sun8i-r40.dtsi`).
- Ausentes por falta de nó no mainline: USB0/EHCI0/OTG, CSI1/TVD/PR2000, codec interno, LRADC/GPADC.
- O `compatible` `"nwd,k2001n"` é um **nome provisório do projeto**, não um identificador oficial (não consta de `vendor-prefixes.yaml`).
- Compilação do DTB (sem tocar a árvore): `cpp -nostdinc -I include -I arch/arm/boot/dts -I arch/arm/boot/dts/allwinner -I scripts/dtc/include-prefixes -undef -D__DTS__ -x assembler-with-cpp <dts> | dtc -I dts -O dtb` e `make O=... allwinner/sun8i-t3-k2001n.dtb W=1`: sem avisos, SHA-256 do DTB `35a2f4b2cdc27e2f31753b24b46dff315c93afbe04f8ba28609866d256295daa` (26 375 bytes). O hash `853943e1…` acima é da corrida do rascunho antigo e muda a cada versão do DTS.

### 4.1 Display (TCON-LCD0 / LVDS) — compilado, **NÃO BOOTADO** (2026-11-30)

- **Branch** `k2001n-display` na árvore do WSL (sem commit; mudanças só no working tree). `build_kernel.sh` aplica `rom/a10/kernel/patches/*.patch` de forma idempotente (já aplicado = pula; senão aplica e reverte ao sair) e instala o `.dtsi` junto do DTS.
- **Patches** (`rom/a10/kernel/patches/`): `0001` = `drm/sun4i: tcon: add support for R40` (07/12 de Ryan Walklin/Jernej Skrabec, `git apply --check` com offset de 2 linhas; hunks idênticos ao `/raw` do lore, Message-ID `20250720085047.5340-8-ryan@testtoast.com`); `0002` = binding yaml `allwinner,sun8i-r40-tcon-lcd` (Jernej 01/11, 2026-11-26; só documentação). Origem, SHA-256 e série mais nova: `firmware/downloaded/patches/r40-tcon-lcd/README.txt` (fora do Git).
- **SoC** (`rom/a10/kernel/sun8i-r40-tcon-lcd.dtsi`, incluído pelo DTS; o dtsi upstream não é editado): nó `tcon_lcd0` `lcd-controller@1c71000`, `GIC_SPI 44`, clocks `CLK_BUS_TCON_LCD0`/`CLK_TCON_LCD0` (`ahb`/`tcon-ch0`), resets `RST_BUS_TCON_LCD0`/`RST_BUS_LVDS` (`lcd`/`lvds`), `#clock-cells`, ligação aos endpoints `tcon_top_mixer{0,1}_out_tcon_lcd0` do dtsi upstream. Fonte de cada valor no cabeçalho do arquivo. reg e IRQ **confirmados** por duas fontes (Jagan Teki v3 8/9, 2019, e DTB do BSP, `disp@01000000`: IRQs 44/45/51/52/57, sendo 51/52 = tcon-tv0/1 do mainline); `clock-output-names`/`#clock-cells` e o uso dos dois mixers são **prováveis** (analogia A83T e `tcon_tv0`). Manual do R40: **não consultado** (site inacessível).
- **Placa**: `&de`, `&tcon_lcd0` (`pinctrl lvds0_pins` PD0–PD9 mux 3, conferido em `pinctrl-sun4i-a10.c`), painel `panel-lvds` habilitado, saída `port@1/endpoint@0` (o driver só escolhe LVDS nesse endpoint, `sun4i_tcon.c:1257`).
- **Build** (`bash build_kernel.sh`, `JOBS=16`): rc=0, **347 s**, 0 avisos no log (W=0). `zImage` 6 590 632 B, SHA-256 `6f7740ab3f35e51b37d0b13624997f36d059c9a3a7c6c56495d468ede02014cb`; `sun8i-t3-k2001n.dtb` 27 191 B, `3436c5867001b9c76727c5bedfb978c101ead795197b018419d48ec8a506c66d`. `DRM_SUN4I`, `DRM_SUN8I_MIXER`, `DRM_SUN8I_TCON_TOP` e `DRM_PANEL_LVDS` = `y` (built-in). `dtc` isolado acusa 1 aviso estilístico `graph_child_address` em `port@1` (o binding exige `endpoint@N`).
- **Pendências**: backlight/PWM (sem driver R40; canal PWM0 x PWM1 e `lcd_bl_en` PH27 não verificados); suprimento de 1,8 V (`reg_lcd_1v8`) e `arm5v` sem consumidor; modelo exato do painel; decisão do arquiteto sobre migrar do 07/12 para o 06/11 (2026-11-26, corrige LCD1); `dtbs_check` não executado; nada testado em hardware.

## 5. Como reproduzir

Dentro do WSL (Ubuntu), como root; sempre no disco do WSL, nunca em `/mnt/c`:

```
apt-get install -y build-essential gcc-arm-linux-gnueabihf bc bison flex libssl-dev libelf-dev u-boot-tools device-tree-compiler git lz4
bash /mnt/c/308OS/rom/a10/kernel/build_kernel.sh
```

O script clona raso a tag fixa em `/root/k2001n/`, valida o commit, instala o DTS temporariamente na árvore (revertido ao sair), faz `sunxi_defconfig` + merge do fragmento + `olddefconfig`, aborta se algum símbolo do fragmento não estiver no `.config`, compila (`JOBS`, padrão 4 desde 2026-12-05; antes 8) e copia os artefatos para `firmware/builds/a10-kernel/` (variável `DEST`; vazio desativa a cópia).

## 6. Estimativa para AOSP 10 e bloqueio de disco

Fonte: `source.android.com/docs/setup/start/requirements` (página "Set up for AOSP development (9.0 or later)", obtida em 2026-11-30). **A página atual não é específica do Android 10**; valores de versões antigas podem diferir (não verificado).

| Recurso | Requisito oficial | Esta máquina |
| --- | --- | --- |
| Disco | ≥ 400 GB (250 GB checkout + 150 GB build); mirror exige mais | C: com **47 GB livres**; o disco virtual do WSL (1 TB aparente) fica sobre o C:, então os "955 GB livres" vistos no WSL são enganosos |
| RAM | ≥ 64 GB (Google usa 72 núcleos/64 GB) | ~7 GB no WSL |
| Tempo | ~40 min full build (72 núcleos/64 GB); ~6 h (6 núcleos/64 GB) | 16 CPUs, RAM muito abaixo do mínimo: swap pesado ou falha; tempo não estimado |
| SO | Linux 64 bits, glibc ≥ 2.17 | WSL2 (suporte oficial: não verificado) |

**Bloqueio declarado:** AOSP 10 completo **não cabe** (47 GB livres vs. 400 GB) e a RAM é insuficiente. Para continuar: SSD externo ≥ 500 GB (preferir 1 TB; ligado ao WSL ou a uma máquina Linux dedicada) ou liberação de espaço no C:, e idealmente 32–64 GB de RAM. Checkout parcial/raso não foi avaliado e não resolve RAM nem o espaço do build.

## 7. Próximo alvo proposto (NÃO executar sem acesso físico e autorização)

**Boot do kernel por cartão SD, sem tocar no eMMC**, como teste reversível de bancada:

- Premissa **provável (não verificada)**: o BROM do R40 tenta o cartão SD (MMC0) antes do eMMC. Se a K2001N expõe um slot SD, um cartão com bootloader + `zImage` + DTB poderia iniciar sem alterar o eMMC.
- Dependências não resolvidas: (1) o U-Boot do R40 exige parâmetros de DRAM da K2001N (desconhecidos); (2) slot SD físico acessível e pinagem do UART de depuração; (3) pinagem real no DTS (matriz de hardware); (4) autorização expressa do dono e do arquiteto, e ADR cobrindo qualquer escrita (apenas no cartão SD, nunca no eMMC).
- Alternativa a avaliar: boot via FEL (USB), já em pesquisa no projeto; também exige acesso físico.
- Critério de sucesso mínimo: mensagens do kernel pelo UART0 (115200) e `mmc2` enumerando o eMMC **somente leitura**. Nada de Android, nada de escrita no eMMC.

## 8. Observações

- O Makefile da árvore do kernel é alterado só durante o build e revertido (`trap`).
- Os `.dtb` de outras placas (`bananapi-m2-ultra`, `oka40i-c`, `cqa3t-bv3`) saem junto apenas como referência de comparação e **não representam a K2001N**.

## 9. Frente C — U-Boot mainline para a K2001N (C2, 2026-12-05)

> **Rótulo: BOOT EXPERIMENTAL NÃO COMPROVADO NA K2001N.** Compilado e verificado só quanto ao formato. Nada foi gravado, nenhum
> dispositivo foi tocado (sem eMMC, SD, USB ou FEL). Detalhes e tabelas: `docs/firmware/UBOOT_DRAM_TRANSLATION.md`. Atualiza a
> dependência (1) do §7 ("parâmetros de DRAM desconhecidos"): eles estão no DTB do BSP e no boot0 (ver lá), mas o **tipo real do chip não**.

- **Fonte:** `https://github.com/u-boot/u-boot`, clone raso da tag `v2026.10`, commit `5508406582f6f7120dce0c4b3059819a41788db2` (conferido por `rev-parse`; o script aborta se divergir). 418 MB em disco no WSL.
- **Arquivos** (`rom/a10/uboot/`): `build_uboot.sh` (reprodutível: `-j4`, `SOURCE_DATE_EPOCH=0`, instala a placa na árvore e remove ao sair, aplica `patches/*.patch` se houver), `configs/k2001n_defconfig` (LPDDR3) e `configs/k2001n_ddr3_defconfig` (DDR3), `dts/sun8i-t3-k2001n.dts` (mínimo: UART0, SD em `mmc0` = alias `mmc0`, eMMC em `mmc2` = alias `mmc1`), `verify_sunxi_image.py`. **Nenhum patch no código do U-Boot foi necessário** (`patches/README.md`).
- **O driver aceita DRAM tipo 7 (LPDDR3) a 648 MHz, ZQ 0x3b3bfb?** Compila, e a Kconfig oferece `SUNXI_DRAM_LPDDR3_STOCK` para o R40; `DRAM_CLK=648` e `DRAM_ZQ=3881979` são **os mesmos padrões do R40 no mainline** e iguais aos do BSP (confirmado). Mas a temporização LPDDR3 do mainline (`lpddr3_stock.c`) é genérica e os atrasos de treinamento são os da Bananapi (DDR3): por isso as duas variantes ficam **EXPERIMENTAIS**. Os registradores de modo do BSP (`mr1=0x40`, `mr2=0x18`) são os do perfil DDR3 do mainline, `mr3=2` o do LPDDR3; o boot0 da própria placa traz como padrão `type 3` (DDR3, 600 MHz) e é sobreposto pelo DTB (`type 7`). **A enumeração `7 = LPDDR3` é confirmada pela string do boot0; o chip real não é**, e `dcdc5` (vcc-dram) está a 1,5 V ao vivo, valor de DDR3, não de LPDDR3 (1,2 V).
- **Tensões do PMIC no SPL:** o `Bananapi_M2_Ultra_defconfig` define DLDO4 = 2,5 V e ELDO3 = 1,2 V, inadequados à K2001N; o padrão da Kconfig para ALDO2 (2,5 V) também seria errado para o VQMMC de 1,8 V do eMMC. Os defconfigs fixam explicitamente os valores vivos (DCDC1 3,3 / DCDC2 1,3 / DCDC3 1,16 / DCDC5 1,5 / ALDO2 1,8 / ALDO3 3,0 V) e não programam os demais. Isto é uma **comparação**, não uma autorização de gravar.
- **Resultado do build (rc=0, 0 avisos):**

| Variante | `u-boot-sunxi-with-spl.bin` (504 824 B) SHA-256 | `u-boot.img` (472 056 B) |
|---|---|---|
| LPDDR3 (`k2001n_defconfig`) | `15488266f6d9f8a625e60306534e6a3f89f5e0bb2905f569d0e60ed95f0fdd22` | `533c014526d501bc6e0cdabb4254fe5c1ba298b81c5ec9a4b14b0d6f8508749d` |
| DDR3 (`k2001n_ddr3_defconfig`) | `a7e2cade680eef977e6db0ae693fa784f13162f1c90571c8dfcaab915f4f385b` | idem |

- **Verificação do cabeçalho** (`verify_sunxi_image.py`, ambas as variantes, "todas as verificações passaram"): `eGON.BT0` no offset 4; instrução inicial `0xea000016` (branch); assinatura `SPL` v0.2; `length` do eGON 24 576 (0x6000); checksum BROM recalculado com o carimbo `0x5F0A6C39` igual ao do cabeçalho (LPDDR3 `0xe4118672`, DDR3 `0x6c964b0a`); SPL bruto 19 952 B (LPDDR3) / 20 016 B (DDR3) ≤ `SPL_MAX_SIZE` 24 480; uImage legado em 0x8000, nome `U-Boot 2026.10 for sunxi board`, 471 992 B, `load = entry = 0x4a000000 = CONFIG_TEXT_BASE`, CRC32 do cabeçalho e dos dados ok; `SUNXI_DRAM_MAX_SIZE` 0x80000000 (2 GiB). `dumpimage -l u-boot.img` concorda. **Isto prova o formato, não o funcionamento.**
- **Pendências:** identificar o tipo real da DRAM (marcação no PCB ou log do boot0 pela UART0) antes de qualquer teste de bancada; U-Boot proper e DT mínimo não foram avaliados além de compilar.

## 10. Frente C — PWM do R40 (C3.3, 2026-12-05)

- **O que a 6.12.120 já cobre (confirmado, `ls`/`grep` na árvore):** apenas `pwm-sun4i.c` (layout A10, 2 canais: controle em 0x0, períodos em 0x4/0x8). Sem `pwm-sun20i`/`sun8i-r40-pwm`, sem nó `pwm` no `sun8i-r40.dtsi`, sem gate PWM no `ccu-sun8i-r40.c`. O layout do BSP (nó `pwm@01c23400`, `reg 0x154`, `pwm-number 7`, offsets por canal) é outro: clock por par em `0x20`, deadzone `0x30`, habilita `0x40`, captura `0x44`, controle de canal `0x60+0x20·ch` (`PRESCAL_K[7:0]`, `ACT_STA` bit 8, `MODE` 9, `PUL_START` 10, `PERIOD_RDY` 11), período `0x64+0x20·ch` (`ENTIRE[31:16]`, `ACT[15:0]`).
- **Comparação:** o RFC de hao_zhang (2018-01, `lkml.iu.edu/.../1801.1/04208.html` e `04210.html`, lidos em 2026-12-05) usa o mesmo layout e o `compatible allwinner,sun8i-r40-pwm` (binding `reg 0x01c23400 0x154`, `clocks = <&osc24M>`), mas é da API pré-`pwm_chip` atual e o cálculo de duty parece incorreto. O `pwm-sunxi-new.c` do BSP Tina `r40-v1.y` (`46f73ef4…`; o `.h` não existe no clone parcial) confirma a semântica: polaridade normal ⇒ `ACT_STA = 1`; registrador de período = ciclos − 1; fonte de clock 24 MHz (ou 100 MHz para períodos ≤ 334 ns, **não suportado** aqui).
- **Implementação (menor caminho com driver novo, não backport):** `patches/0003-pwm-sun8i-r40-add-driver-and-binding.patch` = `drivers/pwm/pwm-sun8i-r40.c` (API 6.12: `devm_pwmchip_alloc`, `pwmchip_get_drvdata`, `.apply`/`.get_state`, `devm_pwmchip_add`) + binding `allwinner,sun8i-r40-pwm.yaml` + `Kconfig`/`Makefile` (`PWM_SUN8I_R40`); `patches/0004-ARM-dts-sun8i-r40-add-PWM-controller-node-disabled.patch` = nó `pwm@1c23400` `status = "disabled"` no `sun8i-r40.dtsi` (`clocks = <&osc24M>`, sem reset nem gate: o DT do BSP não tem). O driver reescreveu o RFC, **não o copiou**; só clock OSC24M, `DIV_M` fixo em /1 (prescaler K 1…256 ⇒ período máximo ≈ 0,7 s).
- **Pinctrl:** nenhum patch: `pinctrl-sun4i-a10.c` já tem PB2 mux 3 = "pwm" (PWM0) e PB3 mux 3 = "pwm" (PWM1).
- **Build:** `PWM_SUN8I_R40=y` no fragmento `k2001n.config`; `pwm-sun8i-r40.o` recompilado com **`W=1`: 0 avisos** (`build_kernel.sh` roda isto com os patches aplicados); símbolos `sun8i_r40_pwm_probe`/`_driver_init` presentes no `System.map`. `dt_binding_check`/`dtbs_check`: **indisponíveis** (sem `dtschema` no apt do Ubuntu 26.04; `pip` não está na lista autorizada). `dtc -W` com `W=1` no DTS da K2001N: 1 aviso, o já conhecido `graph_child_address` de `port@1` do `sun8i-r40-tcon-lcd.dtsi` (não é do PWM).
- **Backlight (NÃO habilitado):** `&pwm` e o nó `backlight` (`pwm-backlight`, `pwms = <&pwm 0 20000 0>`, `default-brightness-level = <197>`) ficam `status = "disabled"`, sem `pinctrl-0`, `enable-gpios` ou `power-supply`. Conflito real mantido: **H1** PWM0/PB2 (DTB:1927, `lcd_pwm_ch = 0`, 50 kHz, `lcd_pwm_pol = 1`, nó do painel DTB:3064-3068; dado do DTB) × **H2** PWM1/PB3 (`pwm1_duty=212,…` na cmdline, `gpio_test.ini`, HAL `lights.t3.so`; provável). Nenhuma foi medida. `lcd_bl_en` = PH27 (DTB:3092) provável. **Decisão do arquiteto** antes de ligar qualquer canal.

## 11. Frente C — TCON-LCD: série de 2026-11-26 × linha de base (C3.2)

- **Obtenção:** `https://lists.openwall.net/linux-kernel/2026/11/26/{3087 (capa), 3091 (04), 3092 (01), 3093 (06), 3096 (05)}` em 2026-12-05 (HTTP 200, `curl` direto no WSL, tratados como dado). A série é "[PATCH 00/11] drm/sun4i: Add H616 display pipeline support" (Jernej Skrabec, base linux-next `3dd8c790a7b7`); só 01, 04, 05, 06 são do escopo R40/LCD.
- **Avaliação contra `0001`/`0002`:** 01/11 = binding R40 TCON LCD (substitui o `0002`); 06/11 = quirks `sun8i_r40_lcd_quirks` (substitui o `0001`) **mais** `sun6i_tcon_setup_lvds_phy_reg()` parametrizado por registrador e o callback que faz o TCON LCD1 usar `LVDS_ANA1_REG`; para o LCD0 da K2001N é equivalente à baseline [inferido]; 04/11 = reset LVDS compartilhado (só importa com LCD0 e LCD1 juntos); 05/11 = `writel(0, TCON_TOP_TCON_TV_SETUP_REG)` no tcon-top (efeito no R40 **não verificado**; o hunk **não aplica** no 6.12, foi reposicionado à mão). 01, 04 e 06 aplicam limpos em v6.12.120.
- **Variante experimental separada** (não substitui a baseline): `rom/a10/kernel/patches-experimental/tcon-2026-11/{0001..0004}` + `README.md`; `TCON_VARIANT=2026-11 bash build_kernel.sh` troca `0001`/`0002` por esses e grava em `/root/k2001n/out-tcon-2026-11`. Compila (0 avisos).
- **Recomendação [inferida]:** manter a baseline (`07/12`); a variante não muda o que a K2001N usa e a série ainda está em revisão (aceitação no mainline: não verificada).

## 12. Frente C — resultado da validação (2026-12-05)

- Kernel 6.12.120 (`JOBS=4`, GCC 15.2.0): **baseline** (`0001`–`0004`) e **variante TCON 2026-11** compilam, 0 avisos, `zImage` + `sun8i-t3-k2001n.dtb`. Artefatos e `SHA256SUMS`/`BUILD_INFO.txt` em `C:/308OS/firmware/builds/a10-bench-20261205/{kernel,kernel-tcon-2026-11,uboot/{lpddr3,ddr3}}/` (fora do Git). Rótulo: BOOT EXPERIMENTAL NÃO COMPROVADO NA K2001N. Reprodutibilidade: 3 builds de cada variante do kernel deram hashes idênticos; no U-Boot, 2 builds idênticos antes de acrescentar o slot SD ao DT mínimo (o `sunxi-spl.bin` não mudou depois; o `u-boot.img` mudou por causa do DT; o build final foi feito uma vez). SHA-256:
  - `kernel/zImage` (6 590 120 B) `fc1c994e061b8a66849afe103940d8ea6b045e06313027bbe53ceb9464673db5`; `kernel/sun8i-t3-k2001n.dtb` (27 573 B) `4c69d0810c419618c80cb63501f046598fc7b7a1257c82177e4917234de1dc6f`.
  - `kernel-tcon-2026-11/zImage` `df8342935f2540b9bda059d169f8ed33cf102040520f967ba097515e30fd0e73`; o `.dtb` da K2001N é idêntico ao da baseline.
  - U-Boot: tabela do §9. Lista completa em `SHA256SUMS`, no diretório do bench.
- No DTB compilado: `pwm@1c23400` e `backlight` presentes com `status = "disabled"`. Nenhum `regulator-always-on` novo; nenhum nó elétrico incerto (VBUS, backlight, amplificador, reset do LCD) foi habilitado.
- A árvore do kernel no WSL tinha o `0001` aplicado à mão (sessão anterior); foi revertido para que `build_kernel.sh` o aplique e reverta sozinho (árvore limpa após cada build).
- **Decisões pendentes para o arquiteto:** (1) tipo real da DRAM (LPDDR3 × DDR3) e, por consequência, a tensão de dcdc5; (2) canal do backlight (PWM0/PB2 × PWM1/PB3) e `lcd_bl_en`; (3) migrar ou não para a série TCON de 2026-11; (4) qualquer teste de bancada (boot por SD) segue exigindo ADR, acesso físico e autorização, como no §7.
