"""Detecção de formato por assinatura."""
from __future__ import annotations

import struct
import zipfile
from pathlib import Path

SPARSE_MAGIC = 0xED26FF3A


def detect_bytes(head: bytes, total_size: int | None = None) -> str:
    """Retorna um identificador de formato a partir dos primeiros bytes (>= 2048 recomendados)."""
    if head.startswith(b"IMAGEWTY"):
        return "allwinner-imagewty"
    if head.startswith(b"ANDROID!"):
        return "android-bootimg"
    if head.startswith(b"VNDRBOOT"):
        return "android-vendor-bootimg"
    if len(head) >= 4 and struct.unpack("<I", head[:4])[0] == SPARSE_MAGIC:
        return "android-sparse"
    if head.startswith(b"PK\x03\x04"):
        return "zip"
    if head.startswith(b"CrAU"):
        return "android-ota-payload"
    if head.startswith(b"\x1f\x8b"):
        return "gzip"
    if head.startswith(b"\x04\x22\x4d\x18") or head.startswith(b"\x02\x21\x4c\x18"):
        return "lz4"
    if head.startswith(b"\xd0\x0d\xfe\xed"):
        return "dtb"
    if head.startswith(b"\x7fELF"):
        return "elf"
    if head.startswith(b"hsqs"):
        return "squashfs"
    if head.startswith(b"dex\n"):
        return "dex"
    if head.startswith(b"\x03\x00\x08\x00"):
        return "android-binary-xml"
    if len(head) >= 1082 and head[1080:1082] == b"\x53\xef":
        return "ext4"
    if head[:4] in (b"eGON", b"\x00\x00\x00\xea") or head[4:12] == b"eGON.BT0":
        return "allwinner-boot0"
    if b"sunxi-package" in head[:64]:
        return "allwinner-boot-package"
    if head.startswith(b"\x89PNG"):
        return "png"
    return "unknown"


def detect_file(path: str | Path) -> dict:
    p = Path(path)
    if p.is_dir():
        return {"path": str(p), "format": "directory"}
    with p.open("rb") as f:
        head = f.read(4096)
    fmt = detect_bytes(head, p.stat().st_size)
    info = {"path": str(p), "format": fmt, "size": p.stat().st_size}
    if fmt == "zip":
        try:
            with zipfile.ZipFile(p) as z:
                names = z.namelist()
            if "AndroidManifest.xml" in names:
                info["format"] = "apk"
            elif "META-INF/com/google/android/update-binary" in names or "META-INF/com/google/android/updater-script" in names:
                info["format"] = "android-update-zip"
            elif "payload.bin" in names:
                info["format"] = "android-ota-ab-zip"
            info["entries"] = len(names)
        except zipfile.BadZipFile:
            info["format"] = "zip-corrupt"
    return info
