#!/usr/bin/env python3
"""Leitor/validador da receita para rom/inject.sh (ADR-017). OFFLINE; não toca imagem nem dispositivo.

Uso: inject_plan.py <receita.json> <raiz_do_projeto> <diretório_de_trabalho>
Env: INJECT_OPTIONAL = ids de ops opcionais a incluir, separados por vírgula (ex.: privacy:hosts,privapp:whitelist).
Gera em <trabalho>: recipe.env, props.tsv, removes.tsv (caminho_na_imagem<TAB>pacote), files.tsv (destino<TAB>origem<TAB>modo<TAB>uid<TAB>gid).
Caminhos da receita são relativos a /system; na imagem ext4 (raiz = /system) perdem o prefixo 'system/'.
"""
import hashlib
import json
import os
import re
import sys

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


def plan(recipe_path, root, work, optional=()):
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
    props, removes, files, skipped = [], [], [], []
    seen_keys = set()
    for o in ops:
        k = o.get("op")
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
            if o.get("optional") and o.get("id") not in optional:
                skipped.append(o.get("id") or o.get("to"))
                continue
            p = _img_path(o.get("to", ""), "to")
            if not p.startswith(FILE_PREFIXES) or p in RECOVERY or "recovery" in p:
                raise SystemExit(f"add_file recusado (fora de system/etc/ ou recuperação): {o.get('to')}")
            s = o["src"] if os.path.isabs(o["src"]) else os.path.join(root, o["src"])
            if not os.path.isfile(s):
                raise SystemExit(f"add_file: src inexistente: {s}")
            if not o.get("sha256") or _sha(s) != o["sha256"]:
                raise SystemExit(f"add_file: sha256 de {o['src']} não confere com a receita")
            m = o.get("meta", {})
            mode = str(m.get("mode", "0644"))
            if not MODE_RE.match(mode) or int(mode, 8) & 0o6000:
                raise SystemExit(f"add_file: modo inválido {mode}")
            if int(m.get("uid", 0)) != 0 or int(m.get("gid", 0)) != 0:
                raise SystemExit("add_file: uid/gid devem ser 0")
            files.append((p, s, mode, 0, 0))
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
    return {"props": props, "removes": removes, "files": files, "skipped_optional": skipped, "priv": bool(a.get("priv"))}


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    opt = tuple(x for x in os.environ.get("INJECT_OPTIONAL", "").split(",") if x)
    r = plan(sys.argv[1], sys.argv[2], sys.argv[3], opt)
    print(f"plano: {len(r['props'])} set_prop, {len(r['removes'])} remove_app(disable), {len(r['files'])} add_file; "
          f"opcionais ignorados: {r['skipped_optional'] or 'nenhum'}")
