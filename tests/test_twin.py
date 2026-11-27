"""Digital Twin (toolkit/twin.py): replay determinístico, estados zero/unavailable/stale/no_data,
rejeição de eventos inválidos, paridade de fixtures com o Java (android/.../TwinParityTest) e gravação com redação."""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import twin  # noqa: E402
from toolkit.twin import Recorder, Scenario, ScenarioError, TwinProvider, load_scenario, parse_scenario  # noqa: E402
from toolkit.vehicle import CONTRACT  # noqa: E402

TWIN = ROOT / "simulation" / "twin"
EXPECTED = json.loads((TWIN / "expected.json").read_text(encoding="utf-8"))


def mini(events, signals=None, **extra):
    sig = signals or {"speed_kmh": {"type": "float", "unit": "km/h", "min": 0, "max": 250},
                      "rpm": {"type": "float", "unit": "rpm", "min": 0, "max": 7000},
                      "reverse": {"type": "bool", "unit": ""}}
    doc = {"schema": twin.SCHEMA, "id": "mini", "simulated": True, "signals": sig, "events": events}
    doc.update(extra)
    return Scenario(doc)


class TestParityFixtures(unittest.TestCase):
    """Mesmo expected.json é lido pelo teste JVM; aqui é a versão Python."""

    def test_nao_vacuo(self):
        self.assertGreaterEqual(len(EXPECTED["checks"]), 30)
        self.assertEqual(sorted(p.stem for p in (TWIN / "scenarios").glob("*.json")), EXPECTED["scenarios"])
        self.assertGreaterEqual(len(EXPECTED["scenarios"]), 5)

    def test_checkpoints(self):
        scs = {n: load_scenario(TWIN / "scenarios" / f"{n}.json") for n in EXPECTED["scenarios"]}
        for c in EXPECTED["checks"]:
            st = scs[c["scenario"]].state(c["t_ms"])
            where = f'{c["scenario"]}@{c["t_ms"]}'
            self.assertIs(st["simulated"], True, where)
            for sid, exp in c["signals"].items():
                got = st["signals"][sid]
                self.assertEqual(got["status"], exp["status"], f"{where} {sid}")
                if "value" in exp and exp["value"] is not None:
                    if isinstance(exp["value"], bool):
                        self.assertIs(got["value"], exp["value"], f"{where} {sid}")
                    else:
                        self.assertAlmostEqual(got["value"], exp["value"], places=6, msg=f"{where} {sid}")
                elif exp["status"] in ("no_data", "unavailable"):
                    self.assertIsNone(got["value"], f"{where} {sid}")
                if "age_ms" in exp:
                    self.assertEqual(got["age_ms"], exp["age_ms"], f"{where} {sid}")
            key = st["steering_key"]
            self.assertEqual(None if key is None else key["key"], c["steering_key"], where)
            for ch, v in (c.get("adjacent") or {}).items():
                a = scs[c["scenario"]].adjacent(c["t_ms"])[ch]
                self.assertEqual(None if a is None else a["value"], v, f"{where} {ch}")

    def test_rejects_esperados(self):
        for name in EXPECTED["scenarios"]:
            sc = load_scenario(TWIN / "scenarios" / f"{name}.json")
            self.assertEqual(sc.rejects, EXPECTED["rejects"].get(name, []), name)
        self.assertGreaterEqual(len(EXPECTED["rejects"]["invalid_data"]), 18)

    def test_fixtures_geradas_sem_divergencia(self):
        r = subprocess.run([sys.executable, str(TWIN / "gen_scenarios.py"), "--check"], capture_output=True, text=True, encoding="utf-8")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    def test_cenarios_coerentes_com_contrato(self):
        cat = twin.catalog()
        for p in (TWIN / "scenarios").glob("*.json"):
            doc = json.loads(p.read_text(encoding="utf-8"))
            self.assertIs(doc["simulated"], True)
            for sid, d in doc["signals"].items():
                for k in ("type", "unit", "min", "max", "values"):
                    self.assertEqual(d.get(k), cat[sid].get(k), f"{p.name} {sid}.{k}")
        self.assertEqual({k: (v["type"], v.get("min"), v.get("max"), tuple(v.get("values", ())))
                          for k, v in twin.ADJACENT.items()},
                         {k: (v["type"], v.get("min"), v.get("max"), tuple(v.get("values", ())))
                          for k, v in CONTRACT["twin"]["adjacent_channels"].items()})

    def test_cenario_curto_ponta_a_ponta(self):
        """partida → movimento → parada → perda de comunicação → retomada, em sequência."""
        sc = load_scenario(TWIN / "scenarios" / "short_trip.json")
        seq = [(500, "no_data"), (1000, "valid"), (14000, "valid"), (29000, "valid"), (29001, "stale"), (39999, "stale"), (40000, "valid")]
        self.assertEqual([sc.state(t)["signals"]["speed_kmh"]["status"] for t, _ in seq], [s for _, s in seq])
        self.assertEqual(sc.state(1000)["signals"]["rpm"]["value"], 0)       # zero válido
        self.assertEqual(sc.state(1000)["signals"]["instant_consumption_l100"]["status"], "unavailable")


