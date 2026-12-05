"""Firmware Explorer — abrir pacotes, identificar formatos, extrair, navegar, identificar Android,
inspecionar APKs, comparar bibliotecas e firmwares.

Aceita: diretório já extraído, .zip (update.zip/OTA), IMAGEWTY (.img Allwinner, não criptografada),
boot.img, sparse, ext4 (metadados).
"""
from __future__ import annotations

import hashlib
import zipfile
from pathlib import Path

from .fwlib import awimage, bootimg, detect, ext4, pathguard, sparse
from .fwlib import props as propslib

ROOT = Path(__file__).resolve().parent.parent
EXTRACTED = ROOT / "firmware" / "extracted"


def _sha(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for c in iter(lambda: f.read(1 << 20), b""):
            h.update(c)
    return h.hexdigest()


def identify(path: str | Path) -> dict:
    p = Path(path)
    info = detect.detect_file(p)
    fmt = info["format"]
    if fmt != "directory":
        info["sha256"] = _sha(p)
    try:
        if fmt == "allwinner-imagewty":
            info["imagewty"] = awimage.parse(p)
        elif fmt == "android-bootimg":
            info["bootimg"] = bootimg.parse_header(p.read_bytes()[:4096])
        elif fmt == "android-sparse":
            with p.open("rb") as f:
                info["sparse"] = sparse.read_header(f)
        elif fmt == "ext4":
            info["ext4"] = ext4.read_superblock(p)
        elif fmt in ("android-update-zip", "android-ota-ab-zip", "zip"):
            with zipfile.ZipFile(p) as z:
                info["zip_entries"] = z.namelist()[:500]
                for n in z.namelist():
                    if n.endswith("build.prop") or n.endswith("updater-script"):
                        info.setdefault("found", []).append(n)
                if "META-INF/com/google/android/updater-script" in z.namelist():
                    info["updater_script_head"] = z.read("META-INF/com/google/android/updater-script")[:4000].decode("utf-8", "replace")
    except Exception as ex:  # noqa: BLE001
        info["error"] = str(ex)
    return info


def extract(path: str | Path, outdir: str | Path | None = None) -> dict:
    p = Path(path)
    info = identify(p)
    out = Path(outdir) if outdir else EXTRACTED / p.stem
    pathguard.check_output(out, need_bytes=p.stat().st_size, input_path=p)   # guarda B3: antes de criar qualquer diretório
    out.mkdir(parents=True, exist_ok=True)
    fmt = info["format"]
    if fmt == "allwinner-imagewty":
        files = awimage.extract(p, out)
        return {"format": fmt, "out": str(out), "files": files}
    if fmt == "android-bootimg":
        return {"format": fmt, "out": str(out), "header": bootimg.unpack(p, out)}
    if fmt == "android-sparse":
        dst = out / (p.stem + ".raw.img")
        return {"format": fmt, "out": str(dst), "header": sparse.sparse_to_raw(p, dst)}
    if fmt in ("zip", "apk", "android-update-zip", "android-ota-ab-zip"):
        with zipfile.ZipFile(p) as z:
            for m in z.infolist():
                target = (out / m.filename).resolve()
                if not str(target).startswith(str(out.resolve())):
                    raise ValueError(f"entrada insegura no zip: {m.filename}")
            z.extractall(out)
        return {"format": fmt, "out": str(out), "entries": len(z.namelist())}
    raise ValueError(f"extração não suportada para {fmt} (use 7-Zip para ext4)")


def tree(root: str | Path, limit: int = 5000) -> list[dict]:
    r = Path(root)
    out = []
    for p in sorted(r.rglob("*")):
        if len(out) >= limit:
            break
        if p.is_file():
            out.append({"path": str(p.relative_to(r)).replace("\\", "/"), "size": p.stat().st_size})
    return out


def android_version(root: str | Path) -> dict:
    """Procura build.prop (system/build.prop, system/system/build.prop, vendor/build.prop) num diretório extraído."""
    r = Path(root)
    found = {}
    for bp in r.rglob("build.prop"):
        props = propslib.parse(bp.read_text(encoding="utf-8", errors="replace"))
        found[str(bp.relative_to(r)).replace("\\", "/")] = propslib.android_identity(props)
    return found


def list_apks(root: str | Path) -> list[str]:
    return sorted(str(p.relative_to(root)).replace("\\", "/") for p in Path(root).rglob("*.apk"))


def compare_dirs(a: str | Path, b: str | Path, pattern: str = "*") -> dict:
    """Compara dois firmwares extraídos (ou dois diretórios de libs) por caminho e SHA-256."""
    a, b = Path(a), Path(b)
    fa = {str(p.relative_to(a)).replace("\\", "/"): p for p in a.rglob(pattern) if p.is_file()}
    fb = {str(p.relative_to(b)).replace("\\", "/"): p for p in b.rglob(pattern) if p.is_file()}
    only_a = sorted(set(fa) - set(fb))
    only_b = sorted(set(fb) - set(fa))
    changed, same = [], 0
    for k in sorted(set(fa) & set(fb)):
        if fa[k].stat().st_size != fb[k].stat().st_size or _sha(fa[k]) != _sha(fb[k]):
            changed.append({"path": k, "size_a": fa[k].stat().st_size, "size_b": fb[k].stat().st_size})
        else:
            same += 1
    return {"a": str(a), "b": str(b), "only_in_a": only_a, "only_in_b": only_b, "changed": changed, "identical": same}


def compare_libs(a: str | Path, b: str | Path) -> dict:
    return compare_dirs(a, b, "*.so")


def compare_images(a: str | Path, b: str | Path, block: int = 1 << 20) -> dict:
    """Diferença binária entre duas imagens (por bloco de 1 MiB)."""
    pa, pb = Path(a), Path(b)
    diffs = []
    with pa.open("rb") as fa, pb.open("rb") as fb:
        i = 0
        while True:
            x, y = fa.read(block), fb.read(block)
            if not x and not y:
                break
            if x != y:
                diffs.append(i)
            i += 1
    return {"size_a": pa.stat().st_size, "size_b": pb.stat().st_size, "block_size": block,
            "different_blocks": len(diffs), "first_blocks": diffs[:50], "identical": not diffs and pa.stat().st_size == pb.stat().st_size}
