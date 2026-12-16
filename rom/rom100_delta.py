#!/usr/bin/env python3
"""Camada ROM 1.0.0 sobre o pipeline 0.9 nativeexp (OFFLINE; nao constroi, nao estagia, nao toca imagem).

Reusa SEM copiar: rom/nativeexp_approval.py (SHA do candidato, janela de 30 bytes), rom/recipe_guard_09.py (SHA do original, guarda),
rom/make_recipe_09.py. Nenhum hash e duplicado aqui: tudo e lido dessas fontes.

A guarda recipe_guard_09 tem perfis (PROFILES; padrao 0.9 inalterado). Este modulo deriva o perfil 1.0 da receita 0.9 nativeexp versionada e o valida
com a guarda no perfil 1.0 e, adicionalmente, traduzido de volta a forma 0.9 (prova de que a guarda 0.9 segue aceitando o mesmo conteudo).
Build/stage reais 1.0: rom/build_100.sh, rom/ota/stage_100.py, rom/make_recipe_100.py (exigem imagem ORIGINAL e decisao do arquiteto).

Uso: python rom/rom100_delta.py profile [--out rom/308os-7.1-1.0.0-native.json]
     python rom/rom100_delta.py check <perfil.json> [--approval rom/rom09_nativeexp_approval.json]
     python rom/rom100_delta.py manifest [--profile <perfil.json>] [--system-img P] [--out P]   # sem imagem: simulated=true, build real NAO declarado
"""
import argparse
import copy
import hashlib
import json
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "rom"))
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402

VERSION = G.PROFILES["1.0"]["version"]      # 1.0.0
LABEL_09 = G.LABELS["nativeexp"]            # 7.1-0.9-nativeexp
LABEL_100 = G.PROFILES["1.0"]["label"]      # 7.1-1.0.0-native (RELEASE/01_VERSIONAMENTO.md); fonte unica: recipe_guard_09.PROFILES
NAME_100 = "308os-" + LABEL_100
BUILD_DIR_100 = "firmware/builds/" + NAME_100
SRC_PROFILE_09 = "rom/308os-7.1-0.9-nativeexp.json"
PROFILE_100 = "rom/308os-7.1-1.0.0-native.json"
APPROVAL_09 = "rom/rom09_nativeexp_approval.json"
GATES = ("AUDIO_FIELD", "BT_FIELD", "CI", "REVERSE_CAMERA", "ROLLBACK_USB", "WHEEL_FIELD")
NO_IMAGE_NOTE = "sem imagem original/construida local: build real NAO declarado"


def sha_file(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def _prop(r, key="ro.308os.rom"):
    return next((o for o in r.get("operations", []) if o.get("op") == "set_prop" and o.get("key") == key), None)


def derive_recipe_100(r09):
    """Receita 0.9 nativeexp -> perfil 1.0.0. Muda SO nome, build_dir, output, rotulo e textos; ops (inclusive a op gocsdk) ficam identicas."""
    if G.recipe_label(r09) != LABEL_09:
        raise SystemExit(f"origem deve ser a receita 0.9 nativeexp (ro.308os.rom={LABEL_09})")
    r = copy.deepcopy(r09)
    r["name"] = NAME_100
    r["image"]["build_dir"] = BUILD_DIR_100
    r["image"]["output"] = f"system_{NAME_100}.img"
    _prop(r)["value"] = LABEL_100
    r["rom_product_version"] = VERSION
    r["derived_from"] = {"recipe": SRC_PROFILE_09, "label": LABEL_09}
    r["_label"] = ("PERFIL ROM 1.0.0 OFFLINE — NÃO CONSTRUÍDO, NÃO INSTALADO, NÃO TESTADO NO CARRO; sem imagem original local: build real NÃO declarado. "
                   "A op add_app é HERDADA da 0.9 (APK 1.0.0 ainda não medido): reemitir com make_recipe_09 após o APK final.")
    r["_comment"] = "ROM 1.0.0 = perfil derivado da 0.9 nativeexp por rom/rom100_delta.py; mesmas ops e mesmo patch gocsdk (SHA lido de rom/nativeexp_approval.py)."
    return r


def to_09_form(r100):
    """Traducao inversa (so rotulo/nome/build_dir) para rodar a guarda 0.9 sem altera-la."""
    r = copy.deepcopy(r100)
    r["name"] = "308os-" + LABEL_09
    r["image"]["build_dir"] = "firmware/builds/308os-" + LABEL_09
    r["image"]["output"] = f"system_308os-{LABEL_09}.img"
    p = _prop(r)
    if p is not None:
        p["value"] = LABEL_09
    return r


def problems_100(r100, root=None, approval=None, require_original=True):
    """Valida o perfil nas guardas 1.0 e 0.9. Com require_original=False, admite apenas a ausencia do original."""
    bad = []
    if G.recipe_label(r100) != LABEL_100:
        bad.append(f"ro.308os.rom deve ser {LABEL_100}")
    if r100.get("name") != NAME_100 or (r100.get("image") or {}).get("build_dir") != BUILD_DIR_100:
        bad.append(f"name/build_dir devem ser {NAME_100} / {BUILD_DIR_100}")
    if r100.get("rom_product_version") != VERSION:
        bad.append(f"rom_product_version deve ser {VERSION}")
    if r100.get("lab_only") or r100.get("install") is False:
        bad.append("perfil marcado lab")
    rsb = [o for o in r100.get("operations", []) if o.get("op") == "replace_system_binary"]
    if len(rsb) != 1 or rsb[0].get("new_sha256") != NX.NEW_SHA or rsb[0].get("src_sha256") != G.BASE_GOCSDK_SHA:
        bad.append("op gocsdk deve ter new_sha256/src_sha256 iguais as constantes de nativeexp_approval/recipe_guard_09")
    if rsb and (rsb[0].get("hardware_field_proven") is not False or rsb[0].get("evidence_class") != NX.EVIDENCE_CLASS):
        bad.append("op gocsdk: hardware_field_proven=false e evidence_class da aprovacao experimental sao obrigatorios")
    if (r100.get("image") or {}).get("orig_sha256") != G.ORIG_SHA:
        bad.append("image.orig_sha256 diverge do original NWD (recipe_guard_09.ORIG_SHA)")
    for profile, recipe in (("1.0", r100), ("0.9", to_09_form(r100))):
        guard_problems = G.guard(recipe, "build_nativeexp", root=root, approval=approval or APPROVAL_09, profile=profile)
        for message in guard_problems:
            if require_original or message != "nativeexp: original nao encontrado na arvore de origem":
                bad.append(f"guarda {profile}: {message}")
    return bad


def git_sha():
    try:
        return subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True, timeout=20).stdout.strip() or "UNKNOWN"
    except (OSError, subprocess.SubprocessError):
        return "UNKNOWN"


