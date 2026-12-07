#!/usr/bin/env python3
"""Resume as linhas `308os.canlat` (CAN-01/P2-03, docs/research/CAN01_MATRIZ_LATENCIA.md) de um logcat.
Somente leitura; stdlib. Uso: python tools/canlat_report.py LOG [--json] [--proveniencia campo|sintetico|replay|desconhecida]
                                                           [--apk X] [--perfil X]
Formatos: v1 (n/mediana/p90/max, sem canal lento nem TripInfo) e v2 (n/p50/p90/p95/max/total, canais speed/slow/trip33-35).

Regras do veredito (C4: criterios fixados ANTES de avaliar, ecoados no JSON):
- Latencia e a distancia desde o T0 da amostra (chegada do callback ou publicacao do log) ate um estagio da cadeia
  read -> board(entrada) -> model(fim do update) -> layout -> pixel. Cadencia (cb_gap, read_gap_t2b, speed_renew_gap) NAO e latencia
  e nunca entra no veredito; speed_renew_gap e saida do algoritmo investigado.
- "lento": algum trecho de latencia com janela de N >= MIN_N_LENTO e p50 > LIMIT_MS. Vale mesmo com cobertura parcial.
- "sem lentidao ate <estagio>": so com TODOS os canais exigidos (speed, slow, trip33, trip34, trip35) com N >= MIN_N no estagio
  final exigido (model). Qualquer canal sem cobertura => "inconclusivo", com as lacunas listadas. Captura sem TripInfo declara
  a ausencia. Layout/pixel sem medida ficam "nao medido" (o relatorio nunca os infere).
"""
from __future__ import annotations
import argparse, json, re, sys
from pathlib import Path

LIMIT_MS = 250
MIN_N = 30            # amostras por trecho para afirmar "sem lentidao"
MIN_N_LENTO = 5       # amostras minimas para afirmar "lento"
FINAL_STAGE = "model"  # estagio final exigido para o veredito ponta a ponta (pixel quando houver)
STAGES = ["read", "board", "model", "layout", "pixel"]
CHANNELS = {
    "speed": ["t0_t2_speed", "t0_t3_speed", "t0_model_speed", "t0_layout_speed", "t0_pixel_speed"],
    "slow": ["t0_t2_slow", "t0_t3_slow", "t0_model_slow", "t0_layout_slow", "t0_pixel_slow"],
    "trip33": ["trip33_pub_read", "trip33_t0_board", "trip33_t0_model", "trip33_t0_layout", "trip33_t0_pixel"],
    "trip34": ["trip34_pub_read", "trip34_t0_board", "trip34_t0_model", "trip34_t0_layout", "trip34_t0_pixel"],
    "trip35": ["trip35_pub_read", "trip35_t0_board", "trip35_t0_model", "trip35_t0_layout", "trip35_t0_pixel"],
}
REQUIRED = ["speed", "slow", "trip33", "trip34", "trip35"]
CADENCE = ["cb_gap", "read_gap_t2b", "speed_renew_gap"]
OTHER_LATENCY = ["t0_t1", "t2_t3"]   # trechos internos (nao cobrem o fim da cadeia)
ORDER = ["t0_t1", "t2_t3"] + [n for ch in REQUIRED for n in CHANNELS[ch]] + CADENCE

LINE = re.compile(r"308os\.canlat.*?canlat (?P<kind>start|stop|sum)\b(?P<rest>.*)")
SEG = re.compile(r"(\w+)=n(\d+)((?:/\d+){3,4})(?:/t(\d+))?")
KV = re.compile(r"\b(civil|elapsed|cb|speed_renew|overrun|trip_lines|trip_refused)=(\d+)")
CH = re.compile(r"\bch_(\w+)=(\d+)/(\d+)/(\d+)")
FMT = re.compile(r"\bfmt=(v\d+)\b")
CLK = re.compile(r"\bclk=(\w+)")
CLOCKS = re.compile(r"clocks=(\S+)")


