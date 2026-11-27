"""308 OS Digital Twin — motor de replay determinístico de cenários de veículo (SIMULADO).

Formato: JSON `308os.twin-scenario/1` (ver docs/architecture/VEHICLE_API.md e simulation/twin/).
Reaproveita o contrato da Vehicle API (vehicle-api/vehicle_api.json): mesmos ids, unidades e faixas.
Regras invioláveis:
  * SOMENTE LEITURA (ADR-004): nada daqui escreve em carro/MCU; é replay de eventos de arquivo.
  * `simulated` é SEMPRE True no estado exposto, mesmo para eventos com origem `obd`/`nwd`/`replay`
    (replay nunca é dado real ao vivo). `origin: "nwd"` é só um rótulo sintético — nenhum protocolo NWD é presumido.
  * Zero (`valid` com valor 0) ≠ `unavailable` (fonte declarou sem valor) ≠ `stale` (sem atualização
    dentro do timeout) ≠ `no_data` (nunca recebido).
Ordem de checagem dos eventos (idêntica em Java: br.os308.shell.vehicle.TwinScenario):
  bad_event, bad_t, unknown_signal, bad_state, bad_origin, bad_quality, bad_unit, bad_type, out_of_range, out_of_order.
"""
from __future__ import annotations

import bisect
import json
import math
import re
import sys
import time
from pathlib import Path

from .vehicle import CONTRACT, alerts

SCHEMA = "308os.twin-scenario/1"
STATE_SCHEMA = "308os.twin-state/1"
SOURCE = "twin_replay"
ORIGINS = ("simulated", "replay", "obd", "nwd")
QUALITIES = ("good", "estimated", "suspect")
STATES = ("valid", "unavailable")
SIGNAL_TYPES = ("float", "bool", "enum")
# canal ADJACENTE (fora do contrato de telemetria): volume e conexão de projeção
ADJACENT = {
    "media_volume": {"type": "int", "min": 0, "max": 100},
    "projection": {"type": "enum", "values": ("disconnected", "connecting", "connected")},
}
DOORS = ("front_left", "front_right", "rear_left", "rear_right", "trunk", "hood")
# Setores do sensor de estacionamento: layout ABSTRATO da UI, da esquerda p/ direita (4 frontais + 4 traseiros; não verificado em sinal real).
PARKING_SECTORS = ("front_1", "front_2", "front_3", "front_4", "rear_1", "rear_2", "rear_3", "rear_4")
PARKING_MAX_LEVEL = 4   # 0 = sem obstáculo (fonte afirma), 1 longe, 2 médio, 3 perto, 4 crítico; SEM distância em metros
# Consumo: sempre km/L. Limiares de plausibilidade do PROJETO (não medidos no carro):
MIN_L100 = 0.5          # abaixo disso (> 200 km/L) o denominador é tratado como inválido
STOPPED_KMH = 3.0       # <= isto = parado (mesma convenção do gerador/provider simulado): consumo instantâneo indisponível
DEFAULT_STALE_MS = int(CONTRACT["rules"]["staleness_ms"])


class ScenarioError(ValueError):
    """Erro estrutural do cenário inteiro (cabeçalho). Eventos ruins NÃO levantam: viram `rejects`."""


def _no_const(name: str):
    raise ScenarioError(f"constante JSON não permitida: {name}")


def _is_int(v) -> bool:
    return isinstance(v, int) and not isinstance(v, bool)


def _is_num(v) -> bool:
    return (isinstance(v, (int, float)) and not isinstance(v, bool)) and math.isfinite(v)


def _level(v):
    """Nível de estacionamento: só inteiro 0..PARKING_MAX_LEVEL com evidência válida; senão None (UNKNOWN, nunca "livre")."""
    if not _is_num(v) or v < 0 or v > PARKING_MAX_LEVEL or v != int(v):
        return None
    return int(v)


def door_state(sig) -> str:
    """OPEN/CLOSED SOMENTE com evidência válida (status `valid` e bool); stale/unavailable/no_data/ausente = UNKNOWN."""
    if not isinstance(sig, dict) or sig.get("status") != "valid" or not isinstance(sig.get("value"), bool):
        return "UNKNOWN"
    return "OPEN" if sig["value"] else "CLOSED"


def km_per_l(l100, speed_kmh=None):
    """Conversão ÚNICA L/100 km -> km/L (100 / L100). None (exibir "—") se o denominador for inválido
    (None/bool/NaN/inf/<=0/abaixo de MIN_L100) ou se a velocidade conhecida indicar veículo parado (<= STOPPED_KMH).
    Nunca devolve infinito nem NaN."""
    if not _is_num(l100) or l100 < MIN_L100:
        return None
    if speed_kmh is not None and (not _is_num(speed_kmh) or speed_kmh <= STOPPED_KMH):
        return None
    return 100.0 / l100


