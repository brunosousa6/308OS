"""Testes de toolkit/raisecorr.py (frente A4): extração dos quadros Raise 0x33/0x34/0x35 do logcat e correlação com o painel.

TUDO AQUI É SINTÉTICO: os quadros são montados a partir do formato deduzido por análise estática (NwdTripFrame.java), com
valores inventados/históricos. Nenhum arquivo é captura do carro. Os arquivos em tests/fixtures/raise/ levam SINTETICO no nome e
no cabeçalho e são regenerados por `python tests/test_raisecorr.py --regen`.
"""
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stdout, redirect_stderr
from io import StringIO
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import raisecorr as rc  # noqa: E402

FIX = ROOT / "tests" / "fixtures" / "raise"
HEADER = "SINTÉTICO — gerado por tests/test_raisecorr.py a partir do formato do NwdTripFrame.java; NÃO é captura do carro."


# ---------------------------------------------------------------- geradores (espelham NwdTripFrameTest.java:15-27)

def frame_hex(type_, *vals, bad_chk=False):
    b = [0x2E, type_, len(vals) * 2]
    for v in vals:
        b += [v >> 8, v & 255]
    chk = ((sum(b[1:]) & 255) ^ 255) ^ (1 if bad_chk else 0)
    return "".join(f"{x:02X}" for x in b + [chk])


def log_line(hexs, ts="12-05 14:00:00.100", tag="D/CAN     ( 7771)"):
    pre = f"{ts} " if ts else ""
    return f"{pre}{tag}: DataHandler.java--distribution--266------{hexs}"


def build_log(extra_noise=True):
    L = ["# " + HEADER, "--------- beginning of main"]
    for m in range(6):
        ts = f"12-05 14:{m:02d}:00.100"
        a_km, b_km, rng = (125, 1444, 125) if m < 3 else (126, 1445, 124)
        L.append(log_line(frame_hex(0x33, 78, rng, 20), ts))
        L.append(log_line(frame_hex(0x34, 52, 17, a_km), ts))
        L.append(log_line(frame_hex(0x35, 60, 21, b_km), ts))
        if m == 1:
            L.append(log_line(frame_hex(0x34, 52, 17, a_km), ts))                       # duplicata exata (captura sobreposta)
    if extra_noise:
        L += [
            log_line(frame_hex(0x33, 0xFFFF, 0xFFFF, 0xFFFF), "12-05 14:02:30.000"),     # sentinela
            log_line(frame_hex(0x34, 52, 17, 125, bad_chk=True), "12-05 14:02:31.000"),  # checksum
            log_line(frame_hex(0x34, 52, 17, 125)[:12], "12-05 14:02:32.000"),           # truncado
            log_line("2E2906" + "00" * 7, "12-05 14:02:33.000"),                          # outro quadro CAN
            "12-05 14:03:30.000 I/chatty  ( 7771): uid=1000(system) com.nwd.can.setting expire 12 lines",
            "12-05 14:03:31.000 D/WifiService( 900): connect ssid=MinhaRedeCasa bssid=aa:bb:cc:dd:ee:ff ip 192.168.1.77 tel +55 11 91234-5678",
            "12-05 14:03:32.000 D/CAN     ( 7771): DataHandler.java--other--1------hello",
        ]
    return "\n".join(L) + "\n"


def build_annotations_csv():
    rows = [
        ("2026-12-05 14:00:10", "Trip A distância", "125", "km", "painel", ""),
        ("2026-12-05 14:04:10", "Trip A distância", "126", "km", "painel", ""),
        ("2026-12-05 14:00:10", "Trip A consumo médio", "5,2", "L/100km", "painel", ""),
        ("2026-12-05 14:04:10", "Trip A consumo médio", "5,2", "L/100km", "painel", ""),
        ("2026-12-05 14:00:10", "Trip A velocidade média", "17", "km/h", "painel", ""),
        ("2026-12-05 14:04:10", "Trip A velocidade média", "17", "km/h", "painel", ""),
        ("2026-12-05 14:00:10", "Trip B distância", "1444", "km", "painel", ""),
        ("2026-12-05 14:04:10", "Trip B distância", "1445", "km", "painel", ""),
        ("2026-12-05 14:00:10", "Autonomia", "125", "km", "painel", ""),
        ("2026-12-05 14:04:10", "Autonomia", "124", "km", "painel", ""),
        ("2026-12-05 14:00:10", "Hodômetro", "127324", "km", "painel", ""),
        ("2026-12-05 14:00:10", "Trip A distância", "125", "km", "tela NWD", ""),
    ]
    out = ["# " + HEADER, "timestamp,campo,valor,unidade,origem,nota"]
    for r in rows:
        out.append(",".join(f'"{c}"' if "," in c else c for c in r))
    return "\n".join(out) + "\n"