def parse(lines):
    sums, events = [], []
    for ln in lines:
        m = LINE.search(ln)
        if not m:
            continue
        rest = m["rest"]
        if m["kind"] != "sum":
            ev = {"kind": m["kind"]}
            cm = CLOCKS.search(rest)
            if cm:
                ev["clocks"] = cm.group(1)
            events.append(ev if ev.get("clocks") else m["kind"])
            continue
        rec = {k: int(v) for k, v in KV.findall(rest)}
        fm, cl = FMT.search(rest), CLK.search(rest)
        rec["fmt"] = fm.group(1) if fm else "v1"
        rec["clk"] = cl.group(1) if cl else None
        rec["ch"] = {n: {"seq": int(a), "drop": int(b), "mismatch": int(c)} for n, a, b, c in CH.findall(rest)}
        seg = {}
        for name, n, nums, tot in SEG.findall(rest):
            v = [int(x) for x in nums.strip("/").split("/")]
            if len(v) == 3:       # v1: med/p90/max
                p50, p90, p95, mx = v[0], v[1], None, v[2]
            else:                 # v2: p50/p90/p95/max
                p50, p90, p95, mx = v
            seg[name] = {"n": int(n), "med": p50, "p90": p90, "p95": p95, "max": mx, "total": int(tot) if tot else None}
        rec["seg"] = seg
        sums.append(rec)
    return sums, events


def _agg(sums, name):
    rows = [s["seg"][name] for s in sums if name in s["seg"] and s["seg"][name]["n"] > 0]
    if not rows:
        return None
    p95 = [r["p95"] for r in rows if r["p95"] is not None]
    totals = [r["total"] for r in rows if r["total"] is not None]
    return {"med_max": max(r["med"] for r in rows), "p50_pior_janela": max(r["med"] for r in rows),
            "p90_max": max(r["p90"] for r in rows), "p95_pior_janela": max(p95) if p95 else None,
            "max": max(r["max"] for r in rows), "n_last": rows[-1]["n"],
            "n_total": max(totals) if totals else sum(r["n"] for r in rows),
            "n_total_exato": bool(totals), "janelas": len(rows)}


def _clock_origin(sums, events):
    clks = {s["clk"] for s in sums if s["clk"]}
    declared = [e["clocks"] for e in events if isinstance(e, dict)]
    if "elapsed" in clks:
        return "elapsed (conta suspensao)"
    if any("nanoTime" in d for d in declared):
        return "legado: nanoTime (nao conta suspensao; T0 e T2/T3 de bases diferentes nao comparaveis apos sono)"
    return "nao declarado"


