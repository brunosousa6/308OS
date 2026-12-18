#!/usr/bin/env python3
"""FE-00: executa casos do Visual25Instrumentation no AVD (emulator-5554) com sonda de geometria e grava
diagnostics/ui_offline/<rotulo>/<caso>.png|.json + manifest.json. Offline; toda chamada adb via tools/avd_adb.py
(guarda de serial, sem `adb connect`). Uso: python tools/ui_probe_run.py --label before [CASO ...]
Conjuntos: --set default (UI-xx/FE-*) ou --set c30 (livro de telas da 1.1.0); casos na linha vencem o conjunto."""
from __future__ import annotations

import re
import argparse
import datetime
import hashlib
import json
import struct
import subprocess
import sys
import uuid
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import avd_adb  # noqa: E402

PKG = "br.os308.shell.eval"
RUNNER = "br.os308.shell.eval.test/br.os308.shell.visual.Visual25Instrumentation"
DEFAULT_CASES = ["UI-%02d" % i for i in range(1, 23)] + [
    "FE-HOME", "FE-HOME-DAY", "FE-BORDO", "FE-AA-OFF", "FE-MUSIC", "FE-RADIO", "FE-RADIO-EDIT", "FE-APPS", "FE-SETTINGS", "FE-QS"]
# C30 (livro de telas da 1.1.0): telas/abas de MainActivity sem caso (noite e dia), painel do sino, estados novos da
# Home V3 (cartao de chamada, faixas/chegada, midia de demonstracao, abertura) e chaves desligadas de fabrica
# (tanque/caixa CAN ligam SO dentro do caso; o cleanup do runner devolve o valor anterior). Nao remove os antigos.
C30_CASES = [
    "C30-NAVEGAR", "C30-NAVEGAR-DIA", "C30-APARENCIA", "C30-APARENCIA-DIA", "C30-ARQUIVOS", "C30-ARQUIVOS-DIA",
    "C30-PERFIS", "C30-PERFIS-DIA", "C30-VOLANTE", "C30-VOLANTE-DIA", "C30-CAIXAPRETA", "C30-CAIXAPRETA-DIA",
    "C30-RAIOX", "C30-RAIOX-DIA", "C30-ELETRICA", "C30-ELETRICA-DIA", "C30-DADOSBRUTOS", "C30-DADOSBRUTOS-DIA",
    "C30-ROM", "C30-ROM-DIA", "C30-SIMPAINEL", "C30-SIMPAINEL-DIA", "C30-CALIB", "C30-CALIB-DIA",
    "C30-CANBOX-OFF", "C30-CANBOX", "C30-CANBOX-DADOS", "C30-CANBOX-DADOS-DIA",
    "C30-TANQUE", "C30-TANQUE-DIA", "C30-NOTIFICACOES", "C30-CALLCARD", "C30-CALLCARD-ATIVA",
    "C30-LANES", "C30-COCKPITV3", "C30-ABERTURA"]
CASE_SETS = {"default": DEFAULT_CASES, "c30": C30_CASES}
MIN_LUMA = 2.0   # media 0..255; abaixo disso a captura e considerada preta


def parse_instrument(text: str) -> dict:
    """Resume a saida de `am instrument -w`: ok = fails=0 e sem 'FAIL'/INSTRUMENTATION_FAILED."""
    fails = None
    for line in text.replace("\r", "").splitlines():
        if "V4VISUAL fails=" in line:
            try:
                fails = int(line.split("fails=")[1].split()[0])
            except (ValueError, IndexError):
                pass
    failed = "INSTRUMENTATION_FAILED" in text or "FAIL " in text or "FAIL\t" in text
    return {"fails": fails, "ok": fails == 0 and not failed, "tail": "\n".join(text.replace("\r", "").splitlines()[-12:])}


