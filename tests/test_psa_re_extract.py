"""Testes do extrator do PSA-RE (tools/psa_re_extract.py).

Offline e sintético: usa a mini-árvore em tests/fixtures/psa/clone (NÃO é dado do PSA-RE). Nada toca a rede nem executa
código do clone. Os JSON versionados em vehicle/psa/ (quando existem) recebem verificações de segurança/proveniência.
"""
import io
import json
import re
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))

import psa_re_extract as P  # noqa: E402

CLONE = ROOT / "tests" / "fixtures" / "psa" / "clone"
VEHICLE_PSA = ROOT / "vehicle" / "psa"
DATE = "2026-12-04"
COMMIT = "0" * 40


def build(**kw):
    repo = P.PsaRepo(CLONE)
    meta = P.make_meta(COMMIT, DATE)
    args = dict(car="T7", code="T71", variant=None, ecu="CMM/ME749_EC5")
    args.update(kw)
    sig = P.build_signals_doc(repo, meta, args["car"], args["code"], args["variant"], ["HS.IS", "LS.CONF", "LS.CAR"], args["ecu"])
    diag = P.build_diag_doc(repo, meta, args["car"], args["code"], args["variant"], args["ecu"])
    P.merge_coverage(sig, diag)
    return repo, sig, diag


def sigs_of(doc, bus):
    return {s["name"]: (m, s) for m in doc["buses"][bus]["messages"] for s in m["signals"]}


class YamlLiteTests(unittest.TestCase):
    def test_scalars_and_structures(self):
        d = P.loads("a: 0x1F\nb: 0.125\nc: 'it''s # not a comment'  # comment\nd: [0x11, 'x', 3]\n"
                    "e:\n  - k: 1\n    j: two\n  - 'z'\nf: -40\ng: null\nh: true\n", "t.yml")
        self.assertEqual(d["a"], 31)
        self.assertEqual(d["b"], 0.125)
        self.assertEqual(d["c"], "it's # not a comment")
        self.assertEqual(d["d"], [17, "x", 3])
        self.assertEqual(d["e"], [{"k": 1, "j": "two"}, "z"])
        self.assertEqual((d["f"], d["g"], d["h"]), (-40, None, True))

    def test_hex_keys_and_seq_at_same_indent(self):
        d = P.loads("values:\n  0x00:\n    en: 'Off'\n  0x01:\n    en: 'On'\nlist:\n- a\n- b\n", "t.yml")
        self.assertEqual(d["values"], {0: {"en": "Off"}, 1: {"en": "On"}})
        self.assertEqual(d["list"], ["a", "b"])

    def test_bits_always_text(self):
        d = P.loads("s:\n  bits: 8.0\n  other: 8.0\n", "t.yml")
        self.assertEqual(d["s"]["bits"], "8.0")
        self.assertIsInstance(d["s"]["other"], float)

    def test_block_scalar(self):
        d = P.loads("k: |\n  linha1\n  linha2\nnext: 1\n", "t.yml")
        self.assertEqual(d["k"], "linha1\nlinha2\n")
        self.assertEqual(d["next"], 1)

    def test_fails_loudly_with_file_and_line(self):
        for text, needle in (("a: 1\na: 2\n", "duplicada"), ("a:\n\tb: 1\n", "tabula"), ("a: &x 1\n", "âncoras"),
                             ("../V344/dtcs.yml\n", "esperado"), ("a: 'aberta\n", "aspas")):
            with self.subTest(text=text):
                with self.assertRaises(P.YamlLiteError) as cm:
                    P.loads(text, "arq.yml")
                self.assertIn("arq.yml:", str(cm.exception))
                self.assertIn(needle, str(cm.exception))

    def test_matches_pyyaml_on_fixtures_when_available(self):
        try:
            import yaml  # noqa: F401
        except ImportError:
            self.skipTest("PyYAML ausente (só usado como oráculo opcional)")

        def norm(x, key=None):
            if isinstance(x, dict):
                return {k: norm(v, k) for k, v in x.items()}
            if isinstance(x, list):
                return [norm(v) for v in x]
            return str(x) if key == "bits" else x
        files = sorted(CLONE.rglob("*.yml"))
        self.assertGreater(len(files), 15)
        for f in files:
            with self.subTest(file=f.name):
                ref = yaml.safe_load(f.read_text(encoding="utf-8"))
                self.assertEqual(norm(P.load_file(f)), norm(ref))