class TestSemantica(unittest.TestCase):
    def test_zero_unavailable_stale_no_data_distintos(self):
        sc = mini([{"t_ms": 1000, "signal": "speed_kmh", "value": 0},
                   {"t_ms": 1000, "signal": "rpm", "state": "unavailable"}])
        a = sc.state(500)["signals"]["speed_kmh"]
        z = sc.state(1000)["signals"]["speed_kmh"]
        u = sc.state(1000)["signals"]["rpm"]
        s = sc.state(9000)["signals"]["speed_kmh"]
        self.assertEqual((a["status"], a["value"]), ("no_data", None))
        self.assertEqual((z["status"], z["value"]), ("valid", 0))
        self.assertEqual((u["status"], u["value"]), ("unavailable", None))
        self.assertEqual((s["status"], s["value"]), ("stale", 0))            # último valor, marcado desatualizado
        self.assertEqual(sc.state(9000)["signals"]["rpm"]["status"], "unavailable")   # indisponível não vira stale

    def test_stale_timeout_configuravel_e_fronteira(self):
        sig = {"speed_kmh": {"type": "float", "unit": "km/h", "min": 0, "max": 250, "stale_ms": 500},
               "rpm": {"type": "float", "unit": "rpm", "min": 0, "max": 7000}}
        sc = mini([{"t_ms": 0, "signal": "speed_kmh", "value": 5}, {"t_ms": 0, "signal": "rpm", "value": 900}], sig, stale_timeout_ms=2000)
        self.assertEqual(sc.state(500)["signals"]["speed_kmh"]["status"], "valid")
        self.assertEqual(sc.state(501)["signals"]["speed_kmh"]["status"], "stale")
        self.assertEqual(sc.state(2000)["signals"]["rpm"]["status"], "valid")
        self.assertEqual(sc.state(2001)["signals"]["rpm"]["status"], "stale")

    def test_retomada_apos_stale(self):
        sc = mini([{"t_ms": 0, "signal": "speed_kmh", "value": 10}, {"t_ms": 10000, "signal": "speed_kmh", "value": 20}])
        self.assertEqual(sc.state(5000)["signals"]["speed_kmh"]["status"], "stale")
        r = sc.state(10000)["signals"]["speed_kmh"]
        self.assertEqual((r["status"], r["value"], r["age_ms"]), ("valid", 20, 0))

    def test_simulated_sempre_true(self):
        sc = mini([{"t_ms": 0, "signal": "speed_kmh", "value": 1, "origin": "nwd"}, {"t_ms": 1, "signal": "rpm", "value": 1, "origin": "obd"}])
        for t in (-5, 0, 1, 10**9):
            st = sc.state(t)
            self.assertIs(st["simulated"], True)
        self.assertEqual(sc.state(1)["signals"]["speed_kmh"]["origin"], "nwd")   # rótulo sintético preservado
        with self.assertRaises(ScenarioError):
            mini([], simulated=False)
        self.assertIs(TwinProvider(sc, t0=0).snapshot_at(1)["simulated"], True)

    def test_determinismo_independe_da_ordem_de_consulta(self):
        sc = load_scenario(TWIN / "scenarios" / "short_trip.json")
        ts = [47000, 0, 29001, 14000, 500, 36001, 14000]
        a = [json.dumps(sc.state(t), sort_keys=True) for t in ts]
        b = [json.dumps(load_scenario(TWIN / "scenarios" / "short_trip.json").state(t), sort_keys=True) for t in reversed(ts)][::-1]
        self.assertEqual(a, b)

    def test_ordenacao_e_validacao(self):
        sc = mini([{"t_ms": 2000, "signal": "speed_kmh", "value": 50}, {"t_ms": 1000, "signal": "speed_kmh", "value": 60},
                   {"t_ms": 2000, "signal": "rpm", "value": 900}, {"t_ms": 2000, "signal": "speed_kmh", "value": 70}])
        self.assertEqual([(r["index"], r["reason"]) for r in sc.rejects], [(1, "out_of_order")])
        self.assertEqual(sc.state(2000)["signals"]["speed_kmh"]["value"], 70)   # igual t_ms: última do arquivo

    def test_invalidos_tipos_python_json(self):
        bad = [({"t_ms": 0, "signal": "speed_kmh", "value": True}, "bad_type"),
               ({"t_ms": 0, "signal": "reverse", "value": 1}, "bad_type"),
               ({"t_ms": True, "signal": "rpm", "value": 1}, "bad_t"),
               ({"t_ms": 1.0, "signal": "rpm", "value": 1}, "bad_t"),
               ({"t_ms": 0, "signal": "speed_kmh", "value": float("inf")}, "bad_type"),
               ({"t_ms": 0, "signal": "speed_kmh", "value": 251}, "out_of_range"),
               ({"t_ms": 0, "signal": "speed_kmh", "value": -0.1}, "out_of_range")]
        sc = mini([e for e, _ in bad])
        self.assertEqual([r["reason"] for r in sc.rejects], [r for _, r in bad])
        self.assertEqual(sc.state(0)["signals"]["speed_kmh"]["status"], "no_data")   # nada inválido vira estado

    def test_rejeicao_nao_avanca_marca_dagua(self):
        sc = mini([{"t_ms": 5000, "signal": "speed_kmh", "value": 999},      # rejeitado (faixa): não avança
                   {"t_ms": 1000, "signal": "speed_kmh", "value": 10}])
        self.assertEqual([r["reason"] for r in sc.rejects], ["out_of_range"])
        self.assertEqual(sc.state(1000)["signals"]["speed_kmh"]["value"], 10)

    def test_cabecalho_invalido_levanta(self):
        good = {"schema": twin.SCHEMA, "signals": {"rpm": {"type": "float", "unit": "rpm", "min": 0, "max": 1}}, "events": []}
        Scenario(good)
        for patch in ({"schema": "308os.twin-scenario/2"}, {"simulated": False}, {"events": None}, {"signals": {}},
                      {"stale_timeout_ms": 0}, {"origin": "carplay"}, {"signals": {"x": {"type": "float", "unit": "u"}}}):
            with self.assertRaises(ScenarioError, msg=str(patch)):
                Scenario(dict(good, **patch))
        for text in ("[]", "{", '{"schema":"308os.twin-scenario/1","signals":{"a":{"type":"float","unit":"","min":NaN,"max":1}},"events":[]}'):
            with self.assertRaises(ScenarioError, msg=text):
                parse_scenario(text)

    def test_chave_duplicada_ultima_vence(self):
        sc = parse_scenario('{"schema":"308os.twin-scenario/1","signals":{"rpm":{"type":"float","unit":"rpm","min":0,"max":7000}},'
                            '"events":[{"t_ms":0,"signal":"rpm","value":1,"value":2}]}')
        self.assertEqual(sc.state(0)["signals"]["rpm"]["value"], 2)

    def test_volante_evento_e_canal_adjacente_separado(self):
        sig = {"steering_key": {"type": "enum", "unit": "", "values": ["VOL_UP", "NEXT"]}}
        sc = mini([{"t_ms": 100, "signal": "steering_key", "value": "VOL_UP"}, {"t_ms": 200, "signal": "steering_key", "value": "NEXT"}], sig,
                  adjacent_events=[{"t_ms": 150, "channel": "media_volume", "value": 20}, {"t_ms": 160, "channel": "projection", "value": "connected"}])
        self.assertEqual(sc.state(150)["steering_key"]["key"], "VOL_UP")
        self.assertEqual(sc.state(250)["steering_key"]["key"], "NEXT")
        st = sc.state(250)
        self.assertNotIn("media_volume", json.dumps(st))                     # fora do contrato de telemetria
        self.assertNotIn("projection", json.dumps(st))
        self.assertEqual(sc.adjacent(155)["media_volume"]["value"], 20)
        self.assertIsNone(sc.adjacent(155)["projection"])
        self.assertEqual(sc.adjacent(160)["projection"]["value"], "connected")


