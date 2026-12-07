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


def _sum(segs, fmt="v2", clk="elapsed", extra=""):
    parts = ["12-07 08:00:30.000 I/308os.canlat(100): canlat sum"]
    if fmt == "v2":
        parts.append("fmt=v2 clk=%s" % clk)
    parts.append("civil=1 elapsed=2 cb=60 speed_renew=20 overrun=0 " + extra)
    for name, (n, p50, p90, p95, mx) in segs.items():
        parts.append("%s=n%d/%d/%d/%d/%d/t%d" % (name, n, p50, p90, p95, mx, n) if fmt == "v2"
                     else "%s=n%d/%d/%d/%d" % (name, n, p50, p90, mx))
    return " ".join(parts)


CAD = {"cb_gap": (59, 1000, 1000, 1000, 1000), "read_gap_t2b": (59, 1000, 1000, 1000, 1000)}


def _full(slow_ms=10, trip=True):
    d = {"t0_t1": (60, 1, 2, 3, 5)}
    for ch, names in c.CHANNELS.items():
        if ch.startswith("trip") and not trip:
            continue
        for i, nm in enumerate(names[:3]):   # read, board, model
            d[nm] = (60, slow_ms + i, slow_ms + 5, slow_ms + 6, slow_ms + 9)
    d.update(CAD)
    return d


class CanlatContraexemplosE03(unittest.TestCase):
    def test_so_cadencia_e_inconclusivo(self):   # falso 1: cb_gap=1000 e read_gap=1000 NAO e "sem lentidao"
        r = c.summarize(*c.parse([_sum(CAD)]))
        self.assertEqual(r["status"], "inconclusivo")
        self.assertIn("so ha cadencia", r["veredito"])
        self.assertNotIn("nenhum trecho", r["veredito"])

    def test_canal_lento_900ms_e_lento(self):    # falso 2: t0_t1=1, slow 800/900 ms
        segs = {"t0_t1": (60, 1, 2, 3, 5), "t0_t2_slow": (40, 800, 850, 880, 900), "t0_t3_slow": (40, 900, 950, 980, 990)}
        r = c.summarize(*c.parse([_sum(segs)]))
        self.assertEqual(r["status"], "reprovado")
        self.assertEqual(r["veredito"], "lento em t0_t2_slow")
        self.assertIn("slow", r["gargalo"])

    def test_v1_legado_so_cadencia_declara_relogio_legado(self):
        lines = ["12-07 08:00:00.000 I/308os.canlat(1): canlat start clocks=mono(nanoTime),civil(currentTimeMillis),elapsed",
                 _sum(CAD, fmt="v1", clk=None)]
        r = c.summarize(*c.parse(lines))
        self.assertEqual(r["status"], "inconclusivo")
        self.assertIn("nanoTime", r["relogios"])

    def test_captura_sem_tripinfo_declara_ausencia(self):
        r = c.summarize(*c.parse([_sum(_full(trip=False))]))
        self.assertEqual(r["status"], "inconclusivo")
        for ch in ("trip33", "trip34", "trip35"):
            self.assertTrue(any(ch + ": ausente na captura" in l for l in r["lacunas"]), r["lacunas"])

    def test_cobertura_completa_ate_modelo_sem_lentidao(self):
        r = c.summarize(*c.parse([_sum(_full())]), meta={"proveniencia": "sintetico"})
        self.assertEqual(r["status"], "aprovado")
        self.assertIn("nao medidos", r["veredito"])             # layout/pixel nunca inferidos
        self.assertEqual(r["proveniencia"], "sintetico")
        self.assertEqual(r["cobertura"]["trip34"]["estagio_final_alcancado"], "model")
        self.assertEqual(r["segments"]["t0_t2_speed"]["p95_pior_janela"], 16)

    def test_amostra_pequena_nao_aprova(self):
        d = _full()
        d["t0_model_speed"] = (3, 5, 5, 5, 5)
        r = c.summarize(*c.parse([_sum(d)]))
        self.assertEqual(r["status"], "inconclusivo")
        self.assertTrue(any("speed: sem medida ate 'model'" in l for l in r["lacunas"]))

    def test_tripinfo_lento_reprova_mesmo_sem_o_resto(self):
        d = {"trip34_pub_read": (10, 30000, 30000, 30000, 30000)}   # 30 s de atraso de leitura (idade preservada)
        r = c.summarize(*c.parse([_sum(d)]))
        self.assertEqual(r["veredito"], "lento em trip34_pub_read")

    def test_proveniencia_padrao_desconhecida(self):
        self.assertEqual(c.summarize(*c.parse([_sum(CAD)]))["proveniencia"], "desconhecida")


if __name__ == "__main__":
    unittest.main()