class BitsAndScalingTests(unittest.TestCase):
    def test_bits_width(self):
        for bits, width in (("1.7-1.0", 8), ("1.7-2.0", 16), ("2.7-5.0", 32), ("8.0", 1), ("3.5-3.2", 4), ("21.7-22.0", 16)):
            self.assertEqual(P.bits_width(bits), width, bits)

    def test_bits_rejects_unknown_formats(self):
        for bad in ("1.7-1.0-n", "1.8", "0.7", "3.0-2.0", "abc", "1.7-2", 8.0, None, "1.1-1.5"):
            with self.subTest(bits=bad):
                with self.assertRaises(P.BitsError):
                    P.bits_width(bad)

    def test_raw_to_physical_and_defaults(self):
        self.assertEqual(P.raw_to_physical(0xFFFF, 0.125), 8191.875)
        self.assertEqual(P.raw_to_physical(100, None, -40), 60)          # fator padrão 1
        self.assertEqual(P.raw_to_physical(8, 0.75, -48), -42)
        self.assertEqual(P.raw_to_physical(255, 0.39), 99.45)
        self.assertEqual(P.raw_to_physical(7), 7)

    def test_physical_range_from_width(self):
        self.assertEqual(P.physical_range(8, None, -40), (-40, 215))
        self.assertEqual(P.physical_range(8, 0.75, -48), (-48, 143.25))
        self.assertEqual(P.physical_range(16, 0.125), (0, 8191.875))
        self.assertEqual(P.physical_range(8, 0.75, 0, signed=True), (-96, 95.25))

    def test_describe_signal_documented_vs_computed_range(self):
        doc = P.describe_signal("ENGINE_SPEED", {"bits": "1.7-2.0", "factor": 0.125, "min": 0, "max": 8191.75, "units": "rpm",
                                                 "invalid": 0xFFFF, "comment": {"en": "Engine  speed", "pt": "Regime"}})
        self.assertEqual((doc["range_source"], doc["max"], doc["width_bits"]), ("documented", 8191.75, 16))
        self.assertEqual((doc["units"], doc["invalid"], doc["comment_pt"]), ("rpm", 65535, "Regime"))
        self.assertEqual(doc["comment_en"], "Engine speed")
        comp = P.describe_signal("COOLANT", {"bits": "1.7-1.0", "offset": -40, "units": "°C"})
        self.assertEqual((comp["range_source"], comp["min"], comp["max"], comp["factor"]), ("computed", -40, 215, 1))
        enum = P.describe_signal("S", {"bits": "1.7-1.6", "type": "enum", "values": {0: {"en": "Off"}, 3: {"unused": True}}})
        self.assertNotIn("min", enum)
        self.assertEqual(enum["values"], {"0x00": "Off"})

    def test_describe_signal_requires_valid_bits(self):
        with self.assertRaises(P.BitsError):
            P.describe_signal("X", {"bits": "1.7-1.0-3"})
        with self.assertRaises(P.BitsError):
            P.describe_signal("X", {})


class FilterTests(unittest.TestCase):
    def cats(self, frame, name, comment=""):
        return {c for c, _ in P.match_categories(frame, name, comment)}

    def test_positive_matches(self):
        self.assertIn("engine_rpm", self.cats("F", "ENGINE_SPEED"))
        self.assertIn("coolant_temp", self.cats("F", "ENGINE_COOLANT_TEMPERATURE"))
        self.assertIn("map", self.cats("F", "INTAKE_MANIFOLD_PRESSURE"))
        self.assertIn("ethanol_percent", self.cats("F", "PERCENTAGE_OF_ALCOHOL"))
        self.assertIn("odometer", self.cats("F", "TOTAL_MILEAGE"))
        self.assertIn("doors", self.cats("F", "FRONT_LEFT_DOOR_STATUS"))
        self.assertIn("outside_temp", self.cats("F", "EXTERNAL_TEMPERATURE"))

    def test_noise_is_excluded(self):
        self.assertEqual(self.cats("F", "AVERAGE_SPEED_FRONTAL_CRASH_N1"), set())
        self.assertNotIn("intake_air_temp", self.cats("F", "BLOWN_AIR_TEMPERATURE_1"))
        self.assertEqual(self.cats("F", "FRONT_LEFT_LOW_BEAM_OUTPUT_COUNTER"), set())
        self.assertNotIn("engine_rpm", self.cats("F", "ENGINE_SPEED_SETPOINT"))
        self.assertNotIn("ignition", self.cats("F", "DRIVER_DOOR_OPEN_CONTACT"))

    def test_frame_level_match(self):
        self.assertEqual(P.match_categories("STEERING_WHEEL_COMMANDS", "NEXT_TRACK"), [("steering_wheel_controls", "frame")])
        self.assertEqual(P.match_categories("OTHER_FRAME", "NEXT_TRACK"), [])
        self.assertIn(("trip", "frame"), P.match_categories("TRIP_FIRST_INFOS", "MEAN_SPEED"))

    def test_requested_categories_are_36_and_speed_is_extra(self):
        self.assertEqual(len(P.REQUESTED_CATEGORY_IDS), 36)
        self.assertNotIn("vehicle_speed", P.REQUESTED_CATEGORY_IDS)
        self.assertIn("vehicle_speed", P.CATEGORY_IDS)


class InheritanceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.repo, cls.sig, cls.diag = build()

    def test_chain_and_parent_field(self):
        self.assertEqual(self.repo.chain("AEE2004.ev"), ["AEE2004.ev", "AEE2004.full"])
        inh = self.sig["architecture"]["inheritance"]
        self.assertEqual((inh["parent_field"], inh["chain"]), ("full", ["AEE2004.ev", "AEE2004.full"]))
        self.assertEqual(self.sig["architecture"]["variant"], "AEE2004.ev")

    def test_version_selected_by_body_code(self):
        self.assertEqual(self.sig["architecture"]["car_version"], "hatch_sw_sedan")
        with self.assertRaises(P.PsaRepoError):
            P.PsaRepo(CLONE).car_version("T7", code="T00")

    def test_buses_inherited_and_overridden(self):
        buses = self.repo.buses("AEE2004.ev")
        self.assertEqual(set(buses), {"HS.IS", "HS.LAS", "LS.CAR", "LS.CONF"})
        self.assertEqual(buses["HS.IS"]["defined_in"], "AEE2004.full")
        self.assertEqual(buses["HS.LAS"]["defined_in"], "AEE2004.ev")
        self.assertEqual((buses["LS.CAR"]["bitrate_kbps"], buses["HS.IS"]["bitrate_kbps"]), (125, 500))

    def test_frames_override_by_file_key_not_by_id(self):
        frames = self.repo.frames("AEE2004.ev", "HS.IS")
        self.assertEqual(set(frames), {"208", "208_ALT", "26C", "488"})
        self.assertEqual((frames["208"]["defined_in"], frames["208"]["overrides_parent"]), ("AEE2004.ev", True))
        self.assertEqual(frames["208"]["data"]["name"], "ENGINE_HYBRID_DYNAMIC_DATA")   # o filho venceu
        self.assertEqual((frames["208_ALT"]["defined_in"], frames["208_ALT"]["overrides_parent"]), ("AEE2004.full", False))
        self.assertEqual(frames["488"]["defined_in"], "AEE2004.full")                   # só do pai: herdado
        only_full = self.repo.frames("AEE2004.full", "HS.IS")
        self.assertEqual(only_full["208"]["data"]["name"], "ENGINE_DATA")                # a variante full não muda

    def test_node_merge_child_first_and_union(self):
        nodes = self.repo.nodes("AEE2004.ev")
        bsi = nodes["BSI"]
        self.assertEqual(bsi["name"]["en"], "Body control module (evolved)")        # filho primeiro
        self.assertEqual(bsi["bus"], ["LS.CAR", "HS.IS", "LS.CONF"])                # união, filho antes
        self.assertEqual(bsi["alt"], ["VSM", "BCM"])                                # nulo no filho -> herdado
        self.assertEqual(bsi["diag"]["request_id"], 0x752)
        self.assertEqual(bsi["_defined_in"], ["AEE2004.ev", "AEE2004.full"])
        self.assertEqual(nodes["CMM"]["_defined_in"], ["AEE2004.full"])

    def test_t7_nodes_listed_and_foreign_node_not(self):
        names = [n["name"] for n in self.sig["architecture"]["nodes"]]
        self.assertEqual(names, ["ABS", "BSI", "CMB", "CMM", "HDC"])
        self.assertNotIn("GAS", names)
        self.assertEqual(self.sig["architecture"]["nodes_declared_but_without_definition"], [])

    def test_ecu_found_through_chain_and_listed_models(self):
        self.assertEqual(self.diag["ecu"]["variant_dir"], "AEE2004.ev")
        self.assertIn("ME749_EC5", self.sig["architecture"]["ecu_models"]["CMM"])
        with self.assertRaises(P.PsaRepoError):
            P.PsaRepo(CLONE).diag_dir("AEE2004.ev", "CMM", "NAO_EXISTE")

    def test_bare_path_file_fails_loudly_like_unresolved_symlink(self):
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "architectures.yml").write_text("A:\n  full: {}\n", encoding="utf-8")
            (Path(tmp) / "nodes").mkdir()
            (Path(tmp) / "nodes" / "A.full.yml").write_text("../outro/arquivo.yml\n", encoding="utf-8")
            with self.assertRaises(P.YamlLiteError):
                P.PsaRepo(tmp).nodes("A.full")
        with self.assertRaises(P.PsaRepoError):
            P.PsaRepo(CLONE / "cars")


class SignalExtractionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.repo, cls.sig, cls.diag = build()

    def test_message_and_signal_fields(self):
        m, s = sigs_of(self.sig, "HS.IS")["ENGINE_SPEED"]
        self.assertEqual((m["id"], m["key"], m["name"]), ("0x208", "208", "ENGINE_HYBRID_DYNAMIC_DATA"))
        self.assertEqual((m["period"], m["senders"], m["sender_in_t7"]), (["10ms"], ["CMM", "PIU"], True))
        self.assertEqual((m["defined_in"], m["overrides_parent"]), ("AEE2004.ev", True))
        self.assertEqual((s["bits"], s["width_bits"], s["factor"], s["units"], s["range_source"]), ("1.7-2.0", 16, 0.125, "rpm", "documented"))
        self.assertEqual(s["categories"], ["engine_rpm"])
        self.assertNotIn("RESERVED_1", sigs_of(self.sig, "HS.IS"))          # unused fora

    def test_inherited_frame_signals_with_offset_and_computed_range(self):
        _, s = sigs_of(self.sig, "HS.IS")["ENGINE_COOLANT_TEMPERATURE"]
        self.assertEqual((s["offset"], s["factor"], s["min"], s["max"], s["range_source"]), (-40, 1, -40, 215, "computed"))
        self.assertEqual(s["units"], "°C")

    def test_old_parent_signal_does_not_leak_when_overridden(self):
        self.assertNotIn("ENGINE_DATA", [m["name"] for m in self.sig["buses"]["HS.IS"]["messages"]])
        m, s = sigs_of(self.sig, "HS.IS")["INTAKE_MANIFOLD_PRESSURE"]                   # 208_ALT sobrevive ao lado do 208 do ev
        self.assertEqual(m["key"], "208_ALT")

    def test_foreign_sender_frames_are_dropped(self):
        self.assertNotIn("IGNITION_ADVANCE_APPLIED", sigs_of(self.sig, "HS.IS"))
        self.assertEqual(self.sig["filter"]["excluded_signals_foreign_senders"], 1)

    def test_crash_noise_not_listed(self):
        self.assertNotIn("AVERAGE_SPEED_FRONTAL_CRASH_N1", sigs_of(self.sig, "HS.IS"))

    def test_bool_bits_unquoted_stays_text_and_width_one(self):
        _, s = sigs_of(self.sig, "LS.CAR")["REVERSE_STATUS"]
        self.assertEqual((s["bits"], s["width_bits"], s["type"]), ("6.0", 1, "bool"))

    def test_enum_values_and_matched_by_frame(self):
        _, s = sigs_of(self.sig, "LS.CAR")["MAIN_STATUS"]
        self.assertEqual(s["values"], {"0x00": "Ignition off", "0x01": "Ignition on"})
        _, w = sigs_of(self.sig, "LS.CAR")["NEXT_TRACK"]
        self.assertEqual((w["categories"], w["matched_by"]), (["steering_wheel_controls"], ["frame"]))

    def test_extended_id_format(self):
        m, _ = sigs_of(self.sig, "LS.CONF")["AC_ENABLED_STATUS"]
        self.assertEqual(m["id"], "0x00000859")
        self.assertTrue(m["extended"])
        self.assertTrue(sigs_of(self.sig, "LS.CAR")["TOTAL_MILEAGE"][0]["id"].startswith("0x0"))

    def test_bus_stats(self):
        hs = self.sig["buses"]["HS.IS"]
        self.assertEqual((hs["messages_total"], hs["messages_from_parent"], hs["messages_overriding_parent"]), (4, 3, 1))
        self.assertEqual((hs["protocol"], hs["bitrate_kbps"]), ("CAN", 500))

    def test_coverage_counts_can_and_diag(self):
        cov = self.sig["coverage"]
        self.assertEqual(cov["engine_rpm"]["status"], "can+diag")
        self.assertEqual(cov["ethanol_percent"]["status"], "diag")
        self.assertEqual(cov["ethanol_percent"]["diag_params"], ["0xC0:ALCOHOL_METER", "0xC0:PERCENTAGE_OF_ALCOHOL"])
        self.assertEqual(cov["throttle"]["status"], "diag")
        self.assertEqual(cov["injection_time"]["status"], "missing")
        summary = self.sig["coverage_summary"]
        self.assertEqual(summary["requested_total"], 36)
        self.assertIn("injection_time", summary["missing"])
        self.assertIn("ethanol_percent", summary["only_diag"])


