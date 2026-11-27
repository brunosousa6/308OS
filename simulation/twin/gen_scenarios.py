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


# =====================================================================================================
# Cenários de portas/aberturas, projeção e estacionamento (aditivos; os 5 acima ficam byte-idênticos).
# Convenções: OPEN = doors.* valid/True, CLOSED = valid/False, UNKNOWN = qualquer outra condição (stale, unavailable,
# no_data). Portas e luzes têm stale_ms 5000; sensores de estacionamento 2000; sinais rápidos usam o padrão (3000).
# SIMULADO: nenhum sinal de sensor/porta real do carro é presumido (layout abstrato).
# =====================================================================================================
D6 = ["front_left", "front_right", "rear_left", "rear_right", "trunk", "hood"]
LIGHTS3 = ["lights.headlights", "lights.turn_left", "lights.turn_right"]
BODY_SIGS = FAST + ["doors." + d for d in D6] + LIGHTS3 + ["steering_key"]
PARK = ["front_1", "front_2", "front_3", "front_4", "rear_1", "rear_2", "rear_3", "rear_4"]


def decl_body(ids):
    cat, out = catalog(), {}
    for i in ids:
        d = dict(cat[i])
        if i.startswith(("doors.", "lights.")):
            d["stale_ms"] = 5000
        elif i.startswith("parking."):
            d["stale_ms"] = 2000
        out[i] = d
    return out


def body_header(sid, desc, duration, ids, events, adjacent=()):
    h = header(sid, desc, duration, ["speed_kmh"], events, adjacent)
    h["signals"] = decl_body(ids)
    return h


def plan_value(changes, t, dflt=False):
    v = dflt
    for c, x in changes:
        if c <= t:
            v = x
    return v


def fast_events(t, spd, rev=False, rpm=None):
    rpm = rpm if rpm is not None else (850 if spd < 1 else round(1200 + spd * 30))
    return [ev(t, "acc_on", True), ev(t, "speed_kmh", spd), ev(t, "rpm", rpm), ev(t, "reverse", rev),
            ev(t, "instant_consumption_l100", state="unavailable") if spd <= 3 else ev(t, "instant_consumption_l100", r1(5 + spd * 0.08))]


def tri_events(t, signal, value):
    return ev(t, signal, state="unavailable") if value is None else ev(t, signal, value)


def body_events(duration, speed=lambda t: 0, rev=lambda t: False, rpm=None, doors=None, lights=None, silent_doors=(),
                silent_all=()):
    """Eventos a 1 Hz (rápidos + portas + luzes) e nos instantes de mudança fora da grade.
    `silent_*`: janelas [a, b] (grade) sem eventos de portas/luzes ou de TUDO (perda de comunicação)."""
    doors, lights = doors or {}, lights or {}
    plans = {("doors." + d): doors.get(d, []) for d in D6}
    plans.update({k: lights.get(k, []) for k in LIGHTS3})
    grid = set(range(1000, duration + 1, 1000))
    off = {c for ch in plans.values() for c, _ in ch}
    events = []
    for t in sorted(grid | off):
        gt = t in grid
        if gt and not any(a <= t <= b for a, b in silent_all):
            events += fast_events(t, speed(t), rev(t), None if rpm is None else rpm(t))
        if gt and (any(a <= t <= b for a, b in silent_doors) or any(a <= t <= b for a, b in silent_all)):
            continue
        for sid, ch in plans.items():
            events.append(tri_events(t, sid, plan_value(ch, t)))
    return events


def O(*names):
    """Mapa `body` esperado: nomes abertos = OPEN, demais portas = CLOSED."""
    return {("doors." + d): ("OPEN" if d in names else "CLOSED") for d in D6}


def U(**kw):
    """Todas as portas UNKNOWN, com exceções informadas (OPEN/CLOSED)."""
    out = {("doors." + d): "UNKNOWN" for d in D6}
    out.update({("doors." + k): v for k, v in kw.items()})
    return out


def VS(st, v=None, **k):
    return dict(status=st, value=v, **k)


def doorsig(open_names, age=None):
    """Sinais esperados das portas: valid/True nas abertas e valid/False nas demais (idade opcional)."""
    k = {"age_ms": age} if age is not None else {}
    return {"doors." + d: VS("valid", d in open_names, **k) for d in D6}


