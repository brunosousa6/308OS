#!/usr/bin/env python3
"""Checklist automática dos perfis da ROM 7.1-0.4 (OFFLINE, não aplica nada).

Uso: python rom/check_essentials.py [receita.json ...]   (padrão: os 3 perfis 0.4)
Sai com código 1 se algum perfil tirar/tocar algo essencial (BT/GOC, rádio, CAN/MCU, ré, áudio, update),
tocar recuperação/boot/framework ou integrar o Shell sem HOME padrão/reversão.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
from toolkit import rombuilder  # noqa: E402


def main(argv: list[str]) -> int:
    files = argv or [str(ROOT / "rom" / f"308os-7.1-0.4-{p}.json") for p in ("minimo", "conservador", "experimental")]
    try:
        from toolkit import romprofiles
        extra = romprofiles.essential_set([])
    except Exception:  # sem romprofiles: só a guarda do rombuilder
        extra = {}
    rc = 0
    for f in files:
        r = rombuilder.essential_checklist(json.loads(Path(f).read_text(encoding="utf-8")), extra)
        print(f"{Path(f).name}: {'OK' if r['ok'] else 'FALHA'}")
        for e in r["errors"]:
            print("  ERRO", e)
        for w in r["warnings"]:
            print("  aviso", w)
        rc |= 0 if r["ok"] else 1
    return rc


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