def png_info(data: bytes) -> dict:
    """Decodifica PNG 8 bits (cinza/RGB/RGBA, nao entrelacado) e devolve largura, altura e luminancia media 0..255."""
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("nao e PNG")
    pos, idat, w = 8, b"", None
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b"IHDR":
            w, h, depth, ctype, _, _, inter = struct.unpack(">IIBBBBB", body)
            if depth != 8 or inter != 0 or ctype not in (0, 2, 6):
                raise ValueError("PNG nao suportado (depth=%d tipo=%d inter=%d)" % (depth, ctype, inter))
        elif typ == b"IDAT":
            idat += body
        elif typ == b"IEND":
            break
    if w is None:
        raise ValueError("PNG sem IHDR")
    ch = {0: 1, 2: 3, 6: 4}[ctype]
    raw = zlib.decompress(idat)
    stride = w * ch
    prev = bytearray(stride)
    total, count, off = 0.0, 0, 0
    for _ in range(h):
        f = raw[off]
        line = bytearray(raw[off + 1:off + 1 + stride])
        off += 1 + stride
        for i in range(stride):
            a = line[i - ch] if i >= ch else 0
            b = prev[i]
            c = prev[i - ch] if i >= ch else 0
            if f == 1:
                line[i] = (line[i] + a) & 255
            elif f == 2:
                line[i] = (line[i] + b) & 255
            elif f == 3:
                line[i] = (line[i] + ((a + b) >> 1)) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 255
        prev = line
        # amostra 1 de cada 4 pixels para ser rapido
        for x in range(0, w, 4):
            o = x * ch
            if ch == 1:
                y = line[o]
            else:
                y = 0.299 * line[o] + 0.587 * line[o + 1] + 0.114 * line[o + 2]
            total += y
            count += 1
    return {"width": w, "height": h, "luma": total / max(count, 1)}


def validate_png(data: bytes) -> tuple[bool, str, dict]:
    try:
        info = png_info(data)
    except Exception as e:  # noqa: BLE001
        return False, "PNG invalido: %s" % e, {}
    if (info["width"], info["height"]) != (1024, 600):
        return False, "resolucao %dx%d != 1024x600" % (info["width"], info["height"]), info
    if info["luma"] < MIN_LUMA:
        return False, "captura preta (luma=%.2f)" % info["luma"], info
    return True, "ok", info


SAFE_NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}")


def adb_bytes(*args: str, timeout: int = 120) -> bytes:
    c = avd_adb.cmd(*args)
    avd_adb.guard()
    return subprocess.run(c, capture_output=True, timeout=timeout).stdout


def pull_cache(name: str) -> bytes:
    return adb_bytes("exec-out", "run-as", PKG, "cat", "cache/" + name)


def run_case(case: str) -> dict:
    shot = uuid.uuid4().hex
    r = avd_adb.adb("shell", "am instrument -w -e case %s -e shot %s -e probe 1 %s" % (case, shot, RUNNER), timeout=240)
    res = parse_instrument(r.stdout + r.stderr)
    png = pull_cache("v4-visual-%s.png" % shot)
    js = pull_cache("v4-visual-%s.json" % shot)
    avd_adb.adb("shell", "run-as %s rm -f cache/v4-visual-%s.png cache/v4-visual-%s.json" % (PKG, shot, shot))
    ok, why, info = validate_png(png) if png else (False, "sem PNG", {})
    return {"instrument": res, "png": png, "json": js, "png_ok": ok, "png_why": why, "luma": info.get("luma")}


def sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def git_commit() -> str:
    try:
        return subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    except OSError:
        return "?"


VERSION_CODE = re.compile(r"versionCode=(\d+)")
VERSION_NAME = re.compile(r"versionName=(\S+)")


def installed_version(dumpsys_text: str) -> dict:
    """Extrai versionCode/versionName do PRIMEIRO bloco de `dumpsys package <pkg>`; ausente = None (pacote não instalado)."""
    mc = VERSION_CODE.search(dumpsys_text or "")
    mn = VERSION_NAME.search(dumpsys_text or "")
    return {"version_code": int(mc.group(1)) if mc else None, "version_name": mn.group(1) if mn else None}


