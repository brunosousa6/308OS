"""Android sparse image (formato público do AOSP libsparse).

sparse_to_raw  ~ simg2img
raw_to_sparse  ~ img2simg (gera RAW/FILL/DONT_CARE; sem CRC)
"""
from __future__ import annotations

import struct
from pathlib import Path
from typing import BinaryIO

MAGIC = 0xED26FF3A
HDR = struct.Struct("<IHHHHIIII")      # magic, major, minor, file_hdr_sz, chunk_hdr_sz, blk_sz, total_blks, total_chunks, crc
CHUNK = struct.Struct("<HHII")         # type, reserved, chunk_sz(blocks), total_sz(bytes incl. header)
RAW, FILL, DONT_CARE, CRC32 = 0xCAC1, 0xCAC2, 0xCAC3, 0xCAC4


class SparseError(ValueError):
    pass


def read_header(f: BinaryIO) -> dict:
    data = f.read(HDR.size)
    if len(data) < HDR.size:
        raise SparseError("arquivo curto")
    magic, major, minor, fh, ch, blk, total_blks, total_chunks, crc = HDR.unpack(data)
    if magic != MAGIC:
        raise SparseError("não é sparse image")
    if major != 1:
        raise SparseError(f"versão sparse não suportada {major}.{minor}")
    if fh > HDR.size:
        f.read(fh - HDR.size)
    return {"major": major, "minor": minor, "file_hdr_sz": fh, "chunk_hdr_sz": ch, "blk_sz": blk,
            "total_blks": total_blks, "total_chunks": total_chunks, "raw_size": blk * total_blks}


def sparse_to_raw(src: str | Path, dst: str | Path) -> dict:
    with open(src, "rb") as f, open(dst, "wb") as out:
        h = read_header(f)
        blk = h["blk_sz"]
        for i in range(h["total_chunks"]):
            ctype, _, csz, total = CHUNK.unpack(f.read(CHUNK.size))
            if h["chunk_hdr_sz"] > CHUNK.size:
                f.read(h["chunk_hdr_sz"] - CHUNK.size)
            body = total - h["chunk_hdr_sz"]
            if ctype == RAW:
                if body != csz * blk:
                    raise SparseError(f"chunk {i}: RAW com tamanho inconsistente")
                remaining = body
                while remaining:
                    buf = f.read(min(remaining, 1 << 20))
                    if not buf:
                        raise SparseError("dados truncados")
                    out.write(buf)
                    remaining -= len(buf)
            elif ctype == FILL:
                pattern = f.read(4)
                out.write(pattern * (csz * blk // 4))
            elif ctype == DONT_CARE:
                out.seek(csz * blk, 1)
            elif ctype == CRC32:
                f.read(4)
            else:
                raise SparseError(f"chunk {i}: tipo desconhecido {ctype:#x}")
        out.truncate(h["raw_size"])
    return h


def raw_to_sparse(src: str | Path, dst: str | Path, blk_sz: int = 4096) -> dict:
    """Converte raw -> sparse detectando blocos zerados (DONT_CARE) e blocos repetidos (FILL)."""
    size = Path(src).stat().st_size
    if size % blk_sz:
        raise SparseError("tamanho do raw não é múltiplo do bloco")
    chunks: list[tuple[int, int, bytes]] = []   # (type, nblocks, payload)
    with open(src, "rb") as f:
        cur_type, cur_n, cur_data, cur_fill = None, 0, bytearray(), b""
        def flush():
            nonlocal cur_type, cur_n, cur_data, cur_fill
            if cur_type is None:
                return
            payload = bytes(cur_data) if cur_type == RAW else (cur_fill if cur_type == FILL else b"")
            chunks.append((cur_type, cur_n, payload))
            cur_type, cur_n, cur_data, cur_fill = None, 0, bytearray(), b""
        while True:
            b = f.read(blk_sz)
            if not b:
                break
            word = b[:4]
            if b == bytes(blk_sz):
                t, fill = DONT_CARE, b""
            elif b == word * (blk_sz // 4):
                t, fill = FILL, word
            else:
                t, fill = RAW, b""
            if t != cur_type or (t == FILL and fill != cur_fill):
                flush()
                cur_type, cur_fill = t, fill
            cur_n += 1
            if t == RAW:
                cur_data += b
        flush()
    with open(dst, "wb") as out:
        out.write(HDR.pack(MAGIC, 1, 0, HDR.size, CHUNK.size, blk_sz, size // blk_sz, len(chunks), 0))
        for t, n, payload in chunks:
            out.write(CHUNK.pack(t, 0, n, CHUNK.size + len(payload)))
            out.write(payload)
    return {"chunks": len(chunks), "blocks": size // blk_sz}
