"""Allwinner IMAGEWTY (imagens PhoenixSuit / PhoenixCard / LiveSuit).

Estrutura (documentada publicamente; ver docs/research/FIRMWARE_RESEARCH.md):
  - cabeçalho de imagem (1024 bytes) com magic "IMAGEWTY", versões, contagem de arquivos;
  - tabela de cabeçalhos de arquivo (1024 bytes cada): maintype (8), subtype (16), nome (256),
    tamanhos e offset do conteúdo.
Muitas imagens são CRIPTOGRAFADAS (RC6) — nesse caso o magic não aparece em claro e este módulo
apenas reporta "encrypted". Não implementamos descriptografia nesta fase.

STATUS: EXPERIMENTAL. Validado apenas contra imagens sintéticas (tests/). Precisa ser conferido com
uma imagem real antes de qualquer uso para reconstrução.
"""
from __future__ import annotations

import hashlib
import struct
from pathlib import Path

from . import pathguard

MAGIC = b"IMAGEWTY"
IMG_HDR_SIZE = 1024
FILE_HDR_SIZE = 1024

# Cabeçalho de imagem, formato v1/v3 (layout comum em ferramentas livres como OpenixCard/awutils):
#  0  magic[8]
#  8  header_version u32 (0x0100 ou 0x0300)
# 12  header_size u32
# 16  ram_base u32
# 20  version u32
# 24  image_size u32
# 28  image_header_size u32
# v1: 32 pid u32, 36 vid u32, 40 hardware_id u32, 44 firmware_id u32, 48 val1 u32, 52 val1024 u32,
#     56 num_files u32, 60 val1024_2, 64..76 val0 x4
# v3: igual ao v1 com um campo extra (unknown) após image_header_size → offsets deslocados em 4
_V1 = struct.Struct("<8sIIIIII IIIIII I")


def parse(path: str | Path) -> dict:
    p = Path(path)
    file_size = p.stat().st_size
    with p.open("rb") as f:
        hdr = f.read(IMG_HDR_SIZE)
        if len(hdr) < IMG_HDR_SIZE:
            raise ValueError(f"arquivo truncado: {len(hdr)} bytes < cabeçalho IMAGEWTY de {IMG_HDR_SIZE}")
        if not hdr.startswith(MAGIC):
            return {"path": str(p), "format": "allwinner-imagewty", "encrypted": True,
                    "note": "magic IMAGEWTY ausente em claro: imagem provavelmente criptografada (RC6) — use OpenixCard"}
        hv = struct.unpack_from("<I", hdr, 8)[0]
        shift = 4 if hv == 0x0300 else 0
        (_, header_version, header_size, ram_base, version, image_size, image_header_size) = struct.unpack_from("<8sIIIIII", hdr, 0)
        pid, vid, hw_id, fw_id, _v1, _v1024, num_files = struct.unpack_from("<IIIIIII", hdr, 32 + shift)
        info = {
            "path": str(p), "format": "allwinner-imagewty", "encrypted": False,
            "header_version": hex(header_version), "header_size": header_size, "version": hex(version),
            "image_size": image_size, "pid": hex(pid), "vid": hex(vid), "hardware_id": hex(hw_id),
            "firmware_id": hex(fw_id), "num_files": num_files, "files": [], "file_size": file_size,
            "image_size_matches_file": image_size == file_size,
        }
        if num_files > 4096:
            info["error"] = "num_files implausível — layout diferente do esperado"
            return info
        table_end = IMG_HDR_SIZE + num_files * FILE_HDR_SIZE
        if table_end > file_size:
            raise ValueError(f"tabela de {num_files} arquivos ({table_end} bytes) ultrapassa o arquivo ({file_size}): imagem truncada")
        info["table_end"] = table_end
        for i in range(num_files):
            f.seek(IMG_HDR_SIZE + i * FILE_HDR_SIZE)
            fh = f.read(FILE_HDR_SIZE)
            info["files"].append(_parse_file_header(fh, header_version))
    return info


