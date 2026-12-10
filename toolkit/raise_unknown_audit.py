"""Auditoria OFFLINE dos quadros Raise `FD ...` de tipo DESCONHECIDO no logcat da NWD (Receita R5, docs/esteira/308OS_RECEITA_IMPLEMENTACAO_CAN_OBD2_20261210.md).

Uso: `python -m toolkit raise-unknown <logcat.txt> [--events eventos.csv] [--json] [--out DIR]`.

O QUE FAZ: só AGRUPA, CONTA e CORRELACIONA. Para cada tipo de envelope FD diferente de 0x33/0x34/0x35 (Trip, tratados por
`raisecorr.py` e pelo parser Java validado) conta quadros, tamanhos, conformidade de comprimento/checksum "estilo Trip", quantos
payloads distintos existem, quais posições de byte variam e quantas mudanças de payload ocorrem perto de eventos anotados.

O QUE NÃO FAZ: não atribui significado. Todo tipo desconhecido sai com `significado: null` e `classificacao: "não verificado"`.
A regra de comprimento/checksum é a observada nos quadros Trip; que ela valha para os outros tipos é HIPÓTESE (campo
`checksum_estilo_trip`), não fato. Os tipos 0x02/0x36/0x38/0x7D são só uma lista de observação (IDs vistos na documentação
interna); aparecem no relatório (mesmo com 0 quadros) sem nenhuma semântica.

PRIVACIDADE: o payload bruto fica só em memória. A saída (JSON/Markdown) tem somente contadores, tipos, tamanhos e posições.
Dado de fixture sintético é marcado `simulated: true` (faixa SIMULADO) e nunca é evidência do carro.
Somente leitura de arquivos do PC; nunca fala com a central, o ADB nem /dev/ttyS4.
"""
from __future__ import annotations

import csv
import datetime as dt
import io
import json
import re
import statistics
from collections import Counter, defaultdict
from pathlib import Path

from . import raisecorr as rc
from .fwlib import pathguard

ROOT = Path(__file__).resolve().parent.parent

KNOWN_TRIP = (0x33, 0x34, 0x35)                    # tratados por raisecorr / NwdTripFrame: fora do escopo desta ferramenta
WATCHLIST = (0x02, 0x36, 0x38, 0x7D)               # só observação: nenhum significado atribuído
_HEX = re.compile(r"distribution--.*?------((?i:fd)[0-9A-Fa-f]+)")      # cobre `DataHandler.java--` e `SourceFile--`
_DIST = "distribution--"


def envelope(line: str) -> dict | None:
    """Classifica uma linha. None = não é linha FD. Devolve também `payload` (bytes, só em memória) quando o envelope fecha."""
    m = _HEX.search(line)
    if not m:
        return None
    h = m.group(1)
    if len(h) % 2:
        return {"status": "odd_hex"}
    try:
        b = bytes.fromhex(h)
    except ValueError:
        return {"status": "invalid_hex"}
    if len(b) < 4 or b[0] != 0xFD:
        return {"status": "invalid_envelope"}
    if b[1] != len(b) - 1:
        return {"status": "length_mismatch", "type": b[2]}
    return {"status": "envelope_ok", "type": b[2], "size": len(b),
            "trip_checksum_match": (sum(b[1:-1]) & 0xFF) == b[-1], "payload": bytes(b[3:-1])}


def summarize(lines) -> tuple[dict, dict]:
    """Contadores simples por status e por tipo (versão de referência da receita)."""
    counts: Counter = Counter()
    by_type: dict[str, Counter] = defaultdict(Counter)
    for line in lines:
        r = envelope(line)
        if r is None:
            continue
        counts[r["status"]] += 1
        if "type" in r:
            k = f"0x{r['type']:02X}"
            by_type[k][r["status"]] += 1
            if "trip_checksum_match" in r:
                by_type[k]["checksum_match_" + str(r["trip_checksum_match"]).lower()] += 1
    return dict(counts), {k: dict(v) for k, v in sorted(by_type.items())}


# ============================================================================================ leitura