def door_single():
    ch = {"front_right": [(4000, True), (12000, False)]}
    doc = body_header("door_single", "SIMULADO: parado, uma porta (dianteira direita) abre aos 4 s e fecha aos 12 s; faróis ligados aos 2 s",
                      16000, BODY_SIGS, body_events(16000, doors=ch, lights={"lights.headlights": [(2000, True)]}))
    chk = [
        (500, {"doors.front_right": VS("no_data"), "doors.trunk": VS("no_data")}, None, None, U()),
        (1000, doorsig([], age=0), None, None, O()),
        (3000, {**doorsig([], age=0), "lights.headlights": VS("valid", True, age_ms=0)}, None, None, O()),
        (4000, {**doorsig(["front_right"], age=0), "speed_kmh": VS("valid", 0)}, None, None, O("front_right")),
        (4500, {"doors.front_right": VS("valid", True, age_ms=500)}, None, None, O("front_right")),
        (11000, doorsig(["front_right"], age=0), None, None, O("front_right")),
        (12000, doorsig([], age=0), None, None, O()),
        (16000, {**doorsig([]), "lights.headlights": VS("valid", True)}, None, None, O()),
    ]
    return doc, chk


def door_multiple():
    ch = {"front_left": [(3000, True), (9000, False)], "rear_right": [(5000, True), (11000, False)],
          "trunk": [(7000, True), (13000, False)]}
    doc = body_header("door_multiple", "SIMULADO: parado, várias aberturas sobrepostas (porta E, porta TD, tampa traseira) em tempos diferentes",
                      18000, BODY_SIGS, body_events(18000, doors=ch))
    chk = [
        (2000, doorsig([]), None, None, O()),
        (3000, doorsig(["front_left"]), None, None, O("front_left")),
        (6000, doorsig(["front_left", "rear_right"]), None, None, O("front_left", "rear_right")),
        (8000, doorsig(["front_left", "rear_right", "trunk"]), None, None, O("front_left", "rear_right", "trunk")),
        (10000, doorsig(["rear_right", "trunk"]), None, None, O("rear_right", "trunk")),
        (12000, doorsig(["trunk"]), None, None, O("trunk")),
        (14000, doorsig([]), None, None, O()),
    ]
    return doc, chk


def door_bounce():
    F = "doors.front_left"
    ch = {"front_left": [(3000, True), (3200, False), (3400, True), (3600, False), (3800, True), (4000, False), (8000, True), (8300, False)]}
    doc = body_header("door_bounce", "SIMULADO: porta E oscila (eventos brutos a cada 200 ms, sem debounce no twin); o debounce é do consumidor",
                      14000, BODY_SIGS, body_events(14000, doors=ch))
    chk = [
        (2500, {F: VS("valid", False, age_ms=500)}, None, None, O()),
        (3000, {F: VS("valid", True, age_ms=0)}, None, None, O("front_left")),
        (3100, {F: VS("valid", True, age_ms=100)}, None, None, O("front_left")),
        (3200, {F: VS("valid", False, age_ms=0)}, None, None, O()),
        (3300, {F: VS("valid", False, age_ms=100)}, None, None, O()),
        (3500, {F: VS("valid", True, age_ms=100)}, None, None, O("front_left")),
        (3700, {F: VS("valid", False, age_ms=100)}, None, None, O()),
        (3900, {F: VS("valid", True, age_ms=100)}, None, None, O("front_left")),
        (4000, {F: VS("valid", False, age_ms=0)}, None, None, O()),
        (8100, {F: VS("valid", True, age_ms=100)}, None, None, O("front_left")),
        (8300, {F: VS("valid", False, age_ms=0)}, None, None, O()),
        (14000, doorsig([]), None, None, O()),
    ]
    return doc, chk


def door_moving():
    P = [(0, 0), (3000, 0), (7000, 40), (11000, 40), (15000, 0), (20000, 0)]
    ch = {"front_left": [(6000, True), (12000, False)]}
    lt = {"lights.turn_left": [(5000, True), (8000, False)], "lights.turn_right": [(13000, True), (16000, False)]}
    doc = body_header("door_moving", "SIMULADO: porta E aberta COM o carro em movimento (6 s a 12 s, até 40 km/h); setas esquerda e direita",
                      20000, BODY_SIGS, body_events(20000, speed=lambda t: r1(interp(P, t)), doors=ch, lights=lt))
    chk = [
        (3000, {"speed_kmh": VS("valid", 0), **doorsig([])}, None, None, O()),
        (5000, {"speed_kmh": VS("valid", 20), "lights.turn_left": VS("valid", True, age_ms=0), "lights.turn_right": VS("valid", False)}, None, None, O()),
        (6000, {"speed_kmh": VS("valid", 30), **doorsig(["front_left"], age=0)}, None, None, O("front_left")),
        (9000, {"speed_kmh": VS("valid", 40), "doors.front_left": VS("valid", True), "lights.turn_left": VS("valid", False)}, None, None, O("front_left")),
        (12000, {"speed_kmh": VS("valid", 30), **doorsig([], age=0)}, None, None, O()),
        (14000, {"speed_kmh": VS("valid", 10), "lights.turn_right": VS("valid", True)}, None, None, O()),
        (17000, {"speed_kmh": VS("valid", 0), "lights.turn_right": VS("valid", False)}, None, None, O()),
    ]
    return doc, chk


