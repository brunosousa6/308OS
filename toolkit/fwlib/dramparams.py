"""Extrai e compara estruturas DRAM do boot0 (eGON.BT0) e do boot_package (TOC1 "sunxi-package"). Somente leitura, stdlib.

Fatos de formato usados (classificacao):
- boot0 sunxi: ``eGON.BT0`` em +4, checksum aditivo com selo 0x5F0A6C39 em +0xC, length em +0x10 (confirmado no boot0 da K2001N).
- ``dram_para`` do boot0 comeca em +0x38 (24 palavras: clk, type, zq, odt_en, para1, para2, mr0..mr3, tpr0..tpr13); confirmado
  por engenharia reversa do boot0 da K2001N (init_DRAM recebe 0x38; ver docs/firmware/DRAM_PMIC_REPORT.md). Em outros boot0 e
  PROVAVEL, nao verificado.
- TOC1: cabecalho de 0x40 bytes (nome 16, magic 0x89119800, add_sum, serial, status, items_nr, valid_len, ..., fim 'MIE;'),
  itens de 0x170 bytes (nome 64, data_offset, data_len, encrypt, type, run_addr, index, ..., fim 'III;') - confirmado nos dois
  pacotes da K2001N; cada item apontado por data_offset a partir do inicio do pacote.
O no ``dram`` do DTB dentro do item u-boot e lido por um leitor FDT minimo.
"""
from __future__ import annotations

import struct
from typing import Any

BOOT0_MAGIC = b"eGON.BT0"
BOOT0_STAMP = 0x5F0A6C39
DRAM_BASE = 0x38
FIELDS = ["dram_clk", "dram_type", "dram_zq", "dram_odt_en", "dram_para1", "dram_para2",
          "dram_mr0", "dram_mr1", "dram_mr2", "dram_mr3"] + [f"dram_tpr{i}" for i in range(14)]
TYPE_NAMES = {2: "DDR2", 3: "DDR3", 6: "LPDDR2", 7: "LPDDR3"}
TOC1_NAME = b"sunxi-package"
TOC1_MAGIC = 0x89119800
FDT_MAGIC = 0xD00DFEED


def _u32(d: bytes, o: int) -> int:
    return struct.unpack_from("<I", d, o)[0]


