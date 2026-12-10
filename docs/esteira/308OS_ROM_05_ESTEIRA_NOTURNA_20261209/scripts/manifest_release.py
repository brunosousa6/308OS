#!/usr/bin/env python3
"""Gera manifest e SHA256 para UMA pasta de release, sem tocar em firmware/dispositivos.

ATENÇÃO: isso NÃO prova integridade ext4, OTA, assinatura ou boot. Apenas hashes locais.
A pasta de manifestos deve ficar FORA da pasta de fontes para evitar autorreferência.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import tempfile
from pathlib import Path


def is_inside(child: Path, parent: Path) -> bool:
    try:
        child.relative_to(parent)
        return True
    except ValueError:
        return False


def sha256(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as fh:
        for data in iter(lambda: fh.read(4 * 1024 * 1024), b""):
            h.update(data)
    return h.hexdigest()


def atomic_write(path: Path, value: bytes, replace: bool) -> None:
    if path.exists() and not replace:
        raise ValueError(f"recusado: manifesto existente {path}; use novo diretório de saída")
    fd, name = tempfile.mkstemp(prefix=".manifest_", suffix=".part", dir=str(path.parent))
    try:
        with os.fdopen(fd, "wb") as f:
            f.write(value)
            f.flush()
            os.fsync(f.fileno())
        os.replace(name, path)
    finally:
        if os.path.exists(name):
            os.unlink(name)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--source", type=Path, required=True, help="Pasta que JÁ contém os artefatos reais")
    ap.add_argument("--output-dir", type=Path, required=True, help="Pasta SEPARADA para manifestos")
    ap.add_argument("--replace", action="store_true", help="Permite substituir SOMENTE os dois arquivos de manifesto")
    args = ap.parse_args()
    root, dest = args.source.expanduser().resolve(), args.output_dir.expanduser().resolve()
    if not root.is_dir():
        ap.error("--source não é diretório existente")
    if is_inside(dest, root) or is_inside(root, dest):
        ap.error("--output-dir deve ser separado, nem dentro nem ancestral de --source")
    if not dest.is_dir():
        ap.error("--output-dir precisa existir (não é criado automaticamente)")
    manifest_path, sums_path = dest / "MANIFEST_RELEASE.json", dest / "SHA256SUMS.txt"
    if not args.replace and (manifest_path.exists() or sums_path.exists()):
        ap.error("arquivos de manifesto já existem; use outra pasta de saída")
    items = []
    for f in sorted(root.rglob("*")):
        if f.is_symlink():
            ap.error(f"link simbólico não autorizado no staging: {f}")
        if f.is_file():
            if f.name.endswith(".part"):
                ap.error(f"arquivo parcial encontrado: {f}")
            rel = f.relative_to(root).as_posix()
            if "\n" in rel or "\r" in rel:
                ap.error(f"nome de arquivo inválido: {rel!r}")
            items.append({"path": rel, "size_bytes": f.stat().st_size, "sha256": sha256(f)})
    if not items:
        ap.error("pasta de release vazia")
    manifest = {
        "schema": "308os-release-files-1",
        "status": "HASHES_DE_ARQUIVOS_APENAS_NAO_E_ROM_APROVADA",
        "source": str(root),
        "count": len(items),
        "files": items,
    }
    payload = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    sums = "".join(f"{i['sha256']}  {i['path']}\n" for i in items).encode("utf-8")
    atomic_write(manifest_path, payload, args.replace)
    atomic_write(sums_path, sums, args.replace)
    print(json.dumps({"files_hashed": len(items), "total_bytes": sum(i["size_bytes"] for i in items),
                      "manifest": str(manifest_path), "sums": str(sums_path),
                      "aviso": "Somente hashes. Gates de filesystem/assinatura/boot são separados."},
                     ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
