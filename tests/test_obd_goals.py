import contextlib, io, json, sys, tempfile, unittest
from datetime import datetime, timedelta
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import obd_goals as g  # noqa: E402
FX = ROOT / "tests" / "fixtures"
BASE = datetime(2026, 12, 7, 8, 0, 0)


def ts(t):
    return (BASE + timedelta(seconds=t)).strftime("%m-%d %H:%M:%S") + ".000"


def tx(t, cmd, cls, resp=""):
    return f"{ts(t)} D/308os.obdraw(100): {cmd} {cls} 50ms '{resp}\\r\\r>'"


def mark(t, text="fechou o socket SPP"):
    return f"{ts(t)} I/308os.obd(100): {text}"


def good_conn(t0, dur=200, atdpn="A5", close=True, pids=("010C", "010D", "010B"), step=2):
    L = [tx(t0, "ATZ", "OTHER", "ELM327 v2.1")]
    if atdpn:
        L.append(tx(t0 + 1, "ATDPN", "OTHER", atdpn))
    for i, t in enumerate(range(t0 + 2, t0 + dur + 1, step)):
        for p in pids:
            L.append(tx(t, p, "DATA", "41"))
        if i % 3 == 0:
            L.append(tx(t, "0105", "DATA", "41 05 50"))
    if close:
        L.append(mark(t0 + dur + 1))
    return L


class Base(unittest.TestCase):
    def ev(self, lines, **kw):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "log.txt"
            p.write_text("\n".join(lines) + "\n", encoding="utf-8")
            return g.evaluate([p], **kw)

    def three(self, **kw):
        L = []
        for k in range(3):
            L += good_conn(k * 300, **kw)
        return L


class ObdGoalsFixtures(Base):
    def test_aprovado(self):
        r = g.evaluate([FX / "obd_goals_aprovado.txt"], provenance="campo")
        self.assertEqual(r["connections"], 3)
        self.assertEqual(r["verdict"], g.OK)
        self.assertEqual(r["exit_code"], 0)
        self.assertEqual(r["summary"]["conexoes_com_DATA"][1], 3)
        self.assertEqual(r["summary"]["ATDPN_A5_confirmadas"][1], 3)

    def test_aprovado_sem_proveniencia_de_campo_nao_aprova(self):
        for prov in ("desconhecida", "sintetico", "replay"):
            r = g.evaluate([FX / "obd_goals_aprovado.txt"], provenance=prov)
            self.assertEqual(r["verdict"], g.NA, prov)
            self.assertEqual(r["exit_code"], 2)
            self.assertFalse(r["field_valid"])
        self.assertIsNone(g.evaluate([FX / "obd_goals_aprovado.txt"])["simulated"])   # nunca simulated=false por padrao
        self.assertTrue(g.evaluate([FX / "obd_goals_aprovado.txt"], provenance="sintetico")["simulated"])
        self.assertFalse(g.evaluate([FX / "obd_goals_aprovado.txt"], provenance="campo")["simulated"])

    def test_reprovado(self):
        r = g.evaluate([FX / "obd_goals_reprovado.txt"])
        s = r["summary"]
        self.assertEqual(s["reinit"], g.FAIL)
        self.assertEqual(s["start_to_data"], g.FAIL)
        self.assertEqual(s["ATDPN_A5"], g.FAIL)
        self.assertEqual(r["verdict"], g.FAIL)
        self.assertEqual(r["exit_code"], 1)
        self.assertEqual(r["atz_loop_max"], 3)

    def test_sem_dados(self):
        r = g.evaluate([FX / "obd_goals_semdados.txt"])
        self.assertEqual(r["connections"], 0)
        self.assertEqual(r["summary"]["start_to_data"], g.NA)
        self.assertEqual(r["summary"]["conexoes_com_DATA"][0], g.NA)
        self.assertEqual(r["exit_code"], 2)


