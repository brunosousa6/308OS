#!/usr/bin/env python3
"""Resume as linhas `308os.canlat` (CAN-01, docs/research/CAN01_MATRIZ_LATENCIA.md) de um logcat.
Somente leitura; stdlib. Uso: python tools/canlat_report.py LOG [--json]
Cada linha `canlat sum` traz, por trecho, n/mediana/p90/max (ms) do anel de 256 amostras da probe.
Atribui a lentidao ao 1o trecho cuja mediana > 250 ms; sem linhas = "indeterminada".
"""
from __future__ import annotations
import argparse, json, re, sys
from pathlib import Path

LIMIT_MS = 250
ORDER = ["t0_t1", "t0_t2_speed", "t0_t3_speed", "t0_t2_slow", "t0_t3_slow", "t2_t3", "read_gap_t2b", "cb_gap", "speed_renew_gap"]
LINE = re.compile(r"308os\.canlat.*?canlat (?P<kind>start|stop|sum)\b(?P<rest>.*)")
SEG = re.compile(r"(\w+)=n(\d+)/(\d+)/(\d+)/(\d+)")
KV = re.compile(r"\b(civil|elapsed|cb|speed_renew|overrun)=(\d+)")


def parse(lines):
    sums, events = [], []
    for ln in lines:
        m = LINE.search(ln)
        if not m:
            continue
        if m["kind"] != "sum":
            events.append(m["kind"])
            continue
        rest = m["rest"]
        rec = {k: int(v) for k, v in KV.findall(rest)}
        rec["seg"] = {k: {"n": int(n), "med": int(a), "p90": int(b), "max": int(c)} for k, n, a, b, c in SEG.findall(rest)}
        sums.append(rec)
    return sums, events


def summarize(sums, events):
    out = {"summaries": len(sums), "events": events, "segments": {}, "veredito": "indeterminada"}
    if not sums:
        return out
    for name in ORDER:
        rows = [s["seg"][name] for s in sums if name in s["seg"] and s["seg"][name]["n"] > 0]
        if rows:
            out["segments"][name] = {"med_max": max(r["med"] for r in rows), "p90_max": max(r["p90"] for r in rows),
                                      "max": max(r["max"] for r in rows), "n_last": rows[-1]["n"]}
    out["overrun_total"] = sums[-1].get("overrun", 0)
    for name in ["t0_t1", "t0_t2_speed", "t0_t3_speed", "t2_t3"]:   # primeiro trecho acima do limite
        seg = out["segments"].get(name)
        if seg and seg["med_max"] > LIMIT_MS:
            out["veredito"] = "lento em " + name
            return out
    if out["segments"]:
        out["veredito"] = "nenhum trecho com mediana > %d ms" % LIMIT_MS
    return out


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("log")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args(argv)
    text = Path(a.log).read_text(encoding="utf-8", errors="replace").splitlines()
    r = summarize(*parse(text))
    if a.json:
        print(json.dumps(r, indent=2))
    else:
        print("resumos=%d eventos=%s veredito=%s" % (r["summaries"], ",".join(r["events"]) or "-", r["veredito"]))
        for k, v in r["segments"].items():
            print("  %-16s med_max=%dms p90_max=%dms max=%dms" % (k, v["med_max"], v["p90_max"], v["max"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
