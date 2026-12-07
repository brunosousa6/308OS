import sys, unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import obd_goals as g  # noqa: E402
FX = ROOT / "tests" / "fixtures"


class ObdGoals(unittest.TestCase):
    def test_aprovado(self):
        r = g.evaluate([FX / "obd_goals_aprovado.txt"])
        self.assertEqual(r["connections"], 3)
        for k, v in r["summary"].items():
            self.assertEqual(v[0] if isinstance(v, tuple) else v, g.OK, k)
        self.assertEqual(r["summary"]["conexoes_com_DATA"][1], 3)

    def test_reprovado(self):
        r = g.evaluate([FX / "obd_goals_reprovado.txt"])
        s = r["summary"]
        self.assertEqual(s["reinit"], g.FAIL)
        self.assertEqual(s["start_to_data"], g.FAIL)
        self.assertEqual(s["ATDPN_A5"], g.FAIL)
        self.assertEqual(s["conexoes_com_DATA"][0], g.FAIL)
        self.assertEqual(r["atz_loop_max"], 3)

    def test_sem_dados(self):
        r = g.evaluate([FX / "obd_goals_semdados.txt"])
        self.assertEqual(r["connections"], 0)
        self.assertEqual(r["summary"]["start_to_data"], g.NA)
        self.assertEqual(r["summary"]["conexoes_com_DATA"][0], g.NA)


if __name__ == "__main__":
    unittest.main()
