"""Android boot.img — header v0, v1 e v2 (formato AOSP system/tools/mkbootimg).

unpack(path, outdir)  -> dict com metadados + kernel/ramdisk/second/recovery_dtbo/dtb extraídos
repack(meta, outdir, dst) -> reconstrói a imagem a partir do que unpack gerou (byte-idêntica para v0-v2
                             quando os componentes não mudam; o campo id/SHA é preservado do original)
"""
from __future__ import annotations

import json
import struct
from pathlib import Path

from . import pathguard

MAGIC = b"ANDROID!"
V0 = struct.Struct("<8s10I16s512s32s1024s")   # até extra_cmdline
# magic, kernel_size, kernel_addr, ramdisk_size, ramdisk_addr, second_size, second_addr,
# tags_addr, page_size, header_version(dt_size em v0 antigos), os_version, name, cmdline, id, extra_cmdline


def _pad(n: int, page: int) -> int:
    return (page - (n % page)) % page


def parse_header(data: bytes) -> dict:
    if not data.startswith(MAGIC):
        raise ValueError("não é Android boot image")
    if len(data) < V0.size:
        raise ValueError(f"cabeçalho truncado: {len(data)} < {V0.size} bytes")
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
    need = V0.size + (16 if h["header_version"] >= 1 else 0) + (12 if h["header_version"] >= 2 else 0)
    if len(data) < need:
        raise ValueError(f"cabeçalho v{h['header_version']} truncado: {len(data)} < {need} bytes")
    page = h["page_size"]
    if page < need or page & (page - 1) or page > (1 << 20):
        raise ValueError(f"page_size inválido: {page} (esperado potência de 2 >= {need} e <= 1 MiB)")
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


def layout(data: bytes, h: dict) -> tuple[list[tuple[str, int, int]], int]:
    """[(componente, offset, tamanho)] e offset do fim do último componente alinhado a página.

    Levanta ValueError se algum componente não vazio ultrapassar o arquivo (truncamento ou tamanho forjado).
    O preenchimento final de página pode faltar (tolerado); o conteúdo, não."""
    page = h["page_size"]
    parts = [("kernel", h["kernel_size"]), ("ramdisk", h["ramdisk_size"]), ("second", h["second_size"])]
    if h["header_version"] >= 1:
        parts.append(("recovery_dtbo", h["recovery_dtbo_size"]))
    if h["header_version"] >= 2:
        parts.append(("dtb", h["dtb_size"]))
    off, out = page, []
    if len(data) < page:
        raise ValueError(f"arquivo menor que a página do cabeçalho ({len(data)} < {page})")
    for name, size in parts:
        if size and off + size > len(data):
            raise ValueError(f"componente {name} fora dos limites: offset {off} + {size} > {len(data)} bytes")
        out.append((name, off, size))
        off += size + _pad(size, page)
    return out, off


def unpack(path: str | Path, outdir: str | Path, *, roots=None, input_sha256: str | None = None) -> dict:
    data = Path(path).read_bytes()
    h = parse_header(data)
    comps, end = layout(data, h)                      # valida TUDO antes de criar qualquer arquivo
    pathguard.check_output(outdir, need_bytes=len(data) + (1 << 16), roots=roots, input_path=path, input_sha256=input_sha256)
    out = Path(outdir)
    out.mkdir(parents=True, exist_ok=True)
    files = {}
    for name, off, size in comps:
        if size:
            (out / name).write_bytes(data[off:off + size])
            files[name] = size
    off = end
    h["files"] = files
    h["tail_bytes"] = max(0, len(data) - off)
    if h["tail_bytes"] > 0:
        (out / "tail").write_bytes(data[off:])   # assinatura/verity/padding após o conteúdo
    (out / "bootimg.json").write_text(json.dumps(h, indent=2), encoding="utf-8")
    return h


def repack(outdir: str | Path, dst: str | Path, *, roots=None) -> dict:
    d = Path(outdir)
    h = json.loads((d / "bootimg.json").read_text(encoding="utf-8"))
    page = h["page_size"]
    if not isinstance(page, int) or page < V0.size or page & (page - 1) or page > (1 << 20):
        raise ValueError(f"page_size inválido em bootimg.json: {page!r}")
    comp = {}
    for name in ("kernel", "ramdisk", "second", "recovery_dtbo", "dtb"):
        p = d / name
        comp[name] = p.read_bytes() if p.exists() else b""
    pathguard.check_output(dst, need_bytes=sum(len(b) for b in comp.values()) + 4 * page, roots=roots)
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


def compute_id(header_version: int, kernel: bytes, ramdisk: bytes, second: bytes = b"",
               recovery_dtbo: bytes = b"", dtb: bytes = b"") -> str:
    """Campo `id` conforme o mkbootimg.py do AOSP (SHA-1 de cada componente seguido do tamanho u32 LE, preenchido a 32 bytes).

    PROVÁVEL: segue o algoritmo público do AOSP; NÃO verificado contra uma imagem NWD real. `repack` NÃO recalcula o id
    (preserva o do original); use esta função só para comparar/registrar se o id ainda corresponde ao conteúdo.
    """
    import hashlib
    sha = hashlib.sha1()
    comps = [kernel, ramdisk, second]
    if header_version >= 1:
        comps.append(recovery_dtbo)
    if header_version >= 2:
        comps.append(dtb)
    for c in comps:
        sha.update(c)
        sha.update(struct.pack("<I", len(c)))
    return (sha.digest() + bytes(12)).hex()


def inspect(path: str | Path) -> dict:
    """Metadados + SHA-256 por componente + id do cabeçalho × id recalculado + tamanho do tail (somente leitura)."""
    import hashlib
    data = Path(path).read_bytes()
    h = parse_header(data)
    page = h["page_size"]
    layout_, off = layout(data, h)           # ValueError se truncada / componente fora dos limites
    comps: dict[str, bytes] = {n: data[o:o + sz] for n, o, sz in layout_}
    tail = data[off:]
    recomputed = compute_id(h["header_version"], comps["kernel"], comps["ramdisk"], comps["second"],
                            comps.get("recovery_dtbo", b""), comps.get("dtb", b""))
    return {
        "header_version": h["header_version"], "page_size": page, "cmdline": h["cmdline"], "name": h["name"],
        "header_id": h["id"], "recomputed_id_aosp": recomputed, "id_matches_content": h["id"] == recomputed,
        "components": {n: {"size": len(b), "sha256": hashlib.sha256(b).hexdigest()} for n, b in comps.items()},
        "tail": {"size": len(tail), "sha256": hashlib.sha256(tail).hexdigest() if tail else None},
        "file_sha256": hashlib.sha256(data).hexdigest(),
    }