def check_version(installed: dict, expected: int | None) -> tuple[bool, str]:
    """Portão 6.4: a captura só vale se o APK instalado é o esperado. expected=None = não exigido (só registra)."""
    got = installed.get("version_code")
    if expected is None:
        return True, "versionCode instalado %s (não exigido)" % got
    if got is None:
        return False, "pacote %s não instalado (sem versionCode)" % PKG
    if got != expected:
        return False, "versionCode instalado %s != esperado %s" % (got, expected)
    return True, "versionCode %s confere" % got


def read_installed_version() -> dict:
    return installed_version(avd_adb.sh("dumpsys package " + PKG))


def device_info() -> dict:
    def prop(p: str) -> str:
        return avd_adb.sh("getprop " + p).strip()
    size = avd_adb.sh("wm size").strip().splitlines()[-1].replace("Physical size: ", "")
    dens = avd_adb.sh("wm density").strip().splitlines()[-1].replace("Physical density: ", "")
    return {"api": prop("ro.build.version.sdk"), "resolution": size, "density": dens}


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True)
    ap.add_argument("--apk", default=str(ROOT / "android/app/build/outputs/apk/eval/debug/app-eval-debug.apk"))
    ap.add_argument("--expect-version", type=int, default=None, help="versionCode esperado do APK instalado; diferente = aborta (exit 3)")
    ap.add_argument("--set", dest="case_set", choices=sorted(CASE_SETS), default=None,
                    help="conjunto de casos: default (UI-xx/FE) ou c30 (livro de telas 1.1.0); casos na linha vencem")
    ap.add_argument("cases", nargs="*")
    a = ap.parse_args(argv)
    cases = a.cases or CASE_SETS.get(a.case_set, DEFAULT_CASES)
    bad = [x for x in [a.label] + list(cases) if not SAFE_NAME.fullmatch(x)]
    if bad:
        print("nome recusado (use só letras, dígitos, '-' e '_'):", bad, file=sys.stderr)
        return 2
    avd_adb.guard()
    installed = read_installed_version()
    ok_ver, why_ver = check_version(installed, a.expect_version)
    print(why_ver, file=sys.stdout if ok_ver else sys.stderr, flush=True)
    if not ok_ver:
        return 3
    out = ROOT / "diagnostics" / "ui_offline" / a.label
    out.mkdir(parents=True, exist_ok=True)
    apk = Path(a.apk)
    manifest = {
        "label": a.label, "commit": git_commit(), "apk_sha256": sha(apk.read_bytes()) if apk.exists() else None,
        "installed_version_code": installed["version_code"], "installed_version_name": installed["version_name"],
        "expected_version_code": a.expect_version,
        "date": datetime.datetime.now().isoformat(timespec="seconds"), "device": device_info(), "simulated": True, "cases": [],
    }
    for case in cases:
        res = run_case(case)
        if not res["png_ok"]:
            res = run_case(case)   # refaz 1x
        entry = {"case": case, "status": "OK" if res["png_ok"] else "FALHOU", "reason": res["png_why"],
                 "luma": res["luma"], "instrument_ok": res["instrument"]["ok"]}
        if not res["instrument"]["ok"]:
            entry["instrument_tail"] = res["instrument"]["tail"]
        if res["png_ok"]:
            (out / (case + ".png")).write_bytes(res["png"])
            entry["png_sha256"] = sha(res["png"])
        entry["probe_counts"] = None
        entry["probe_status"] = "NAO_EXECUTADA"   # auditoria vc41: sonda ausente nunca conta como ok
        if res["json"]:
            try:
                probe = json.loads(res["json"].decode("utf-8"))
                (out / (case + ".json")).write_bytes(res["json"])
                entry["probe_counts"] = probe.get("counts")
                entry["probe_status"] = "OK" if isinstance(entry["probe_counts"], dict) else "SEM_CONTAGENS"
            except ValueError:
                entry["probe_status"] = "ILEGIVEL"
                entry["probe_raw_head"] = res["json"][:160].decode("utf-8", "replace")
        manifest["cases"].append(entry)
        print(case, entry["status"], entry.get("probe_counts"), flush=True)
        (out / "manifest.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False), encoding="utf-8")
    return 0 if all(c["status"] == "OK" for c in manifest["cases"]) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
