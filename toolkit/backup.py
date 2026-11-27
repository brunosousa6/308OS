"""Backup Manager — coleta de arquivos autorizados (APKs, libs, configs), manifesto com SHA-256,
retomada segura e verificação. Partições inteiras: scripts/07_backup_partitions.ps1 (autorização + MapHash).

Diretório de backup:  backups/<nome>/manifest.json  +  arquivos
"""
from __future__ import annotations

import hashlib
import json
import time
from pathlib import Path

from .device import Backend

ROOT = Path(__file__).resolve().parent.parent
BACKUPS = ROOT / "backups"

# Coleta permitida: só arquivos de sistema/plataforma. Nada de /data/data, /sdcard, contas, mídia pessoal.
ALLOWED_PREFIXES = ("/system/", "/vendor/", "/proc/config.gz", "/default.prop", "/init", "/ueventd")
DENIED = ("/data/", "/sdcard", "/storage/", "/mnt/", "/dev/block/")


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def is_allowed(remote: str) -> bool:
    return remote.startswith(ALLOWED_PREFIXES) and not remote.startswith(DENIED) and ".." not in remote


class BackupSet:
    def __init__(self, path: Path) -> None:
        self.path = path
        self.manifest_path = path / "manifest.json"
        self.manifest = json.loads(self.manifest_path.read_text(encoding="utf-8")) if self.manifest_path.exists() else \
            {"created": time.strftime("%Y-%m-%dT%H:%M:%S"), "kind": "files", "items": {}, "simulated": None}

    def save(self) -> None:
        self.path.mkdir(parents=True, exist_ok=True)
        self.manifest["updated"] = time.strftime("%Y-%m-%dT%H:%M:%S")
        self.manifest_path.write_text(json.dumps(self.manifest, indent=2, ensure_ascii=False), encoding="utf-8")

    def log(self, msg: str) -> None:
        self.path.mkdir(parents=True, exist_ok=True)
        with (self.path / "backup.log").open("a", encoding="utf-8") as f:
            f.write(f"{time.strftime('%Y-%m-%d %H:%M:%S')} {msg}\n")


def collect_files(b: Backend, remotes: list[str], name: str, base: Path = BACKUPS, retries: int = 2) -> dict:
    bs = BackupSet(base / name)
    if bs.manifest["simulated"] is None:
        bs.manifest["simulated"] = b.simulated
    elif bs.manifest["simulated"] != b.simulated:
        raise ValueError("não misture coleta simulada e real no mesmo backup")
    summary = {"ok": 0, "skipped": 0, "failed": 0, "denied": 0}
    for r in remotes:
        if not is_allowed(r):
            bs.log(f"NEGADO {r}")
            summary["denied"] += 1
            continue
        local = bs.path / "files" / r.lstrip("/")
        prev = bs.manifest["items"].get(r)
        if prev and prev.get("status") == "ok" and local.exists() and local.stat().st_size == prev["size"] and sha256_file(local) == prev["sha256"]:
            summary["skipped"] += 1
            continue
        item = {"remote": r, "local": str(local.relative_to(bs.path)), "status": "pending"}
        for attempt in range(retries + 1):
            try:
                b.pull(r, local)
                item.update(status="ok", size=local.stat().st_size, sha256=sha256_file(local), attempts=attempt + 1)
                break
            except OSError as ex:
                item.update(status="failed", error=str(ex), attempts=attempt + 1)
                bs.log(f"falha {r} tentativa {attempt + 1}: {ex}")
        bs.manifest["items"][r] = item
        summary["ok" if item["status"] == "ok" else "failed"] += 1
        bs.save()
    bs.save()
    bs.log(f"coleta concluída {summary}")
    return {"path": str(bs.path), **summary}


def verify(path: Path) -> dict:
    """Verifica manifesto de arquivos (toolkit) ou de partições (scripts/07). Detecta .part e divergências."""
    m = json.loads((path / "manifest.json").read_text(encoding="utf-8"))
    results = []
    for key, it in m.get("items", {}).items():
        if "local" in it:
            f = path / it["local"]
            expected = it.get("size")
        else:   # manifesto de partição (scripts/07)
            f = path / f"{key}.img"
            expected = it.get("expected_size")
        r = {"item": key, "status": it.get("status"), "exists": f.exists(), "size_ok": False, "sha_ok": False}
        if f.exists():
            r["size_ok"] = expected is None or f.stat().st_size == int(expected)
            r["sha_ok"] = sha256_file(f) == it.get("sha256")
        r["ok"] = r["exists"] and r["size_ok"] and r["sha_ok"] and str(it.get("status", "")).startswith("ok")
        results.append(r)
    partials = [str(p.relative_to(path)) for p in path.rglob("*.part")]
    return {"path": str(path), "simulated": m.get("simulated"), "items": results, "partials": partials,
            "all_ok": bool(results) and all(r["ok"] for r in results) and not partials}


def catalog(base: Path = BACKUPS) -> list[dict]:
    out = []
    if not base.exists():
        return out
    for d in sorted(p for p in base.iterdir() if p.is_dir()):
        mf = d / "manifest.json"
        if not mf.exists():
            continue
        m = json.loads(mf.read_text(encoding="utf-8"))
        items = m.get("items", {})
        size = sum(int(i.get("size") or 0) for i in items.values())
        out.append({"name": d.name, "path": str(d), "kind": "partitions" if "map_hash" in m else m.get("kind", "files"),
                    "simulated": m.get("simulated"), "items": len(items), "bytes": size,
                    "created": m.get("created"), "map_hash": m.get("map_hash")})
    return out
