#!/usr/bin/env python3
"""Avalia logcat de campo contra as metas OBD-01 (provisorias, docs/plans/OBD01_NOTAS.md).
Reaproveita tools/field_timeline.py. Somente leitura; stdlib.

Uso: python tools/obd_goals.py LOG [LOG...] [--json] [--provenance campo|sintetico|replay|desconhecida]
                                   [--profile baseline|can_010d_reduced] [--min-window S]

Contrato (P2-05, fixado ANTES de observar resultados; as metas NAO foram relaxadas):
  * Janela elegivel de cada conexao: do ATZ que abre a conexao ate o marcador de fim (released/spp_closed) ou, sem marcador,
    ate a ultima transacao registrada (`tail_unverified`). Caudas sem DATA contam. Janela < min_window_s (180 s) e
    INSUFICIENTE: so reprova o que ja e irrecuperavel (limite estourado), nunca aprova.
  * Conexao independente = aberta apos marcador de fecho de RFCOMM (spp_closed/released). Abertura inferida so por
    ociosidade > 60 s (sem marcador) e legado: nao prova independencia. ATZ dentro da conexao = reinit, nao conexao nova.
  * Aprovar exige >= connections_needed (3) conexoes elegiveis e independentes com o criterio satisfeito; menos que isso
    e INCONCLUSIVO, nunca aprovado. Janela completa sem DATA de PID obrigatorio e REPROVACAO.
  * Proveniencia desconhecida por padrao; `simulated` so e false com --provenance campo explicito. Sem `campo`, o melhor
    veredito possivel e INCONCLUSIVO (reprovacao conclusiva continua valendo).
  * Codigos de saida: 0 aprovado, 1 reprovado, 2 inconclusivo/insuficiente, 3 falha tecnica (arquivo ilegivel, uso).
"""
from __future__ import annotations
import argparse, json, re, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import field_timeline as ft  # noqa: E402

GOALS = {"start_to_data_s": 20.0, "max_gap_010C_s": 30.0, "max_reinit": 1,
         "rate_010C_010D": 0.5, "rate_010B": 0.4, "gap_0105_s": 15.0, "connections_needed": 3}
SUFFICIENCY = {"min_window_s": 180.0, "visit_plan_window_s": 300.0}
IDLE_SPLIT_S = 60.0
OK, FAIL, NA = "APROVADO", "REPROVADO", "INCONCLUSIVO"
EXIT_PASS, EXIT_FAIL, EXIT_INCONCLUSIVE, EXIT_TECHNICAL = 0, 1, 2, 3
PROVENANCES = ("campo", "sintetico", "replay", "desconhecida")

# Metas por perfil: quais PIDs/metricas sao exigidas. No perfil experimental que reduz 010D (CAN valido cobrindo a velocidade)
# a taxa de 010D NAO e exigida; no lugar entram disponibilidade/idade da velocidade e prazo de fallback, que exigem dados do
# exportador de diagnostico (P2-06) e por isso ficam INCONCLUSIVOS ate la. O baseline mantem todas as metas.
PROFILES = {
    "baseline": {"rate_pids": ["010C", "010D", "010B"], "extra_required": []},
    "can_010d_reduced": {"rate_pids": ["010C", "010B"], "extra_required": ["speed_availability", "speed_fallback"]},
}

# Janela, denominador e suficiencia por metrica (exportado no JSON; fixado antes de observar resultados).
METRIC_CONTRACT = {
    "window": "ATZ que abre a conexao ate marcador de fim (released/spp_closed) ou ultima transacao (tail_unverified); caudas sem DATA contam",
    "start_to_data": "1o DATA de qualquer PID - inicio da janela (tentativa->DATA); acc_to_data/app_to_data exigem marcadores ausentes do logcat",
    "max_gap_010C": "maior intervalo entre inicio da janela, DATA 010C e fim da janela",
    "gap_0105": "idem para 0105 (primeiro 0105 tardio e lacuna, nunca zero)",
    "rate_PID": "DATA do PID / (fim da janela - 1o DATA de qualquer PID); PID sem DATA em janela suficiente = REPROVADO",
    "reinit": "max(eventos 'reinit do adaptador', ATZ extras na conexao); nao e reabertura RFCOMM",
    "sufficiency": "janela >= min_window_s; estouro de limite ja irrecuperavel reprova mesmo em janela curta; nunca aprova",
    "aggregation": "REPROVADO se alguma conexao reprova; APROVADO so com >= connections_needed conexoes elegiveis aprovadas",
    "independence": "conexao aberta apos marcador de fecho de RFCOMM; abertura inferida por ociosidade nao prova independencia",
}

