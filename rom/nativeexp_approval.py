#!/usr/bin/env python3
"""Validador UNICO da aprovacao EXPERIMENTAL da variante `nativeexp` do gocsdk_xr829. OFFLINE, so stdlib.

A aprovacao e POR PERFIL, escolhida pelo rotulo ro.308os.rom (nunca "um hash ou outro"):
  0.9 e 1.0.0: SO a janela de 30 bytes (NEW_SHA); 1.1.0: SO 30 bytes + os 2 bytes de rom/gocsdk_talking_patch.py (TALK_NEW_SHA; ADR-031).
Nas funcoes abaixo, `label` OMITIDO = regra congelada de 30 bytes (0.9, nunca aceita TALK_NEW_SHA); None, vazio ou desconhecido = recusa.

Usado por rom/make_recipe_09.py, rom/recipe_guard_09.py, rom/inject_plan.py, rom/check_images.sh, rom/inject.sh e rom/ota/stage_09.py.
As CONSTANTES DESTE ARQUIVO sao a autoridade (hash do original, janela, bytes antes/depois, hash do candidato, imagem-base): o manifesto
versionado (rom/rom09_nativeexp_approval.json) precisa COINCIDIR com elas e os bytes reais do original e do candidato sao relidos.

O que a aprovacao significa: o proprietario autorizou construir/instalar um EXPERIMENTO (2026-12-15). NAO e prova: evidence_class=ARM_EMULATED,
hardware_field_proven=false. O campo BT_PATCH_PROVEN nunca e escrito aqui; se aparecer num manifesto com valor diferente de 0, a aprovacao e
RECUSADA (manifesto falsificado). O sha do candidato e IGUAL ao do artefato de lab (mesmos 30 bytes); o que distingue os dois e o caminho
(firmware/modified/rom09-nativeexp/), o manifesto validado e o rotulo ro.308os.rom=7.1-0.9-nativeexp, nunca o hash.

CLI (usada pelos .sh; sem --label = regra de 30 bytes):
  nativeexp_approval.py check-approval <manifesto.json> [--label <rotulo>]        # exit 0 = aprovacao valida; 4 = recusada (motivos em stderr)
  nativeexp_approval.py check-binaries <original> <candidato> [--label <rotulo>]  # exit 0 = so as janelas do perfil diferem, hashes/tamanho corretos; 4 = recusado
"""
import collections
import hashlib
import json
import os
import posixpath
import re
import sys

SCHEMA = "308os-bt-nativeexp/1"
VARIANT = "nativeexp"
LABEL = "7.1-0.9-nativeexp"
LABELS = (LABEL, "7.1-1.0.0-native", "7.1-1.1.0-conectada")   # rotulos da variante nativeexp (perfis 0.9, 1.0.0 e 1.1.0; a op de cada um: spec_for)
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
# Perfil 1.1 (ADR-031): original + 30 bytes (acima) + 2 bytes no TEXTO de um log. A segunda janela NAO foi emulada em ARM.
TALK_SCHEMA = "308os-bt-nativeexp-talking/1"
TALK_NEW_SHA = "7bed8b38302b29c4125fa767f36c4d34f8b2b23f85a683f714ae7f4a870a8bdf"
TALK_OFF = 0xDECD0
TALK_BEFORE = bytes.fromhex("292c")
TALK_AFTER = bytes.fromhex("6429")
TALK_CANDIDATE_REL = "firmware/modified/rom110-talking/gocsdk_xr829"
TALK_APPROVAL_REL = "rom/rom110_talking_approval.json"
TALK_EVIDENCE_CLASS = "ARM_EMULATED+STATIC_ANALYSIS"                                    # 30 B emulados; 2 B so analise estatica
TALK_LABEL = LABELS[2]
SHA_RE = re.compile(r"^[0-9a-f]{64}$")
ID_RE = re.compile(r"^[A-Za-z0-9._-]{6,80}$")
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}")


def sha256(b):
    return hashlib.sha256(b).hexdigest()


Spec = collections.namedtuple("Spec", "schema new_sha candidate_rel approval_rel evidence_class windows")
_LEGACY = object()                       # label omitido: regra congelada de 30 bytes