class ServiceClassificationTests(unittest.TestCase):
    def test_unknown_service_is_forbidden_by_default(self):
        c = P.classify_service(0x99)
        self.assertEqual((c["status"], c["read_only"], c["usable"]), ("forbidden", False, False))
        self.assertIn("proibido por padrão", c["reason"])

    def test_write_actuation_reset_clear_programming_are_forbidden(self):
        for sid in (0x10, 0x11, 0x14, 0x27, 0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x3B, 0x3D, 0x85):
            with self.subTest(sid=hex(sid)):
                c = P.classify_service(sid)
                self.assertEqual((c["status"], c["read_only"], c["usable"]), ("forbidden", False, False))

    def test_read_and_session_services(self):
        for sid in (0x17, 0x21, 0x22):
            self.assertEqual(P.classify_service(sid)["status"], "read")
            self.assertTrue(P.classify_service(sid)["read_only"])
        for sid in (0x3E, 0x81, 0x82):
            self.assertEqual(P.classify_service(sid)["status"], "session")


class DiagExtractionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.repo, cls.sig, cls.diag = build()

    def test_services_marked_and_named_from_kwp_first(self):
        by = {s["id"]: s for s in self.diag["services"]}
        self.assertEqual(set(by), {"0x11", "0x14", "0x17", "0x21", "0x27", "0x30", "0x31", "0x34", "0x3E", "0x99"})
        self.assertEqual((by["0x21"]["status"], by["0x21"]["read_only"]), ("read", True))
        self.assertEqual(by["0x11"]["name"], "WRONG_NAME_SHOULD_NOT_WIN")        # KWP-PSA2000 antes do UDS (ordem documentada)
        self.assertEqual(by["0x27"]["name"], "SECURITY_ACCESS")                  # só no UDS: nome de fallback
        for sid in ("0x11", "0x14", "0x27", "0x30", "0x31", "0x34", "0x99"):
            self.assertEqual((by[sid]["status"], by[sid]["usable"]), ("forbidden", False), sid)
        self.assertEqual(by["0x3E"]["status"], "session")
        self.assertIsNone(by["0x99"]["name"])

    def test_forbidden_section_lists_actuation_by_name_only(self):
        f = self.diag["forbidden"]
        self.assertEqual([i["name"] for i in f["ioctls"]], ["INJECTOR_1"])
        self.assertEqual([r["name"] for r in f["routines"]], ["ROUTINE_28"])
        self.assertEqual([r["id"] for r in f["resets"]], ["0xD2"])
        self.assertEqual([s["level"] for s in f["security_access"]], ["0x83"])
        self.assertIn("0x14", f["dtc_clear"])
        text = json.dumps(self.diag["read_parameters"])
        self.assertNotIn("INJECTOR_1", text)
        self.assertNotIn("ROUTINE_28", text)

    def test_read_parameters_and_writable_lid_flagged(self):
        rp = self.diag["read_parameters"]
        self.assertEqual((rp["lid_count"], rp["live_lid_count"], rp["param_count"]), (2, 1, 6))
        c0 = next(x for x in rp["lids"] if x["lid"] == "0xC0")
        self.assertEqual((c0["read_request"], c0["kind"], c0["length_bytes"]), ("21 C0", "live", 32))
        p = {x["name"]: x for x in c0["params"]}
        self.assertEqual((p["ENGINE_SPEED"]["factor"], p["ENGINE_SPEED"]["max"]), (40, 10200))
        self.assertEqual((p["COOLANT_TEMPERATURE"]["offset"], p["COOLANT_TEMPERATURE"]["min"], p["COOLANT_TEMPERATURE"]["max"]), (-48, -48, 143.25))
        self.assertEqual((p["THROTTLE_ANGLE"]["min"], p["THROTTLE_ANGLE"]["max"]), (-128, 127))
        self.assertEqual((p["PERCENTAGE_OF_ALCOHOL"]["max"], p["PERCENTAGE_OF_ALCOHOL"]["units"]), (99.45, "%"))
        self.assertEqual(p["ALCOHOL_METER"]["width_bits"], 16)
        self.assertEqual(p["PERCENTAGE_OF_ALCOHOL"]["categories"], ["ethanol_percent"])
        self.assertEqual([x["lid"] for x in self.diag["forbidden"]["write_lids"]], ["0xB1"])

    def test_protocol_mismatch_recorded_not_resolved(self):
        ecu = self.diag["ecu"]
        self.assertEqual(ecu["protocols_declared"], ["UDS", "KWP-PSA2000"])
        self.assertIn("NÃO VERIFICADO", ecu["protocol_consistency"])
        self.assertEqual((ecu["addressing"][0]["request_id"], ecu["addressing"][0]["response_id"]), ("0x6A8", "0x688"))
        self.assertEqual(ecu["variants_for_car"], [{"variant": "T7_V1", "parts": ["673297"]}])
        self.assertEqual(ecu["identification"]["request"], "21 FE")

    def test_dtcs_compact_and_sorted(self):
        d = self.diag["dtcs"]
        self.assertEqual(d["count"], 2)
        self.assertEqual([e["code"] for e in d["entries"]], ["P000A", "P0010"])
        self.assertEqual(d["entries"][0], {"code": "P000A", "raw": "000A", "name_en": "Inlet camshaft position fault"})

    def test_ecu_arg_must_be_node_slash_model(self):
        with self.assertRaises(P.PsaRepoError):
            P.build_diag_doc(self.repo, P.make_meta(COMMIT, DATE), "T7", "T71", None, "ME749_EC5")


