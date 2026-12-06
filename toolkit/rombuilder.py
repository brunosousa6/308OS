"""ROM Builder — ARQUITETURA (experimental).

Fluxo previsto:
  base (firmware extraído/backup) → receita (JSON) → plano validado → aplicação em cópia de trabalho
  → manifesto de alterações → reconstrução de imagens → validação.

Nesta fase:
  * receita, validação e plano: IMPLEMENTADOS
  * aplicação em cópia de diretório extraído (sem tocar a base): IMPLEMENTADA (operações de arquivo)
  * overlay declarativo (launcher, bootanimation, assets, apps) compilado para receita; recusa remover/substituir
    componentes originais OBRIGATÓRIOS (fwlib/required.py: 28 pacotes NWD coletados + framework)
  * reconstrução de imagens REAIS (system.img ext4, IMAGEWTY, boot/recovery da central): BLOQUEADA — ver BLOCKED_OPS,
    FORMAT_SUPPORT e docs/firmware/ROM_BUILD_PLAN.md. O laboratório (fwlib/lab.py) só reconstrói fixtures ARTIFICIAIS.
"""
from __future__ import annotations

import hashlib
import json
import re
import shutil
import time
from dataclasses import dataclass, field
from pathlib import Path

from .fwlib import fsmanifest, pathguard
from .fwlib.required import REQUIRED_PACKAGES, FRAMEWORK_PATH_PREFIXES, norm_path, touches_framework

ROOT = Path(__file__).resolve().parent.parent
MODIFIED = ROOT / "firmware" / "modified"

# Pacotes que NUNCA podem ser removidos (funções automotivas a preservar — docs/SECURITY.md)
PROTECTED = {
    "com.nwd.kernel", "com.nwd.mycar", "com.nwd.can.setting", "com.nwd.can.help", "com.nwd.audioset",
    "com.nwd.radio", "com.nwd.radio.service", "com.nwd.bt.music", "com.nwd.android.phone", "com.bt.bc03",
    "com.nwd.backcar", "com.nwd.setting.service", "com.nwd.factory.setting", "com.nwd.whole.machine",
    "com.android.car.setting", "com.android.settings", "com.android.systemui", "android",
    "com.nwd.update",   # atualizador do fabricante: único caminho de update oficial (2026-12-06)
} | set(REQUIRED_PACKAGES)   # superconjunto: lista histórica ∪ 28 pacotes coletados + framework
# Remoção permitida só com evidência registrada ("comprovadamente dispensáveis")
OPERATIONS = {"add_app", "remove_app", "set_bootanimation", "set_prop", "add_service", "add_file", "add_branding"}
BLOCKED_OPS = {"rebuild_system_image", "rebuild_imagewty", "sign_ota", "modify_boot", "modify_bootloader", "update_mcu"}


# Capacidade por formato (declaração do builder; o laboratório fwlib/lab.py verifica que os resultados concordam)
FORMAT_SUPPORT = {
    "android-bootimg-v0": {"inventory": True, "extract": True, "modify": True, "rebuild": True, "support": "reconstrói (fixture)"},
    "android-bootimg-v1": {"inventory": True, "extract": True, "modify": True, "rebuild": True, "support": "reconstrói (fixture)"},
    "android-bootimg-v2": {"inventory": True, "extract": True, "modify": True, "rebuild": True, "support": "reconstrói (fixture)"},
    "android-bootimg-v3+": {"inventory": False, "extract": False, "modify": False, "rebuild": False, "support": "não suportado (parser recusa)"},
    "android-vendor-bootimg": {"inventory": False, "extract": False, "modify": False, "rebuild": False, "support": "não suportado (só detecção por magic)"},
    "android-sparse": {"inventory": True, "extract": True, "modify": True, "rebuild": True, "support": "reconstrói (fixture)"},
    "ext4": {"inventory": True, "extract": False, "modify": False, "rebuild": False, "support": "inspeção apenas"},
    "allwinner-imagewty": {"inventory": True, "extract": True, "modify": False, "rebuild": False, "support": "inspeção apenas"},
    "allwinner-imagewty-encrypted": {"inventory": True, "extract": False, "modify": False, "rebuild": False, "support": "inspeção apenas (só detecta 'encrypted')"},
    "directory": {"inventory": True, "extract": False, "modify": True, "rebuild": False, "support": "alvo de overlay (cópia de trabalho; não gera imagem)"},
}
OVERLAY_SCHEMA = "308os.rom-overlay/1"
_NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]*$")
_MODE_RE = re.compile(r"^0?[0-7]{3,4}$")
COPY_OPS = ("add_app", "set_bootanimation", "add_file", "add_branding")


