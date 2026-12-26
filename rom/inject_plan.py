#!/usr/bin/env python3
"""Leitor/validador da receita para rom/inject.sh (ADR-017). OFFLINE; não toca imagem nem dispositivo.

Uso: inject_plan.py <receita.json> <raiz_do_projeto> <diretório_de_trabalho> [--nativeexp-approved <manifesto_aprovacao.json>]
Variante nativeexp (EXPERIMENTO autorizado, ARM_EMULATED, NÃO prova): a op replace_system_binary com variant=nativeexp só é aceita com
--nativeexp-approved <manifesto> (seleção explícita; NENHUMA variável de ambiente a habilita). Valida via rom/nativeexp_approval.py.
Env: INJECT_OPTIONAL = ids de ops opcionais a incluir, separados por vírgula (ex.: privacy:hosts,privapp:whitelist).
Env: INJECT_ENABLE_REPLACE_BINARY=1 liga a validação da op replace_system_binary (DESLIGADA por padrão; ver bloco "replace_system_binary").
     Mesmo ligada, a op só é VALIDADA aqui e gravada em replace_binary.tsv + replace_binary_report.json; rom/inject.sh NÃO a aplica
     (recusa com exit 3 se replace_binary.tsv não estiver vazio) até existir ADR que autorize a escrita.
Gera em <trabalho>: recipe.env, props.tsv, removes.tsv (caminho_na_imagem<TAB>pacote), files.tsv (destino<TAB>origem<TAB>modo<TAB>uid<TAB>gid), mkdirs.tsv (diretorio novo<TAB>pai-modelo; so o do CanAllInOne, ADR-028).
Caminhos da receita são relativos a /system; na imagem ext4 (raiz = /system) perdem o prefixo 'system/'.
"""
import hashlib
import json
import os
import posixpath
import re
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as RG  # noqa: E402  (constantes do CanAllInOne original, ADR-028)

