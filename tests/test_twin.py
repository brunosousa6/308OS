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
        self.assertGreaterEqual(len(EXPECTED["scenarios"]), 14)
        for n in ("short_trip", "highway", "reverse", "shutdown", "invalid_data",      # anteriores preservados
                  "door_single", "door_multiple", "door_bounce", "door_moving", "door_reverse", "door_stale",
                  "door_resume", "projection_external", "parking_partial"):
            self.assertIn(n, EXPECTED["scenarios"])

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
            for sid, want in (c.get("body") or {}).items():
                self.assertEqual(twin.door_state(st["signals"][sid]), want, f"{where} {sid}")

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


def _num(v):
    return float(v) if isinstance(v, str) else v


class TestConsumoKmPorLitro(unittest.TestCase):
    """Consumo SEMPRE em km/L: conversão única 100/L100; parado/inválido = None ("—"), nunca infinito."""

    def test_vetores_compartilhados_com_java(self):
        cons = EXPECTED["consumption"]
        self.assertEqual((cons["min_l100"], cons["stopped_kmh"]), (twin.MIN_L100, twin.STOPPED_KMH))
        self.assertGreaterEqual(len(cons["km_per_l"]), 20)
        for c in cons["km_per_l"]:
            got = twin.km_per_l(_num(c["l100"]), _num(c["speed"]) if "speed" in c else None)
            self.assertEqual(got is None, c["kmpl"] is None, str(c))
            if got is not None:
                self.assertAlmostEqual(got, c["kmpl"], places=9, msg=str(c))
        for c in cons["avg"]:
            got = twin.avg_km_per_l(_num(c.get("km")), _num(c.get("l")), _num(c.get("avg_l100")))
            self.assertEqual(got is None, c["kmpl"] is None, str(c))
            if got is not None:
                self.assertAlmostEqual(got, c["kmpl"], places=9, msg=str(c))

    def test_casos_de_borda(self):
        for bad in (0, 0.0, -1, float("nan"), float("inf"), float("-inf"), None, True, "5", 1e-12, 5e-324, 0.4999):
            self.assertIsNone(twin.km_per_l(bad), repr(bad))
        self.assertEqual(twin.km_per_l(5), 20)
        self.assertEqual(twin.km_per_l(twin.MIN_L100), 200)       # fronteira do limiar é válida
        self.assertIsNone(twin.km_per_l(5, 0))                     # parado
        self.assertIsNone(twin.km_per_l(5, twin.STOPPED_KMH))      # <= limiar = parado
        self.assertEqual(twin.km_per_l(5, 3.1), 20)
        self.assertEqual(twin.km_per_l(5, None), 20)               # velocidade desconhecida não bloqueia a conversão

    def test_media_acumulada_prefere_distancia_e_combustivel(self):
        self.assertEqual(twin.avg_km_per_l(100, 5, 8), 20)         # distância/combustível vence o valor da fonte
        self.assertEqual(twin.avg_km_per_l(None, None, 8), 12.5)   # senão converte a média em L/100
        self.assertIsNone(twin.avg_km_per_l(0, 0, 0))
        self.assertIsNone(twin.avg_km_per_l())

    def test_provider_expoe_km_por_litro(self):
        sc = load_scenario(TWIN / "scenarios" / "short_trip.json")
        p = TwinProvider(sc, t0=0, loop=False)
        self.assertIsNone(p.snapshot_at(1000)["instant_consumption_kmpl"])           # parado: indisponível
        s = p.snapshot_at(14000)                                                      # 8,6 L/100 a 45 km/h
        self.assertAlmostEqual(s["instant_consumption_kmpl"], 100 / 8.6, places=9)
        self.assertIsNone(p.snapshot_at(32000)["instant_consumption_kmpl"])           # stale: nunca mostra o velho


