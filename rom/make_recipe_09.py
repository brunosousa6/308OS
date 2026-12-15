#!/usr/bin/env python3
"""Gera a receita da ROM 0.9 a partir do APK launcher MEDIDO (rom/apk_measure.py) e do arquivo de flags. OFFLINE.

Uso: python rom/make_recipe_09.py --apk backups/apk/50_launcher_<hash>.apk                      # variante compat (padrão)
     python rom/make_recipe_09.py --apk <apk> --variant native --evidence-manifest <manifesto.json>   # só com BT_PATCH_PROVEN=1 válido
     python rom/make_recipe_09.py --apk <apk> --variant lab                                        # ensaio: lab_only, install=false, nunca constrói
     python rom/make_recipe_09.py --apk <apk> --variant nativeexp --approval-manifest rom/rom09_nativeexp_approval.json
                                                                                                   # EXPERIMENTO autorizado (ARM_EMULATED; não é prova)
Saídas padrão: rom/308os-7.1-0.9-{compat,native,lab}.json. --build-name diferente serve para rodadas descartáveis (308os-7.1-0.9-dryrun);
o rótulo ro.308os.rom não muda.

Clone da make_recipe_08.py (a 0.8 segue congelada). Base = system.img ORIGINAL da NWD (nunca a 0.8 já alterada). compat = mesmas ops da 0.8
(add_app, add_file de flags, 2 set_prop), BINÁRIOS NWD ORIGINAIS, sem replace_system_binary e SEM remove_app (com.nwd.audioset,
com.nwd.setting.service, com.nwd.kernel e demais protegidos ficam). Não declara Bluetooth corrigido.
APK: versionCode >= 50, assinante igual ao instalado, ARMv7 (.so presentes); variante emu (-Pemu, sem lib/**) é recusada.
native: a op replace_system_binary só é emitida com manifesto de evidência com BT_PATCH_PROVEN=1 (inteiro), evidence não vazia, new_sha256
e new_file; uma flag solta não vale. Mesmo emitida, rom/inject.sh recusa aplicá-la (exit 3) até existir ADR. lab aponta o artefato de
laboratório, sem evidência (fecha na validação do inject_plan) e marcado lab_only/install=false.
"""
import argparse
import hashlib
import json
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "rom"))
import apk_measure  # noqa: E402
import inject_plan  # noqa: E402
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402

TARGET = "system/bin/gocsdk_xr829"
MAX_BYTES = 1 << 20          # original = 1 010 096 B; teto da receita 1 MiB (teto absoluto do inject_plan: 16 MiB)
RSB_META = {"mode": "0755", "uid": 0, "gid": 2000}        # lido (somente leitura) do system.img original: Mode 0755, 0/2000
RSB_LABEL = "u:object_r:system_file:s0"                   # idem: security.selinux do original
FLAGS = "rom/overlay09/{variant}/308os_rom_features.json"
FLAGS_DST = "system/etc/308os_rom_features.json"
OUT = "rom/308os-7.1-0.9-{variant}.json"
SHA_HEX = set("0123456789abcdef")


def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def _rel(p):
    """Caminho relativo ao projeto, com '/', ou SystemExit se estiver fora dele (receita só leva caminhos relativos)."""
    ap = os.path.abspath(p if os.path.isabs(p) else os.path.join(ROOT, p))
    r = os.path.relpath(ap, ROOT)
    if r.startswith("..") or os.path.isabs(r):
        raise SystemExit(f"caminho fora do projeto (receita só leva caminhos relativos): {p}")
    return r.replace("\\", "/")


def check_apk_file(apk):
    """Recusa a variante emu (-Pemu = sem lib/**) e qualquer APK sem .so ARMv7 ou com .so x86."""
    if "emu" in os.path.basename(apk).lower():
        raise SystemExit(f"APK recusado: nome indica variante emu: {os.path.basename(apk)}")
    with zipfile.ZipFile(apk) as z:
        libs = [n for n in z.namelist() if n.startswith("lib/")]
    if not any(n.startswith("lib/armeabi-v7a/") and n.endswith(".so") for n in libs):
        raise SystemExit("APK recusado: sem lib/armeabi-v7a/*.so (variante emu -Pemu ou build sem motor AA); produção exige ARMv7")
    if any(n.startswith(("lib/x86", "lib/arm64")) for n in libs):
        raise SystemExit("APK recusado: contém .so x86/arm64 (a central é ARMv7)")


