# A10 — Android sobre kernel mainline para o R40 (T3, ARMv7)

Data de acesso das fontes: 2026-11-30. Escopo: pesquisa offline, sem contato com a central.
Fontes: espelho GitHub do torvalds/linux (tag v6.12 e branch master), espelho aosp-mirror do platform_system_core, source.android.com, GloDroid/glodroid_manifest, Sakura-Pi/Xradio-XR829, lists.infradead.org (linux-arm-kernel).
Limitação: git.kernel.org e lore.kernel.org responderam 403 para fetch direto; usei os espelhos acima com o mesmo conteúdo de código. A árvore local `/root/k2001n/linux-6.12.120` (WSL, citada em `docs/firmware/A10_BUILD.md`) não foi acessível deste ambiente; a verificação de v6.12 é via tag do espelho GitHub.

Legenda: **confirmado** = lido no código/página citada; **provável** = inferência forte com evidência parcial; **não verificado** = não conferido nesta pesquisa.

---

## 1. TCON-LCD do R40 no mainline

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 1.1 | `sun8i-r40.dtsi` em v6.12 define `tcon_top` (`allwinner,sun8i-r40-tcon-top`), `tcon_tv0` e `tcon_tv1` com compatible `allwinner,sun8i-r40-tcon-tv`. Não há nó `tcon-lcd` no dtsi. | https://raw.githubusercontent.com/torvalds/linux/v6.12/arch/arm/boot/dts/allwinner/sun8i-r40.dtsi (linhas ~107-135) | confirmado (v6.12) |
| 1.2 | `sun4i_tcon_of_table` em v6.12 só contém `allwinner,sun8i-r40-tcon-tv` (quirks `sun8i_r40_tv_quirks`: `has_channel_1`, `polarity_in_ch0`, `set_mux`). Nenhum compatible `sun8i-r40-tcon-lcd`. Não há `supports_lvds` nem `has_channel_0` para R40. | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/gpu/drm/sun4i/sun4i_tcon.c (tabela ~linha 248; quirks ~243) | confirmado (v6.12) |
| 1.3 | Em v6.12, o caminho LVDS/RGB do TCON (`sun4i_lvds_init`, `sun4i_rgb_init`) só é chamado com `quirks->has_channel_0`, que o R40 não tem. Logo, painel LVDS/RGB ligado ao TCON do R40 não tem caminho no mainline 6.12. | mesmo arquivo, ~linha 198 | confirmado (leitura de código); a consequência funcional é provável |
| 1.4 | Série "drm/sun4i: tcon: Add support for R40 LCD" (Ryan Walklin, 2025-02-16, patch 4/8; assinado por Jernej Skrabec) adiciona `sun8i_r40_lcd_quirks` com `supports_lvds`, `has_channel_0`, `setup_lvds_phy = sun6i_tcon_setup_lvds_phy`. | https://lists.infradead.org/pipermail/linux-arm-kernel/2025-February/1001404.html (raw, diff) | confirmado (texto da lista) |
| 1.5 | Versão v2 da mesma série: "[PATCH v2 07/12] drm/sun4i: tcon: add support for R40" (2025-07-20), com o mesmo `sun8i_r40_lcd_quirks`. | https://lists.infradead.org/pipermail/linux-arm-kernel/2025-July/1046498.html (raw) | confirmado (texto da lista) |
| 1.6 | Na árvore master consultada (espelho GitHub, data de cache não conferida), `sun8i_r40_lcd_quirks` e `allwinner,sun8i-r40-tcon-lcd` **não aparecem**. Logo, a série de 2025 não estava mesclada nessa cópia. | https://raw.githubusercontent.com/torvalds/linux/master/drivers/gpu/drm/sun4i/sun4i_tcon.c | confirmado (busca por string); status de merge posterior **não verificado** |
| 1.7 | Série antiga de Jagan Teki (2019-2020, "drm/sun4i: Allwinner R40 MIPI-DSI support", 9 patches; patch 2/9 "TCON LCD support for R40") não aparece em v6.12. Os resultados de busca indicam que não foi mesclada. | https://lore.kernel.org/all/20200102105519.cvpcwvjyig5dztan@gilmour.lan/T/ (só via busca, não baixado) | provável (ausência em v6.12); não verificado o conteúdo |
| 1.8 | DTS de placas R40 em v6.12 (BPI-M2 Ultra, OKA40i-C, BPI-M2 Berry) habilitam `&tcon_tv0` (ou `tcon_tv`) e `hdmi-connector`. Não há nó de painel LCD/LVDS. Não foi possível listar todos os DTS de `allwinner/sun8i-r40*` (listagem via API GitHub deu 403); o feta40i não foi encontrado por esse caminho. | https://raw.githubusercontent.com/torvalds/linux/v6.12/arch/arm/boot/dts/allwinner/sun8i-r40-bananapi-m2-ultra.dts ; ...-oka40i-c.dts ; sun8i-v40-bananapi-m2-berry.dts | confirmado (3 DTS); lista completa **não verificado** |