def summarize(sums, events, meta=None):
    meta = meta or {}
    names = [e if isinstance(e, str) else e["kind"] for e in events]
    out = {"summaries": len(sums), "events": names, "segments": {}, "veredito": "indeterminada", "status": "inconclusivo",
           "proveniencia": meta.get("proveniencia", "desconhecida"), "apk": meta.get("apk"), "perfil": meta.get("perfil"),
           "criterios": {"limit_ms": LIMIT_MS, "min_n": MIN_N, "min_n_lento": MIN_N_LENTO, "estagio_final_exigido": FINAL_STAGE,
                         "estatistica": "p50 por janela (anel de 256 amostras / resumo de 30 s); pior janela",
                         "denominador": "amostras no anel por trecho; N_total = contador acumulado (v2)",
                         "canais_exigidos": REQUIRED, "cadencia_fora_do_veredito": CADENCE},
           "lacunas": [], "cobertura": {}}
    if not sums:
        out["lacunas"].append("sem linhas canlat sum")
        return out
    out["relogios"] = _clock_origin(sums, events)
    out["formato"] = sorted({s["fmt"] for s in sums})
    for name in ORDER:
        a = _agg(sums, name)
        if a:
            out["segments"][name] = a
    out["overrun_total"] = sums[-1].get("overrun", 0)
    out["descartes_por_canal"] = {n: v for n, v in sums[-1]["ch"].items()}
    out["trip_lines"] = sums[-1].get("trip_lines")
    out["trip_refused"] = sums[-1].get("trip_refused")

    # cobertura por canal e estagio
    for ch in REQUIRED:
        reached, info = [], {}
        for stage, name in zip(STAGES, CHANNELS[ch]):
            a = out["segments"].get(name)
            info[stage] = a["n_total"] if a else 0
            if a and a["n_total"] >= MIN_N:
                reached.append(stage)
        final = None
        for stage in STAGES:                     # estagio final alcancado em sequencia contigua desde read
            if stage in reached:
                final = stage
            else:
                break
        out["cobertura"][ch] = {"n_por_estagio": info, "estagio_final_alcancado": final,
                                "layout_pixel": "nao medido" if not any(info[s] for s in ("layout", "pixel")) else "medido"}

    # 1) lentidao comprovada (vale com cobertura parcial)
    slow_name = None
    for name in ORDER:
        if name in CADENCE:
            continue
        seg = out["segments"].get(name)
        if seg and seg["med_max"] > LIMIT_MS and seg["n_total"] >= MIN_N_LENTO:
            slow_name = name
            break
    # 2) lacunas de cobertura
    lac = []
    if not any(n for n in out["segments"] if n not in CADENCE):
        lac.append("so ha cadencia (cb_gap/read_gap/speed_renew_gap): nao mede latencia")
    for ch in REQUIRED:
        cov = out["cobertura"][ch]
        fin = cov["estagio_final_alcancado"]
        if ch.startswith("trip") and not any(cov["n_por_estagio"].values()):
            lac.append("%s: ausente na captura (sem amostras TripInfo)" % ch)
        elif fin is None or STAGES.index(fin) < STAGES.index(FINAL_STAGE):
            lac.append("%s: sem medida ate '%s' (final alcancado: %s)" % (ch, FINAL_STAGE, fin or "nenhum"))
    out["lacunas"] = lac

    if slow_name:
        out["veredito"] = "lento em " + slow_name
        out["status"] = "reprovado"
        out["gargalo"] = _bottleneck(out, slow_name)
    elif lac:
        out["veredito"] = "inconclusivo: " + "; ".join(lac)
        out["status"] = "inconclusivo"
    else:
        out["veredito"] = "nenhum trecho com p50 > %d ms ate o fim do modelo (layout/pixel: %s)" % (
            LIMIT_MS, "medidos" if all(c["layout_pixel"] == "medido" for c in out["cobertura"].values()) else "nao medidos")
        out["status"] = "aprovado"
    return out


def _bottleneck(out, slow_name):
    """So nomeia o trecho quando o estagio ANTERIOR do mesmo canal foi medido e esta abaixo do limite."""
    for ch, names in CHANNELS.items():
        if slow_name in names:
            i = names.index(slow_name)
            if i == 0:
                return "%s: atraso ja presente no primeiro estagio medido (%s); origem anterior ao app nao separavel" % (ch, slow_name)
            prev = out["segments"].get(names[i - 1])
            if prev and prev["n_total"] >= MIN_N_LENTO and prev["med_max"] <= LIMIT_MS:
                return "%s: entre %s e %s" % (ch, names[i - 1], slow_name)
            return "%s: indeterminado (estagio anterior %s nao medido ou tambem lento)" % (ch, names[i - 1])
    return "indeterminado (trecho interno %s)" % slow_name


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("log")
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--proveniencia", default="desconhecida", choices=["campo", "sintetico", "replay", "desconhecida"])
    ap.add_argument("--apk")
    ap.add_argument("--perfil")
    a = ap.parse_args(argv)
    text = Path(a.log).read_text(encoding="utf-8", errors="replace").splitlines()
    r = summarize(*parse(text), meta={"proveniencia": a.proveniencia, "apk": a.apk, "perfil": a.perfil})
    if a.json:
        print(json.dumps(r, indent=2, ensure_ascii=False))
    else:
        print("resumos=%d eventos=%s status=%s veredito=%s" % (r["summaries"], ",".join(r["events"]) or "-", r["status"], r["veredito"]))
        print("proveniencia=%s relogios=%s" % (r["proveniencia"], r.get("relogios", "-")))
        for k, v in r["segments"].items():
            print("  %-18s p50_pior=%dms p90_max=%dms p95_pior=%s max=%dms N_total=%d" % (
                k, v["med_max"], v["p90_max"], v["p95_pior_janela"], v["max"], v["n_total"]))
        for l in r["lacunas"]:
            print("  lacuna: " + l)
    return 0


if __name__ == "__main__":
    sys.exit(main())