SUPPORTED = {"add_app", "set_prop", "remove_app", "add_file"}
BAD_PROPS = ("ro.product.", "ro.build.fingerprint", "ro.hardware", "ro.board.")
# set_prop: allowlist ESTRITA (O-04). Qualquer outra chave é recusada; BAD_PROPS fica só para a mensagem mais clara.
PROP_HOME = "persist.nwd.launcher.default"        # valor = pacote do add_app (único launcher padrão permitido)
PROP_ROM = "ro.308os.rom"                         # rótulo da ROM
PKG_RE = re.compile(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+")
PROP_ROM_RE = re.compile(r"^7\.1-[0-9.]+(-[a-z]+)?$")
# add_file só pode escrever nestes prefixos (relativos à imagem); nunca binários, framework, boot, recovery
FILE_PREFIXES = ("etc/",)
RECOVERY = ("bin/install-recovery.sh", "recovery-from-boot.p", "etc/recovery-resource.dat")
REMOVE_PREFIXES = ("app/", "priv-app/")
MODE_RE = re.compile(r"^0?[0-7]{3,4}$")


def _sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def _shq(v):
    """Aspas simples POSIX (seguro para `source` no bash; o repr() do Python podia gerar \\ e $ interpretáveis)."""
    return "'" + str(v).replace("'", "'\\''") + "'"


def _img_path(rel, field):
    q = str(rel).replace("\\", "/").lstrip("/")
    if not q.startswith("system/"):
        raise SystemExit(f"{field} deve começar com system/: {rel}")
    q = q[len("system/"):]
    if ".." in q.split("/") or q == "" or re.match(r"^[A-Za-z]:", q):
        raise SystemExit(f"{field} inválido: {rel}")
    return q


# ---------------------------------------------------------------------------------------------------------------------------
# replace_system_binary (ROM 0.9, R09-09). DESLIGADA por padrão: sem enable_replace_binary=True (env INJECT_ENABLE_REPLACE_BINARY=1)
# a receita que a contém é recusada (falha fechada, nunca ignorada). Só valida e emite plano/relatório; não escreve imagem.
# ---------------------------------------------------------------------------------------------------------------------------
RSB_OP = "replace_system_binary"
RSB_ALLOWLIST = ("system/bin/gocsdk_xr829",)                 # caminho EXATO, uma única entrada
# SHA-256 do original conhecido (firmware K2001N_LTDZ_S212101.20230220.092923); o src_sha256 da op precisa ser este E igual à árvore.
KNOWN_BASES = {"system/bin/gocsdk_xr829": "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17"}
RSB_MODE = "0755"
# artefato de laboratório (não provado): nunca é aceito como binário novo, por hash nem por caminho (lab não vira native por troca de rótulo). Espelha recipe_guard_09.
LAB_NEW_SHA256 = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"
LAB_NEW_PREFIX = "firmware/lab/"
RSB_HARD_MAX_BYTES = 16 << 20                                # teto absoluto, independente do max_bytes da receita
SHA_RE = re.compile(r"^[0-9a-f]{64}$")
# campos que apontam alvo/caminho; alvo proibido no mesmo plano (boot/recovery/env/carconfig/init*.rc/framework.jar/dev/MCU)
TARGET_FIELDS = ("op", "to", "path", "apk_path", "target", "partition", "dest")
FORBIDDEN_TOKENS = {"boot", "recovery", "env", "carconfig", "mcu", "dev"}


class ElfError(Exception):
    pass


def forbidden_target(value):
    """True se o texto aponta para boot/recovery/env/carconfig/init*.rc/framework.jar/dev/MCU."""
    t = str(value).replace("\\", "/").lower()
    if any(re.fullmatch(r"init[^/]*\.rc", part) for part in t.split("/")) or "framework.jar" in t:
        return True
    return any(tok in FORBIDDEN_TOKENS for tok in re.split(r"[^a-z0-9]+", t))


def parse_elf32_arm(data):
    """Parser ELF mínimo (stdlib). Exige ELF32 little-endian ARM (EM_ARM=40). Devolve {'interp': str|None, 'needed': [str], ...}.
    Levanta ElfError se magic/classe/endianness/máquina não forem os esperados ou se a estrutura estiver truncada/inconsistente."""
    if len(data) < 52 or data[:4] != b"\x7fELF":
        raise ElfError("magic ELF ausente")
    if data[4] != 1:
        raise ElfError(f"EI_CLASS={data[4]} (esperado 1 = ELF32)")
    if data[5] != 1:
        raise ElfError(f"EI_DATA={data[5]} (esperado 1 = little-endian)")
    e_type, e_machine = struct.unpack_from("<HH", data, 16)
    if e_machine != 40:
        raise ElfError(f"e_machine={e_machine} (esperado 40 = ARM)")
    if e_type not in (2, 3):
        raise ElfError(f"e_type={e_type} (esperado 2 EXEC ou 3 DYN)")
    try:
        e_phoff = struct.unpack_from("<I", data, 28)[0]
        e_phentsize, e_phnum = struct.unpack_from("<HH", data, 42)
        if e_phnum == 0 or e_phentsize != 32:
            raise ElfError(f"program headers inesperados (phentsize={e_phentsize}, phnum={e_phnum})")
        loads, interp, dyn = [], None, None
        for i in range(e_phnum):
            p_type, p_off, p_vaddr, _pa, p_filesz, _ms, _fl, _al = struct.unpack_from("<8I", data, e_phoff + i * 32)
            if p_type == 1:
                loads.append((p_vaddr, p_off, p_filesz))
            elif p_type == 3:
                interp = (p_off, p_filesz)
            elif p_type == 2:
                dyn = (p_off, p_filesz)

        def v2o(va):
            for v, o, sz in loads:
                if v <= va < v + sz:
                    return o + (va - v)
            raise ElfError(f"vaddr 0x{va:x} fora dos PT_LOAD")

        def cstr(off):
            if off >= len(data):
                raise ElfError("string fora do arquivo")
            end = data.find(b"\0", off)
            if end < 0:
                raise ElfError("string sem terminador")
            return data[off:end].decode("ascii")
        interp_s = None
        if interp:
            if interp[0] + interp[1] > len(data):
                raise ElfError("PT_INTERP fora do arquivo")
            interp_s = cstr(interp[0])
        needed = []
        if dyn:
            if dyn[0] + dyn[1] > len(data):
                raise ElfError("PT_DYNAMIC fora do arquivo")
            strtab, offs = None, []
            for j in range(dyn[1] // 8):
                tag, val = struct.unpack_from("<iI", data, dyn[0] + j * 8)
                if tag == 0:
                    break
                if tag == 5:
                    strtab = val
                elif tag == 1:
                    offs.append(val)
            if offs:
                if strtab is None:
                    raise ElfError("DT_NEEDED sem DT_STRTAB")
                base = v2o(strtab)
                needed = [cstr(base + o) for o in offs]
    except (struct.error, UnicodeDecodeError) as ex:
        raise ElfError(f"ELF truncado/inconsistente: {ex}") from ex
    return {"class": 32, "endian": "little", "machine": 40, "type": e_type, "interp": interp_s, "needed": sorted(needed)}


def _resolve(p, root):
    return p if os.path.isabs(p) else os.path.join(root, p)


def _must_file(p, what):
    if os.path.islink(p) or not os.path.isfile(p):
        raise SystemExit(f"{RSB_OP}: {what} inexistente ou symlink: {p}")


def validate_nativeexp(o, ops, root, manifest):
    """Op replace_system_binary da variante nativeexp (EXPERIMENTO autorizado; ARM_EMULATED; NÃO é prova). Exige seleção explícita
    (--nativeexp-approved <manifesto>), aprovação válida (rom/nativeexp_approval.py: constantes do código + bytes reais), ELF compatível e
    metadados do original. Só valida e emite plano/relatório; a escrita (na CÓPIA da imagem) é do inject.sh."""
    if manifest is None:
        raise SystemExit(f"{RSB_OP} nativeexp DESLIGADA: exige --nativeexp-approved <manifesto> (variável de ambiente nunca a habilita)")
    if sum(1 for x in ops if x.get("op") == RSB_OP) != 1:
        raise SystemExit(f"{RSB_OP}: no máximo 1 ocorrência por plano")
    labels = [x.get("value") for x in ops if x.get("op") == "set_prop" and x.get("key") == "ro.308os.rom"]
    label = labels[0] if len(labels) == 1 else None                  # perfil ausente/ambiguo = recusa
    sp = NX.spec_for(label)
    bad = NX.op_problems(o, root, manifest, check_files=True, label=label)
    if bad:
        raise SystemExit(f"{RSB_OP} nativeexp recusada: " + "; ".join(bad))
    path = NX.TARGET
    for x in ops:                                                    # alvos proibidos no mesmo plano
        for f in TARGET_FIELDS:
            v = x.get(f)
            if isinstance(v, str) and x is not o and forbidden_target(v):
                raise SystemExit(f"{RSB_OP}: plano contém alvo proibido ({f}={v!r}); boot/recovery/env/carconfig/init*.rc/framework.jar/dev/MCU nunca")
    for k in ("max_bytes", "orig_tree", "orig_selinux_label", "selinux_label"):
        if o.get(k) in (None, ""):
            raise SystemExit(f"{RSB_OP}: campo obrigatório ausente: {k}")
    mb = o["max_bytes"]
    if isinstance(mb, bool) or not isinstance(mb, int) or not 0 < mb <= RSB_HARD_MAX_BYTES:
        raise SystemExit(f"{RSB_OP}: max_bytes deve ser inteiro em 1..{RSB_HARD_MAX_BYTES}")
    m, om = o.get("meta") or {}, o.get("orig_meta") or {}
    for nm, mm in (("meta", m), ("orig_meta", om)):
        if str(mm.get("mode", "")) != RSB_MODE:
            raise SystemExit(f"{RSB_OP}: {nm}.mode deve ser {RSB_MODE}")
        for k in ("uid", "gid"):
            if isinstance(mm.get(k), bool) or not isinstance(mm.get(k), int) or not 0 <= mm[k] <= 65535:
                raise SystemExit(f"{RSB_OP}: {nm}.{k} inteiro 0..65535 obrigatório")
    if (m["uid"], m["gid"]) != (om["uid"], om["gid"]) or str(o["selinux_label"]) != str(o["orig_selinux_label"]):
        raise SystemExit(f"{RSB_OP}: uid/gid/rótulo SELinux novos diferem do original")
    orig_tree = _resolve(str(o["orig_tree"]), root)
    of = next((c for c in (os.path.join(orig_tree, path), os.path.join(orig_tree, path[len("system/"):])) if os.path.isfile(c)), None)
    nf = _resolve(sp.candidate_rel, root)
    with open(of, "rb") as fh:
        odata = fh.read()
    with open(nf, "rb") as fh:
        ndata = fh.read()
    if not 0 < len(ndata) <= mb:
        raise SystemExit(f"{RSB_OP}: candidato com {len(ndata)} B excede max_bytes={mb}")
    try:
        oe, ne = parse_elf32_arm(odata), parse_elf32_arm(ndata)
    except ElfError as ex:
        raise SystemExit(f"{RSB_OP}: ELF inválido/recusado: {ex}")
    if oe["interp"] != ne["interp"] or oe["needed"] != ne["needed"]:
        raise SystemExit(f"{RSB_OP}: interpretador/DT_NEEDED do candidato diferem do original")
    report = {"op": RSB_OP, "variant": NX.VARIANT, "path": path, "src_sha256": NX.BASE_SHA, "new_sha256": sp.new_sha, "size_before": len(odata),
              "size_after": len(ndata), "size_diff": 0, "patch_window": NX.window_hex(sp), "bytes_differing": NX.bytes_differing_actual(odata, ndata, sp),
              "mode": RSB_MODE, "uid": m["uid"], "gid": m["gid"], "selinux_label": str(o["selinux_label"]), "elf": ne,
              "approval_id": o["approval_id"], "approval_manifest": o["approval_manifest"], "approval_manifest_sha256": o["approval_manifest_sha256"],
              "evidence_class": sp.evidence_class, "hardware_field_proven": False, "applied_by_inject_sh": False}
    return {"path": path[len("system/"):], "new_file": nf, "mode": RSB_MODE, "uid": m["uid"], "gid": m["gid"], "kind": "nativeexp",
            "new_sha": sp.new_sha, "src_sha": NX.BASE_SHA, "label": label, "evidence_class": sp.evidence_class, "approval_id": o["approval_id"], "approval_sha": str(o["approval_manifest_sha256"]).lower(),
            "report": report}


def validate_replace_binary(o, ops, root, enabled, nativeexp_manifest=None):
    """Valida a op e devolve o registro do plano + relatório. Qualquer falha => SystemExit (exit != 0)."""
    if o.get("variant") == NX.VARIANT:
        return validate_nativeexp(o, ops, root, nativeexp_manifest)
    if nativeexp_manifest is not None:
        raise SystemExit(f"{RSB_OP}: --nativeexp-approved só vale para a op da variante nativeexp (a op native não é habilitada por ele)")
    if not enabled:
        raise SystemExit(f"{RSB_OP} está DESLIGADA por padrão (ligar só com INJECT_ENABLE_REPLACE_BINARY=1 / enable_replace_binary=True e ADR)")
    if sum(1 for x in ops if x.get("op") == RSB_OP) != 1:
        raise SystemExit(f"{RSB_OP}: no máximo 1 ocorrência por plano")
    path = str(o.get("path", "")).replace("\\", "/")
    if path not in RSB_ALLOWLIST:
        raise SystemExit(f"{RSB_OP} recusado: caminho fora da allowlist {RSB_ALLOWLIST}: {o.get('path')!r}")
    lab_nf = posixpath.normpath(str(o.get("new_file", "")).replace("\\", "/")).lower().lstrip("/")
    if str(o.get("new_sha256", "")).strip().lower() == LAB_NEW_SHA256 or lab_nf.startswith(LAB_NEW_PREFIX) or "/" + LAB_NEW_PREFIX in "/" + lab_nf:
        raise SystemExit(f"{RSB_OP} recusado: new_file/new_sha256 é o artefato de laboratório (firmware/lab/ ou sha {LAB_NEW_SHA256[:8]}…); lab nunca vira native")
    if str(o.get("new_sha256", "")).strip().lower() == NX.TALK_NEW_SHA:
        raise SystemExit(f"{RSB_OP} recusado: new_sha256 do perfil 1.1 (ADR-031) só existe na variante nativeexp 1.1")
    for x in ops:                                                    # alvos proibidos no mesmo plano
        for f in TARGET_FIELDS:
            v = x.get(f)
            if isinstance(v, str) and x is not o and forbidden_target(v):
                raise SystemExit(f"{RSB_OP}: plano contém alvo proibido ({f}={v!r}); boot/recovery/env/carconfig/init*.rc/framework.jar/dev/MCU nunca")
    for k in ("src_sha256", "new_file", "new_sha256", "max_bytes", "orig_tree", "evidence_manifest", "evidence_manifest_sha256",
              "orig_selinux_label", "selinux_label"):
        if o.get(k) in (None, ""):
            raise SystemExit(f"{RSB_OP}: campo obrigatório ausente: {k}")
    src_sha, new_sha = str(o["src_sha256"]).lower(), str(o["new_sha256"]).lower()
    if not SHA_RE.match(src_sha) or not SHA_RE.match(new_sha):
        raise SystemExit(f"{RSB_OP}: src_sha256/new_sha256 devem ser SHA-256 hex de 64 caracteres")
    if src_sha != KNOWN_BASES.get(path):
        raise SystemExit(f"{RSB_OP}: src_sha256 diverge da base conhecida ({KNOWN_BASES.get(path)})")
    mb = o["max_bytes"]
    if isinstance(mb, bool) or not isinstance(mb, int) or not 0 < mb <= RSB_HARD_MAX_BYTES:
        raise SystemExit(f"{RSB_OP}: max_bytes deve ser inteiro em 1..{RSB_HARD_MAX_BYTES}")
    m, om = o.get("meta") or {}, o.get("orig_meta") or {}
    for nm, mm in (("meta", m), ("orig_meta", om)):
        if str(mm.get("mode", "")) != RSB_MODE:
            raise SystemExit(f"{RSB_OP}: {nm}.mode deve ser {RSB_MODE}")
        for k in ("uid", "gid"):
            if isinstance(mm.get(k), bool) or not isinstance(mm.get(k), int) or not 0 <= mm[k] <= 65535:
                raise SystemExit(f"{RSB_OP}: {nm}.{k} inteiro 0..65535 obrigatório")
    if (m["uid"], m["gid"]) != (om["uid"], om["gid"]):
        raise SystemExit(f"{RSB_OP}: uid/gid novos ({m['uid']}/{m['gid']}) diferem do original ({om['uid']}/{om['gid']})")
    if str(o["selinux_label"]) != str(o["orig_selinux_label"]):
        raise SystemExit(f"{RSB_OP}: rótulo SELinux novo difere do original")
    orig = _resolve(str(o["orig_tree"]), root)
    cand = [os.path.join(orig, path), os.path.join(orig, path[len("system/"):])]
    of = next((c for c in cand if os.path.isfile(c)), None)
    if of is None:
        raise SystemExit(f"{RSB_OP}: original não encontrado na árvore de origem ({orig})")
    _must_file(of, "original")
    nf = _resolve(str(o["new_file"]), root)
    _must_file(nf, "new_file")
    with open(of, "rb") as fh:
        odata = fh.read()
    with open(nf, "rb") as fh:
        ndata = fh.read()
    if hashlib.sha256(odata).hexdigest() != src_sha:
        raise SystemExit(f"{RSB_OP}: src_sha256 não confere com o arquivo da árvore de origem")
    if hashlib.sha256(ndata).hexdigest() != new_sha:
        raise SystemExit(f"{RSB_OP}: new_sha256 não confere com new_file")
    if not 0 < len(ndata) <= mb:
        raise SystemExit(f"{RSB_OP}: new_file com {len(ndata)} B excede max_bytes={mb}")
    try:
        oe, ne = parse_elf32_arm(odata), parse_elf32_arm(ndata)
    except ElfError as ex:
        raise SystemExit(f"{RSB_OP}: ELF inválido/recusado: {ex}")
    if oe["interp"] != ne["interp"]:
        raise SystemExit(f"{RSB_OP}: interpretador difere (orig={oe['interp']!r}, novo={ne['interp']!r})")
    if oe["needed"] != ne["needed"]:
        raise SystemExit(f"{RSB_OP}: DT_NEEDED difere (orig={oe['needed']}, novo={ne['needed']})")
    mp = _resolve(str(o["evidence_manifest"]), root)
    _must_file(mp, "evidence_manifest")
    with open(mp, "rb") as fh:
        mraw = fh.read()
    msha = hashlib.sha256(mraw).hexdigest()
    if msha != str(o["evidence_manifest_sha256"]).lower():
        raise SystemExit(f"{RSB_OP}: SHA-256 do evidence_manifest diverge do declarado no plano")
    try:
        man = json.loads(mraw.decode("utf-8"))
    except (ValueError, UnicodeDecodeError) as ex:
        raise SystemExit(f"{RSB_OP}: evidence_manifest não é JSON válido: {ex}")
    if not isinstance(man, dict) or isinstance(man.get("BT_PATCH_PROVEN"), bool) or man.get("BT_PATCH_PROVEN") != 1:
        raise SystemExit(f"{RSB_OP}: evidence_manifest sem BT_PATCH_PROVEN: 1 (flag no plano não basta)")
    ev = man.get("evidence")
    if not isinstance(ev, list) or not ev or not all(isinstance(e, (str, dict)) and e for e in ev):
        raise SystemExit(f"{RSB_OP}: evidence_manifest sem lista 'evidence' não vazia")
    if str(man.get("new_sha256", "")).lower() != new_sha:
        raise SystemExit(f"{RSB_OP}: evidence_manifest.new_sha256 não referencia o binário novo")
    n = min(len(odata), len(ndata))
    diff = sum(1 for a, b in zip(odata[:n], ndata[:n]) if a != b) + abs(len(odata) - len(ndata))
    report = {"op": RSB_OP, "path": path, "src_sha256": src_sha, "new_sha256": new_sha, "size_before": len(odata), "size_after": len(ndata),
              "size_diff": len(ndata) - len(odata), "bytes_differing": diff, "max_bytes": mb, "mode": RSB_MODE, "uid": m["uid"], "gid": m["gid"],
              "selinux_label": str(o["selinux_label"]), "elf": ne, "evidence_manifest": o["evidence_manifest"], "evidence_manifest_sha256": msha,
              "evidence_count": len(ev), "applied_by_inject_sh": False}
    return {"path": path[len("system/"):], "new_file": nf, "mode": RSB_MODE, "uid": m["uid"], "gid": m["gid"], "kind": "native",
            "new_sha": new_sha, "src_sha": src_sha, "approval_id": "-", "approval_sha": "-", "report": report}


def plan(recipe_path, root, work, optional=(), enable_replace_binary=False, nativeexp_manifest=None):
    with open(recipe_path, encoding="utf-8") as fh:
        d = json.load(fh)
    ops = d["operations"]
    sys.path.insert(0, root)
    from toolkit import rombuilder  # guarda de pacotes protegidos
    # FALHA FECHADA: sem o conjunto de essenciais do toolkit a guarda de remove_app ficaria incompleta (antes: `except: pass`).
    try:
        from toolkit import romprofiles
        extra = romprofiles.essential_set([])
    except Exception as ex:  # noqa: BLE001
        raise SystemExit(f"toolkit.romprofiles indisponível ({type(ex).__name__}: {ex}); recusando (falha fechada, sem guarda de essenciais)")
    if not extra:
        raise SystemExit("toolkit.romprofiles.essential_set devolveu conjunto vazio; recusando (falha fechada)")
    chk = rombuilder.essential_checklist(d, extra)
    if not chk["ok"]:
        raise SystemExit("checklist de essenciais falhou: " + "; ".join(chk["errors"]))
    protected = set(rombuilder.PROTECTED) | set(extra)
    apps = [o for o in ops if o.get("op") == "add_app"]
    if len(apps) != 1:
        raise SystemExit("receita deve ter exatamente 1 add_app")
    a = apps[0]
    src = a["src"] if os.path.isabs(a["src"]) else os.path.join(root, a["src"])
    for k in ("name", "sha256", "package"):
        if not a.get(k):
            raise SystemExit(f"add_app sem '{k}'")
    if not PKG_RE.fullmatch(str(a["package"])):
        raise SystemExit(f"add_app: nome de pacote inválido: {a['package']!r}")
    meta = a.get("meta", {})
    if int(meta.get("uid", 0)) != 0 or int(meta.get("gid", 0)) != 0:
        raise SystemExit("uid/gid do APK devem ser 0 nesta receita")
    props, removes, files, skipped, newdirs = [], [], [], [], []
    seen_keys = set()
    rsb = [validate_replace_binary(o, ops, root, enable_replace_binary, nativeexp_manifest) for o in ops if o.get("op") == RSB_OP]
    if nativeexp_manifest is not None and not rsb:
        raise SystemExit("--nativeexp-approved informado mas a receita não tem a op replace_system_binary nativeexp")
    for o in ops:
        k = o.get("op")
        if k == RSB_OP:
            continue                                   # já validada acima (falha fechada se desligada)
        if k not in SUPPORTED:
            raise SystemExit(f"operação não suportada por inject.sh: {k}")
        if k == "set_prop":
            key, val = o.get("key"), o.get("value")
            if not isinstance(key, str) or not isinstance(val, str):
                raise SystemExit(f"set_prop: key/value devem ser texto: {key!r}={val!r}")
            if key.startswith(BAD_PROPS):
                raise SystemExit(f"set_prop recusado (identidade do aparelho): {key}")
            if key in seen_keys:
                raise SystemExit(f"set_prop duplicado: {key}")
            seen_keys.add(key)
            if key == PROP_HOME:
                if val != a["package"]:
                    raise SystemExit(f"set_prop {PROP_HOME} deve valer o pacote do add_app ({a['package']}), não {val!r}")
            elif key == PROP_ROM:
                if not PROP_ROM_RE.fullmatch(val):
                    raise SystemExit(f"set_prop {PROP_ROM}={val!r} fora do padrão ^7\\.1-[0-9.]+-[a-z]+$")
            else:
                raise SystemExit(f"set_prop recusado (fora da allowlist: só {PROP_HOME} e {PROP_ROM}): {key}")
            props.append((key, val))
        elif k == "remove_app":
            pkg = o.get("package")
            if not pkg or pkg in protected:
                raise SystemExit(f"remove_app recusado (protegido/ausente): {pkg}")
            if o.get("mode", "disable") != "disable":
                raise SystemExit(f"remove_app {pkg}: só mode=disable")
            if not o.get("evidence") or not o.get("reversal"):
                raise SystemExit(f"remove_app {pkg}: exige evidence e reversal")
            p = _img_path(o.get("apk_path", ""), "apk_path")
            if not p.startswith(REMOVE_PREFIXES) or not p.endswith(".apk") or p.count("/") not in (1, 2):
                raise SystemExit(f"remove_app {pkg}: apk_path deve ser system/(app|priv-app)/[<Dir>/]<arquivo>.apk: {o.get('apk_path')}")
            removes.append((p, pkg))
        elif k == "add_file":
            if o.get("optional") and o.get("id") not in optional and o.get("to") != RG.CAI_DST:
                skipped.append(o.get("id") or o.get("to"))
                continue
            p = _img_path(o.get("to", ""), "to")
            cai = o.get("to") == RG.CAI_DST                        # ADR-028: único add_file fora de system/etc/ (perfil 1.1, SHA-256 fixo)
            if cai:
                labels = [x.get("value") for x in ops if x.get("op") == "set_prop" and x.get("key") == PROP_ROM]
                pr = RG.cai_problems(o, RG.PROFILES["1.1"]) + ([] if labels == [RG.PROFILES["1.1"]["label"]] else
                                                               [f"add_file {RG.CAI_DST} só na receita {RG.PROFILES['1.1']['label']} (ro.308os.rom={labels})"])
                if pr:
                    raise SystemExit("add_file CanAllInOne recusado: " + "; ".join(pr))
                if o.get("optional"):
                    raise SystemExit("add_file CanAllInOne não pode ser opcional")
            elif not p.startswith(FILE_PREFIXES) or p in RECOVERY or "recovery" in p:
                raise SystemExit(f"add_file recusado (fora de system/etc/ ou recuperação): {o.get('to')}")
            s = o["src"] if os.path.isabs(o["src"]) else os.path.join(root, o["src"])
            if not os.path.isfile(s):
                raise SystemExit(f"add_file: src inexistente: {s}")
            if not o.get("sha256") or _sha(s) != o["sha256"]:
                raise SystemExit(f"add_file: sha256 de {o['src']} não confere com a receita")
            if cai and _sha(s) != RG.CAI_SHA:
                raise SystemExit(f"add_file CanAllInOne: SHA-256 do arquivo difere do fixo {RG.CAI_SHA[:12]}…")
            m = o.get("meta", {})
            mode = str(m.get("mode", "0644"))
            if not MODE_RE.match(mode) or int(mode, 8) & 0o6000:
                raise SystemExit(f"add_file: modo inválido {mode}")
            if int(m.get("uid", 0)) != 0 or int(m.get("gid", 0)) != 0:
                raise SystemExit("add_file: uid/gid devem ser 0")
            files.append((p, s, mode, 0, 0))
            if cai:
                newdirs.append((posixpath.dirname(p), posixpath.dirname(posixpath.dirname(p))))   # (diretório novo, pai-modelo que já existe no original)
    paths = [f[0] for f in files] + [r[0] for r in removes]
    if len(set(paths)) != len(paths):
        raise SystemExit("caminhos duplicados entre add_file/remove_app")
    os.makedirs(work, exist_ok=True)
    with open(os.path.join(work, "recipe.env"), "w") as f:
        f.write("APK_SRC=%s\nAPK_SHA=%s\nAPK_NAME=%s\nAPK_PKG=%s\nAPK_PRIV=%s\nAPK_MODE=%s\nORIG_SHA=%s\n" % tuple(map(_shq, (
            src, a["sha256"], a["name"], a["package"], "1" if a.get("priv") else "0",
            str(meta.get("mode", "0644")), d["image"]["orig_sha256"]))))
    with open(os.path.join(work, "props.tsv"), "w") as f:
        for k, v in props:
            f.write(f"{k}\t{v}\n")
    with open(os.path.join(work, "removes.tsv"), "w") as f:
        for p, pkg in removes:
            f.write(f"{p}\t{pkg}\n")
    with open(os.path.join(work, "files.tsv"), "w") as f:
        for p, s, mode, u, g in files:
            f.write(f"{p}\t{s}\t{mode}\t{u}\t{g}\n")
    with open(os.path.join(work, "mkdirs.tsv"), "w") as f:      # diretorios novos (so config/app/.app, ADR-028): caminho<TAB>pai-modelo
        for dpath, model in newdirs:
            f.write(f"{dpath}\t{model}\n")
    with open(os.path.join(work, "replace_binary.tsv"), "w") as f:      # vazio por padrão; inject.sh recusa se não estiver vazio (sem ADR)
        for r in rsb:
            f.write(f"{r['path']}\t{r['new_file']}\t{r['mode']}\t{r['uid']}\t{r['gid']}\t{r['kind']}\t{r['new_sha']}\t{r['src_sha']}\t{r['approval_id']}\t{r['approval_sha']}\t{r.get('label', '')}\t{r.get('evidence_class', '')}\n")
    if rsb:
        with open(os.path.join(work, "replace_binary_report.json"), "w", encoding="utf-8") as f:
            json.dump(rsb[0]["report"], f, indent=2, sort_keys=True)
    return {"props": props, "removes": removes, "files": files, "skipped_optional": skipped, "priv": bool(a.get("priv")),
            "replace_binary": rsb[0]["report"] if rsb else None}


if __name__ == "__main__":
    argv = sys.argv[1:]
    nx = None
    if len(argv) == 5 and argv[3] == "--nativeexp-approved":      # seleção explícita; variável de ambiente nunca habilita a op nativeexp
        nx, argv = argv[4], argv[:3]
    if len(argv) != 3:
        sys.exit(__doc__)
    opt = tuple(x for x in os.environ.get("INJECT_OPTIONAL", "").split(",") if x)
    r = plan(argv[0], argv[1], argv[2], opt, os.environ.get("INJECT_ENABLE_REPLACE_BINARY") == "1", nx)
    print(f"plano: {len(r['props'])} set_prop, {len(r['removes'])} remove_app(disable), {len(r['files'])} add_file; "
          f"opcionais ignorados: {r['skipped_optional'] or 'nenhum'}")
