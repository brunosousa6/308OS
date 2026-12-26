#!/usr/bin/env python3
"""Guarda única da ROM 0.9 (receita -> build / staging). OFFLINE; não toca imagem nem dispositivo.

Usada por rom/make_recipe_09.py (constantes), rom/build_09.sh (`check <receita> build`) e rom/ota/stage_09.py (`guard(d, "stage")`).

  python3 rom/recipe_guard_09.py check <receita.json> build|stage     # exit 0 = aceita; exit 4 = recusada (motivos em stderr)
  python3 rom/recipe_guard_09.py check <receita.json> build_nativeexp|stage_nativeexp <manifesto_aprovacao.json>   # só nativeexp, seleção explícita
  python3 rom/recipe_guard_09.py provenance <receita.json> <imagem.img> <saida.json>   # build_09.sh: amarra receita<->imagem (debugfs, só leitura)
  python3 rom/recipe_guard_09.py negative                            # controle negativo de PLANO (sem imagem); exit 0 só se TODOS abortarem

Regras (docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/.../06_ROM09_BUILDER.md): base = system.img ORIGINAL da NWD; ops só add_app,
add_file (system/etc/; perfil 1.1: + 1 CanAllInOne original, ADR-028), set_prop; NENHUM remove_app (com.nwd.audioset/setting.service/kernel e demais protegidos ficam); APK do shell
vc >= 50 com o assinante já instalado; variante lab NUNCA constrói nem entra em staging; replace_system_binary só aparece na variante
native e, mesmo assim, o inject.sh a recusa (exit 3) até existir ADR que autorize escrita (INJECT_ENABLE_REPLACE_BINARY nunca é ligado aqui).
"""
import hashlib
import json
import ntpath
import os
import posixpath
import re
import shutil
import subprocess
import sys
import tempfile
import time

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
SIGNER = "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681"   # o mesmo instalado na central (vc33..vc50)
MIN_VC = 50
SHELL_PKG = "br.os308.shell"
ORIG_MANIFEST = "backups/session_20261127_175531/manifest.json"
ORIG_TREE = "firmware/extracted/S212101"
BUILD_PREFIX = "firmware/builds/308os-7.1-0.9-"
BUILD_NAME_RE = re.compile(r"^308os-7\.1-0\.9-[A-Za-z0-9._-]+$")                 # um único componente sob firmware/builds/
OUTPUT_RE = re.compile(r"^[A-Za-z0-9._+-]+$")                                    # nome de arquivo puro (sem / \ espaço)
GOCSDK_IN_IMAGE = "/bin/gocsdk_xr829"                                            # raiz da system.img = system/ (inject.sh: dump /build.prop)
LABELS = {"compat": "7.1-0.9-compat", "native": "7.1-0.9-native", "lab": "7.1-0.9-lab", "nativeexp": "7.1-0.9-nativeexp"}
NATIVEEXP_CTX = ("build_nativeexp", "stage_nativeexp")        # contextos que SÓ existem com seleção explícita (--nativeexp-approved <manifesto>)
NATIVEEXP_NAME_PREFIX = "308os-7.1-0.9-nativeexp"
BASE_GOCSDK_SHA = "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17"      # original NWD S212101 (confirmado)
LAB_GOCSDK = "firmware/lab/rom09/gocsdk_xr829.dualpass"
LAB_GOCSDK_PREFIX = "firmware/lab/"
LAB_GOCSDK_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"       # artefato de laboratório (não provado)
FLAGS_DST = "system/etc/308os_rom_features.json"
# C44(b), ADR-028 (decisao do Bruno 19/12/2026): a receita 1.1 (e SO ela) carrega UM add_file fora de system/etc/: o CanAllInOne.apk ORIGINAL
# (26.10.30A) em system/config/app/.app/, pasta que o update_config.sh copia para /nwdappconfig/app no boot. Caminho, origem e SHA-256 FIXOS aqui
# (fonte unica; make_recipe_110.py, inject_plan.py e check_images.sh leem estas constantes). Origem fora do Git (backups/ e ignorado).
CAI_DST = "system/config/app/.app/CanAllInOne.apk"
CAI_SRC = "backups/canallinone_26.10.30A/CanAllInOne.apk"
CAI_SHA = "5d5eb076a125f1b5d172e458a1929074b26870635fb74ba1c296fc809e7087a1"
CAI_META = {"mode": "0644", "uid": 0, "gid": 0}      # na imagem root:root 0644 (inject_plan so aceita uid/gid 0); no boot o update_config.sh faz chmod 777/chown system:system
CAI_PROFILE_VERSION = "1.1.0"
NEVER_REMOVE = ("com.nwd.audioset", "com.nwd.setting.service", "com.nwd.kernel")
ALLOWED_OPS = ("add_app", "add_file", "set_prop", "replace_system_binary")
ALLOWED_PROPS = ("persist.nwd.launcher.default", "ro.308os.rom")
# Perfis de release (ROM 0.9 = padrao, comportamento congelado; ROM 1.0.0 e 1.1.0 = derivadas da nativeexp, so contextos *_nativeexp).
# A 1.0.0 leva a mesma op gocsdk de 30 bytes da 0.9. A 1.1.0 muda APK, rotulo/versao, flags E o gocsdk_xr829: 30 bytes + 2 bytes (ADR-031),
# com aprovacao propria. Os hashes (candidatos e janelas) NAO moram aqui: seguem em ORIG_SHA/BASE_GOCSDK_SHA e rom/nativeexp_approval.py.
DEFAULT_PROFILE = "0.9"
PROFILES = {
    "0.9": {"version": "0.9", "label": LABELS["nativeexp"], "name_prefix": NATIVEEXP_NAME_PREFIX, "build_prefix": BUILD_PREFIX,
            "build_re": BUILD_NAME_RE, "usb_dir": "ROM_09_NATIVEEXP",
            "zips": ("1_TESTE_nao_grava_0.9_nativeexp.zip", "2_INSTALAR_rom_0.9_nativeexp.zip")},
    "1.0": {"version": "1.0.0", "label": "7.1-1.0.0-native", "name_prefix": "308os-7.1-1.0.0-native",
            "build_prefix": "firmware/builds/308os-7.1-1.0.0-", "build_re": re.compile(r"^308os-7\.1-1\.0\.0-[A-Za-z0-9._-]+$"),
            "usb_dir": "ROM_100_NATIVE", "zips": ("1_TESTE_nao_grava_1.0.0.zip", "2_INSTALAR_rom_1.0.0.zip")},
    "1.1": {"version": "1.1.0", "label": "7.1-1.1.0-conectada", "name_prefix": "308os-7.1-1.1.0-conectada",
            "build_prefix": "firmware/builds/308os-7.1-1.1.0-", "build_re": re.compile(r"^308os-7\.1-1\.1\.0-[A-Za-z0-9._-]+$"),
            "usb_dir": "ROM_110_CONECTADA", "zips": ("1_TESTE_nao_grava_1.1.0.zip", "2_INSTALAR_rom_1.1.0.zip")},
}
NX_LABELS = tuple(p["label"] for p in PROFILES.values())      # rotulos que o provenance/ check_images tratam como "variante nativeexp"
STAGE_ONLY_COMPAT = "stage: só a variante compat pode ir ao USB (native exige ADR + prova de campo; lab nunca)"


