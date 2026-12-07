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


# ---------------------------------------------------------------- P2-06: conexao real, velocidade, exportacao

def conn_mark(t, cid, sess="ab12", profile="baseline", sim=False):
    return mark(t, f"obd_conn id={cid} session={sess} profile={profile}" + (" sim=1" if sim else ""))


def speed_mark(t, covered, reason="valida", age=100, conn=1):
    return mark(t, f"obd_speed conn={conn} covered={1 if covered else 0} reason={reason} age_ms={age}")


def reduced_conn(t0, cid, dur=200, fallback=((100, 105),), cover_from=None, extra010d=None, sess="ab12"):
    """Conexao do perfil reduzido: 010D so nos trechos de fallback (CAN cobrindo o resto). fallback = [(ini, fim) em s relativos]."""
    L = [conn_mark(t0, cid, sess, "can_010d_reduced")]
    L += good_conn(t0, dur=dur, pids=("010C", "010B"), close=True)
    L.append(speed_mark(t0 + 1, False, "sem_amostra", -1, cid))
    L.append(speed_mark(t0 + 2, True, "valida", 80, cid))
    for a, b in fallback:
        L.append(speed_mark(t0 + a, False, "vencido", 4000, cid))
        for t in (extra010d if extra010d is not None else range(a + 2, b + 1, 2)):
            L.append(tx(t0 + t, "010D", "DATA", "41"))
        L.append(speed_mark(t0 + b, True, "valida", 80, cid))
    return sorted(L, key=lambda ln: ln[:18])   # logcat e cronologico (fora de ordem = relogio alterado)


class ConnectionIdentity(Base):
    def test_id_real_dispensa_inferencia_por_ociosidade(self):
        L = []
        for k in range(3):
            L.append(conn_mark(k * 300, k + 1))
            L += good_conn(k * 300, close=False)          # sem marcador de fecho: so o id real separa as conexoes
        r = self.ev(L, provenance="campo")
        self.assertEqual([c["boundary"] for c in r["windows"]], ["conn_id"] * 3)
        self.assertEqual(r["per_connection"][1]["connection_id"], {"session": "ab12", "id": "2"})
        self.assertEqual(r["summary"]["independencia"][0], g.OK)
        self.assertEqual(r["verdict"], g.OK)

    def test_sem_id_real_e_sem_marcador_a_independencia_continua_inconclusiva(self):
        r = self.ev(self.three_nomark(), provenance="campo")
        self.assertEqual(r["summary"]["independencia"][0], g.NA)
        self.assertEqual(r["verdict"], g.NA)

    def three_nomark(self):
        L = []
        for k in range(3):
            L += good_conn(k * 300, close=False)
        return L

    def test_atz_dentro_da_conexao_com_id_e_reinit_nao_conexao_nova(self):
        L = [conn_mark(0, 1)] + good_conn(0, dur=100, close=False)
        L += [tx(180, "ATZ", "OTHER", "ELM327")] + [tx(t, "010C", "DATA", "41") for t in range(182, 260, 2)]   # 80 s ocioso depois: reinit
        r = self.ev(L)
        self.assertEqual(r["connections"], 1)
        self.assertEqual(r["per_connection"][0]["metrics"]["reinit"][1], 1)

    def test_mesmo_id_em_sessoes_diferentes_sao_conexoes_diferentes(self):
        L = [conn_mark(0, 1, "aaaa")] + good_conn(0, close=False) + [conn_mark(300, 1, "bbbb")] + good_conn(300, close=False)
        r = self.ev(L)
        self.assertEqual([c["connection_id"]["session"] for c in r["per_connection"]], ["aaaa", "bbbb"])

    def test_perfil_declarado_conflitante_e_falha_tecnica_e_padrao_adota_o_declarado(self):
        L = reduced_conn(0, 1)
        with self.assertRaises(g.TechnicalError):
            self.ev(L, profile="baseline")
        self.assertEqual(self.ev(L)["profile"], "can_010d_reduced")

    def test_marcador_simulado_forca_replay_mesmo_com_campo(self):
        L = [conn_mark(0, 1, sim=True)] + good_conn(0)
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["provenance"], "replay")
        self.assertTrue(r["simulated"])
        self.assertIsNotNone(r["provenance_conflict"])
        self.assertEqual(r["verdict"], g.NA)