class FalsePositives(Base):
    def test_a5_em_uma_conexao_e_duas_sem_atdpn_nao_aprova(self):
        L = good_conn(0) + good_conn(300, atdpn=None) + good_conn(600, atdpn=None)
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["ATDPN_A5"], g.NA)
        self.assertEqual(r["summary"]["ATDPN_A5_confirmadas"], (g.NA, 1))
        self.assertEqual(r["verdict"], g.NA)

    def test_a5_so_vale_como_id_de_protocolo(self):
        self.assertEqual(g.protocol_id("A5\\r\\r>"), "A5")
        self.assertEqual(g.protocol_id("A5\r\r>"), "A5")
        self.assertEqual(g.protocol_id("SEARCHING...\\rA6\\r>"), "A6")
        for bad in ("AA5X", "XA5", "BUS INIT: ERROR", "", None, "ATDPN"):
            self.assertIsNone(g.protocol_id(bad), bad)
        L = good_conn(0, atdpn="AA5X") + good_conn(300, atdpn="A6") + good_conn(600)
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["per_connection"][0]["metrics"]["ATDPN_A5"][0], g.NA)   # lixo nao confirma
        self.assertEqual(r["summary"]["ATDPN_A5"], g.FAIL)                         # A6 valido mas != A5

    def test_taxa_010d_com_data_so_em_t1_t2_em_sessao_longa_reprova(self):
        L = [tx(0, "ATZ", "OTHER"), tx(1, "010D", "DATA", "41 0D 10"), tx(2, "010D", "DATA", "41 0D 10")]
        L += [tx(t, "010D", "NO_DATA", "NO DATA") for t in range(3, 300)] + [mark(300)]
        r = self.ev(L)
        m = r["per_connection"][0]["metrics"]
        self.assertEqual(m["rate_010D"][0], g.FAIL)
        self.assertLess(m["rate_010D"][1], 0.05)      # nao e 1 DATA/s do par t1,t2

    def test_mesma_sessao_curta_de_60s_nao_aprova(self):
        L = [tx(0, "ATZ", "OTHER"), tx(1, "010D", "DATA"), tx(2, "010D", "DATA")]
        L += [tx(t, "010D", "NO_DATA", "NO DATA") for t in range(3, 60)]
        r = self.ev(L)
        c = r["per_connection"][0]
        self.assertFalse(c["eligible"])
        self.assertNotEqual(c["metrics"]["rate_010D"][0], g.OK)
        self.assertNotEqual(r["verdict"], g.OK)

    def test_primeiro_0105_no_fim_da_sessao_nao_tem_lacuna_zero(self):
        L = [tx(0, "ATZ", "OTHER")] + [tx(t, "010C", "DATA") for t in range(1, 61)] + [tx(60, "0105", "DATA")]
        r = self.ev(L)
        m = r["per_connection"][0]["metrics"]["gap_0105"]
        self.assertEqual(m[0], g.FAIL)
        self.assertGreaterEqual(m[1], 59.0)


