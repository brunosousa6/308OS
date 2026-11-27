"""ROM Builder — ARQUITETURA (experimental).

Fluxo previsto:
  base (firmware extraído/backup) → receita (JSON) → plano validado → aplicação em cópia de trabalho
  → manifesto de alterações → reconstrução de imagens → validação.

Nesta fase:
  * receita, validação e plano: IMPLEMENTADOS
  * aplicação em cópia de diretório extraído (sem tocar a base): IMPLEMENTADA (operações de arquivo)
  * reconstrução de imagens (system.img ext4, IMAGEWTY): BLOQUEADA até o formato real ser validado
    com o backup da central (ver docs/firmware/ROM_BUILD_PLAN.md)
"""
from __future__ import annotations

import hashlib
import json
import shutil
import time
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODIFIED = ROOT / "firmware" / "modified"

# Pacotes que NUNCA podem ser removidos (funções automotivas a preservar — docs/SECURITY.md)
PROTECTED = {
    "com.nwd.kernel", "com.nwd.mycar", "com.nwd.can.setting", "com.nwd.can.help", "com.nwd.audioset",
    "com.nwd.radio", "com.nwd.radio.service", "com.nwd.bt.music", "com.nwd.android.phone", "com.bt.bc03",
    "com.nwd.backcar", "com.nwd.setting.service", "com.nwd.factory.setting", "com.nwd.whole.machine",
    "com.android.car.setting", "com.android.settings", "com.android.systemui", "android",
}
# Remoção permitida só com evidência registrada ("comprovadamente dispensáveis")
OPERATIONS = {"add_app", "remove_app", "set_bootanimation", "set_prop", "add_service", "add_file", "add_branding"}
BLOCKED_OPS = {"rebuild_system_image", "rebuild_imagewty", "sign_ota", "modify_boot", "modify_bootloader", "update_mcu"}


@dataclass
class Recipe:
    name: str
    base: str                       # diretório extraído
    operations: list[dict] = field(default_factory=list)

    @classmethod
    def load(cls, path: str | Path) -> "Recipe":
        d = json.loads(Path(path).read_text(encoding="utf-8"))
        return cls(d["name"], d["base"], d.get("operations", []))


def validate(recipe: Recipe) -> dict:
    errors, warnings = [], []
    base = Path(recipe.base)
    if not base.is_dir():
        errors.append(f"base inexistente: {base}")
    for i, op in enumerate(recipe.operations):
        kind = op.get("op")
        if kind in BLOCKED_OPS:
            errors.append(f"#{i} {kind}: BLOQUEADO nesta fase (formato/recuperação não validados)")
            continue
        if kind not in OPERATIONS:
            errors.append(f"#{i} operação desconhecida: {kind}")
            continue
        if kind == "remove_app":
            if op.get("package") in PROTECTED:
                errors.append(f"#{i} {op.get('package')} é protegido (função automotiva)")
            if not op.get("evidence"):
                errors.append(f"#{i} remove_app exige 'evidence' (por que é comprovadamente dispensável)")
            if op.get("mode", "disable") == "delete":
                warnings.append(f"#{i} delete físico: preferir 'disable' (mover para /system/.308os-removed)")
        if kind in ("add_app", "set_bootanimation", "add_file", "add_branding"):
            src = Path(op.get("src", ""))
            if not src.exists():
                errors.append(f"#{i} src inexistente: {src}")
        if kind == "set_prop":
            k = op.get("key", "")
            if k.startswith(("ro.product.", "ro.build.fingerprint", "ro.hardware", "ro.board.")):
                errors.append(f"#{i} {k}: identidade do dispositivo não pode ser alterada (quebra compatibilidade NWD/OTA)")
        if kind == "add_service":
            warnings.append(f"#{i} add_service: serviço init exige revisão SELinux/permissões")
    return {"ok": not errors, "errors": errors, "warnings": warnings}


def plan(recipe: Recipe) -> list[dict]:
    steps = []
    for op in recipe.operations:
        k = op["op"]
        if k == "add_app":
            steps.append({"op": k, "copy": op["src"], "to": f"system/{'priv-app' if op.get('priv') else 'app'}/{op['name']}/{op['name']}.apk"})
        elif k == "remove_app":
            steps.append({"op": k, "package": op["package"], "apk_path": op.get("apk_path"), "mode": op.get("mode", "disable")})
        elif k == "set_bootanimation":
            steps.append({"op": k, "copy": op["src"], "to": "system/media/bootanimation.zip"})
        elif k == "set_prop":
            steps.append({"op": k, "file": op.get("file", "system/build.prop"), "key": op["key"], "value": op["value"]})
        elif k in ("add_file", "add_branding"):
            steps.append({"op": k, "copy": op["src"], "to": op["to"]})
        elif k == "add_service":
            steps.append({"op": k, "rc": op.get("rc"), "note": "requer revisão manual"})
    return steps


def apply(recipe: Recipe, workdir: str | Path | None = None) -> dict:
    v = validate(recipe)
    if not v["ok"]:
        raise ValueError("receita inválida: " + "; ".join(v["errors"]))
    base = Path(recipe.base)
    work = Path(workdir) if workdir else MODIFIED / f"{recipe.name}_{time.strftime('%Y%m%d_%H%M%S')}"
    if work.exists():
        raise FileExistsError(work)
    shutil.copytree(base, work)
    changes = []
    for s in plan(recipe):
        k = s["op"]
        if "copy" in s:
            dst = work / s["to"]
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(s["copy"], dst)
            changes.append({"op": k, "path": s["to"], "sha256": hashlib.sha256(dst.read_bytes()).hexdigest()})
        elif k == "remove_app" and s.get("apk_path"):
            src = work / s["apk_path"].lstrip("/")
            if src.exists():
                dst = work / "system" / ".308os-removed" / s["apk_path"].lstrip("/")
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.move(str(src), str(dst))
                changes.append({"op": k, "path": s["apk_path"], "moved_to": str(dst.relative_to(work))})
        elif k == "set_prop":
            f = work / s["file"]
            lines = f.read_text(encoding="utf-8", errors="replace").splitlines() if f.exists() else []
            lines = [l for l in lines if not l.startswith(s["key"] + "=")] + [f"{s['key']}={s['value']}"]
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text("\n".join(lines) + "\n", encoding="utf-8")
            changes.append({"op": k, "file": s["file"], "key": s["key"], "value": s["value"]})
        else:
            changes.append({"op": k, "status": "pendente-manual"})
    manifest = {"recipe": recipe.name, "base": str(base), "workdir": str(work), "created": time.strftime("%Y-%m-%dT%H:%M:%S"),
                "changes": changes, "warnings": v["warnings"],
                "image_rebuild": "BLOQUEADO — ver docs/firmware/ROM_BUILD_PLAN.md"}
    (work / "308os_changes.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")
    return manifest
