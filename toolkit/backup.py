"""Backup Manager — coleta de arquivos autorizados (APKs, libs, configs), manifesto com SHA-256,
retomada segura e verificação. Partições inteiras: scripts/07_backup_partitions.ps1 (autorização + MapHash).

Diretório de backup:  backups/<nome>/manifest.json  +  arquivos
"""
from __future__ import annotations

import hashlib
import json
import subprocess
import time
from pathlib import Path

from .device import Backend, redact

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
            except (OSError, subprocess.TimeoutExpired) as ex:   # timeout = falha da partição/arquivo, não derruba a coleta
                msg = redact(str(ex))
                item.update(status="failed", error=msg, attempts=attempt + 1)
                bs.log(f"falha {r} tentativa {attempt + 1}: {msg}")
                local.with_suffix(local.suffix + ".part").unlink(missing_ok=True)   # nada de .part órfão
        bs.manifest["items"][r] = item
        summary["ok" if item["status"] == "ok" else "failed"] += 1
        bs.save()
    bs.save()
    bs.log(f"coleta concluída {summary}")
    return {"path": str(bs.path), **summary}


def verify(path: Path) -> dict:
    """Verifica manifesto de arquivos (toolkit) ou de partições (scripts/07). Detecta .part e divergências.

    Manifesto de PARTIÇÕES (tem map_hash): "INTEGRO" só com TODAS as partições não pessoais do mapa
    (manifest.map_partitions) presentes, status 'ok', arquivo/tamanho/SHA-256 conferidos e remote_algo == 'sha256sum'
    ('simulated' em manifesto simulado). md5sum/sha1sum/ok-unverified/cobertura desconhecida => no máximo "PARCIAL".
    Espelho de scripts/08_verify_backups.ps1. Integridade NÃO prova que a restauração seja possível.
    """
    m = json.loads((path / "manifest.json").read_text(encoding="utf-8"))
    is_parts = "map_hash" in m
    simulated = bool(m.get("simulated"))
    want_algo = "simulated" if simulated else "sha256sum"
    results = []
    for key, it in m.get("items", {}).items():
        if "local" in it:
            f = path / it["local"]
            expected = it.get("size")
        else:   # manifesto de partição (scripts/07)
            f = path / f"{key}.img"
            expected = it.get("expected_size")
        status = str(it.get("status", ""))
        r = {"item": key, "status": it.get("status"), "remote_algo": it.get("remote_algo"), "exists": f.exists(), "size_ok": False, "sha_ok": False}
        if f.exists():
            r["size_ok"] = expected is None or f.stat().st_size == int(expected)
            r["sha_ok"] = sha256_file(f) == it.get("sha256")
        intact = r["exists"] and r["size_ok"] and r["sha_ok"] and status.startswith("ok")
        if is_parts:
            if not intact:
                r["verdict"] = "FAIL"
            elif status == "ok" and it.get("remote_algo") == want_algo:
                r["verdict"] = "OK"
            else:
                r["verdict"] = "PARCIAL"   # ok-unverified, md5sum/sha1sum ou algoritmo ausente
            r["ok"] = r["verdict"] == "OK"
        else:
            r["ok"] = intact
        results.append(r)
    partials = [str(p.relative_to(path)) for p in path.rglob("*.part")]
    out = {"path": str(path), "simulated": m.get("simulated"), "items": results, "partials": partials}
    if not is_parts:
        out["all_ok"] = bool(results) and all(r["ok"] for r in results) and not partials
        out["status"] = "INTEGRO" if out["all_ok"] else "PROBLEMAS"
        out["coverage"] = None
        return out
    mp = m.get("map_partitions")
    known = isinstance(mp, list)
    required = [x["name"] for x in mp if not x.get("personal") and (x.get("size_bytes") or 0) > 0] if known else []
    ok_names = {r["item"] for r in results if r["verdict"] == "OK"}
    missing = [n for n in required if n not in ok_names]
    cov = {"known": known, "ok": len(required) - len(missing), "required": len(required), "missing_or_not_ok": missing,
           "text": f"{len(required) - len(missing)}/{len(required)}" if known else "desconhecida"}
    if any(r["verdict"] == "FAIL" for r in results) or partials or not results:
        status = "PROBLEMAS"
    elif known and not missing and all(r["verdict"] == "OK" for r in results):
        status = "INTEGRO"
    else:
        status = "PARCIAL"
    out.update(coverage=cov, required_remote_algo=want_algo, status=status, all_ok=status == "INTEGRO",
               note="Integridade do backup não comprova que a restauração seja possível (restauração: não verificada).")
    return out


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
