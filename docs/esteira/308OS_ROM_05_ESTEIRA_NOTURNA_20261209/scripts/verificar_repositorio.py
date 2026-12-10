#!/usr/bin/env python3
"""Auditoria SOMENTE LEITURA do workspace 308OS no PC de desenvolvimento.

Não acessa ADB, GitHub, rede, USB, partições, nem modifica o repo.
O SHA do system original é verificado somente com --hash-original.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import subprocess
from pathlib import Path

FILES = [
    "CLAUDE.md",
    "SESSION_HANDOFF.md",
    "docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md",
    "docs/field/PACOTE_APP_VC34.md",
    "docs/recovery/RECOVERY_READINESS.md",
    "docs/firmware/K2001N_HARDWARE_MATRIX.md",
    "docs/research/NWD_REVERSE_ENGINEERING.md",
    "docs/research/NWD_CANSETTING_RE_2.md",
    "rom/308os-7.1-0.4-minimo.json",
    "rom/inject.sh",
    "rom/check_images.sh",
    "rom/ota/build_ota.py",
    "rom/ota/update-binary.sh",
    "scripts/14_deploy_apk.ps1",
    "scripts/16_backup_copy.ps1",
    "android/version.properties",
]
ORIGINAL = "backups/session_20261127_175531/system.img"
EXPECTED_ORIGINAL_SHA256 = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as f:
        while block := f.read(4 * 1024 * 1024):
            digest.update(block)
    return digest.hexdigest()


def git_command(root: Path, *args: str) -> str:
    try:
        p = subprocess.run(["git", "-C", str(root), *args], capture_output=True, text=True, timeout=30)
        return p.stdout.strip() if p.returncode == 0 else "indisponível"
    except (FileNotFoundError, subprocess.TimeoutExpired):
        return "indisponível"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--root", required=True, type=Path, help="Raiz real do repositório 308OS")
    ap.add_argument("--hash-original", action="store_true", help="Calcula SHA-256 real do system original (~2 GiB)")
    ap.add_argument("--strict", action="store_true", help="Sai com rc 2 se houver arquivo de projeto faltante")
    args = ap.parse_args()
    root = args.root.expanduser().resolve()
    if not root.is_dir():
        print(json.dumps({"erro": "repo_root_inexistente", "root": str(root)}, ensure_ascii=False, indent=2))
        return 2

    files = [{"arquivo": name, "existe": (root / name).is_file()} for name in FILES]
    orig = root / ORIGINAL
    original = {"path": ORIGINAL, "existe": orig.is_file(), "sha256_esperado": EXPECTED_ORIGINAL_SHA256}
    if orig.is_file():
        original["size_bytes"] = orig.stat().st_size
    if args.hash_original and orig.is_file():
        original["sha256_real"] = sha256(orig)
        original["confere"] = original["sha256_real"] == EXPECTED_ORIGINAL_SHA256
    else:
        original["hash_nao_executado"] = True
    version_path = root / "android/version.properties"
    version = {}
    if version_path.is_file():
        for line in version_path.read_text(encoding="utf-8").splitlines():
            if "=" in line and not line.startswith("#"):
                k, v = line.split("=", 1)
                version[k.strip()] = v.strip()
    report = {
        "tipo": "PRECHECK_LOCAL_SOMENTE_LEITURA",
        "repo": str(root),
        "git_head": git_command(root, "rev-parse", "HEAD"),
        "git_dirty": None if git_command(root, "status", "--porcelain") == "indisponível" else bool(git_command(root, "status", "--porcelain")),
        "version": version,
        "arquivos": files,
        "original": original,
        "nota": "Não testa ROM nem recovery; só inventário local. Hash deve ser executado para validar original.",
    }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if args.strict and any(not x["existe"] for x in files):
        return 2
    if args.hash_original and orig.is_file() and not original.get("confere"):
        return 3
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