def build_manifest(profile, system_img=None, git=None, extra_artifacts=None):
    """Manifesto de release com provenance. Sem imagem: simulated=true, hashes de artefato 'NOT_BUILT', build_real_declared=false.
    build_real_declared nunca e true aqui: so a sessao principal o declara apos gates de campo."""
    app = next((o for o in profile["operations"] if o.get("op") == "add_app"), {})
    arts = {"system_image_sha256": None, "install_zip_sha256": None, "restore_zip_sha256": None, "verify_zip_sha256": None}
    paths = {"system_image_sha256": system_img}
    paths.update(extra_artifacts or {})
    for k, p in paths.items():
        if p and os.path.isfile(p):
            arts[k] = sha_file(p)
    built = arts["system_image_sha256"] is not None
    return {
        "schema": 1, "status": "NOT_RELEASED", "rom_product_version": VERSION,
        "provenance": {"git_sha": git if git is not None else git_sha(), "generator": "rom/rom100_delta.py", "derived_from": SRC_PROFILE_09,
                       "simulated": not built, "build_real_declared": False, "note": None if built else NO_IMAGE_NOTE},
        "app": {"versionCode": app.get("versionCode"), "versionName": app.get("versionName"), "apk_sha256": app.get("sha256"),
                "signer_sha256": app.get("signer_sha256"), "inherited_from_09": True},
        "artifacts": {k: (v or "NOT_BUILT") for k, v in arts.items()},
        "patch": {"gocsdk_original_sha256": G.BASE_GOCSDK_SHA, "gocsdk_candidate_sha256": NX.NEW_SHA, "gocsdk_readback_sha256": "NOT_BUILT",
                  "evidence_class": NX.EVIDENCE_CLASS, "hardware_field_proven": False},
        "platform": {"android_base": "7.1.1", "rom_label": LABEL_100, "source_system_sha256": G.ORIG_SHA, "board_fingerprint": "VERIFY_ON_DEVICE"},
        "gates": {g: "NOT_RUN" for g in GATES},
    }


def manifest_problems(m):
    bad = []
    if m.get("status") != "NOT_RELEASED" and (m.get("provenance", {}).get("simulated") or any(v == "NOT_RUN" for v in m.get("gates", {}).values())):
        bad.append("release so com imagem real e todos os gates diferentes de NOT_RUN")
    pv = m.get("provenance", {})
    if pv.get("simulated") and pv.get("build_real_declared"):
        bad.append("simulated=true incompativel com build_real_declared=true")
    if not pv.get("git_sha"):
        bad.append("provenance.git_sha ausente")
    if m.get("patch", {}).get("gocsdk_candidate_sha256") != NX.NEW_SHA or m.get("platform", {}).get("source_system_sha256") != G.ORIG_SHA:
        bad.append("hashes divergem das fontes 0.9")
    return bad


def main(argv=None):
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("profile"); p.add_argument("--out", default=PROFILE_100)
    c = sub.add_parser("check"); c.add_argument("profile"); c.add_argument("--approval", default=APPROVAL_09)
    m = sub.add_parser("manifest"); m.add_argument("--profile", default=PROFILE_100); m.add_argument("--system-img"); m.add_argument("--out")
    a = ap.parse_args(argv)
    ab = lambda x: x if os.path.isabs(x) else os.path.join(ROOT, x)  # noqa: E731
    if a.cmd == "profile":
        r = derive_recipe_100(json.load(open(ab(SRC_PROFILE_09), encoding="utf-8")))
        if os.path.exists(ab(a.out)):
            raise SystemExit(f"{a.out} ja existe: nao sobrescrevo")
        with open(ab(a.out), "w", encoding="utf-8", newline="\n") as f:
            json.dump(r, f, ensure_ascii=False, indent=2); f.write("\n")
        print("OK", a.out)
    elif a.cmd == "check":
        bad = problems_100(json.load(open(ab(a.profile), encoding="utf-8")), approval=a.approval)
        print("\n".join(bad) or "OK perfil 1.0 aceito pela guarda 0.9 traduzida (sem imagem: build real NAO declarado)")
        return 4 if bad else 0
    else:
        man = build_manifest(json.load(open(ab(a.profile), encoding="utf-8")), a.system_img)
        txt = json.dumps(man, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
        if a.out:
            if os.path.exists(ab(a.out)):
                raise SystemExit(f"{a.out} ja existe: nao sobrescrevo")
            open(ab(a.out), "w", encoding="utf-8", newline="\n").write(txt)
        else:
            sys.stdout.write(txt)
    return 0


if __name__ == "__main__":
    sys.exit(main())