@dataclass
class Recipe:
    name: str
    base: str                       # diretório extraído
    operations: list[dict] = field(default_factory=list)
    inventory: dict = field(default_factory=dict)   # {pacote: caminho do APK relativo à raiz extraída}; opcional

    @classmethod
    def load(cls, path: str | Path) -> "Recipe":
        d = json.loads(Path(path).read_text(encoding="utf-8"))
        return cls(d["name"], d["base"], d.get("operations", []), d.get("inventory", {}))


def _dest(op: dict) -> str | None:
    """Destino relativo de uma operação de cópia, ou None se não for cópia / dados ausentes."""
    k = op.get("op")
    if k == "add_app":
        n = op.get("name", "")
        return f"system/{'priv-app' if op.get('priv') else 'app'}/{n}/{n}.apk" if n else None
    if k == "set_bootanimation":
        return "system/media/bootanimation.zip"
    if k in ("add_file", "add_branding"):
        return str(op["to"]) if op.get("to") else None
    return None


def _escapes(p: str) -> bool:
    """True se o caminho declarado sai da raiz via '..' ou é absoluto de unidade (C:)."""
    q = str(p).replace("\\", "/")
    depth = 0
    for seg in q.split("/"):
        if seg == "..":
            depth -= 1
            if depth < 0:
                return True
        elif seg not in ("", "."):
            depth += 1
    return bool(re.match(r"^[A-Za-z]:", q))


def _required_paths(recipe: Recipe) -> dict[str, str]:
    """{caminho normalizado: pacote} para pacotes obrigatórios presentes no inventário."""
    return {norm_path(v): k for k, v in recipe.inventory.items() if k in REQUIRED_PACKAGES}


def _validate_meta(meta: dict) -> list[str]:
    r = []
    if "mode" in meta:
        m = str(meta["mode"])
        if not _MODE_RE.match(m):
            r.append(f"mode inválido {m!r} (octal, ex. 0644)")
        elif int(m, 8) & 0o6000:
            r.append("setuid/setgid não permitido em overlay")
    for k in ("uid", "gid"):
        if k in meta and (not isinstance(meta[k], int) or isinstance(meta[k], bool) or meta[k] < 0):
            r.append(f"{k} deve ser inteiro >= 0")
    return r