def build_annotations_json():
    rows = [{"timestamp": "2026-12-05T14:00:10", "campo": "Trip A distância", "valor": 125, "unidade": "km", "origem": "painel"},
            {"timestamp": "2026-12-05T14:04:10", "campo": "Trip A distância", "valor": 126, "unidade": "km", "origem": "painel"}]
    return json.dumps({"_aviso": HEADER, "anotacoes": rows}, ensure_ascii=False, indent=2) + "\n"


def regen():
    FIX.mkdir(parents=True, exist_ok=True)
    (FIX / "raise_SINTETICO_logcat_time.txt").write_text(build_log(), encoding="utf-8", newline="\n")
    (FIX / "raise_SINTETICO_painel.csv").write_text(build_annotations_csv(), encoding="utf-8", newline="\n")
    (FIX / "raise_SINTETICO_painel.json").write_text(build_annotations_json(), encoding="utf-8", newline="\n")


def parse(text, **kw):
    return rc.parse_log(text, **kw)


def run(log, ann=None, **kw):
    """Escreve em arquivos temporários e roda analyze()."""
    with tempfile.TemporaryDirectory() as d:
        lp = Path(d) / "raise_SINTETICO_t.txt"
        lp.write_text(log, encoding="utf-8")
        ap = None
        if ann is not None:
            ap = Path(d) / "painel_SINTETICO.csv"
            ap.write_text(ann, encoding="utf-8")
        return rc.analyze(lp, ap, **kw)


def ann(rows):
    return "# SINTÉTICO\ntimestamp,campo,valor,unidade,origem\n" + "\n".join(",".join(f'"{c}"' if "," in c else c for c in r) for r in rows) + "\n"


def stream(vals_by_min, type_=0x34, slot=2, fmt=lambda v: v, base=(52, 17, 125)):
    """Um quadro por minuto; `vals_by_min` troca o slot escolhido."""
    L = []
    for m, v in enumerate(vals_by_min):
        vs = list(base)
        vs[slot] = fmt(v)
        L.append(log_line(frame_hex(type_, *vs), f"12-05 14:{m:02d}:00.000"))
    return "\n".join(L) + "\n"


# ======================================================================================= testes

class FrameParity(unittest.TestCase):
    """Vetores de NwdTripFrameTest.java:29-62: o porte tem de decidir igual ao Java."""

    def test_trip_a_b_e_instantaneo(self):
        f, why = rc.decode_hex(frame_hex(0x34, 45, 13, 27))
        self.assertIsNone(why)
        self.assertEqual(f["raw"], [45, 13, 27])
        self.assertEqual(rc.nwd_decoded(0x34, f["raw"]), {"oil": 4.5, "second": 13.0, "third": 27.0})
        f, _ = rc.decode_hex(frame_hex(0x35, 61, 21, 1346))
        self.assertEqual(rc.nwd_decoded(0x35, f["raw"]), {"oil": 6.1, "second": 21.0, "third": 1346.0})
        f, _ = rc.decode_hex(frame_hex(0x33, 80, 280, 100))
        self.assertEqual(rc.nwd_decoded(0x33, f["raw"]), {"oil": 8.0, "second": 280.0, "third": 100.0})

    def test_limites_da_nwd(self):
        f, _ = rc.decode_hex(frame_hex(0x33, 0xFFFF, 2001, 6001))
        self.assertEqual(rc.nwd_decoded(0x33, f["raw"]), {"oil": None, "second": None, "third": None})
        f, _ = rc.decode_hex(frame_hex(0x35, 1, 251, 10000))
        self.assertIsNone(rc.nwd_decoded(0x35, f["raw"])["second"])
        self.assertIsNone(rc.nwd_decoded(0x35, f["raw"])["third"])
        self.assertEqual(rc.nwd_decoded(0x35, [3000, 250, 9999]), {"oil": 300.0, "second": 250.0, "third": 9999.0})   # limite inclusivo (v > max)

    def test_rejeicoes(self):
        ok = frame_hex(0x34, 45, 13, 27)
        self.assertEqual(rc.decode_hex(ok[:-2] + "00")[1], "checksum")
        self.assertEqual(rc.decode_hex(ok[:12])[1], "truncado")
        self.assertEqual(rc.decode_hex(ok + "00")[1], "longo")
        self.assertEqual(rc.decode_hex(frame_hex(0x29, 1, 2, 3))[1], "outro_quadro")
        self.assertEqual(rc.decode_hex(frame_hex(0x34, 45, 13))[1], "truncado")             # curto (java: null)
        self.assertEqual(rc.decode_hex(frame_hex(0x29, 45, 13))[1], "outro_comprimento")
        self.assertEqual(rc.decode_hex("2E34" + "ZZ" * 8)[1], "hex_invalido")
        self.assertEqual(rc.decode_hex(ok[:4] + "07" + ok[6:])[1], "outro_quadro")

    def test_hex_minusculo_aceito_como_character_digit(self):
        self.assertIsNone(rc.decode_hex(frame_hex(0x34, 45, 13, 27).lower())[1])

    def test_extract_hex_regras_da_linha(self):
        ok = frame_hex(0x34, 45, 13, 27)
        self.assertEqual(rc.extract_hex(log_line(ok, None) + "  \r"), ok)
        self.assertIsNone(rc.extract_hex("D/X ( 1): qualquer------" + ok))                        # outra origem
        self.assertIsNone(rc.extract_hex("sem quadro"))
        self.assertIsNone(rc.extract_hex("DataHandler.java--distribution--266 sem separador"))
        self.assertIsNone(rc.extract_hex(None))


