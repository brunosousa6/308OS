#!/usr/bin/env python3
"""Receita da ROM 1.1.0 a partir do APK shell (OFFLINE). Camada fina sobre make_recipe_100: importa e muda SO a identificacao da ROM
(rotulo, nome, build_dir, output, versao) e o arquivo de flags. Nenhum binario de sistema muda nesta versao: a op gocsdk de 30 bytes
e a MESMA da 1.0, herdada intacta da receita 1.0 ja validada.

Uso: python rom/make_recipe_110.py --shell-apk <apk dentro do projeto> --out <receita.json> [--approval-manifest rom/rom09_nativeexp_approval.json]

Reusa SEM copiar: o APK e medido/validado por make_recipe_100.recipe_100 (que roda a guarda 0.9 com o perfil 1.0), a identificacao 1.1 vem de
recipe_guard_09.PROFILES["1.1"] (fonte unica) e as flags vem de rom/overlay110/conectada/308os_rom_features.json (espelho do overlay100/native
com rom=7.1-1.1.0-conectada). --out e obrigatorio e nunca sobrescreve. Receita final validada pela guarda 0.9 com o perfil 1.1.
"""
import argparse
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import make_recipe_09 as mr  # noqa: E402
import make_recipe_100 as mr100  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import rom100_delta as D  # noqa: E402

PROFILE = "1.1"
P110 = G.PROFILES[PROFILE]                                       # fonte unica da identificacao 1.1 (rotulo, versao, prefixos, pasta USB)
LABEL_110 = P110["label"]                                        # 7.1-1.1.0-conectada
NAME_110 = "308os-" + LABEL_110
BUILD_DIR_110 = "firmware/builds/" + NAME_110
VERSION_110 = P110["version"]                                    # 1.1.0
LABEL_100 = G.PROFILES["1.0"]["label"]                           # origem imediata da derivacao
FLAGS_110 = "rom/overlay110/conectada/308os_rom_features.json"   # espelho do overlay100/native com rom=7.1-1.1.0-conectada


def _use_flags_110(r):
    """Troca o add_file de flags 1.0 pelo overlay110 (rom=7.1-1.1.0-conectada). Recusa CRLF ou rotulo divergente."""
    raw = open(os.path.join(mr.ROOT, FLAGS_110), "rb").read()
    if b"\r" in raw or json.loads(raw).get("rom") != LABEL_110:
        raise SystemExit(f"{FLAGS_110}: CRLF ou rotulo diferente de {LABEL_110}")
    ops = [o for o in r["operations"] if o.get("op") == "add_file"]
    if len(ops) != 1:
        raise SystemExit("receita 1.1 deve ter exatamente 1 add_file (flags)")
    ops[0].update({"src": FLAGS_110, "sha256": mr.hashlib.sha256(raw).hexdigest()})


def _use_identity_110(r):
    """Identificacao 1.1: rotulo, nome, build_dir, output, versao, origem e textos. As ops ficam como vieram da receita 1.0 validada."""
    prop = D._prop(r)
    if prop is None:
        raise SystemExit("receita 1.0 sem set_prop ro.308os.rom: abortado")
    r["name"] = NAME_110
    r["image"]["build_dir"] = BUILD_DIR_110
    r["image"]["output"] = f"system_{NAME_110}.img"
    prop["value"] = LABEL_110
    r["rom_product_version"] = VERSION_110
    r["derived_from"] = {"recipe": D.PROFILE_100, "label": LABEL_100}
    r["_label"] = ("RECEITA ROM 1.1.0 OFFLINE — NÃO CONSTRUÍDA, NÃO INSTALADA, NÃO TESTADA NO CARRO; gates de campo NOT_RUN "
                   "(gates.json do pacote 1.1.0); build real só com a imagem ORIGINAL ed8562d8… e decisão do arquiteto")
    r["_comment"] = ("ROM 1.1.0 = receita 1.0.0 + APK do shell 1.1.0; NENHUM binário de sistema muda nesta versão (a op gocsdk de 30 bytes é a "
                     "MESMA da 1.0, EXPERIMENTO ARM_EMULATED, hardware_field_proven=false). Diferem só APK, identificação (rótulo/nome/versão) e "
                     "flags (rom=7.1-1.1.0-conectada). Gerada por rom/make_recipe_110.py; guarda 0.9 com perfil 1.1.")


def problems_110(r110):
    """So o que a guarda do perfil 1.1 ja nao cobre: versao do produto e marcacao lab."""
    bad = []
    if r110.get("rom_product_version") != VERSION_110:
        bad.append(f"rom_product_version deve ser {VERSION_110}")
    if r110.get("lab_only") or r110.get("install") is False:
        bad.append("perfil marcado lab")
    return bad


def recipe_110(shell_apk, approval_manifest=D.APPROVAL_09):
    """Receita 1.1.0 (dict). SystemExit se o APK, a aprovacao ou a guarda 1.1 recusarem."""
    r = mr100.recipe_100(shell_apk, approval_manifest)           # valida APK/aprovacao/guarda 1.0: a receita 1.0 inteira ja e aceita
    _use_identity_110(r)
    _use_flags_110(r)
    bad = G.guard(r, "build_nativeexp", root=mr.ROOT, approval=approval_manifest, profile=PROFILE) + problems_110(r)
    if bad:
        raise SystemExit("receita 1.1.0 reprovada pela guarda: " + "; ".join(bad))
    return r


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--shell-apk", required=True, help="APK do shell 1.1.0 (relativo ao projeto)")
    ap.add_argument("--out", required=True, help="receita de saida (nunca sobrescreve)")
    ap.add_argument("--approval-manifest", default=D.APPROVAL_09)
    a = ap.parse_args(argv)
    out = a.out if os.path.isabs(a.out) else os.path.join(mr.ROOT, a.out)
    if os.path.exists(out):
        raise SystemExit(f"{a.out} ja existe: nao sobrescrevo")
    r = recipe_110(a.shell_apk, a.approval_manifest)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
        f.write("\n")
    app = r["operations"][0]
    print(f"OK {a.out}: 1.1.0 vc{app['versionCode']} {app['versionName']} apk={app['sha256'][:12]}")


if __name__ == "__main__":
    main()
