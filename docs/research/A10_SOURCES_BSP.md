# Fontes públicas de BSP/código para a central T3 (sun8iw11p1 / R40) — K2001N

- Data de acesso: 2026-11-30
- Escopo: pesquisa offline na internet. Nada foi baixado (sem firmware, sem APK, sem dump). Nenhuma ferramenta executou código de terceiros. Nenhum comando ADB foi executado contra a central.
- Ferramentas: WebSearch e leitura de páginas GitHub via ctx_index. A API do GitHub retornou 403 e não foi usada. Não há Bash disponível neste agente.
- Descartado: `edx.ipeindia.org` (spam de SEO sobre firmware K2001N), conforme regra do projeto. Resumos gerados por modelo nos resultados de busca não foram tratados como fato sem abrir a fonte.

Legenda: **confirmado** = visto na página-fonte; **provável** = fonte secundária ou indireta; **não verificado** = só aparece em resumo de busca ou não foi encontrado.

## Tabela priorizada (mais útil primeiro)

| # | Fonte (URL) | O que contém | Licença | Prova de sun8iw11p1 / 3.10 | Classificação |
|---|---|---|---|---|---|
| 1 | https://github.com/tinalinux/manifest/blob/r40-v1.y/r40/v1.y.xml | Manifesto oficial Tina Linux para R40 (branch `r40-v1.y`). Lista os projetos `lichee/linux-3.10`, `lichee/brandy`, `prebuilt`, `toolchain`, `target`, `package`, `scripts`, `tools`, `docs` | não verificado (manifesto) | Confirmado que o manifesto aponta para `lichee/linux-3.10`. Relação com o T3 ainda não verificada | **confirmado** (existência e conteúdo do manifesto) |
| 2 | https://github.com/tinalinux/linux-3.10/tree/r40-v1.y | Árvore Linux 3.10 da Tina (branch `r40-v1.y`, histórico com 2 commits; repositório com 26 stars). Contém `arch/`, `drivers/`, `modules/gpu`, `build.sh`, `COPYING` | Kernel = GPL-2.0 (o COPYING é do kernel Linux) | Branch existe e é a árvore 3.10 do R40. Não foi possível ver `arch/arm/boot/dts/sun8iw11p1*` nem `drivers/net/wireless/xr829` nas páginas indexadas. Versão exata (3.10.65?) **não verificada** | **confirmado** (repo/branch); conteúdo sun8iw11 e XR829 **não verificado** |
| 3 | https://github.com/tinalinux/brandy/blob/r40-v1.y/SUNXI_README | Código do bootloader (brandy) da Tina para R40, branch `r40-v1.y` | não verificado | Repositório existe; "sun8iw11" não apareceu na página indexada | **confirmado** (existência); conteúdo **não verificado** |
| 4 | https://github.com/BPI-SINOVOIP/BPI-M2U-bsp | BSP da Banana Pi BPI-M2 Ultra (R40) e BPI-M2 Berry (V40): `linux-sunxi/`, `u-boot-sunxi/`, `sunxi-pack/`, `build.sh`. README: "u-boot 2014.7 & Kernel 3.10.108" | não verificado (página sem licença indexada) | Caminhos confirmados nos resultados: `linux-sunxi/arch/arm/boot/dts/sun8iw11p1.dtsi`, `sun8iw11p1-pinctrl.dtsi`, `linux-sunxi/drivers/video/sunxi/disp2/tv/de_tve_sun8iw11.c`, `u-boot-sunxi/arch/arm/cpu/armv7/sun8iw11p1`. `configure` diz `sun8iw11p1` e kernel "3.10.108-BPI-M2U-Kernel" | **confirmado** (arquivos e kernel 3.10.108). Kernel 3.10.65 **não confirmado** |
| 5 | https://github.com/nak1li/t3-headunit-root | Relato técnico de uma central T3 real: SoC `Allwinner T3 (sun8iw11p1)`, Android 4.4.2, kernel `Linux 3.10.65 (Allwinner BSP, 2017-09)`, build `t3_p1-eng 4.4.2 KOT49H 20171014 test-keys`, `ro.secure=0`, SELinux Disabled. **Contém exploit e cadeia de root.** | MIT | Mesmo SoC; kernel 3.10.65 e build de um único aparelho | **provável** (uma unidade, relato de terceiro). **Não usar o código de exploit.** Só como referência de identificação do kernel; escalar ao arquiteto (ver seção de segurança) |
| 6 | https://github.com/Sakura-Pi/Xradio-XR829 (fork de YuzukiHD/Xradio-XR829) | Driver XR829 (WLAN + pasta `firmware/`), README: testado em `sunxi 5.15.93` num H3: "WLAN works, but BT doesn't" | GPL-2.0 | Chip XR829 apenas. Sem relação com T3 | **confirmado** (driver existe). Compatibilidade com T3: **não verificado**. Não baixar a pasta `firmware/` (binário) |
| 7 | https://github.com/CamberLoid/xr829 | Driver XR829 para kernel mainline ("WIP, Stalled"), pastas `include/`, `umac/`, `wlan/`, `Kconfig`, `Makefile` | GPL-2.0 | Base de SDK D1 5.4.61 segundo resumo de busca (**não verificado**) | **confirmado** (repo, status WIP) |
| 8 | Tina-Linux/tina-d1x-linux-5.4 `drivers/net/wireless/xr829` (citado em resumo de busca) | Driver XR829 do SDK Tina D1 | não verificado | **Não foi possível abrir** (página retornou 404 via ctx_index) | **não verificado** |
| 9 | https://github.com/Icenowy/xradio e https://github.com/fifteenhex/xradio | Port mainline do driver XRadio, voltado a XR819 (não XR829) | não verificado | XR819, não XR829 | **confirmado** (escopo XR819) |
| 10 | https://docs.myzr.com.cn/docs/MYZR-%E5%85%A8%E5%BF%97%E7%B3%BB%E5%88%97/MYZR-A40I-EK204/MYZR-A40I-EK204%20android%20%E7%BC%96%E8%AF%91%E5%8F%82%E8%80%83%E6%89%8B%E5%86%8C.html | Manual de build Android do A40i (MYZR): `lichee/tools/pack/sun8iw11p1_androidm_a40-myzr_uart0.img`, boot logo BMP 1024×600 24 bits | não verificado | Nome do pacote cita `sun8iw11p1` | **provável** (manual de fornecedor, só texto; sem código) |
| 11 | https://forum.xda-developers.com/t/android-10-k2001q-t3-head-unit-update.4383535/post-86286823 | Post sobre atualização K2001Q (Android 10); diz que trocar a versão do Android só por arquivo `.img` e que a atualização pode não funcionar em outros K2001 | não verificado | Sem fonte de código | **provável** (relato de usuário, não verificado) |
| 12 | https://github.com/DeciHD/allwinner_docs | Coleção de documentos Allwinner (datasheets/SDK docs) | não verificado | Não aberto | **não verificado** (lead) |
| 13 | https://github.com/linux-sunxi/linux-sunxi (branch `experimental/sunxi-3.10`) | Kernel 3.10 comunitário, sunxi antigo (sun3i–sun7i na descrição) | GPL-2.0 (kernel) | Não cobre sun8iw11p1 pela descrição | **provável** (referência de 3.10, sem T3) |
| 14 | https://github.com/AMSVA011002/android_auto | App de central com hardware "Allwinner sun8iw11p1, Cortex-A7 1.2 GHz, Mali-400 MP" | não verificado | Relato de app, sem driver | **provável** (uso marginal) |
| 15 | https://github.com/SoCXin/H6 | Repositório H6 com um arquivo `sun8iw11p1.dtsi` | não verificado | H6 é outro SoC (sun50iw6). Mistura de nomes; baixa confiança | **não verificado**, baixa prioridade |