class LogParsing(unittest.TestCase):
    def test_fixture_completa(self):
        p = parse(build_log(), year=2026)
        st = p["stats"]
        self.assertEqual(st["quadros_validos"], 19)                 # 18 + sentinela (íntegra pelo checksum); duplicata removida
        self.assertEqual(st["duplicatas_removidas"], 1)
        self.assertEqual(p["rejeitados"]["checksum"], 1)
        self.assertEqual(p["rejeitados"]["truncado"], 1)
        self.assertEqual(p["rejeitados"]["outro_quadro"], 1)
        self.assertEqual(len(p["chatty"]), 1)
        self.assertTrue(p["chatty"][0]["nwd_can"])
        self.assertEqual(p["chatty"][0]["n"], 12)
        self.assertTrue(p["has_time"])

    def test_duplicata_so_com_mesma_hora(self):
        h = frame_hex(0x34, 52, 17, 125)
        txt = log_line(h, "12-05 14:00:00.000") + "\n" + log_line(h, "12-05 14:00:00.000") + "\n" + log_line(h, "12-05 14:00:01.000") + "\n"
        p = parse(txt)
        self.assertEqual(p["stats"]["duplicatas_removidas"], 1)
        self.assertEqual(p["stats"]["quadros_validos"], 2)
        self.assertEqual(p["stats"]["repetidos_consecutivos"], 1)

    def test_formatos_de_hora(self):
        h = frame_hex(0x34, 52, 17, 125)
        brief = parse(log_line(h, None, "D/CAN     ( 7771)"))
        self.assertFalse(brief["has_time"])
        self.assertEqual(brief["stats"]["quadros_validos"], 1)
        thread = parse("12-05 14:00:00.123  7771  7790 D CAN     : DataHandler.java--distribution--266------" + h)
        self.assertTrue(thread["has_time"])
        yr = parse("2026-12-05 14:00:00.123 D/CAN     ( 7771): DataHandler.java--distribution--266------" + h)
        self.assertTrue(yr["year_in_log"])
        self.assertEqual(yr["frames"][0]["t"].year, 2026)

    def test_lacunas(self):
        L = [log_line(frame_hex(0x34, 52, 17, 125 + i), f"12-05 14:00:{i:02d}.000") for i in range(8)]
        L += [log_line(frame_hex(0x34, 52, 17, 140 + i), f"12-05 14:05:{i:02d}.000") for i in range(3)]
        g = rc._gaps(parse("\n".join(L))["frames"])
        self.assertEqual(g["0x34"]["n_lacunas"], 1)

    def test_utf16_com_bom(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "log.txt"
            p.write_bytes(build_log().encode("utf-16"))        # `adb logcat > arq` no PowerShell 5 grava UTF-16
            self.assertEqual(rc.analyze(p)["quadros"]["validos"], 19)


class Correlation(unittest.TestCase):
    def grade(self, rep, campo):
        return rep["campos"][campo]["grau"]

    def test_fixture_graus(self):
        rep = run(build_log(), build_annotations_csv())
        self.assertTrue(rep["simulated"])
        self.assertEqual(self.grade(rep, "trip_a_km"), "confirmado")
        self.assertEqual(self.grade(rep, "trip_b_km"), "confirmado")
        self.assertEqual(self.grade(rep, "autonomia"), "confirmado")
        # valor constante nas duas amostras: encaixa, mas não é independente
        self.assertEqual(self.grade(rep, "trip_a_consumo"), "provável")
        self.assertEqual(self.grade(rep, "trip_a_velocidade"), "provável")
        self.assertEqual(self.grade(rep, "hodometro"), "não verificado")
        self.assertIn("slot", rep["campos"]["hodometro"]["motivo"])
        km = rep["campos"]["trip_a_km"]
        self.assertEqual(km["melhor"]["k"], 1.0)
        self.assertEqual(km["melhor"]["endian"], "BE")
        self.assertEqual(km["amostras_usadas"], {"painel": 2, "tela_nwd": 1, "outro": 0})
        self.assertEqual(km["melhor"]["erro_max"], 0.0)

    def test_escala_certa_decimo(self):
        # a caixa mandaria km x10: 1250 e 1260 -> escala 0.1 (dentro da regra NWD <= 9999)
        log = stream([1250, 1260], fmt=lambda v: v)
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel"), ("2026-12-05 14:01:05", "Trip A km", "126", "km", "painel")]))
        c = rep["campos"]["trip_a_km"]
        self.assertEqual(c["grau"], "confirmado")
        self.assertEqual(c["melhor"]["k"], 0.1)

    def test_escala_errada(self):
        log = stream([125, 126])
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A km", "311", "km", "painel"), ("2026-12-05 14:01:05", "Trip A km", "977", "km", "painel")]))
        self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "não verificado")
        self.assertIn("nenhuma hipótese", rep["campos"]["trip_a_km"]["motivo"])

    def test_uma_amostra_nunca_confirma(self):
        rep = run(stream([125, 126]), ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel")]))
        c = rep["campos"]["trip_a_km"]
        self.assertEqual(c["grau"], "provável")
        self.assertTrue(any("independentes" in m for m in c["motivos"]))

    def test_so_tela_nwd_nao_confirma(self):
        rep = run(stream([125, 126]), ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "tela da NWD"),
                                           ("2026-12-05 14:01:05", "Trip A km", "126", "km", "tela da NWD")]))
        c = rep["campos"]["trip_a_km"]
        self.assertEqual(c["grau"], "provável")
        self.assertTrue(any("paridade" in m for m in c["motivos"]))

    def test_consumo_reciproco_km_por_litro(self):
        # quadro com km/L x10 (192 -> 19,2 km/L = 5,208 L/100km); painel em L/100km
        log = stream([192, 167], slot=0, fmt=lambda v: v, base=(52, 17, 125))
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A consumo", "5,2", "L/100km", "painel"),
                            ("2026-12-05 14:01:05", "Trip A consumo", "6,0", "L/100km", "painel")]))
        c = rep["campos"]["trip_a_consumo"]
        self.assertEqual(c["grau"], "confirmado", c)
        self.assertEqual(c["melhor"]["forma"], "reciproca")
        self.assertEqual(c["unidade_do_quadro"], "km/L")

    def test_consumo_direto_l100(self):
        log = stream([52, 60], slot=0)
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A consumo", "5,2", "L/100km", "painel"),
                            ("2026-12-05 14:01:05", "Trip A consumo", "6,0", "L/100km", "painel")]))
        c = rep["campos"]["trip_a_consumo"]
        self.assertEqual((c["grau"], c["melhor"]["forma"], c["melhor"]["k"], c["unidade_do_quadro"]), ("confirmado", "linear", 0.1, "L/100km"))

    def test_consumo_sem_unidade_no_painel_so_provavel(self):
        log = stream([52, 60], slot=0)
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A consumo", "5,2", "", "painel"), ("2026-12-05 14:01:05", "Trip A consumo", "6,0", "", "painel")]))
        c = rep["campos"]["trip_a_consumo"]
        self.assertEqual(c["grau"], "provável")
        self.assertTrue(any("unidade" in m for m in c["motivos"]))

    def test_little_endian_nao_confirma(self):
        # 125 e 126 gravados como LE: u16 BE = 0x7D00 = 32000 (acima da regra NWD) -> só LE encaixa
        log = stream([125, 126], fmt=rc.swap16)
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel"), ("2026-12-05 14:01:05", "Trip A km", "126", "km", "painel")]))
        c = rep["campos"]["trip_a_km"]
        self.assertEqual(c["grau"], "provável")
        self.assertEqual(c["melhor"]["endian"], "LE")
        self.assertTrue(any("little-endian" in m for m in c["motivos"]))
        self.assertTrue(any("faixa válida da NWD" in m for m in c["motivos"]))

    def test_sentinela_e_sem_quadro_na_janela(self):
        log = stream([0xFFFF, 126])
        rep = run(log, ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel"), ("2026-12-05 14:01:05", "Trip A km", "126", "km", "painel"),
                            ("2026-12-05 15:30:00", "Trip A km", "130", "km", "painel")]))
        c = rep["campos"]["trip_a_km"]
        motivos = " ".join(e["motivo"] for e in c["excluidas"])
        self.assertIn("sentinela", motivos)
        self.assertIn("sem quadro", motivos)
        self.assertEqual(c["amostras_usadas"]["painel"], 1)

    def test_offset_e_janela(self):
        log = stream([125, 126])
        a = ann([("2026-12-05 14:00:45", "Trip A km", "125", "km", "painel"), ("2026-12-05 14:01:45", "Trip A km", "126", "km", "painel")])
        self.assertEqual(run(log, a, window=5)["campos"]["trip_a_km"]["grau"], "não verificado")      # 45 s de distância
        rep = run(log, a, window=5, offset=-45)
        self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "confirmado")
        self.assertEqual(rep["parametros"]["offset_s"], -45)

    def test_log_brief_sem_hora(self):
        h = frame_hex(0x34, 52, 17, 125)
        rep = run(log_line(h, None) + "\n", ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel")]))
        self.assertFalse(rep["tempo"]["log_com_hora"])
        self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "não verificado")
        self.assertIn("não tem hora", rep["campos"]["trip_a_km"]["motivo"])
        self.assertTrue(any("sem hora" in n for n in rep["notas"]))

    def test_campo_desconhecido_e_slot_explicito(self):
        rep = run(stream([125, 126]), ann([("2026-12-05 14:00:05", "temperatura do café", "3", "C", "painel"),
                                           ("2026-12-05 14:00:05", "0x34.third", "125", "km", "painel"), ("2026-12-05 14:01:05", "0x34.third", "126", "km", "painel")]))
        self.assertEqual(rep["campos"]["?temperatura do café"]["grau"], "não verificado")
        self.assertEqual(rep["campos"]["slot_0x34_third"]["grau"], "confirmado")

    def test_sem_anotacoes(self):
        rep = run(build_log())
        self.assertEqual(rep["campos"], {})
        self.assertEqual(rep["anotacoes"]["lidas"], 0)
        self.assertTrue(any("nenhuma anotação" in n for n in rep["notas"]))
        self.assertEqual(rep["quadros"]["por_tipo"]["0x34"], 6)

    def test_log_sem_quadros(self):
        rep = run("--------- beginning of main\nI/foo( 1): nada\n", ann([("2026-12-05 14:00:05", "Trip A km", "125", "km", "painel")]))
        self.assertEqual(rep["quadros"]["validos"], 0)
        self.assertTrue(any("nenhum quadro" in n for n in rep["notas"]))
        self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "não verificado")

    def test_nao_simulado_nao_ganha_faixa(self):
        with tempfile.TemporaryDirectory() as d:
            lp = Path(d) / "captura_campo.txt"
            lp.write_text(stream([125, 126]), encoding="utf-8")
            rep = rc.analyze(lp)
            self.assertFalse(rep["simulated"])
            self.assertNotIn("SIMULADO", rc.to_markdown(rep).split("\n")[0])

    def test_anotacao_so_com_hora_usa_o_dia_do_log(self):
        rep = run(stream([125, 126]), ann([("14:00:05", "Trip A km", "125", "km", "painel"), ("14:01:05", "Trip A km", "126", "km", "painel")]))
        self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "confirmado")

    def test_anotacao_ilegivel(self):
        rep = run(stream([125]), ann([("ontem", "Trip A km", "125", "km", "painel"), ("2026-12-05 14:00:05", "Trip A km", "muitos", "km", "painel")]))
        self.assertEqual(len(rep["anotacoes"]["problemas"]), 2)
        self.assertEqual(rep["anotacoes"]["lidas"], 0)

    def test_numeros_ptbr(self):
        self.assertEqual(rc.parse_number("5,2"), (5.2, 1))
        self.assertEqual(rc.parse_number("127.324"), (127324.0, 0))
        self.assertEqual(rc.parse_number(125), (125.0, 0))
        self.assertEqual(rc.parse_number("1.444,5"), (1444.5, 1))
        self.assertEqual(rc.parse_number("abc"), (None, 0))

    def test_nomes_de_campo(self):
        c = rc.canonical_field
        self.assertEqual(c("Trip A 125 km")[0], "trip_a_km")
        self.assertEqual(c("Trip B – consumo médio")[0], "trip_b_consumo")
        self.assertEqual(c("Trip A vel. média")[0], "trip_a_velocidade")
        self.assertEqual(c("Autonomia restante")[0], "autonomia")
        self.assertEqual(c("Hodômetro")[0], "hodometro")
        self.assertEqual(c("Consumo instantâneo")[0], "consumo_instantaneo")
        self.assertEqual(c("viagem B distância")[0], "trip_b_km")
        self.assertIsNone(c("banana")[0])

    def test_json_de_anotacoes(self):
        with tempfile.TemporaryDirectory() as d:
            lp, ap = Path(d) / "raise_SINTETICO.txt", Path(d) / "a.json"
            lp.write_text(stream([125, 126]), encoding="utf-8")
            ap.write_text(build_annotations_json().replace("14:04:10", "14:01:05"), encoding="utf-8")
            rep = rc.analyze(lp, ap)
            self.assertEqual(rep["campos"]["trip_a_km"]["grau"], "confirmado")
            self.assertTrue(rep["simulated"])