class TestProvider(unittest.TestCase):
    def test_snapshot_so_valor_valido(self):
        sc = load_scenario(TWIN / "scenarios" / "short_trip.json")
        p = TwinProvider(sc, t0=0, loop=False)
        s = p.snapshot_at(500)
        self.assertEqual(s["source"], "twin_replay")
        self.assertIsNone(s["speed_kmh"])
        self.assertIn("speed_kmh", s["twin"]["no_data"])
        s = p.snapshot_at(1000)
        self.assertEqual(s["speed_kmh"], 0)
        self.assertEqual(s["rpm"], 0)
        self.assertIsNone(s["instant_consumption_l100"])
        self.assertIn("instant_consumption_l100", s["twin"]["unavailable"])
        s = p.snapshot_at(32000)                                          # perda de comunicação
        self.assertIsNone(s["speed_kmh"])
        self.assertIn("speed_kmh", s["twin"]["stale"])
        self.assertIs(s["simulated"], True)
        self.assertIn("STALE", [a["code"] for a in s["alerts"]])
        self.assertEqual(p.snapshot_at(41500)["twin"]["adjacent"]["projection"]["value"], "connected")

    def test_loop(self):
        sc = load_scenario(TWIN / "scenarios" / "short_trip.json")
        p = TwinProvider(sc, t0=0, loop=True)
        self.assertEqual(p.snapshot_at(14000)["speed_kmh"], p.snapshot_at(14000 + sc.duration_ms + 1)["speed_kmh"])