def validate(recipe: Recipe) -> dict:
    """Um erro por operação ofensora (motivos concatenados)."""
    errors, warnings = [], []
    base = Path(recipe.base)
    if not base.is_dir():
        errors.append(f"base inexistente: {base}")
    req_paths = _required_paths(recipe)
    for i, op in enumerate(recipe.operations):
        kind = op.get("op")
        if kind in BLOCKED_OPS:
            errors.append(f"#{i} {kind}: BLOQUEADO nesta fase (formato/recuperação não validados)")
            continue
        if kind not in OPERATIONS:
            errors.append(f"#{i} operação desconhecida: {kind}")
            continue
        why: list[str] = []
        if kind == "remove_app":
            pkg = op.get("package")
            if not pkg:
                why.append("exige 'package'")
            elif pkg in PROTECTED:
                why.append(f"{pkg} é protegido/obrigatório (função automotiva)")
            if not op.get("evidence"):
                why.append("remove_app exige 'evidence' (por que é comprovadamente dispensável)")
            ap = op.get("apk_path")
            if ap:
                if _escapes(ap):
                    why.append(f"apk_path fora da raiz: {ap}")
                elif touches_framework(ap):
                    why.append("apk_path sob system/framework/ (framework obrigatório)")
                elif norm_path(ap) in req_paths:
                    why.append(f"apk_path pertence ao componente obrigatório {req_paths[norm_path(ap)]}")
                elif not recipe.inventory:
                    warnings.append(f"#{i} apk_path sem inventário: o mapeamento caminho→pacote NÃO é verificável (limitação)")
            if op.get("mode", "disable") == "delete":
                warnings.append(f"#{i} delete físico: preferir 'disable' (mover para /system/.308os-removed)")
        if kind in COPY_OPS:
            src = Path(op.get("src", ""))
            if not src.exists():
                why.append(f"src inexistente: {src}")
            if kind == "add_app":
                n = op.get("name", "")
                if not _NAME_RE.match(n or ""):
                    why.append(f"name inválido {n!r}")
                if op.get("package") in REQUIRED_PACKAGES:
                    why.append(f"substitui o componente obrigatório {op['package']}")
            d = _dest(op)
            if d is None:
                why.append("destino ausente (to/name)")
            elif _escapes(d):
                why.append(f"destino fora da raiz: {d}")
            else:
                if touches_framework(d):
                    why.append("destino sob system/framework/ (framework obrigatório)")
                if norm_path(d) in req_paths:
                    why.append(f"sobrescreve o componente obrigatório {req_paths[norm_path(d)]}")
        if kind in COPY_OPS:
            meta = op.get("meta") or {}
            why += _validate_meta(meta)
            if meta.get("selinux_context"):
                warnings.append(f"#{i} selinux_context registrado como metadado inerte (central reporta SELinux Disabled)")
        if kind == "set_prop":
            k = op.get("key", "")
            if k.startswith(("ro.product.", "ro.build.fingerprint", "ro.hardware", "ro.board.")):
                why.append(f"{k}: identidade do dispositivo não pode ser alterada (quebra compatibilidade NWD/OTA)")
            f = op.get("file", "system/build.prop")
            if _escapes(f) or touches_framework(f):
                why.append(f"file inválido: {f}")
        if kind == "add_service":
            warnings.append(f"#{i} add_service: serviço init exige revisão SELinux/permissões")
        if why:
            errors.append(f"#{i} {kind}: " + "; ".join(why))
    return {"ok": not errors, "errors": errors, "warnings": warnings}


def plan(recipe: Recipe) -> list[dict]:
    steps = []
    for op in recipe.operations:
        k = op["op"]
        meta = op.get("meta") or {}
        if k == "add_app":
            steps.append({"op": k, "copy": op["src"], "to": norm_path(_dest(op)), "meta": meta})
        elif k == "remove_app":
            steps.append({"op": k, "package": op["package"], "apk_path": op.get("apk_path"), "mode": op.get("mode", "disable")})
        elif k == "set_bootanimation":
            steps.append({"op": k, "copy": op["src"], "to": norm_path(_dest(op)), "meta": meta})
        elif k == "set_prop":
            steps.append({"op": k, "file": norm_path(op.get("file", "system/build.prop")), "key": op["key"], "value": op["value"]})
        elif k in ("add_file", "add_branding"):
            steps.append({"op": k, "copy": op["src"], "to": norm_path(op["to"]), "meta": meta})
        elif k == "add_service":
            steps.append({"op": k, "rc": op.get("rc"), "note": "requer revisão manual"})
    return steps


