"""Checker FALSO para os testes de scripts/14_deploy_apk.ps1 (via DEPLOY308_CHECKER). Sem aapt/apksigner; nao le o APK.

Uso identico ao tools/apk_candidate_check.py: fake_checker.py APK --signer SHA256 --installed-vc N
Metadados vem de <APK>.meta.json: {"package": "...", "versionCode": N, "signer": "<sha256>" (opcional)}.
Reproduz as regras que o script depende: vc <= instalado reprova (rc 1), assinante divergente reprova (rc 1),
sem metadados => rc 2 (erro de ferramenta). O sha256 e o do arquivo de verdade.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

ap = argparse.ArgumentParser()
ap.add_argument("apk")
ap.add_argument("--signer", required=True)
ap.add_argument("--installed-vc", type=int, required=True)
a = ap.parse_args()
apk = Path(a.apk)
meta_p = Path(str(apk) + ".meta.json")
if not apk.is_file() or not meta_p.is_file():
    print(json.dumps({"ok": False, "error": "fake_checker: sem APK ou metadados"}), file=sys.stderr)
    sys.exit(2)
meta = json.loads(meta_p.read_text(encoding="utf-8"))
v = []
signer = meta.get("signer", a.signer)
if signer.lower() != a.signer.lower():
    v.append("assinante %s != esperado %s" % (signer, a.signer))
if meta["versionCode"] <= a.installed_vc:
    v.append("versionCode %d nao e maior que o instalado %d" % (meta["versionCode"], a.installed_vc))
out = {"file": apk.name, "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(), "versionCode": meta["versionCode"],
       "installed_versionCode": a.installed_vc, "package": meta["package"], "ok": not v, "violations": v, "fake": True}
print(json.dumps(out))
sys.exit(0 if not v else 1)
