"""Linha do tempo de campo do OBD (ELM327) e fixtures Raise a partir de logcats locais.

Uso (somente leitura de arquivos locais; nada toca a central):
    python tools/field_timeline.py diagnostics/session_20261206_101445 \
        --csv diagnostics/session_20261206_101445/elm_timeline.csv \
        --md docs/research/ELM_TIMELINE_20261206.md \
        --fixtures android/app/src/test/resources/raise/fd_frames_20261206.txt

- O CSV (por transação) fica junto dos logs, fora do Git.
- O relatório MD tem só estatísticas agregadas.
- As fixtures têm só os quadros FD 0x33-0x35 (sem PII) com tempo relativo.
"""
from __future__ import annotations

import argparse
import csv
import re
import statistics
import sys
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from pathlib import Path

LINE_RE = re.compile(r"^(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d)\.(\d{3}) ([VDIWEF])/([^(]+?)\s*\(\s*(\d+)\):\s?(.*)$")
RAW_RE = re.compile(r"^(\S+) (.+?) (\d+)ms '(.*)'$")
FD_RE = re.compile(r"distribution--1------((?:FD|2E)[0-9A-F]+)\s*$")

# classe da linha obdraw -> classe canônica
CLOCK_JUMP_FWD_S = 3600.0
CLASSES = ("DATA", "NO_DATA", "UNABLE", "SEARCHING", "STOPPED", "TIMEOUT", "OK", "OTHER", "EMPTY")


def classify(token: str, resp: str) -> str:
    r = resp.upper()
    if "SEARCHING" in r and "DATA" not in token:
        return "SEARCHING"
    if "STOPPED" in r:
        return "STOPPED"
    if token.startswith("NO"):
        return "NO_DATA"
    if token.startswith("UNABLE"):
        return "UNABLE"
    if token.startswith("TIMEOUT") or token.startswith("TO"):
        return "TIMEOUT"
    if token in CLASSES:
        return token
    return "OTHER"


@dataclass
class Event:
    t: float            # segundos desde 2026-01-01 (hora civil do log)
    kind: str           # tx | reinit | released | spp_closed | status | call | goc_crash
    cmd: str = ""
    cls: str = ""
    ms: int = 0
    detail: str = ""
    src: str = ""


@dataclass
class Report:
    events: list = field(default_factory=list)
    frames: list = field(default_factory=list)  # (t, hex)
    clock_anomalies: list = field(default_factory=list)  # (arquivo, t_anterior, t_novo): relógio alterado dentro do mesmo arquivo


def parse_time(m) -> float | None:
    mo, d, hh, mi, ss, ms = (int(x) for x in m.groups()[:6])
    if mo == 1 and d in (1, 2):
        return None  # relógio antes do NTP: descartado (não confiável)
    try:
        dt = datetime(2026, mo, d, hh, mi, ss, ms * 1000)
    except ValueError:
        return None
    return (dt - datetime(2026, 1, 1)).total_seconds()


def parse_files(paths: list[Path]) -> Report:
    rep = Report()
    seen: set = set()
    for p in paths:
        last_t = None
        with p.open("r", encoding="utf-8", errors="replace") as fh:
            for line in fh:
                m = LINE_RE.match(line.rstrip("\r\n"))
                if not m:
                    continue
                t = parse_time(m)
                if t is None:
                    continue
                # logcat é cronológico: recuo > 1 s ou salto > 1 h dentro do MESMO arquivo = relógio alterado (ordem não confiável)
                if last_t is not None and (t < last_t - 1.0 or t - last_t > CLOCK_JUMP_FWD_S):
                    rep.clock_anomalies.append((p.name, last_t, t))
                last_t = t
                tag, msg = m.group(8).strip(), m.group(10)
                key = (t, tag, msg)
                if key in seen:      # arquivos de captura se sobrepõem
                    continue
                seen.add(key)
                ev = None
                if tag == "308os.obdraw":
                    r = RAW_RE.match(msg)
                    if r:
                        tok = r.group(2).split()[0]
                        ev = Event(t, "tx", r.group(1), classify(tok, r.group(4)), int(r.group(3)), detail=r.group(4)[:60], src=p.name)
                elif tag == "308os.obd":
                    low = msg.lower()
                    if "reinit do adaptador" in low:
                        ev = Event(t, "reinit", detail=msg[:120], src=p.name)
                    elif "liberado" in low or "chamada" in low:
                        ev = Event(t, "released", detail=msg[:120], src=p.name)
                    elif "fechou o socket" in low:
                        ev = Event(t, "spp_closed", detail=msg[:120], src=p.name)
                    elif "status=" in msg:
                        st = re.search(r"status=([a-z_]+)", msg)
                        ev = Event(t, "status", cls=st.group(1) if st else "?", src=p.name)
                elif tag.startswith("nwdapp_SettingTableKey") and "key_bt_state" in msg:
                    v = re.search(r"value = (-?\d+)", msg)
                    ev = Event(t, "call", detail=v.group(1) if v else "?", src=p.name)
                elif tag == "DEBUG" and "gocsdk" in msg and ">>>" in msg:
                    ev = Event(t, "goc_crash", detail=msg[:120], src=p.name)
                elif tag == "CAN":
                    f = FD_RE.search(msg)
                    if f:
                        rep.frames.append((t, f.group(1)))
                if ev:
                    rep.events.append(ev)
    rep.events.sort(key=lambda e: e.t)
    rep.frames.sort()
    return rep


