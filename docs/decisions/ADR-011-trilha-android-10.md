# ADR-011 — Trilha Android 10 (API 29) para a K2001N: port próprio, com a 7.1 como referência

**Status:** aceito pelo arquiteto em 2026-11-30, seguindo `docs/308OS_FIRMWARE_ANDROID_RECENTE_CLAUDE_CODE.md` (instruções do usuário) e a proposta `docs/308_OS_Proposta_de_Firmware.pdf`.

## Contexto
- A central roda Android 7.1.1/API 25 com kernel BSP 3.10.65 da Allwinner/NWD (`sun8iw11p1` = T3/R40), Mali-400 e 2 GB.
- Não há **BSP Android 10 verificável** para esta placa:
  - o relato de API 29 é para a K2001Q `S212701` (outra variante, "chips diferentes"; página 4PDA/XDA com 403);
  - nenhum código-fonte ou pacote OEM K2001N com Android ≥ 8 foi encontrado (`FIRMWARE_CATALOG`, `FEL_RESEARCH`).
- O Android 10 exige um kernel bem mais novo que 3.10 (linhas `android10-4.9/4.14/4.19`). O kernel atual não serve: o port precisa de kernel novo, com drivers para esta placa.
- Disco: o C: tem **47 GB livres** (medido em 2026-11-30). O WSL Ubuntu usa um disco virtual sobre o C:. Sincronizar e compilar o AOSP 10 exige cerca de 250 GB (requisito oficial em `source.android.com/docs/setup/start/requirements`; o valor exato fica em `A10_BUILD.md`).

## Decisão
1. **Estratégia:** sem BSP exato, a trilha é um **port AOSP 10 próprio**. A base de hardware é o kernel **mainline do R40** (`sun8i-r40.dtsi`, lima para a Mali-400). A descrição da placa deveria vir do sys_config/DTB da própria central. **Ela não está no backup** (2026-11-30): fica na área bruta do eMMC (boot_package antes da 1ª partição, `mmcblk0boot0/1`), a ler na próxima conexão (`NEXT_CONNECTION` §6b item 8). O firmware OEM da K2001Q fica só como pista: nenhum pacote dela entra sem inventário completo e identidade de placa conferida (instruções §2.1).
2. **Ordem de validação** (instruções §2.5): boot e console → armazenamento → tela e toque → vídeo → USB → Wi-Fi → GPS → áudio/microfone/FM/BT → ACC/MCU/Raise → câmera.
3. **Primeiro alvo compilável:** kernel mainline LTS para R40 + rascunho de DTS `sun8i-t3-k2001n.dts`, compilados no WSL (`rom/a10/kernel/`). Rótulo obrigatório: **"compilado, nunca bootado na K2001N"**.
4. **Primeiro boot de bancada planejado:** kernel novo por **cartão SD**, sem tocar no eMMC. A ordem SD antes de eMMC na BootROM do R40 é provável, não verificada. Depende de acesso físico e de autorização (portão).
5. **A 7.1.1 original continua** como referência de regressão e caminho de recuperação. A ROM 7.1 alfa (ADR-010) segue para amadurecer a interface.
6. **Classificação de cada item** em STATUS: **validado na K2001N**, **validado em ambiente de teste**, **candidato** ou **bloqueado**.

## Bloqueios declarados (a primeira dependência real de cada frente)
| Frente | Bloqueio | Tipo |
|---|---|---|
| AOSP 10 (sync e build) | Espaço: ≥ 400 GB (250 de checkout + 150 de build) e RAM recomendada de 64 GB pela página oficial genérica "9.0 or later" (a específica do 10: não verificada). O PC tem 47 GB livres e 16 GB de RAM (WSL com ~7 GB). Precisa de SSD externo ≥ 500 GB; com 16 GB de RAM o build é provável só com swap e muito lento | material do usuário |
| Boot de bancada | Cartão microSD dedicado + acesso físico à placa; UART0 (console 115200) desejável | acesso físico + autorização |
| Descrição da placa (DTB/sys_config: painel, pinagem, DRAM) — **1º bloqueio do boot** | Leitura só-leitura de `boot0`/`boot1` e dos primeiros MiB do eMMC por ADB root | autorização na próxima conexão |
| Validação por periférico | Placa em bancada (idealmente uma 2ª K2001N) | material |

