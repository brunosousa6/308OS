"""Gera os cenários do Digital Twin (SIMULADOS) e os checkpoints esperados (paridade Java/Python).

    python simulation/twin/gen_scenarios.py          # reescreve scenarios/*.json e expected.json
    python simulation/twin/gen_scenarios.py --check  # falha se os arquivos versionados divergirem (usado nos testes)

Os valores esperados vêm do PLANO daqui (o que o cenário pretende mostrar), NÃO da saída do motor —
assim os testes verificam o motor, não o comparam consigo mesmo. Tudo é sintético: nenhum dado do carro.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT))
from toolkit.twin import SCHEMA, catalog  # noqa: E402  (só o catálogo de unidades/faixas; não o motor)

OUT = Path(__file__).resolve().parent
FAST = ["speed_kmh", "rpm", "instant_consumption_l100", "reverse", "acc_on"]
SLOW = ["coolant_temp_c", "intake_temp_c", "outside_temp_c", "fuel_level_pct", "odometer_km",
        "doors.front_left", "doors.front_right", "doors.rear_left", "doors.rear_right", "doors.trunk", "doors.hood",
        "lights.headlights", "lights.illumination"]


def interp(pts, t):
    if t <= pts[0][0]:
        return float(pts[0][1])
    for (t0, v0), (t1, v1) in zip(pts, pts[1:]):
        if t <= t1:
            return v0 + (v1 - v0) * (t - t0) / (t1 - t0)
    return float(pts[-1][1])


def r1(x):
    v = round(x + 1e-9, 1)
    return int(v) if v == int(v) else v


def decls(ids):
    cat, out = catalog(), {}
    for i in ids:
        d = dict(cat[i])
        if i in SLOW:
            d["stale_ms"] = 10000
        out[i] = d
    return out


def ev(t, signal, value=None, **kw):
    e = {"t_ms": t, "signal": signal}
    if kw.get("state") == "unavailable":
        e["state"] = "unavailable"
    else:
        e["value"] = value
    for k in ("origin", "quality", "unit"):
        if k in kw:
            e[k] = kw[k]
    return e


def dumps(doc: dict) -> str:
    """JSON legível: cabeçalho indentado, um evento por linha."""
    c = lambda o: json.dumps(o, ensure_ascii=False, separators=(",", ":"))
    lines = ["{"]
    for k, v in doc.items():
        if k in ("events", "adjacent_events"):
            lines.append(f'"{k}":[')
            lines.append(",\n".join(c(e) for e in v))
            lines.append("],")
        elif k == "signals":
            lines.append('"signals":{')
            lines.append(",\n".join(f'{c(s)}:{c(d)}' for s, d in v.items()))
            lines.append("},")
        else:
            lines.append(f"{c(k)}:{c(v)},")
    lines[-1] = lines[-1].rstrip(",")
    lines.append("}")
    return "\n".join(lines) + "\n"


def header(sid, desc, duration, signals, events, adjacent=()):
    return {"schema": SCHEMA, "id": sid, "description": desc, "simulated": True, "origin": "simulated",
            "stale_timeout_ms": 3000, "duration_ms": duration, "signals": decls(signals),
            "events": events, "adjacent_events": list(adjacent)}


ALL = FAST + SLOW + ["steering_key"]


def slow_values(t, **over):
    base = {"coolant_temp_c": 90.0, "intake_temp_c": 29.0, "outside_temp_c": 24.5, "fuel_level_pct": 62.0,
            "odometer_km": 87432.0, "lights.headlights": False, "lights.illumination": False}
    for d in ("front_left", "front_right", "rear_left", "rear_right", "trunk", "hood"):
        base["doors." + d] = False
    base.update(over)
    return base


# ------------------------------------------------------------------------------------ short_trip
def short_trip():
    up = list(range(1000, 26001, 1000)) + list(range(40000, 47001, 1000))
    A = [(0, 0), (8000, 0), (10000, 15), (12000, 32), (14000, 45), (17000, 50), (20000, 48), (22000, 25), (24000, 5), (25000, 0), (26000, 0)]
    B = [(40000, 30), (44000, 55), (47000, 50)]
    odo = {1000: 87432.0, 6000: 87432.0, 11000: 87432.0, 16000: 87432.2, 21000: 87432.5, 26000: 87432.7, 40000: 87432.7, 45000: 87433.0}
    fuel = lambda t: 62.0 if t < 21000 else (61.9 if t < 40000 else 61.8)
    events = []
    for t in sorted(set(up) | {12000, 14000}):
        if t in up:
            spd = r1(interp(A if t < 30000 else B, t))
            events.append(ev(t, "acc_on", True))
            events.append(ev(t, "speed_kmh", spd))
            rpm = 0 if t < 3000 else 250 if t < 4000 and t == 3000 else 850 if spd < 1 else round(1200 + spd * 30)
            events.append(ev(t, "rpm", rpm))
            events.append(ev(t, "reverse", False))
            events.append(ev(t, "instant_consumption_l100", state="unavailable") if spd <= 3
                          else ev(t, "instant_consumption_l100", r1(5 + spd * 0.08)))
            if t in odo:
                # porta do motorista aberta com o carro PARADO (1 s a 7 s): alimenta o callout do Shell sem alerta crítico
                over = {"doors.front_left": True} if t <= 6000 else {}
                sv = slow_values(t, coolant_temp_c=r1(38 + 0.6 * (t - 1000) / 1000), fuel_level_pct=fuel(t), odometer_km=odo[t], **over)
                for k in SLOW:
                    events.append(ev(t, k, sv[k]))
        if t == 7000:
            events.append(ev(t, "doors.front_left", False))     # fecha a porta (evento fora da grade de 5 s)
        if t == 12000:
            events.append(ev(t, "steering_key", "VOL_UP"))
        if t == 14000:
            events.append(ev(t, "steering_key", "NEXT"))
    adj = [{"t_ms": 2000, "channel": "media_volume", "value": 12}, {"t_ms": 5000, "channel": "projection", "value": "connecting"},
           {"t_ms": 7000, "channel": "projection", "value": "connected"}, {"t_ms": 13000, "channel": "media_volume", "value": 15},
           {"t_ms": 28000, "channel": "projection", "value": "disconnected"}, {"t_ms": 41000, "channel": "projection", "value": "connected"}]
    # ordena eventos por t mantendo a ordem relativa (estável)
    events.sort(key=lambda e: e["t_ms"])
    doc = header("short_trip", "SIMULADO: partida, movimento, parada, perda de comunicação (13 s) e retomada", 48000, ALL, events, adj)
    S = lambda st, v=None, **k: dict(status=st, value=v, **k)
    chk = [
        (500, {"speed_kmh": S("no_data"), "rpm": S("no_data"), "doors.trunk": S("no_data")}, None, {"media_volume": None, "projection": None}),
        (1000, {"speed_kmh": S("valid", 0), "rpm": S("valid", 0), "instant_consumption_l100": S("unavailable"), "acc_on": S("valid", True),
                "coolant_temp_c": S("valid", 38)}, None, None),
        (3500, {"rpm": S("valid", 250, age_ms=500), "speed_kmh": S("valid", 0), "doors.front_left": S("valid", True), "doors.trunk": S("valid", False)}, None, None),
        (6500, {"doors.front_left": S("valid", True, age_ms=500), "speed_kmh": S("valid", 0)}, None, None),
        (7000, {"doors.front_left": S("valid", False, age_ms=0), "doors.rear_left": S("valid", False)}, None, None),
        (6000, {"rpm": S("valid", 850)}, None, {"media_volume": 12, "projection": "connecting"}),
        (14000, {"speed_kmh": S("valid", 45), "rpm": S("valid", 2550), "instant_consumption_l100": S("valid", 8.6)}, "NEXT", {"media_volume": 15}),
        (26000, {"speed_kmh": S("valid", 0), "rpm": S("valid", 850), "odometer_km": S("valid", 87432.7)}, "NEXT", None),
        (29000, {"speed_kmh": S("valid", 0, age_ms=3000)}, None, None),
        (29001, {"speed_kmh": S("stale", 0, age_ms=3001), "rpm": S("stale", 850), "acc_on": S("stale", True), "doors.trunk": S("valid", False)}, None, {"projection": "disconnected"}),
        (36000, {"doors.trunk": S("valid", False, age_ms=10000), "coolant_temp_c": S("valid", 53)}, None, None),
        (36001, {"doors.trunk": S("stale", False, age_ms=10001), "coolant_temp_c": S("stale", 53)}, None, None),
        (39999, {"speed_kmh": S("stale", 0), "fuel_level_pct": S("stale", 61.9)}, None, {"projection": "disconnected"}),
        (40000, {"speed_kmh": S("valid", 30, age_ms=0), "doors.trunk": S("valid", False, age_ms=0), "fuel_level_pct": S("valid", 61.8)}, None, {"projection": "disconnected"}),
        (41500, {"speed_kmh": S("valid", 36.3, age_ms=500), "rpm": S("valid", 2289)}, None, {"projection": "connected"}),
        (47500, {"speed_kmh": S("valid", 50, age_ms=500)}, "NEXT", None),
    ]
    return doc, chk


# ------------------------------------------------------------------------------------- highway
def highway():
    P = [(1000, 100), (8000, 118), (15000, 112), (22000, 120), (30000, 110)]
    events = []
    for t in range(1000, 30001, 1000):
        spd = r1(interp(P, t))
        events += [ev(t, "acc_on", True), ev(t, "speed_kmh", spd), ev(t, "rpm", round(spd * 26)),
                   ev(t, "instant_consumption_l100", r1(5 + (spd - 90) * 0.04)), ev(t, "reverse", False)]
        if t % 5000 == 1000:
            sv = slow_values(t, coolant_temp_c=90, outside_temp_c=18.0, fuel_level_pct=r1(60 - (t - 1000) / 1000 * 0.1),
                             odometer_km=r1(87500 + (t - 1000) / 1000 * 0.03), **{"lights.headlights": True})
            events += [ev(t, k, sv[k]) for k in SLOW]
    doc = header("highway", "SIMULADO: rodovia a ~110-120 km/h, faróis ligados, link estável", 30000, ALL, events)
    S = lambda st, v=None, **k: dict(status=st, value=v, **k)
    chk = [
        (500, {"speed_kmh": S("no_data")}, None, None),
        (8000, {"speed_kmh": S("valid", 118), "rpm": S("valid", 3068), "lights.headlights": S("valid", True, age_ms=2000), "coolant_temp_c": S("valid", 90)}, None, None),
        (15000, {"speed_kmh": S("valid", 112), "instant_consumption_l100": S("valid", 5.9)}, None, None),
        (30000, {"speed_kmh": S("valid", 110, age_ms=0), "reverse": S("valid", False)}, None, None),
    ]
    return doc, chk


# -------------------------------------------------------------------------------------- reverse
def reverse():
    events = []
    for t in range(1000, 20001, 1000):
        rev = 4000 <= t < 14000
        spd = 2.5 if rev else 0
        events += [ev(t, "acc_on", True), ev(t, "speed_kmh", spd), ev(t, "rpm", 1000 if rev else 850),
                   ev(t, "instant_consumption_l100", state="unavailable"), ev(t, "reverse", rev)]
        if t % 5000 == 1000:
            sv = slow_values(t, coolant_temp_c=85)
            events += [ev(t, k, sv[k]) for k in SLOW]
    doc = header("reverse", "SIMULADO: manobra de ré (4 s a 14 s) com velocidade baixa", 20000, ALL, events)
    S = lambda st, v=None, **k: dict(status=st, value=v, **k)
    chk = [
        (2000, {"reverse": S("valid", False), "speed_kmh": S("valid", 0), "rpm": S("valid", 850)}, None, None),
        (4000, {"reverse": S("valid", True), "speed_kmh": S("valid", 2.5), "rpm": S("valid", 1000)}, None, None),
        (13999, {"reverse": S("valid", True, age_ms=999)}, None, None),
        (14000, {"reverse": S("valid", False, age_ms=0), "speed_kmh": S("valid", 0)}, None, None),
        (20000, {"instant_consumption_l100": S("unavailable")}, None, None),
    ]
    return doc, chk


# ------------------------------------------------------------------------------------- shutdown
def shutdown():
    P = [(1000, 0), (3000, 40), (6000, 60), (8000, 0)]
    events = []
    for t in range(1000, 20001, 1000):
        if t <= 7000:
            spd = r1(interp(P, t))
            events += [ev(t, "acc_on", True), ev(t, "speed_kmh", spd), ev(t, "rpm", 850 if spd < 1 else round(1200 + spd * 30)),
                       ev(t, "instant_consumption_l100", state="unavailable") if spd <= 3 else ev(t, "instant_consumption_l100", r1(5 + spd * 0.08)),
                       ev(t, "reverse", False)]
        elif t == 8000:   # ACC off: valores ZERO válidos (motor parado), ainda lidos
            events += [ev(t, "acc_on", False), ev(t, "speed_kmh", 0), ev(t, "rpm", 0),
                       ev(t, "instant_consumption_l100", state="unavailable"), ev(t, "reverse", False)]
        else:             # ECU do motor sem valor: indisponível declarado pela fonte (≠ zero, ≠ stale)
            events += [ev(t, "acc_on", False), ev(t, "speed_kmh", state="unavailable"), ev(t, "rpm", state="unavailable"),
                       ev(t, "instant_consumption_l100", state="unavailable"), ev(t, "reverse", state="unavailable")]
        if t % 5000 == 1000:
            sv = slow_values(t, coolant_temp_c=r1(70 - (t - 1000) / 1000), **({"doors.trunk": True} if t >= 11000 else {}))
            events += [ev(t, k, sv[k]) for k in SLOW]
    doc = header("shutdown", "SIMULADO: desligamento (ACC off aos 8 s), motor sem valor depois, porta-malas aberto", 20000, ALL, events)
    S = lambda st, v=None, **k: dict(status=st, value=v, **k)
    chk = [
        (7000, {"acc_on": S("valid", True), "speed_kmh": S("valid", 30), "rpm": S("valid", 2100), "instant_consumption_l100": S("valid", 7.4)}, None, None),
        (8000, {"acc_on": S("valid", False), "rpm": S("valid", 0), "speed_kmh": S("valid", 0)}, None, None),
        (8500, {"rpm": S("valid", 0, age_ms=500), "speed_kmh": S("valid", 0)}, None, None),
        (9000, {"speed_kmh": S("unavailable"), "rpm": S("unavailable"), "reverse": S("unavailable"), "acc_on": S("valid", False)}, None, None),
        (11000, {"doors.trunk": S("valid", True, age_ms=0)}, None, None),
        (19999, {"speed_kmh": S("unavailable"), "acc_on": S("valid", False)}, None, None),
    ]
    return doc, chk


# --------------------------------------------------------------------------------- invalid_data
def invalid_data():
    plan = [
        ({"t_ms": 1000, "signal": "speed_kmh", "value": 0}, None),
        ({"t_ms": 1000, "signal": "rpm", "value": 800}, None),
        ({"t_ms": 2000, "signal": "speed_kmh", "value": 300}, "out_of_range"),
        ({"t_ms": 2000, "signal": "speed_kmh", "value": "fast"}, "bad_type"),
        ({"t_ms": 2000, "signal": "speed_kmh", "value": True}, "bad_type"),
        ({"t_ms": 3000, "signal": "speed_kmh", "value": 40}, None),
        ({"t_ms": 2500, "signal": "speed_kmh", "value": 50}, "out_of_order"),
        ({"t_ms": 3000, "signal": "vin", "value": "X"}, "unknown_signal"),
        ({"t_ms": 3100, "signal": "speed_kmh", "unit": "mph", "value": 10}, "bad_unit"),
        ({"t_ms": 3100, "signal": "speed_kmh", "origin": "carplay", "value": 10}, "bad_origin"),
        ({"t_ms": 3100, "signal": "speed_kmh", "quality": "great", "value": 10}, "bad_quality"),
        ({"t_ms": -5, "signal": "speed_kmh", "value": 10}, "bad_t"),
        ({"t_ms": 4000.5, "signal": "speed_kmh", "value": 10}, "bad_t"),
        ("garbage", "bad_event"),
        ({"t_ms": 3200, "value": 1}, "bad_event"),
        ({"t_ms": 3300, "signal": "speed_kmh", "state": "unavailable", "value": 12}, "bad_state"),
        ({"t_ms": 3300, "signal": "speed_kmh", "state": "weird"}, "bad_state"),
        ({"t_ms": 100, "signal": "speed_kmh", "value": 999}, "out_of_range"),                    # 2 violações: faixa vence ordem
        ({"t_ms": 3400, "signal": "speed_kmh", "unit": "mph", "value": 999}, "bad_unit"),         # 2 violações: unidade vence faixa
        ({"t_ms": 10, "signal": "speed_kmh", "state": "weird"}, "bad_state"),                     # 2 violações: estado vence ordem
        ({"t_ms": 3400, "signal": "rpm", "value": None}, "bad_type"),
        ({"t_ms": 3500, "signal": "rpm", "value": 1200}, None),
        ({"t_ms": 3600, "signal": "doors.trunk", "value": 1}, "bad_type"),
        ({"t_ms": 3600, "signal": "reverse", "value": "true"}, "bad_type"),
        ({"t_ms": 3600, "signal": "steering_key", "value": "SHOUT"}, "out_of_range"),
        ({"t_ms": 4000, "signal": "speed_kmh", "value": 41}, None),
        ({"t_ms": 4200, "signal": "rpm", "state": "unavailable"}, None),
    ]
    adj_plan = [
        ({"t_ms": 2000, "channel": "media_volume", "value": 12}, None),
        ({"t_ms": 2500, "channel": "media_volume", "value": 140}, "out_of_range"),
        ({"t_ms": 3000, "channel": "projection", "value": "paired"}, "out_of_range"),
        ({"t_ms": 3000, "channel": "bluetooth", "value": 1}, "unknown_signal"),
        ({"t_ms": 1000, "channel": "projection", "value": "connected"}, "out_of_order"),
        ({"t_ms": 3500, "channel": "projection", "value": "connected"}, None),
    ]
    events = [p[0] for p in plan]
    adjacent = [p[0] for p in adj_plan]
    doc = header("invalid_data", "SIMULADO: eventos inválidos (faixa, tipo, unidade, ordem) que devem ser REJEITADOS e registrados",
                 5000, ["speed_kmh", "rpm", "doors.trunk", "reverse", "steering_key"], events, adjacent)
    rejects = [{"list": "events", "index": i, "reason": r} for i, (_, r) in enumerate(plan) if r]
    rejects += [{"list": "adjacent_events", "index": i, "reason": r} for i, (_, r) in enumerate(adj_plan) if r]
    S = lambda st, v=None, **k: dict(status=st, value=v, **k)
    chk = [
        (3500, {"speed_kmh": S("valid", 40), "rpm": S("valid", 1200), "doors.trunk": S("no_data"), "reverse": S("no_data")}, None, {"media_volume": 12, "projection": "connected"}),
        (5000, {"speed_kmh": S("valid", 41, age_ms=1000), "rpm": S("unavailable")}, None, None),
    ]
    return doc, chk, rejects


def build() -> dict[str, str]:
    files, checks, rej = {}, [], {}
    for fn in (short_trip, highway, reverse, shutdown, invalid_data):
        out = fn()
        doc, chk = out[0], out[1]
        if len(out) > 2:
            rej[doc["id"]] = out[2]
        files[f"scenarios/{doc['id']}.json"] = dumps(doc)
        for t, sg, key, adj in chk:
            if doc["id"] == "short_trip":   # plano: VOL_UP aos 12 s, NEXT aos 14 s
                key = None if t < 12000 else "VOL_UP" if t < 14000 else "NEXT"
            else:
                key = None                  # sem eventos de volante aceitos
            c = {"scenario": doc["id"], "t_ms": t, "signals": sg, "steering_key": key}
            if adj is not None:
                c["adjacent"] = adj
            checks.append(c)
    exp = {"schema": "308os.twin-expected/1", "scenarios": sorted(k.split("/")[1][:-5] for k in files),
           "rejects": rej, "checks": checks}
    c = lambda o: json.dumps(o, ensure_ascii=False, separators=(",", ":"))
    lines = ["{", f'"schema":{c(exp["schema"])},', f'"scenarios":{c(exp["scenarios"])},', f'"rejects":{c(exp["rejects"])},', '"checks":[']
    lines.append(",\n".join(c(x) for x in exp["checks"]))
    lines += ["]", "}"]
    files["expected.json"] = "\n".join(lines) + "\n"
    return files


def main() -> int:
    files = build()
    if "--check" in sys.argv:
        bad = [n for n, t in files.items() if (OUT / n).read_text(encoding="utf-8").replace("\r\n", "\n") != t]
        print("divergentes:", bad or "nenhum")
        return 1 if bad else 0
    (OUT / "scenarios").mkdir(exist_ok=True)
    for n, t in files.items():
        with open(OUT / n, "w", encoding="utf-8", newline="\n") as f:
            f.write(t)
    print("gerados:", ", ".join(sorted(files)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
