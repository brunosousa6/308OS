#!/usr/bin/env python3
"""Confere preenchimento e estados dos gates; não autoriza flash nem atualiza dados.

Uso: python check_gates.py --file ENTREGA_ROM_05/gates.json --level offline
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

VALID = {"PENDENTE", "PASSOU_OFFLINE", "PASSOU_AVD", "PASSOU_CAMPO", "BLOQUEADO_CAMPO", "FALHOU"}
OFFLINE_STATES = {
    "G00": {"PASSOU_OFFLINE"},
    "G09": {"PASSOU_AVD", "PASSOU_OFFLINE"},
    "G10": {"PASSOU_AVD", "PASSOU_OFFLINE"},
    "G11": {"PASSOU_OFFLINE"},
    "G12": {"PASSOU_OFFLINE"},
    "G13": {"PASSOU_OFFLINE"},
    "G14": {"PASSOU_OFFLINE"},  # Uma imagem real nao eh provada por AVD
    "G15": {"PASSOU_OFFLINE"},
    "G16": {"PASSOU_OFFLINE"},
}


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--file", type=Path, required=True)
    ap.add_argument("--level", choices=["all", "offline", "flash"], default="all")
    args = ap.parse_args()
    if args.level == "flash":
        print("FLASH NÃO AUTORIZADO: a conferência offline não valida recovery independente nem autorização do usuário.")
        return 4
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    gates = doc.get("gates", [])
    indexed = {x.get("id"): x for x in gates if isinstance(x, dict)}
    issues = []
    required_ids = {f"G{i:02d}" for i in range(18)}
    if len(indexed) != len(gates):
        issues.append("IDs repetidos ou ausentes")
    for gid in sorted(required_ids):
        g = indexed.get(gid)
        if g is None:
            issues.append(f"{gid} ausente")
            continue
        if g.get("estado") not in VALID:
            issues.append(f"{gid} status desconhecido: {g.get('estado')}")
        if g.get("estado", "").startswith("PASSOU") and not (g.get("evidencia") or "").strip():
            issues.append(f"{gid}: aprovação sem evidência")
        if args.level == "offline" and gid in OFFLINE_STATES and g.get("estado") not in OFFLINE_STATES[gid]:
            issues.append(f"{gid}: necessário para candidata offline, estado={g.get('estado')}")
    for x in issues:
        print("ERRO:", x)
    print(f"Gates lidos: {len(indexed)}; problemas: {len(issues)}; nível: {args.level}")
    if args.level == "offline" and not issues:
        print("GATES OFFLINE declarados aprovados com evidências; isso NÃO autoriza instalação no veículo.")
    return 2 if issues else 0


if __name__ == "__main__":
    raise SystemExit(main())