class SpeedProfile(Base):
    def three_reduced(self, **kw):
        L = []
        for k in range(3):
            L += reduced_conn(k * 300 + 10, k + 1, **kw)
        return L

    def test_can_cobrindo_com_fallback_rapido_aprova_sem_exigir_taxa_de_010d(self):
        r = self.ev(self.three_reduced(), provenance="campo")
        s = r["summary"]
        self.assertEqual(s["speed_availability"], g.OK)
        self.assertEqual(s["speed_fallback"], g.OK)
        self.assertEqual(s["rate_010D"], "N/A_PERFIL")
        self.assertEqual(r["verdict"], g.OK)

    def test_baseline_continua_exigindo_010d_mesmo_com_marcadores(self):
        L = []
        for k in range(3):
            L += [conn_mark(k * 300, k + 1)] + good_conn(k * 300, pids=("010C", "010B"))
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["rate_010D"], g.FAIL)

    def test_fallback_tardio_reprova(self):
        L = []
        for k in range(3):
            L += reduced_conn(k * 300 + 10, k + 1, fallback=((100, 130),), extra010d=[112, 114])   # 12 s ate o 1o 010D
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["speed_fallback"], g.FAIL)
        self.assertEqual(r["verdict"], g.FAIL)

    def test_disponibilidade_baixa_reprova(self):
        L = []
        for k in range(3):
            L += reduced_conn(k * 300 + 10, k + 1, fallback=((20, 190),), extra010d=[])   # 170 s sem CAN e sem 010D
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["speed_availability"], g.FAIL)

    def test_sem_marcador_de_velocidade_e_inconclusivo(self):
        L = []
        for k in range(3):
            L += [conn_mark(k * 300, k + 1, profile="can_010d_reduced")] + good_conn(k * 300, pids=("010C", "010B"))
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["speed_availability"], g.NA)
        self.assertEqual(r["summary"]["speed_fallback"], g.NA)
        self.assertEqual(r["verdict"], g.NA)

    def test_fallback_nunca_exercitado_nao_prova_nada(self):
        L = []
        for k in range(3):
            c = [conn_mark(k * 300, k + 1, profile="can_010d_reduced")] + good_conn(k * 300, pids=("010C", "010B"))
            c.append(speed_mark(k * 300 + 1, True, conn=k + 1))
            L += sorted(c, key=lambda ln: ln[:18])
        r = self.ev(L, provenance="campo")
        self.assertEqual(r["summary"]["speed_availability"], g.OK)
        self.assertEqual(r["summary"]["speed_fallback"], g.NA)
        self.assertEqual(r["verdict"], g.NA)


def export_doc(session="s1", conns=((1, 0, 200),), profile="baseline", provenance="desconhecida", simulated=False, dropped=0,
               cleared=0, edges=(), t_base=1000.0, epoch=1_800_000_000_000, with_atz=True, seq0=1):
    """exportacao obd_export/1 sintetica: por conexao (id, inicio_s, duracao_s), 010C/010D/010B a cada 2 s e 0105 a cada 6 s."""
    tx_, seq = [], seq0
    for cid, t0, dur in conns:
        rows = [(t0, "ATZ", "OK"), (t0 + 1, "ATDPN", "OK")] if with_atz else []
        for i, t in enumerate(range(t0 + 2, t0 + dur + 1, 2)):
            rows += [(t, "010C", "DATA"), (t, "010D", "DATA"), (t, "010B", "DATA")]
            if i % 3 == 0:
                rows.append((t, "0105", "DATA"))
        for t, cmd, cls in rows:
            tx_.append({"seq": seq, "t_mono": int((t_base + t) * 1000), "conn": cid, "reinit": 0, "cmd": cmd, "cls": cls, "ms": 50})
            seq += 1
    return {"schema": "obd_export/1", "apk": "t", "commit": "c", "profile": profile, "session_id": session, "connection_id": conns[-1][0],
            "reinit_seq": 0, "provenance": provenance, "simulated": simulated, "transport": {"kind": "bt"},
            "window": {"export_epoch_ms": epoch}, "coverage": {"ring_cap": 64, "retained": len(tx_), "total": len(tx_) + dropped + cleared,
                                                              "dropped": dropped, "cleared": cleared, "complete": not (dropped or cleared)},
            "layers": {}, "transactions": tx_,
            "speed": {"profile": profile, "edges_dropped": 0,
                      "edges": [{"t_mono": int((t_base + a) * 1000), "covered": c, "age_ms": 0, "reason": r} for a, c, r in edges]}}