def spec_for(label=_LEGACY):
    """Spec do perfil pelo rotulo; None = perfil ausente/desconhecido (quem chama RECUSA). Montada na chamada (constantes lidas agora)."""
    w30 = (WINDOW_OFF, ORIG30, PATCH30)
    if label is _LEGACY or label in LABELS[:2]:
        return Spec(SCHEMA, NEW_SHA, CANDIDATE_REL, APPROVAL_REL, EVIDENCE_CLASS, (w30,))
    if label == TALK_LABEL:
        return Spec(TALK_SCHEMA, TALK_NEW_SHA, TALK_CANDIDATE_REL, TALK_APPROVAL_REL, TALK_EVIDENCE_CLASS,
                    (w30, (TALK_OFF, TALK_BEFORE, TALK_AFTER)))
    return None


def _no_spec(label):
    return f"perfil ausente ou desconhecido (ro.308os.rom={label!r}): recusado"


def window_hex(spec=None):
    ws = (spec or spec_for()).windows
    return ",".join("0x%x..0x%x" % (o, o + len(a) - 1) for o, _b, a in ws)


def _differing(x, y):
    return sum(1 for a, b in zip(x, y) if a != b)


def bytes_differing():
    return _differing(ORIG30, PATCH30)


def norm_rel(p):
    """Caminho relativo normalizado com '/' (sem barra inicial); '' se vazio."""
    return posixpath.normpath(str(p).replace("\\", "/")).lstrip("/") if str(p).strip() else ""


def approval_problems(man, label=_LEGACY):
    """Motivos (lista) para recusar o dict do manifesto. Vazia = aprovacao valida frente as constantes do codigo (do perfil `label`)."""
    sp = spec_for(label)
    if sp is None:
        return [_no_spec(label)]
    bad = []
    if not isinstance(man, dict):
        return ["manifesto nao e um objeto JSON"]
    if man.get("schema") != sp.schema:
        bad.append(f"schema deve ser {sp.schema!r}")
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
    if man.get("evidence_class") != sp.evidence_class:
        bad.append(f"evidence_class deve ser {sp.evidence_class!r} (emulacao/analise; nao e prova de campo)")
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
    exp = {"original_sha256": BASE_SHA, "new_sha256": sp.new_sha, "expected_patch_sha256": sp.new_sha,
           "original_image_sha256": IMAGE_ORIG_SHA, "rollback_image_sha256": IMAGE_ORIG_SHA}
    for k, v in exp.items():
        if str(man.get(k, "")).lower() != v:
            bad.append(f"{k} diverge do codigo (esperado {v[:12]}...)")
    wlen = sum(len(a) for _o, _b, a in sp.windows)
    if man.get("patch_window_offset_hex") != window_hex(sp):
        bad.append(f"patch_window_offset_hex deve ser {window_hex(sp)}")
    if man.get("patch_window_length") != wlen or isinstance(man.get("patch_window_length"), bool):
        bad.append(f"patch_window_length deve ser {wlen}")
    if norm_rel(man.get("candidate_file", "")) != sp.candidate_rel:
        bad.append(f"candidate_file deve ser exatamente {sp.candidate_rel}")
    d = man.get("diff")
    want = [{"offset": o, "length": len(a), "before_hex": b.hex(), "after_hex": a.hex(), "bytes_differing": _differing(b, a)}
            for o, b, a in sp.windows]
    if not (isinstance(d, list) and len(d) == len(want)
            and all(isinstance(g, dict) and all(g.get(k) == v for k, v in w.items())
                    and not any(isinstance(g.get(k), bool) for k in ("offset", "length", "bytes_differing")) for g, w in zip(d, want))):
        bad.append(f"diff deve ser exatamente {want}")
    sb, sa = man.get("size_before"), man.get("size_after")
    if isinstance(sb, bool) or isinstance(sa, bool) or not isinstance(sb, int) or sb != sa or sb <= max(o + len(a) for o, _b, a in sp.windows):
        bad.append("size_before/size_after devem ser inteiros iguais")
    ev = man.get("evidence")
    if not isinstance(ev, list) or not ev or not all(isinstance(e, str) and e for e in ev):
        bad.append("evidence deve ser lista nao vazia de textos")
    if not isinstance(man.get("test_results"), dict) or not man.get("test_results"):
        bad.append("test_results deve ser objeto nao vazio")
    return bad