def _nx():
    """Validador unico da aprovacao experimental (rom/nativeexp_approval.py, so stdlib). Import preguicoso: o fluxo compat nao depende dele;
    ausente = ImportError = recusa (falha fechada) em qualquer caminho nativeexp."""
    here = os.path.dirname(os.path.abspath(__file__))
    if here not in sys.path:
        sys.path.insert(0, here)
    import nativeexp_approval
    return nativeexp_approval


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


def get_profile(profile=None):
    """Perfil por nome ('0.9' padrao | '1.0'); desconhecido = SystemExit (falha fechada)."""
    if isinstance(profile, dict):
        return profile
    key = DEFAULT_PROFILE if profile is None else str(profile)
    if key not in PROFILES:
        raise SystemExit(f"perfil de release desconhecido: {key!r} (validos: {sorted(PROFILES)})")
    return PROFILES[key]


def _path_problems(img, profile=None):
    """build_dir exatamente firmware/builds/308os-7.1-0.9-<nome> (um componente, sem '..', sem caminho absoluto/drive/barra invertida);
    output = nome de arquivo puro. Recusa antes de qualquer mkdir/cp do build_09.sh (P2-5)."""
    bad = []
    P = get_profile(profile)
    bd, out = img.get("build_dir"), img.get("output")
    if not isinstance(bd, str) or "\\" in bd or ":" in bd or ".." in bd.split("/") or ".." in bd or bd.startswith("/"):
        bad.append(f"build_dir inválido (absoluto, '..', drive ou barra invertida): {bd!r}")
    else:
        parts = bd.split("/")
        if len(parts) != 3 or "/".join(parts[:2]) != "firmware/builds" or not P["build_re"].match(parts[2]):
            bad.append(f"build_dir fora de {P['build_prefix']}<nome> (exatamente firmware/builds/<nome>): {bd!r}")
    if not isinstance(out, str) or not OUTPUT_RE.match(out) or ".." in out or out.startswith("."):
        bad.append(f"image.output deve ser só um nome de arquivo (sem '/', '\\', '..'): {out!r}")
    return bad