## Atualização 2026-11-30 (primeiro alvo compilado)
- Kernel **mainline v6.12.120** (commit `fa3ff5a9`) para o R40 compilado no WSL. Duas compilações do zero deram hashes idênticos (zImage `d1ab734e…28f9`, dtb rascunho `853943e1…2488`). **Nunca bootado na K2001N.** Detalhes em `docs/firmware/A10_BUILD.md`.
- **Tensão de base (decisão pendente, provável):**
  - o mainline 6.12 tem `lima` (GPU) e o display do R40, mas **não tem `ashmem` nem `ION`**: o ashmem saiu do staging no 5.18;
  - o `android-4.19-q` tem ashmem e ION, mas **não tem driver livre para a Mali-400**.
- O userspace do Android 10 depende de ashmem e de um gralloc (ION ou equivalente): provável. Projetos como o GloDroid rodam versões **mais novas** do Android sobre mainline com DRM/gbm, sem ION, e o ashmem pode ser emulado por memfd nas versões mais novas do Android (não verificado).
- Isso **pode inverter a escolha do alvo**: Android 12+ sobre mainline talvez seja mais viável que o Android 10. Antes de fixar a API, verificar nas fontes primárias:
  - (a) a partir de qual versão o `libcutils` usa memfd no lugar do ashmem;
  - (b) quais versões o GloDroid suporta e com qual gralloc/HWC para a lima.

  Até lá, o 10 continua sendo o alvo declarado nas instruções.

## Matriz de hardware (2026-11-30)
`docs/firmware/K2001N_HARDWARE_MATRIX.md` e `A10_REUSE_MATRIX.md` (gerada por `python -m toolkit.fwlib.reuse`).
- **Confirmado:** T3/R40 4×A7 com 2 GB, Wi-Fi **XR829** (SDIO, SDC3), toque Goodix GT9xx, PMIC AXP22x, câmera **PR2000** (AHD), GNSS AT6558R em ttyS2, MCU em ttyS3, caixa CAN em ttyS4.
- **Provável:** Bluetooth no próprio XR829, por UART (ttyS1, 1,5 Mbaud). Isso corrige o "BC03 dedicado" de `HARDWARE.md`.
- **Não verificado:** rádio FM, amplificador, painel e GPIOs de ACC/ré/ILL/mute.
- **Riscos do port:**
  1. falta o DTB (bloqueia o 1º boot);
  2. o TCON-LCD do R40 não tem suporte no mainline 6.12;
  3. a câmera de ré (PR2000/TVD) não tem driver upstream nem fonte;
  4. o driver do XR829 é GPL e fica fora da árvore, sem fonte em mãos;
  5. o kernel 6.12 não tem ashmem/ION.
- 49 dos 66 APKs usam o certificado da plataforma NWD (`715eb4d7…`). Hoje nenhum item é "reaproveitar" direto no Android 10.
- Ação sugerida: pedir formalmente as fontes GPL (kernel 3.10, drivers) à NWD/Allwinner.