def read_approval(path, root=None, label=_LEGACY):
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
    return man, sha256(raw), approval_problems(man, label)


def binary_problems(orig, new, label=_LEGACY):
    """Motivos para recusar o par (original, candidato): hashes, tamanho, bytes antes/depois e NADA fora das janelas do perfil."""
    sp = spec_for(label)
    if sp is None:
        return [_no_spec(label)]
    bad = []
    if sha256(orig) != BASE_SHA:
        bad.append("original nao e o gocsdk_xr829 NWD S212101 (sha256 diverge da base)")
    if sha256(new) != sp.new_sha:
        bad.append("candidato com sha256 diferente do aprovado")
    if len(orig) != len(new):
        bad.append(f"tamanho diferente (orig {len(orig)} B, candidato {len(new)} B)")
        return bad
    expected = bytearray(orig)
    for off, before, after in sp.windows:
        hi = off + len(before)
        if orig[off:hi] != before:
            bad.append("bytes 'antes' do original nao conferem na janela 0x%x" % off)
        if new[off:hi] != after:
            bad.append("bytes 'depois' do candidato nao conferem na janela 0x%x" % off)
        expected[off:hi] = new[off:hi]
    if bytes(expected) != new:
        bad.append("ha diferenca FORA da janela de 30 bytes" if len(sp.windows) == 1 else "ha diferenca FORA das janelas do perfil")
    return bad


def _resolve(p, root):
    return p if os.path.isabs(p) else os.path.join(root, p)


def op_problems(o, root, cli_manifest=None, check_files=True, label=_LEGACY):
    """Motivos para recusar uma op replace_system_binary da variante nativeexp. cli_manifest = caminho passado em --nativeexp-approved
    (precisa ser o MESMO arquivo declarado na op). check_files: confere tambem os bytes reais (orig_tree + new_file)."""
    sp = spec_for(label)
    if sp is None:
        return [_no_spec(label)]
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
    if str(o.get("new_sha256", "")).lower() != sp.new_sha:
        bad.append("new_sha256 diverge do candidato aprovado")
    nf = norm_rel(o.get("new_file", ""))
    if nf != sp.candidate_rel or os.path.isabs(str(o.get("new_file", ""))) or ":" in str(o.get("new_file", "")):
        bad.append(f"new_file deve ser exatamente {sp.candidate_rel} (relativo; nunca firmware/lab/)")
    if o.get("evidence_class") != sp.evidence_class or o.get("hardware_field_proven") is not False:
        bad.append(f"op deve declarar evidence_class={sp.evidence_class} e hardware_field_proven=false")
    am = o.get("approval_manifest")
    if not am or not isinstance(am, str):
        bad.append("approval_manifest ausente")
        return bad
    man, msha, mbad = read_approval(am, root, label)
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
            bad += binary_problems(od, nd, label)
    return bad


def main(argv):
    label = _LEGACY
    if len(argv) >= 3 and argv[-2] == "--label":
        label, argv = argv[-1], argv[:-2]
    sp = spec_for(label)
    if len(argv) == 2 and argv[0] == "check-approval":
        man, _sha, bad = read_approval(argv[1], label=label)
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            print("aprovacao nativeexp valida: %s (EXPERIMENTO; %s; nao e prova de campo)" % (man["approval_id"], sp.evidence_class))
        return 4 if bad else 0
    if len(argv) == 3 and argv[0] == "check-binaries":
        with open(argv[1], "rb") as fh:
            od = fh.read()
        with open(argv[2], "rb") as fh:
            nd = fh.read()
        bad = binary_problems(od, nd, label)
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            print("par original/candidato ok: diferem so %d byte(s) dentro da janela %s; sha novo %s" % (bytes_differing_actual(od, nd, sp), window_hex(sp), sha256(nd)))
        return 4 if bad else 0
    print(__doc__, file=sys.stderr)
    return 2


def bytes_differing_actual(a, b, spec=None):
    return sum(_differing(a[o:o + len(n)], b[o:o + len(n)]) for o, _b, n in (spec or spec_for()).windows)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