def load_evidence(path):
    """Valida o manifesto de evidência da variante native. Devolve (dict, caminho relativo, sha256 do arquivo). SystemExit se não provar."""
    mp = os.path.abspath(path if os.path.isabs(path) else os.path.join(ROOT, path))
    if os.path.islink(mp) or not os.path.isfile(mp):
        raise SystemExit(f"manifesto de evidência inexistente ou symlink: {path}")
    raw = open(mp, "rb").read()
    try:
        man = json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeDecodeError) as ex:
        raise SystemExit(f"manifesto de evidência não é JSON válido: {ex}")
    if not isinstance(man, dict) or isinstance(man.get("BT_PATCH_PROVEN"), bool) or man.get("BT_PATCH_PROVEN") != 1:
        raise SystemExit("variante native recusada: manifesto sem BT_PATCH_PROVEN: 1 (inteiro). Sem prova, sem native.")
    ev = man.get("evidence")
    if not isinstance(ev, list) or not ev or not all(isinstance(e, (str, dict)) and e for e in ev):
        raise SystemExit("variante native recusada: manifesto sem lista 'evidence' não vazia")
    ns = str(man.get("new_sha256", "")).lower()
    if len(ns) != 64 or set(ns) - SHA_HEX:
        raise SystemExit("variante native recusada: manifesto sem new_sha256 (SHA-256 hex de 64 caracteres)")
    if not man.get("new_file"):
        raise SystemExit("variante native recusada: manifesto sem new_file (caminho relativo do binário novo)")
    for m in G.lab_artifact_problems(man):
        raise SystemExit("variante native recusada: " + m)
    return man, _rel(mp), hashlib.sha256(raw).hexdigest()


def _binary_op(new_file, new_sha, manifest_rel, manifest_sha, lab):
    """Op replace_system_binary com os campos que rom/inject_plan.py exige. Confere o original da árvore e o ELF antes de emitir."""
    base = inject_plan.KNOWN_BASES[TARGET]
    orig = os.path.join(ROOT, G.ORIG_TREE, TARGET)
    if os.path.isfile(orig) and sha(orig) != base:
        raise SystemExit(f"binário original em {G.ORIG_TREE} diverge da base conhecida {base[:8]}…: abortado")
    nf = os.path.join(ROOT, new_file)
    if os.path.islink(nf) or not os.path.isfile(nf):
        raise SystemExit(f"binário novo inexistente ou symlink: {new_file}")
    if sha(nf) != new_sha:
        raise SystemExit(f"SHA-256 do binário novo não confere ({new_file})")
    size = os.path.getsize(nf)
    if not 0 < size <= MAX_BYTES:
        raise SystemExit(f"binário novo com {size} B excede {MAX_BYTES} B")
    try:
        inject_plan.parse_elf32_arm(open(nf, "rb").read())
    except inject_plan.ElfError as ex:
        raise SystemExit(f"binário novo recusado (ELF32 ARM exigido): {ex}")
    op = {"op": "replace_system_binary", "path": TARGET, "src_sha256": base, "orig_tree": G.ORIG_TREE, "new_file": new_file,
          "new_sha256": new_sha, "max_bytes": MAX_BYTES, "meta": dict(RSB_META), "orig_meta": dict(RSB_META),
          "selinux_label": RSB_LABEL, "orig_selinux_label": RSB_LABEL,
          "evidence_manifest": manifest_rel, "evidence_manifest_sha256": manifest_sha,
          "note": "validada pelo inject_plan; rom/inject.sh NÃO a aplica (exit 3) até existir ADR"}
    if lab:
        op.update({"lab_only": True, "install": False,
                   "note": "ARTEFATO DE LABORATÓRIO sem evidência (evidence_manifest vazio de propósito): o inject_plan o recusa; nunca instalar"})
    return op


