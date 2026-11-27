"""Android boot.img — header v0, v1 e v2 (formato AOSP system/tools/mkbootimg).

unpack(path, outdir)  -> dict com metadados + kernel/ramdisk/second/recovery_dtbo/dtb extraídos
repack(meta, outdir, dst) -> reconstrói a imagem a partir do que unpack gerou (byte-idêntica para v0-v2
                             quando os componentes não mudam; o campo id/SHA é preservado do original)
"""
from __future__ import annotations

import json
import struct
from pathlib import Path

MAGIC = b"ANDROID!"
V0 = struct.Struct("<8s10I16s512s32s1024s")   # até extra_cmdline
# magic, kernel_size, kernel_addr, ramdisk_size, ramdisk_addr, second_size, second_addr,
# tags_addr, page_size, header_version(dt_size em v0 antigos), os_version, name, cmdline, id, extra_cmdline


def _pad(n: int, page: int) -> int:
    return (page - (n % page)) % page


def parse_header(data: bytes) -> dict:
    if not data.startswith(MAGIC):
        raise ValueError("não é Android boot image")
    f = V0.unpack_from(data, 0)
    h = {
        "kernel_size": f[1], "kernel_addr": f[2], "ramdisk_size": f[3], "ramdisk_addr": f[4],
        "second_size": f[5], "second_addr": f[6], "tags_addr": f[7], "page_size": f[8],
        "header_version": f[9], "os_version": f[10],
        "name": f[11].rstrip(b"\0").decode("latin1"),
        "cmdline": (f[12].rstrip(b"\0") + f[14].rstrip(b"\0")).decode("latin1"),
        "cmdline_main": f[12].rstrip(b"\0").decode("latin1"),
        "extra_cmdline": f[14].rstrip(b"\0").decode("latin1"),
        "id": f[13].hex(),
    }
    off = V0.size
    if h["header_version"] > 2 and h["header_version"] < 0x1000:
        raise ValueError(f"header_version {h['header_version']} não suportado (apenas 0-2)")
    if h["header_version"] >= 0x1000:   # imagens antigas usavam o campo como dt_size (Qualcomm); tratar como v0
        h["legacy_dt_size"] = h["header_version"]
        h["header_version"] = 0
    if h["header_version"] >= 1:
        h["recovery_dtbo_size"], h["recovery_dtbo_offset"], h["header_size"] = struct.unpack_from("<IQI", data, off)
        off += 16
    if h["header_version"] >= 2:
        h["dtb_size"], h["dtb_addr"] = struct.unpack_from("<IQ", data, off)
    v = h["os_version"]
    if v:
        os_ver, patch = v >> 11, v & 0x7FF
        h["os_version_str"] = f"{os_ver >> 14}.{(os_ver >> 7) & 0x7F}.{os_ver & 0x7F}"
        h["os_patch_level"] = f"{(patch >> 4) + 2000}-{patch & 0xF:02d}"
    return h


def unpack(path: str | Path, outdir: str | Path) -> dict:
    data = Path(path).read_bytes()
    h = parse_header(data)
    out = Path(outdir)
    out.mkdir(parents=True, exist_ok=True)
    page = h["page_size"]
    off = page   # header ocupa 1 página
    parts = [("kernel", h["kernel_size"]), ("ramdisk", h["ramdisk_size"]), ("second", h["second_size"])]
    if h["header_version"] >= 1:
        parts.append(("recovery_dtbo", h["recovery_dtbo_size"]))
    if h["header_version"] >= 2:
        parts.append(("dtb", h["dtb_size"]))
    files = {}
    for name, size in parts:
        if size:
            (out / name).write_bytes(data[off:off + size])
            files[name] = size
        off += size + _pad(size, page)
    h["files"] = files
    h["tail_bytes"] = len(data) - off
    if h["tail_bytes"] > 0:
        (out / "tail").write_bytes(data[off:])   # assinatura/verity/padding após o conteúdo
    (out / "bootimg.json").write_text(json.dumps(h, indent=2), encoding="utf-8")
    return h


def repack(outdir: str | Path, dst: str | Path) -> dict:
    d = Path(outdir)
    h = json.loads((d / "bootimg.json").read_text(encoding="utf-8"))
    page = h["page_size"]
    comp = {}
    for name in ("kernel", "ramdisk", "second", "recovery_dtbo", "dtb"):
        p = d / name
        comp[name] = p.read_bytes() if p.exists() else b""
    hv = h["header_version"]
    header = V0.pack(
        MAGIC, len(comp["kernel"]), h["kernel_addr"], len(comp["ramdisk"]), h["ramdisk_addr"],
        len(comp["second"]), h["second_addr"], h["tags_addr"], page,
        h.get("legacy_dt_size", hv), h["os_version"],
        h["name"].encode("latin1"), h["cmdline_main"].encode("latin1"), bytes.fromhex(h["id"]),
        h["extra_cmdline"].encode("latin1"),
    )
    if hv >= 1:
        off_dtbo = page + sum(len(comp[n]) + _pad(len(comp[n]), page) for n in ("kernel", "ramdisk", "second"))
        hdr_size = V0.size + 16 + (12 if hv >= 2 else 0)
        header += struct.pack("<IQI", len(comp["recovery_dtbo"]), off_dtbo if comp["recovery_dtbo"] else 0, hdr_size)
    if hv >= 2:
        header += struct.pack("<IQ", len(comp["dtb"]), h.get("dtb_addr", 0))
    blob = bytearray(header + bytes(_pad(len(header), page)))
    order = ["kernel", "ramdisk", "second"] + (["recovery_dtbo"] if hv >= 1 else []) + (["dtb"] if hv >= 2 else [])
    for n in order:
        blob += comp[n] + bytes(_pad(len(comp[n]), page))
    tail = d / "tail"
    if tail.exists():
        blob += tail.read_bytes()
    Path(dst).write_bytes(bytes(blob))
    return {"size": len(blob), "header_version": hv}
