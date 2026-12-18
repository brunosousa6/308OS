#!/usr/bin/env python3
"""Validador UNICO da aprovacao EXPERIMENTAL da variante ROM 0.9 `nativeexp` (patch de 30 bytes do gocsdk_xr829). OFFLINE, so stdlib.

Usado por rom/make_recipe_09.py, rom/recipe_guard_09.py, rom/inject_plan.py, rom/check_images.sh, rom/inject.sh e rom/ota/stage_09.py.
As CONSTANTES DESTE ARQUIVO sao a autoridade (hash do original, janela, bytes antes/depois, hash do candidato, imagem-base): o manifesto
versionado (rom/rom09_nativeexp_approval.json) precisa COINCIDIR com elas e os bytes reais do original e do candidato sao relidos.

O que a aprovacao significa: o proprietario autorizou construir/instalar um EXPERIMENTO (2026-12-15). NAO e prova: evidence_class=ARM_EMULATED,
hardware_field_proven=false. O campo BT_PATCH_PROVEN nunca e escrito aqui; se aparecer num manifesto com valor diferente de 0, a aprovacao e
RECUSADA (manifesto falsificado). O sha do candidato e IGUAL ao do artefato de lab (mesmos 30 bytes); o que distingue os dois e o caminho
(firmware/modified/rom09-nativeexp/), o manifesto validado e o rotulo ro.308os.rom=7.1-0.9-nativeexp, nunca o hash.

CLI (usada pelos .sh):
  nativeexp_approval.py check-approval <manifesto.json>        # exit 0 = aprovacao valida; 4 = recusada (motivos em stderr)
  nativeexp_approval.py check-binaries <original> <candidato>   # exit 0 = so os 30 bytes da janela diferem, hashes/tamanho corretos; 4 = recusado
"""
import hashlib
import json
import os
import posixpath
import re
import sys

SCHEMA = "308os-bt-nativeexp/1"
VARIANT = "nativeexp"
LABEL = "7.1-0.9-nativeexp"
LABELS = (LABEL, "7.1-1.0.0-native", "7.1-1.1.0-conectada")   # rotulos que carregam a mesma op de 30 bytes (perfis 0.9, 1.0.0 e 1.1.0; ver recipe_guard_09.PROFILES)
TARGET = "system/bin/gocsdk_xr829"
TARGET_IN_IMAGE = "/bin/gocsdk_xr829"
BASE_SHA = "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17"          # original NWD S212101 (confirmado)
NEW_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"            # original + 30 bytes (passe duplo, ARM_EMULATED)
IMAGE_ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"      # system.img original NWD (base e retorno)
WINDOW_OFF = 0x104F6                                                                    # VA == offset de arquivo (1o PT_LOAD)
WINDOW_LEN = 30
ORIG30 = bytes.fromhex("1a78012a0ad093f82440012c07d093f84830012b08bf022423d100e00024")
PATCH30 = bytes.fromhex("00241a7812b11a7a824208d024330134032cf6d16c3bff2823d0ff20f0e7")
CANDIDATE_REL = "firmware/modified/rom09-nativeexp/gocsdk_xr829"
APPROVAL_REL = "rom/rom09_nativeexp_approval.json"
EVIDENCE_CLASS = "ARM_EMULATED"
NWD_VERSION = "K2001N_LTDZ_S212101.20230220.092923"
SHA_RE = re.compile(r"^[0-9a-f]{64}$")
ID_RE = re.compile(r"^[A-Za-z0-9._-]{6,80}$")
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}")


def sha256(b):
    return hashlib.sha256(b).hexdigest()


def window_hex():
    return "0x%x..0x%x" % (WINDOW_OFF, WINDOW_OFF + WINDOW_LEN - 1)


def bytes_differing():
    return sum(1 for a, b in zip(ORIG30, PATCH30) if a != b)


def norm_rel(p):
    """Caminho relativo normalizado com '/' (sem barra inicial); '' se vazio."""
    return posixpath.normpath(str(p).replace("\\", "/")).lstrip("/") if str(p).strip() else ""


