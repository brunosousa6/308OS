"""Gerador do initramfs do laboratorio QEMU R40 (308 OS) -- OFFLINE, so stdlib.

Produz um cpio "newc" comprimido (gzip, mtime 0, entradas ordenadas => deterministico dado o mesmo BusyBox) com:
  /init (script `#!/bin/busybox sh`), /bin/busybox ARMv7 estatico + symlinks de applets, /dev/console e /dev/null estaticos.
O /init so monta proc, sysfs, devtmpfs e tmpfs (pseudo-sistemas; NUNCA bloco, NUNCA escrita em armazenamento),
roda um inventario somente-leitura imprimindo `@@308OS:<chave>:<valor>` e termina com `@@308OS:BOOT_OK` + `poweroff -f`.

Uso: python rom/a10/qemu/mkinitramfs.py [--busybox C:/308OS_ext/busybox/busybox-1.36.1-armv7-static] [--out rom/a10/qemu/out/initramfs-308os-lab.cpio.gz]
Resultado de laboratorio: "testado em emulador" != "validado no carro".
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
DEFAULT_BUSYBOX = Path("C:/308OS_ext/busybox/busybox-1.36.1-armv7-static")
DEFAULT_OUT = HERE / "out" / "initramfs-308os-lab.cpio.gz"
MARK = "@@308OS"

# Applets ligados por symlink (o resto do BusyBox existe no binario mas nao e exposto).
APPLETS = ("sh", "ash", "cat", "cut", "dmesg", "grep", "head", "ls", "mount", "mkdir", "poweroff", "halt", "reboot",
           "readlink", "sed", "sleep", "sort", "sync", "tail", "tr", "uname", "wc")

S_DIR, S_REG, S_LNK, S_CHR = 0o040000, 0o100000, 0o120000, 0o020000

# Fonte do /init. Regras (verificadas por tests/test_qemu_lab.py): so `mount -t` em {proc,sysfs,devtmpfs,tmpfs}; nenhum
# acesso a dispositivo de bloco; nenhum dd/mkfs/fsck/remount; nenhuma escrita fora de /tmp (tmpfs) e dos pseudo-arquivos
# /proc/sys/kernel/printk. Cada linha de conteudo e prefixada (multilinha seguro de parsear).
INIT_SCRIPT = r'''#!/bin/busybox sh
# 308 OS -- /init do laboratorio QEMU R40. Somente leitura do hardware emulado. Nao monta bloco.
export PATH=/bin
M="@@308OS"
emit() { echo "$M:$1:$2"; }
emit_file() { # chave arquivo [max_linhas]
    f="$2"; n="${3:-100000}"
    [ -r "$f" ] || { emit "$1_error" "ilegivel:$f"; return; }
    head -n "$n" "$f" | while IFS= read -r l; do echo "$M:$1:$l"; done
}

mount -t proc proc /proc
mount -t sysfs sysfs /sys
mount -t devtmpfs devtmpfs /dev
mount -t tmpfs tmpfs /tmp
echo 1 > /proc/sys/kernel/printk 2>/dev/null

echo "$M:BOOT_START"
emit lab_version "1"
emit uname "$(uname -a)"
emit uname_machine "$(uname -m)"
emit uname_release "$(uname -r)"
emit_file cmdline /proc/cmdline
emit_file cpuinfo /proc/cpuinfo
emit cpu_count "$(grep -c '^processor' /proc/cpuinfo)"
emit memtotal_kb "$(grep '^MemTotal:' /proc/meminfo | tr -s ' ' | cut -d' ' -f2)"
emit_file meminfo /proc/meminfo 8
emit_file iomem /proc/iomem
emit_file interrupts /proc/interrupts
emit_file mounts /proc/mounts
emit_file devices /proc/devices
emit_file partitions /proc/partitions
for b in /sys/bus/*; do
    [ -d "$b" ] || continue
    bn="${b##*/}"
    for d in "$b"/devices/*; do
        [ -e "$d" ] || continue
        emit bus_device "$bn:${d##*/}"
    done
    for drv in "$b"/drivers/*; do
        [ -d "$drv" ] || continue
        dn="${drv##*/}"
        emit bus_driver "$bn:$dn"
        for x in "$drv"/*; do
            [ -L "$x" ] || continue
            xn="${x##*/}"
            [ "$xn" = module ] && continue
            emit driver_bound "$bn:$dn:$xn"
        done
    done
done
for c in /sys/class/*; do
    [ -d "$c" ] || continue
    emit class "${c##*/}:$(ls "$c" | wc -l)"
done
emit dmesg_lines "$(dmesg | wc -l)"
emit dmesg_problems "$(dmesg | grep -ciE 'error|fail|warn|unhandled|bad offset')"
dmesg | grep -iE 'error|fail|warn|unhandled' | head -n 40 | while IFS= read -r l; do echo "$M:dmesg_problem:$l"; done
dmesg | grep -E 'Linux version|Machine model|Kernel command line|Memory: |Run /init' | head -n 8 | while IFS= read -r l; do echo "$M:dmesg_key:$l"; done
echo "$M:BOOT_OK"
sync
poweroff -f
# Se o poweroff nao encerrar a maquina (pm_power_off ausente no emulado), nao sair do init (evita panic) e aguardar o laboratorio.
while :; do sleep 1; done
'''


class InitramfsError(ValueError):
    pass


def cpio_newc(entries: list[dict]) -> bytes:
    """Serializa entradas newc (070701). entry = {name, mode, data(bytes), rdev=(maj,min), nlink}. Ordem preservada, uid/gid/mtime = 0."""
    out = bytearray()
    for i, e in enumerate(entries + [{"name": "TRAILER!!!", "mode": 0, "data": b""}], 1):
        nm = e["name"].encode() + b"\0"
        data = e.get("data", b"")
        maj, mnr = e.get("rdev", (0, 0))
        fields = (i, e["mode"], 0, 0, e.get("nlink", 1), 0, len(data), 0, 0, maj, mnr, len(nm), 0)
        out += b"070701" + b"".join(b"%08X" % v for v in fields) + nm
        out += b"\0" * (-len(out) % 4) + data
        out += b"\0" * (-len(out) % 4)
    return bytes(out)


def parse_cpio_newc(b: bytes) -> list[dict]:
    """Le um cpio newc (usado pelos testes e pela verificacao pos-geracao)."""
    out, o = [], 0
    while True:
        if b[o:o + 6] != b"070701":
            raise InitramfsError("magic cpio invalido em %d" % o)
        f = [int(b[o + 6 + 8 * k:o + 14 + 8 * k], 16) for k in range(13)]
        ino, mode, uid, gid, nlink, mtime, size, _dmaj, _dmin, rmaj, rmin, nsz, _chk = f
        o += 110
        name = b[o:o + nsz - 1].decode()
        o += nsz
        o += -o % 4
        data = b[o:o + size]
        o += size
        o += -o % 4
        if name == "TRAILER!!!":
            return out
        out.append({"name": name, "mode": mode, "uid": uid, "gid": gid, "nlink": nlink, "mtime": mtime, "data": data, "rdev": (rmaj, rmin)})


def check_busybox_elf(b: bytes) -> None:
    """O BusyBox precisa ser ELF32 little-endian ARM (e_machine 40); recusa qualquer outra coisa."""
    if len(b) < 20 or b[:4] != b"\x7fELF":
        raise InitramfsError("BusyBox nao e ELF")
    if b[4] != 1 or b[5] != 1:
        raise InitramfsError("BusyBox nao e ELF32 little-endian")
    if int.from_bytes(b[18:20], "little") != 40:
        raise InitramfsError("BusyBox nao e ARM (e_machine != 40)")


def build_entries(busybox: bytes, init_script: str = INIT_SCRIPT) -> list[dict]:
    check_busybox_elf(busybox)
    ents: list[dict] = []
    for d, m in (("bin", 0o755), ("dev", 0o755), ("etc", 0o755), ("proc", 0o555), ("root", 0o700), ("sys", 0o555), ("tmp", 0o1777)):
        ents.append({"name": d, "mode": S_DIR | m, "nlink": 2})
    ents.append({"name": "dev/console", "mode": S_CHR | 0o600, "rdev": (5, 1)})
    ents.append({"name": "dev/null", "mode": S_CHR | 0o666, "rdev": (1, 3)})
    ents.append({"name": "bin/busybox", "mode": S_REG | 0o755, "data": busybox})
    for a in sorted(APPLETS):
        ents.append({"name": "bin/" + a, "mode": S_LNK | 0o777, "data": b"busybox"})
    ents.append({"name": "init", "mode": S_REG | 0o755, "data": init_script.encode()})
    return ents


def build_initramfs(busybox: bytes, init_script: str = INIT_SCRIPT) -> bytes:
    """Devolve o initramfs gzip (deterministico: mtime 0 no gzip e nas entradas)."""
    return gzip.compress(cpio_newc(build_entries(busybox, init_script)), compresslevel=9, mtime=0)


def check_gzip_cpio(blob: bytes) -> None:
    """Valida que `blob` e gzip (1f8b) contendo cpio newc (070701); usado por build_poc --initramfs."""
    if blob[:2] != b"\x1f\x8b":
        raise InitramfsError("initramfs nao e gzip (magic 1f8b ausente)")
    raw = gzip.decompress(blob)
    if raw[:6] != b"070701":
        raise InitramfsError("initramfs descomprimido nao e cpio newc (070701)")
    names = {e["name"] for e in parse_cpio_newc(raw)}
    if "init" not in names:
        raise InitramfsError("initramfs sem /init")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--busybox", default=str(DEFAULT_BUSYBOX))
    ap.add_argument("--out", default=str(DEFAULT_OUT))
    a = ap.parse_args(argv)
    bb_path = Path(a.busybox)
    if not bb_path.is_file():
        print("ERRO: BusyBox ausente: %s (rode rom/a10/qemu/build_busybox.sh no WSL)" % bb_path, file=sys.stderr)
        return 2
    bb = bb_path.read_bytes()
    sha_file = Path(str(bb_path) + ".sha256")
    bb_sha = hashlib.sha256(bb).hexdigest()
    if sha_file.is_file() and sha_file.read_text().split()[:1] != [bb_sha]:
        print("ERRO: SHA-256 do BusyBox difere de %s" % sha_file, file=sys.stderr)
        return 3
    blob = build_initramfs(bb)
    check_gzip_cpio(blob)
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(blob)
    info = {"out": str(out), "bytes": len(blob), "sha256": hashlib.sha256(blob).hexdigest(), "busybox_sha256": bb_sha,
            "entries": [e["name"] for e in parse_cpio_newc(gzip.decompress(blob))]}
    out.with_suffix(out.suffix + ".json").write_text(json.dumps(info, indent=1), encoding="utf-8")
    print(json.dumps({k: info[k] for k in ("out", "bytes", "sha256", "busybox_sha256")}, indent=1))
    return 0


if __name__ == "__main__":
    sys.exit(main())