def lab_artifact_problems(o):
    """Motivos para recusar uma op replace_system_binary que aponta o artefato de laboratório (por hash OU por caminho)."""
    bad = []
    if str(o.get("new_sha256", "")).strip().lower() == LAB_GOCSDK_SHA:
        bad.append("replace_system_binary: new_sha256 é o artefato de laboratório (lab nunca vira native)")
    if str(o.get("new_sha256", "")).strip().lower() == _nx().TALK_NEW_SHA:
        bad.append("replace_system_binary: new_sha256 do perfil 1.1 (ADR-031) só existe na variante nativeexp 1.1")
    nf = posixpath.normpath(str(o.get("new_file", "")).replace("\\", "/")).lower().lstrip("/")
    if nf.startswith(LAB_GOCSDK_PREFIX) or ("/" + LAB_GOCSDK_PREFIX) in ("/" + nf):
        bad.append(f"replace_system_binary: new_file sob {LAB_GOCSDK_PREFIX} (artefato de laboratório): {o.get('new_file')!r}")
    return bad


def cai_problems(o, P):
    """Motivos para recusar um add_file do CanAllInOne original (ADR-028). Vazio = aceito: SO perfil 1.1, destino/origem/SHA-256/meta EXATOS."""
    bad = []
    if P["version"] != CAI_PROFILE_VERSION:
        bad.append(f"add_file {CAI_DST} só existe no perfil {CAI_PROFILE_VERSION} (perfil {P['version']} recusa)")
    if o.get("to") != CAI_DST:
        bad.append(f"add_file CanAllInOne: destino deve ser exatamente {CAI_DST}: {o.get('to')!r}")
    if str(o.get("sha256", "")) != CAI_SHA:
        bad.append(f"add_file {CAI_DST}: sha256 deve ser o do CanAllInOne 26.10.30A original {CAI_SHA[:8]}…")
    if o.get("src") != CAI_SRC:
        bad.append(f"add_file {CAI_DST}: src deve ser exatamente {CAI_SRC}: {o.get('src')!r}")
    if o.get("meta") != CAI_META:
        bad.append(f"add_file {CAI_DST}: meta deve ser {CAI_META}: {o.get('meta')!r}")
    if o.get("optional") or o.get("lab_only") or o.get("install") is False:
        bad.append(f"add_file {CAI_DST}: não pode ser opcional/lab")
    return bad


