#!/usr/bin/env python3
"""N00 da esteira ROM 0.6: baseline só de leitura. Grava ENTREGA_ROM_06/baseline.json.

Prova que a 0.6 não tocou a 0.5: confere os hashes da imagem candidata 0.5, da staging usb_ROM_05 (SHA256SUMS.txt e cada arquivo
que ele lista), da receita/flags/scripts 0.5 e dos originais (system.img NWD, ROM 0.4). Não escreve em nenhum desses arquivos.
Uso (na raiz do projeto): python ENTREGA_ROM_06/tools/baseline.py
"""
import datetime
import glob
import hashlib
import json
import os
import shutil
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
B05 = "firmware/builds/308os-7.1-0.5-integrado/system_308os-7.1-0.5-integrado.img"
S05 = "firmware/builds/usb_ROM_05/308OS_STAGING/ROM_05"
H05 = "95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c"
H_ORIG = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
EXPECTED = {   # caminho -> sha256 completo (ou prefixo) esperado; None = só registrar
    "backups/session_20261127_175531/system.img": H_ORIG,
    "firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img": "4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc",
    B05: H05,
    S05 + "/SHA256SUMS.txt": None,
    "backups/apk/35_launcher_8ec317e21dab.apk": "8ec317e21dab",
}
# congeladas da 0.5: só registrar (a comparação entre rodadas é do diff deste JSON)
FROZEN_05 = ["rom/make_recipe_05.py", "rom/build_05.sh", "rom/negative_control_05.sh", "rom/ota/stage_05.py",
             "rom/overlay/308os_rom_features.json", "rom/308os-7.1-0.5-integrado.json", "rom/308os-7.1-0.5-dryrun.json",
             "ENTREGA_ROM_05/gates.json", "ENTREGA_ROM_05/manifest_release.json", "ENTREGA_ROM_05/SHA256SUMS_ROM_05.txt"]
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


def entry(rel, exp, cache):
    p = os.path.join(ROOT, rel)
    if not os.path.isfile(p):
        return {"path": rel, "exists": False, "expected": exp, "ok": False}
    key = (os.path.getsize(p), rel)
    h = cache.get(rel) or sha(p)
    cache[rel] = h
    return {"path": rel, "exists": True, "size": key[0], "sha256": h, "expected": exp, "ok": None if exp is None else h.startswith(exp)}


def main():
    cache, out, seen = {}, [], set()

    def add(rel, exp):
        if rel not in seen:
            seen.add(rel)
            out.append(entry(rel, exp, cache))
    for rel, exp in EXPECTED.items():
        add(rel, exp)
    sums = os.path.join(ROOT, S05, "SHA256SUMS.txt")
    if os.path.isfile(sums):   # cada arquivo da staging 0.5 tem de bater com o que o SHA256SUMS dela diz
        for ln in open(sums, encoding="utf-8").read().splitlines():
            if ln.strip():
                h, rel = ln.split("  ", 1)
                add(f"{S05}/{rel}", h)
    for rel in FROZEN_05:
        add(rel, None)
    for pat in EXTRA:
        for p in glob.glob(os.path.join(ROOT, pat), recursive=True):
            add(os.path.relpath(p, ROOT).replace("\\", "/"), None)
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
         "rom05_intacta": all(x["ok"] is not False for x in out if x["path"] in (B05, S05 + "/SHA256SUMS.txt") or x["path"].startswith(S05 + "/")),
         "ok": all(x["ok"] is not False for x in out)}
    with open(os.path.join(ROOT, "ENTREGA_ROM_06", "baseline.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("OK" if r["ok"] else "DIVERGENTE", len(out), "arquivos; rom05_intacta =", r["rom05_intacta"], [x["path"] for x in out if x["ok"] is False])
    return 0 if r["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