def approval_problems(man):
    """Motivos (lista) para recusar o dict do manifesto. Vazia = aprovacao valida frente as constantes do codigo."""
    bad = []
    if not isinstance(man, dict):
        return ["manifesto nao e um objeto JSON"]
    if man.get("schema") != SCHEMA:
        bad.append(f"schema deve ser {SCHEMA!r}")
    if man.get("release_variant") != VARIANT:
        bad.append(f"release_variant deve ser {VARIANT!r}")
    if not isinstance(man.get("approval_id"), str) or not ID_RE.match(man.get("approval_id", "")):
        bad.append("approval_id ausente/invalido ([A-Za-z0-9._-]{6,80})")
    ea = man.get("EXPERIMENTAL_APPROVED")
    if isinstance(ea, bool) or ea != 1:
        bad.append("EXPERIMENTAL_APPROVED deve ser o inteiro 1")
    if "BT_PATCH_PROVEN" in man:                                   # nunca escrito aqui; qualquer valor != 0 e falsificacao
        bp = man["BT_PATCH_PROVEN"]
        if isinstance(bp, bool) or bp != 0:
            bad.append("BT_PATCH_PROVEN presente com valor != 0: manifesto de experimento nunca e prova (recusado)")
    for k, v in man.items():
        if "proven" in k.lower() and k not in ("BT_PATCH_PROVEN", "hardware_field_proven"):
            bad.append(f"campo de prova nao previsto: {k}")
        if "proven" in k.lower() and v is True:
            bad.append(f"campo de prova verdadeiro nao admitido: {k}")
    if man.get("evidence_class") != EVIDENCE_CLASS:
        bad.append(f"evidence_class deve ser {EVIDENCE_CLASS!r} (emulacao ARM; nao e prova de campo)")
    if man.get("hardware_field_proven") is not False:
        bad.append("hardware_field_proven deve ser false")
    if man.get("field_validated") is not False:
        bad.append("field_validated deve ser false")
    if man.get("install_experimental") is not True:
        bad.append("install_experimental deve ser true")
    ab = man.get("approved_by_owner")
    if not isinstance(ab, str) or not DATE_RE.match(ab):
        bad.append("approved_by_owner deve comecar com a data AAAA-MM-DD da autorizacao do proprietario")
    if man.get("target") != TARGET:
        bad.append(f"target deve ser {TARGET}")
    if man.get("nwd_version") != NWD_VERSION:
        bad.append(f"nwd_version deve ser {NWD_VERSION}")
    exp = {"original_sha256": BASE_SHA, "new_sha256": NEW_SHA, "expected_patch_sha256": NEW_SHA,
           "original_image_sha256": IMAGE_ORIG_SHA, "rollback_image_sha256": IMAGE_ORIG_SHA}
    for k, v in exp.items():
        if str(man.get(k, "")).lower() != v:
            bad.append(f"{k} diverge do codigo (esperado {v[:12]}...)")
    if man.get("patch_window_offset_hex") != window_hex():
        bad.append(f"patch_window_offset_hex deve ser {window_hex()}")
    if man.get("patch_window_length") != WINDOW_LEN or isinstance(man.get("patch_window_length"), bool):
        bad.append(f"patch_window_length deve ser {WINDOW_LEN}")
    if norm_rel(man.get("candidate_file", "")) != CANDIDATE_REL:
        bad.append(f"candidate_file deve ser exatamente {CANDIDATE_REL}")
    d = man.get("diff")
    want = {"offset": WINDOW_OFF, "length": WINDOW_LEN, "before_hex": ORIG30.hex(), "after_hex": PATCH30.hex(),
            "bytes_differing": bytes_differing()}
    if not (isinstance(d, list) and len(d) == 1 and isinstance(d[0], dict) and all(d[0].get(k) == v for k, v in want.items())
            and not any(isinstance(d[0].get(k), bool) for k in ("offset", "length", "bytes_differing"))):
        bad.append(f"diff deve ser exatamente [{want}]")
    sb, sa = man.get("size_before"), man.get("size_after")
    if isinstance(sb, bool) or isinstance(sa, bool) or not isinstance(sb, int) or sb != sa or sb <= WINDOW_OFF + WINDOW_LEN:
        bad.append("size_before/size_after devem ser inteiros iguais")
    ev = man.get("evidence")
    if not isinstance(ev, list) or not ev or not all(isinstance(e, str) and e for e in ev):
        bad.append("evidence deve ser lista nao vazia de textos")
    if not isinstance(man.get("test_results"), dict) or not man.get("test_results"):
        bad.append("test_results deve ser objeto nao vazio")
    return bad


def read_approval(path, root=None):
    """(dict|None, sha256_do_arquivo|None, problemas). Recusa inexistente/symlink/JSON invalido."""
    p = path if os.path.isabs(path) or root is None else os.path.join(root, path)
    if os.path.islink(p) or not os.path.isfile(p):
        return None, None, [f"manifesto de aprovacao inexistente ou symlink: {path}"]
    with open(p, "rb") as fh:
        raw = fh.read()
    try:
        man = json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeDecodeError) as ex:
        return None, sha256(raw), [f"manifesto de aprovacao nao e JSON valido: {ex}"]
    return man, sha256(raw), approval_problems(man)


def binary_problems(orig, new):
    """Motivos para recusar o par (original, candidato): hashes, tamanho, bytes antes/depois e NADA fora da janela."""
    bad = []
    if sha256(orig) != BASE_SHA:
        bad.append("original nao e o gocsdk_xr829 NWD S212101 (sha256 diverge da base)")
    if sha256(new) != NEW_SHA:
        bad.append("candidato com sha256 diferente do aprovado")
    if len(orig) != len(new):
        bad.append(f"tamanho diferente (orig {len(orig)} B, candidato {len(new)} B)")
        return bad
    lo, hi = WINDOW_OFF, WINDOW_OFF + WINDOW_LEN
    if orig[lo:hi] != ORIG30:
        bad.append("bytes 'antes' do original nao conferem na janela")
    if new[lo:hi] != PATCH30:
        bad.append("bytes 'depois' do candidato nao conferem na janela")
    if orig[:lo] != new[:lo] or orig[hi:] != new[hi:]:
        bad.append("ha diferenca FORA da janela de 30 bytes")
    return bad