def guard(d, ctx, root=None, approval=None, profile=None):
    """Lista de motivos de recusa (vazia = aceita). ctx = 'build' | 'stage' | 'generate' (só make_recipe_09.py: deixa a receita lab EXISTIR como registro do ensaio; build/stage a recusam).
    ctx 'build_nativeexp' | 'stage_nativeexp' (e 'generate' com variante nativeexp): a receita nativeexp só passa com a seleção explícita
    `approval` (caminho do manifesto de aprovação experimental = --nativeexp-approved) idêntico ao declarado na op e validado por rom/nativeexp_approval.py.
    A decisão nativeexp depende do RÓTULO ro.308os.rom, nunca de substring do nome."""
    bad = []
    gen = ctx == "generate"
    root = root or ROOT_DIR
    P = get_profile(profile)
    nx = recipe_label(d) == P["label"]
    nx_ctx = ctx in NATIVEEXP_CTX
    if P is not PROFILES[DEFAULT_PROFILE]:      # perfil 1.0: so existe a variante nativeexp-derivada, com selecao explicita e rotulo exato
        if not nx_ctx and not gen:
            bad.append(f"perfil {P['version']}: só contextos {NATIVEEXP_CTX} (seleção explícita com manifesto de aprovação)")
        if recipe_label(d) != P["label"]:
            bad.append(f"perfil {P['version']}: ro.308os.rom deve ser {P['label']!r} (recebido {recipe_label(d)!r})")
    if nx_ctx and not nx:
        bad.append("contexto nativeexp (--nativeexp-approved) só vale para receita com ro.308os.rom=" + P["label"])
    if nx and ctx in ("build", "stage"):
        bad.append("variante nativeexp exige seleção explícita (--nativeexp-approved <manifesto>); sem ela nunca constrói nem entra em staging")
    nx_ok = nx and (nx_ctx or gen)
    NX = _nx() if nx else None
    if _is_lab(d) and not gen:
        bad.append("variante lab (lab_only/install=false/nome lab): nunca constrói nem entra em staging")
    img = d.get("image") or {}
    bad += _path_problems(img, P)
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
    if nx:
        # variante nativeexp: UMA op nativeexp (caminho + manifesto validado + rótulo); a exceção ao veto do hash de lab é só esta.
        name, bdir = str(d.get("name", "")), str(img.get("build_dir", "")).rsplit("/", 1)[-1]
        if not name.startswith(P["name_prefix"]) or not bdir.startswith(P["name_prefix"]):
            bad.append(f"nativeexp: name e build_dir devem começar com {P['name_prefix']}")
        if len(rsb) != 1:
            bad.append("nativeexp: exatamente uma op replace_system_binary")
        if nx_ok:
            if approval is None:
                bad.append("nativeexp: manifesto de aprovação (--nativeexp-approved) não informado")
            for o in rsb:
                bad += ["nativeexp: " + m for m in NX.op_problems(o, root, approval, label=P["label"])]
        for o in rsb:
            if o.get("lab_only") or o.get("install") is False:
                bad.append("nativeexp: op marcada lab")
    elif rsb:
        native = "native" in str(d.get("name", "")) or (gen and _is_lab(d))
        if not (gen and _is_lab(d)):                      # lab nunca vira native por troca de rótulo (P2-6)
            for o in rsb:
                bad += lab_artifact_problems(o)
        for o in rsb:
            if o.get("variant") == "nativeexp":
                bad.append("op nativeexp só existe em receita com ro.308os.rom=" + LABELS["nativeexp"])
        if ctx in ("stage", "stage_nativeexp"):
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
        if o.get("op") == "add_file":
            if o.get("to") == CAI_DST:
                bad += cai_problems(o, P)
            elif str(o.get("to", "")).replace("\\", "/") != FLAGS_DST:
                bad.append(f"add_file só pode gravar {FLAGS_DST} (flags somente leitura)"
                           + (f" ou {CAI_DST} (só no perfil 1.1, com o SHA-256 fixo)" if P["version"] == CAI_PROFILE_VERSION else "") + f": {o.get('to')}")
        if o.get("op") == "set_prop":
            if o.get("key") not in ALLOWED_PROPS:
                bad.append(f"set_prop fora da allowlist: {o.get('key')}")
            elif o.get("key") == "ro.308os.rom" and o.get("value") not in (LABELS["compat"], LABELS["native"], LABELS["nativeexp"]) + ((LABELS["lab"],) if gen else ()) \
                    and o.get("value") != P["label"]:
                bad.append(f"rótulo ro.308os.rom não permitido: {o.get('value')!r}")
    if P["version"] == CAI_PROFILE_VERSION and sum(1 for o in ops if o.get("op") == "add_file" and o.get("to") == CAI_DST) != 1:
        bad.append(f"perfil {P['version']}: a receita deve ter exatamente 1 add_file {CAI_DST} (CanAllInOne original, ADR-028)")
    if ctx == "stage" and not bad and [o for o in ops if o.get("op") == "set_prop" and o.get("value") == LABELS["native"]]:
        bad.append(STAGE_ONLY_COMPAT)
    return bad


# --- amarração receita -> imagem (P1-2) -----------------------------------------------------------------------------------
PROVENANCE = "provenance.json"


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for b in iter(lambda: f.read(1 << 22), b""):
            h.update(b)
    return h.hexdigest()


_WIN_DRIVE_RE = re.compile(r"^([A-Za-z]):[\\/]")