def door_reverse():
    rev = lambda t: 4000 <= t < 12000
    ch = {"rear_right": [(6000, True), (10000, False)], "trunk": [(7000, True), (11000, False)]}
    doc = body_header("door_reverse", "SIMULADO: marcha à ré (4 s a 12 s) com porta TD e tampa traseira abertas durante a manobra",
                      16000, BODY_SIGS, body_events(16000, speed=lambda t: 2.5 if rev(t) else 0, rev=rev,
                                                     rpm=lambda t: 1000 if rev(t) else 850, doors=ch))
    chk = [
        (3000, {"reverse": VS("valid", False), **doorsig([])}, None, None, O()),
        (4000, {"reverse": VS("valid", True), "speed_kmh": VS("valid", 2.5)}, None, None, O()),
        (6000, {"reverse": VS("valid", True), **doorsig(["rear_right"])}, None, None, O("rear_right")),
        (8000, {"reverse": VS("valid", True), **doorsig(["rear_right", "trunk"])}, None, None, O("rear_right", "trunk")),
        (10500, {"reverse": VS("valid", True), **doorsig(["trunk"])}, None, None, O("trunk")),
        (12000, {"reverse": VS("valid", False), "speed_kmh": VS("valid", 0), **doorsig([])}, None, None, O()),
    ]
    return doc, chk


def door_stale():
    ch = {"front_left": [(3000, True)], "trunk": [(3000, None)]}
    # eventos de portas/luzes só até 3 s; a telemetria rápida continua válida até o fim
    doc = body_header("door_stale", "SIMULADO: evidência de portas some após 3 s (porta E aberta; tampa traseira indisponível); a telemetria rápida segue",
                      20000, BODY_SIGS, body_events(20000, doors=ch, silent_doors=[(4000, 20000)]))
    keep = dict(front_left="OPEN", front_right="CLOSED", rear_left="CLOSED", rear_right="CLOSED", hood="CLOSED")
    chk = [
        (2000, doorsig([], age=0), None, None, O()),
        (3000, {**doorsig(["front_left"], age=0), "doors.trunk": VS("unavailable")}, None, None, U(**keep)),
        (8000, {"doors.front_left": VS("valid", True, age_ms=5000), "doors.front_right": VS("valid", False, age_ms=5000),
                "doors.trunk": VS("unavailable"), "speed_kmh": VS("valid", 0, age_ms=0)}, None, None, U(**keep)),
        (8001, {"doors.front_left": VS("stale", True, age_ms=5001), "doors.front_right": VS("stale", False),
                "doors.hood": VS("stale", False), "doors.trunk": VS("unavailable"), "speed_kmh": VS("valid", 0, age_ms=1)}, None, None, U()),
        (19999, {"doors.front_left": VS("stale", True), "speed_kmh": VS("valid", 0, age_ms=999)}, None, None, U()),
    ]
    return doc, chk


def door_resume():
    ch = {"front_left": [(12000, True)]}
    # perda de comunicação total de 6 s a 11 s; a porta E abre durante o apagão e é vista ao retomar (12 s)
    doc = body_header("door_resume", "SIMULADO: perda de comunicação (6 s a 11 s), evidência vira stale e a retomada (12 s) já traz a porta E ABERTA",
                      20000, BODY_SIGS, body_events(20000, doors=ch, silent_all=[(6000, 11000)]))
    chk = [
        (5000, {**doorsig([], age=0), "speed_kmh": VS("valid", 0, age_ms=0)}, None, None, O()),
        (8000, {"speed_kmh": VS("valid", 0, age_ms=3000), "doors.front_left": VS("valid", False, age_ms=3000)}, None, None, O()),
        (8001, {"speed_kmh": VS("stale", 0, age_ms=3001), "rpm": VS("stale", 850), "doors.front_left": VS("valid", False, age_ms=3001)}, None, None, O()),
        (10000, {"doors.front_left": VS("valid", False, age_ms=5000)}, None, None, O()),
        (10001, {"doors.front_left": VS("stale", False, age_ms=5001), "doors.trunk": VS("stale", False)}, None, None, U()),
        (11999, {"speed_kmh": VS("stale", 0), "doors.front_left": VS("stale", False)}, None, None, U()),
        (12000, {**doorsig(["front_left"], age=0), "speed_kmh": VS("valid", 0, age_ms=0)}, None, None, O("front_left")),
        (20000, doorsig(["front_left"], age=0), None, None, O("front_left")),
    ]
    return doc, chk