def avg_km_per_l(distance_km=None, fuel_l=None, avg_l100=None):
    """Média acumulada em km/L: distância/combustível quando AMBOS válidos (>0); senão converte `avg_l100` (positivo)
    pela mesma conversão única; senão None. Mesmo limiar de plausibilidade nas duas vias."""
    if _is_num(distance_km) and _is_num(fuel_l) and distance_km > 0 and fuel_l > 0:
        r = km_per_l(100.0 * fuel_l / distance_km)
        if r is not None:
            return r
    return km_per_l(avg_l100)


def catalog() -> dict:
    """Catálogo de sinais do twin derivado do contrato (floats) + portas/luzes/ACC/ré/volante."""
    sig = {}
    for s in CONTRACT["signals"]:
        if s["type"] == "float" and "min" in s and "max" in s and s["id"] != "alerts":
            sig[s["id"]] = {"type": "float", "unit": s["unit"], "min": s["min"], "max": s["max"]}
    for sid, d in CONTRACT["twin"]["extra_signals"].items():
        sig[sid] = dict(d)
    for d in DOORS:
        sig["doors." + d] = {"type": "bool", "unit": ""}
    sig["lights.headlights"] = {"type": "bool", "unit": ""}
    sig["lights.illumination"] = {"type": "bool", "unit": ""}
    sig["lights.turn_left"] = {"type": "bool", "unit": ""}
    sig["lights.turn_right"] = {"type": "bool", "unit": ""}
    for p in PARKING_SECTORS:   # nível inteiro por convenção (float para permitir `unavailable`); enum não admite unavailable
        sig["parking." + p] = {"type": "float", "unit": "level", "min": 0, "max": PARKING_MAX_LEVEL}
    sig["reverse"] = {"type": "bool", "unit": ""}
    sig["steering_key"] = {"type": "enum", "unit": "", "values": list(CONTRACT["events"][0]["values"])}
    return sig


def _parse_decl(sid: str, d, default_stale: int) -> dict:
    if not isinstance(d, dict) or d.get("type") not in SIGNAL_TYPES or not isinstance(d.get("unit", ""), str):
        raise ScenarioError(f"declaração inválida do sinal {sid!r}")
    out = {"type": d["type"], "unit": d.get("unit", ""), "stale_ms": d.get("stale_ms", default_stale)}
    if not _is_int(out["stale_ms"]) or out["stale_ms"] <= 0:
        raise ScenarioError(f"stale_ms inválido em {sid!r}")
    if d["type"] == "float":
        for k in ("min", "max"):
            if not _is_num(d.get(k)):
                raise ScenarioError(f"{sid!r}: float exige min/max numéricos")
            out[k] = d[k]
    if d["type"] == "enum":
        vals = d.get("values")
        if not isinstance(vals, list) or not vals or not all(isinstance(x, str) for x in vals):
            raise ScenarioError(f"{sid!r}: enum exige values")
        out["values"] = list(vals)
    return out


