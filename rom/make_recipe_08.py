#!/usr/bin/env python3
"""Gera a receita da ROM 0.8 a partir do APK launcher MEDIDO (rom/apk_measure.py) e do arquivo de flags. OFFLINE.

Uso: python rom/make_recipe_08.py --apk backups/apk/38_launcher_<hash>.apk [--out rom/308os-7.1-0.8-integrado.json]
                                  [--build-name 308os-7.1-0.8-integrado]
--build-name diferente do padrão serve para rodadas descartáveis (ex.: 308os-7.1-0.8-dryrun); o rótulo ro.308os.rom não muda.
Clone da make_recipe_06.py (a 0.5 e a 0.6 seguem congeladas). Flags em rom/overlay08 (raise_trip_query=off até ensaio físico).
Base = system.img ORIGINAL da NWD (nunca a 0.4, a 0.5 nem a 0.6). Só add_app, add_file (flags) e os dois set_prop já permitidos.
"""
import argparse
import hashlib
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "rom"))
import apk_measure  # noqa: E402

ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
SIGNER = "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681"   # o mesmo instalado na central (vc33)
MIN_VC = 38   # a 0.8 exige vc38+ (a 0.6 usa vc36; a 0.5 usa vc35; vc33 é a instalada pela 0.4)
FLAGS = "rom/overlay08/308os_rom_features.json"
FLAGS_DST = "system/etc/308os_rom_features.json"


def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def recipe(apk_rel, build_name):
    apk = os.path.join(ROOT, apk_rel)
    m = apk_measure.measure(apk, ROOT)
    if m["package"] != "br.os308.shell" or m["signer_count"] != 1 or m["signer_sha256"] != SIGNER:
        raise SystemExit(f"APK recusado: pacote/assinante {m['package']} {m['signer_sha256']}")
    if int(m["versionCode"]) < MIN_VC or int(m["minSdk"]) > 25 or not m["home_activity"]:
        raise SystemExit(f"APK recusado: vc{m['versionCode']} minSdk={m['minSdk']} HOME={m['home_activity']}")
    flags = os.path.join(ROOT, FLAGS)
    raw = open(flags, "rb").read()
    rom = json.loads(raw)["rom"]
    if b"\r" in raw or rom != "7.1-0.8-integrado":
        raise SystemExit("arquivo de flags com CRLF ou rótulo diferente de 7.1-0.8-integrado")
    meta = {"mode": "0644", "uid": 0, "gid": 0}
    return {
        "name": build_name,
        "base": "firmware/extracted/S212101",
        "_label": "RECEITA OFFLINE — NÃO INSTALADA, NÃO TESTADA NO CARRO (gates de flash fechados: ENTREGA_ROM_05/gates.json, docs/esteira/.../07_ROM_06_E_OTA.md §4)",
        "_comment": "ROM 0.8 = base NWD original (sha ed8562d8…, NÃO a 0.6/0.7) + app 0.12.0-alpha vc38 (receita CAN/OBD2 R1–R8: DECODER_ERROR, taxas 60 s/5 min, ATAT1 opt-in desligado, decoders PSA candidatos, fonte por sinal; mais rodada ECO R2 Cockpit/7 dias) + flags somente leitura. Gerada por rom/make_recipe_08.py; "
                    "nenhum pacote NWD removido; boot, recovery, carconfig e MCU intactos. O versionCode do APK do system vira piso de versão.",
        "system_integration": {
            "shell_package": "br.os308.shell", "install_path": "system/app/Os308Shell/Os308Shell.apk", "priv": False,
            "read_logs": "READ_LOGS não é concedida pela imagem; a concessão feita por adb fica em /data",
            "home_default": {"prop": "persist.nwd.launcher.default", "value": "br.os308.shell"},
            "reversal": {
                "R_a": "regravar a 0.4-minimo (pacote 2_INSTALAR_rom_0.4_minimo.zip, já usado em campo)",
                "R_b": "regravar system.img original (sha ed8562d8…bda49) com 3_RESTAURAR_original.zip (nunca ensaiado)",
                "recovery_original": "recovery.img/boot.img NÃO são tocados por nenhuma operação (BLOCKED_OPS)"}},
        "image": {"orig_sha256": ORIG_SHA, "orig_manifest": "backups/session_20261127_175531/manifest.json",
                  "build_dir": f"firmware/builds/{build_name}", "output": f"system_{build_name}.img"},
        "inventory": {},
        "operations": [
            {"op": "add_app", "name": "Os308Shell", "priv": False, "package": m["package"], "src": apk_rel.replace("\\", "/"),
             "sha256": sha(apk), "versionCode": int(m["versionCode"]), "versionName": m["versionName"], "minSdk": int(m["minSdk"]),
             "abi": "armeabi-v7a", "signer_sha256": m["signer_sha256"], "meta": dict(meta),
             "signer_note": "medido por rom/apk_measure.py; certificado Android Debug (igual ao instalado)"},
            {"op": "add_file", "src": FLAGS, "to": FLAGS_DST, "sha256": hashlib.sha256(raw).hexdigest(), "meta": dict(meta),
             "evidence": "br.os308.shell.core.RomFeatures", "risk": "baixo: só o 308 OS lê; ausente ou inválido = padrões internos",
             "reversal": "arquivo novo; some ao regravar a 0.4 ou o original"},
            {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": m["package"]},
            {"op": "set_prop", "key": "ro.308os.rom", "value": rom},
        ],
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--out", default="rom/308os-7.1-0.8-integrado.json")
    ap.add_argument("--build-name", default="308os-7.1-0.8-integrado")
    a = ap.parse_args()
    r = recipe(a.apk, a.build_name)
    out = os.path.join(ROOT, a.out)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
        f.write("\n")
    app = r["operations"][0]
    print(f"OK {a.out}: vc{app['versionCode']} {app['versionName']} apk={app['sha256'][:12]} flags={r['operations'][1]['sha256'][:12]}")


if __name__ == "__main__":
    main()
