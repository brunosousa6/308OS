"""R09-01: inventário offline da base NWD para a ROM 0.9 (somente leitura; stdlib + toolkit.apkinspect).

Lê uma árvore `system/` extraída (ex.: firmware/extracted/S212101/system), calcula SHA-256 de cada APK de
system/app e system/priv-app (com o pacote lido do AndroidManifest binário), dos binários nativos de Bluetooth/NWD
em system/bin e dos serviços de init que os iniciam, e cruza com a classificação de
docs/firmware/NWD_DEPENDENCY_GRAPH.md. Nada é escrito na árvore nem enviado a rede.

Uso: python tools/rom09_inventory.py <system_dir> [--graph docs/firmware/NWD_DEPENDENCY_GRAPH.md] [--out-md F] [--out-json F]
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RAIZ))
from toolkit import apkinspect  # noqa: E402

NATIVE_RE = re.compile(r"(^goc|nwd|^bt|blue|xr829|hci|carkit|^mcu|^can)", re.I)
SERVICE_RE = re.compile(r"^\s*service\s+(\S+)\s+(\S+)(.*)$")
GRAPH_ROW = re.compile(r"^\|\s*`([^`]+)`\s*\|\s*([^|]+?)\s*\|\s*([^|]+?)\s*\|\s*([^|]+?)\s*\|")


def sha256(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def graph_classes(path: Path) -> dict[str, dict]:
    out = {}
    if not path.exists():
        return out
    for line in path.read_text(encoding="utf-8").splitlines():
        m = GRAPH_ROW.match(line)
        if m and "." in m.group(1):
            out[m.group(1)] = {"classe": m.group(2), "grau": m.group(3), "risco": m.group(4)}
    return out


def apks(system: Path) -> list[dict]:
    rows = []
    for sub in ("app", "priv-app"):
        base = system / sub
        if not base.is_dir():
            continue
        for apk in sorted(base.rglob("*.apk")):
            try:
                r = apkinspect.inspect_apk(apk, with_strings=False)
                pkg = r.get("package") or (r.get("manifest") or {}).get("package")
            except Exception as e:  # APK sem manifesto legível: registrar, não inventar pacote
                pkg, r = None, {"erro": str(e)}
            rows.append({"path": apk.relative_to(system.parent).as_posix(), "package": pkg,
                         "bytes": apk.stat().st_size, "sha256": sha256(apk)})
    return rows


def natives(system: Path) -> list[dict]:
    rows = []
    for d in ("bin", "xbin", "vendor/bin"):
        base = system / d
        if not base.is_dir():
            continue
        for f in sorted(base.iterdir()):
            if f.is_file() and NATIVE_RE.search(f.name):
                rows.append({"path": f.relative_to(system.parent).as_posix(), "bytes": f.stat().st_size, "sha256": sha256(f)})
    return rows


def init_services(roots: list[Path], names: set[str]) -> list[dict]:
    rows = []
    for root in roots:
        if not root.is_dir():
            continue
        for rc in sorted(root.rglob("*.rc")):
            try:
                text = rc.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            for i, line in enumerate(text.splitlines(), 1):
                m = SERVICE_RE.match(line)
                if m and (Path(m.group(2)).name in names or NATIVE_RE.search(m.group(1))):
                    rows.append({"rc": rc.relative_to(root.parent).as_posix(), "line": i, "service": m.group(1), "exec": m.group(2),
                                 "args": m.group(3).strip()})
    return rows


def to_markdown(system: Path, apk_rows, native_rows, svc_rows, classes) -> str:
    out = ["# NWD — dependências de runtime da base (R09-01)", "",
           "Gerado por `python tools/rom09_inventory.py %s` (offline, somente leitura). Base: firmware NWD S212101 "
           "extraído. A ROM 0.8 só usa `add_app`/`add_file`/`set_prop` (`rom/308os-7.1-0.8-integrado.json`), então os "
           "arquivos abaixo são os mesmos na 0.8 instalada (CONFIRMADO_EM_FONTE pela receita; não relido na central)." % system.as_posix(),
           "", "Classe/grau/risco vêm de `docs/firmware/NWD_DEPENDENCY_GRAPH.md` (grafo estático). Pacote sem linha no "
           "grafo = `não classificado` (preservar).", "",
           "## APKs de sistema", "", "| Pacote | Classe | Risco | Caminho | SHA-256 |", "|---|---|---|---|---|"]
    def order(r):
        c = classes.get(r["package"] or "", {}).get("classe", "zz")
        return (0 if "essencial" in c else 1 if "protegida" in c else 2, r["package"] or "~")
    for r in sorted(apk_rows, key=order):
        c = classes.get(r["package"] or "", {})
        out.append("| `%s` | %s | %s | `%s` | `%s` |" % (r["package"] or "?", c.get("classe", "não classificado"),
                                                       c.get("risco", "-"), r["path"], r["sha256"]))
    out += ["", "## Binários nativos BT/NWD", "", "| Caminho | Bytes | SHA-256 |", "|---|---|---|"]
    out += ["| `%s` | %d | `%s` |" % (r["path"], r["bytes"], r["sha256"]) for r in native_rows]
    out += ["", "## Serviços de init relacionados", "", "| rc:linha | Serviço | Executável | Args |", "|---|---|---|---|"]
    out += ["| `%s:%d` | `%s` | `%s` | `%s` |" % (r["rc"], r["line"], r["service"], r["exec"], r["args"]) for r in svc_rows]
    out += ["", "## Regras para a ROM 0.9", "",
            "- Nenhum pacote `essencial` ou `função protegida` sai da imagem; `com.nwd.audioset` e `com.nwd.setting.service` "
            "ficam instalados (04_308_AUDIO.md).",
            "- `gocsdk_xr829` só pode mudar por operação allowlisted com hash de entrada igual ao desta tabela.", ""]
    return "\n".join(out)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("system")
    ap.add_argument("--graph", default=str(RAIZ / "docs/firmware/NWD_DEPENDENCY_GRAPH.md"))
    ap.add_argument("--out-md")
    ap.add_argument("--out-json")
    a = ap.parse_args(argv)
    system = Path(a.system)
    if not (system / "build.prop").exists() and not (system / "app").is_dir():
        print("não parece uma árvore system/: %s" % system, file=sys.stderr)
        return 2
    apk_rows, native_rows = apks(system), natives(system)
    names = {Path(r["path"]).name for r in native_rows}
    svc_rows = init_services([system.parent / "root", system.parent / "boot", system / "etc/init"], names)
    classes = graph_classes(Path(a.graph))
    md = to_markdown(system, apk_rows, native_rows, svc_rows, classes)
    if a.out_md:
        Path(a.out_md).write_text(md, encoding="utf-8")
    if a.out_json:
        Path(a.out_json).write_text(json.dumps({"apks": apk_rows, "natives": native_rows, "services": svc_rows},
                                               indent=1, ensure_ascii=False), encoding="utf-8")
    if not a.out_md:
        print(md)
    print("apks=%d natives=%d services=%d classificados=%d" % (
        len(apk_rows), len(native_rows), len(svc_rows), sum(1 for r in apk_rows if r["package"] in classes)), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