PROTO_RE =re.compile(r"^A?[0-9A-C]$")


class TechnicalError(Exception):
    pass


def protocol_id(detail: str):
    """Primeiro token da resposta de ATDPN que e um ID de protocolo valido ('A5', '6', 'A6'...); None se nao houver."""
    for tok in re.split(r"(?:\\r|\\n|[\s>])+", detail or ""):   # \r/\n podem vir escapados (texto) ou reais
        if PROTO_RE.match(tok.upper()):
            return tok
    return None


def segment(events):
    """Conexoes: ATZ apos marcador de fecho (spp_closed/released), apos ociosidade > 60 s ou a primeira.
    Cada conexao guarda o marcador de fim (se houve), como foi aberta (`boundary`) e as transacoes ate o fim."""
    conns, cur, last_t, brk = [], None, None, False
    for e in events:
        if e.kind in ("spp_closed", "released"):
            if cur is not None and cur["end_marker"] is None:
                cur["end_marker"], cur["end_kind"] = e.t, e.kind
            brk = True
            continue
        if e.kind not in ("tx", "reinit"):
            continue
        if e.kind == "tx" and e.cmd.upper() == "ATZ" and (cur is None or brk or (last_t is not None and e.t - last_t > IDLE_SPLIT_S)):
            boundary = "first" if cur is None else ("marker" if brk else "idle_inferred")
            cur = {"start": e.t, "tx": [], "reinits": 0, "boundary": boundary, "end_marker": None, "end_kind": None,
                   "tx_after_end": 0}
            conns.append(cur)
            brk = False
        if cur is None:
            continue
        last_t = e.t
        if cur["end_marker"] is not None and e.t > cur["end_marker"]:
            cur["tx_after_end"] += 1       # transacao depois do fecho sem novo ATZ: fora da janela elegivel
            continue
        if e.kind == "reinit":
            cur["reinits"] += 1
        else:
            cur["tx"].append(e)
    return conns


def _clock_suspect(start, end, anomalies):
    for _, a, b in anomalies:
        if max(min(a, b), start) <= min(max(a, b), end):
            return True
    return False


def _gap(ts, w0, w1):
    pts = [w0] + sorted(ts) + [w1]
    return max(b - a for a, b in zip(pts, pts[1:]))


