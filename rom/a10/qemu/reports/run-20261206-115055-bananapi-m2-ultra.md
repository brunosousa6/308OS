# Relatorio do laboratorio QEMU R40

> testado em emulador (QEMU bpim2u, boot direto do kernel); NAO valida o U-Boot NWD/boota, DRAM/PMIC/eMMC/display/MCU reais; NAO validado no carro

- Rotulo: `bananapi-m2-ultra` | modo: `direct-kernel` | simulated: true
- QEMU: `QEMU emulator version 10.2.0 (v10.2.0-12105-g0f12d445bd)` | maquina `bpim2u` | RAM `1G`
- **BOOT_OK: SIM** | tempo ate BOOT_OK: 6.39 s | duracao total: 7.16 s | termino: `qemu_saiu_sozinho` (rc=0)
- Kernel: `Linux (none) 6.12.120-dirty #1 SMP Thu Jan  1 00:00:00 UTC 1970 armv7l GNU/Linux`
- CPUs: 4 | MemTotal: 1023588 kB | System RAM: 40000000-7fffffff : System RAM
- Dispositivos de barramento: 99 | drivers: 214 | ligacoes driver->dispositivo: 65 | classes: 45
- dmesg: 283 linhas, 9 com erro/aviso (emulador: varios sao esperados, p.ex. mmc/regulatory)

## Artefatos
- kernel: `C:\308OS\firmware\builds\a10-kernel\zImage` (6590632 B) SHA-256 `6f7740ab3f35e51b37d0b13624997f36d059c9a3a7c6c56495d468ede02014cb`
- dtb: `firmware\builds\a10-kernel\sun8i-r40-bananapi-m2-ultra.dtb` (25419 B) SHA-256 `f3dda6e1a31fbe5a0d365ebeec23d6006ab170a1f20d99c76f7878b3bb2bd19a`
- initramfs: `C:\308OS\rom\a10\qemu\out\initramfs-308os-lab.cpio.gz` (1072759 B) SHA-256 `47e98b42a8f5898c372ff82842a25014fc834b3d7b06b98d399d1a02d776faef`

## Console
- `C:\308OS\rom\a10\qemu\out\console-20261206-115055.log` (905 linhas, 626 com marcador) SHA-256 `5ce5c1e45e265d439487a4761caf6c52a3c9f8adedfab0ef5ca1fdeed3be6b83`

## Problemas no dmesg (amostra)
- `[    1.142310] lima 1c40000.gpu: gpmmu dte write test fail`
- `[    1.223707] lima 1c40000.gpu: probe with driver lima failed with error -5`
- `[    1.455272] dw-apb-uart 1c28c00.serial: Error applying setting, reverse things back`
- `[    1.534129] sun4i-drm display-engine: failed to bind 1ee0000.hdmi (ops 0xc0b5ee98): -19`
- `[    1.542138] sun4i-drm display-engine: adev bind failed: -19`
- `[    1.727640] mmc1: Failed to initialize a non-removable card`
- `[    1.727659] mmc2: Failed to initialize a non-removable card`
- `[    1.871989] platform regulatory.0: Direct firmware load for regulatory.db failed with error -2`
- `[    1.872945] cfg80211: failed to load regulatory.db`
