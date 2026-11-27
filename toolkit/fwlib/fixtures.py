"""Fixtures ARTIFICIAIS e determinísticas para o laboratório de ROM (tudo gerado em tempo de teste; nada versionado).

NENHUM conteúdo aqui é dado real da central: são bytes derivados de rótulos (SHA-256 em contador) com cabeçalhos
construídos independentemente de `bootimg.repack` / `sparse.raw_to_sparse` (struct direto), para que o laboratório
não valide o código contra ele mesmo. Os layouts seguem formatos públicos (AOSP mkbootimg, libsparse, ext4 superblock);
a fixture IMAGEWTY usa `awimage.build_synthetic` (layout NÃO verificado contra imagem Allwinner real).
"""
from __future__ import annotations

import hashlib
import json
import os
import struct
from pathlib import Path

from . import awimage, bootimg
from .required import NWD_COLLECTED_28

PAGE = 2048


def blob(tag: str, n: int) -> bytes:
    """n bytes determinísticos derivados de `tag` (SHA-256 em modo contador)."""
    out = bytearray()
    i = 0
    while len(out) < n:
        out += hashlib.sha256(f"308os-lab:{tag}:{i}".encode()).digest()
        i += 1
    return bytes(out[:n])


def _pad(n: int, page: int = PAGE) -> bytes:
    return bytes((page - n % page) % page)


def build_bootimg(version: int, *, cmdline: str = "console=ttyS0,115200 lab=1", page: int = PAGE, tail: bytes = b"") -> bytes:
    """boot.img artificial v0/v1/v2 (layout AOSP mkbootimg) com `id` calculado pelo algoritmo AOSP."""
    kernel, ramdisk = blob(f"kernel{version}", 5000), blob(f"ramdisk{version}", 3000)
    second = b""
    dtbo = blob(f"dtbo{version}", 700) if version >= 1 else b""
    dtb = blob(f"dtb{version}", 900) if version >= 2 else b""
    img_id = bytes.fromhex(bootimg.compute_id(version, kernel, ramdisk, second, dtbo, dtb))
    os_version = ((7 << 14 | 1 << 7 | 1) << 11) | ((2020 - 2000) << 4 | 6)   # 7.1.1, patch 2020-06 (artificial)
    hdr = struct.pack("<8s10I16s512s32s1024s", b"ANDROID!", len(kernel), 0x40008000, len(ramdisk), 0x41000000,
                      len(second), 0x40f00000, 0x40000100, page, version, os_version,
                      b"lab-fixture", cmdline.encode(), img_id, b"")
    if version >= 1:
        # recovery_dtbo_offset = posição do dtbo no arquivo (kernel/ramdisk/second alinhados a página)
        off = page + sum(len(c) + len(_pad(len(c), page)) for c in (kernel, ramdisk, second))
        hdr += struct.pack("<IQI", len(dtbo), off, 1648 if version == 1 else 1660)
    if version >= 2:
        hdr += struct.pack("<IQ", len(dtb), 0x41f00000)
    out = hdr + bytes((page - len(hdr) % page) % page)
    for c in (kernel, ramdisk, second) + ((dtbo,) if version >= 1 else ()) + ((dtb,) if version >= 2 else ()):
        out += c + _pad(len(c), page)
    return out + tail


def build_bootimg_v3() -> bytes:
    """Cabeçalho mínimo de boot v3 (header_version em 40): usado só para provar que o parser RECUSA v3+."""
    hdr = bytearray(4096)
    struct.pack_into("<8sIIII", hdr, 0, b"ANDROID!", 4096, 4096, 0, 4096)
    struct.pack_into("<I", hdr, 40, 3)
    return bytes(hdr)


