#!/usr/bin/env python3
"""Verifica um relatório de gates da ROM 0.5 SEM tocar a central, arquivos originais ou hashes.

Uso: python scripts/check_gates.py --file <path> --level offline
     python scripts/check_gates.py --file <path> --level flash
Resultado 0 apenas se todos os requisitos da categoria têm evidência e status compatível.
"""
import argparse
import json
from pathlib import Path

OFFLINE = {
    "G00": {"PASSOU_OFFLINE"}, "G01": {"PASSOU_OFFLINE"}, "G02": {"PASSOU_OFFLINE"},
    "G03": {"PASSOU_OFFLINE"}, "G04": {"PASSOU_OFFLINE"}, "G05": {"PASSOU_OFFLINE"},
    "G06": {"PASSOU_OFFLINE"}, "G07": {"PASSOU_OFFLINE"}, "G08": {"PASSOU_OFFLINE"},
    "G09": {"PASSOU_AVD"}, "G10": {"PASSOU_OFFLINE"}, "G11": {"PASSOU_OFFLINE"},
    "G12": {"PASSOU_OFFLINE"}, "G13": {"PASSOU_OFFLINE"}, "G15": {"PASSOU_OFFLINE"},
}
VALID = {"PENDENTE", "PASSOU_OFFLINE", "PASSOU_AVD", "PASSOU_CAMPO", "BLOQUEADO_CAMPO", "FALHOU"}


def check(data, level):
    errors = []
    items = data.get("gates")
    if not isinstance(items, list):
        return ["gates deve ser uma lista"]
    idx = {}
    for item in items:
        if not isinstance(item, dict) or not isinstance(item.get("id"), str):
            errors.append("gate sem id valido")
            continue
        gid = item["id"]
        if gid in idx:
            errors.append(f"gate duplicado: {gid}")
        idx[gid] = item
        if item.get("status") not in VALID:
            errors.append(f"{gid}: status invalido")
    required = dict(OFFLINE)
    if level == "flash":
        required["G14"] = {"PASSOU_CAMPO"}
    for gid, allowed in required.items():
        g = idx.get(gid)
        if g is None:
            errors.append(f"{gid}: ausente")
        elif g.get("status") not in allowed:
            errors.append(f"{gid}: {g.get('status')} (exigido {','.join(sorted(allowed))})")
        elif not isinstance(g.get("evidence"), str) or len(g["evidence"].strip()) < 10:
            errors.append(f"{gid}: falta evidencia verificavel")
    return errors


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--file", type=Path, required=True)
    ap.add_argument("--level", choices=("offline", "flash"), default="offline")
    a = ap.parse_args()
    try:
        data = json.loads(a.file.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        print(f"REPROVADO: {e}")
        return 2
    errs = check(data, a.level)
    if errs:
        print("REPROVADO; " + str(len(errs)) + " pendencias:")
        for e in errs:
            print("  - " + e)
        print("Este verificador nao autoriza flash. Evidencia textual nao equivale a teste fisico.")
        return 1
    print("CHECKLIST OK para nivel " + a.level + ". NAO e autorizacao para flash.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