def _wsl_path(p):
    """Caminho para o WSL. Caminho Windows com letra de unidade (C:\\x ou C:/x) é reconhecido ANTES de os.path.abspath:
    no Linux, abspath trataria 'C:\\x' como relativo e o prefixaria com o diretório corrente (/home/.../C:/x)."""
    s = str(p)
    m = _WIN_DRIVE_RE.match(s)
    if m:
        return "/mnt/" + m.group(1).lower() + "/" + ntpath.normpath(s[3:]).replace("\\", "/")
    p = os.path.abspath(s).replace("\\", "/")
    m = _WIN_DRIVE_RE.match(p)
    if m:
        return "/mnt/" + m.group(1).lower() + p[2:]
    return p


def read_image_file_sha256(img, path=GOCSDK_IN_IMAGE):
    """SHA-256 do arquivo `path` DENTRO da imagem ext4, lido (somente leitura) com `debugfs -R "dump"` para um temporário.
    debugfs ausente (nem no PATH nem via WSL), arquivo ausente/vazio ou erro => SystemExit (falha fechada). Sem env/flag para pular."""
    with tempfile.TemporaryDirectory() as td:
        dst = os.path.join(td, "f.bin")
        if shutil.which("debugfs"):
            cmd = ["debugfs", "-R", f"dump {path} {dst}", str(img)]
        elif shutil.which("wsl"):
            cmd = ["wsl", "-e", "sh", "-c", f'debugfs -R "dump {path} /tmp/.308os_prov.$$" "$0" >&2 && sha256sum /tmp/.308os_prov.$$ | cut -d" " -f1; rm -f /tmp/.308os_prov.$$',
                   _wsl_path(img)]
        else:
            raise SystemExit("debugfs indisponível neste ambiente (nem no PATH nem via WSL): não consigo ler o binário dentro da imagem; recusado (falha fechada)")
        r = subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=300)
        if cmd[0] == "wsl":
            out = r.stdout.strip().lower()
            if r.returncode != 0 or not re.fullmatch(r"[0-9a-f]{64}", out):
                raise SystemExit(f"debugfs (WSL) não leu {path} em {img}: rc={r.returncode} {r.stderr.strip()[-200:]}")
            return out
        if r.returncode != 0 or not os.path.isfile(dst) or os.path.getsize(dst) == 0:
            raise SystemExit(f"debugfs não leu {path} em {img}: rc={r.returncode} {r.stderr.strip()[-200:]}")
        return sha256_file(dst)


def recipe_label(d):
    return next((o.get("value") for o in d.get("operations") or [] if o.get("op") == "set_prop" and o.get("key") == "ro.308os.rom"), None)