def boot0_checksum_ok(d: bytes) -> bool:
    ln = _u32(d, 0x10)
    if ln < 0x60 or ln % 4 or ln > len(d):
        return False
    words = struct.unpack("<%dI" % (ln // 4), d[:ln])
    return (sum(words) - words[3] + BOOT0_STAMP) & 0xFFFFFFFF == words[3]


def parse_boot0(d: bytes) -> dict[str, Any]:
    """Aceita o boot0 a partir do byte 0 (cabecalho com 'eGON.BT0' em +4)."""
    if len(d) < DRAM_BASE + 4 * len(FIELDS) or d[4:12] != BOOT0_MAGIC:
        raise ValueError("nao e um boot0 eGON.BT0")
    vals = struct.unpack_from("<%dI" % len(FIELDS), d, DRAM_BASE)
    p = dict(zip(FIELDS, vals))
    tpr3 = p["dram_tpr3"]
    return {"length": _u32(d, 0x10), "checksum_ok": boot0_checksum_ok(d), "dram_para": p,
            "type_name": TYPE_NAMES.get(p["dram_type"], "?"),
            # PROVAVEL (xref estatico): bytes de tpr3 = tensao do DCDC5 por tipo, x10 mV (DDR3, LPDDR3, LPDDR2, DDR2)
            "dcdc5_mv_by_type": {"DDR3": (tpr3 & 0xFF) * 10, "LPDDR3": ((tpr3 >> 8) & 0xFF) * 10,
                                 "LPDDR2": ((tpr3 >> 16) & 0xFF) * 10, "DDR2": ((tpr3 >> 24) & 0xFF) * 10},
            "tpr13_skip_flags": {"skip_type_scan": bool(p["dram_tpr13"] & 0x2000),
                                 "skip_rankwidth_scan": bool(p["dram_tpr13"] & 0x4000),
                                 "skip_size_scan": bool(p["dram_tpr13"] & 0x8000),
                                 "skip_all_scans": bool(p["dram_tpr13"] & 0x1)}}


def find_boot0(img: bytes) -> list[int]:
    """Offsets (do inicio do boot0) de cada 'eGON.BT0' em +4."""
    out, i = [], img.find(BOOT0_MAGIC)
    while i != -1:
        if i >= 4:
            out.append(i - 4)
        i = img.find(BOOT0_MAGIC, i + 1)
    return out


def find_toc1(img: bytes) -> list[int]:
    out, i = [], img.find(TOC1_NAME)
    while i != -1:
        if i + 0x14 <= len(img) and _u32(img, i + 0x10) == TOC1_MAGIC and img[i + 13:i + 16] == b"\0\0\0":
            out.append(i)
        i = img.find(TOC1_NAME, i + 1)
    return out


def parse_toc1(img: bytes, off: int) -> dict[str, Any]:
    if _u32(img, off + 0x10) != TOC1_MAGIC:
        raise ValueError("TOC1 sem magic 0x89119800")
    items_nr, valid_len = _u32(img, off + 0x20), _u32(img, off + 0x24)
    if items_nr > 16:
        raise ValueError("items_nr implausivel")
    items = []
    for i in range(items_nr):
        it = off + 0x40 + i * 0x170
        name = img[it:it + 64].split(b"\0")[0].decode("ascii", "replace")
        doff, dlen = _u32(img, it + 64), _u32(img, it + 68)
        item = {"name": name, "data_offset": doff, "data_len": dlen, "type": _u32(img, it + 76)}
        payload = img[off + doff: off + doff + dlen]
        item["fdt_blobs"] = [fo for fo in _find_fdt(payload)]
        item["dram_node"] = None
        for fo in item["fdt_blobs"]:
            node = parse_fdt_dram(payload[fo:])
            if node:
                item["dram_node"] = node
                item["dram_node_fdt_offset"] = off + doff + fo
                break
        items.append(item)
    return {"offset": off, "valid_len": valid_len, "items": items}


def _find_fdt(b: bytes) -> list[int]:
    out, i = [], b.find(b"\xd0\x0d\xfe\xed")
    while i != -1:
        if i + 40 <= len(b):
            tot, soff, stroff = struct.unpack_from(">III", b, i + 4)
            if 40 <= tot <= len(b) - i and soff < tot and stroff < tot:
                out.append(i)
        i = b.find(b"\xd0\x0d\xfe\xed", i + 4)
    return out


def parse_fdt_dram(b: bytes) -> dict[str, int] | None:
    """Propriedades u32 do no 'dram' (qualquer nivel) de um FDT; None se ausente."""
    _m, tot, soff, stroff = struct.unpack_from(">IIII", b, 0)
    strsz, structsz = struct.unpack_from(">II", b, 32)
    p, end = soff, min(soff + structsz, len(b))
    stack: list[str] = []
    props: dict[str, int] = {}
    found = False
    while p + 4 <= end:
        tag = struct.unpack_from(">I", b, p)[0]
        p += 4
        if tag == 1:
            nul = b.index(b"\0", p)
            stack.append(b[p:nul].decode("ascii", "replace"))
            p = (nul + 4) & ~3
        elif tag == 2:
            if stack:
                stack.pop()
        elif tag == 3:
            ln, nameoff = struct.unpack_from(">II", b, p)
            val = b[p + 8:p + 8 + ln]
            p = (p + 8 + ln + 3) & ~3
            if stack and stack[-1] == "dram":
                found = True
                nul = b.index(b"\0", stroff + nameoff)
                key = b[stroff + nameoff:nul].decode("ascii", "replace")
                if ln == 4:
                    props[key] = struct.unpack(">I", val)[0]
        elif tag == 4:
            continue
        elif tag == 9:
            break
        else:
            break
    return props if found else None


def analyze_image(img: bytes) -> dict[str, Any]:
    b0 = []
    for off in find_boot0(img):
        try:
            r = parse_boot0(img[off:off + 0x10000])  # boot0 <= 64 KiB
        except ValueError:
            continue
        if not r["checksum_ok"]:  # 'eGON.BT0' tambem aparece como texto dentro do U-Boot: so conta o que fecha checksum
            continue
        r["offset"] = off
        b0.append(r)
    toc = []
    for off in find_toc1(img):
        try:
            toc.append(parse_toc1(img, off))
        except (ValueError, struct.error):
            continue
    return {"boot0": b0, "toc1": toc}


def compare(analysis: dict[str, Any]) -> list[dict[str, Any]]:
    """Diferencas campo a campo entre todas as fontes de dram_para (boot0 e nos 'dram' dos DTBs)."""
    sources: list[tuple[str, dict[str, int]]] = []
    for r in analysis["boot0"]:
        sources.append((f"boot0@{r['offset']:#x}", r["dram_para"]))
    for t in analysis["toc1"]:
        for it in t["items"]:
            if it["dram_node"]:
                sources.append((f"toc1@{t['offset']:#x}/{it['name']}/dtb", {k: v for k, v in it["dram_node"].items() if k in FIELDS}))
    diffs = []
    for f in FIELDS:
        vals = {n: s.get(f) for n, s in sources}
        if len({v for v in vals.values()}) > 1:
            diffs.append({"field": f, "values": vals})
    return diffs


def format_report(analysis: dict[str, Any]) -> str:
    L = ["# dram-params (somente leitura)"]
    for r in analysis["boot0"]:
        p = r["dram_para"]
        L.append(f"boot0@{r['offset']:#x}: len={r['length']:#x} checksum_ok={r['checksum_ok']} clk={p['dram_clk']} MHz "
                 f"type={p['dram_type']} ({r['type_name']}) zq={p['dram_zq']:#x}")
        L.append("  dcdc5 mV por tipo (provavel): " + ", ".join(f"{k}={v}" for k, v in r["dcdc5_mv_by_type"].items()))
        L.append("  tpr13 flags: " + ", ".join(f"{k}={v}" for k, v in r["tpr13_skip_flags"].items()))
    for t in analysis["toc1"]:
        L.append(f"toc1@{t['offset']:#x}: valid_len={t['valid_len']:#x} itens=" + ", ".join(
            f"{i['name']}(off={i['data_offset']:#x},len={i['data_len']:#x},fdt={len(i['fdt_blobs'])})" for i in t["items"]))
        for i in t["items"]:
            if i["dram_node"]:
                L.append(f"  dtb dram: clk={i['dram_node'].get('dram_clk')} type={i['dram_node'].get('dram_type')}")
    d = compare(analysis)
    L.append(f"campos divergentes entre fontes: {len(d)}")
    for x in d:
        L.append("  " + x["field"] + ": " + ", ".join(f"{n}={'-' if v is None else hex(v)}" for n, v in x["values"].items()))
    return "\n".join(L)