def _sha_file(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def _file_meta(meta: dict) -> dict:
    m = {"mode": str(meta.get("mode", "0644")).zfill(4), "uid": meta.get("uid", 0), "gid": meta.get("gid", 0)}
    if meta.get("selinux_context"):
        m["selinux"] = meta["selinux_context"]
    if meta.get("xattrs"):
        m["xattrs"] = dict(meta["xattrs"])
    return m


def _mkparents(work: Path, rel: str, side: dict) -> None:
    """Cria diretórios ausentes de `rel` e declara 0755 root:root no sidecar para os que não existiam."""
    cur = Path(rel).parent
    missing = []
    while str(cur) not in (".", "") and not (work / cur).exists():
        missing.append(cur.as_posix())
        cur = cur.parent
    (work / Path(rel).parent).mkdir(parents=True, exist_ok=True)
    for d in missing:
        side.setdefault(d, {"mode": "0755", "uid": 0, "gid": 0})


def _post_check(recipe: Recipe, base: Path, work: Path) -> dict:
    """Defesa em profundidade: componentes obrigatórios (por inventário) e system/framework/ intactos na cópia de trabalho."""
    problems, preserved, unverified = [], [], []
    for pkg in sorted(REQUIRED_PACKAGES):
        rel = recipe.inventory.get(pkg)
        if rel is None:
            unverified.append(pkg)
            continue
        b, w = base / norm_path(rel), work / norm_path(rel)
        if not b.exists():
            unverified.append(pkg)
        elif not w.exists() or _sha_file(b) != _sha_file(w):
            problems.append(f"{pkg}: {rel} removido/alterado")
        else:
            preserved.append(pkg)
    fw = base / "system" / "framework"
    if fw.is_dir():
        for f in sorted(p for p in fw.rglob("*") if p.is_file()):
            rel = f.relative_to(base)
            if not (work / rel).is_file() or _sha_file(f) != _sha_file(work / rel):
                problems.append(f"framework: {rel.as_posix()} removido/alterado")
    return {"problems": problems, "preserved": preserved, "unverified": unverified}


def apply(recipe: Recipe, workdir: str | Path | None = None) -> dict:
    v = validate(recipe)
    if not v["ok"]:
        raise ValueError("receita inválida: " + "; ".join(v["errors"]))
    base = Path(recipe.base)
    work = Path(workdir) if workdir else MODIFIED / f"{recipe.name}_{time.strftime('%Y%m%d_%H%M%S')}"
    need = sum(f.stat().st_size for f in base.rglob("*") if f.is_file() and not f.is_symlink()) if base.is_dir() else 0
    pathguard.check_output(work, need_bytes=need)   # guarda única de saída (B3): dispositivos, .., fora do laboratório, espaço
    if work.exists():
        raise FileExistsError(work)
    shutil.copytree(base, work, symlinks=True)
    side = fsmanifest.load_meta(work)
    changes = []
    for s in plan(recipe):
        k = s["op"]
        if "copy" in s:
            dst = work / s["to"]
            _mkparents(work, s["to"], side)
            shutil.copyfile(s["copy"], dst)
            side[norm_path(s["to"])] = _file_meta(s.get("meta") or {})
            changes.append({"op": k, "path": s["to"], "sha256": hashlib.sha256(dst.read_bytes()).hexdigest()})
        elif k == "remove_app" and s.get("apk_path"):
            src = work / norm_path(s["apk_path"])
            if src.exists():
                rel_new = "system/.308os-removed/" + norm_path(s["apk_path"])
                dst = work / rel_new
                _mkparents(work, rel_new, side)
                shutil.move(str(src), str(dst))
                old = side.pop(norm_path(s["apk_path"]), None)
                side[rel_new] = old if old else _file_meta({})
                changes.append({"op": k, "path": s["apk_path"], "moved_to": rel_new})
        elif k == "set_prop":
            f = work / s["file"]
            existed = f.exists()
            lines = f.read_text(encoding="utf-8", errors="replace").splitlines() if existed else []
            lines = [l for l in lines if not l.startswith(s["key"] + "=")] + [f"{s['key']}={s['value']}"]
            _mkparents(work, norm_path(s["file"]), side)
            f.write_bytes(("\n".join(lines) + "\n").encode("utf-8"))   # LF explícito: Android não remove '\r' de valores de prop
            if not existed:
                side[norm_path(s["file"])] = _file_meta({})
            changes.append({"op": k, "file": s["file"], "key": s["key"], "value": s["value"]})
        else:
            changes.append({"op": k, "status": "pendente-manual"})
    fsmanifest.save_meta(work, side)
    chk = _post_check(recipe, base, work)
    if chk["problems"]:
        shutil.rmtree(work, ignore_errors=True)
        raise RuntimeError("pós-verificação falhou (componente obrigatório afetado): " + "; ".join(chk["problems"]))
    manifest = {"recipe": recipe.name, "base": str(base), "workdir": str(work), "created": time.strftime("%Y-%m-%dT%H:%M:%S"),
                "changes": changes, "warnings": v["warnings"],
                "required_components": {"preserved": chk["preserved"], "unverified_no_inventory": chk["unverified"],
                                       "framework_prefixes": list(FRAMEWORK_PATH_PREFIXES)},
                "metadata": {"sidecar": fsmanifest.META_NAME, "format": "308os-internal (não é fs_config/file_contexts)"},
                "image_rebuild": "BLOQUEADO — ver docs/firmware/ROM_BUILD_PLAN.md"}
    (work / "308os_changes.json").write_bytes(json.dumps(manifest, indent=2, ensure_ascii=False).encode("utf-8"))
    return manifest


# ---------------------------------------------------------------- overlay declarativo -> receita
@dataclass
class Overlay:
    name: str
    base: str
    components: list[dict] = field(default_factory=list)
    inventory: dict = field(default_factory=dict)

    @classmethod
    def load(cls, path: str | Path) -> "Overlay":
        d = json.loads(Path(path).read_text(encoding="utf-8"))
        if d.get("schema") != OVERLAY_SCHEMA:
            raise ValueError(f"schema de overlay inesperado: {d.get('schema')!r} (esperado {OVERLAY_SCHEMA})")
        return cls(d["name"], d["base"], d.get("components", []), d.get("inventory", {}))


def compile_overlay(ov: Overlay) -> Recipe:
    """Overlay → Recipe. Toda a lógica de recusa fica em `validate` (um só caminho de validação/aplicação)."""
    ops: list[dict] = []
    for i, c in enumerate(ov.components):
        kind, meta = c.get("kind"), c.get("meta") or {}
        if kind in ("launcher", "app"):
            # launcher = app que declara role HOME; o launcher original NUNCA é removido/desativado pelo overlay
            op = {"op": "add_app", "name": c.get("name"), "package": c.get("package"),
                  "priv": bool(c.get("priv", kind == "launcher")), "src": c.get("src", ""), "meta": meta, "component": kind}
            if kind == "launcher":
                op["role"] = "home"
            ops.append(op)
        elif kind == "bootanimation":
            ops.append({"op": "set_bootanimation", "src": c.get("src", ""), "meta": meta, "component": kind})
        elif kind == "assets":
            src, to = Path(c.get("src", "")), c.get("to", "")
            if not src.is_dir():
                ops.append({"op": "add_file", "src": str(src), "to": to, "meta": meta, "component": kind})   # validate acusa src inexistente
                continue
            for f in sorted(p for p in src.rglob("*") if p.is_file()):
                ops.append({"op": "add_file", "src": str(f), "to": f"{to.rstrip('/')}/{f.relative_to(src).as_posix()}",
                            "meta": meta, "component": kind})
        elif kind == "remove_app":
            ops.append({"op": "remove_app", "package": c.get("package"), "apk_path": c.get("apk_path"),
                        "evidence": c.get("evidence"), "mode": c.get("mode", "disable"), "component": kind})
        else:
            raise ValueError(f"componente #{i}: kind desconhecido {kind!r} (launcher|app|bootanimation|assets|remove_app)")
    return Recipe(ov.name, ov.base, ops, ov.inventory)


def validate_overlay(ov: Overlay) -> dict:
    try:
        return validate(compile_overlay(ov))
    except ValueError as ex:
        return {"ok": False, "errors": [str(ex)], "warnings": []}


def apply_overlay(ov: Overlay, workdir: str | Path | None = None) -> dict:
    r = compile_overlay(ov)
    m = apply(r, workdir)
    m["overlay"] = {"schema": OVERLAY_SCHEMA, "name": ov.name, "components": len(ov.components)}
    return m


# ---------------------------------------------------------------- checklist de essenciais (0.4)
# Categorias que NENHUM perfil pode degradar (pacotes coletados em S212101; ver docs/firmware/ROM71_DEPENDENCY_MAP.md)
ESSENTIAL_CATEGORIES = {
    "bt_goc": ("com.bt.bc03", "com.nwd.bt.music", "com.nwd.android.phone"),
    "radio": ("com.nwd.radio", "com.nwd.radio.service"),
    "can_mcu": ("com.nwd.kernel", "com.nwd.can.setting", "com.nwd.can.help", "com.nwd.mycar", "com.nwd.setting.service"),
    "camera_re": ("com.nwd.backcar",),
    "audio": ("com.nwd.audioset",),
    "update": ("com.nwd.update",),
}
# Arquivos de recuperação existentes na ROM S212101 (confirmado por busca em firmware/extracted/S212101)
RECOVERY_PATHS = {"system/bin/install-recovery.sh", "system/recovery-from-boot.p", "system/etc/recovery-resource.dat"}
_RECOVERY_WORDS = ("recovery", "boot.img", "bootloader", "misc.img")
SHELL_PACKAGE = "br.os308.shell"
HOME_PROP = "persist.nwd.launcher.default"


def essential_checklist(recipe: dict, extra_essential=()) -> dict:
    """Checklist OFFLINE (não aplica nada): FALHA se a receita tirar/tocar algo essencial ou a recuperação.
    `recipe` = dict da receita JSON. `extra_essential` = essenciais adicionais (ex.: romprofiles.essential_set)."""
    errors, warnings = [], []
    ess = set(PROTECTED) | set(extra_essential)
    for cat, pkgs in ESSENTIAL_CATEGORIES.items():
        miss = [p for p in pkgs if p not in ess]
        if miss:
            errors.append(f"categoria {cat}: pacotes essenciais fora da guarda: {miss}")
    ops = recipe.get("operations", [])
    for i, op in enumerate(ops):
        k = op.get("op")
        if k in BLOCKED_OPS:
            errors.append(f"#{i} {k}: operação bloqueada")
        if k == "remove_app":
            pkg = op.get("package")
            if pkg in ess:
                errors.append(f"#{i} remove_app {pkg}: essencial/protegido")
            if op.get("mode", "disable") != "disable":
                errors.append(f"#{i} remove_app {pkg}: só mode=disable (reversível)")
            if not op.get("reversal"):
                errors.append(f"#{i} remove_app {pkg}: sem plano de reversão")
        for f in ("apk_path", "to", "file"):
            v = op.get(f)
            if v:
                n = norm_path(v)
                if n in RECOVERY_PATHS or any(w in n.lower() for w in _RECOVERY_WORDS) or touches_framework(v):
                    errors.append(f"#{i} {k}: toca recuperação/boot/framework: {v}")
    out_name = str((recipe.get("image") or {}).get("output", "")).lower()
    if any(w in out_name for w in _RECOVERY_WORDS):
        errors.append(f"image.output parece partição de recuperação/boot: {out_name}")
    shell = [o for o in ops if o.get("op") == "add_app" and o.get("package") == SHELL_PACKAGE]
    if shell:
        if not any(o.get("op") == "set_prop" and o.get("key") == HOME_PROP and o.get("value") == SHELL_PACKAGE for o in ops):
            errors.append(f"Shell integrado sem {HOME_PROP}={SHELL_PACKAGE} (HOME padrão)")
        if shell[0].get("priv") and not (recipe.get("system_integration") or {}).get("reversal"):
            errors.append("Shell em priv-app sem caminho de reversão em system_integration.reversal")
        if shell[0].get("priv"):
            warnings.append("Shell em priv-app: ADR-010 (emenda) escolheu /system/app; decisão do arquiteto pendente")
    else:
        warnings.append("receita sem add_app do Shell")
    return {"ok": not errors, "errors": errors, "warnings": warnings, "categorias": {c: list(p) for c, p in ESSENTIAL_CATEGORIES.items()}}


def run_lab(workdir: str | Path) -> dict:
    """Ciclo de laboratório com fixtures ARTIFICIAIS (inventariar→extrair→modificar→reconstruir→comparar). Não aceita imagens externas."""
    from .fwlib import lab
    return lab.run_lab(workdir)