class Sanitization(unittest.TestCase):
    SECRETS = ("aa:bb:cc:dd:ee:ff", "192.168.1.77", "91234-5678", "MinhaRedeCasa", "Fulano")

    def test_saida_sem_dados_pessoais(self):
        a = build_annotations_csv() + '2026-12-05 14:00:10,Trip A distância,125,km,painel,"Fulano ssid=CasaDoFulano 10.0.0.5 fone (11) 91234-5678"\n'
        rep = run(build_log(), a)
        md = rc.to_markdown(rep)
        js = json.dumps(rep, ensure_ascii=False)
        for s in self.SECRETS[:4] + ("CasaDoFulano", "10.0.0.5"):
            self.assertNotIn(s, md)
            self.assertNotIn(s, js)
        for s in ("DataHandler", "distribution--", "WifiService", "uid=1000"):
            self.assertNotIn(s, js)                                 # linhas cruas nunca entram
            self.assertNotIn(s, md)
        self.assertEqual(rep["linhas"]["nao_raise_removidas"], rep["linhas"]["total"] - rep["linhas"]["candidatas_raise"])

    def test_sanitize_texto_livre(self):
        t = rc.sanitize("MAC AA:BB:CC:DD:EE:FF ip 10.1.2.3:5555 ssid=Casa tel (11) 98888-7777")
        for s in ("AA:BB", "10.1.2.3", "Casa", "98888"):
            self.assertNotIn(s, t)

    def test_caminho_completo_nao_vaza(self):
        rep = run(build_log())
        self.assertNotIn("\\", rep["entrada"]["log"])
        self.assertNotIn("/", rep["entrada"]["log"])