**Resposta direta:** no v6.12 o R40 tem TCON-TV (saída TV/HDMI via TCON-TOP), não TCON-LCD. O LCD 1024×600 da K2001N **não tem caminho mainline no 6.12**. A única série com suporte a LCD/LVDS no R40 encontrada é a de 2025 (não mesclada na cópia master consultada). Por isso, o driver TCON precisaria de patch próprio ou backport da série de 2025.

**Nota:** a placa é RGB ou LVDS? Não verificado aqui; depende da matriz de hardware (`docs/firmware/K2001N_HARDWARE_MATRIX.md`).

---

## 2. Câmera de entrada (CSI0/CSI1) e TVD

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 2.1 | `sun8i-r40.dtsi` declara `csi0` com `compatible = "allwinner,sun8i-r40-csi0", "allwinner,sun7i-a20-csi0"`, 8 bits (pinos PE0-PE11), `status = "disabled"`. | https://raw.githubusercontent.com/torvalds/linux/v6.12/arch/arm/boot/dts/allwinner/sun8i-r40.dtsi (~linha 33; pinos ~54-55) | confirmado (v6.12) |
| 2.2 | O driver `sun4i-csi` (v6.12) tem `sun4i_csi_of_match` com `allwinner,sun4i-a10-csi1` e `allwinner,sun7i-a20-csi0`. Pelo fallback de compatible, o CSI0 do R40 casa com esse driver. Esse driver é a captura paralela sem ISP (`has_isp = true` no traits do A20). | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/media/platform/sunxi/sun4i-csi/sun4i_csi.c (~linhas 55-57) | confirmado (tabela); funcionamento real no R40 **não verificado** (provável) |
| 2.3 | O driver `sun6i-csi` (Bootlin, v6.12) não tem compatible de R40. Tem A31, A83T, H3, V3s e A64. | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/media/platform/sunxi/sun6i-csi/sun6i_csi.c (~linha 92) | confirmado (v6.12) |
| 2.4 | TVD (decodificador de TV analógica, CVBS): busca não encontrou driver TVD mainline. Há drivers fora da árvore para A20 (`sun7i_tvd`, `ihuguet/sunxi-tv-decoder`, `meantone/sunxi-tvin`) e referência de driver de vendor no T113 (`drivers/media/platform/sunxi-tvd/`, compatible `allwinner,sunxi-tvd`, em documento de SDK de terceiros). | https://github.com/ihuguet/sunxi-tv-decoder ; https://github.com/meantone/sunxi-tvin ; https://groups.google.com/g/linux-sunxi/c/9dAldgInrkw | confirmado (existência dos repositórios via busca); suporte ao R40 **não verificado** |
| 2.5 | PR2000 (Pixelplus AHD): nenhum driver Linux encontrado em fontes abertas. Não existe repositório identificado. | busca web sem resultado | **não encontrado em fontes primárias** (não é prova de inexistência) |

**Conclusão:** o CSI do R40 tem caminho no mainline (sun4i-csi, paralelo, provável para câmera com saída paralela). TVD e PR2000 não têm driver mainline encontrado. Para o PR2000 é preciso confirmar a interface de saída (paralela BT.656 ou outra) e a dinâmica de I2C antes de qualquer conclusão, o que está fora desta pesquisa.

---