class TestRecorder(unittest.TestCase):
    def test_redacao_e_roundtrip(self):
        r = Recorder("trecho_local", "trecho de teste")
        base = 1_700_000_000_000
        self.assertTrue(r.add({"ts_ms": base, "signal": "speed_kmh", "value": 12.5, "origin": "obd", "vin": "9BWZZZ377VT004251", "gps": [1, 2]}))
        self.assertTrue(r.add({"ts_ms": base + 1000, "signal": "rpm", "state": "unavailable"}))
        self.assertFalse(r.add({"ts_ms": base + 1500, "signal": "vin", "value": "9BWZZZ377VT004251"}))           # fora do catálogo
        self.assertFalse(r.add({"ts_ms": base + 1600, "signal": "steering_key", "value": "9BWZZZ377VT004251"}))  # texto sensível
        self.assertTrue(r.add_adjacent(base + 500, "media_volume", 15))
        self.assertFalse(r.add_adjacent(base + 600, "imei", 1))
        doc = r.to_scenario()
        text = json.dumps(doc)
        self.assertNotIn("9BWZZZ", text)
        self.assertNotIn(str(base), text)                                   # timestamps absolutos removidos
        self.assertEqual(doc["events"][0]["t_ms"], 0)
        self.assertEqual(doc["events"][1]["t_ms"], 1000)
        self.assertEqual(doc["recorded"]["dropped_fields"], 2)
        self.assertEqual(doc["recorded"]["dropped_events"], 3)
        self.assertIs(doc["simulated"], True)
        with tempfile.TemporaryDirectory() as d:
            sc = load_scenario(r.save(Path(d) / "x.json"))
        self.assertEqual(sc.rejects, [])
        self.assertEqual(sc.state(500)["signals"]["speed_kmh"]["value"], 12.5)
        self.assertEqual(sc.state(1000)["signals"]["rpm"]["status"], "unavailable")
        self.assertIs(sc.state(0)["simulated"], True)
        self.assertEqual(sc.adjacent(500)["media_volume"]["value"], 15)

    def test_texto_livre_sensivel_recusado(self):
        for bad in ("9BWZZZ377VT004251", "aa:bb:cc:dd:ee:ff", "C:\\Users\\x", "a@b.com", "123456789012345"):
            with self.assertRaises(ValueError, msg=bad):
                Recorder("ok", bad)
        with self.assertRaises(ValueError):
            Recorder("Com Espaço")


if __name__ == "__main__":
    unittest.main()
