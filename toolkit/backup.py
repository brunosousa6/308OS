"""Backup Manager — coleta de arquivos autorizados (APKs, libs, configs), manifesto com SHA-256,
retomada segura e verificação. Partições inteiras: scripts/07_backup_partitions.ps1 (autorização + MapHash).

Estados de cada arquivo coletado: ok | recovered (entregue completo e verificado após nova tentativa) | failed | excluded (com motivo,
em manifest["excluded"]). Estado da coleta (summary["status"]): ok | recovered | partial | failed — vem da verificação de CADA artefato
(existe, tamanho > 0, == tamanho esperado quando conhecido), nunca do estado da conexão.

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


def step_status(ok: int, recovered: int, failed: int, partial: int = 0) -> str:
    """Agregação por artefato (espelho de Get-308StepVerdict): excluídos com motivo não reprovam, mas nada entregue => failed."""
    delivered = ok + recovered + partial
    if failed:
        return "partial" if delivered else "failed"
    if partial:
        return "partial"
    if not delivered:
        return "failed"
    return "recovered" if recovered else "ok"


def collect_files(b: Backend, remotes: list[str], name: str, base: Path = BACKUPS, retries: int = 2,
                  expected_sizes: dict[str, int] | None = None) -> dict:
    """Coleta arquivos autorizados. Cada tentativa é verificada (tamanho > 0 e == esperado, quando conhecido); falha => nova tentativa;
    entregue após nova tentativa => 'recovered'. Recusados pela lista de permissões ficam em manifest["excluded"] com motivo."""
    bs = BackupSet(base / name)
    if bs.manifest["simulated"] is None:
        bs.manifest["simulated"] = b.simulated
    elif bs.manifest["simulated"] != b.simulated:
        raise ValueError("não misture coleta simulada e real no mesmo backup")
    expected_sizes = expected_sizes or {}
    summary = {"ok": 0, "recovered": 0, "skipped": 0, "failed": 0, "denied": 0}
    for r in remotes:
        if not is_allowed(r):
            bs.log(f"NEGADO {r}")
            bs.manifest.setdefault("excluded", {})[r] = "guarda: caminho fora das listas permitidas (/system, /vendor, ...)"
            summary["denied"] += 1
            continue
        local = bs.path / "files" / r.lstrip("/")
        prev = bs.manifest["items"].get(r)
        if prev and prev.get("status") in ("ok", "recovered") and local.exists() and local.stat().st_size == prev["size"] and sha256_file(local) == prev["sha256"]:
            summary["skipped"] += 1
            continue
        exp = expected_sizes.get(r)
        item = {"remote": r, "local": str(local.relative_to(bs.path)), "status": "pending", "expected_size": exp}
        for attempt in range(retries + 1):
            part = local.with_suffix(local.suffix + ".part")
            reason = None
            try:
                b.pull(r, local)
                size = local.stat().st_size if local.exists() else -1
                if size < 0:
                    reason = "arquivo ausente após o pull"
                elif size == 0:
                    reason = "size-zero"
                elif exp is not None and size != exp:
                    reason = f"size-mismatch: {size} != esperado {exp}"
            except (OSError, subprocess.TimeoutExpired) as ex:   # timeout = falha da partição/arquivo, não derruba a coleta
                reason = redact(str(ex))
            if reason is None:
                item.update(status="ok" if attempt == 0 else "recovered", size=local.stat().st_size, sha256=sha256_file(local),
                            attempts=attempt + 1, error=None)
                break
            item.update(status="failed", error=reason, attempts=attempt + 1)
            bs.log(f"falha {r} tentativa {attempt + 1}: {reason}")
            part.unlink(missing_ok=True)       # nada de .part órfão
            if reason.startswith(("size-", "arquivo ausente")):
                local.unlink(missing_ok=True)  # arquivo truncado/vazio não pode ficar com cara de coletado
        bs.manifest["items"][r] = item
        if item["status"] == "failed":
            summary["failed"] += 1
        else:
            summary["ok"] += 1
            summary["recovered"] += item["status"] == "recovered"
        bs.save()
    summary["status"] = "ok" if not remotes else step_status(summary["ok"] - summary["recovered"] + summary["skipped"],
                                                             summary["recovered"], summary["failed"])
    bs.save()
    bs.log(f"coleta concluída {summary}")
    return {"path": str(bs.path), **summary}


HASH_POLICY = "sha1-origin+sha256"
RECOVERY_NOTE = "integridade/cobertura do backup não comprovam recuperação; restauração nunca testada (docs/recovery/RECOVERY_PLAN.md)"


def sha1_file(p: Path) -> str:
    h = hashlib.sha1()  # noqa: S324 - verificação de transporte contra o sha1sum da central, não hash de armazenamento
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def verify(path: Path, accept_hash_policy: bool = False) -> dict:
    """Verifica manifesto de arquivos (toolkit) ou de partições (scripts/07). Detecta .part e divergências.

    Manifesto de PARTIÇÕES (tem map_hash): "INTEGRO" só com TODAS as partições não pessoais do mapa
    (manifest.map_partitions) presentes, status 'ok', arquivo/tamanho/SHA-256 conferidos e remote_algo == 'sha256sum'
    ('simulated' em manifesto simulado). md5sum/sha1sum/ok-unverified/cobertura desconhecida => no máximo "PARCIAL".
    Espelho de scripts/08_verify_backups.ps1. Integridade NÃO prova que a restauração seja possível (recovery_status, separado).

    Política 'sha1-origin+sha256' (D1 PENDENTE; o padrão não muda): o SHA-1 de origem (sha1sum da central) é SEMPRE comparado com o
    SHA-1 recalculado aqui (divergência => FAIL). Só com accept_hash_policy=True (opt-in explícito) o item vale OK e o resultado traz
    status_basis = 'opt-in:sha1-origin+sha256'. Leitura dupla divergente => FAIL; pedida e não concluída => no máximo PARCIAL.
    """
    m = json.loads((path / "manifest.json").read_text(encoding="utf-8"))
    is_parts = "map_hash" in m
    simulated = bool(m.get("simulated"))
    want_algo = "simulated" if simulated else "sha256sum"
    results = []
    items = m.get("items", {})
    if isinstance(items, list):   # boot_regions (scripts/11): lista; 'absent' = arquivo opcional que não existe na central
        items = {i["name"]: i for i in items if isinstance(i, dict) and i.get("name") and i.get("status") != "absent"}
    for key, it in items.items():
        if "local" in it:
            f = path / it["local"]
            expected = it.get("size")
        else:   # manifesto de partição (scripts/07) ou boot_regions (scripts/11: <nome>.img, campo size)
            f = path / f"{key}.img"
            expected = it.get("expected_size", it.get("size"))
        status = str(it.get("status", ""))
        is_pol = it.get("hash_policy") == HASH_POLICY
        r = {"item": key, "status": it.get("status"), "remote_algo": it.get("remote_algo"), "hash_policy": it.get("hash_policy", "default"),
             "exists": f.exists(), "size_ok": False, "sha_ok": False, "origin_sha1_ok": None, "double_read": None}
        if f.exists():
            r["size_ok"] = expected is None or f.stat().st_size == int(expected)
            r["sha_ok"] = sha256_file(f) == it.get("sha256")
            if is_pol:
                l1 = sha1_file(f)
                if it.get("remote_algo") == "sha1sum" and it.get("remote_hash"):
                    r["origin_sha1_ok"] = l1 == it["remote_hash"]
                elif it.get("remote_algo") == "simulated":   # simulado: só consistência local, não é hash de origem real
                    r["origin_sha1_ok"] = bool(it.get("local_sha1")) and l1 == it["local_sha1"]
        dr = it.get("double_read")
        if dr:
            r["double_read"] = "match" if dr.get("done") and dr.get("match") else ("MISMATCH" if dr.get("done") else "not-done")
        ok_status = status.startswith("ok") if is_parts else (status.startswith("ok") or status == "recovered")
        intact = r["exists"] and r["size_ok"] and r["sha_ok"] and ok_status
        if is_parts:
            policy_ok = is_pol and status == "ok" and r["origin_sha1_ok"] is True and (simulated or it.get("remote_algo") == "sha1sum")
            if not intact:
                r["verdict"] = "FAIL"
            elif is_pol and r["origin_sha1_ok"] is False:
                r["verdict"] = "FAIL"       # SHA-1 de origem != SHA-1 local: corrupção, mesmo com opt-in
            elif r["double_read"] == "MISMATCH":
                r["verdict"] = "FAIL"
            elif status == "ok" and it.get("remote_algo") == want_algo:
                r["verdict"] = "OK"
            elif accept_hash_policy and policy_ok and r["double_read"] != "not-done":
                r["verdict"] = "OK"
            else:
                r["verdict"] = "PARCIAL"   # ok-unverified, md5sum/sha1sum (sem opt-in) ou algoritmo ausente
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
        out["excluded"] = m.get("excluded", {})
        return out
    mp = m.get("map_partitions")
    known = isinstance(mp, list)
    required = [x["name"] for x in mp if not x.get("personal") and (x.get("size_bytes") or 0) > 0] if known else []
    ok_names = {r["item"] for r in results if r["verdict"] == "OK"}
    missing = [n for n in required if n not in ok_names]
    cov = {"known": known, "ok": len(required) - len(missing), "required": len(required), "missing_or_not_ok": missing,
           "text": f"{len(required) - len(missing)}/{len(required)}" if known else "desconhecida"}
    sc = m.get("scope")
    scope_cov = None
    if isinstance(sc, dict):
        sreq = list(sc.get("required") or [])
        smiss = [n for n in sreq if n not in ok_names]
        scope_cov = {"declared": sc.get("declared"), "ok": len(sreq) - len(smiss), "required": len(sreq), "missing_or_not_ok": smiss,
                     "text": f"{len(sreq) - len(smiss)}/{len(sreq)}"}
    if any(r["verdict"] == "FAIL" for r in results) or partials or not results:
        status = "PROBLEMAS"
    elif known and not missing and all(r["verdict"] == "OK" for r in results):
        status = "INTEGRO"
    else:
        status = "PARCIAL"
    pol_items = [r for r in results if r["hash_policy"] == HASH_POLICY]
    accepted = bool(accept_hash_policy and pol_items)
    out.update(coverage=cov, scope_coverage=scope_cov, required_remote_algo=want_algo, status=status, all_ok=status == "INTEGRO",
               status_basis=f"opt-in:{HASH_POLICY}" if accepted else "default",
               policy={"hash_policy_items": len(pol_items), "accepted": accepted,
                       "origin_sha1_match": f"{sum(1 for r in pol_items if r['origin_sha1_ok'] is True)}/{len(pol_items)}",
                       "double_read_done": sum(1 for r in results if r["double_read"] in ("match", "MISMATCH")),
                       "double_read_mismatch": sum(1 for r in results if r["double_read"] == "MISMATCH")},
               recovery_status=m.get("recovery_status") or {"status": "não verificado", "note": RECOVERY_NOTE},
               regions_outside_by_name=m.get("regions_outside_by_name", []),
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
        # partições: dict nome -> item; boot_regions (script 11): lista de itens
        values = items.values() if isinstance(items, dict) else items
        size = sum(int(i.get("size") or 0) for i in values if isinstance(i, dict))
        out.append({"name": d.name, "path": str(d), "kind": "partitions" if "map_hash" in m else m.get("kind", "files"),
                    "simulated": m.get("simulated"), "items": len(items), "bytes": size,
                    "created": m.get("created"), "map_hash": m.get("map_hash")})
    return out
