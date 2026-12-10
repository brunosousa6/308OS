"""Testes de toolkit/raise_unknown_audit.py (Receita R5). TUDO SINTÉTICO: quadros montados no teste; nenhum é captura do carro."""
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import raise_unknown_audit as ru  # noqa: E402
from toolkit.__main__ import main  # noqa: E402


def fd(type_, payload=b"", bad_chk=False, bad_len=False):
    body = bytes([len(payload) + 3 + (1 if bad_len else 0), type_]) + bytes(payload)   # len = bytes após o FD
    chk = (sum(body) & 0xFF) ^ (1 if bad_chk else 0)
    return ("FD" + body.hex() + f"{chk:02X}").upper()


def line(hexs, ts="12-05 14:00:00.000", tag="DataHandler.java"):
    pre = f"{ts} " if ts else ""
    return f"{pre}D/CAN     ( 7973): {tag}--distribution--266------{hexs}"


class EnvelopeTest(unittest.TestCase):
    def test_ok_e_checksum(self):
        r = ru.envelope(line(fd(0x36, b"\x01\x02")))
        self.assertEqual((r["status"], r["type"], r["size"], r["trip_checksum_match"]), ("envelope_ok", 0x36, 6, True))

    def test_checksum_ruim_continua_envelope_ok(self):
        r = ru.envelope(line(fd(0x38, b"\x01", bad_chk=True)))
        self.assertEqual((r["status"], r["trip_checksum_match"]), ("envelope_ok", False))

    def test_length_mismatch(self):
        self.assertEqual(ru.envelope(line(fd(0x7D, b"\x01", bad_len=True)))["status"], "length_mismatch")

    def test_truncado_e_odd(self):
        self.assertEqual(ru.envelope(line("FD02"))["status"], "invalid_envelope")
        self.assertEqual(ru.envelope(line(fd(0x02, b"\x01")[:-1]))["status"], "odd_hex")

    def test_nao_fd_e_nao_distribution(self):
        self.assertIsNone(ru.envelope(line("2E3306000000000000FF")))
        self.assertIsNone(ru.envelope("12-05 14:00:00.000 D/CAN: nada aqui"))

    def test_formato_sourcefile(self):
        r = ru.envelope(line(fd(0x02, b"\x05"), tag="SourceFile"))
        self.assertEqual((r["status"], r["type"]), ("envelope_ok", 2))

    def test_hex_minusculo(self):
        r = ru.envelope(line(fd(0x38, b"\x09").lower().replace("fd", "FD", 1)))
        self.assertEqual(r["status"], "envelope_ok")

    def test_summarize_referencia(self):
        lines = [line(fd(0x36, b"\x01")), line(fd(0x36, b"\x02", bad_chk=True)), line(fd(0x38, b"\x01", bad_len=True)),
                 line("FD0"), "ruído"]
        counts, by = ru.summarize(lines)
        self.assertEqual(counts, {"envelope_ok": 2, "length_mismatch": 1, "odd_hex": 1})
        self.assertEqual(by["0x36"], {"envelope_ok": 2, "checksum_match_true": 1, "checksum_match_false": 1})


def build_log():
    L = ["# SINTÉTICO — gerado por tests/test_raise_unknown_audit.py; NÃO é captura do carro."]
    for s in range(0, 40, 2):
        ts = f"12-05 14:00:{s:02d}.000"
        L.append(line(fd(0x33, b"\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00"), ts))     # Trip: só contado
        # tipo 0x36: muda a partir de s=20 (evento sintético em 14:00:20)
        L.append(line(fd(0x36, bytes([0x10, 0x01 if s < 20 else 0x03])), ts))
        L.append(line(fd(0x38, b"\x07\x07"), ts))                                          # nunca muda
        L.append(line(fd(0x7D, bytes([0xAA, s & 0x3])), ts))                               # varia sem relação
    L.append(line(fd(0x02, b"\x01"), "12-05 14:00:24.000"))                                # aparece só depois do evento
    L.append(line(fd(0x40, b"\x01"), "12-05 14:00:25.500"))                                # tipo fora da lista de observação
    L.append(line(fd(0x36, b"\x01", bad_chk=True), "12-05 14:00:26.001"))
    L.append(line("FD050", "12-05 14:00:27.000"))
    L.append(line(fd(0x36, b"\x10\x03"), "12-05 14:00:20.000"))                            # duplicata exata de uma linha acima
    L.append("12-05 14:00:28.000 D/CAN     ( 7973): linha sem quadro")
    return "\n".join(L) + "\n"


class AnalyzeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        t = Path(cls.tmp.name)
        cls.log = t / "logcat_SINTETICO.txt"
        cls.log.write_text(build_log(), encoding="utf-8")
        cls.ev = t / "eventos_SINTETICO.csv"
        cls.ev.write_text("# SINTÉTICO\ntimestamp,evento,nota\n2026-12-05 14:00:20.000,porta_motorista,teste\n"
                          "2026-12-05 14:00:22.000,farol,x\nnao_e_hora,porta,x\n", encoding="utf-8")
        cls.rep = ru.analyze(cls.log, cls.ev, window=5.0)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_simulado_e_aviso(self):
        self.assertTrue(self.rep["simulated"])
        self.assertIn("não verificado", self.rep["aviso"])

    def test_nada_identificado_e_sem_significado(self):
        for k, v in self.rep["tipos"].items():
            if k in ("0x33", "0x34", "0x35"):
                continue
            self.assertIsNone(v["significado"], k)
            self.assertFalse(v["identificado"], k)
            self.assertEqual(v["classificacao"], "não verificado", k)

    def test_watchlist_sempre_listada(self):
        for k in ("0x02", "0x36", "0x38", "0x7D"):
            self.assertIn(k, self.rep["tipos"])
        self.assertNotIn("0x40", self.rep["tipos"]["0x02"]["origem_tipo"])
        self.assertEqual(self.rep["tipos"]["0x40"]["origem_tipo"], "desconhecido")

    def test_trip_nao_analisado(self):
        t = self.rep["tipos"]["0x33"]
        self.assertTrue(t["identificado"])
        self.assertNotIn("por_tamanho", t)
        self.assertIn("0x33", self.rep["trip_conhecidos_presentes"])
        self.assertNotIn("0x33", self.rep["tipos_desconhecidos_presentes"])

    def test_contagens_e_duplicata(self):
        st = self.rep["estatisticas"]
        self.assertEqual(st["duplicatas_removidas"], 1)
        self.assertEqual(st["odd_hex"], 1)
        self.assertEqual(self.rep["tipos"]["0x36"]["quadros"], 21)           # 20 + 1 de checksum ruim; duplicata removida
        self.assertEqual(self.rep["tipos"]["0x36"]["checksum_estilo_trip"]["falha"], 1)
        self.assertEqual(self.rep["tipos"]["0x38"]["payloads_distintos"], 1)
        self.assertEqual(self.rep["tipos"]["0x38"]["mudancas_de_payload"], 0)

    def test_posicoes_variaveis(self):
        pos = self.rep["tipos"]["0x36"]["por_tamanho"]["6"]["posicoes"]
        self.assertEqual([p["estado"] for p in pos], ["constante", "varia"])

    def test_eventos(self):
        ev = self.rep["eventos"]
        self.assertEqual(len(ev["eventos"]), 2)                                # a linha de hora ilegível vira problema
        self.assertEqual(len(self.rep["eventos_problemas"]), 1)
        r = ev["eventos"][0]["tipos"]
        self.assertEqual(r["0x36"]["mudancas_antes"], 0)
        self.assertGreaterEqual(r["0x36"]["mudancas_depois"], 1)
        self.assertTrue(r["0x02"]["apareceu_depois"])
        self.assertEqual(r["0x38"]["mudancas_depois"], 0)
        self.assertEqual(ev["resumo_por_evento"]["porta_motorista"]["tipos"]["0x02"]["ocorrencias_com_aparecimento"], 1)
        self.assertIn("não é prova", ev["aviso"])

    def test_sem_payload_na_saida(self):
        blob = json.dumps(self.rep) + ru.to_markdown(self.rep)
        for h in (fd(0x36, b"\x10\x01"), fd(0x38, b"\x07\x07"), fd(0x02, b"\x01"), fd(0x7D, bytes([0xAA, 1]))):
            self.assertNotIn(h, blob.upper())
            self.assertNotIn(h[6:-2], blob.upper())                              # nem o payload
        self.assertNotIn("distribution--", blob)

    def test_sem_hora_nao_correlaciona(self):
        p = Path(self.tmp.name) / "semhora_SINTETICO.txt"
        p.write_text("\n".join(line(fd(0x36, b"\x01"), ts=None) for _ in range(3)) + "\n", encoding="utf-8")
        rep = ru.analyze(p, self.ev)
        self.assertNotIn("eventos", rep)
        self.assertTrue(any("sem hora" in x for x in rep["eventos_problemas"]))
        self.assertEqual(rep["tipos"]["0x36"]["quadros"], 3)

    def test_evento_so_hora_usa_dia_do_log(self):
        p = Path(self.tmp.name) / "ev_hora_SINTETICO.csv"
        p.write_text("timestamp,evento\n14:00:20,farol\n", encoding="utf-8")
        rep = ru.analyze(self.log, p)
        self.assertEqual(rep["eventos"]["eventos"][0]["hora"], "12-05 14:00:20.000")

    def test_arquivo_inexistente(self):
        with self.assertRaises(OSError):
            ru.analyze(Path(self.tmp.name) / "nao_existe.txt")


class CliTest(unittest.TestCase):
    def test_cli_json_e_arquivos(self):
        with tempfile.TemporaryDirectory() as d:
            log = Path(d) / "logcat_SINTETICO.txt"
            log.write_text(build_log(), encoding="utf-8")
            out = Path(d) / "saida"
            so, se = StringIO(), StringIO()
            with redirect_stdout(so), redirect_stderr(se):
                rc = main(["raise-unknown", str(log), "--json", "--out", str(out)])
            self.assertEqual(rc, 0, se.getvalue())
            rep = json.loads(so.getvalue())
            self.assertTrue(rep["simulated"])
            self.assertTrue((out / "raise_unknown.json").is_file())
            self.assertTrue((out / "raise_unknown.md").is_file())
            self.assertIn("SIMULADO", (out / "raise_unknown.md").read_text(encoding="utf-8"))

    def test_cli_erro(self):
        se = StringIO()
        with redirect_stderr(se), redirect_stdout(StringIO()):
            rc = main(["raise-unknown", str(ROOT / "nao_existe_xyz.txt")])
        self.assertEqual(rc, 2)


if __name__ == "__main__":
    unittest.main()
