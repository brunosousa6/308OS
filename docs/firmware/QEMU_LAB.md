# Laboratório QEMU R40 (Marco B) — initramfs de inventário

> **Classificação:** tudo aqui é **testado em emulador** (QEMU 10.2, máquina `bpim2u` = Allwinner R40). **Não** é "validado no carro":
> não passa pelo boot0/U-Boot NWD/`boota`, nem por DRAM/PMIC/eMMC/display/MCU/XR829 reais. Nenhum passo toca a central; nenhum disco é
> anexado ao emulador. Relatórios levam `simulated: true` e `emulator_only: true`.

## 1. Componentes (todos em `rom/a10/qemu/`, exceto onde indicado)

| Arquivo | Função |
|---|---|
| `busybox.recipe` + `build_busybox.sh` | BusyBox **1.36.1** estático ARMv7. Tarball fixado por SHA-256 `b8cc24c9574d809e7279c3be349795c5d5ceb6fdf19ca709f80cde50e47de314` (conferido contra o `.sha256` publicado em busybox.net em 2026-12-06). Cache **fora do Git**: `C:/308OS_ext/busybox/` (binário observado `2c35bc73…ef29`, 1,5 MiB; reprodutibilidade bit a bit **não** afirmada). |
| `mkinitramfs.py` | Gera `out/initramfs-308os-lab.cpio.gz` (cpio newc, gzip mtime 0, entradas ordenadas, uid/gid 0) com `/init`, `/bin/busybox` + symlinks, `/dev/console` e `/dev/null` estáticos. |
| `run_lab.py` | Roda o QEMU, captura o console serial em arquivo, extrai marcadores, gera relatório JSON+MD em `reports/`, compara execuções, sonda memória. |
| `reports/` | Relatórios resumidos (versionáveis). Console bruto, initramfs e boot.img ficam em `out/` (**ignorado pelo Git**). |
| `rom/a10/bootchain/build_poc.py --initramfs` | Embute o initramfs na PoC de `boot.img` (ver §4). |
| `rom/a10/drivers/xr829/bt/` (`make test-arm`) | Testes do inicializador BT do XR829 em ARMv7 sob `qemu-arm` (ver §6). |

## 2. Como rodar

```
# 1) BusyBox (uma vez; WSL Ubuntu; ~1 min)
MSYS_NO_PATHCONV=1 wsl -d Ubuntu -u root -- bash /mnt/c/308OS/rom/a10/qemu/build_busybox.sh
# 2) initramfs
python rom/a10/qemu/mkinitramfs.py
# 3) boot direto do kernel 6.12 (zImage + DTB K2001N de firmware/builds/a10-kernel/)
python rom/a10/qemu/run_lab.py --label k2001n
python rom/a10/qemu/run_lab.py --label bananapi --dtb firmware/builds/a10-kernel/sun8i-r40-bananapi-m2-ultra.dtb
# 4) comparação
python rom/a10/qemu/run_lab.py --compare rom/a10/qemu/reports/run-A.json rom/a10/qemu/reports/run-B.json   # rc 0 = idênticas, 1 = diferem
# 5) memória aceita pelo bpim2u
python rom/a10/qemu/run_lab.py --probe-memory
# 6) PoC de boot.img com o initramfs (usa OS308_LAB_DIRS porque o pathguard só permite firmware/, lab/, diagnostics/ e temp)
$env:OS308_LAB_DIRS="C:\308OS\rom\a10\qemu\out"     # PowerShell (cmd: set OS308_LAB_DIRS=...; bash: export ...)
python rom/a10/bootchain/build_poc.py --zimage firmware/builds/a10-kernel/zImage --dtb firmware/builds/a10-kernel/sun8i-t3-k2001n.dtb --initramfs rom/a10/qemu/out/initramfs-308os-lab.cpio.gz --out rom/a10/qemu/out/boot_poc_lab.img --footprint 0x1038ad0
python rom/a10/qemu/run_lab.py --label bootimg-poc --bootimg rom/a10/qemu/out/boot_poc_lab.img
```

