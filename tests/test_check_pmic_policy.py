"""Testes do check_pmic_policy (fixtures sintéticas; nenhum dado real do dispositivo)."""
from __future__ import annotations

import importlib.util
import tempfile
import unittest
from pathlib import Path

_P = Path(__file__).resolve().parent.parent / "rom" / "a10" / "uboot" / "check_pmic_policy.py"
_spec = importlib.util.spec_from_file_location("check_pmic_policy", _P)
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

LIVE = """===== regulators
/sys/class/regulator/regulator.5 axp22_dcdc5 1500000 enabled
/sys/class/regulator/regulator.4 axp22_dcdc4 1200000 disabled
/sys/class/regulator/regulator.7 axp22_aldo1 3300000 enabled
/sys/class/regulator/regulator.8 axp22_aldo2 1800000 enabled
/sys/class/regulator/regulator.11 axp22_dldo2 3300000 enabled
/sys/class/regulator/regulator.13 axp22_dldo4 2500000 disabled
"""
LIVE_FULL = LIVE + "".join(
    f"/sys/class/regulator/regulator.{i} axp22_{n} 3000000 disabled\n"
    for i, n in enumerate(["dcdc1", "dcdc2", "dcdc3", "aldo3", "dldo1", "dldo3", "eldo1", "eldo2", "eldo3"], 30))


def rows(cfg_text, live=LIVE_FULL, patch=False):
    return {r["rail"]: r for r in cp.evaluate(cp.parse_config(cfg_text), cp.parse_live(live), patch)}


class PmicPolicyTests(unittest.TestCase):
    def test_parse(self):
        self.assertEqual(cp.parse_config("CONFIG_AXP_DCDC5_VOLT=1500\nCONFIG_AXP_ALDO1_VOLT=-1\n# x\nCONFIG_FOO=1\n"),
                         {"dcdc5": 1500, "aldo1": -1})
        self.assertEqual(cp.parse_live(LIVE)["dcdc5"], (1500000, True))
        self.assertEqual(cp.parse_live(LIVE)["dcdc4"], (1200000, False))

    def test_zero_turns_off_live_rail(self):
        r = rows("CONFIG_AXP_ALDO1_VOLT=0\nCONFIG_AXP_DCDC4_VOLT=0\n")
        self.assertTrue(r["aldo1"]["risk"])
        self.assertIn("DESLIGA", r["aldo1"]["verdict"])
        self.assertFalse(r["dcdc4"]["risk"])  # ja desligado

    def test_value_change_and_equal(self):
        r = rows("CONFIG_AXP_DCDC5_VOLT=1200\nCONFIG_AXP_ALDO2_VOLT=1800\n")
        self.assertTrue(r["dcdc5"]["risk"])
        self.assertFalse(r["aldo2"]["risk"])

    def test_enabling_disabled_rail_is_risk(self):
        self.assertTrue(rows("CONFIG_AXP_DLDO4_VOLT=0\nCONFIG_AXP_DLDO3_VOLT=3300\n", LIVE_FULL.replace("dldo3 3000000", "dldo3 3300000"))["dldo3"]["risk"])

    def test_board_c_grouping(self):
        # DLDO2 so e chamado se DLDO1_VOLT existir; sem DLDO1 nao ha chamada
        r = rows("CONFIG_AXP_DLDO2_VOLT=0\n")
        self.assertIsNone(r["dldo2"]["config_mv"])
        self.assertFalse(r["dldo2"]["risk"])
        r = rows("CONFIG_AXP_DLDO1_VOLT=0\nCONFIG_AXP_DLDO2_VOLT=0\n")
        self.assertTrue(r["dldo2"]["risk"])

    def test_absent_is_not_zero_and_negative(self):
        self.assertFalse(rows("CONFIG_AXP_DCDC5_VOLT=1500\n")["aldo1"]["risk"])
        self.assertTrue(rows("CONFIG_AXP_ALDO1_VOLT=-1\n")["aldo1"]["risk"])
        self.assertFalse(rows("CONFIG_AXP_ALDO1_VOLT=-1\n", patch=True)["aldo1"]["risk"])

    def test_cli_exit_codes(self):
        with tempfile.TemporaryDirectory() as td:
            td = Path(td)
            (td / "c").write_text("CONFIG_AXP_ALDO1_VOLT=0\n")
            (td / "l").write_text(LIVE_FULL)
            self.assertEqual(cp.main([str(td / "c"), "--live", str(td / "l"), "--out", str(td / "o")]), 2)
            self.assertIn("NAO GRAVAR", (td / "o").read_text())
            self.assertEqual(cp.main([str(td / "c"), "--live", str(td / "ausente")]), 3)
            (td / "l2").write_text(LIVE)  # faltam trilhos
            (td / "c2").write_text("CONFIG_AXP_DCDC5_VOLT=1500\nCONFIG_AXP_ALDO1_VOLT=3300\nCONFIG_AXP_DCDC1_VOLT=3300\n")
            self.assertEqual(cp.main([str(td / "c2"), "--live", str(td / "l2")]), 3)
            (td / "c3").write_text("CONFIG_AXP_DCDC5_VOLT=1500\n")
            self.assertEqual(cp.main([str(td / "c3"), "--live", str(td / "l")]), 0)
            self.assertEqual(cp.main([str(td / "nada"), "--live", str(td / "l")]), 4)


if __name__ == "__main__":
    unittest.main()