def evaluate_conn(c, profile="baseline", min_window_s=None, anomalies=()):
    min_w = SUFFICIENCY["min_window_s"] if min_window_s is None else min_window_s
    tx = c["tx"]
    w0 = c["start"]
    last_tx = tx[-1].t if tx else w0
    w1 = max(c.get("end_marker"), last_tx) if c.get("end_marker") is not None else last_tx
    dur = w1 - w0
    sufficient = dur >= min_w
    suspect = _clock_suspect(w0, w1, anomalies)
    reasons = []
    if not sufficient:
        reasons.append(f"janela {dur:.0f}s < {min_w:.0f}s")
    if suspect:
        reasons.append("relogio alterado dentro da janela")
    data = {}
    for e in tx:
        if e.cls == "DATA":
            data.setdefault(e.cmd.upper(), []).append(e.t)
    alld = sorted(t for v in data.values() for t in v)
    atz_extra = sum(1 for e in tx if e.cmd.upper() == "ATZ") - 1
    reinit = max(c["reinits"], atz_extra, 0)
    prof = PROFILES[profile]
    m = {}

    def judge(ok_cond, fail_cond, value):
        """FAIL se o limite ja foi estourado (irrecuperavel); OK so com janela suficiente; senao inconclusivo."""
        if suspect:
            return (NA, value)
        if fail_cond:
            return (FAIL, value)
        return (OK, value) if (ok_cond and sufficient) else (NA, value)

    # tentativa -> DATA (ATZ concluido NAO e inicio do app); ACC->DATA e app->DATA exigem marcadores que o log nao traz
    if alld:
        v = round(alld[0] - w0, 1)
        m["start_to_data"] = judge(v <= GOALS["start_to_data_s"], v > GOALS["start_to_data_s"], v)
    else:
        m["start_to_data"] = judge(False, dur > GOALS["start_to_data_s"], None)
    m["attempt_to_data"] = m["start_to_data"]
    m["acc_to_data"] = (NA, None)     # sem marcador de ACC no logcat de campo
    m["app_to_data"] = (NA, None)     # sem marcador de inicio do app no logcat de campo
    g10c = _gap(data.get("010C", []), w0, w1)
    m["max_gap_010C"] = judge(g10c <= GOALS["max_gap_010C_s"], g10c > GOALS["max_gap_010C_s"], round(g10c, 1))
    m["reinit"] = judge(reinit <= GOALS["max_reinit"], reinit > GOALS["max_reinit"], reinit) if tx else (NA, None)
    # taxa = DATA / janela produtiva (do 1o DATA de qualquer PID ate o fim, cauda sem DATA inclusa); o atraso inicial
    # ja e avaliado por start_to_data. Sem DATA de PID obrigatorio em janela suficiente = REPROVADO (nao "sem dados").
    wp = w1 - alld[0] if alld else 0.0
    for pid, goal_key in (("010C", "rate_010C_010D"), ("010D", "rate_010C_010D"), ("010B", "rate_010B")):
        name = "rate_" + pid
        if pid not in prof["rate_pids"]:
            m[name] = ("N/A_PERFIL", None)
            continue
        n = len(data.get(pid, []))
        if wp > 0:
            r = n / wp
        else:
            r = 0.0
        goal = GOALS[goal_key]
        m[name] = (NA, None) if suspect else ((OK if r >= goal else FAIL, round(r, 3)) if sufficient else (NA, round(r, 3)))
    g05 = _gap(data.get("0105", []), w0, w1)
    m["gap_0105"] = judge(g05 <= GOALS["gap_0105_s"], g05 > GOALS["gap_0105_s"], round(g05, 1))
    for extra in prof["extra_required"]:
        m[extra] = (NA, None)
    ids = [protocol_id(e.detail) for e in tx if e.cmd.upper() == "ATDPN"]
    ids = [i for i in ids if i]
    if ids:
        m["ATDPN_A5"] = (OK if "A5" in ids else FAIL, ",".join(sorted(set(ids))))
    else:
        m["ATDPN_A5"] = (NA, None)       # sem ATDPN (ou sem ID valido): nao confirma nada
    run, mx = 0, 0
    for e in tx:
        run = run + 1 if e.cmd.upper() == "ATZ" else 0
        mx = max(mx, run)
    m["atz_sequence_max"] = ("INFO", mx)
    return {"start_t": w0, "end_t": w1, "window_s": round(dur, 1), "boundary": c.get("boundary", "first"),
            "end_marker": c.get("end_kind"), "tail_unverified": c.get("end_marker") is None, "tx_after_end": c.get("tx_after_end", 0),
            "eligible": sufficient and not suspect, "reasons": reasons, "got_data": bool(alld), "metrics": m,
            "denominators": {"window_s": round(dur, 1), "productive_window_s": round(wp, 1),
                             "data_counts": {k: len(v) for k, v in sorted(data.items())},
                             "first_data_t": alld[0] if alld else None}}


def _agg(vals, needed):
    """FAIL se algum falhou de forma conclusiva; OK so com >= needed conexoes OK; senao inconclusivo."""
    if FAIL in vals:
        return FAIL
    return OK if sum(1 for v in vals if v == OK) >= needed else NA