Detalhes do `run_lab`: argumentos do QEMU em **lista** (caminhos com espaço), `-display none -monitor none -nic none -no-reboot`, console
`-serial file:…`, sem `-drive`/`-sd`/rede. `--timeout` (padrão 120 s) e `--grace` (8 s após `BOOT_OK`): se o QEMU não sair sozinho, o processo é
terminado (e morto se preciso); o relatório registra `qemu_saiu_sozinho`, `encerrado_apos_BOOT_OK` ou `timeout`. Variável `QEMU_SYSTEM_ARM` troca o binário.

### O `/init` (somente leitura do hardware emulado)
Monta **apenas** `proc`, `sysfs`, `devtmpfs`, `tmpfs` (os testes recusam qualquer outro `mount -t`, dispositivo de bloco, `dd`, `mkfs`, `remount`,
escrita fora de `/proc/sys/kernel/printk` e `/dev/null`). Imprime `@@308OS:<chave>:<valor>` (uma linha por linha de conteúdo): `uname`, `cmdline`, `cpuinfo`,
`cpu_count`, `memtotal_kb`, `meminfo`, `iomem`, `interrupts`, `mounts`, `devices`, `partitions`, `bus_device`, `bus_driver`, `driver_bound`
(drivers com dispositivo ligado), `class`, `dmesg_lines`, `dmesg_problems`, `dmesg_problem`, `dmesg_key`, e termina com `@@308OS:BOOT_OK` + `poweroff -f`.
O parser tolera `\r`, ruído de kernel antes do marcador na mesma linha e linhas sem marcador.

## 3. Resultado real (2026-12-06, QEMU 10.2.0, Windows)

Boot direto (`-kernel zImage -dtb sun8i-t3-k2001n.dtb -initrd initramfs`, `-m 1G`): **BOOT_OK = SIM**, em **8,5 s** (total 9,1 s); o `poweroff -f`
funcionou (`reboot: Power down`) e o QEMU saiu sozinho (rc 0). Marcadores principais (relatório `reports/run-20261206-115046-k2001n.md`):

```
@@308OS:BOOT_START
@@308OS:uname:Linux (none) 6.12.120-dirty #1 SMP Thu Jan  1 00:00:00 UTC 1970 armv7l GNU/Linux
@@308OS:cpu_count:4
@@308OS:memtotal_kb:1023580
@@308OS:iomem:40000000-7fffffff : System RAM
@@308OS:dmesg_key:[    0.000000] OF: fdt: Machine model: Peugeot 308 K2001N (NWD) - 308 OS
@@308OS:dmesg_key:[    2.728540] Run /init as init process
@@308OS:BOOT_OK
```
103 dispositivos de barramento, 214 drivers registrados, 70 ligações driver→dispositivo, 45 classes; 9 linhas de erro/aviso no dmesg, todas esperadas
no emulador (`mmc0/mmc2: Failed to initialize a non-removable card`, `lima … gpmmu dte write test fail`, `Error applying setting` nas UARTs/TCON,
`regulatory.db`). Nenhum dispositivo de bloco visível (`/proc/partitions` vazio).

**Comparação DTB K2001N × `sun8i-r40-bananapi-m2-ultra`** (`reports/compare-…md`, ambos BOOT_OK): diferem em dispositivos (103 × 99; a K2001N tem
UARTs 1/2/4 `1c28400/1c28800/1c29000`, I2C 1–3, `1c71000.lcd-controller`, `panel`, `i2c:2-005d`; a BPI-M2U tem Ethernet `1c50000`, SATA, HDMI, IR, LEDs…) —
isto compara **DTBs no emulador**, não hardware.