class MetaAndOutputTests(unittest.TestCase):
    def test_header_fields(self):
        meta = P.make_meta(COMMIT, DATE, tree="b" * 40)
        self.assertEqual(meta["source"], "https://github.com/prototux/PSA-RE")
        self.assertEqual((meta["license"], meta["attribution"]), ("Apache-2.0", "PSA-RE by prototux and contributors"))
        self.assertEqual(meta["confidence"], "documentado no PSA-RE; não validado no veículo")
        self.assertEqual((meta["commit"], meta["tree"], meta["generated"], meta["simulated"]), (COMMIT, "b" * 40, DATE, False))
        self.assertIn("Raise", meta["disclaimer"])

    def test_dates(self):
        self.assertEqual(P._generation_date("2026-01-02"), "2026-01-02")
        with self.assertRaises(ValueError):
            P._generation_date("02/01/2026")

    def test_extract_is_deterministic_and_writes_both_files(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
            for out in (a, b):
                P.extract(CLONE, out, date=DATE, commit=COMMIT)
            for name in ("aee2004ev_signals.json", "me749_ec5_diag.json"):
                ba, bb = (Path(a) / name).read_bytes(), (Path(b) / name).read_bytes()
                self.assertEqual(ba, bb)
                self.assertTrue(ba.endswith(b"\n"))
                self.assertNotIn(b"\r", ba)
                data = json.loads(ba.decode("utf-8"))
                self.assertEqual(data["_meta"]["commit"], COMMIT)
                self.assertEqual(data["_meta"]["generated"], DATE)

    def test_dumps_roundtrips(self):
        obj = {"a": [1, {"b": "ç"}], "c": {"d": {"e": {"f": [1, 2]}}}, "g": []}
        self.assertEqual(json.loads(P.dumps(obj)), obj)
        self.assertEqual(json.loads(P.dumps(obj, depth=1)), obj)

    def test_git_head_read_without_git(self):
        with tempfile.TemporaryDirectory() as tmp:
            git = Path(tmp) / ".git"
            (git / "refs" / "heads").mkdir(parents=True)
            (git / "HEAD").write_text("ref: refs/heads/main\n", encoding="utf-8")
            (git / "refs" / "heads" / "main").write_text("a" * 40 + "\n", encoding="utf-8")
            (Path(tmp) / "architectures.yml").write_text("A:\n  full: {}\n", encoding="utf-8")
            self.assertEqual(P.PsaRepo(tmp).git_head(), "a" * 40)
        self.assertIsNone(P.PsaRepo(CLONE).git_head())

    def test_cli_ok_and_error(self):
        with tempfile.TemporaryDirectory() as out:
            buf = io.StringIO()
            with redirect_stdout(buf):
                rc = P.main([str(CLONE), "--out", out, "--date", DATE, "--commit", COMMIT])
            self.assertEqual(rc, 0)
            self.assertIn("candidatos:", buf.getvalue())
            self.assertTrue((Path(out) / "aee2004ev_signals.json").is_file())
        err = io.StringIO()
        with redirect_stderr(err):
            self.assertEqual(P.main([str(CLONE / "cars"), "--out", tempfile.gettempdir()]), 2)
        self.assertIn("ERRO", err.getvalue())


@unittest.skipUnless((VEHICLE_PSA / "me749_ec5_diag.json").is_file(), "vehicle/psa ainda não gerado")
class CommittedArtifactsTests(unittest.TestCase):
    """Salvaguardas sobre os JSON versionados (gerados do clone real do PSA-RE)."""

    @classmethod
    def setUpClass(cls):
        cls.sig = json.loads((VEHICLE_PSA / "aee2004ev_signals.json").read_text(encoding="utf-8"))
        cls.diag = json.loads((VEHICLE_PSA / "me749_ec5_diag.json").read_text(encoding="utf-8"))

    def test_provenance_header(self):
        for doc in (self.sig, self.diag):
            m = doc["_meta"]
            self.assertEqual(m["source"], "https://github.com/prototux/PSA-RE")
            self.assertRegex(m["commit"], r"^[0-9a-f]{40}$")
            self.assertEqual((m["license"], m["attribution"]), ("Apache-2.0", "PSA-RE by prototux and contributors"))
            self.assertEqual(m["confidence"], "documentado no PSA-RE; não validado no veículo")
            self.assertFalse(m["simulated"])
            self.assertRegex(m["generated"], r"^\d{4}-\d{2}-\d{2}$")
        self.assertTrue((VEHICLE_PSA / "LICENSE-PSA-RE").is_file())
        self.assertIn("Apache License", (VEHICLE_PSA / "LICENSE-PSA-RE").read_text(encoding="utf-8"))

    def test_only_whitelisted_services_are_usable(self):
        for s in self.diag["services"]:
            sid = int(s["id"], 16)
            expected = P.classify_service(sid)
            self.assertEqual((s["status"], s["usable"], s["read_only"]), (expected["status"], expected["usable"], expected["read_only"]), s["id"])
            if s["status"] == "forbidden":
                self.assertFalse(s["usable"])
        usable = {s["id"] for s in self.diag["services"] if s["usable"]}
        self.assertTrue(usable <= {"0x17", "0x21", "0x3E", "0x81", "0x82"})

    def test_forbidden_items_never_in_read_parameters(self):
        read_text = json.dumps(self.diag["read_parameters"])
        for item in self.diag["forbidden"]["ioctls"] + self.diag["forbidden"]["routines"]:
            self.assertNotIn(f'"name": "{item["name"]}"', read_text)
        for lid in self.diag["read_parameters"]["lids"]:
            self.assertEqual(lid["read_request"], f"21 {lid['lid'][2:]}")

    def test_signal_ids_are_hex_and_bits_valid(self):
        for bus, bd in self.sig["buses"].items():
            for m in bd["messages"]:
                self.assertRegex(m["id"], r"^0x[0-9A-F]{3}$|^0x[0-9A-F]{8}$")
                for s in m["signals"]:
                    self.assertEqual(P.bits_width(s["bits"]), s["width_bits"])
                    self.assertTrue(s["categories"])
        self.assertTrue(re.fullmatch(r"AEE2004\.ev", self.sig["architecture"]["variant"]))

    def test_size_stays_small(self):
        for name in ("aee2004ev_signals.json", "me749_ec5_diag.json"):
            self.assertLess((VEHICLE_PSA / name).stat().st_size, 200_000, name)


if __name__ == "__main__":
    unittest.main()
