#!/usr/bin/env python3
"""N00: baseline da esteira ROM 0.5. Só leitura dos artefatos; grava ENTREGA_ROM_05/baseline.json.

Uso (na raiz do projeto): python ENTREGA_ROM_05/tools/baseline.py
"""
import datetime
import glob
import hashlib
import json
import os
import shutil
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
EXPECTED = {
    "backups/session_20261127_175531/system.img": "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49",
    "firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img": "4d3c356a",
    "backups/apk/34_launcher_deb85548eede.apk": "deb85548eede0fba7841fd4914bfd31e38dcced041890e2b23488016f3daa6e0",
    "backups/apk/33_launcher_1ab4e749d71c.apk": "1ab4e749",
}
EXTRA = ["backups/**/boot.img", "backups/**/recovery.img", "backups/**/carconfig.img",
         "backups/**/mmcblk0_head_64MiB.img", "firmware/ota_build_20261209/*.zip"]


def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 22), b""):
            h.update(b)
    return h.hexdigest()


def git(*a):
    return subprocess.run(["git", *a], cwd=ROOT, capture_output=True, text=True, encoding="utf-8").stdout.strip()


def main():
    files = dict(EXPECTED)
    for pat in EXTRA:
        for p in glob.glob(os.path.join(ROOT, pat), recursive=True):
            files.setdefault(os.path.relpath(p, ROOT).replace("\\", "/"), None)
    out = []
    for rel, exp in files.items():
        p = os.path.join(ROOT, rel)
        if not os.path.isfile(p):
            out.append({"path": rel, "exists": False, "expected": exp, "ok": False})
            continue
        h = sha(p)
        out.append({"path": rel, "exists": True, "size": os.path.getsize(p), "sha256": h, "expected": exp,
                    "ok": None if exp is None else h.startswith(exp)})
    ver = dict(ln.strip().split("=", 1) for ln in open(os.path.join(ROOT, "android/version.properties"), encoding="utf-8")
               if "=" in ln and not ln.startswith("#"))
    disks = {}
    for d in ("C:\\", "F:\\"):
        try:
            disks[d] = shutil.disk_usage(d).free
        except OSError:
            disks[d] = None
    r = {"when": datetime.datetime.now().astimezone().isoformat(timespec="seconds"), "head": git("rev-parse", "HEAD"),
         "status": git("status", "--short").splitlines(), "version": ver, "free_bytes": disks, "files": out,
         "ok": all(x["ok"] is not False for x in out)}
    dst = os.path.join(ROOT, "ENTREGA_ROM_05", "baseline.json")
    with open(dst, "w", encoding="utf-8") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
    print("OK" if r["ok"] else "DIVERGENTE", len(out), "arquivos;", [x["path"] for x in out if x["ok"] is False])
    return 0 if r["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
