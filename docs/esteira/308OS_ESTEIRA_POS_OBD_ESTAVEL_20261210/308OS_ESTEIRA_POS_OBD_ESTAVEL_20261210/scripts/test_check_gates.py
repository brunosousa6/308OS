import copy
import json
import unittest
from pathlib import Path
from check_gates import OFFLINE, check

BASE = Path(__file__).resolve().parents[1]


class GateTests(unittest.TestCase):
    def template(self):
        return json.loads((BASE / "modelos/gates_template.json").read_text(encoding="utf-8"))

    def test_template_nao_aceita_offline(self):
        self.assertTrue(check(self.template(), "offline"))

    def test_template_nao_aceita_flash(self):
        self.assertTrue(check(self.template(), "flash"))

    def test_passa_offline_mas_nao_flash(self):
        data = self.template()
        for item in data["gates"]:
            if item["id"] in OFFLINE:
                item["status"] = next(iter(OFFLINE[item["id"]]))
                item["evidence"] = "teste-verificado-com-hash-ou-log"
        self.assertFalse(check(data, "offline"))
        self.assertTrue(check(data, "flash"))

    def test_flash_exige_gate_14_com_evidencia(self):
        data = self.template()
        for item in data["gates"]:
            if item["id"] in OFFLINE:
                item["status"] = next(iter(OFFLINE[item["id"]]))
            if item["id"] == "G14":
                item["status"] = "PASSOU_CAMPO"
            item["evidence"] = "hash-ou-log-local-verificavel"
        self.assertFalse(check(data, "flash"))
        data["gates"][-2]["evidence"] = ""
        self.assertTrue(check(data, "flash"))

    def test_rejeita_gate_duplicado(self):
        data = self.template()
        data["gates"].append(copy.deepcopy(data["gates"][0]))
        self.assertTrue(any("duplicado" in x for x in check(data, "offline")))


if __name__ == "__main__":
    unittest.main()