def _nativeexp_op(approval_manifest):
    """Op replace_system_binary da variante nativeexp: SÓ com o manifesto de aprovação experimental válido (rom/nativeexp_approval.py: constantes do
    código + bytes reais do original e do candidato em firmware/modified/rom09-nativeexp/). Não é prova de campo (ARM_EMULATED)."""
    mp = os.path.abspath(approval_manifest if os.path.isabs(approval_manifest) else os.path.join(ROOT, approval_manifest))
    man, msha, bad = NX.read_approval(mp)
    if bad:
        raise SystemExit("variante nativeexp recusada: " + "; ".join(bad))
    op = {"op": "replace_system_binary", "path": TARGET, "variant": NX.VARIANT, "experimental": True,
          "src_sha256": inject_plan.KNOWN_BASES[TARGET], "orig_tree": G.ORIG_TREE, "new_file": NX.CANDIDATE_REL, "new_sha256": NX.NEW_SHA,
          "max_bytes": MAX_BYTES, "meta": dict(RSB_META), "orig_meta": dict(RSB_META), "selinux_label": RSB_LABEL, "orig_selinux_label": RSB_LABEL,
          "approval_manifest": _rel(mp), "approval_manifest_sha256": msha, "approval_id": man["approval_id"],
          "evidence_class": NX.EVIDENCE_CLASS, "hardware_field_proven": False,
          "note": "EXPERIMENTO autorizado pelo proprietário, NÃO prova de campo; aplicada só por rom/inject.sh --nativeexp-approved na CÓPIA da imagem"}
    bad = NX.op_problems(op, ROOT, None, check_files=True)
    if bad:
        raise SystemExit("variante nativeexp recusada: " + "; ".join(bad))
    return op


