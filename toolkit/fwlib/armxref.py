"""Xref estático mínimo para blobs ARM32 crus (somente leitura, stdlib).

Acha palavras de 32 bits no blob iguais a ``base + offset`` (literais de pool) e as instruções
``LDR Rd,[PC,#imm]`` (modo ARM) que as carregam. Thumb-16: só ``LDR Rd,[PC,#imm8*4]`` (formato T1). Serve para rastrear strings
de log do boot0 até o código que as usa. Resultado é indício estático: classificar como "provável".
"""
from __future__ import annotations

import struct
from typing import Iterable


def find_strings(data: bytes, minlen: int = 5) -> list[tuple[int, str]]:
    out, cur, start = [], bytearray(), 0
    for i, b in enumerate(data):
        if 0x20 <= b < 0x7F or b == 0x0A:
            if not cur:
                start = i
            cur.append(b)
        else:
            if len(cur) >= minlen:
                out.append((start, cur.decode("ascii")))
            cur = bytearray()
    if len(cur) >= minlen:
        out.append((start, cur.decode("ascii")))
    return out


def literal_pool_hits(data: bytes, value: int) -> list[int]:
    """Offsets alinhados (4) cuja palavra LE == value."""
    n = len(data) // 4
    words = struct.unpack("<%dI" % n, data[: n * 4])
    return [i * 4 for i, w in enumerate(words) if w == value]


def ldr_pc_users(data: bytes, pool_off: int) -> list[tuple[int, int]]:
    """(offset_da_instrução, reg) de ``LDR Rd,[PC,#±imm12]`` que lêem a palavra em pool_off."""
    n = len(data) // 4
    words = struct.unpack("<%dI" % n, data[: n * 4])
    res = []
    for i, w in enumerate(words):
        # cond!=0xF, 01 I=0 P=1 U B=0 W=0 L=1, Rn=PC(15)
        if (w >> 28) == 0xF:
            continue
        if (w & 0x0F7F0000) != 0x051F0000:
            continue
        imm = w & 0xFFF
        up = (w >> 23) & 1
        addr = i * 4 + 8 + (imm if up else -imm)
        if addr == pool_off:
            res.append((i * 4, (w >> 12) & 0xF))
    return res


def thumb_ldr_pc_users(data: bytes, pool_off: int) -> list[tuple[int, int]]:
    """(offset, reg) de ``LDR Rd,[PC,#imm8*4]`` Thumb-16 que lêem a palavra em pool_off.

    Varre todos os halfwords alinhados (inclui falsos positivos dentro de código ARM/dados).
    """
    n = len(data) // 2
    hws = struct.unpack("<%dH" % n, data[: n * 2])
    res = []
    for i, h in enumerate(hws):
        if (h & 0xF800) != 0x4800:
            continue
        off = i * 2
        addr = ((off + 4) & ~3) + (h & 0xFF) * 4
        if addr == pool_off:
            res.append((off, (h >> 8) & 7))
    return res


def xref_string(data: bytes, str_off: int, base: int = 0) -> list[tuple[int, int]]:
    users: list[tuple[int, int]] = []
    for p in literal_pool_hits(data, base + str_off):
        users.extend(ldr_pc_users(data, p))
        users.extend(thumb_ldr_pc_users(data, p))
    return sorted(set(users))


def xref_all(data: bytes, needles: Iterable[str], base: int = 0) -> dict[str, list[tuple[int, int]]]:
    res: dict[str, list[tuple[int, int]]] = {}
    for off, s in find_strings(data):
        for nd in needles:
            if nd in s:
                res.setdefault(f"{off:#x}:{s.strip()[:50]}", []).extend(xref_string(data, off, base))
    return res