class Scenario:
    def __init__(self, doc) -> None:
        if not isinstance(doc, dict):
            raise ScenarioError("cenário deve ser um objeto JSON")
        if doc.get("schema") != SCHEMA:
            raise ScenarioError(f"schema esperado {SCHEMA!r}, recebido {doc.get('schema')!r}")
        if doc.get("simulated", True) is not True:
            raise ScenarioError("cenário não pode declarar simulated:false (replay nunca é dado real)")
        self.id = doc.get("id") if isinstance(doc.get("id"), str) else "unnamed"
        self.description = doc.get("description") if isinstance(doc.get("description"), str) else ""
        ds = doc.get("stale_timeout_ms", DEFAULT_STALE_MS)
        if not _is_int(ds) or ds <= 0:
            raise ScenarioError("stale_timeout_ms inválido")
        self.stale_timeout_ms = ds
        self.default_origin = doc.get("origin", "simulated")
        if self.default_origin not in ORIGINS:
            raise ScenarioError("origin padrão inválido")
        sigs, evs = doc.get("signals"), doc.get("events")
        if not isinstance(sigs, dict) or not sigs:
            raise ScenarioError("signals ausente")
        if not isinstance(evs, list):
            raise ScenarioError("events ausente")
        adj = doc.get("adjacent_events", [])
        if not isinstance(adj, list):
            raise ScenarioError("adjacent_events inválido")
        self.signals = {sid: _parse_decl(sid, d, ds) for sid, d in sigs.items()}
        self.rejects: list[dict] = []
        self._ev: dict[str, list[tuple]] = {}      # sinal -> [(t, state, value, origin, quality)]
        self._tt: dict[str, list[int]] = {}
        self._adj: dict[str, list[tuple]] = {c: [] for c in ADJACENT}
        self._adjt: dict[str, list[int]] = {c: [] for c in ADJACENT}
        hw = 0
        for i, e in enumerate(evs):
            r, ok = self._check(e, self.signals, hw)
            if r is not None:
                self.rejects.append({"list": "events", "index": i, "reason": r})
                continue
            hw = e["t_ms"]
            sid = e["signal"]
            st = e.get("state", "valid")
            self._ev.setdefault(sid, []).append((hw, st, None if st == "unavailable" else e["value"],
                                                 e.get("origin", self.default_origin), e.get("quality", "good")))
            self._tt.setdefault(sid, []).append(hw)
        hw = 0
        for i, e in enumerate(adj):
            r = self._check_adj(e, hw)
            if r is not None:
                self.rejects.append({"list": "adjacent_events", "index": i, "reason": r})
                continue
            hw = e["t_ms"]
            self._adj[e["channel"]].append((hw, e["value"], e.get("origin", self.default_origin)))
            self._adjt[e["channel"]].append(hw)
        last = max([t[-1] for t in self._tt.values()] + [t[-1] for t in self._adjt.values() if t] + [0])
        dm = doc.get("duration_ms", last)
        if not _is_int(dm) or dm < 0:
            raise ScenarioError("duration_ms inválido")
        self.duration_ms = max(dm, last)

    # -- validação de eventos (ordem documentada no cabeçalho do módulo) --
    def _check(self, e, decl: dict, hw: int):
        if not isinstance(e, dict) or "t_ms" not in e or "signal" not in e:
            return "bad_event", False
        t = e["t_ms"]
        if not _is_int(t) or t < 0:
            return "bad_t", False
        sid = e["signal"]
        if not isinstance(sid, str) or sid not in decl:
            return "unknown_signal", False
        d = decl[sid]
        st = e.get("state", "valid")
        if st not in STATES or not isinstance(st, str):
            return "bad_state", False
        if st == "unavailable" and (e.get("value") is not None or d["type"] == "enum"):
            return "bad_state", False
        if e.get("origin", "simulated") not in ORIGINS:
            return "bad_origin", False
        if e.get("quality", "good") not in QUALITIES:
            return "bad_quality", False
        if "unit" in e and e["unit"] != d["unit"]:
            return "bad_unit", False
        if st == "valid":
            v = e.get("value")
            if d["type"] == "float":
                if not _is_num(v):
                    return "bad_type", False
                if v < d["min"] or v > d["max"]:
                    return "out_of_range", False
            elif d["type"] == "bool":
                if not isinstance(v, bool):
                    return "bad_type", False
            else:
                if not isinstance(v, str):
                    return "bad_type", False
                if v not in d["values"]:
                    return "out_of_range", False
        if t < hw:
            return "out_of_order", False
        return None, True

    def _check_adj(self, e, hw: int):
        if not isinstance(e, dict) or "t_ms" not in e or "channel" not in e:
            return "bad_event"
        t = e["t_ms"]
        if not _is_int(t) or t < 0:
            return "bad_t"
        ch = e["channel"]
        if not isinstance(ch, str) or ch not in ADJACENT:
            return "unknown_signal"
        if e.get("origin", "simulated") not in ORIGINS:
            return "bad_origin"
        d, v = ADJACENT[ch], e.get("value")
        if d["type"] == "int":
            if not _is_int(v):
                return "bad_type"
            if v < d["min"] or v > d["max"]:
                return "out_of_range"
        else:
            if not isinstance(v, str):
                return "bad_type"
            if v not in d["values"]:
                return "out_of_range"
        if t < hw:
            return "out_of_order"
        return None

    # -- consulta --
    def state(self, t_ms: int) -> dict:
        """Estado no instante t_ms (relativo ao início do cenário). Função pura de t_ms: determinística."""
        sigs: dict = {}
        for sid, d in self.signals.items():
            if sid == "steering_key":
                continue
            tt = self._tt.get(sid)
            k = bisect.bisect_right(tt, t_ms) if tt else 0
            base = {"unit": d["unit"], "stale_ms": d["stale_ms"]}
            if k == 0:
                sigs[sid] = dict(base, status="no_data", value=None, origin=None, quality=None, age_ms=None)
                continue
            t, st, v, origin, quality = self._ev[sid][k - 1]
            age = t_ms - t
            if st == "unavailable":
                status, v = "unavailable", None
            elif age > d["stale_ms"]:
                status = "stale"       # mantém o último valor conhecido, marcado como desatualizado
            else:
                status = "valid"
            sigs[sid] = dict(base, status=status, value=v, origin=origin, quality=quality, age_ms=age)
        key = None
        tt = self._tt.get("steering_key")
        if tt:
            k = bisect.bisect_right(tt, t_ms)
            if k:
                t, _, v, origin, _q = self._ev["steering_key"][k - 1]
                key = {"key": v, "t_ms": t, "origin": origin}
        return {"schema": STATE_SCHEMA, "scenario": self.id, "t_ms": t_ms, "simulated": True, "source": SOURCE,
                "signals": sigs, "steering_key": key}

    def adjacent(self, t_ms: int) -> dict:
        """Canal adjacente (volume/projeção) — SEPARADO do contrato de telemetria."""
        out = {}
        for ch in ADJACENT:
            tt = self._adjt[ch]
            k = bisect.bisect_right(tt, t_ms)
            out[ch] = None if k == 0 else {"value": self._adj[ch][k - 1][1], "t_ms": tt[k - 1]}
        return out


