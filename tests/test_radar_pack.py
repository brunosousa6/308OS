"""C22: testes do tools/radar_pack.py. Dados FICTICIOS (SIMULADO): nenhuma base real de radares entra no Git."""
import hashlib
import sys
import tempfile
import unittest
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import radar_pack as rp  # noqa: E402

H = "lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg\n"
# SIMULADO: coordenadas inventadas perto do centro do Brasil, sem relacao com radares reais
A = H + "-15.000100,-47.000100,FIXED,60,SIMULADO,1,,,90\n-15.000200,-47.000200,FIXED,,SIMULADO,1,,,\n-15.5,-47.5,FIXED,50,SIMULADO,0,,,\n"
B = H + "-15.000100,-47.000100,FIXED,60,SIMULADO,1,,,90\n-16.1,-48.1,MOBILE,80,SIMULADO,1,,,\n"


class RadarPack(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def _csv(self, rel, text, bom=False):
        p = self.dir / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes((("\ufeff" if bom else "") + text).encode("utf-8"))
        return str(p)

    def test_junta_dedup_e_meta(self):
        a, b = self._csv("PR/radares.csv", A, bom=True), self._csv("SC/radares.csv", B)
        out = self.dir / "saida"
        m = rp.pack([a, b], str(out), "abc123", "2026-12-13", today=date(2026, 12, 19))
        self.assertEqual(m["count"], "3")                  # 2 de A + 1 de B (o repetido some); o inativo sai
        self.assertEqual((m["_rejected"], m["_inactive"], m["_duplicates"]), (0, 1, 1))
        data = (out / "radares.csv").read_bytes()
        self.assertEqual(m["sha256"], hashlib.sha256(data).hexdigest())
        txt = data.decode("utf-8")
        self.assertTrue(txt.startswith(H))
        self.assertNotIn("\ufeff", txt)
        meta = dict(l.split("=", 1) for l in (out / "radares.meta").read_text(encoding="utf-8").splitlines())
        self.assertEqual(meta["states"], "PR,SC")
        self.assertEqual(meta["origin_commit"], "abc123")
        self.assertEqual((meta["base_date"], meta["generated"]), ("2026-12-13", "2026-12-19"))
        self.assertIn("ODbL", meta["attribution"])
        self.assertIn("Pardal", meta["attribution"])
        self.assertEqual(meta["license"], "ODbL-1.0")

    def test_campos_opcionais_vazios_continuam_vazios(self):
        a = self._csv("x.csv", A)
        rp.pack([a], str(self.dir / "o"), "c", "2026-12-13")
        linhas = (self.dir / "o" / "radares.csv").read_text(encoding="utf-8").splitlines()
        self.assertIn("-15.000200,-47.000200,FIXED,,SIMULADO,1,,,", linhas)   # limite e direcao nao informados nao viram 0

    def test_rejeita_linhas_invalidas_sem_corrigir(self):
        ruim = H + "\n".join([
            "99,-47,FIXED,60,S,1,,,",            # fora do Brasil
            "-15,-47,FIXED,60,S,2,,,",           # active invalido
            "-15,-47,FIXED,abc,S,1,,,",          # limite nao numerico
            "-15,-47,FIXED,60,S,1,,,400",        # direcao fora de 0..360
            "-15,-47,,60,S,1,,,",                # kind vazio
            "-15,-47,FIXED,60,\"a,b\",1,,,",     # campo com virgula
            "lixo",
            "-15.1,-47.1,FIXED,60,S,1,,,0",      # unica valida
        ]) + "\n"
        m = rp.pack([self._csv("r.csv", ruim)], str(self.dir / "o"), "c", "2026-12-13")
        self.assertEqual((m["count"], m["_rejected"]), ("1", 7))

    def test_cabecalho_diferente_e_erro(self):
        with self.assertRaises(rp.PackError):
            rp.pack([self._csv("r.csv", "a,b,c\n1,2,3\n")], str(self.dir / "o"), "c", "2026-12-13")
        self.assertFalse((self.dir / "o").exists())

    def test_sem_radar_valido_nao_grava_nada(self):
        with self.assertRaises(rp.PackError):
            rp.pack([self._csv("r.csv", H + "-15,-47,FIXED,60,S,0,,,\n")], str(self.dir / "o"), "c", "2026-12-13")
        self.assertFalse((self.dir / "o").exists())

    def test_data_da_base_invalida(self):
        with self.assertRaises(rp.PackError):
            rp.pack([self._csv("r.csv", A)], str(self.dir / "o"), "c", "13/12/2026")

    def test_saida_estavel(self):
        a = self._csv("r.csv", A)
        m1 = rp.pack([a], str(self.dir / "o1"), "c", "2026-12-13")
        m2 = rp.pack([a], str(self.dir / "o2"), "c", "2026-12-13")
        self.assertEqual(m1["sha256"], m2["sha256"])

    def test_cli_codigo_de_saida(self):
        a = self._csv("PR.csv", A)
        self.assertEqual(rp.main(["--out", str(self.dir / "o"), "--origin-commit", "x", "--base-date", "2026-12-13", a]), 0)
        self.assertEqual(rp.main(["--out", str(self.dir / "o2"), str(self.dir / "naoexiste.csv")]), 1)


if __name__ == "__main__":
    unittest.main()