def blocks(events: list[Event], min_len: int = 3):
    """Blocos de perda: >= min_len transações de PID (01xx) seguidas sem DATA."""
    out, cur, since_ok, last_ok = [], [], 0, None
    for e in events:
        if e.kind != "tx" or not e.cmd.startswith("01"):
            if e.kind in ("reinit", "spp_closed", "call", "goc_crash", "released") and cur:
                cur.append(e)
            continue
        if e.cls == "DATA":
            if sum(1 for x in cur if x.kind == "tx") >= min_len:
                out.append((cur, since_ok, last_ok, e))
            cur, since_ok, last_ok = [], since_ok + 1, e
            continue
        if not cur:
            pass
        cur.append(e)
    return out


def summarize(rep: Report) -> str:
    tx = [e for e in rep.events if e.kind == "tx"]
    pid = [e for e in tx if e.cmd.startswith("01")]
    lines = ["# Linha do tempo ELM327 — campo 2026-12-06 (gerado por `tools/field_timeline.py`)", "",
             "Fonte: logcats locais de `diagnostics/session_20261206_101445/` (fora do Git). Só agregados aqui.", ""]
    lines.append(f"- Transações: {len(tx)} (PIDs 01xx: {len(pid)})")
    cnt = {c: sum(1 for e in tx if e.cls == c) for c in CLASSES}
    lines.append("- Por classe: " + ", ".join(f"{k}={v}" for k, v in cnt.items() if v))
    for c in ("DATA", "NO_DATA", "UNABLE", "TIMEOUT"):
        ms = [e.ms for e in pid if e.cls == c]
        if ms:
            lines.append(f"- Latência {c}: mediana {statistics.median(ms):.0f} ms, p90 {sorted(ms)[int(len(ms)*0.9)-1 if len(ms)>1 else 0]} ms, máx {max(ms)} ms (n={len(ms)})")
    kinds = {k: sum(1 for e in rep.events if e.kind == k) for k in ("reinit", "spp_closed", "released", "call", "goc_crash")}
    lines.append("- Eventos: " + ", ".join(f"{k}={v}" for k, v in kinds.items()))
    bl = blocks(rep.events)
    lines += ["", f"## Blocos de perda (≥3 PIDs seguidos sem DATA): {len(bl)}", "",
              "| início | duração s | PIDs sem DATA | classes | reinit no bloco | PID antes (último DATA) | s desde DATA anterior ao bloco anterior | 1º PID com DATA depois |",
              "|---|---|---|---|---|---|---|---|"]
    prev_end = None
    durs, gaps_between = [], []
    first_cmds = {}
    for cur, _n, last_ok, after in bl:
        txs = [x for x in cur if x.kind == "tx"]
        start, end = txs[0].t, after.t
        durs.append(end - start)
        if prev_end is not None:
            gaps_between.append(start - prev_end)
        cls = {}
        for x in txs:
            cls[x.cls] = cls.get(x.cls, 0) + 1
        nre = sum(1 for x in cur if x.kind == "reinit")
        first_cmds[txs[0].cmd] = first_cmds.get(txs[0].cmd, 0) + 1
        ts = (datetime(2026, 1, 1) + timedelta(seconds=start)).strftime("%m-%d %H:%M:%S")
        lines.append(f"| {ts} | {end-start:.1f} | {len(txs)} | {' '.join(f'{k}:{v}' for k,v in cls.items())} | {nre} | {last_ok.cmd if last_ok else '-'} | "
                     f"{(start - prev_end) if prev_end else 0:.0f} | {after.cmd} |")
        prev_end = end
    if durs:
        lines += ["", f"- Duração dos blocos: mediana {statistics.median(durs):.1f} s, máx {max(durs):.1f} s",
                  f"- Intervalo entre blocos (fim→início): " + (f"mediana {statistics.median(gaps_between):.0f} s, min {min(gaps_between):.0f} s, máx {max(gaps_between):.0f} s" if gaps_between else "n/a"),
                  f"- PID que abre o bloco: {first_cmds}"]
        if len(gaps_between) >= 3:
            cv = statistics.pstdev(gaps_between) / max(statistics.mean(gaps_between), 1e-9)
            lines.append(f"- Regularidade (CV dos intervalos): {cv:.2f} → {'periódico' if cv < 0.25 else 'não periódico'}")
    return "\n".join(lines) + "\n"


def write_csv(rep: Report, path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as fh:
        w = csv.writer(fh)
        w.writerow(["t_s", "kind", "cmd", "class", "ms", "detail", "src"])
        for e in rep.events:
            w.writerow([f"{e.t:.3f}", e.kind, e.cmd, e.cls, e.ms, e.detail, e.src])


def write_fixtures(rep: Report, path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    fr = [(t, h) for t, h in rep.frames if h.startswith("FD") and len(h) >= 6 and h[4:6] in ("33", "34", "35")]
    t0 = fr[0][0] if fr else 0
    with path.open("w", encoding="utf-8", newline="\n") as fh:
        fh.write("# Quadros Raise FD 0x33-0x35 reais (campo 2026-12-06), tempo relativo em ms. Sem PII.\n")
        for t, h in fr:
            fh.write(f"{int(round((t - t0) * 1000))}\t{h}\n")
    return len(fr)


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("session", type=Path)
    ap.add_argument("--csv", type=Path)
    ap.add_argument("--md", type=Path)
    ap.add_argument("--fixtures", type=Path)
    a = ap.parse_args(argv)
    files = sorted(a.session.rglob("*.txt"))
    rep = parse_files(files)
    md = summarize(rep)
    if a.csv:
        write_csv(rep, a.csv)
    if a.md:
        a.md.write_text(md, encoding="utf-8")
    if a.fixtures:
        print(f"fixtures: {write_fixtures(rep, a.fixtures)} quadros", file=sys.stderr)
    sys.stdout.reconfigure(encoding="utf-8")
    print(md)


if __name__ == "__main__":
    main()