def _resolve(p, root):
    return p if os.path.isabs(p) else os.path.join(root, p)


def op_problems(o, root, cli_manifest=None, check_files=True):
    """Motivos para recusar uma op replace_system_binary da variante nativeexp. cli_manifest = caminho passado em --nativeexp-approved
    (precisa ser o MESMO arquivo declarado na op). check_files: confere tambem os bytes reais (orig_tree + new_file)."""
    bad = []
    if o.get("op") != "replace_system_binary":
        return ["nao e replace_system_binary"]
    if o.get("variant") != VARIANT or o.get("experimental") is not True:
        bad.append("op sem variant=nativeexp/experimental=true")
    if o.get("lab_only") or o.get("install") is False:
        bad.append("op marcada lab_only/install=false nunca e nativeexp")
    if str(o.get("path", "")).replace("\\", "/") != TARGET:
        bad.append(f"path deve ser exatamente {TARGET}")
    if str(o.get("src_sha256", "")).lower() != BASE_SHA:
        bad.append("src_sha256 diverge da base conhecida")
    if str(o.get("new_sha256", "")).lower() != NEW_SHA:
        bad.append("new_sha256 diverge do candidato aprovado")
    nf = norm_rel(o.get("new_file", ""))
    if nf != CANDIDATE_REL or os.path.isabs(str(o.get("new_file", ""))) or ":" in str(o.get("new_file", "")):
        bad.append(f"new_file deve ser exatamente {CANDIDATE_REL} (relativo; nunca firmware/lab/)")
    if o.get("evidence_class") != EVIDENCE_CLASS or o.get("hardware_field_proven") is not False:
        bad.append("op deve declarar evidence_class=ARM_EMULATED e hardware_field_proven=false")
    am = o.get("approval_manifest")
    if not am or not isinstance(am, str):
        bad.append("approval_manifest ausente")
        return bad
    man, msha, mbad = read_approval(am, root)
    bad += [f"aprovacao: {m}" for m in mbad]
    if msha is not None and msha != str(o.get("approval_manifest_sha256", "")).lower():
        bad.append("approval_manifest_sha256 da op diverge do arquivo")
    if man is not None and not mbad:
        if man.get("approval_id") != o.get("approval_id"):
            bad.append("approval_id da op diverge do manifesto")
        if norm_rel(man.get("candidate_file", "")) != nf:
            bad.append("candidate_file do manifesto diverge de new_file da op")
    if cli_manifest is not None:
        a = os.path.realpath(_resolve(am, root))
        b = os.path.realpath(_resolve(cli_manifest, root))
        if a != b:
            bad.append("--nativeexp-approved nao aponta o manifesto declarado na op")
    if check_files and not bad:
        orig_tree = _resolve(str(o.get("orig_tree", "")), root)
        of = next((c for c in (os.path.join(orig_tree, TARGET), os.path.join(orig_tree, TARGET[len("system/"):])) if os.path.isfile(c)), None)
        cf = _resolve(nf, root)
        if of is None:
            bad.append("original nao encontrado na arvore de origem")
        elif os.path.islink(cf) or not os.path.isfile(cf):
            bad.append(f"candidato inexistente ou symlink: {nf}")
        else:
            with open(of, "rb") as fh:
                od = fh.read()
            with open(cf, "rb") as fh:
                nd = fh.read()
            bad += binary_problems(od, nd)
    return bad


def main(argv):
    if len(argv) == 2 and argv[0] == "check-approval":
        man, _sha, bad = read_approval(argv[1])
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            print("aprovacao nativeexp valida: %s (EXPERIMENTO; ARM_EMULATED; nao e prova de campo)" % man["approval_id"])
        return 4 if bad else 0
    if len(argv) == 3 and argv[0] == "check-binaries":
        with open(argv[1], "rb") as fh:
            od = fh.read()
        with open(argv[2], "rb") as fh:
            nd = fh.read()
        bad = binary_problems(od, nd)
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            print("par original/candidato ok: diferem so %d byte(s) dentro da janela %s; sha novo %s" % (bytes_differing_actual(od, nd), window_hex(), sha256(nd)))
        return 4 if bad else 0
    print(__doc__, file=sys.stderr)
    return 2


def bytes_differing_actual(a, b):
    return sum(1 for x, y in zip(a[WINDOW_OFF:WINDOW_OFF + WINDOW_LEN], b[WINDOW_OFF:WINDOW_OFF + WINDOW_LEN]) if x != y)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