class Windows(Base):
    def test_log_truncado_no_meio_da_linha_e_sem_marcador(self):
        L = good_conn(0, dur=100, close=False)
        L[-1] = L[-1][:40]                         # linha cortada: ignorada
        r = self.ev(L, provenance="campo")
        c = r["per_connection"][0]
        self.assertTrue(c["tail_unverified"])
        self.assertFalse(c["eligible"])
        self.assertEqual(r["verdict"], g.NA)

    def test_sessao_curta_inconclusiva_mas_estouro_irrecuperavel_reprova(self):
        r = self.ev(good_conn(0, dur=60), provenance="campo")
        self.assertEqual(r["verdict"], g.NA)
        L = [tx(0, "ATZ", "OTHER")] + [tx(t, "010C", "NO_DATA", "NO DATA") for t in range(1, 40)]
        r = self.ev(L)
        self.assertEqual(r["per_connection"][0]["metrics"]["start_to_data"][0], g.FAIL)   # > 20 s sem DATA

    def test_todas_sem_pid_em_janela_completa_reprova(self):
        L = []
        for k in range(3):
            L += [tx(k * 300, "ATZ", "OTHER"), tx(k * 300 + 1, "ATDPN", "OTHER", "A5")]
            L += [tx(k * 300 + t, "010C", "NO_DATA", "NO DATA") for t in range(2, 201, 2)] + [mark(k * 300 + 201)]
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["start_to_data"], g.FAIL)
        self.assertEqual(r["summary"]["rate_010C"], g.FAIL)
        self.assertEqual(r["verdict"], g.FAIL)
        self.assertEqual(r["exit_code"], 1)

    def test_cauda_sem_dados_conta(self):
        L = good_conn(0, dur=120, close=False) + [tx(t, "010C", "NO_DATA", "NO DATA") for t in range(122, 260, 2)]
        r = self.ev(L)
        self.assertEqual(r["per_connection"][0]["metrics"]["max_gap_010C"][0], g.FAIL)

    def test_pausa_de_chamada_nao_penaliza_nem_vira_lacuna(self):
        L = good_conn(0, close=False) + [mark(201, "liberado: chamada telefonica")]
        L += good_conn(600) + good_conn(900)
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["verdict"], g.OK)
        self.assertEqual(len(r["pauses"]), 1)
        self.assertEqual(r["per_connection"][1]["boundary"], "marker")

    def test_reinit_nao_e_reabertura_rfcomm(self):
        L = good_conn(0, close=False)
        L.insert(5, tx(2.5, "ATZ", "OTHER"))                        # ATZ dentro da conexao
        L = sorted(L, key=lambda s: s[:12])
        L.append(mark(201))
        r = self.ev(L)
        self.assertEqual(r["connections"], 1)
        self.assertEqual(r["per_connection"][0]["metrics"]["reinit"][1], 1)

    def test_reabertura_rfcomm_so_com_marcador_ocioso_nao_prova_independencia(self):
        L = good_conn(0, close=False) + good_conn(300, close=False) + good_conn(600, close=False)
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["connections"], 3)
        self.assertEqual(r["summary"]["independencia"][0], g.NA)
        self.assertEqual(r["verdict"], g.NA)

    def test_hora_alterada_e_inconclusiva(self):
        L = good_conn(0) + [tx(-3600 * 5, "ATZ", "OTHER")]          # relogio recua 5 h no mesmo arquivo
        r = self.ev(L)
        self.assertTrue(r["clock_anomalies"])
        self.assertFalse(r["per_connection"][0]["eligible"])
        self.assertNotEqual(r["verdict"], g.OK)

    def test_arquivos_sobrepostos_nao_duplicam(self):
        with tempfile.TemporaryDirectory() as d:
            L = self.three()
            a, b = Path(d) / "a.txt", Path(d) / "b.txt"
            a.write_text("\n".join(L[: len(L) // 2 + 50]) + "\n", encoding="utf-8")
            b.write_text("\n".join(L[len(L) // 2 - 50:]) + "\n", encoding="utf-8")
            ra = g.evaluate([a, b], provenance="campo")
            whole = Path(d) / "w.txt"
            whole.write_text("\n".join(L) + "\n", encoding="utf-8")
            rw = g.evaluate([whole], provenance="campo")
            self.assertEqual(ra["summary"], rw["summary"])
            self.assertEqual(ra["connections"], rw["connections"])

    def test_replay_sintetico_nunca_vira_campo(self):
        r = self.ev(self.three(), provenance="replay")
        self.assertTrue(r["simulated"])
        self.assertEqual(r["verdict"], g.NA)


class Profiles(Base):
    def test_perfil_can_reduzido_nao_exige_taxa_010d_mas_nao_aprova_sem_velocidade(self):
        L = []
        for k in range(3):
            L += good_conn(k * 300, pids=("010C", "010B"))
        base = self.ev(L, provenance="campo")
        self.assertEqual(base["summary"]["rate_010D"], g.FAIL)          # baseline preserva a meta
        red = self.ev(L, provenance="campo", profile="can_010d_reduced")
        self.assertEqual(red["summary"]["rate_010D"], "N/A_PERFIL")
        self.assertEqual(red["summary"]["speed_availability"], g.NA)    # depende do exportador (P2-06)
        self.assertEqual(red["verdict"], g.NA)
        self.assertEqual(red["profile_requirements"]["rate_pids"], ["010C", "010B"])


class CliAndExit(Base):
    def run_main(self, argv):
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            try:
                code = g.main(argv)
            except SystemExit as e:
                code = e.code
        return code, buf.getvalue()

    def test_exit_codes_distintos(self):
        self.assertEqual(self.run_main([str(FX / "obd_goals_aprovado.txt"), "--provenance", "campo"])[0], 0)
        self.assertEqual(self.run_main([str(FX / "obd_goals_reprovado.txt")])[0], 1)
        self.assertEqual(self.run_main([str(FX / "obd_goals_semdados.txt")])[0], 2)
        code, out = self.run_main([str(FX / "nao_existe.txt"), "--json"])
        self.assertEqual(code, 3)
        self.assertEqual(json.loads(out)["verdict"], "FALHA_TECNICA")

    def test_json_exporta_janelas_perfil_e_metas(self):
        code, out = self.run_main([str(FX / "obd_goals_aprovado.txt"), "--json", "--provenance", "campo"])
        j = json.loads(out)
        for k in ("windows", "profile", "provisional_goals", "sufficiency", "profile_requirements", "provenance", "simulated", "verdict", "exit_code"):
            self.assertIn(k, j)
        self.assertEqual(len(j["windows"]), 3)


if __name__ == "__main__":
    unittest.main()
