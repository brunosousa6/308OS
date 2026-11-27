"""Leitura do superblock ext4 (somente metadados). Extração completa: 7-Zip ou WSL debugfs."""
from __future__ import annotations

import struct
import uuid
from pathlib import Path


def read_superblock(path: str | Path, offset: int = 0) -> dict:
    with open(path, "rb") as f:
        f.seek(offset + 1024)
        sb = f.read(1024)
    if len(sb) < 1024 or sb[56:58] != b"\x53\xef":
        raise ValueError("superblock ext2/3/4 não encontrado")
    inodes, blocks_lo, _r, free_blocks_lo, free_inodes, first_data, log_block = struct.unpack_from("<IIIIIII", sb, 0)
    feature_compat, feature_incompat, feature_ro = struct.unpack_from("<III", sb, 92)
    blocks_hi = struct.unpack_from("<I", sb, 0x150)[0] if feature_incompat & 0x80 else 0
    block_size = 1024 << log_block
    blocks = blocks_lo | (blocks_hi << 32)
    return {
        "block_size": block_size, "blocks": blocks, "size_bytes": blocks * block_size,
        "inodes": inodes, "free_blocks": free_blocks_lo, "free_inodes": free_inodes,
        "uuid": str(uuid.UUID(bytes=sb[104:120])),
        "volume_name": sb[120:136].rstrip(b"\0").decode("latin1"),
        "last_mounted": sb[136:200].rstrip(b"\0").decode("latin1"),
        "has_journal": bool(feature_compat & 0x4), "extents": bool(feature_incompat & 0x40),
        "64bit": bool(feature_incompat & 0x80), "metadata_csum": bool(feature_ro & 0x400),
    }
