#!/usr/bin/env python3
"""Avalia logcat de campo contra as metas OBD-01 (provisorias, docs/plans/OBD01_NOTAS.md).
Reaproveita tools/field_timeline.py. Somente leitura; stdlib. Uso: python tools/obd_goals.py LOG [--json]
"""
from __future__ import annotations
import argparse, json, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import field_timeline as ft  # noqa: E402

GOALS = {"start_to_data_s": 20.0, "max_gap_010C_s": 30.0, "max_reinit": 1,
         "rate_010C_010D": 0.5, "rate_010B": 0.4, "gap_0105_s": 15.0, "connections_needed": 3}
IDLE_SPLIT_S = 60.0
OK, FAIL, NA = "APROVADO", "REPROVADO", "SEM DADOS"


def segment(events):
    """Conexao nova = ATZ apos spp_closed/released, lacuna > 60 s ou primeira."""
    conns, cur, last_t, brk = [], None, None, True
    for e in events:
        if e.kind in ("spp_closed", "released"):
            brk = True
        if e.kind not in ("tx", "reinit"):
            continue
        if e.kind == "tx" and e.cmd.upper() == "ATZ" and (brk or cur is None or (last_t is not None and e.t - last_t > IDLE_SPLIT_S)):
            cur = {"start": e.t, "tx": [], "reinits": 0}
            conns.append(cur)
            brk = False
        if cur is None:
            continue
        if e.kind == "reinit":
            cur["reinits"] += 1
        else:
            cur["tx"].append(e)
        last_t = e.t
    return conns


def _rate(ts):
    return (len(ts) - 1) / (ts[-1] - ts[0]) if len(ts) >= 2 and ts[-1] > ts[0] else None


def _gap(ts, start, end):
    pts = [start] + ts + [end]
    return max(b - a for a, b in zip(pts, pts[1:]))


def evaluate_conn(c):
    tx = c["tx"]
    data = {}
    for e in tx:
        if e.cls == "DATA":
            data.setdefault(e.cmd.upper(), []).append(e.t)
    alld = sorted(t for v in data.values() for t in v)
    end = tx[-1].t if tx else c["start"]
    atz_extra = sum(1 for e in tx if e.cmd.upper() == "ATZ") - 1
    reinit = max(c["reinits"], atz_extra)
    m = {}
    m["start_to_data"] = (OK if alld[0] - c["start"] <= GOALS["start_to_data_s"] else FAIL, round(alld[0] - c["start"], 1)) if alld else (NA, None)
    d = data.get("010C", [])
    m["max_gap_010C"] = (OK if _gap(d, alld[0], end) <= GOALS["max_gap_010C_s"] else FAIL, round(_gap(d, alld[0], end), 1)) if d and alld else (NA, None)
    m["reinit"] = (OK if reinit <= GOALS["max_reinit"] else FAIL, reinit) if tx else (NA, None)
    for pid, g in (("010C", "rate_010C_010D"), ("010D", "rate_010C_010D"), ("010B", "rate_010B")):
        r = _rate(data.get(pid, []))
        m["rate_" + pid] = (OK if r >= GOALS[g] else FAIL, round(r, 3)) if r is not None else (NA, None)
    t5 = data.get("0105", [])
    m["gap_0105"] = (OK if _gap(t5, t5[0], end) <= GOALS["gap_0105_s"] else FAIL, round(_gap(t5, t5[0], end), 1)) if t5 else (NA, None)
    dpn = [e for e in tx if e.cmd.upper() == "ATDPN"]
    m["ATDPN_A5"] = (OK if any("A5" in e.detail.upper() for e in dpn) else FAIL, None) if dpn else (NA, None)
    loop, run, mx = 0, 0, 0
    for e in tx:
        run = run + 1 if e.cmd.upper() == "ATZ" else 0
        mx = max(mx, run)
    m["atz_sequence_max"] = ("INFO", mx)
    return {"start_t": c["start"], "got_data": bool(alld), "metrics": m}


def evaluate(paths):
    rep = ft.parse_files([Path(p) for p in paths])
    conns = [evaluate_conn(c) for c in segment(rep.events)]
    n_data = sum(1 for c in conns if c["got_data"])
    names = ["start_to_data", "max_gap_010C", "reinit", "rate_010C", "rate_010D", "rate_010B", "gap_0105", "ATDPN_A5"]
    summary = {}
    for n in names:
        vs = [c["metrics"][n][0] for c in conns]
        summary[n] = NA if not conns or all(v == NA for v in vs) else (FAIL if FAIL in vs else OK)
    summary["conexoes_com_DATA"] = (OK if n_data >= GOALS["connections_needed"] else (FAIL if conns else NA), n_data)
    return {"simulated": False, "provisional_goals": GOALS, "connections": len(conns),
            "per_connection": conns, "summary": summary,
            "atz_loop_max": max((c["metrics"]["atz_sequence_max"][1] for c in conns), default=0)}


def render(r):
    out = [f"Conexoes: {r['connections']}  (metas provisorias)  ATZ em sequencia (max): {r['atz_loop_max']}", ""]
    for k, v in r["summary"].items():
        out.append(f"{k:<20} {v[0] + ' (' + str(v[1]) + '/3)' if isinstance(v, tuple) else v}")
    out.append("")
    for i, c in enumerate(r["per_connection"], 1):
        out.append(f"#{i} data={'sim' if c['got_data'] else 'nao'} " + " ".join(f"{k}={v[0]}[{v[1]}]" for k, v in c["metrics"].items()))
    return "\n".join(out)


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("logs", nargs="+")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args(argv)
    r = evaluate(a.logs)
    print(json.dumps(r, indent=1, ensure_ascii=False) if a.json else render(r))
    return 0


if __name__ == "__main__":
    sys.exit(main())