## Pesquisa na internet (2026-11-30): `docs/research/A10_SOURCES_BSP.md` e `A10_MAINLINE_ANDROID.md`
Verificado pelo arquiteto (comandos no WSL e consulta a fontes primárias):
- **Fonte oficial do kernel 3.10 do sun8iw11p1 é pública** (confirmado): `github.com/tinalinux/linux-3.10`, ramo `r40-v1.y`, commit `46f73ef` ("r40 tina linux v1.0 release"), 47.829 arquivos. Contém:
  - `sun8iw11p1.dtsi`, `-pinctrl`, `-clk` e `sun8iw11p1smp_defconfig`;
  - o display `disp2` com `lowlevel_sun8iw11` (referência para o TCON-LCD);
  - o Wi-Fi `xradio` em compat-wireless (o suporte específico ao **XR829** ainda não foi conferido no código);
  - entrada de vídeo `sunxi-tvd`/`sunxi-4in1tvd` e `sunxi-vfe` (o chip de câmera mais parecido no código da Allwinner é o TW2866);
  - toque `gt911`/`gt82x`; G2D do sun8iw11.

  Não é o 3.10.65 exato da NWD, mas é a mesma família, com licença GPL.
- **PR2000:** sem driver público encontrado (nem no Tina). Base candidata: o driver do TW2866 + o datasheet.
- **TCON-LCD do R40 no mainline:** a série de Ryan Walklin (fev/2025 "PATCH 4/8 drm/sun4i: tcon: Add support for R40 LCD"; jul/2025 v2 07/12) **não foi mesclada**. `r40-tcon-lcd` não aparece em `sun4i_tcon.c` nem na v6.18 nem no master (confirmado em 2026-11-30). Caminho: aplicar a série v2 sobre o 6.12, com o disp2 do Tina como referência.
- **ashmem resolvido para o Android 10** (confirmado): `libcutils/ashmem-dev.cpp` do `android10-release` usa memfd quando `sys.use_memfd=true` (linhas 174–183; o padrão é `false`), então o kernel sem ashmem atende o libcutils. O ION pode ser evitado com gralloc por DRM/gbm (minigbm/gbm_gralloc), o que é provável.
- **GloDroid:** README atual baseado em android-13.0.0_r11; sunxi suportados: H6 e A64 (64 bits). H3 está "temporariamente sem suporte". **Não há Android oficial em mainline para ARMv7 + R40:** o port é inteiro nosso.
- **XR829 em kernel novo:** `Sakura-Pi/Xradio-XR829` (GPL-2.0, "5.15 mainline", testado no H3; WLAN ok, BT não).

**Revisão da recomendação:**
- O **Android 10 continua viável** sobre o kernel 6.12 (memfd + gralloc DRM) e segue como alvo. O Android 13 é a alternativa se aparecer bloqueio de VINTF ou do HWC.
- Ordem do kernel:
  1. série TCON-LCD do R40 sobre o 6.12;
  2. XR829 (Sakura-Pi) com o fonte do Tina como referência;
  3. câmera (TVD/CSI + PR2000) por último, porque não tem driver.
- O nak1li/t3-headunit-root contém exploit: **não usar** (registrado, não reproduzido).

## Fora de escopo desta decisão
Gravar no eMMC, mexer no bootloader, no recovery ou no MCU, e alterar a configuração CAN. Tudo isso continua proibido (regra 2, ADR-010), cada item com liberação específica.

## Insumos (SHA-256, 2026-11-30)
Backup `session_20261127_175531` (12 imagens, ÍNTEGRO em 3 lugares):
`boot` 38a566e6…adbe · `bootloader` d4dbd9d0…56f1 · `env` e807d20c…0e93 · `recovery` a1488f44…256d · `system` ed8562d8…da49 · `carconfig` b6dedd5f…a011 · `nwdconfig` 62ee8dcd…d9d4 · `nwdprivate` 92146d78…9527 · `persistent` 2daeb1f3…3e74 · `alog` 2c660d72…4b · `misc` = `Reserve0` 080acf35…643e (mesmo conteúdo).
Hashes completos em `backups/session_20261127_175531/manifest.json`. Outros: ROM alfa 7293c38a…328b; proposta PDF 3a0a0def…f1f5; instruções 483bf487…1f52; `config.gz` do kernel da central e218ae18…8a8c.