class CliAndFixtures(unittest.TestCase):
    def test_fixtures_versionadas_em_dia(self):
        for name, txt in (("raise_SINTETICO_logcat_time.txt", build_log()), ("raise_SINTETICO_painel.csv", build_annotations_csv()),
                          ("raise_SINTETICO_painel.json", build_annotations_json())):
            p = FIX / name
            self.assertTrue(p.exists(), f"rode: python tests/test_raisecorr.py --regen ({name})")
            self.assertEqual(p.read_text(encoding="utf-8").replace("\r\n", "\n"), txt)
            self.assertIn("SINTÉTICO", txt.splitlines()[0] + txt.splitlines()[1] if name.endswith(".json") else txt.splitlines()[0])

    def test_cli_ponta_a_ponta(self):
        from toolkit.__main__ import main
        with tempfile.TemporaryDirectory() as d:
            out = Path(d) / "saida"
            buf = StringIO()
            with redirect_stdout(buf):
                rc_ = main(["raise-correlate", str(FIX / "raise_SINTETICO_logcat_time.txt"), "--annotations", str(FIX / "raise_SINTETICO_painel.csv"),
                            "--out", str(out)])
            self.assertEqual(rc_, 0)
            self.assertIn("[SIMULADO]", buf.getvalue())
            md = (out / "raise_correlate.md").read_text(encoding="utf-8")
            js = json.loads((out / "raise_correlate.json").read_text(encoding="utf-8"))
            self.assertTrue(md.startswith("> **SIMULADO"))
            self.assertTrue(js["simulated"])
            self.assertEqual(js["campos"]["trip_a_km"]["grau"], "confirmado")
            self.assertNotIn("aa:bb:cc:dd:ee:ff", md + json.dumps(js))

    def test_cli_recusa_saida_perigosa_e_entrada_inexistente(self):
        from toolkit.__main__ import main
        err = StringIO()
        with redirect_stderr(err):
            self.assertEqual(main(["raise-correlate", str(FIX / "nao_existe.txt")]), 2)
            self.assertEqual(main(["raise-correlate", str(FIX / "raise_SINTETICO_logcat_time.txt"), "--out", "C:/Windows/raise_x"]), 2)
        self.assertTrue(err.getvalue())

    def test_cli_json(self):
        from toolkit.__main__ import main
        with tempfile.TemporaryDirectory() as d:
            buf, err = StringIO(), StringIO()
            with redirect_stdout(buf), redirect_stderr(err):
                self.assertEqual(main(["raise-correlate", str(FIX / "raise_SINTETICO_logcat_time.txt"), "--out", str(Path(d) / "o"), "--json"]), 0)
            self.assertTrue(json.loads(buf.getvalue())["simulated"])

