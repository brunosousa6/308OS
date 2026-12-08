#!/usr/bin/env python3
"""B3 (V6): verificador de APK candidato, somente leitura e offline (nao fala com aparelho nem AVD).

Uso:
  python tools/apk_candidate_check.py APK --signer SHA256 --installed-vc N [--sdk DIR] [--git-sha SHA] [--out ARQ.json]

Verifica com apksigner/aapt do SDK: assinante == esperado (SHA-256), versionCode > instalado, ABI == armeabi-v7a,
minSdk == 25, assets/marca/* presentes e pacote eval (br.os308.shell.eval) ou launcher (br.os308.shell).
Saida: manifesto JSON (somente nome do arquivo, sem caminho). rc=0 aprovado; rc=1 violacao (motivos em "violations"); rc=2 erro de uso/ferramenta.
git_sha: o BuildConfig.GIT_SHA nao e extraido do dex (nao verificado); so e registrado se informado em --git-sha, senao null."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

PKG_FLAVORS = {"br.os308.shell.eval": "eval", "br.os308.shell": "launcher"}
REQUIRED_ABI = "armeabi-v7a"
REQUIRED_MIN_SDK = 25


class ToolError(Exception):
    pass


def norm_fp(s: str) -> str:
    return re.sub(r"[^0-9a-f]", "", (s or "").lower())


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def find_sdk_tool(name: str, sdk: str | None) -> str:
    """Procura <sdk>/build-tools/<versao mais nova>/<name>(.exe|.bat). sdk: argumento, ANDROID_HOME, ANDROID_SDK_ROOT, %LOCALAPPDATA%/Android/Sdk."""
    roots = [sdk, os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    if os.environ.get("LOCALAPPDATA"):
        roots.append(str(Path(os.environ["LOCALAPPDATA"]) / "Android" / "Sdk"))
    for r in [x for x in roots if x]:
        bt = Path(r) / "build-tools"
        if not bt.is_dir():
            continue
        for ver in sorted((d for d in bt.iterdir() if d.is_dir()), key=lambda d: [int(x) if x.isdigit() else 0 for x in re.split(r"[.\-]", d.name)], reverse=True):
            for ext in (".exe", ".bat", ""):
                c = ver / (name + ext)
                if c.is_file():
                    return str(c)
    raise ToolError("%s nao encontrado (use --sdk, ANDROID_HOME ou LOCALAPPDATA/Android/Sdk)" % name)


def parse_apksigner(out: str) -> dict:
    sig = [m.lower() for m in re.findall(r"Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F:]+)", out)]
    n = re.search(r"Number of signers:\s*(\d+)", out)
    return {"signers": [norm_fp(s) for s in sig], "n_signers": int(n.group(1)) if n else len(sig)}


def parse_badging(out: str) -> dict:
    pk = re.search(r"^package: name='([^']*)' versionCode='(\d+)' versionName='([^']*)'", out, re.M)
    sdk = re.search(r"^sdkVersion:'(\d+)'", out, re.M)
    abis: list[str] = []
    for line in re.findall(r"^native-code:(.*)$", out, re.M):
        abis += re.findall(r"'([^']+)'", line)
    return {"package": pk.group(1) if pk else None, "versionCode": int(pk.group(2)) if pk else None, "versionName": pk.group(3) if pk else None,
            "minSdk": int(sdk.group(1)) if sdk else None, "abi": sorted(set(abis))}


def _run(run, cmd: list[str], what: str) -> tuple[int, str]:
    try:
        p = run(cmd, capture_output=True, text=True, timeout=120)
    except (OSError, subprocess.SubprocessError) as e:
        raise ToolError("%s falhou ao executar: %s" % (what, e))
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def check_apk(apk: Path, expected_signer: str, installed_vc: int, sdk: str | None = None, git_sha: str | None = None, run=subprocess.run) -> dict:
    apk = Path(apk)
    if not apk.is_file():
        raise ToolError("APK inexistente: %s" % apk.name)
    aapt, apksigner = find_sdk_tool("aapt", sdk), find_sdk_tool("apksigner", sdk)
    v: list[str] = []
    rc, out = _run(run, [aapt, "dump", "badging", str(apk)], "aapt")
    if rc != 0:
        raise ToolError("aapt rc=%d" % rc)
    b = parse_badging(out)
    rc, out = _run(run, [apksigner, "verify", "--print-certs", "-v", str(apk)], "apksigner")
    sg = parse_apksigner(out)
    if rc != 0:
        v.append("apksigner verify rc=%d (assinatura invalida)" % rc)
    exp = norm_fp(expected_signer)
    if len(exp) != 64:
        raise ToolError("--signer deve ser SHA-256 (64 hex)")
    if sg["n_signers"] != 1 or len(sg["signers"]) != 1:
        v.append("esperado exatamente 1 assinante, encontrado %d" % sg["n_signers"])
    signer = sg["signers"][0] if sg["signers"] else None
    if signer != exp:
        v.append("assinante %s != esperado %s (RECUSADO: outra chave, ex. CI)" % (signer, exp))
    if b["versionCode"] is None:
        v.append("versionCode ilegivel")
    elif b["versionCode"] <= installed_vc:
        v.append("versionCode %d nao e maior que o instalado %d (Android recusaria/rebaixaria)" % (b["versionCode"], installed_vc))
    if b["abi"] != [REQUIRED_ABI]:
        v.append("ABI %s != [%s]" % (b["abi"], REQUIRED_ABI))
    if b["minSdk"] != REQUIRED_MIN_SDK:
        v.append("minSdk %s != %d" % (b["minSdk"], REQUIRED_MIN_SDK))
    flavor = PKG_FLAVORS.get(b["package"])
    if flavor is None:
        v.append("pacote %r nao e eval nem launcher" % b["package"])
    try:
        with zipfile.ZipFile(apk) as z:
            marca = [n for n in z.namelist() if n.startswith("assets/marca/") and not n.endswith("/")]
    except zipfile.BadZipFile:
        marca = []
        v.append("APK nao e um zip valido")
    if not marca:
        v.append("assets/marca/* ausente")
    return {"file": apk.name, "sha256": sha256_file(apk), "size": apk.stat().st_size, "signer": signer, "expected_signer": exp,
            "versionCode": b["versionCode"], "versionName": b["versionName"], "installed_versionCode": installed_vc,
            "abi": b["abi"], "minSdk": b["minSdk"], "package": b["package"], "flavor": flavor, "marca_files": len(marca),
            "git_sha": git_sha or None, "git_sha_note": "informado por --git-sha" if git_sha else "nao extraido do BuildConfig (nao verificado)",
            "ok": not v, "violations": v}


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("apk")
    ap.add_argument("--signer", required=True, help="SHA-256 esperado do assinante")
    ap.add_argument("--installed-vc", type=int, required=True, help="versionCode instalado na central")
    ap.add_argument("--sdk")
    ap.add_argument("--git-sha")
    ap.add_argument("--out")
    a = ap.parse_args(argv)
    try:
        m = check_apk(Path(a.apk), a.signer, a.installed_vc, a.sdk, a.git_sha, run=subprocess.run)
    except ToolError as e:
        print(json.dumps({"ok": False, "error": str(e)}, ensure_ascii=False), file=sys.stderr)
        return 2
    txt = json.dumps(m, ensure_ascii=False, indent=2)
    if a.out:
        Path(a.out).write_text(txt + "\n", encoding="utf-8")
    print(txt)
    return 0 if m["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