def make_provenance(recipe_path, img, reader=None, root=None):
    """Registro que build_09.sh grava em <build_dir>/provenance.json: sha da receita, variante, sha da imagem, gocsdk lido de DENTRO da imagem."""
    with open(recipe_path, "rb") as fh:
        raw = fh.read()
    d = json.loads(raw.decode("utf-8"))
    variant = recipe_label(d)
    gsha = (reader or read_image_file_sha256)(img)
    if variant == LABELS["compat"] and gsha != BASE_GOCSDK_SHA:
        raise SystemExit(f"compat com gocsdk_xr829 diferente do original NWD dentro da imagem: {gsha} != {BASE_GOCSDK_SHA}")
    pv = {"schema": 1, "recipe_sha256": hashlib.sha256(raw).hexdigest(), "variant": variant, "build_dir": (d.get("image") or {}).get("build_dir"),
          "image": os.path.basename(str(img)), "image_sha256": sha256_file(img), "gocsdk_path": GOCSDK_IN_IMAGE, "gocsdk_sha256": gsha,
          "created_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    if variant in NX_LABELS:
        NX = _nx()
        # amarra: sha do gocsdk ORIGINAL e NOVO, aprovação experimental, classe de evidência. O binário relido da imagem tem de ser o candidato aprovado.
        ops = [o for o in d.get("operations") or [] if o.get("op") == "replace_system_binary"]
        if len(ops) != 1:
            raise SystemExit("nativeexp sem exatamente uma op replace_system_binary: provenance recusada")
        sp = NX.spec_for(variant)
        bad = NX.op_problems(ops[0], root or ROOT_DIR, None, check_files=False, label=variant)
        if bad:
            raise SystemExit("nativeexp: aprovação inválida para a provenance: " + "; ".join(bad))
        if gsha != sp.new_sha:
            raise SystemExit(f"nativeexp: gocsdk_xr829 dentro da imagem ({gsha}) difere do candidato aprovado ({sp.new_sha})")
        pv.update({"gocsdk_original_sha256": NX.BASE_SHA, "gocsdk_new_sha256": sp.new_sha, "approval_id": ops[0]["approval_id"],
                   "approval_manifest": ops[0]["approval_manifest"], "approval_manifest_sha256": ops[0]["approval_manifest_sha256"],
                   "evidence_class": sp.evidence_class, "hardware_field_proven": False, "rollback_image_sha256": NX.IMAGE_ORIG_SHA})
    return pv


def verify_provenance(build_dir, recipe, img, img_sha, root, reader=None):
    """Confere provenance.json de <build_dir> contra receita, imagem e o gocsdk relido da imagem. Lista de motivos (vazia = ok); SystemExit se o leitor falhar."""
    p = os.path.join(build_dir, PROVENANCE)
    if not os.path.isfile(p):
        return [f"{PROVENANCE} ausente: o build_dir precisa vir de rom/build_09.sh"]
    try:
        with open(p, encoding="utf-8") as fh:
            pv = json.load(fh)
        with open(os.path.join(build_dir, "recipe.json"), "rb") as fh:
            rawrec = fh.read()
    except (OSError, ValueError) as ex:
        return [f"{PROVENANCE}/recipe.json ilegível: {ex}"]
    bad = []
    if not isinstance(pv, dict) or pv.get("schema") != 1:
        return [f"{PROVENANCE} com schema desconhecido"]
    if pv.get("recipe_sha256") != hashlib.sha256(rawrec).hexdigest():
        bad.append("provenance.recipe_sha256 não confere com recipe.json")
    label = recipe_label(recipe)
    if pv.get("variant") != LABELS["compat"] or label != LABELS["compat"]:
        bad.append(f"variante não é compat (provenance={pv.get('variant')!r}, receita={label!r})")
    if pv.get("image_sha256") != img_sha or pv.get("image") != os.path.basename(img):
        bad.append("provenance.image/image_sha256 não conferem com a imagem")
    rimg = recipe.get("image") or {}
    rel = os.path.relpath(os.path.abspath(build_dir), os.path.abspath(root)).replace("\\", "/")
    if rel != rimg.get("build_dir") or pv.get("build_dir") != rimg.get("build_dir"):
        bad.append(f"build_dir real ({rel}) difere de recipe.image.build_dir ({rimg.get('build_dir')})")
    if os.path.basename(img) != rimg.get("output"):
        bad.append(f"imagem {os.path.basename(img)} difere de recipe.image.output ({rimg.get('output')})")
    if bad:
        return bad
    got = (reader or read_image_file_sha256)(img)
    if got != BASE_GOCSDK_SHA:
        bad.append(f"gocsdk_xr829 dentro da imagem ({got}) difere do original NWD ({BASE_GOCSDK_SHA})")
    if pv.get("gocsdk_sha256") != got:
        bad.append("provenance.gocsdk_sha256 não confere com o binário relido da imagem")
    return bad


def verify_provenance_nativeexp(build_dir, recipe, img, img_sha, root, reader=None, profile=None):
    """Como verify_provenance, mas para a variante nativeexp (separada: a de compat segue estrita). Exige provenance com sha ORIGINAL e NOVO do
    gocsdk e que o binário relido (debugfs) de DENTRO da imagem seja o candidato aprovado. Lista de motivos (vazia = ok)."""
    NX = _nx()
    P = get_profile(profile)
    sp = NX.spec_for(P["label"])
    p = os.path.join(build_dir, PROVENANCE)
    if not os.path.isfile(p):
        return [f"{PROVENANCE} ausente: o build_dir precisa vir de rom/build_09.sh --nativeexp-approved"]
    try:
        with open(p, encoding="utf-8") as fh:
            pv = json.load(fh)
        with open(os.path.join(build_dir, "recipe.json"), "rb") as fh:
            rawrec = fh.read()
    except (OSError, ValueError) as ex:
        return [f"{PROVENANCE}/recipe.json ilegível: {ex}"]
    if not isinstance(pv, dict) or pv.get("schema") != 1:
        return [f"{PROVENANCE} com schema desconhecido"]
    bad = []
    label = recipe_label(recipe)
    if pv.get("recipe_sha256") != hashlib.sha256(rawrec).hexdigest():
        bad.append("provenance.recipe_sha256 não confere com recipe.json")
    if pv.get("variant") != P["label"] or label != P["label"]:
        bad.append(f"variante não é nativeexp (provenance={pv.get('variant')!r}, receita={label!r})")
    if pv.get("image_sha256") != img_sha or pv.get("image") != os.path.basename(img):
        bad.append("provenance.image/image_sha256 não conferem com a imagem")
    rimg = recipe.get("image") or {}
    rel = os.path.relpath(os.path.abspath(build_dir), os.path.abspath(root)).replace("\\", "/")
    if rel != rimg.get("build_dir") or pv.get("build_dir") != rimg.get("build_dir"):
        bad.append(f"build_dir real ({rel}) difere de recipe.image.build_dir ({rimg.get('build_dir')})")
    if os.path.basename(img) != rimg.get("output"):
        bad.append(f"imagem {os.path.basename(img)} difere de recipe.image.output ({rimg.get('output')})")
    ops = [o for o in recipe.get("operations") or [] if o.get("op") == "replace_system_binary"]
    if len(ops) != 1:
        bad.append("receita nativeexp sem exatamente uma op replace_system_binary")
    else:
        bad += ["aprovação: " + m for m in NX.op_problems(ops[0], root, None, check_files=True, label=P["label"])]
        for k, v in (("approval_id", ops[0].get("approval_id")), ("approval_manifest", ops[0].get("approval_manifest")),
                     ("approval_manifest_sha256", ops[0].get("approval_manifest_sha256"))):
            if pv.get(k) != v:
                bad.append(f"provenance.{k} diverge da op da receita")
    for k, v in (("gocsdk_original_sha256", NX.BASE_SHA), ("gocsdk_new_sha256", sp.new_sha), ("evidence_class", sp.evidence_class),
                 ("rollback_image_sha256", NX.IMAGE_ORIG_SHA)):
        if pv.get(k) != v:
            bad.append(f"provenance.{k} diverge do aprovado")
    if pv.get("hardware_field_proven") is not False:
        bad.append("provenance.hardware_field_proven deve ser false")
    if bad:
        return bad
    got = (reader or read_image_file_sha256)(img)
    if got != sp.new_sha:
        bad.append(f"gocsdk_xr829 dentro da imagem ({got}) difere do candidato aprovado ({sp.new_sha})")
    if pv.get("gocsdk_sha256") != got:
        bad.append("provenance.gocsdk_sha256 não confere com o binário relido da imagem")
    return bad


def main(argv):
    if len(argv) == 4 and argv[0] == "provenance":
        out = argv[3]
        if os.path.exists(out):
            print(f"{out} já existe: não sobrescrevo", file=sys.stderr)
            return 3
        pv = make_provenance(argv[1], argv[2])
        with open(out, "w", encoding="utf-8", newline="\n") as fh:
            json.dump(pv, fh, ensure_ascii=False, indent=2)
            fh.write("\n")
        print(f"provenance gravada: {out} (gocsdk={pv['gocsdk_sha256'][:12]} imagem={pv['image_sha256'][:12]})")
        return 0
    if argv == ["negative"]:
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        import negative_cases_09
        return negative_cases_09.main()
    prof = None
    if len(argv) == 6 and argv[0] == "check" and argv[4] == "--profile":       # check <receita> build_nativeexp <manifesto> --profile 1.0
        prof, argv = argv[5], argv[:4]
    if len(argv) == 4 and argv[0] == "check" and argv[2] in NATIVEEXP_CTX:     # seleção explícita: check <receita> build_nativeexp <manifesto>
        with open(argv[1], encoding="utf-8") as fh:
            d = json.load(fh)
        bad = guard(d, argv[2], approval=argv[3], profile=prof)
        for b in bad:
            print("RECUSADO: " + b, file=sys.stderr)
        if not bad:
            ec = _nx().spec_for(get_profile(prof)["label"]).evidence_class
            print(f"guarda {get_profile(prof)['version']} ({argv[2]}): receita nativeexp aceita (EXPERIMENTO; {ec}; não é prova de campo)")
        return 4 if bad else 0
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