def build_sparse(blk: int = 4096) -> tuple[bytes, bytes]:
    """(sparse, raw): RAW(1) + FILL(2, 0xDEADBEEF) + DONT_CARE(1) + RAW(1). Cabeçalho/chunks por struct direto; crc = 0 (sem CRC32)."""
    r1, r2 = blob("sparse-raw-1", blk), blob("sparse-raw-2", blk)
    fill = struct.pack("<I", 0xDEADBEEF)
    chunks = [(0xCAC1, 1, r1), (0xCAC2, 2, fill), (0xCAC3, 1, b""), (0xCAC1, 1, r2)]
    out = struct.pack("<IHHHHIIII", 0xED26FF3A, 1, 0, 28, 12, blk, 5, len(chunks), 0)
    for t, n, p in chunks:
        out += struct.pack("<HHII", t, 0, n, 12 + len(p)) + p
    raw = r1 + fill * (2 * blk // 4) + bytes(blk) + r2
    return out, raw


def build_ext4_stub(size: int = 16384) -> bytes:
    """Imagem com superblock ext4 válido o bastante para `ext4.read_superblock` (NÃO contém sistema de arquivos montável)."""
    img = bytearray(blob("ext4-data", size))
    img[:1024] = bytes(1024)
    sb = bytearray(1024)
    struct.pack_into("<IIIIIII", sb, 0, 64, size // 4096, 0, size // 4096 - 3, 50, 0, 2)   # log_block=2 -> 4096
    struct.pack_into("<HH", sb, 56, 0xEF53, 1)
    struct.pack_into("<III", sb, 92, 0x4 | 0x20, 0x2 | 0x40, 0x1 | 0x2)   # journal | extents (artificial)
    sb[104:120] = bytes.fromhex("308a" * 8)
    sb[120:136] = b"lab-stub".ljust(16, b"\0")
    img[1024:2048] = sb
    return bytes(img)


def build_imagewty(dst: str | Path, *, modified: bool = False) -> bytes:
    """IMAGEWTY v1 sintética (não criptografada) com 3 entradas; `modified=True` troca o conteúdo do boot (imagem B para comparação)."""
    boot = build_bootimg(2, tail=blob("sig", 64))
    if modified:
        boot = boot[:3000] + bytes([boot[3000] ^ 0xFF]) + boot[3001:]
    sp, _ = build_sparse()
    awimage.build_synthetic(dst, [("12345678", "BOOT_00000000", boot), ("RFSFAT16", "SYSTEM_000000", sp),
                                  ("COMMON  ", "SYS_CONFIG100000", b"[lab]\nfixture=1\n")])
    return Path(dst).read_bytes()


def build_imagewty_encrypted() -> bytes:
    """1024 bytes sem o magic IMAGEWTY em claro (modelo de imagem criptografada; o parser só reporta 'encrypted')."""
    return blob("imagewty-encrypted", 1024)


# ---------------------------------------------------------------- diretório extraído (alvo de overlay)
FIXTURE_FRAMEWORK = ("system/framework/framework-res.apk", "system/framework/services.jar", "system/framework/core-libart.jar")


def build_system_tree(root: str | Path) -> dict:
    """Árvore 'system extraído' artificial com os 28 pacotes obrigatórios + framework + extras dispensáveis.

    Retorna o INVENTÁRIO {package: "system/app/<dir>/<dir>.apk"} (nomes artificiais; nada vem de packages.json).
    Grava também o sidecar de metadados 308os (`308os_fsmeta.json`) com modos/uid/gid declarados.
    """
    from . import fsmanifest
    r = Path(root)
    inv: dict[str, str] = {}
    meta: dict[str, dict] = {}
    for i, pkg in enumerate(NWD_COLLECTED_28):
        d = f"Lab{i:02d}"
        rel = f"system/app/{d}/{d}.apk"
        inv[pkg] = rel
        (r / rel).parent.mkdir(parents=True, exist_ok=True)
        (r / rel).write_bytes(b"PK\x03\x04lab-apk:" + pkg.encode() + blob(pkg, 64))
        meta[rel] = {"mode": "0644", "uid": 0, "gid": 0}
    for rel in FIXTURE_FRAMEWORK:
        (r / rel).parent.mkdir(parents=True, exist_ok=True)
        (r / rel).write_bytes(blob(rel, 96))
        meta[rel] = {"mode": "0644", "uid": 0, "gid": 0}
    inv["android"] = FIXTURE_FRAMEWORK[0]
    for pkg, d in (("com.example.junk", "Junk"), ("com.example.tvcast", "TvCast")):
        rel = f"system/app/{d}/{d}.apk"
        inv[pkg] = rel
        (r / rel).parent.mkdir(parents=True, exist_ok=True)
        (r / rel).write_bytes(b"PK\x03\x04lab-apk:" + pkg.encode())
        meta[rel] = {"mode": "0644", "uid": 0, "gid": 0}
    (r / "system" / "bin").mkdir(parents=True, exist_ok=True)
    (r / "system/bin/helper").write_bytes(b"#!/system/bin/sh\necho lab\n")
    meta["system/bin/helper"] = {"mode": "0755", "uid": 0, "gid": 2000, "xattrs": {"user.lab": "1"}}
    (r / "system/build.prop").write_bytes(b"ro.build.version.release=7.1.1\nro.product.device=t3-k2001-nwd\n")
    meta["system/build.prop"] = {"mode": "0644", "uid": 0, "gid": 0}
    # symlink declarado no sidecar (e criado de verdade quando o ambiente permitir)
    meta["system/bin/helper-link"] = {"type": "symlink", "link": "helper", "mode": "0777", "uid": 0, "gid": 2000}
    try:
        os.symlink("helper", r / "system/bin/helper-link")
    except (OSError, NotImplementedError, AttributeError):
        pass
    meta["system/app"] = {"mode": "0755", "uid": 0, "gid": 0}
    fsmanifest.save_meta(r, meta)
    return inv