**boot.img da PoC** (`build_poc --initramfs`, `verify_bootimg` OK; achado `INFO atag-fallback` pré-existente): `run_lab --bootimg` extrai zImage+DTB anexado e o
ramdisk e carrega o ramdisk **em 0x43000000** (`-device loader,…,force-raw=on`, o `ramdisk_addr` do cabeçalho; o `-initrd` do QEMU escolhe o próprio endereço — **provável**, não medido).
Resultado: BOOT_OK em 6,0 s; `Machine model` K2001N, bootargs **vindos do DTB anexado** (`rdinit=/init …`), initrd lido de `linux,initrd-start`. Diferenças em relação ao
modo direto: 1 CPU e o `poweroff -f` não encerrou o QEMU (causa **provável, não verificada**: nesse modo o QEMU não injeta o nó PSCI no DTB, então não há CPUs secundárias nem power-off por PSCI; no modo `-dtb` ele injeta) — o processo foi terminado após a folga de 8 s. Para caber nos 1 GiB do
`bpim2u`, o campo `reg` do nó `memory` do DTB (2 GiB da central) é ajustado **só na cópia de laboratório** e isso é registrado no relatório.

## 4. Memória: bpim2u × central

A central tem **2 GiB** (DTS: `reg = <0x40000000 0x80000000>`). O `bpim2u` do QEMU recusa isso. Sondagem (`reports/memory-probe.json`):

| `-m` | resultado |
|---|---|
| 256M, 512M, **1G** | aceito |
| 768M, 1536M, 2G, 4G | recusado: `allwinner_r40_dramc_realize: ram-size 2048 MiB is not supported` (idem para os demais) |

**Máximo aceito: 1 GiB** (a DRAMC emulada só aceita 256 MiB / 512 MiB / 1 GiB). Com `-dtb` o QEMU reescreve o nó `/memory`; no modo `--bootimg` o ajuste é feito
na cópia. Comportamentos dependentes de >1 GiB (CMA, zonas, DRAM real, endereços altos) **não** são cobertos.

## 5. Limitações (não resolvidas aqui — só registradas)

- **Não valida o U-Boot NWD.** Boot direto do kernel; `boota`, `kernel_addr` 0x42000000 e o carregamento pelo U-Boot continuam **não verificados em hardware**. No modo `--bootimg` o QEMU
  coloca o zImage na sua própria convenção; só o endereço do ramdisk e o DTB anexado são exercitados.
- **boot0 trava em AVS/CCU** (§7 de `BOOTCHAIN_PRESERVATION.md`: `a10_pit_read: Bad offset 0x84`, `allwinner_r40_ccu_write: unimplemented`): o emulador não implementa esses registradores. Registrado,
  **não emulado** nesta tarefa; a cadeia BootROM → boot0 → TOC1 não é exercitada.
- Sem eMMC/NAND reais, sem PMIC (AXP), sem display/GPU funcional (`lima` falha), sem Wi-Fi/BT XR829, sem MCU/CAN. Relógios/regulador: `clk_ignore_unused regulator_ignore_unused`.
- Tempos (`8,5 s`) são do emulador no PC de desenvolvimento, não do carro.

## 6. XR829 BT sob `qemu-arm` (qemu-user)

`make -C rom/a10/drivers/xr829/bt test-arm` (compila `tests/test_btinit.c` para ARMv7 estático e roda com `qemu-arm`): **194 verificações, 0 falhas**, também no host x86 e com
ASan+UBSan; `xr829_btinit --selftest` sob `qemu-arm` = `OK (estado final DONE)`. Tudo contra o **chip simulado** (modelo `xr829_fakechip`, PTY); a CLI só aceita `/dev/pts/*`. Foram
acrescentados casos de fragmentação, checksum por fase, falha/incompatibilidade de baud e **cancelamento** (nova API `cfg->cancel`, `XR_E_CANCELLED`, mudança de API a
revisar pelo arquiteto; a CLI ainda não liga SIGINT a ela). Detalhes em `docs/research/XR829_BT_INIT.md` §5.

## 7. Testes

`python -m unittest discover -s tests -p "test_*qemu*"` → 23 testes (estrutura cpio, extração do boot.img e ajuste de memória do DTB, `/init` 0755, nenhum mount não-pseudo/bloco, parser com console sintético, comparação, relatório,
`build_poc --initramfs`). Suíte completa: 439 OK (2 skipped pré-existentes). Os testes não precisam de QEMU nem de BusyBox.
