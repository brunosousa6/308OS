#!/usr/bin/env python3
"""Confere a linha do PREPARE_UPDATE POR CAMPOS (espelha TripBackup.REQUIRED/parse; stdlib).

Uso: python tools/prepare_check.py [ARQUIVO|-] [--json]     (sem argumento ou '-': stdin)
Aceita o involucro `data="..."` do `am broadcast`, ordem livre, campos extras; a 1a ocorrencia de um campo vence.
Saidas: 0 = todos os REQUIRED confirmados; 1 = nao confirmado (ausente, timeout, pending ou valor diferente);
        3 = linha ilegivel (vazia, arquivo ausente, sem nenhum campo k=v).
Nunca trata ausencia/timeout como liberado.
"""
import json, re, sys

# copia de TripBackup.REQUIRED (android/.../vehicle/TripBackup.java); tests/test_prepare_check.py confere contra o fonte
REQUIRED = [("aa", "prepared"), ("usb", "released"), ("audio", "released"), ("obd", "released"), ("trip_backup", "ok"),
            ("trip_integrity", "ok"), ("trip_queue", "drained"), ("trip_coherent", "true")]
EXTRA = ("trip_dir", "trip_file", "trip_sha256")


def parse(raw):
    s = raw or ""
    d = s.find('data="')
    if d >= 0:
        s = s[d + 6:]
        q = s.rfind('"')
        if q >= 0:
            s = s[:q]
    out = {}
    for part in re.split(r"[;\r\n]", s):
        eq = part.find("=")
        if eq <= 0:
            continue
        k, v = part[:eq].strip(), part[eq + 1:].strip()
        if k and k not in out:
            out[k] = v
    return out


def missing(fields):
    return [f"{k}={fields.get(k, 'ausente')}" for k, v in REQUIRED if fields.get(k) != v]


def main(argv=None):
    args = list(sys.argv[1:] if argv is None else argv)
    as_json = "--json" in args
    args = [a for a in args if a != "--json"]
    try:
        if not args or args[0] == "-":
            raw = sys.stdin.read()
        else:
            with open(args[0], "r", encoding="utf-8", errors="replace") as fh:
                raw = fh.read()
    except OSError as ex:
        print(json.dumps({"confirmed": False, "error": str(ex)}) if as_json else f"ILEGIVEL: {ex}")
        return 3
    fields = parse(raw)
    if not fields:
        print(json.dumps({"confirmed": False, "error": "linha ilegivel"}) if as_json else "ILEGIVEL: nenhum campo k=v")
        return 3
    miss = missing(fields)
    ok = not miss
    if as_json:
        print(json.dumps({"confirmed": ok, "missing": miss, **{k: fields.get(k) for k in EXTRA}}, ensure_ascii=False))
    else:
        print("CONFIRMADO" if ok else "NAO CONFIRMADO: " + ", ".join(miss))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
