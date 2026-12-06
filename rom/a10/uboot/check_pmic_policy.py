#!/usr/bin/env python3
"""Confere a politica de PMIC (AXP221) de um .config do U-Boot contra a leitura VIVA da central (somente leitura, stdlib).

Modelo (board/sunxi/board.c do U-Boot v2026.10, commit 5508406): o SPL chama axp_set_<rail>(CONFIG_AXP_<RAIL>_VOLT) apenas
quando o simbolo existe no .config ("ausente" = nao toca); valor 0 = DESLIGA o regulador (clrbits no enable); valor > 0 liga e
programa. Atencao a agrupamento do board.c: DLDO1 cobre DLDO1+DLDO2, DLDO3 cobre DLDO3+DLDO4, ELDO1 cobre ELDO1+ELDO2+ELDO3.
Valor negativo SEM o patch experimental (patches/experimental/0001-...) vira "mvolt < min" -> programa o minimo e LIGA o trilho.

Saida: exit 0 = sem risco; 2 = ha trilho que seria desligado/alterado/ligado; 3 = leitura viva ausente/ilegivel (nao verificavel);
4 = .config ilegivel. Nada aqui escreve em dispositivo.
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

RAILS = ["dcdc1", "dcdc2", "dcdc3", "dcdc4", "dcdc5", "aldo1", "aldo2", "aldo3",
         "dldo1", "dldo2", "dldo3", "dldo4", "eldo1", "eldo2", "eldo3"]
# trilho -> simbolo que guarda a chamada no board.c
GUARD = {"dldo2": "dldo1", "dldo4": "dldo3", "eldo2": "eldo1", "eldo3": "eldo1"}
LIVE_RE = re.compile(r"^/sys/class/regulator/regulator\.\d+\s+axp22_(\w+)\s+(\d+)\s+(enabled|disabled)\s*$")
CFG_RE = re.compile(r"^CONFIG_AXP_([A-Z0-9]+)_VOLT=(-?\d+)\s*$")


def parse_config(text: str) -> dict[str, int]:
    out: dict[str, int] = {}
    for line in text.splitlines():
        m = CFG_RE.match(line.strip())
        if m and m.group(1).lower() in RAILS:
            out[m.group(1).lower()] = int(m.group(2))
    return out


def parse_live(text: str) -> dict[str, tuple[int, bool]]:
    """rail -> (microvolts, enabled). Le a secao '===== regulators' de hw_a10_readonly.txt (ou um arquivo so com as linhas)."""
    out: dict[str, tuple[int, bool]] = {}
    for line in text.splitlines():
        m = LIVE_RE.match(line.strip())
        if m:
            out[m.group(1)] = (int(m.group(2)), m.group(3) == "enabled")
    return out


def effective_calls(cfg: dict[str, int]) -> dict[str, int | None]:
    """Valor passado a axp_set_* por trilho (None = SPL nao chama). Segue o agrupamento do board.c."""
    calls: dict[str, int | None] = {}
    for r in RAILS:
        g = GUARD.get(r, r)
        calls[r] = cfg.get(r) if g in cfg and r in cfg else None
    return calls


def evaluate(cfg: dict[str, int], live: dict[str, tuple[int, bool]], notouch_patch: bool = False) -> list[dict]:
    rows = []
    for r, v in effective_calls(cfg).items():
        lv = live.get(r)
        row = {"rail": r, "config_mv": v, "live_uv": lv[0] if lv else None, "live_on": lv[1] if lv else None,
               "verdict": "", "risk": False, "unverifiable": False}
        if lv is None:
            row.update(verdict="SEM LEITURA VIVA", unverifiable=True)
        elif v is None:
            row["verdict"] = "AVISO: nao tocado (estado depende da cadeia anterior)" if lv[1] else "nao tocado"
        elif v < 0:
            if notouch_patch:
                row["verdict"] = "nao tocado (patch experimental -1)"
            else:
                row.update(verdict="RISCO: valor negativo sem patch -> programa o minimo e LIGA", risk=True)
        elif v == 0:
            if lv[1]:
                row.update(verdict="RISCO: DESLIGA trilho ligado ao vivo", risk=True)
            else:
                row["verdict"] = "ok: ja desligado ao vivo"
        else:
            if not lv[1]:
                row.update(verdict="RISCO: LIGA trilho desligado ao vivo", risk=True)
            elif v * 1000 != lv[0]:
                row.update(verdict=f"RISCO: ALTERA {lv[0] / 1000:g} mV -> {v} mV", risk=True)
            else:
                row["verdict"] = "ok: igual ao vivo"
        rows.append(row)
    return rows


def render(rows: list[dict]) -> str:
    lines = [f"{'trilho':7} {'config(mV)':>10} {'vivo(mV)':>9} {'vivo':>8}  veredito"]
    for r in rows:
        cm = "-" if r["config_mv"] is None else str(r["config_mv"])
        lm = "-" if r["live_uv"] is None else f"{r['live_uv'] / 1000:g}"
        st = "-" if r["live_on"] is None else ("ligado" if r["live_on"] else "desl.")
        lines.append(f"{r['rail']:7} {cm:>10} {lm:>9} {st:>8}  {r['verdict']}")
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("config", help=".config ou effective_config.txt do U-Boot")
    ap.add_argument("--live", required=True, help="hw_a10_readonly.txt (ou arquivo com as linhas de /sys/class/regulator)")
    ap.add_argument("--notouch-patch", action="store_true", help="o patch experimental 'negativo = nao tocar' esta aplicado")
    ap.add_argument("--out", help="grava o relatorio tambem neste arquivo")
    a = ap.parse_args(argv)
    try:
        cfg = parse_config(Path(a.config).read_text(encoding="utf-8", errors="replace"))
    except OSError as e:
        print(f"ERRO: .config ilegivel: {e}", file=sys.stderr)
        return 4
    if not cfg:
        print("ERRO: nenhum CONFIG_AXP_*_VOLT no arquivo", file=sys.stderr)
        return 4
    try:
        live = parse_live(Path(a.live).read_text(encoding="utf-8", errors="replace"))
    except OSError as e:
        print(f"NAO VERIFICAVEL: leitura viva ausente: {e}", file=sys.stderr)
        return 3
    rows = evaluate(cfg, live, a.notouch_patch)
    rep = render(rows)
    nrisk = sum(r["risk"] for r in rows)
    unv = [r["rail"] for r in rows if r["unverifiable"]]
    if not live or unv:
        rc = 3
        rep += f"\nNAO VERIFICAVEL: sem leitura viva para {', '.join(unv) or 'todos'}"
    elif nrisk:
        rc = 2
        rep += f"\nRESULTADO: {nrisk} trilho(s) em risco. NAO GRAVAR (PMIC nao validado)."
    else:
        rc = 0
        rep += "\nRESULTADO: sem divergencia contra a leitura viva (isso nao valida o PMIC como um todo)."
    print(rep)
    if a.out:
        Path(a.out).write_text(rep + "\n", encoding="utf-8")
    return rc


if __name__ == "__main__":
    sys.exit(main())
