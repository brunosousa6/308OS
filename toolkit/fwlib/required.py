"""Componentes ORIGINAIS OBRIGATÓRIOS da central (lista de NOMES apenas; sem caminhos, versões nem APKs).

Proveniência (fato observado, não simulado):
  diagnostics/session_20261127_121524_full/packages.json — simulated=false, mode=Live, generated=2026-11-27T13:07:48,
  chave data.collected (28 pacotes coletados da central) + o pacote de framework "android".
  Esse diretório é ignorado pelo Git; os testes NUNCA o leem. Para conferir a lista contra a coleta local:
  `python -m toolkit.fwlib.required <packages.json>` (somente leitura; imprime divergências).

Classificação: a lista é "confirmado" quanto à presença na central na data acima; o critério "obrigatório" é decisão de projeto
(preservar funções automotivas — docs/SECURITY.md) e fica sujeito à revisão do arquiteto.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

PROVENANCE = {
    "session": "session_20261127_121524_full", "simulated": False, "mode": "Live",
    "generated": "2026-11-27T13:07:48", "key": "data.collected", "count": 28,
}

# 28 pacotes coletados (24 com.nwd.* + com.android.launcher, com.android.car.setting, com.android.settings, com.bt.bc03)
NWD_COLLECTED_28 = (
    "com.nwd.kernel", "com.android.launcher", "com.nwd.media.scanner", "com.nwd.dvr.front", "com.nwd.setting.service",
    "com.nwd.backcar", "com.nwd.can.help", "com.nwd.android.music.ui", "com.nwd.can.setting", "com.android.car.setting",
    "com.nwd.android.video.ui", "com.nwd.auxin", "com.nwd.mycar", "com.nwd.radio", "com.nwd.bt.music", "com.nwd.android.phone",
    "com.nwd.audioset", "com.nwd.carstore.service", "com.nwd.filemanager", "com.nwd.voice.analyze", "com.android.settings",
    "com.nwd.radio.service", "com.nwd.auxin.rear", "com.bt.bc03", "com.nwd.guidebookskin", "com.nwd.whole.machine",
    "com.nwd.factory.setting", "com.nwd.carad.service",
)
# Framework: pacote "android" (framework-res) + qualquer coisa sob system/framework/
FRAMEWORK_PACKAGES = ("android",)
FRAMEWORK_PATH_PREFIXES = ("system/framework/",)

REQUIRED_PACKAGES = frozenset(NWD_COLLECTED_28) | frozenset(FRAMEWORK_PACKAGES)

assert len(NWD_COLLECTED_28) == 28 and len(set(NWD_COLLECTED_28)) == 28


def is_required_package(pkg: str | None) -> bool:
    return bool(pkg) and pkg in REQUIRED_PACKAGES


def norm_path(p: str) -> str:
    """Normaliza caminho de destino: separadores /, sem '/' inicial, sem '.' / '..' (None-safe)."""
    parts: list[str] = []
    for seg in str(p).replace("\\", "/").split("/"):
        if seg in ("", "."):
            continue
        if seg == "..":
            if parts:
                parts.pop()
            continue
        parts.append(seg)
    return "/".join(parts)


def touches_framework(p: str) -> bool:
    n = norm_path(p)
    return any(n == pre.rstrip("/") or n.startswith(pre) for pre in FRAMEWORK_PATH_PREFIXES)


def compare_with_packages_json(path: str | Path) -> dict:
    """Confere a lista embutida contra um packages.json local (somente leitura; só nomes)."""
    d = json.loads(Path(path).read_text(encoding="utf-8"))
    names = [x["package"] for x in d["data"]["collected"]]
    return {"simulated": d.get("simulated"), "mode": d.get("mode"), "generated": d.get("generated"),
            "missing_in_module": sorted(set(names) - set(NWD_COLLECTED_28)),
            "missing_in_collection": sorted(set(NWD_COLLECTED_28) - set(names)), "ok": set(names) == set(NWD_COLLECTED_28)}


if __name__ == "__main__":  # pragma: no cover
    if len(sys.argv) != 2:
        print("uso: python -m toolkit.fwlib.required <packages.json>")
        raise SystemExit(2)
    print(json.dumps(compare_with_packages_json(sys.argv[1]), indent=2, ensure_ascii=False))