## PR2000 (câmera de ré, AHD)

- Driver Linux ou BSP para PR2000 **não encontrado** em nenhuma fonte pública (confirmado por ausência nas buscas).
- Datasheet PR2000 Rev 0.32 (14/06/2017), marcado como Confidential, hospedado no community NXP: https://community.nxp.com/pwmxy87654/attachments/pwmxy87654/imx-processors/204757/1/PR2000%20Datasheet%20V0.32%20June%2014,%202017.pdf (**provável**, origem e permissão de redistribuição não verificadas). Não baixado.
- Quectel (módulo PR2000K) disse não ter driver: https://forums.quectel.com/t/reference-pr2000k-mipi-camera-document/44355 (**confirmado**, outro módulo).
- Bootlin (sun6i/A83T CSI-2, V3 ISP) não lista PR2000: https://bootlin.com/blog/tag/allwinner/ (**confirmado**). Usar só como referência de arquitetura do CSI, não como driver.

## XR829 — ID SDIO 0A9E:2282

- **Não verificado.** Nenhuma das fontes abertas (CamberLoid, Sakura-Pi, Tina) mostrou o ID na página indexada. Não aceitar o ID como fato até checar a tabela de IDs (`sdio.c` ou `module` device table) no código aberto ou medi-lo na central em fase online (com autorização).

