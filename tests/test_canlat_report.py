import sys, unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import canlat_report as c  # noqa: E402
FX = ROOT / "tests" / "fixtures" / "canlat_sintetico.txt"


class CanlatReport(unittest.TestCase):
    def test_resumo(self):
        r = c.summarize(*c.parse(FX.read_text(encoding="utf-8").splitlines()))
        self.assertEqual(r["summaries"], 2)
        self.assertEqual(r["events"], ["start", "stop"])
        self.assertEqual(r["segments"]["t0_t2_speed"]["med_max"], 450)
        self.assertEqual(r["segments"]["t0_t1"]["med_max"], 1)
        self.assertEqual(r["overrun_total"], 1)
        self.assertEqual(r["veredito"], "lento em t0_t2_speed")

    def test_sem_linhas_indeterminada(self):
        r = c.summarize(*c.parse(["12-07 x D/foo: nada"]))
        self.assertEqual(r["veredito"], "indeterminada")


if __name__ == "__main__":
    unittest.main()