## 3. XR829 (Wi-Fi SDIO)

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 3.1 | `Sakura-Pi/Xradio-XR829` é um driver para XR829 com README "XR829 5.15 Mainline Driver" (adaptação para 5.15, colocada em `drivers/net/wireless/xr829`, `CONFIG_XR829_WLAN=m`). Exige nó `addr_mgt` (`allwinner,sunxi-addr_mgt`) e firmware em `/lib/firmware/xr829`. | https://raw.githubusercontent.com/Sakura-Pi/Xradio-XR829/master/README.md | confirmado (README) |
| 3.2 | Testado em kernel sunxi 5.15.93 numa placa H3 (Armbian): "WLAN works, but BT doesn't". Não há teste em 6.x, nem em R40. | mesmo README | confirmado (README) |
| 3.3 | `fifteenhex/xradio`, `karabek/xradio` e `Icenowy/xradio` são sobre **XR819**, não XR829. Não confundir. Um README do fifteenhex diz que o port para mainline "just about works". | resultados de busca (https://github.com/fifteenhex/xradio) | confirmado (nome/chip nos resultados); XR829 **não** coberto |
| 3.4 | Não há driver XR829 em mainline (v6.12). | ausência em busca; não verificado por leitura da árvore | provável |
| 3.5 | Compatibilidade com 6.12: **não verificado**. O README só cita 5.15. | — | não verificado |

**Conclusão:** existe um driver comunitário para XR829 testado em 5.15 e em H3, sem BT. Não há evidência de funcionamento em 6.12 nem no R40. É preciso portar e testar. A licença/fonte deve ser conferida antes de uso (regra de procedência da pesquisa).

---

## 4. GloDroid (Android sobre mainline) e SoCs suportados

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 4.1 | README do GloDroid (branch master): "This version is based on Android 13.0.0 Release 11". O manifesto usa android-13.0.0_r11. | https://raw.githubusercontent.com/GloDroid/glodroid_manifest/master/README.md (chunk 2) | confirmado |
| 4.2 | Lista "Supported devices" do README (SUNXI): Orange PI Plus 2E (temporary unsupported), Orange PI PC (temporary unsupported), Orange PI PC Plus (temporary unsupported), **Orange PI 3**, **Pinephone**, Pinetab (temporary unsupported). Nenhum R40, nenhum armv7 listado. | mesmo README (chunk 3) | confirmado |
| 4.3 | Orange Pi 3 é H6 (arm64) e Pinephone/Pinetab são A64 (arm64). Logo, a lista atual é de SoCs 64 bits. Orange Pi PC/Plus e Plus 2E (H3, armv7) aparecem como "temporary unsupported". | confirmado pelo nome dos SoCs (conhecimento de domínio, não lido na fonte); classificar como **provável** até ler a fonte de device | provável |
| 4.4 | Tópicos do repositório incluem `sunxi`, `orange-pi`, `pinephone`, `raspberry-pi`, `rpi4`. | https://github.com/GloDroid/glodroid_manifest (metadados da página) | confirmado |
| 4.5 | Mesa lima, gralloc, HWC (minigbm / drm_hwcomposer): **não verificado** nesta pesquisa (não li os manifestos de device nem os patches). | — | não verificado |
| 4.6 | ARMv7 (32 bits) no GloDroid 2.0: **não encontrado** na lista pública. | ausência no README | provável (ausência) |

**Conclusão:** o GloDroid atual não lista nenhum SoC ARMv7 do Allwinner ativo; o alvo mais próximo tratado é H3 em estado "temporary unsupported". Usar GloDroid direto para o R40 exige um port próprio (device tree, patches de gralloc/HWC, kernel).

---

## 5. ashmem, memfd e DMA-BUF heaps

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 5.1 | `libcutils/ashmem-dev.cpp` no android10-release já tem caminho memfd: `has_memfd_support()` testa `memfd_create` e `ashmem_create_region` usa `memfd_create_region` quando suportado. | https://raw.githubusercontent.com/aosp-mirror/platform_system_core/android10-release/libcutils/ashmem-dev.cpp (~linhas 24-70) | confirmado |
| 5.2 | Mas o uso do memfd é **desligado por padrão** pela propriedade `sys.use_memfd` (default `false`). Código: `if (!GetBoolProperty("sys.use_memfd", false)) return false;`. O comentário diz que a propriedade fica falsa "till vendor and apps are ready for it". | mesmo arquivo (~linhas 8-24); idem android11, android12, android13, android14-release | confirmado (Android 10 a 14) |
| 5.3 | Logo, o memfd não substitui ashmem por padrão em Android 10–14. Em um kernel sem `/dev/ashmem`, sem `sys.use_memfd=true` a alocação de ashmem falha. Ativar a propriedade via build é provável como solução, mas não foi testado. | inferência a partir de 5.2 | provável |
| 5.4 | ashmem: `drivers/staging/android/ashmem.c` existe em v5.17 e não existe em v6.12. | https://raw.githubusercontent.com/torvalds/linux/v5.17/drivers/staging/android/ashmem.c ; https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/staging/android/ashmem.c (404) | confirmado |
| 5.5 | DMA-BUF heaps: `drivers/dma-buf/heaps/system_heap.c` existe em v6.12. | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/dma-buf/heaps/system_heap.c | confirmado |
| 5.6 | Transição ION → DMA-BUF heaps: a página oficial diz que "In Android 12, GKI 2.0 replaces the ION allocator with DMA-BUF heaps", e que a página está deprecada (remoção prevista para maio/2026). `libdmabufheap` faz fallback para ION quando o heap DMA-BUF não existe. | https://source.android.com/docs/core/architecture/kernel/dma-buf-heaps | confirmado |
| 5.7 | Versão exata do commit do `ashmem-dev.cpp` que introduziu o `sys.use_memfd`: **não obtido** (histórico de commits não acessível). | — | não verificado |

---

## 6. Android 10 vs. 12/13 com kernel 6.12

| # | Fato | Fonte | Classificação |
|---|---|---|---|
| 6.1 | GKI (kernel ≥5.10 de ACK) é "aarch64 only" segundo source.android.com. Não há GKI para ARMv7. | https://source.android.com/docs/core/architecture/kernel (kernel types) | confirmado |
| 6.2 | "Android 12 features can't be backported to 4.19 kernels." | mesma página | confirmado |
| 6.3 | Tabela de kernels suportados por release: Android 12 → android12-5.10; Android 13 → android13-5.15/5.10; Android 14 → 6.1/5.15; Android 15 → 6.6; Android 16 → 6.12; Android 17 → 6.18. Isso é para GKI (aarch64). | https://source.android.com/docs/core/architecture/kernel/android-common | confirmado |
| 6.4 | Matriz VINTF (compatibility_matrix.*.xml) em android10/android12: **não obtida** (caminhos no espelho aosp-mirror retornaram 404). A verificação de quais versões de kernel cada release aceita fica **não verificada**. | tentativas em raw.githubusercontent.com/aosp-mirror/platform_hardware_interfaces | não verificado |
| 6.5 | Requisito mínimo de kernel por release para dispositivos 32 bits: **não encontrado** nas páginas lidas. | — | não verificado |

**Leitura técnica (provável):**
- Android 10 + 6.12 exige: ashmem (ausente em 6.12, fora da árvore) ou `sys.use_memfd=true` no build; ION no HAL de gralloc (ausente, substituível por DMA-BUF heaps via libdmabufheap no userspace, que ainda pode precisar de patch); e VINTF não verificado. Sem backport, o 6.12 não atende o Android 10 "de fábrica".
- Android 12/13 + 6.12: usa DMA-BUF heaps (já na árvore). O ashmem continua com a mesma ressalva (memfd desligado por padrão). A linha GKI oficial é aarch64, então nenhum release atual tem kernel GKI para ARMv7. Isso não impede o port, mas significa que o port é próprio, sem garantia do Google (CTS/VTS não cobre 32 bits em GKI).

---

## Conclusão final

**Pilha mais viável (provável, baixa confiança):** Android 13 (ou 12) em user-space, com kernel mainline 6.12 corrigido (patch TCON-LCD da série de 2025 ou backport; driver XR829 do Sakura-Pi portado para 6.12; DMA-BUF heaps já presentes), `sys.use_memfd=true` no build em vez de ashmem, GPU via Mesa lima, gralloc/HWC baseado em DRM (minigbm ou gbm_gralloc + drm_hwcomposer, não verificados).

**Por que não Android 10 como primeira opção:** o caminho de kernel do Android 10 depende de ashmem e de ION (ambos ausentes em 6.12), e a matriz VINTF do release não foi verificada. Android 12/13 reduz as dependências de ION (DMA-BUF) e tem o libcutils com memfd, mas exige a mesma configuração de propriedade.

**Ressalva forte:** não há versão de Android com suporte publicado a ARMv7 + Allwinner R40 em mainline. O GloDroid atual lista apenas SoCs 64 bits ativos, e o GKI é aarch64 only. O alvo é um port próprio.

**O que falta:**
1. Matriz VINTF do android10-release e android12/13 (versão de kernel aceita; verificar se 6.12 passa).
2. Commit do `sys.use_memfd` e data de introdução.
3. Driver LCD/TCON: decidir entre a série de 2025 (status de merge em 6.13+ verificar) ou patch próprio; confirmar RGB vs LVDS na matriz de hardware.
4. Mesa lima, minigbm/gbm_gralloc e drm_hwcomposer para Android 12/13 em ARMv7 (não verificado).
5. XR829 em 6.12 (porte do Sakura-Pi ou fifteenhex, sem BT).
6. TVD e PR2000: sem driver aberto encontrado; registrar como lacuna.
7. Escalonar ao arquiteto a escolha de versão de Android. Esta pesquisa não decide compatibilidade.

Decisões para o arquiteto (não tomadas aqui):
- Confirmar se o alvo é Android 13 (provável mais viável) ou manter Android 10 (exige backports de ashmem/ION).
- Aprovar o escopo de port de kernel (TCON-LCD, XR829, DMA-BUF) como trabalho próprio, sem baseline de fornecedor.