def recipe(apk_rel, build_name, variant="compat", evidence_manifest=None, approval_manifest=None):
    if variant not in G.LABELS:
        raise SystemExit(f"variante desconhecida: {variant}")
    if evidence_manifest and variant != "native":
        raise SystemExit("--evidence-manifest só vale com --variant native")
    if approval_manifest and variant != "nativeexp":
        raise SystemExit("--approval-manifest só vale com --variant nativeexp")
    if variant == "native" and not evidence_manifest:
        raise SystemExit("variante native recusada: exige --evidence-manifest com BT_PATCH_PROVEN=1 (sem manifesto, sem native)")
    if variant == "nativeexp" and not approval_manifest:
        raise SystemExit("variante nativeexp recusada: exige --approval-manifest (aprovação experimental; não é prova)")
    apk = os.path.join(ROOT, apk_rel)
    check_apk_file(apk)
    m = apk_measure.measure(apk, ROOT)
    if m["package"] != G.SHELL_PKG or m["signer_count"] != 1 or m["signer_sha256"] != G.SIGNER:
        raise SystemExit(f"APK recusado: pacote/assinante {m['package']} {m['signer_sha256']} (esperado o assinante já instalado)")
    if int(m["versionCode"]) < G.MIN_VC or int(m["minSdk"]) > 25 or not m["home_activity"]:
        raise SystemExit(f"APK recusado: vc{m['versionCode']} (mínimo vc{G.MIN_VC}) minSdk={m['minSdk']} HOME={m['home_activity']}")
    label = G.LABELS[variant]
    flags_rel = FLAGS.format(variant=variant)
    raw = open(os.path.join(ROOT, flags_rel), "rb").read()
    rom = json.loads(raw)["rom"]
    if b"\r" in raw or rom != label:
        raise SystemExit(f"arquivo de flags com CRLF ou rótulo diferente de {label}")
    meta = {"mode": "0644", "uid": 0, "gid": 0}
    ops = [
        {"op": "add_app", "name": "Os308Shell", "priv": False, "package": m["package"], "src": apk_rel.replace("\\", "/"),
         "sha256": sha(apk), "versionCode": int(m["versionCode"]), "versionName": m["versionName"], "minSdk": int(m["minSdk"]),
         "abi": "armeabi-v7a", "signer_sha256": m["signer_sha256"], "meta": dict(meta),
         "signer_note": "medido por rom/apk_measure.py; mesmo assinante do instalado (certificado Android Debug); sem variante emu"},
        {"op": "add_file", "src": flags_rel, "to": FLAGS_DST, "sha256": hashlib.sha256(raw).hexdigest(), "meta": dict(meta),
         "evidence": "br.os308.shell.core.RomFeatures", "risk": "baixo: só o 308 OS lê; ausente ou inválido = padrões internos",
         "reversal": "arquivo novo; some ao regravar a 0.8, a 0.4 ou o original"},
        {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": m["package"]},
        {"op": "set_prop", "key": "ro.308os.rom", "value": rom},
    ]
    top = {}
    if variant == "native":
        man, man_rel, man_sha = load_evidence(evidence_manifest)
        ops.append(_binary_op(_rel(man["new_file"]), str(man["new_sha256"]).lower(), man_rel, man_sha, lab=False))
    elif variant == "nativeexp":
        ops.append(_nativeexp_op(approval_manifest))
    elif variant == "lab":
        top = {"lab_only": True, "install": False}
        ops.append(_binary_op(G.LAB_GOCSDK, G.LAB_GOCSDK_SHA, "", "", lab=True))
    desc = {"compat": "BINÁRIOS NWD ORIGINAIS; UX/áudio/BT manager novos no APK; NÃO declara Bluetooth corrigido",
            "native": "compat + gocsdk_xr829 do daemon NWD substituído SOMENTE com BT_PATCH_PROVEN=1 e ADR (inject.sh recusa sem ADR)",
            "nativeexp": "compat + gocsdk_xr829 com o patch de 30 bytes (passe duplo) como EXPERIMENTO autorizado em 2026-12-15 (ARM_EMULATED, "
                         "hardware_field_proven=false; NÃO é prova de campo); só constrói com --nativeexp-approved",
            "lab": "ENSAIO OFFLINE com artefato de laboratório não provado; NUNCA instalar, construir ou estagiar"}[variant]
    r = {
        "name": build_name,
        "base": G.ORIG_TREE,
        "_label": "RECEITA OFFLINE — NÃO INSTALADA, NÃO TESTADA NO CARRO (gates de flash fechados: ENTREGA_ROM_05/gates.json, docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/.../07_TESTES_GATES.md)",
        "_comment": f"ROM 0.9 {variant} = base NWD original (sha ed8562d8…, NÃO a 0.8 já alterada) + app vc{int(m['versionCode'])} {m['versionName']} "
                    f"+ flags somente leitura. {desc}. Gerada por rom/make_recipe_09.py; nenhum pacote NWD removido; boot, recovery, carconfig e MCU intactos. "
                    "O versionCode do APK do system vira piso de versão.",
        "system_integration": {
            "shell_package": G.SHELL_PKG, "install_path": "system/app/Os308Shell/Os308Shell.apk", "priv": False,
            "read_logs": "READ_LOGS não é concedida pela imagem; a concessão feita por adb fica em /data",
            "home_default": {"prop": "persist.nwd.launcher.default", "value": G.SHELL_PKG},
            "reversal": {
                "R_a": "regravar a ROM 0.8 (retorno comprovado em campo) ou a 0.4-minimo",
                "R_b": "regravar system.img original (sha ed8562d8…bda49) com 3_RESTAURAR_original.zip (nunca ensaiado)",
                "recovery_original": "recovery.img/boot.img NÃO são tocados por nenhuma operação (BLOCKED_OPS)"}},
        "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST,
                  "build_dir": f"firmware/builds/{build_name}", "output": f"system_{build_name}.img"},
        "inventory": {},
        "operations": ops,
    }
    r.update(top)
    bad = G.guard(r, "generate", root=ROOT, approval=approval_manifest)
    if variant == "lab":     # a receita lab EXISTE (registro do ensaio) mas a guarda de build/staging a recusa por desenho
        if not G._is_lab(r):
            raise SystemExit("receita lab sem marcação lab_only/install=false: abortado")
    elif G._is_lab(r):
        bad.append("receita não-lab marcada como lab")
    if bad:
        raise SystemExit("receita gerada reprovada pela guarda 0.9: " + "; ".join(bad))
    return r


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--variant", choices=sorted(G.LABELS), default="compat")
    ap.add_argument("--evidence-manifest")
    ap.add_argument("--approval-manifest", help="só com --variant nativeexp: rom/rom09_nativeexp_approval.json (aprovação experimental)")
    ap.add_argument("--out")
    ap.add_argument("--build-name")
    a = ap.parse_args(argv)
    build_name = a.build_name or f"308os-{G.LABELS[a.variant]}"
    r = recipe(a.apk, build_name, a.variant, a.evidence_manifest, a.approval_manifest)
    out_rel = a.out or OUT.format(variant=a.variant)
    out = os.path.join(ROOT, out_rel)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(r, f, ensure_ascii=False, indent=2)
        f.write("\n")
    app = r["operations"][0]
    print(f"OK {out_rel}: {a.variant} vc{app['versionCode']} {app['versionName']} apk={app['sha256'][:12]} flags={r['operations'][1]['sha256'][:12]}")


if __name__ == "__main__":
    main()
