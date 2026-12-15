#!/usr/bin/env python3
"""Guarda única da ROM 0.9 (receita -> build / staging). OFFLINE; não toca imagem nem dispositivo.

Usada por rom/make_recipe_09.py (constantes), rom/build_09.sh (`check <receita> build`) e rom/ota/stage_09.py (`guard(d, "stage")`).

  python3 rom/recipe_guard_09.py check <receita.json> build|stage     # exit 0 = aceita; exit 4 = recusada (motivos em stderr)
  python3 rom/recipe_guard_09.py negative                            # controle negativo de PLANO (sem imagem); exit 0 só se TODOS abortarem

Regras (docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/.../06_ROM09_BUILDER.md): base = system.img ORIGINAL da NWD; ops só add_app,
add_file (system/etc/), set_prop; NENHUM remove_app (com.nwd.audioset/setting.service/kernel e demais protegidos ficam); APK do shell
vc >= 50 com o assinante já instalado; variante lab NUNCA constrói nem entra em staging; replace_system_binary só aparece na variante
native e, mesmo assim, o inject.sh a recusa (exit 3) até existir ADR que autorize escrita (INJECT_ENABLE_REPLACE_BINARY nunca é ligado aqui).
"""
import json
import os
import re
import sys

ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
SIGNER = "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681"   # o mesmo instalado na central (vc33..vc50)
MIN_VC = 50
SHELL_PKG = "br.os308.shell"
ORIG_MANIFEST = "backups/session_20261127_175531/manifest.json"
ORIG_TREE = "firmware/extracted/S212101"
BUILD_PREFIX = "firmware/builds/308os-7.1-0.9-"
LABELS = {"compat": "7.1-0.9-compat", "native": "7.1-0.9-native", "lab": "7.1-0.9-lab"}
BASE_GOCSDK_SHA = "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17"      # original NWD S212101 (confirmado)
LAB_GOCSDK = "firmware/lab/rom09/gocsdk_xr829.dualpass"
LAB_GOCSDK_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"       # artefato de laboratório (não provado)
FLAGS_DST = "system/etc/308os_rom_features.json"
NEVER_REMOVE = ("com.nwd.audioset", "com.nwd.setting.service", "com.nwd.kernel")
ALLOWED_OPS = ("add_app", "add_file", "set_prop", "replace_system_binary")
ALLOWED_PROPS = ("persist.nwd.launcher.default", "ro.308os.rom")
STAGE_ONLY_COMPAT = "stage: só a variante compat pode ir ao USB (native exige ADR + prova de campo; lab nunca)"


def _is_lab(d):
    """Lab por nome, por rótulo, por build_dir ou por marca explícita (receita, op) — qualquer sinal basta."""
    ops = d.get("operations") or []
    sig = [str(d.get("name", "")), str((d.get("image") or {}).get("build_dir", "")), str((d.get("image") or {}).get("output", ""))]
    sig += [str(o.get("value", "")) for o in ops if o.get("key") == "ro.308os.rom"]
    if any(re.search(r"(^|[^a-z])lab([^a-z]|$)", s.lower()) for s in sig):
        return True
    if d.get("lab_only") or d.get("install") is False:
        return True
    return any(o.get("lab_only") or o.get("install") is False for o in ops)


def guard(d, ctx):
    """Lista de motivos de recusa (vazia = aceita). ctx = 'build' | 'stage' | 'generate' (só make_recipe_09.py: deixa a receita lab EXISTIR como registro do ensaio; build/stage a recusam)."""
    bad = []
    gen = ctx == "generate"
    if _is_lab(d) and not gen:
        bad.append("variante lab (lab_only/install=false/nome lab): nunca constrói nem entra em staging")
    img = d.get("image") or {}
    if not str(img.get("build_dir", "")).startswith(BUILD_PREFIX):
        bad.append(f"build_dir fora de {BUILD_PREFIX}*: {img.get('build_dir')!r}")
    if img.get("orig_sha256") != ORIG_SHA:
        bad.append(f"base errada: image.orig_sha256 deve ser o original NWD {ORIG_SHA[:8]}…")
    if img.get("orig_manifest") != ORIG_MANIFEST:
        bad.append(f"image.orig_manifest deve ser {ORIG_MANIFEST}")
    ops = d.get("operations") or []
    kinds = [o.get("op") for o in ops]
    for k in kinds:
        if k not in ALLOWED_OPS:
            bad.append(f"operação não permitida na 0.9: {k}" + (" (remove_app proibido: protegidos NWD ficam)" if k == "remove_app" else ""))
    for o in ops:
        if o.get("op") == "remove_app" and o.get("package") in NEVER_REMOVE:
            bad.append(f"remove_app de protegido: {o.get('package')}")
    rsb = [o for o in ops if o.get("op") == "replace_system_binary"]
    if rsb:
        native = "native" in str(d.get("name", "")) or (gen and _is_lab(d))
        if ctx == "stage":
            bad.append("receita com replace_system_binary não vai a staging (sem ADR); " + STAGE_ONLY_COMPAT)
        elif not native or len(rsb) != 1:
            bad.append("replace_system_binary só na variante native e no máximo uma vez")
    apps = [o for o in ops if o.get("op") == "add_app"]
    if len(apps) != 1:
        bad.append("receita deve ter exatamente 1 add_app")
    for a in apps:
        try:
            vc = int(a.get("versionCode"))
        except (TypeError, ValueError):
            vc = -1
        if a.get("package") != SHELL_PKG or a.get("priv") is not False:
            bad.append(f"add_app deve ser {SHELL_PKG} sem priv")
        if vc < MIN_VC:
            bad.append(f"add_app vc{vc} < vc{MIN_VC}")
        if a.get("signer_sha256") != SIGNER:
            bad.append("add_app com assinante diferente do instalado")
        if "emu" in str(a.get("src", "")).lower():
            bad.append("add_app aponta APK da variante emu")
    for o in ops:
        if o.get("op") == "add_file" and str(o.get("to", "")).replace("\\", "/") != FLAGS_DST:
            bad.append(f"add_file só pode gravar {FLAGS_DST} (flags somente leitura): {o.get('to')}")
        if o.get("op") == "set_prop":
            if o.get("key") not in ALLOWED_PROPS:
                bad.append(f"set_prop fora da allowlist: {o.get('key')}")
            elif o.get("key") == "ro.308os.rom" and o.get("value") not in (LABELS["compat"], LABELS["native"]) + ((LABELS["lab"],) if gen else ()):
                bad.append(f"rótulo ro.308os.rom não permitido: {o.get('value')!r}")
    if ctx == "stage" and not bad and [o for o in ops if o.get("op") == "set_prop" and o.get("value") == LABELS["native"]]:
        bad.append(STAGE_ONLY_COMPAT)
    return bad


def main(argv):
    if argv == ["negative"]:
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        import negative_cases_09
        return negative_cases_09.main()
    if len(argv) == 3 and argv[0] == "check" and argv[2] in ("build", "stage"):
        with open(argv[1], encoding="utf-8") as fh:
            d = json.load(fh)
        bad = guard(d, argv[2])
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            print(f"guarda 0.9 ({argv[2]}): receita aceita")
        return 4 if bad else 0
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