class ExportInput(Base):
    def ev_docs(self, docs, **kw):
        with tempfile.TemporaryDirectory() as d:
            ps = []
            for i, doc in enumerate(docs):
                p = Path(d) / f"e{i}.json"
                p.write_text(json.dumps(doc), encoding="utf-8")
                ps.append(p)
            return g.evaluate(ps, **kw)

    def test_exportacao_completa_com_tres_conexoes_reais_aprova_com_campo_declarado_pelo_humano(self):
        r = self.ev_docs([export_doc(conns=((1, 0, 200), (2, 300, 200), (3, 600, 200)))], provenance="campo")
        self.assertEqual(r["input_kind"], "export")
        self.assertEqual(r["connections"], 3)
        self.assertEqual([w["boundary"] for w in r["windows"]], ["conn_id"] * 3)
        self.assertEqual(r["per_connection"][2]["connection_id"], {"session": "s1", "id": "3"})
        self.assertEqual(r["summary"]["independencia"][0], g.OK)
        self.assertEqual(r["provenance"], "campo")

    def test_exportacao_que_se_declara_replay_nunca_vira_campo(self):
        r = self.ev_docs([export_doc(conns=((1, 0, 200), (2, 300, 200), (3, 600, 200)), provenance="replay", simulated=True)],
                         provenance="campo")
        self.assertEqual(r["provenance"], "replay")
        self.assertTrue(r["simulated"])
        self.assertFalse(r["field_valid"])
        self.assertIsNotNone(r["provenance_conflict"])
        self.assertEqual(r["verdict"], g.NA)

    def test_anel_com_perda_declarada_nao_e_janela_elegivel(self):
        r = self.ev_docs([export_doc(conns=((1, 0, 200), (2, 300, 200), (3, 600, 200)), dropped=1500)], provenance="campo")
        self.assertEqual(r["eligible_connections"], 0)
        self.assertTrue(all("parcial" in " ".join(c["reasons"]) for c in r["per_connection"]))
        self.assertEqual(r["verdict"], g.NA)

    def test_exportacao_sem_atz_de_abertura_e_parcial(self):
        r = self.ev_docs([export_doc(with_atz=False)])
        self.assertEqual(r["eligible_connections"], 0)

    def test_arquivos_sobrepostos_da_mesma_sessao_nao_duplicam(self):
        a = export_doc(conns=((1, 0, 100),))
        r1 = self.ev_docs([a])
        r2 = self.ev_docs([a, json.loads(json.dumps(a))])
        self.assertEqual(r1["per_connection"][0]["denominators"]["data_counts"], r2["per_connection"][0]["denominators"]["data_counts"])

    def test_schema_desconhecido_e_mistura_com_logcat_sao_falha_tecnica(self):
        bad = export_doc()
        bad["schema"] = "obd_export/9"
        with self.assertRaises(g.TechnicalError):
            self.ev_docs([bad])
        with tempfile.TemporaryDirectory() as d:
            e = Path(d) / "e.json"
            e.write_text(json.dumps(export_doc()), encoding="utf-8")
            t = Path(d) / "l.txt"
            t.write_text("\n".join(good_conn(0)) + "\n", encoding="utf-8")
            with self.assertRaises(g.TechnicalError):
                g.evaluate([e, t])

    def test_velocidade_do_perfil_reduzido_sai_das_transicoes_exportadas(self):
        edges = [(1, False, "sem_amostra"), (2, True, "valida"), (100, False, "vencido"), (106, True, "valida")]
        doc = export_doc(conns=((1, 0, 200),), profile="can_010d_reduced", edges=edges)
        doc["transactions"] = [x for x in doc["transactions"] if x["cmd"] != "010D" or 1100 <= x["t_mono"] / 1000 - 1000 + 1000 <= 1110 or
                               (1000 + 100 <= x["t_mono"] / 1000 <= 1000 + 106) or x["t_mono"] / 1000 < 1000 + 4]
        r = self.ev_docs([doc, ], provenance="campo")
        self.assertEqual(r["profile"], "can_010d_reduced")
        m = r["per_connection"][0]["metrics"]
        self.assertEqual(m["speed_availability"][0], g.OK)
        self.assertEqual(m["speed_fallback"][0], g.OK)

    def test_fixture_sintetico_do_java_mantem_origem_sintetica(self):
        r = g.evaluate([FX / "obd_export_sintetico.json"], provenance="campo")
        self.assertEqual(r["provenance"], "replay")
        self.assertTrue(r["simulated"])
        self.assertEqual(r["profile"], "can_010d_reduced")
        self.assertEqual(r["per_connection"][0]["connection_id"], {"session": "golden01", "id": "1"})
        self.assertEqual(r["verdict"], g.NA)
        self.assertEqual(r["exit_code"], 2)


if __name__ == "__main__":
    unittest.main()
