"""Manifesto de árvore extraída: arquivos, permissões, UID/GID, symlinks, xattrs e contexto SELinux.

Duas fontes de metadados:
  1. `stat`/`os.listxattr` do sistema de arquivos — só em POSIX; no Windows modo/UID/GID/xattr NÃO são representativos
     e são ignorados (ficam None).
  2. SIDECAR `308os_fsmeta.json` — formato INTERNO do 308 OS (schema `308os.fsmeta/1`), independente de plataforma.
     NÃO é compatível com `fs_config`/`file_contexts` do AOSP nem foi validado contra o que make_ext4fs/e2fsdroid esperam;
     é só a forma declarativa de carregar metadados quando a extração perdeu (ex.: extraído no Windows).

Contexto SELinux: a central reporta SELinux Disabled (kernel/selinux.txt); contextos são registrados como metadado inerte.
"""
from __future__ import annotations

import hashlib
import json
import os
import stat as stlib
import tempfile
from pathlib import Path

META_NAME = "308os_fsmeta.json"
SCHEMA = "308os.fsmeta/1"
IGNORED = {META_NAME, "308os_changes.json"}
FIELDS = ("mode", "uid", "gid", "link", "xattrs", "selinux")


def load_meta(root: str | Path) -> dict:
    p = Path(root) / META_NAME
    if not p.exists():
        return {}
    d = json.loads(p.read_text(encoding="utf-8"))
    if d.get("schema") != SCHEMA:
        raise ValueError(f"sidecar com schema inesperado: {d.get('schema')!r}")
    return d.get("entries", {})


def save_meta(root: str | Path, entries: dict) -> None:
    doc = {"schema": SCHEMA, "origin": "308os-internal; NÃO é fs_config/file_contexts do AOSP",
           "entries": {k: entries[k] for k in sorted(entries)}}
    (Path(root) / META_NAME).write_bytes((json.dumps(doc, indent=2, ensure_ascii=False) + "\n").encode("utf-8"))


def _sha256(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for c in iter(lambda: f.read(1 << 20), b""):
            h.update(c)
    return h.hexdigest()


def posix_meta_available() -> bool:
    return os.name == "posix"


def _stat_meta(p: Path) -> dict:
    if not posix_meta_available():
        return {}
    st = os.lstat(p)
    m = {"mode": format(stlib.S_IMODE(st.st_mode), "04o"), "uid": st.st_uid, "gid": st.st_gid}
    if hasattr(os, "listxattr"):
        try:
            xs = {}
            for n in os.listxattr(p, follow_symlinks=False):
                xs[n] = os.getxattr(p, n, follow_symlinks=False).decode("latin1")
            sel = xs.pop("security.selinux", None)
            if xs:
                m["xattrs"] = xs
            if sel is not None:
                m["selinux"] = sel.rstrip("\0")
        except OSError:
            pass
    return m


def build(root: str | Path, hashes: bool = True) -> dict:
    """{caminho_relativo: entrada}. Entradas só do sidecar (symlink declarado sem arquivo real) entram como `declared_only`."""
    r = Path(root)
    side = load_meta(r)
    out: dict[str, dict] = {}
    for dirpath, dirnames, filenames in os.walk(r):
        dp = Path(dirpath)
        for name in sorted(dirnames + filenames):
            p = dp / name
            rel = p.relative_to(r).as_posix()
            if rel in IGNORED:
                continue
            if p.is_symlink():
                e = {"type": "symlink", "link": os.readlink(p).replace("\\", "/")}
            elif p.is_dir():
                e = {"type": "dir"}
            else:
                e = {"type": "file", "size": p.stat().st_size}
                if hashes:
                    e["sha256"] = _sha256(p)
            real = _stat_meta(p)
            src = []
            if real:
                e.update(real)
                src.append("stat")
            for k, v in side.get(rel, {}).items():
                if k == "type":
                    continue
                e[k] = v
                if "sidecar" not in src:
                    src.append("sidecar")
            e["meta_source"] = "+".join(src) if src else "none"
            out[rel] = e
    # symlink declarado no sidecar mas não materializável (ex.: Windows sem privilégio): registrado, marcado
    for rel, m in side.items():
        if rel not in out and m.get("type") == "symlink":
            e = {"type": "symlink", "link": m.get("link"), "declared_only": True, "meta_source": "sidecar"}
            e.update({k: v for k, v in m.items() if k in FIELDS and k != "link"})
            out[rel] = e
        elif rel not in out:
            out.setdefault("__orphan_meta__", {})[rel] = m
    return dict(sorted(out.items()))


def diff(a: dict, b: dict) -> dict:
    """Compara dois manifestos: adicionados, removidos, conteúdo alterado e metadados alterados (campo a campo)."""
    a = {k: v for k, v in a.items() if k != "__orphan_meta__"}
    b = {k: v for k, v in b.items() if k != "__orphan_meta__"}
    added = sorted(set(b) - set(a))
    removed = sorted(set(a) - set(b))
    content, meta = [], []
    for k in sorted(set(a) & set(b)):
        x, y = a[k], b[k]
        if x["type"] != y["type"] or x.get("sha256") != y.get("sha256"):
            content.append(k)
        for f in FIELDS:
            if x.get(f) is not None and y.get(f) is not None and x.get(f) != y.get(f):
                meta.append({"path": k, "field": f, "a": x.get(f), "b": y.get(f)})
            elif (x.get(f) is None) != (y.get(f) is None):
                meta.append({"path": k, "field": f, "a": x.get(f), "b": y.get(f)})
    return {"added": added, "removed": removed, "content_changed": content, "meta_changed": meta,
            "identical": not (added or removed or content or meta)}


def probe_support() -> dict:
    """Mede, em pasta temporária, o que ESTE ambiente consegue preservar (símbolos, chmod, chown, xattr, SELinux)."""
    res = {"os": os.name, "symlink": False, "mode_bits": False, "chown": False, "xattr": False, "selinux": False, "notes": []}
    with tempfile.TemporaryDirectory() as t:
        d = Path(t)
        f = d / "f"
        f.write_bytes(b"x")
        try:
            os.symlink("f", d / "l")
            res["symlink"] = os.readlink(d / "l") == "f"
        except (OSError, NotImplementedError, AttributeError) as ex:
            res["notes"].append(f"symlink indisponível: {type(ex).__name__}")
        if posix_meta_available():
            os.chmod(f, 0o751)
            res["mode_bits"] = stlib.S_IMODE(os.stat(f).st_mode) == 0o751
            res["chown"] = hasattr(os, "geteuid") and os.geteuid() == 0
            if hasattr(os, "setxattr"):
                try:
                    os.setxattr(f, "user.lab", b"1")
                    res["xattr"] = os.getxattr(f, "user.lab") == b"1"
                except OSError as ex:
                    res["notes"].append(f"xattr user.* recusado pelo fs: {ex.errno}")
            res["selinux"] = os.path.isdir("/sys/fs/selinux")
        else:
            res["notes"].append("Windows: bits de modo, UID/GID, xattr e SELinux não são representáveis no fs; usar sidecar 308os_fsmeta.json")
    return res