def projection_external():
    ch = {"front_left": [(8000, True), (12000, False)]}
    adj = [{"t_ms": 2000, "channel": "media_volume", "value": 10}, {"t_ms": 3000, "channel": "projection", "value": "connecting"},
           {"t_ms": 5000, "channel": "projection", "value": "connected"}, {"t_ms": 9000, "channel": "media_volume", "value": 15},
           {"t_ms": 14000, "channel": "projection", "value": "disconnected"}]
    doc = body_header("projection_external", "SIMULADO: projeção externa conecta (3 s a 5 s) e desconecta (14 s); porta E abre/fecha (8 s a 12 s) com a projeção ativa",
                      18000, BODY_SIGS, body_events(18000, doors=ch), adj)
    chk = [
        (2500, doorsig([]), None, {"projection": None, "media_volume": 10}, O()),
        (4000, doorsig([]), None, {"projection": "connecting"}, O()),
        (6000, doorsig([]), None, {"projection": "connected", "media_volume": 10}, O()),
        (8000, doorsig(["front_left"], age=0), None, {"projection": "connected"}, O("front_left")),
        (9500, {"doors.front_left": VS("valid", True, age_ms=500)}, None, {"projection": "connected", "media_volume": 15}, O("front_left")),
        (13000, doorsig([]), None, {"projection": "connected"}, O()),
        (14000, doorsig([]), None, {"projection": "disconnected", "media_volume": 15}, O()),
    ]
    return doc, chk


def parking_partial():
    rev = lambda t: 3000 <= t < 14000
    lvl_c = lambda t: 0 if t < 4000 else 1 if t < 6000 else 2 if t < 8000 else 3 if t < 10000 else 4 if t < 12000 else 2 if t < 14000 else 0
    lvl_l = lambda t: 0 if t < 7000 else 1
    ids = ["speed_kmh", "rpm", "reverse", "acc_on", "instant_consumption_l100", "lights.headlights"] + ["parking." + p for p in PARK]
    events = []
    for t in range(1000, 16001, 1000):
        events += fast_events(t, 2.5 if rev(t) else 0, rev(t), 1000 if rev(t) else 850)
        events.append(ev(t, "lights.headlights", True))
        events.append(ev(t, "parking.rear_2", lvl_c(t)))
        events.append(ev(t, "parking.rear_1", lvl_l(t)))
        if 3000 <= t <= 6000:
            events.append(ev(t, "parking.rear_4", 1))          # depois some: vira stale (2000 ms)
        if t >= 3000:
            events.append(ev(t, "parking.front_2", state="unavailable"))   # fonte declara sem valor
        # parking.front_1 / front_right: nenhum evento -> no_data
    doc = body_header("parking_partial", "SIMULADO: ré (3 s a 14 s) com sensores traseiros por NÍVEL (0 a 4, sem metros); parcial: um setor stale, um indisponível, os demais sem dados",
                      16000, ids, events)
    chk = [
        (500, {"parking.rear_2": VS("no_data")}, None, None),
        (1000, {"parking.rear_2": VS("valid", 0), "parking.rear_1": VS("valid", 0), "parking.front_2": VS("no_data")}, None, None),
        (3500, {"parking.rear_2": VS("valid", 0, age_ms=500), "parking.rear_1": VS("valid", 0), "parking.rear_4": VS("valid", 1, age_ms=500),
                "parking.front_2": VS("unavailable"), "parking.front_1": VS("no_data"), "parking.front_4": VS("no_data"),
                "reverse": VS("valid", True)}, None, None),
        (5000, {"parking.rear_2": VS("valid", 1), "parking.rear_1": VS("valid", 0), "parking.rear_4": VS("valid", 1)}, None, None),
        (7000, {"parking.rear_2": VS("valid", 2), "parking.rear_1": VS("valid", 1), "parking.rear_4": VS("valid", 1, age_ms=1000)}, None, None),
        (8000, {"parking.rear_2": VS("valid", 3), "parking.rear_4": VS("valid", 1, age_ms=2000)}, None, None),
        (8001, {"parking.rear_2": VS("valid", 3), "parking.rear_4": VS("stale", 1, age_ms=2001), "parking.front_2": VS("unavailable")}, None, None),
        (11000, {"parking.rear_2": VS("valid", 4), "parking.rear_1": VS("valid", 1), "parking.rear_4": VS("stale", 1)}, None, None),
        (13000, {"parking.rear_2": VS("valid", 2), "reverse": VS("valid", True)}, None, None),
        (15000, {"parking.rear_2": VS("valid", 0), "reverse": VS("valid", False), "parking.front_1": VS("no_data")}, None, None),
    ]
    return doc, chk