def parse_frames(text: str, year: int | None = None) -> dict:
    """Todos os envelopes FD do texto. Duplicatas (mesma hora+tipo+payload) são removidas, como em raisecorr.parse_log."""
    stats: Counter = Counter()
    frames: list[dict] = []
    seen: set = set()
    has_time = False
    for n, line in enumerate(text.splitlines(), 1):
        stats["linhas"] += 1
        r = envelope(line)
        if r is None:
            if _DIST in line:
                stats["distribution_sem_fd"] += 1
            continue
        stats["linhas_fd"] += 1
        stats[r["status"]] += 1
        if r["status"] != "envelope_ok":
            continue
        t, _ = rc._line_time(line, year)
        has_time = has_time or t is not None
        if t is not None:
            key = (t, r["type"], r["payload"])
            if key in seen:
                stats["duplicatas_removidas"] += 1
                continue
            seen.add(key)
        frames.append({"n": n, "t": t, "type": r["type"], "size": r["size"], "chk": r["trip_checksum_match"], "payload": r["payload"]})
    return {"stats": stats, "frames": frames, "has_time": has_time}


# ============================================================================================ agrupamento por tipo

def _tkey(t: int) -> str:
    return f"0x{t:02X}"


def _type_report(ty: int, frs: list[dict]) -> dict:
    known = ty in KNOWN_TRIP
    sizes = Counter(f["size"] for f in frs)
    chk = Counter("ok" if f["chk"] else "falha" for f in frs)
    rep: dict = {
        "tipo": _tkey(ty),
        "origem_tipo": "Trip (parser validado, ver raise-correlate)" if known else
                       ("lista de observação (sem semântica)" if ty in WATCHLIST else "desconhecido"),
        "identificado": known,
        "significado": None,
        "classificacao": "confirmado (formato Trip, ver raisecorr)" if known else "não verificado",
        "quadros": len(frs),
        "tamanhos": {str(k): v for k, v in sorted(sizes.items())},
        "checksum_estilo_trip": {"ok": chk.get("ok", 0), "falha": chk.get("falha", 0),
                                 "nota": "regra observada nos quadros Trip; universalidade NÃO verificada"},
        "payloads_distintos": len({f["payload"] for f in frs}),
    }
    if known:
        return rep                                                    # nada de análise de campos aqui: é a Trip, via raisecorr
    # variabilidade por posição de byte do payload, por tamanho (só contagens; sem valores)
    por_tam = {}
    for size, n in sorted(sizes.items()):
        grp = [f["payload"] for f in frs if f["size"] == size]
        pos = []
        for i in range(len(grp[0])):
            d = len({p[i] for p in grp})
            pos.append({"i": i, "distintos": d, "estado": "constante" if d == 1 else "varia"})
        por_tam[str(size)] = {"quadros": len(grp), "payloads_distintos": len(set(grp)), "posicoes": pos}
    rep["por_tamanho"] = por_tam
    ordered = sorted((f for f in frs if f["t"] is not None), key=lambda f: (f["t"], f["n"]))
    seq = ordered if ordered else sorted(frs, key=lambda f: f["n"])
    rep["mudancas_de_payload"] = sum(1 for a, b in zip(seq, seq[1:]) if a["payload"] != b["payload"])
    rep["repeticoes_consecutivas"] = sum(1 for a, b in zip(seq, seq[1:]) if a["payload"] == b["payload"])
    if len(ordered) >= 2:
        gaps = [(b["t"] - a["t"]).total_seconds() for a, b in zip(ordered, ordered[1:])]
        rep["intervalo_mediano_s"] = round(statistics.median(gaps), 3)
        rep["primeiro"], rep["ultimo"] = rc._fmt(ordered[0]["t"]), rc._fmt(ordered[-1]["t"])
    elif ordered:
        rep["primeiro"] = rep["ultimo"] = rc._fmt(ordered[0]["t"])
    return rep


# ============================================================================================ eventos anotados

