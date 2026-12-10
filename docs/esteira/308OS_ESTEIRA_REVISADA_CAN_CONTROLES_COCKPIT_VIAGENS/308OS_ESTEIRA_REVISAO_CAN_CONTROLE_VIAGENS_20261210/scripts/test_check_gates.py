#!/usr/bin/env python3
import copy
import json
import pathlib
import unittest
from check_gates import OFFLINE, assess

ROOT = pathlib.Path(__file__).resolve().parent.parent
D = json.loads((ROOT / "modelos/gates_06_TEMPLATE.json").read_text(encoding="utf-8"))


class GateTests(unittest.TestCase):
    def test_template_structure_ok(self):
        self.assertEqual([], assess(D, "structure"))

    def test_template_offline_fails(self):
        self.assertTrue(assess(D, "offline"))

    def test_template_flash_fails(self):
        self.assertTrue(any("FLASH BLOQUEADO" in e for e in assess(D, "flash")))

    def test_missing_gate_fails(self):
        d = copy.deepcopy(D)
        d["gates"] = [g for g in d["gates"] if g["id"] != "G12"]
        self.assertTrue(any("gate ausente" in e for e in assess(d, "structure")))

    def test_duplicate_gate_fails(self):
        d = copy.deepcopy(D)
        d["gates"].append(dict(d["gates"][0]))
        self.assertTrue(any("duplicado" in e for e in assess(d, "structure")))

    def test_fake_offline_passes_but_flash_still_fails(self):
        d = copy.deepcopy(D)
        for v in d["gates"]:
            if v["id"] in OFFLINE:
                v.update(status="PASSOU_OFFLINE", evidence="TESTE SINTETICO DE VERIFICADOR, NAO DO FIRMWARE")
        self.assertEqual([], assess(d, "offline"))
        self.assertTrue(any("G12" in e for e in assess(d, "flash")))

    def test_query_field_gate_requires_actual_field(self):
        d = copy.deepcopy(D)
        for v in d["gates"]:
            if v["id"] in {"G01", "G02", "G03", "G04"}:
                v["status"] = "PASSOU_OFFLINE"
        self.assertTrue(any("G05" in e for e in assess(d, "query")))
        next(x for x in d["gates"] if x["id"] == "G05")["status"] = "PASSOU_CAMPO"
        self.assertEqual([], assess(d, "query"))

    def test_no_fake_release_without_evidence(self):
        d = copy.deepcopy(D)
        for v in d["gates"]:
            if v["id"] in OFFLINE:
                v["status"] = "PASSOU_OFFLINE"
        self.assertTrue(any("sem evidencia" in e for e in assess(d, "offline")))


if __name__ == "__main__":
    unittest.main()