BODY_FNS = (door_single, door_multiple, door_bounce, door_moving, door_reverse, door_stale, door_resume,
            projection_external, parking_partial)

# Vetores de paridade do consumo (km/L): MESMOS casos em tests/test_twin.py e tests JVM (Consumption/HeroMetrics).
# Números especiais JSON como string: "nan", "inf", "-inf". Limiares são do PROJETO (plausibilidade), não medidos.
CONSUMPTION = {
    "min_l100": 0.5, "stopped_kmh": 3.0,
    "km_per_l": [
        {"l100": 5, "kmpl": 20}, {"l100": 6.25, "kmpl": 16}, {"l100": 0.5, "kmpl": 200}, {"l100": 100, "kmpl": 1},
        {"l100": 0, "kmpl": None}, {"l100": 0.0, "kmpl": None}, {"l100": -1, "kmpl": None}, {"l100": -0.001, "kmpl": None},
        {"l100": "nan", "kmpl": None}, {"l100": "inf", "kmpl": None}, {"l100": "-inf", "kmpl": None}, {"l100": None, "kmpl": None},
        {"l100": 0.4999, "kmpl": None}, {"l100": 1e-12, "kmpl": None}, {"l100": 5e-324, "kmpl": None},
        {"l100": 5, "speed": 0, "kmpl": None}, {"l100": 5, "speed": 3, "kmpl": None}, {"l100": 5, "speed": 3.1, "kmpl": 20},
        {"l100": 5, "speed": 80, "kmpl": 20}, {"l100": 5, "speed": "nan", "kmpl": None}, {"l100": 5, "speed": -5, "kmpl": None},
    ],
    "avg": [
        {"km": 100, "l": 5, "kmpl": 20}, {"km": 250, "l": 20, "kmpl": 12.5}, {"km": 0, "l": 5, "kmpl": None},
        {"km": 100, "l": 0, "kmpl": None}, {"km": 100, "l": -5, "kmpl": None}, {"km": "nan", "l": 5, "kmpl": None},
        {"km": 100, "l": "inf", "kmpl": None}, {"km": 100, "l": 0.0001, "kmpl": None},
        {"km": None, "l": None, "avg_l100": 8, "kmpl": 12.5}, {"km": 0, "l": 0, "avg_l100": 8, "kmpl": 12.5},
        {"km": 100, "l": -5, "avg_l100": 8, "kmpl": 12.5}, {"km": 100, "l": 5, "avg_l100": 8, "kmpl": 20},
        {"km": None, "l": None, "avg_l100": 0, "kmpl": None}, {"km": None, "l": None, "avg_l100": -3, "kmpl": None},
        {"km": None, "l": None, "avg_l100": "nan", "kmpl": None}, {"kmpl": None},
    ],
}


def build() -> dict[str, str]:
    files, checks, rej = {}, [], {}
    for fn in (short_trip, highway, reverse, shutdown, invalid_data) + tuple(BODY_FNS):
        out = fn()
        doc, chk = out[0], out[1]
        if len(out) > 2:
            rej[doc["id"]] = out[2]
        files[f"scenarios/{doc['id']}.json"] = dumps(doc)
        for item in chk:
            t, sg, key, adj = item[:4]
            if doc["id"] == "short_trip":   # plano: VOL_UP aos 12 s, NEXT aos 14 s
                key = None if t < 12000 else "VOL_UP" if t < 14000 else "NEXT"
            else:
                key = None                  # sem eventos de volante aceitos
            c = {"scenario": doc["id"], "t_ms": t, "signals": sg, "steering_key": key}
            if adj is not None:
                c["adjacent"] = adj
            if len(item) > 4:
                c["body"] = item[4]         # tri-state OPEN/CLOSED/UNKNOWN (twin.door_state / TwinScenario.doorState)
            checks.append(c)
    exp = {"schema": "308os.twin-expected/1", "scenarios": sorted(k.split("/")[1][:-5] for k in files),
           "rejects": rej, "checks": checks}
    c = lambda o: json.dumps(o, ensure_ascii=False, separators=(",", ":"))
    lines = ["{", f'"schema":{c(exp["schema"])},', f'"scenarios":{c(exp["scenarios"])},', f'"rejects":{c(exp["rejects"])},',
             f'"consumption":{c(CONSUMPTION)},', '"checks":[']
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
