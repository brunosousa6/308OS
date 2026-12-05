# rom/a10/drivers/xr829 — XR829 (Wi-Fi SDIO 0x0a9e:0x2282 + Bluetooth UART1)

**COMPILADO, NÃO VALIDADO NA PLACA.** Fase offline: nada aqui fala com a central. Documentação: `docs/firmware/XR829_PORT.md` (Wi-Fi) e
`docs/research/XR829_BT_INIT.md` (Bluetooth). Matriz: `docs/firmware/DRIVER_PORT_MATRIX.md`.

```
wifi/   SOURCE.pin (repo+commit+hash da árvore), patches/0001..0010, build.sh, fw_check.sh, fw_expected.sha256
bt/     xr829_btinit.{c,h} (máquina de estados, builders BROM, parser HCI), xr829_fakechip.{c,h} (chip SIMULADO),
        xr829_fdio.{c,h} (PTY; recusa UART real), xr829_btinit_main.c (CLI), tests/, Makefile
```

## Wi-Fi

`bash wifi/build.sh` (WSL, toolchain `arm-linux-gnueabihf-`, kernel 6.12.120 de `rom/a10/kernel/build_kernel.sh`): baixa o tarball do commit
fixado, confere o hash da árvore (fatal se diferir), aplica os 10 patches, compila `xr829.ko` e confere ELF ARM, vermagic e alias.
Artefatos em `C:/308OS/firmware/builds/a10-bench-20261205/xr829/` (fora do Git). Variáveis: `KSRC`, `KREF`, `KOUT`, `WORK`, `DEST`.
Firmware: `bash wifi/fw_check.sh [--src DIR] [--stage DIR]` (só hashes no Git; blobs nunca).

## Bluetooth (bancada)

```
make -C bt test        # host x86, -Wall -Wextra -Werror, chip simulado: 136 verificações
make -C bt test-asan   # idem com ASan/UBSan
make -C bt arm         # ARMv7 estático (arm-linux-gnueabihf-gcc); não executado (sem qemu-user)
make -C bt selftest    # PTY + chip simulado; aceita --fw ARQ (firmware vai SÓ ao modelo)
```

A CLI só abre `/dev/pts/N`. Falar com a UART real exige compilar com `-DXR829_ALLOW_REAL_UART` (nenhum alvo faz isso) e um ADR.

## Regras

Blobs de firmware, `.ko`, binários e `build/` ficam fora do Git. GPIOs do exemplo H3 não valem. Nós de DT elétricos: sempre `disabled`.