def load_events(path: Path, year_hint: int | None = None) -> tuple[list[dict], list[str]]:
    """CSV `timestamp,evento[,nota]` (`#` = comentário) ou JSON (lista de objetos, ou {"eventos": [...]})."""
    text = rc._read_text(path)
    problems: list[str] = []
    if path.suffix.lower() == ".json" or text.lstrip().startswith(("[", "{")):
        obj = json.loads(text)
        rows = obj.get("eventos") or obj.get("events") or [] if isinstance(obj, dict) else obj
        rows = [dict(r) for r in rows if isinstance(r, dict)]
    else:
        body = "\n".join(ln for ln in text.splitlines() if ln.strip() and not ln.lstrip().startswith("#"))
        rows = [dict(r) for r in csv.DictReader(io.StringIO(body))] if body else []
    out = []
    for i, r in enumerate(rows, 1):
        g = {rc._norm(k).replace(" ", "_"): v for k, v in r.items() if k is not None}
        ts = rc.parse_ts(g.get("timestamp", g.get("hora", g.get("t"))), year_hint)
        ev = rc.sanitize(g.get("evento", g.get("event", "")) or "").strip()
        if ts is None or not ev:
            problems.append(f"evento {i}: hora ou nome ilegível")
            continue
        out.append({"i": i, "t": ts, "evento": ev, "nota": rc.sanitize(g.get("nota", g.get("note", "")) or "")})
    return out, problems


def _changes_in(frs: list[dict], lo: dt.datetime, hi: dt.datetime) -> tuple[int, int]:
    """(quadros, mudanças de payload) com lo <= t < hi. A mudança do 1º quadro da janela conta contra o último quadro ANTERIOR
    do mesmo tipo (senão uma mudança exatamente na fronteira do evento sumiria)."""
    timed = sorted((f for f in frs if f["t"] is not None), key=lambda f: (f["t"], f["n"]))
    sel = [f for f in timed if lo <= f["t"] < hi]
    prev = [f for f in timed if f["t"] < lo]
    seq = prev[-1:] + sel
    return len(sel), sum(1 for a, b in zip(seq, seq[1:]) if a["payload"] != b["payload"])


def correlate_events(frames: list[dict], events: list[dict], window: float) -> dict:
    """Para cada evento: por tipo FD, quadros e mudanças de payload nos `window` s antes e depois. SÓ contagem; sem inferir causa."""
    w = dt.timedelta(seconds=window)
    types = sorted({f["type"] for f in frames})
    by_type = {ty: [f for f in frames if f["type"] == ty] for ty in types}
    rows = []
    for ev in events:
        per = {}
        for ty in types:
            nb, cb = _changes_in(by_type[ty], ev["t"] - w, ev["t"])
            na, ca = _changes_in(by_type[ty], ev["t"], ev["t"] + w)
            per[_tkey(ty)] = {"quadros_antes": nb, "quadros_depois": na, "mudancas_antes": cb, "mudancas_depois": ca,
                              "apareceu_depois": nb == 0 and na > 0, "sumiu_depois": nb > 0 and na == 0}
        rows.append({"evento": ev["evento"], "hora": rc._fmt(ev["t"]), "tipos": per})
    resumo: dict = {}
    for name in sorted({r["evento"] for r in rows}):
        occ = [r for r in rows if r["evento"] == name]
        tipos = {}
        for ty in types:
            k = _tkey(ty)
            mais = sum(1 for r in occ if r["tipos"][k]["mudancas_depois"] > r["tipos"][k]["mudancas_antes"])
            tipos[k] = {"ocorrencias_com_mais_mudancas_depois": mais,
                        "ocorrencias_com_aparecimento": sum(1 for r in occ if r["tipos"][k]["apareceu_depois"])}
        resumo[name] = {"ocorrencias": len(occ), "tipos": tipos}
    return {"janela_s": window, "eventos": rows, "resumo_por_evento": resumo,
            "aviso": "contagem não é prova: exige repetições, inversão ao voltar ao estado inicial e mais de uma sessão; "
                     "nenhum significado é atribuído por esta ferramenta"}


# ============================================================================================ análise completa