## K2001N / firmware

- Nenhum firmware K2001N foi localizado em fonte confiável. Resultados `edx.ipeindia.org` foram descartados (spam).
- Resumo de busca citou um anúncio "K2001N_NWD_S217953 (Oct 2024)" em CarpodGo. URL não capturada, **não verificado**. É build diferente do `S212101` da central. Não baixar.
- Nenhum `sys_config.fex` ou DTS de K2001N/T3 foi encontrado publicamente. Um fórum (4PDA/drive2) cita o T3 mas sem arquivos.

## Como usar no projeto

1. **Base de referência de DTS e de display**: usar `BPI-M2U-bsp/linux-sunxi/arch/arm/boot/dts/sun8iw11p1.dtsi` e `sun8iw11p1-pinctrl.dtsi` como comparação de nomes de nós e de pinctrl. Não copiar valores como se fossem da placa K2001N. Painel 1024×600 deve vir da leitura da própria central (fase online, com autorização).
2. **Candidato a árvore de kernel 3.10**: `tinalinux/linux-3.10@r40-v1.y` (fonte oficial Tina para R40) é a melhor base para comparar com o kernel BSP 3.10.65 da central. Antes de usar, confirmar a versão exata e se há `sun8iw11p1` nos configs.
3. **Driver XR829**: os repositórios GPL (Sakura-Pi, CamberLoid) servem para estudo de estrutura, não como garantia de compatibilidade. Não há prova de funcionamento no T3 nem de BT. Ignorar as pastas de firmware binário.
4. **Pipeline de build**: usar o fluxo do manual MYZR A40i (`sun8iw11p1_androidm_a40-myzr_uart0.img`) só como referência textual. Nada disso deve ser executado contra a central.
5. **Segurança**: `nak1li/t3-headunit-root` descreve uma cadeia de exploit para root (backdoor de `/dev/tw` e Dirty COW) em T3 com kernel 3.10.65. Essa informação é relevante para o risco de segurança da central, mas não deve ser reproduzida nem executada. Encaminhar ao arquiteto.
6. **Licenças**: código GPL-2.0 pode ser usado como referência de estudo. Qualquer trecho copiado exige avaliação de licença pelo arquiteto. Nunca usar binário de firmware dos repositórios.

## Decisões para o arquiteto

- Autorizar (ou não) a leitura do branch `tinalinux/linux-3.10@r40-v1.y` para comparação de DTS/defconfig com o kernel 3.10.65 da central (abrir a árvore sem clonar, ou clonar em pasta separada, se permitido).
- Definir o tratamento do relato de exploit (`nak1li`) e da datasheet do PR2000 hospedada por terceiro (permissão de uso).
- Confirmar que o ID SDIO 0A9E:2282 só será validado com medição na central em fase online.

## Lacunas

- Não foi possível confirmar se `tinalinux/linux-3.10` contém configs `sun8iw11p1` ou o driver XR829. Verificação de 2026-11-30: as listagens `tree/r40-v1.y/drivers/net/wireless` e `tree/r40-v1.y/arch/arm/boot/dts` foram indexadas e não exibiram `xr829`, `xradio`, `sun8iw11p1` nem `r40` nos nomes listados. A listagem de `dts` é parcial. Resultado: **não verificado**, sem prova de presença nem de ausência.
- Não foi possível abrir a API do GitHub (403) nem o repositório `Tina-Linux/tina-d1x-linux-5.4` (404).
- Não há fonte pública de `sys_config.fex` para T3 ou K2001N.
