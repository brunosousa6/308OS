"""Portão do book de telas (auditoria vc41, item 4): sonda ausente nunca é "ok"; capturas idênticas são apontadas."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))

try:
    import screen_book  # requer Pillow
except ImportError:  # pragma: no cover - ambiente sem Pillow
    screen_book = None


@unittest.skipIf(screen_book is None, "Pillow ausente")
class ScreenBookGate(unittest.TestCase):
    def test_sonda_none_nao_executada(self):
        msg, alert = screen_book.probe_line(None)
        self.assertEqual(msg, "sonda: NÃO EXECUTADA")
        self.assertTrue(alert)

    def test_sonda_zerada_ok_com_contagem(self):
        msg, alert = screen_book.probe_line({"small_touch_lt48dp": 0, "ellipsis_or_overflow": 0})
        self.assertEqual(msg, "sonda: ok (2 verificações)")
        self.assertFalse(alert)

    def test_sonda_com_alerta(self):
        msg, alert = screen_book.probe_line({"ellipsis_or_overflow": 2, "outside_1024x600": 0})
        self.assertIn("texto cortado/reticências ×2", msg)
        self.assertTrue(alert)

    def test_sonda_overlap_tem_rotulo_proprio(self):
        msg, alert = screen_book.probe_line({"overlap": 3, "small_touch_lt48dp": 0})
        self.assertIn("textos/controles sobrepostos ×3", msg)
        self.assertNotIn("overlap", msg)
        self.assertTrue(alert)
        self.assertFalse(screen_book.probe_line({"overlap": 0})[1])

    def test_audit_lacunas_e_hash_identico(self):
        cases = [
            {"case": "R2-01", "png_sha256": "aa", "probe_counts": None},
            {"case": "R2-03", "png_sha256": "aa", "probe_counts": {"x": 0}},
            {"case": "R2-04", "png_sha256": "bb", "probe_counts": {"x": 0}},
        ]
        g = screen_book.audit(cases)
        self.assertEqual(g["probe_missing"], ["R2-01"])
        self.assertEqual(g["identical_png"], [["R2-01", "R2-03"]])

    def test_par_identico_esperado_nao_reprova(self):
        cases = [{"case": "R2-01-home-v2-noite-cheia", "png_sha256": "aa", "probe_counts": {}},
                 {"case": "R2-03-home-v2-dia-cheia", "png_sha256": "aa", "probe_counts": {}}]
        g = screen_book.audit(cases)
        self.assertEqual(g["identical_png"], [])
        self.assertEqual(g["identical_expected"], [["R2-01-home-v2-noite-cheia", "R2-03-home-v2-dia-cheia"]])

    def test_audit_limpo(self):
        g = screen_book.audit([{"case": "A", "png_sha256": "1", "probe_counts": {}}])
        self.assertEqual(g, {"probe_missing": [], "identical_png": [], "identical_expected": []})


if __name__ == "__main__":
    unittest.main()