def parse_scenario(text: str) -> Scenario:
    try:
        doc = json.loads(text, parse_constant=_no_const)
    except json.JSONDecodeError as e:
        raise ScenarioError(f"JSON inválido: {e}") from e
    return Scenario(doc)


def load_scenario(path) -> Scenario:
    return parse_scenario(Path(path).read_text(encoding="utf-8"))


# ---------------------------------------------------------------------------------------------
# Provider (mesma forma do snapshot da Vehicle API; SOMENTE LEITURA)
# ---------------------------------------------------------------------------------------------
class TwinProvider:
    """Reproduz um cenário como snapshot da Vehicle API. Só sinais `valid` viram valor; o resto vira `null`
    e é descrito em `twin.statuses` (nunca se mostra dado velho/ausente como se fosse atual)."""
    source = SOURCE

    def __init__(self, scenario: Scenario, t0: float | None = None, loop: bool = True) -> None:
        self.scenario, self.loop = scenario, loop
        self.t0 = time.time() if t0 is None else t0

    def snapshot(self, now: float | None = None) -> dict:
        ms = int(((time.time() if now is None else now) - self.t0) * 1000)
        return self.snapshot_at(ms)

    def snapshot_at(self, t_ms: int) -> dict:
        sc = self.scenario
        if self.loop and sc.duration_ms > 0:
            t_ms %= sc.duration_ms + 1
        st = sc.state(t_ms)
        sg = st["signals"]

        def val(k):
            s = sg.get(k)
            return s["value"] if s and s["status"] == "valid" else None

        snap = {k: None for k in CONTRACT["rules"]["every_snapshot_has"]}
        snap.update(timestamp_ms=int(self.t0 * 1000) + t_ms, source=SOURCE, simulated=True)
        for sid in ("speed_kmh", "rpm", "coolant_temp_c", "intake_temp_c", "outside_temp_c", "fuel_level_pct",
                    "instant_consumption_l100", "odometer_km"):
            snap[sid] = val(sid)
        snap.update(gear="?", reverse=val("reverse"), acc_on=val("acc_on"), parking_brake=None, dtc_count=None,
                    doors={d: val("doors." + d) for d in DOORS},
                    lights={"headlights": val("lights.headlights"), "illumination": val("lights.illumination"),
                            "turn_left": val("lights.turn_left"), "turn_right": val("lights.turn_right")},
                    parking={p: _level(val("parking." + p)) for p in PARKING_SECTORS},
                    door_states={d: door_state(sg.get("doors." + d)) for d in DOORS},
                    instant_consumption_kmpl=km_per_l(val("instant_consumption_l100"), val("speed_kmh")))
        snap["alerts"] = alerts(snap)
        by = {"valid": [], "stale": [], "unavailable": [], "no_data": []}
        for sid, s in sg.items():
            by[s["status"]].append(sid)
        if by["stale"]:
            snap["alerts"].append({"level": "warning", "code": "STALE", "text": "Dados do veículo desatualizados (sem atualização)"})
        snap["twin"] = {"scenario": sc.id, "t_ms": t_ms, "statuses": {k: s["status"] for k, s in sg.items()},
                        "stale": by["stale"], "unavailable": by["unavailable"], "no_data": by["no_data"],
                        "steering_key": st["steering_key"], "adjacent": sc.adjacent(t_ms)}
        return snap


