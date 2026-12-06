"""PoC OFFLINE (caminho A do BOOTCHAIN_PRESERVATION.md): boot.img de teste = zImage 6.12 + DTB K2001N anexado + initramfs inerte.

Nao grava dispositivo: so escreve UM arquivo de laboratorio (pathguard). Insumos (fora do Git): zImage, DTB e `init` ELF ARM estatico inerte.
Uso: python rom/a10/bootchain/build_poc.py --zimage Z --dtb D (--init I | --initramfs R) --out SAIDA [--footprint 0x1038ad0]
  --init       ELF ARM estatico inerte -> initramfs de 1 arquivo (comportamento original da PoC).
  --initramfs  cpio.gz pronto (rom/a10/qemu/mkinitramfs.py: BusyBox + inventario @@308OS); validado (gzip 1f8b + cpio 070701 + /init).
               Mutuamente exclusivo com --init. Todas as verificacoes de bootchain.verify_bootimg continuam valendo.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "qemu"))
from toolkit.fwlib import bootchain as bc  # noqa: E402
import mkinitramfs  # noqa: E402  (rom/a10/qemu/mkinitramfs.py)

KADDR = 0x42000000      # fora da pegada descomprimida (0x40008000..~0x41040ad0) -> sem auto-sobreposicao do zImage
RADDR = 0x43000000
BOOTARGS = ("console=ttyS0,115200 earlycon=uart8250,mmio32,0x01c28000 loglevel=8 rdinit=/init "
            "clk_ignore_unused regulator_ignore_unused")


def cpio_newc(files: list[tuple[str, int, bytes]]) -> bytes:
    out = bytearray()
    for i, (name, mode, data) in enumerate(files + [("TRAILER!!!", 0, b"")], 1):
        nm = name.encode() + b"\0"
        out += b"070701" + b"".join(b"%08X" % v for v in (i, mode, 0, 0, 1, 0, len(data), 0, 0, 0, 0, len(nm), 0)) + nm
        out += b"\0" * (-len(out) % 4) + data
        out += b"\0" * (-len(out) % 4)
    return bytes(out)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--zimage", required=True)
    ap.add_argument("--dtb", required=True)
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--init")
    g.add_argument("--initramfs")
    ap.add_argument("--out", required=True)
    ap.add_argument("--footprint", type=lambda x: int(x, 0), default=None)
    a = ap.parse_args()
    if a.initramfs:
        ramdisk = Path(a.initramfs).read_bytes()
        try:
            mkinitramfs.check_gzip_cpio(ramdisk)
        except mkinitramfs.InitramfsError as e:
            print("ERRO: --initramfs invalido: %s" % e, file=sys.stderr)
            return 2
    else:
        ramdisk = gzip.compress(cpio_newc([("init", 0o100755, Path(a.init).read_bytes())]), mtime=0)
    dtb = bc.fdt_set_chosen(Path(a.dtb).read_bytes(), {
        "bootargs": BOOTARGS.encode() + b"\0",
        "linux,initrd-start": struct.pack(">I", RADDR),
        "linux,initrd-end": struct.pack(">I", RADDR + len(ramdisk)),
    })
    kernel = bc.append_dtb(Path(a.zimage).read_bytes(), dtb)
    img = bc.build_bootimg(kernel, ramdisk, kernel_addr=KADDR, ramdisk_addr=RADDR, pad_to=bc.BOOT_PARTITION_SIZE)
    rep = bc.verify_bootimg(img, footprint=a.footprint)
    dst = bc.write_lab_file(a.out, img)
    print(json.dumps({"out": dst, "sha256": hashlib.sha256(img).hexdigest(), "ramdisk_bytes": len(ramdisk), "ok": rep["ok"],
                      "findings": [f"{f['severity']} {f['code']}" for f in rep["findings"]]}, indent=1))
    return 0 if rep["ok"] else 2


if __name__ == "__main__":
    sys.exit(main())
