"""308 Vehicle API (Python) — provedores conforme vehicle-api/vehicle_api.json.

SimulatedProvider: ciclo de condução sintético e determinístico (mesmo modelo do app Android).
Obd2Provider: decodificação de respostas ELM327 para PIDs padrão SAE J1979 (sem conexão física nesta fase).
NwdProvider: bloqueado — protocolo desconhecido.
Digital Twin (replay SIMULADO de cenários JSON, mesmo contrato): toolkit/twin.py (TwinProvider) — formato em docs/architecture/VEHICLE_API.md.
"""
from __future__ import annotations

import json
import math
import time
from pathlib import Path

CONTRACT = json.loads((Path(__file__).resolve().parent.parent / "vehicle-api" / "vehicle_api.json").read_text(encoding="utf-8"))
SIGNAL_IDS = [s["id"] for s in CONTRACT["signals"]]
TANK_L = 53.0   # capacidade nominal do 308 T9 a gasolina (ajustável) — valor de configuração, não lido do carro


class SimulatedProvider:
    """Ciclo: aquecimento parado → urbano → estrada → urbano, período de 240 s."""
    source = "simulated"

    def __init__(self, t0: float | None = None) -> None:
        self.t0 = time.time() if t0 is None else t0
        self.trip_km = 0.0
        self.fuel_used_l = 0.0
        self.last_t = 0.0

    @staticmethod
    def _speed(t: float) -> float:
        c = t % 240
        if c < 20:
            return 0.0
        if c < 90:
            return max(0.0, 35 + 20 * math.sin((c - 20) / 7))
        if c < 180:
            return 95 + 8 * math.sin(c / 11)
        return max(0.0, 40 * math.sin((c - 180) / 9.5) + 20)

    def snapshot(self, now: float | None = None) -> dict:
        t = (time.time() if now is None else now) - self.t0
        v = self._speed(t)
        dt = max(0.0, t - self.last_t)
        self.last_t = t
        gear_ratios = [(0, "N"), (15, "1"), (30, "2"), (50, "3"), (70, "4"), (90, "5"), (999, "6")]
        gear = "N" if v < 1 else next(g for lim, g in gear_ratios[1:] if v < lim)
        rpm = 800.0 if v < 1 else min(6200.0, 1200 + v * {"1": 95, "2": 60, "3": 42, "4": 32, "5": 26, "6": 22}[gear])
        load = 18 if v < 1 else min(90, 25 + (v / 4) + 10 * math.sin(t / 3))
        maf = rpm * load / 1000 * 0.09   # g/s (~12 g/s a 3000 rpm, 45 % de carga)
        inst_lh = maf / 14.7 / 740 * 3600   # L/h (gasolina ~740 g/L)
        self.trip_km += v * dt / 3600
        self.fuel_used_l += inst_lh * dt / 3600
        inst_l100 = (inst_lh / v * 100) if v > 3 else None
        avg = (self.fuel_used_l / self.trip_km * 100) if self.trip_km > 0.2 else 6.8
        fuel_pct = max(0.0, 62.0 - self.fuel_used_l / TANK_L * 100)
        coolant = min(90.0, 25 + t * 0.6)
        snap = {
            "timestamp_ms": int((self.t0 + t) * 1000), "source": self.source, "simulated": True,
            "speed_kmh": round(v, 1), "rpm": round(rpm), "coolant_temp_c": round(coolant, 1), "intake_temp_c": 31.0,
            "outside_temp_c": 24.5, "engine_load_pct": round(load, 1), "throttle_pct": round(min(100, load * 0.8), 1),
            "fuel_level_pct": round(fuel_pct, 1), "battery_v": 14.1 if rpm > 0 else 12.4, "maf_gs": round(maf, 2),
            "instant_consumption_l100": round(inst_l100, 1) if inst_l100 else None,
            "avg_consumption_l100": round(avg, 1), "range_km": round(fuel_pct / 100 * TANK_L / avg * 100),
            "trip_km": round(self.trip_km, 2), "odometer_km": round(87432 + self.trip_km, 1), "gear": gear,
            "reverse": False, "doors": {k: False for k in ["front_left", "front_right", "rear_left", "rear_right", "trunk", "hood"]},
            "lights": {"headlights": False, "illumination": False}, "parking_brake": v < 1, "dtc_count": 0,
        }
        snap["alerts"] = alerts(snap)
        return snap


def alerts(s: dict) -> list[dict]:
    a = []
    if s.get("coolant_temp_c") is not None and s["coolant_temp_c"] >= 110:
        a.append({"level": "critical", "code": "COOLANT_HIGH", "text": "Temperatura do motor alta"})
    if s.get("battery_v") is not None and s["battery_v"] < 11.8:
        a.append({"level": "warning", "code": "BATTERY_LOW", "text": "Tensão da bateria baixa"})
    if s.get("fuel_level_pct") is not None and s["fuel_level_pct"] < 10:
        a.append({"level": "warning", "code": "FUEL_LOW", "text": "Combustível na reserva"})
    if any((s.get("doors") or {}).values()) and (s.get("speed_kmh") or 0) > 5:
        a.append({"level": "critical", "code": "DOOR_OPEN", "text": "Porta aberta em movimento"})
    if s.get("dtc_count"):
        a.append({"level": "warning", "code": "DTC", "text": f"{s['dtc_count']} código(s) de falha"})
    return a