# ---------------------------------------------------------------------------------------------
# Gravação com redação (API para futuros logs; hoje só eventos fornecidos localmente)
# ---------------------------------------------------------------------------------------------
_SENSITIVE = [
    re.compile(r"\b[A-HJ-NPR-Z0-9]{17}\b"),                       # VIN
    re.compile(r"\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b"),   # MAC
    re.compile(r"\b\d{15}\b"),                                    # IMEI
    re.compile(r"[\w.+-]+@[\w-]+\.[\w.]+"),                       # e-mail
    re.compile(r"[A-Za-z]:\\|/(?:home|Users|sdcard)/"),           # caminhos locais
]
_EVENT_KEYS = {"ts_ms", "signal", "value", "state", "origin", "quality", "unit"}


def _has_sensitive(text: str) -> bool:
    return any(p.search(text) for p in _SENSITIVE)


class Recorder:
    """Monta um cenário a partir de eventos fornecidos localmente (`ts_ms` absoluto → relativo).
    Redação: só o catálogo de sinais passa (sem VIN/identificadores), campos extras são descartados,
    texto livre (id/descrição) com padrão de VIN/MAC/IMEI/e-mail/caminho é recusado. O resultado é
    revalidado pelo próprio motor. Não faz E/S de rede nem lê o carro."""

    def __init__(self, scenario_id: str, description: str = "", stale_timeout_ms: int = DEFAULT_STALE_MS) -> None:
        if not re.fullmatch(r"[a-z0-9_]{1,40}", scenario_id):
            raise ValueError("id do cenário deve casar [a-z0-9_]{1,40}")
        if _has_sensitive(description) or len(description) > 200:
            raise ValueError("descrição contém padrão sensível ou é longa demais")
        self.id, self.description, self.stale = scenario_id, description, stale_timeout_ms
        self.events: list[dict] = []
        self.adjacent: list[dict] = []
        self.dropped_fields = 0
        self.dropped_events = 0
        self._t0: int | None = None
        self._cat = catalog()

    def _rel(self, ts_ms: int) -> int:
        if self._t0 is None:
            self._t0 = ts_ms
        return ts_ms - self._t0

    def add(self, event: dict) -> bool:
        """Adiciona um evento `{ts_ms, signal, value, [state, origin, quality, unit]}`. Retorna False se descartado."""
        if not isinstance(event, dict) or not _is_int(event.get("ts_ms")) or event.get("signal") not in self._cat:
            self.dropped_events += 1
            return False
        if any(isinstance(v, str) and _has_sensitive(v) for k, v in event.items() if k in _EVENT_KEYS):
            self.dropped_events += 1
            return False
        self.dropped_fields += len(set(event) - _EVENT_KEYS)
        out = {"t_ms": self._rel(event["ts_ms"]), "signal": event["signal"]}
        if event.get("state") == "unavailable":
            out["state"] = "unavailable"
        else:
            out["value"] = event.get("value")
        for k in ("origin", "quality", "unit"):
            if k in event:
                out[k] = event[k]
        self.events.append(out)
        return True

    def add_adjacent(self, ts_ms: int, channel: str, value) -> bool:
        if not _is_int(ts_ms) or channel not in ADJACENT:
            self.dropped_events += 1
            return False
        self.adjacent.append({"t_ms": self._rel(ts_ms), "channel": channel, "value": value})
        return True

    def to_scenario(self) -> dict:
        used = {e["signal"] for e in self.events}
        cat = {k: dict(v, **({"stale_ms": 10000} if k not in ("speed_kmh", "rpm") else {})) for k, v in self._cat.items() if k in used}
        doc = {"schema": SCHEMA, "id": self.id, "description": self.description, "simulated": True,
               "origin": "replay", "stale_timeout_ms": self.stale, "signals": cat,
               "events": self.events, "adjacent_events": self.adjacent,
               "recorded": {"source": "local_events", "redacted": True, "dropped_fields": self.dropped_fields,
                            "dropped_events": self.dropped_events}}
        Scenario(doc)  # revalida; eventos ruins ficam registrados em `rejects` ao recarregar
        return doc

    def save(self, path) -> Path:
        p = Path(path)
        p.write_text(json.dumps(self.to_scenario(), ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        return p


def main(argv: list[str] | None = None) -> int:
    a = list(sys.argv[1:] if argv is None else argv)
    if not a:
        print("uso: python -m toolkit.twin CENARIO.json [T_MS ...]   (SIMULADO, somente leitura)")
        return 2
    sc = load_scenario(a[0])
    out = {"scenario": sc.id, "duration_ms": sc.duration_ms, "rejects": sc.rejects, "simulated": True,
           "states": [sc.state(int(t)) for t in a[1:]]}
    print(json.dumps(out, ensure_ascii=False, indent=1))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
