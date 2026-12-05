"""Android sparse image (formato público do AOSP libsparse).

sparse_to_raw  ~ simg2img
raw_to_sparse  ~ img2simg (gera RAW/FILL/DONT_CARE; sem CRC)
"""
from __future__ import annotations

import struct
from pathlib import Path
from typing import BinaryIO

from . import pathguard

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
    if fh < HDR.size or ch < CHUNK.size:
        raise SparseError(f"tamanhos de cabeçalho inválidos (file_hdr_sz={fh}, chunk_hdr_sz={ch})")
    if blk == 0 or blk % 4:
        raise SparseError(f"blk_sz inválido: {blk} (precisa ser > 0 e múltiplo de 4)")
    if fh > HDR.size:
        extra = f.read(fh - HDR.size)
        if len(extra) < fh - HDR.size:
            raise SparseError("cabeçalho de arquivo truncado")
    return {"major": major, "minor": minor, "file_hdr_sz": fh, "chunk_hdr_sz": ch, "blk_sz": blk,
            "total_blks": total_blks, "total_chunks": total_chunks, "raw_size": blk * total_blks, "image_crc32": crc}


def scan(src: str | Path) -> dict:
    """Valida a imagem sparse inteira SEM escrever nada: cabeçalhos, tamanho de cada chunk, limites do arquivo e total de blocos.

    Devolve o cabeçalho + `chunks` [{i, type, blocks, body, file_offset, raw_offset}] + `trailing_bytes`.
    Levanta SparseError em qualquer inconsistência. Os CRC32 (chunk CRC32 / campo image_crc32) NÃO são verificados
    (não verificado: o algoritmo exato de libsparse não foi conferido contra uma imagem real); a evidência de integridade
    é o SHA-256 do raw reconstruído (ver `sparse_to_raw`)."""
    size = Path(src).stat().st_size
    with open(src, "rb") as f:
        h = read_header(f)
        ch, blk = h["chunk_hdr_sz"], h["blk_sz"]
        pos, blocks, chunks, crc_chunks = h["file_hdr_sz"], 0, [], 0
        for i in range(h["total_chunks"]):
            f.seek(pos)
            raw = f.read(CHUNK.size)
            if len(raw) < CHUNK.size:
                raise SparseError(f"chunk {i}: cabeçalho truncado (arquivo termina em {size})")
            ctype, _, csz, total = CHUNK.unpack(raw)
            if total < ch:
                raise SparseError(f"chunk {i}: total_sz {total} menor que chunk_hdr_sz {ch}")
            body = total - ch
            if pos + total > size:
                raise SparseError(f"chunk {i}: corpo fora do arquivo (termina em {pos + total} > {size}); dados truncados")
            if ctype == RAW:
                if body != csz * blk:
                    raise SparseError(f"chunk {i}: RAW com tamanho inconsistente")
            elif ctype == FILL:
                if body != 4:
                    raise SparseError(f"chunk {i}: FILL com corpo {body} (esperado 4)")
            elif ctype == DONT_CARE:
                if body != 0:
                    raise SparseError(f"chunk {i}: DONT_CARE com corpo {body} (esperado 0)")
            elif ctype == CRC32:
                if body != 4:
                    raise SparseError(f"chunk {i}: CRC32 com corpo {body} (esperado 4)")
                csz = 0
                crc_chunks += 1
            else:
                raise SparseError(f"chunk {i}: tipo desconhecido {ctype:#x}")
            chunks.append({"i": i, "type": ctype, "blocks": csz, "body": body, "file_offset": pos + ch,
                           "raw_offset": blocks * blk})
            blocks += csz
            pos += total
    if blocks != h["total_blks"]:
        raise SparseError(f"soma dos blocos dos chunks ({blocks}) diverge de total_blks ({h['total_blks']})")
    h.update(chunks=chunks, trailing_bytes=size - pos, crc32_chunks=crc_chunks, crc_verified=False)
    return h


def read_logical(src: str | Path, offset: int, length: int, info: dict | None = None) -> bytes:
    """Lê `length` bytes do conteúdo RAW lógico (offset no raw expandido) sem converter o arquivo inteiro."""
    info = info or scan(src)
    blk = info["blk_sz"]
    if offset < 0 or offset + length > info["raw_size"]:
        raise SparseError("leitura lógica fora do tamanho raw da imagem")
    out = bytearray()
    with open(src, "rb") as f:
        for c in info["chunks"]:
            c0, c1 = c["raw_offset"], c["raw_offset"] + c["blocks"] * blk
            if c1 <= offset or c0 >= offset + length or c["blocks"] == 0:
                continue
            a, b = max(offset, c0), min(offset + length, c1)
            if c["type"] == RAW:
                f.seek(c["file_offset"] + (a - c0))
                out += f.read(b - a)
            elif c["type"] == FILL:
                f.seek(c["file_offset"])
                pat = f.read(4)
                out += bytes((pat * ((b - a) // 4 + 2))[(a - c0) % 4:(a - c0) % 4 + (b - a)])
            else:
                out += bytes(b - a)
    return bytes(out)


def sparse_to_raw(src: str | Path, dst: str | Path, *, roots=None, input_sha256: str | None = None) -> dict:
    """simg2img. Valida (`scan`) e passa pela guarda de caminho ANTES de abrir `dst`; apaga o `dst` parcial se falhar."""
    h = scan(src)
    pathguard.check_output(dst, need_bytes=h["raw_size"], roots=roots, input_path=src, input_sha256=input_sha256)
    blk = h["blk_sz"]
    try:
        with open(src, "rb") as f, open(dst, "wb") as out:
            for c in h["chunks"]:
                n = c["blocks"] * blk
                f.seek(c["file_offset"])
                if c["type"] == RAW:
                    remaining = c["body"]
                    while remaining:
                        buf = f.read(min(remaining, 1 << 20))
                        if not buf:
                            raise SparseError("dados truncados")
                        out.write(buf)
                        remaining -= len(buf)
                elif c["type"] == FILL:
                    pattern = f.read(4)
                    piece = pattern * ((1 << 20) // 4)
                    while n:
                        k = min(n, len(piece))
                        out.write(piece[:k])
                        n -= k
                elif c["type"] == DONT_CARE:
                    out.seek(n, 1)
            out.truncate(h["raw_size"])
    except BaseException:
        Path(dst).unlink(missing_ok=True)
        raise
    return {k: v for k, v in h.items() if k != "chunks"}


def raw_to_sparse(src: str | Path, dst: str | Path, blk_sz: int = 4096, *, roots=None, input_sha256: str | None = None) -> dict:
    """Converte raw -> sparse detectando blocos zerados (DONT_CARE) e blocos repetidos (FILL)."""
    if blk_sz <= 0 or blk_sz % 4:
        raise SparseError(f"blk_sz inválido: {blk_sz}")
    size = Path(src).stat().st_size
    if size % blk_sz:
        raise SparseError("tamanho do raw não é múltiplo do bloco")
    pathguard.check_output(dst, need_bytes=size + (1 << 20), roots=roots, input_path=src, input_sha256=input_sha256)   # pior caso: tudo RAW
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