class TestPortasEAberturas(unittest.TestCase):
    """OPEN/CLOSED somente com evidência válida; todo o resto UNKNOWN. Cenários antigos seguem válidos."""

    def _snap(self, name, t):
        return TwinProvider(load_scenario(TWIN / "scenarios" / f"{name}.json"), t0=0, loop=False).snapshot_at(t)

    def test_door_state_tri_estado(self):
        S = lambda st, v=None: {"status": st, "value": v}
        self.assertEqual(twin.door_state(S("valid", True)), "OPEN")
        self.assertEqual(twin.door_state(S("valid", False)), "CLOSED")
        for sig in (S("stale", True), S("stale", False), S("unavailable"), S("no_data"), S("valid", None), S("valid", 1), None, {}):
            self.assertEqual(twin.door_state(sig), "UNKNOWN", repr(sig))

    def test_catalogo_inclui_sinais_novos_opcionais(self):
        cat = twin.catalog()
        for sid in ("lights.turn_left", "lights.turn_right", *("parking." + p for p in twin.PARKING_SECTORS)):
            self.assertIn(sid, cat)
        self.assertEqual(len(twin.PARKING_SECTORS), 8)
        self.assertEqual((cat["parking.rear_2"]["min"], cat["parking.rear_2"]["max"]), (0, 4))   # nível, não metros
        self.assertEqual(cat["parking.rear_2"]["unit"], "level")

    def test_cenarios_antigos_sem_sinais_novos_ficam_validos(self):
        for n in ("short_trip", "highway", "reverse", "shutdown", "invalid_data"):
            sc = load_scenario(TWIN / "scenarios" / f"{n}.json")
            self.assertFalse(any(k.startswith(("parking.", "lights.turn")) for k in sc.signals), n)
        snap = self._snap("short_trip", 4000)
        self.assertEqual(snap["door_states"]["front_left"], "OPEN")          # evidência válida (porta aberta parado)
        self.assertEqual(snap["door_states"]["trunk"], "CLOSED")
        self.assertEqual(set(snap["parking"].values()), {None})              # sem o sinal: nunca inventado
        self.assertEqual((snap["lights"]["turn_left"], snap["lights"]["turn_right"]), (None, None))
        self.assertEqual(self._snap("short_trip", 500)["door_states"], {d: "UNKNOWN" for d in twin.DOORS})

    def test_multiplas_aberturas_e_desconhecido_parcial(self):
        s = self._snap("door_multiple", 8000)
        self.assertEqual([d for d, v in s["door_states"].items() if v == "OPEN"], ["front_left", "rear_right", "trunk"])
        s = self._snap("door_stale", 8001)
        self.assertEqual(set(s["door_states"].values()), {"UNKNOWN"})
        self.assertIsNone(s["doors"]["front_left"])                          # valor velho nunca vira OPEN
        self.assertIn("doors.front_left", s["twin"]["stale"])
        s = self._snap("door_stale", 3000)                                    # parcial: trunk indisponível, demais com evidência
        self.assertEqual((s["door_states"]["front_left"], s["door_states"]["trunk"], s["door_states"]["hood"]), ("OPEN", "UNKNOWN", "CLOSED"))

    def test_retomada_traz_estado_atual_sem_depender_de_borda(self):
        self.assertEqual(self._snap("door_resume", 11999)["door_states"]["front_left"], "UNKNOWN")
        self.assertEqual(self._snap("door_resume", 12000)["door_states"]["front_left"], "OPEN")

    def test_door_bounce_eventos_brutos_sem_debounce(self):
        sc = load_scenario(TWIN / "scenarios" / "door_bounce.json")
        seq = [twin.door_state(sc.state(t)["signals"]["doors.front_left"]) for t in (3100, 3300, 3500, 3700, 3900, 4100)]
        self.assertEqual(seq, ["OPEN", "CLOSED", "OPEN", "CLOSED", "OPEN", "CLOSED"])

    def test_door_moving_e_reverse_e_setas(self):
        s = self._snap("door_moving", 9000)
        self.assertEqual((s["speed_kmh"], s["door_states"]["front_left"]), (40, "OPEN"))
        self.assertIs(self._snap("door_moving", 6000)["lights"]["turn_left"], True)
        self.assertIs(self._snap("door_moving", 14000)["lights"]["turn_right"], True)
        s = self._snap("door_reverse", 8000)
        self.assertEqual((s["reverse"], s["door_states"]["rear_right"], s["door_states"]["trunk"]), (True, "OPEN", "OPEN"))

    def test_projecao_externa_e_canal_adjacente(self):
        seq = [self._snap("projection_external", t)["twin"]["adjacent"]["projection"] for t in (2500, 4000, 6000, 14000)]
        self.assertEqual([None if a is None else a["value"] for a in seq], [None, "connecting", "connected", "disconnected"])
        self.assertNotIn('"projection"', json.dumps(load_scenario(TWIN / "scenarios" / "projection_external.json").state(6000)))

    def test_estacionamento_parcial_por_nivel(self):
        s = self._snap("parking_partial", 8001)
        self.assertEqual(s["parking"]["rear_2"], 3)
        self.assertIsNone(s["parking"]["rear_4"])                         # stale: sem valor
        self.assertIsNone(s["parking"]["front_2"])                       # unavailable
        self.assertIn("parking.rear_4", s["twin"]["stale"])
        self.assertIn("parking.front_2", s["twin"]["unavailable"])
        self.assertIn("parking.front_1", s["twin"]["no_data"])
        self.assertEqual(self._snap("parking_partial", 1000)["parking"]["rear_2"], 0)   # zero é dado válido
        for t in range(0, 17000, 500):                                       # só níveis inteiros 0..4 ou None
            for v in self._snap("parking_partial", t)["parking"].values():
                self.assertTrue(v is None or (0 <= v <= 4 and float(v).is_integer()))

    def test_sinais_novos_validam_faixa_e_tipo(self):
        sig = {k: twin.catalog()[k] for k in ("parking.rear_2", "doors.front_left")}
        sc = mini([{"t_ms": 0, "signal": "parking.rear_2", "value": 5},
                   {"t_ms": 0, "signal": "parking.rear_2", "value": -1},
                   {"t_ms": 0, "signal": "doors.front_left", "value": "open"},
                   {"t_ms": 0, "signal": "parking.rear_2", "value": 2}], sig)
        self.assertEqual([r["reason"] for r in sc.rejects], ["out_of_range", "out_of_range", "bad_type"])
        self.assertEqual(sc.state(0)["signals"]["parking.rear_2"]["value"], 2)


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