def analyze(logcat: str | Path, events: str | Path | None = None, window: float = 5.0, year: int | None = None) -> dict:
    p = Path(logcat)
    text = rc._read_text(p)
    synthetic = rc.is_synthetic_text(text, p.name)
    evs: list[dict] = []
    problems: list[str] = []
    if events:
        # logcat -v time não traz ano: usa o das anotações quando elas trazem
        evs, problems = load_events(Path(events), year)
        if year is None:
            full = [e["t"].year for e in evs if e["t"].year > 1900]
            year = full[0] if full else None
        synthetic = synthetic or rc.is_synthetic_text(rc._read_text(Path(events)), Path(events).name)
    pf = parse_frames(text, year)
    frames = pf["frames"]
    # evento só com hora (ano 1900): ganha o dia do primeiro quadro com hora
    first_t = next((f["t"] for f in sorted((f for f in frames if f["t"] is not None), key=lambda f: f["t"])), None)
    for e in evs:
        if e["t"].year == 1900 and first_t is not None:
            e["t"] = e["t"].replace(year=first_t.year, month=first_t.month, day=first_t.day)
    by_type: dict[int, list[dict]] = defaultdict(list)
    for f in frames:
        by_type[f["type"]].append(f)
    for ty in WATCHLIST:
        by_type.setdefault(ty, [])
    tipos = {_tkey(ty): _type_report(ty, by_type[ty]) if by_type[ty] else
             {"tipo": _tkey(ty), "identificado": False, "significado": None, "classificacao": "não verificado",
              "origem_tipo": "lista de observação (sem semântica)", "quadros": 0}
             for ty in sorted(by_type)}
    unknown = [k for k, v in tipos.items() if not v["identificado"] and v["quadros"]]
    rep = {
        "simulated": synthetic,
        "aviso": "tipos desconhecidos: agrupados/contados/correlacionados; NENHUM significado atribuído (não verificado)",
        "entrada": {"arquivo": rc.sanitize(p.name), "tem_hora": pf["has_time"]},
        "estatisticas": dict(pf["stats"]),
        "tipos": tipos,
        "tipos_desconhecidos_presentes": unknown,
        "trip_conhecidos_presentes": [k for k, v in tipos.items() if v["identificado"] and v["quadros"]],
    }
    if events:
        if not pf["has_time"]:
            problems.append("log sem hora por linha: correlação com eventos impossível")
        else:
            rep["eventos"] = correlate_events(frames, evs, window)
        rep["eventos_problemas"] = problems
    return rep


def to_markdown(rep: dict) -> str:
    L = ["# Auditoria Raise FD desconhecidos (R5)", ""]
    if rep["simulated"]:
        L += ["> **SIMULADO** — fixture sintética: não é evidência do carro.", ""]
    L += ["> Todos os tipos desconhecidos: **não verificado**. Esta ferramenta só agrupa, conta e correlaciona.", "",
          "| tipo | origem | quadros | tamanhos | payloads distintos | mudanças | classificação |", "|---|---|---|---|---|---|---|"]
    for k, v in rep["tipos"].items():
        L.append(f"| {k} | {v['origem_tipo']} | {v['quadros']} | {v.get('tamanhos', '-')} | {v.get('payloads_distintos', '-')} "
                 f"| {v.get('mudancas_de_payload', '-')} | {v['classificacao']} |")
    L += ["", f"Estatísticas: `{rep['estatisticas']}`", ""]
    ev = rep.get("eventos")
    if ev:
        L += [f"## Correlação com eventos (janela ± {ev['janela_s']} s)", "", ev["aviso"], ""]
        for name, r in ev["resumo_por_evento"].items():
            L.append(f"- **{name}**: {r['ocorrencias']} ocorrência(s)")
            for k, t in r["tipos"].items():
                if t["ocorrencias_com_mais_mudancas_depois"] or t["ocorrencias_com_aparecimento"]:
                    L.append(f"  - {k}: mais mudanças depois em {t['ocorrencias_com_mais_mudancas_depois']}, "
                             f"aparecimento em {t['ocorrencias_com_aparecimento']}")
    return "\n".join(L) + "\n"


def default_out(log_path: str | Path) -> Path:
    stem = re.sub(r"[^A-Za-z0-9_.-]+", "_", Path(log_path).stem)[:60] or "log"
    return ROOT / "diagnostics" / "raise_unknown" / stem


def write_report(rep: dict, out_dir: str | Path, log_path: str | Path | None = None) -> dict:
    out = pathguard.check_output(out_dir, input_path=log_path)
    out.mkdir(parents=True, exist_ok=True)
    md, js = out / "raise_unknown.md", out / "raise_unknown.json"
    md.write_text(rc.scrub_strict(to_markdown(rep)), encoding="utf-8")
    js.write_text(json.dumps(rep, indent=2, ensure_ascii=False, default=str), encoding="utf-8")
    return {"md": str(md), "json": str(js)}
