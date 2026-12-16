#!/usr/bin/env python3
"""Receita da ROM 1.0.0 a partir do APK shell 1.0.0 (OFFLINE). Camada fina sobre make_recipe_09 (nativeexp) + rom100_delta (derivacao 1.0).

Uso: python rom/make_recipe_100.py --shell-apk <apk dentro do projeto> --out <receita.json> [--approval-manifest rom/rom09_nativeexp_approval.json]

Reusa SEM copiar: o APK e medido/validado por make_recipe_09.recipe (vc>=50, assinante instalado, ARMv7, sem emu), o patch de 30 bytes e os SHAs vem de
rom/nativeexp_approval.py, a guarda e a da 0.9 com o perfil 1.0 (recipe_guard_09.PROFILES). --out e obrigatorio e nunca sobrescreve.
Flags (add_file): rom/overlay100/native/308os_rom_features.json (rom=7.1-1.0.0-native); a imagem 1.0 nunca leva as flags 0.9.
"""
import argparse
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import make_recipe_09 as mr  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import rom100_delta as D  # noqa: E402

PROFILE = "1.0"
FLAGS_100 = "rom/overlay100/native/308os_rom_features.json"     # espelho do overlay09/nativeexp com rom=7.1-1.0.0-native
LABEL_09 = G.LABELS["nativeexp"]


def _use_flags_100(r):
    """Troca o add_file de flags 0.9 pelo overlay100 (rom=7.1-1.0.0-native). Recusa CRLF ou rotulo divergente."""
    raw = open(os.path.join(mr.ROOT, FLAGS_100), "rb").read()
    if b"\r" in raw or json.loads(raw).get("rom") != D.LABEL_100:
        raise SystemExit(f"{FLAGS_100}: CRLF ou rotulo diferente de {D.LABEL_100}")
    ops = [o for o in r["operations"] if o.get("op") == "add_file"]
    if len(ops) != 1:
        raise SystemExit("receita 1.0 deve ter exatamente 1 add_file (flags)")
    ops[0].update({"src": FLAGS_100, "sha256": mr.hashlib.sha256(raw).hexdigest()})


def recipe_100(shell_apk, approval_manifest=D.APPROVAL_09):
    """Receita 1.0.0 (dict). SystemExit se o APK, a aprovacao ou a guarda 1.0 recusarem."""
    apk_rel = mr._rel(shell_apk)                               # so caminhos dentro do projeto, relativos
    r09 = mr.recipe(apk_rel, "308os-" + LABEL_09, "nativeexp", None, approval_manifest)   # valida APK/aprovacao com a guarda 0.9 (contexto generate)
    r = D.derive_recipe_100(r09)
    r["_label"] = ("RECEITA ROM 1.0.0 OFFLINE — NÃO CONSTRUÍDA, NÃO INSTALADA, NÃO TESTADA NO CARRO; gates de campo NOT_RUN "
                   "(gates.json do pacote 1.0.0); build real só com a imagem ORIGINAL ed8562d8… e decisão do arquiteto")
    r["_comment"] = ("ROM 1.0.0 = base NWD original + APK shell 1.0.0 + flags somente leitura + gocsdk_xr829 com a janela de 30 bytes (EXPERIMENTO ARM_EMULATED, "
                     "hardware_field_proven=false). Gerada por rom/make_recipe_100.py; mesma guarda 0.9 com perfil 1.0.")
    _use_flags_100(r)
    bad = G.guard(r, "build_nativeexp", root=mr.ROOT, approval=approval_manifest, profile=PROFILE) + \
        D.problems_100(r, root=mr.ROOT, approval=approval_manifest)
    if bad:
        raise SystemExit("receita 1.0.0 reprovada pela guarda: " + "; ".join(bad))
    return r


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--shell-apk", required=True, help="APK do shell 1.0.0 (relativo ao projeto)")
    ap.add_argument("--out", required=True, help="receita de saida (nunca sobrescreve)")
    ap.add_argument("--approval-manifest", default=D.APPROVAL_09)
    a = ap.parse_args(argv)
    out = a.out if os.path.isabs(a.out) else os.path.join(mr.ROOT, a.out)
    if os.path.exists(out):
        raise SystemExit(f"{a.out} ja existe: nao sobrescrevo")
    r = recipe_100(a.shell_apk, a.approval_manifest)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
        f.write("\n")
    app = r["operations"][0]
    print(f"OK {a.out}: 1.0.0 vc{app['versionCode']} {app['versionName']} apk={app['sha256'][:12]}")


if __name__ == "__main__":
    main()