def evaluate(paths, provenance="desconhecida", profile="baseline", min_window_s=None):
    if provenance not in PROVENANCES:
        raise TechnicalError(f"proveniencia invalida: {provenance}")
    if profile not in PROFILES:
        raise TechnicalError(f"perfil invalido: {profile}")
    plist = [Path(p) for p in paths]
    for p in plist:
        if not p.is_file():
            raise TechnicalError(f"arquivo ausente ou ilegivel: {p}")
    try:
        rep = ft.parse_files(plist)
    except (OSError, UnicodeError) as ex:
        raise TechnicalError(str(ex)) from ex
    min_w = SUFFICIENCY["min_window_s"] if min_window_s is None else float(min_window_s)
    raw = segment(rep.events)
    conns = [evaluate_conn(c, profile, min_w, rep.clock_anomalies) for c in raw]
    need = GOALS["connections_needed"]
    pids = PROFILES[profile]["rate_pids"]
    names = ["start_to_data", "max_gap_010C", "reinit"] + ["rate_" + p for p in pids] + ["gap_0105", "ATDPN_A5"] + \
        PROFILES[profile]["extra_required"]
    summary = {}
    for n in names:
        summary[n] = NA if not conns else _agg([c["metrics"][n][0] for c in conns], need)
    if profile != "baseline":
        summary["rate_010D"] = "N/A_PERFIL"
    elig = [c for c in conns if c["eligible"]]
    n_data = sum(1 for c in elig if c["got_data"])
    summary["conexoes_com_DATA"] = (OK if n_data >= need else (FAIL if len(elig) >= need else NA), n_data)
    indep = [c for c in elig if c.get("boundary", "first") in ("first", "marker")]
    summary["independencia"] = (OK if len(indep) >= need and all(c.get("boundary", "first") != "idle_inferred" for c in elig) else NA, len(indep))
    a5 = sum(1 for c in elig if c["metrics"]["ATDPN_A5"][0] == OK)
    summary["ATDPN_A5_confirmadas"] = (OK if a5 >= need else NA, a5)
    required = [summary[n] for n in names] + [summary["conexoes_com_DATA"][0], summary["independencia"][0],
                                              summary["ATDPN_A5_confirmadas"][0]]
    if FAIL in required:
        verdict = FAIL
    elif all(v == OK for v in required) and provenance == "campo":
        verdict = OK
    else:
        verdict = NA
    code = {OK: EXIT_PASS, FAIL: EXIT_FAIL, NA: EXIT_INCONCLUSIVE}[verdict]
    pauses = []
    for a, b in zip(raw, raw[1:]):
        if a["end_marker"] is not None and a["end_kind"] == "released":
            pauses.append({"from_t": a["end_marker"], "to_t": b["start"], "kind": "released(chamada/liberado)"})
    return {"schema": "obd_goals/2", "provenance": provenance,
            "simulated": {"campo": False, "sintetico": True, "replay": True}.get(provenance),
            "field_valid": provenance == "campo", "profile": profile,
            "provisional_goals": GOALS, "sufficiency": dict(SUFFICIENCY, min_window_s=min_w),
            "profile_requirements": PROFILES[profile], "files": [p.name for p in plist],
            "connections": len(conns), "eligible_connections": len(elig),
            "windows": [{"index": i + 1, "start_t": c["start_t"], "end_t": c["end_t"], "window_s": c["window_s"],
                         "boundary": c.get("boundary", "first"), "end_marker": c.get("end_marker"), "eligible": c["eligible"],
                         "reasons": c["reasons"]} for i, c in enumerate(conns)],
            "metric_contract": METRIC_CONTRACT,
            "pauses": pauses, "clock_anomalies": [list(a) for a in rep.clock_anomalies],
            "per_connection": conns, "summary": summary, "verdict": verdict, "exit_code": code,
            "atz_loop_max": max((c["metrics"]["atz_sequence_max"][1] for c in conns), default=0)}


def render(r):
    out = [f"Veredito: {r['verdict']} (exit {r['exit_code']})  proveniencia={r['provenance']}  perfil={r['profile']}",
           f"Conexoes: {r['connections']} (elegiveis {r['eligible_connections']})  (metas provisorias)  "
           f"ATZ em sequencia (max): {r['atz_loop_max']}", ""]
    for k, v in r["summary"].items():
        out.append(f"{k:<24} {v[0] + ' (' + str(v[1]) + '/3)' if isinstance(v, tuple) else v}")
    out.append("")
    for i, c in enumerate(r["per_connection"], 1):
        out.append(f"#{i} janela={c['window_s']}s {c['boundary']} elegivel={'sim' if c['eligible'] else 'nao'} "
                   f"data={'sim' if c['got_data'] else 'nao'} " + " ".join(f"{k}={v[0]}[{v[1]}]" for k, v in c["metrics"].items()))
    return "\n".join(out)


class _Parser(argparse.ArgumentParser):
    def error(self, message):           # uso incorreto = falha tecnica (3), nao "inconclusivo" (2)
        self.print_usage(sys.stderr)
        sys.stderr.write(f"{self.prog}: erro: {message}\n")
        sys.exit(EXIT_TECHNICAL)


def main(argv=None):
    ap = _Parser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("logs", nargs="+")
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--provenance", default="desconhecida", choices=PROVENANCES)
    ap.add_argument("--profile", default="baseline", choices=sorted(PROFILES))
    ap.add_argument("--min-window", type=float, default=None, help="suficiencia (s); padrao 180")
    a = ap.parse_args(argv)
    try:
        r = evaluate(a.logs, a.provenance, a.profile, a.min_window)
    except TechnicalError as ex:
        err = {"schema": "obd_goals/2", "verdict": "FALHA_TECNICA", "exit_code": EXIT_TECHNICAL, "error": str(ex)}
        print(json.dumps(err, ensure_ascii=False) if a.json else f"FALHA TECNICA: {ex}")
        return EXIT_TECHNICAL
    print(json.dumps(r, indent=1, ensure_ascii=False) if a.json else render(r))
    return r["exit_code"]


if __name__ == "__main__":
    sys.exit(main())
