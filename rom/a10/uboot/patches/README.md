# Patches do U-Boot K2001N

Nenhum patch no código-fonte do U-Boot v2026.10 foi necessário: a placa entra como arquivos novos
(`../configs/k2001n_defconfig`, `../configs/k2001n_ddr3_defconfig`, `../dts/sun8i-t3-k2001n.dts`), copiados para a árvore
por `../build_uboot.sh` e removidos ao sair. O script aplica automaticamente qualquer `*.patch` colocado aqui
(idempotente, revertido ao sair).

Se `lpddr3_stock.c` precisar de ajuste para o R40/K2001N, ele entra aqui como `0001-*.patch`, **somente por decisão do arquiteto**
(ver `docs/firmware/UBOOT_DRAM_TRANSLATION.md`).
