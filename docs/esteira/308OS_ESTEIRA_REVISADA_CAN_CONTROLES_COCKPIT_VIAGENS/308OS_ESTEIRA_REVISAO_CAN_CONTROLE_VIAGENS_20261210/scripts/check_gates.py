#!/usr/bin/env python3
"""Validate release status STRUCTURE; does not actually test ECU, recovery or signed OTA.

Example:
  python scripts/check_gates.py modelos/gates_06_TEMPLATE.json --mode offline
  python scripts/check_gates.py ENTREGA_ROM_06/gates.json --mode flash
"""
import argparse
import json
import pathlib
import sys

OFFLINE = ["G00", "G01", "G02", "G03", "G04", "G08", "V01", "V02", "V03", "G09", "G10", "G11"]
SUCCESS_OFFLINE = {"PASSOU_OFFLINE", "PASSOU_AVD", "PASSOU_CAMPO"}
ALLOWED = SUCCESS_OFFLINE | {"PENDENTE", "BLOQUEADO", "NAO_DISPONIVEL", "AUTORIZADO_CAMPO", "REPROVADO"}


def assess(d, mode):
    errs = []
    if d.get("schema") != "308os-can-cockpit-v2-rom06-gates-1":
        errs.append("Schema de gates incorreto")
    gates = d.get("gates")
    if not isinstance(gates, list):
        return ["gates deve ser lista"]
    by = {}
    for v in gates:
        if not isinstance(v, dict):
            errs.append("item de gate nao e objeto")
            continue
        gid = v.get("id")
        if gid in by:
            errs.append(f"gate duplicado: {gid}")
        by[gid] = v
        if v.get("status") not in ALLOWED:
            errs.append(f"gate {gid}: status invalido {v.get('status')}")
    needed = OFFLINE + ["G05", "G06", "G07", "G12", "G13"]
    for gid in needed:
        if gid not in by:
            errs.append("gate ausente: " + gid)
    if mode in {"offline", "flash"}:
        for gid in OFFLINE:
            item = by.get(gid, {})
            if item.get("status") not in SUCCESS_OFFLINE:
                errs.append(f"gate offline nao aprovado: {gid}={item.get('status')}")
            if len(str(item.get("evidence", "")).strip()) < 12:
                errs.append(f"gate offline sem evidencia: {gid}")
    if mode == "query":
        for gid in ["G01", "G02", "G03", "G04"]:
            if by.get(gid, {}).get("status") not in SUCCESS_OFFLINE:
                errs.append(f"query gate preliminar nao aprovado: {gid}")
        if by.get("G05", {}).get("status") != "PASSOU_CAMPO":
            errs.append("G05 nao comprovado no carro")
    if mode == "flash":
        if by.get("G12", {}).get("status") != "PASSOU_CAMPO":
            errs.append("G12 restauro de Android sem boot nao comprovado; FLASH BLOQUEADO")
        if by.get("G13", {}).get("status") != "AUTORIZADO_CAMPO":
            errs.append("G13 sem autorizacao presencial expressa; FLASH BLOQUEADO")
        if len(str(by.get("G12", {}).get("evidence", "")).strip()) < 12:
            errs.append("G12 sem evidencia")
    return errs


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("file", type=pathlib.Path)
    ap.add_argument("--mode", choices=["structure", "offline", "query", "flash"], default="structure")
    args = ap.parse_args(argv)
    try:
        d = json.loads(args.file.read_text(encoding="utf-8"))
    except Exception as exc:
        print("NAO_APROVADO: falha de leitura do JSON:", exc)
        return 2
    errs = assess(d, args.mode)
    if errs:
        print("NAO_APROVADO (verificador estrutural; NAO testa hardware):\n- " + "\n- ".join(errs))
        return 1
    print("GATES ESTRUTURAIS OK (nao equivale a prova de hardware)", args.mode)
    return 0


if __name__ == "__main__":
    sys.exit(main())