class FormatoFdCampo(unittest.TestCase):
    """Linhas REAIS do campo (2026-12-06, sem dado pessoal): formato FD, km/L = 1000/bruto."""
    L33 = "D/CAN     ( 7973): SourceFile--distribution--1------FD0E33FFFF008C199900000000007D"
    L34 = "D/CAN     ( 7973): SourceFile--distribution--1------FD093400610032003D0D"
    L35 = "D/CAN     ( 7973): SourceFile--distribution--1------FD093500A1001505F1EA"

    def dec(self, line):
        return rc.decode_hex(rc.extract_hex(line))

    def test_tres_linhas_reais(self):
        f33, _ = self.dec(self.L33)
        f34, _ = self.dec(self.L34)
        f35, _ = self.dec(self.L35)
        self.assertEqual(f33["raw"], [0xFFFF, 140, 0x1999])
        self.assertEqual(rc.nwd_decoded(0x33, f33["raw"], True), {"oil": None, "second": 140.0, "third": None})
        self.assertEqual(f34["raw"], [97, 50, 61])
        self.assertEqual(f35["raw"], [161, 21, 1521])
        d = rc.nwd_decoded(0x34, f34["raw"], True)
        self.assertAlmostEqual(1000 / f34["raw"][0], 10.3, 1)
        self.assertEqual(d["oil"], 9.7)
        self.assertAlmostEqual(1000 / f35["raw"][0], 6.2, 1)

    def test_formato_time_e_rejeicoes(self):
        self.assertIsNotNone(self.dec("12-06 10:33:23.456 " + self.L34)[0])
        self.assertEqual(self.dec(self.L34.replace("3D0D", "3D0E"))[1], "checksum")
        self.assertEqual(self.dec(self.L34[:-4])[1], "truncado")
        self.assertIsNone(rc.extract_hex("D/CAN ( 1): SourceFile--outra--1------FD093400610032003D0D"))
        self.assertEqual(self.dec(self.L34.replace("FD0934", "FD0A34"))[1], "outro_comprimento")



if __name__ == "__main__":
    if "--regen" in sys.argv:
        regen()
        print("fixtures regeneradas em", FIX)
    else:
        unittest.main()
