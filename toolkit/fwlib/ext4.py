"""Leitura do superblock ext4 (somente metadados), em imagem raw OU Android sparse. Extração completa: 7-Zip ou WSL debugfs."""
from __future__ import annotations

import os
import struct
import uuid
from pathlib import Path

from . import sparse

SB_OFFSET = 1024
_SPARSE_MAGIC = struct.pack("<I", sparse.MAGIC)


def _crc32c_table() -> list[int]:
    t = []
    for i in range(256):
        c = i
        for _ in range(8):
            c = (c >> 1) ^ 0x82F63B78 if c & 1 else c >> 1
        t.append(c)
    return t


_T = _crc32c_table()


def crc32c(data: bytes, crc: int = 0xFFFFFFFF) -> int:
    """CRC-32C (Castagnoli, refletido) SEM xor final: é a forma usada pelo kernel (`crc32c(~0, buf, len)`).
    Para o CRC32C 'padrão' faça `crc32c(d) ^ 0xFFFFFFFF` (vetor: b'123456789' -> 0xE3069283)."""
    for b in data:
        crc = _T[(crc ^ b) & 0xFF] ^ (crc >> 8)
    return crc


def _read_at(path: str | Path, offset: int, length: int) -> tuple[bytes, str, int]:
    """(bytes, container, tamanho lógico). container: raw | sparse."""
    with open(path, "rb") as f:
        head = f.read(4)
    if head == _SPARSE_MAGIC:
        info = sparse.scan(path)             # SparseError (ValueError) se corrompida
        if offset + length > info["raw_size"]:
            return b"", "sparse", info["raw_size"]
        return sparse.read_logical(path, offset, length, info), "sparse", info["raw_size"]
    size = os.path.getsize(path)
    with open(path, "rb") as f:
        f.seek(offset)
        return f.read(length), "raw", size


def read_superblock(path: str | Path, offset: int = 0) -> dict:
    sb, container, logical_size = _read_at(path, offset + SB_OFFSET, 1024)
    if len(sb) < 1024:
        raise ValueError("arquivo menor que o superblock (1024 + 1024 bytes): superblock ext2/3/4 não encontrado")
    if sb[56:58] != b"\x53\xef":
        raise ValueError("superblock ext2/3/4 não encontrado")
    inodes, blocks_lo, _r, free_blocks_lo, free_inodes, first_data, log_block = struct.unpack_from("<IIIIIII", sb, 0)
    if log_block > 6:
        raise ValueError(f"log_block_size inválido: {log_block} (máximo 6 = 64 KiB)")
    feature_compat, feature_incompat, feature_ro = struct.unpack_from("<III", sb, 92)
    blocks_hi = struct.unpack_from("<I", sb, 0x150)[0] if feature_incompat & 0x80 else 0
    block_size = 1024 << log_block
    blocks = blocks_lo | (blocks_hi << 32)
    if blocks == 0:
        raise ValueError("superblock com 0 blocos")
    metadata_csum = bool(feature_ro & 0x400)
    stored_csum = struct.unpack_from("<I", sb, 0x3FC)[0]
    out = {
        "block_size": block_size, "blocks": blocks, "size_bytes": blocks * block_size,
        "inodes": inodes, "free_blocks": free_blocks_lo, "free_inodes": free_inodes,
        "uuid": str(uuid.UUID(bytes=sb[104:120])),
        "volume_name": sb[120:136].rstrip(b"\0").decode("latin1"),
        "last_mounted": sb[136:200].rstrip(b"\0").decode("latin1"),
        "has_journal": bool(feature_compat & 0x4), "extents": bool(feature_incompat & 0x40),
        "64bit": bool(feature_incompat & 0x80), "metadata_csum": metadata_csum,
        "container": container, "logical_size": logical_size,
        # imagem menor que o declarado = cópia truncada (ext4 pode ser maior que o fs, nunca menor)
        "truncated": offset + blocks * block_size > logical_size,
    }
    if metadata_csum:
        calc = crc32c(sb[:0x3FC])
        # PROVÁVEL: algoritmo do kernel (crc32c(~0, sb, offsetof(s_checksum))); NÃO conferido contra imagem real com metadata_csum
        out["superblock_csum"] = {"stored": f"{stored_csum:#010x}", "computed": f"{calc:#010x}", "ok": calc == stored_csum,
                                  "status": "provável (algoritmo do kernel; não verificado em imagem real)"}
    return out
