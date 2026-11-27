# BSP_RESEARCH — Board Support Package Allwinner T3/R40

Classificação: ✅ confirmado · 🟡 provável · ⚪ não verificado

## Fontes
- Allwinner T3 Datasheet V1.6: https://linux-sunxi.org/images/a/ab/Allwinner_T3_Datasheet_V1.6_cleaned.pdf
- Estrutura "lichee" (u-boot + linux + toolchain + build.sh): https://github.com/joek85/lichee; manual lichee A64 (mesma organização): https://dl.linux-sunxi.org/A64/
- Banana Pi M2U (R40): https://wiki.banana-pi.org/Banana_Pi_BPI-M2U — Android 6.0.1 oficial; fontes com kernel 3.10; Ubuntu BSP 3.4/3.10
- Org GitHub `lindenis-org` (BSP sun8i, citado no tópico GitHub `sun8i`): https://www.github.com/topics/sun8i

## Conclusões
| Item | Classe | Detalhe |
|---|---|---|
| BSP Android da Allwinner para T3/R40 usa **kernel 3.10** (lichee) | 🟡 | BPI-M2U e padrão da geração; confirmar com `uname -r` na central |
| SDK Android mais recente da Allwinner para T3 = **7.1** | 🟡 | Nenhum SDK 8.1+ para T3/R40 encontrado; nosso firmware 2023 ainda é 7.1.1 |
| Blobs proprietários: Mali-400 (`libGLES_mali.so`), CedarX (vídeo), HWC `hwcomposer.sun8iw11p1.so`, audio HAL, XR829 | 🟡 | Padrão Allwinner; lista real virá de `05_collect_vendor_files.ps1` |
| Código-fonte do kernel da NWD publicado (GPL) | ⚪ / provavelmente **não** | Pedido GPL ao fabricante é uma opção (sem custo, mas exige contato externo — pedir autorização) |
| `sys_config.fex` / `script.bin` define pinos, tela, PMIC | ✅ (padrão BSP Allwinner 3.x) | Extrair da central (partição de boot ou `/proc`/debugfs) |

## Pendências
- Encontrar um tarball de SDK T3 Android 7.1 com licença redistribuível (para recompilar kernel 3.10 com nossos patches).
- Confirmar versões de blobs Mali (r5p0/r6p2?) — define o teto de Android usável com o BSP.