def _parse_file_header(fh: bytes, header_version: int) -> dict:
    # layout: filename_len u32, total_header_size u32, maintype[8], subtype[16], depois:
    #  v1: unknown u32, stored_length u32, original_length u32, offset u32, unknown u32, filename[256]
    #  v3: unknown u32, filename[256], stored_length u32, pad u32, original_length u32, pad u32, offset u32
    name_len, total_hdr = struct.unpack_from("<II", fh, 0)
    maintype = fh[8:16].rstrip(b"\0").decode("latin1")
    subtype = fh[16:32].rstrip(b"\0").decode("latin1")
    if header_version == 0x0300:
        name = fh[36:36 + 256].split(b"\0")[0].decode("latin1")
        stored, _, original, _, offset = struct.unpack_from("<IIIII", fh, 36 + 256)
    else:
        _, stored, original, offset, _ = struct.unpack_from("<IIIII", fh, 32)
        name = fh[52:52 + 256].split(b"\0")[0].decode("latin1")
    return {"maintype": maintype, "subtype": subtype, "filename": name,
            "stored_length": stored, "original_length": original, "offset": offset}


def extract(path: str | Path, outdir: str | Path, *, roots=None, input_sha256: str | None = None) -> list[dict]:
    """Extrai os arquivos em claro. Entrada fora dos limites do arquivo (offset+tamanho), sobreposta à tabela de
    cabeçalhos ou de nome inválido NÃO é extraída (status explícito). Cada entrada ok traz o SHA-256 do conteúdo extraído.
    O checksum interno da IMAGEWTY não é verificado (formato real não validado)."""
    info = parse(path)
    if info.get("encrypted") or info.get("error"):
        raise ValueError(info.get("note") or info.get("error"))
    size = Path(path).stat().st_size
    table_end = info.get("table_end", IMG_HDR_SIZE)
    need = sum(e["original_length"] for e in info["files"] if e["offset"] + max(e["original_length"], e["stored_length"]) <= size)
    pathguard.check_output(outdir, need_bytes=need, roots=roots, input_path=path, input_sha256=input_sha256)
    out = Path(outdir)
    out.mkdir(parents=True, exist_ok=True)
    written, used = [], set()
    with open(path, "rb") as f:
        for e in info["files"]:
            if e["offset"] < table_end:
                e["status"] = "sobrepoe-cabecalho"
                written.append(e)
                continue
            if e["offset"] + max(e["original_length"], e["stored_length"]) > size:
                e["status"] = "fora-dos-limites"
                written.append(e)
                continue
            safe = pathguard.safe_member_name(e["subtype"] or e["filename"], used)
            f.seek(e["offset"])
            data = f.read(e["original_length"])
            (out / safe).write_bytes(data)
            e["status"] = "ok"
            e["extracted_as"] = safe
            e["sha256"] = hashlib.sha256(data).hexdigest()
            written.append(e)
    return written


def build_synthetic(dst: str | Path, files: list[tuple[str, str, bytes]], *, roots=None) -> None:
    """Gera uma IMAGEWTY v1 NÃO criptografada (apenas para testes do parser)."""
    pathguard.check_output(dst, need_bytes=sum(len(c) + 512 for _, _, c in files) + IMG_HDR_SIZE * (len(files) + 1), roots=roots)
    n = len(files)
    data_off = IMG_HDR_SIZE + n * FILE_HDR_SIZE
    hdr = bytearray(IMG_HDR_SIZE)
    struct.pack_into("<8sIIIIII", hdr, 0, MAGIC, 0x0100, IMG_HDR_SIZE, 0x04D00000, 0x100234, 0, IMG_HDR_SIZE)
    struct.pack_into("<IIIIIII", hdr, 32, 0x1234, 0x8743, 0x100, 0x100, 1, 1024, n)
    blob = bytearray(hdr)
    payload = bytearray()
    for maintype, subtype, content in files:
        fh = bytearray(FILE_HDR_SIZE)
        name = (subtype + ".fex").encode()
        struct.pack_into("<II8s16s", fh, 0, len(name), FILE_HDR_SIZE, maintype.encode(), subtype.encode())
        struct.pack_into("<IIIII", fh, 32, 0, len(content), len(content), data_off + len(payload), 0)
        fh[52:52 + len(name)] = name
        blob += fh
        payload += content
        payload += bytes((-len(content)) % 512)
    blob += payload
    struct.pack_into("<I", blob, 24, len(blob))
    Path(dst).write_bytes(bytes(blob))