class Obd2Provider:
    """Decodificador de respostas ELM327 (modo 01). Fórmulas SAE J1979 — públicas."""
    source = "obd2_elm327"
    # bytes de dados por PID (SAE J1979); usado para rejeitar respostas truncadas
    PID_LEN = {0x01: 4, 0x04: 1, 0x05: 1, 0x06: 1, 0x07: 1, 0x0B: 1, 0x0C: 2, 0x0D: 1, 0x0E: 1, 0x0F: 1, 0x10: 2,
               0x11: 1, 0x1F: 2, 0x21: 2, 0x2F: 1, 0x31: 2, 0x33: 1, 0x42: 2, 0x46: 1, 0x52: 1, 0x5C: 1}
    PIDS = {
        0x04: ("engine_load_pct", lambda b: b[0] * 100 / 255),
        0x05: ("coolant_temp_c", lambda b: b[0] - 40),
        0x0C: ("rpm", lambda b: (256 * b[0] + b[1]) / 4),
        0x0D: ("speed_kmh", lambda b: b[0]),
        0x0F: ("intake_temp_c", lambda b: b[0] - 40),
        0x10: ("maf_gs", lambda b: (256 * b[0] + b[1]) / 100),
        0x11: ("throttle_pct", lambda b: b[0] * 100 / 255),
        0x2F: ("fuel_level_pct", lambda b: b[0] * 100 / 255),
        0x42: ("battery_v", lambda b: (256 * b[0] + b[1]) / 1000),
        0x46: ("outside_temp_c", lambda b: b[0] - 40),
        # 2026-12-01: OBD-II completo (mesma lista do Obd2Decoder Java)
        0x01: ("monitor_status", lambda b: b[0]),
        0x06: ("fuel_trim_short_pct", lambda b: (b[0] - 128) * 100 / 128),
        0x07: ("fuel_trim_long_pct", lambda b: (b[0] - 128) * 100 / 128),
        0x0B: ("map_kpa", lambda b: b[0]),
        0x0E: ("timing_advance_deg", lambda b: b[0] / 2 - 64),
        0x1F: ("engine_runtime_s", lambda b: 256 * b[0] + b[1]),
        0x21: ("mil_distance_km", lambda b: 256 * b[0] + b[1]),
        0x31: ("clear_distance_km", lambda b: 256 * b[0] + b[1]),
        0x33: ("baro_kpa", lambda b: b[0]),
        0x52: ("ethanol_pct", lambda b: b[0] * 100 / 255),
        0x5C: ("oil_temp_c", lambda b: b[0] - 40),
    }

    @classmethod
    def decode(cls, response: str) -> tuple[str, float] | None:
        """Ex.: '41 0D 3C' -> ('speed_kmh', 60). Ignora prompts e eco."""
        tok = []
        for t in response.replace(">", " ").replace("\r", " ").replace("\n", " ").split():
            if len(t) == 2:
                tok.append(t)
            elif len(t) > 2 and len(t) % 2 == 0 and all(ch in "0123456789abcdefABCDEF" for ch in t):
                tok.extend(t[k:k + 2] for k in range(0, len(t), 2))  # resposta compacta (ATS0): '410D3C'
        try:
            bs = [int(t, 16) for t in tok]
        except ValueError:
            return None
        for i in range(len(bs) - 1):
            if bs[i] == 0x41 and bs[i + 1] in cls.PIDS:
                data = bs[i + 2:]
                if len(data) < cls.PID_LEN[bs[i + 1]]:
                    return None  # resposta truncada: não inventar valor
                name, f = cls.PIDS[bs[i + 1]]
                return name, round(f(data), 2)
        return None


class NwdProvider:
    source = "nwd"

    def snapshot(self, now: float | None = None) -> dict:
        raise NotImplementedError("Protocolo NWD/MCU desconhecido — ver docs/research/NWD_REVERSE_ENGINEERING.md")


def validate_snapshot(s: dict) -> list[str]:
    errs = []
    for k in CONTRACT["rules"]["every_snapshot_has"]:
        if k not in s:
            errs.append(f"faltando {k}")
    for sig in CONTRACT["signals"]:
        v = s.get(sig["id"])
        if v is None or sig["type"] != "float":
            continue
        if "min" in sig and v < sig["min"] or "max" in sig and v > sig["max"]:
            errs.append(f"{sig['id']} fora da faixa: {v}")
    return errs
