"""Guarda estática do framework de comandos / consulta ativa Raise (ROM 0.6, CMD01/CMD02, RAISE R02/R03).

Garante, no fonte, o que o desenho promete: a transação Binder 5 só é emitida por NwdTripQueryTransport; o encoder só conhece
os 3 quadros capturados; nenhuma UI chama transporte; nenhum byte[] público; o modo real segue fechado por constante; sem agendador.
NÃO altera nem afrouxa tests/test_rom05_readonly.py (as classes novas NÃO entram na lista NOVOS da 0.5).
"""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / "android/app/src/main/java/br/os308/shell"
CMD = J / "vehicle/command"
TRANSPORT = "NwdTripQueryTransport"
# Pontos que JÁ existiam antes da consulta ativa: só assinam/cancelam callbacks (NwdTxGuard 11/12/17/18/27/28; mídia).
LEGACY_TRANSACT = {"NwdCanBinderLink", "NwdMediaBinderLink"}
# Raiz de composição que pode referenciar o transporte (vazia: a ligação ao app ainda não foi feita; ao ligar, o arquiteto edita aqui).
COMPOSITION_ROOT = set()
TRANSPORT_NAMES = re.compile(r"\b(NwdTripQueryTransport|SimulatorTransport|CommandTransport|NwdQueryGuard|RaiseTripQueryFrames)\b")

TRANSACT = re.compile(r"\.transact\s*\(")
SEM_AGENDADOR = re.compile(r"\bHandler\b|\bTimer\b|ScheduledExecutor|ExecutorService|Executors\.|postDelayed|AlarmManager|JobScheduler|new Thread\b|\bChoreographer\b")
PROIBIDO = re.compile(r"sendBroadcast|sendOrderedBroadcast|startService|bindService|startActivity|Settings\.\w+\.put|getOutputStream|"
                      r"FileOutputStream|FileWriter|Runtime\.getRuntime|ProcessBuilder|setprop|createRfcomm|createBond|\.insert\(|\.update\(|"
                      r"\.delete\(|/dev/|ttyS\d|i2c-|new Intent\(|ACTION_KEY_VALUE|SharedPreferences|\.edit\(\)")
PUBLIC_BYTES = re.compile(r"\bpublic\b[^;{=\n]*byte\s*\[\s*\]")
HEXROW = re.compile(r"\bb\(((?:\s*0x[0-9A-Fa-f]{2}\s*,?)+)\)")

EXPECTED_WIRE = ["FD048F33C6", "FD048F34C7", "FD048F35C8"]      # o que sai na UART (capturado do carro, ADR-018 §1.2)
EXPECTED_BINDER = ["FD048F3300", "FD048F3400", "FD048F3500"]    # o que o Binder tx 5 RECEBE (último byte reservado)
EXPECTED_ROWS = EXPECTED_WIRE + EXPECTED_BINDER                 # ordem das tabelas no fonte (WIRE, BINDER)


def sem_comentario(s):
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", s, flags=re.S))


def src(path):
    return sem_comentario(path.read_text(encoding="utf-8"))


def main_sources():
    return [f for f in (ROOT / "android").glob("*/src/main/java/**/*.java")]


class Transporte(unittest.TestCase):
    def test_transact_so_nos_pontos_conhecidos_e_o_transporte_da_consulta(self):
        com = {f.stem for f in main_sources() if TRANSACT.search(src(f))}
        self.assertEqual(LEGACY_TRANSACT | {TRANSPORT}, com)

    def test_em_vehicle_command_so_o_transporte_chama_transact(self):
        com = {f.stem for f in CMD.glob("*.java") if TRANSACT.search(src(f))}
        self.assertEqual({TRANSPORT}, com)
        self.assertEqual(1, len(TRANSACT.findall(src(CMD / f"{TRANSPORT}.java"))), "exatamente uma chamada")

    def test_transporte_passa_pela_guarda_antes_do_transact_e_usa_a_tx5_da_guarda(self):
        s = src(CMD / f"{TRANSPORT}.java")
        i = s.index(".transact(")
        self.assertIn("NwdQueryGuard.check(", s[:i])
        self.assertIn("writeByteArray(", s[:i])
        self.assertIn("writeInterfaceToken(", s[:i])
        self.assertRegex(s[i:i + 120], r"NwdQueryGuard\.TX_WRITE_CHECKSUM_DATA")
        self.assertNotIn("bindService", s)
        self.assertNotIn("NwdTxGuard.ALLOWED", s)
        self.assertRegex(s, r"private volatile boolean armed;")   # nasce desarmado

    def test_nwdtxguard_intacto_e_sem_tx5(self):
        s = src(J / "vehicle/NwdTxGuard.java")
        codigos = sorted(int(x) for x in re.findall(r"TX_\w+\s*=\s*(\d+)\s*;", s))
        self.assertEqual([11, 12, 17, 18, 27, 28], codigos)
        self.assertNotIn("5", [str(c) for c in codigos])

    def test_guarda_da_tx5_so_existe_dentro_de_command(self):
        for f in main_sources():
            if CMD in f.parents:
                continue
            self.assertIsNone(re.search(r"TX_WRITE_CHECKSUM_DATA|doCheckSumAndWriteData2Uart4CanBox", src(f)), f)


class Encoder(unittest.TestCase):
    def test_allowlist_de_bytes_sao_exatamente_as_tres_sequencias(self):
        s = src(CMD / "RaiseTripQueryFrames.java")
        rows = ["".join(x[2:] for x in re.split(r"\s*,\s*", m.strip().rstrip(",").strip())) for m in HEXROW.findall(s)]
        self.assertEqual(EXPECTED_ROWS, [r.upper() for r in rows])

    def test_nenhum_outro_literal_de_quadro_fora_do_encoder_e_da_guarda(self):
        for f in CMD.glob("*.java"):
            if f.stem in ("RaiseTripQueryFrames", "NwdQueryGuard"):
                continue
            s = src(f)
            self.assertIsNone(re.search(r"0x8[EF]\b|0xFD\b|0x38\b|0x7D\b|new byte\s*\[\s*\]\s*\{", s), f)
            if f.stem == "NwdApkIdentity":   # allowlist nominal (C41/D6): só a constante CERT_SHA256 (SHA-256 do certificado, não é quadro)
                s, n = re.subn(r'static final String CERT_SHA256\s*=\s*"[0-9a-f]{64}"\s*;', "", s)
                self.assertEqual(1, n, "NwdApkIdentity.CERT_SHA256 deve existir uma vez")
            self.assertIsNone(re.search(r'"[0-9A-Fa-f]{10,}"', s), f)   # nenhum payload hex literal fora da tabela

    def test_catalogo_nao_tem_payload_para_ideias(self):
        s = src(CMD / "VehicleCommandCatalog.java")
        for ideia in ("BSI_DOOR_LOCK_IDEA", "COURTESY_LIGHTING_IDEA", "BSI_COMFORT_SETTINGS_IDEA"):
            self.assertRegex(s, ideia)
        self.assertRegex(s, r"(?s)private static CommandContract idea\(.*?\bnull,")   # payload = null, nenhum byte inventado
        # C41/D6: UMA exceção nominal. PARKED_PILOT_APPROVED só aparece uma vez (DEFAULT = build(...)) e a maturidade só chega às três
        # consultas do trio da Trip; ideias e TRIP_A_RESET ficam IDEA; nenhuma outra maturidade real em lugar nenhum.
        self.assertNotRegex(s, r"CommandMaturity\.(BENCH_VERIFIED|VEHICLE_VERIFIED|USER_ENABLED)")
        self.assertEqual(1, len(re.findall(r"CommandMaturity\.PARKED_PILOT_APPROVED", s)))
        self.assertRegex(s, r"DEFAULT\s*=\s*build\(CommandMaturity\.PARKED_PILOT_APPROVED\)\s*;")
        usos = re.findall(r"l\.add\(\s*(\w+)\(\s*CommandId\.(\w+)[^;]*?\braiseMaturity\s*\)\s*\)\s*;", s)
        self.assertEqual([("raise", "RAISE_TRIP_INSTANT_QUERY"), ("raise", "RAISE_TRIP_A_QUERY"), ("raise", "RAISE_TRIP_B_QUERY")], usos)
        self.assertEqual(4, len(re.findall(r"\braiseMaturity\b", s)), "raiseMaturity: parâmetro + 3 usos no trio, mais nada")
        self.assertNotIn("TRIP_A_RESET", "".join(x[1] for x in usos))
        self.assertRegex(s, r"(?s)CommandId\.TRIP_A_RESET.*?CommandMaturity\.IDEA\)\);")
        self.assertRegex(s, r"(?s)private static CommandContract idea\(.*?CommandMaturity\.IDEA\);")
        self.assertNotRegex(s, r"INJET|THROTTLE|ACCEL|BRAKE|STEER|AIRBAG|IMMOB|REMOTE_START")


class Fronteiras(unittest.TestCase):
    def test_nenhuma_ui_ou_outro_pacote_referencia_transporte_ou_encoder(self):
        for f in main_sources():
            if CMD in f.parents or f.stem in COMPOSITION_ROOT:
                continue
            m = TRANSPORT_NAMES.search(src(f))
            self.assertIsNone(m, f"{f.name} referencia {m and m.group(0)}")

    def test_telas_e_widgets_nao_usam_o_executor_com_bytes_nem_o_transporte(self):
        for d in ("screens", "widget", "core"):
            for f in (J / d).rglob("*.java"):
                self.assertNotRegex(src(f), r"NwdTripQueryTransport|RaiseTripQueryFrames|NwdQueryGuard", f)

    def test_nenhum_byte_array_publico(self):
        for f in CMD.glob("*.java"):
            s = src(f)
            self.assertIsNone(PUBLIC_BYTES.search(s), f"{f.name}: byte[] público")
            if "byte[]" in s:
                self.assertIn(f.stem, ("RaiseTripQueryFrames", "NwdQueryGuard", TRANSPORT, "SimulatorTransport", "CommandContract"), f.name)
        for nome in ("RaiseTripQueryFrames", "NwdQueryGuard"):
            self.assertRegex(src(CMD / f"{nome}.java"), rf"(?m)^final class {nome}\b")   # classe do pacote, não public
        # interfaces públicas do pacote (membros implicitamente públicos) não têm byte[]
        for nome in ("VehicleFacts", "RxObserver", "CommandTransport"):
            self.assertNotIn("byte[]", src(CMD / f"{nome}.java"), nome)

    def test_modo_real_fechado_por_constante(self):
        s = src(CMD / "RealModeGate.java")
        self.assertRegex(s, r"BUILD_ALLOWS_REAL\s*=\s*false\s*;")
        for f in CMD.glob("*.java"):
            self.assertNotIn("BuildConfig", src(f), f)
        for f in main_sources():
            if f.stem != "RealModeGate":
                self.assertNotRegex(src(f), r"BUILD_ALLOWS_REAL\s*=", f)

    def test_sem_agendador_nem_polling_automatico(self):
        for f in CMD.glob("*.java"):
            self.assertIsNone(SEM_AGENDADOR.search(src(f)), f.name)

    def test_pacote_command_so_le_nada_de_proibido(self):
        for f in CMD.glob("*.java"):
            m = PROIBIDO.search(src(f))
            self.assertIsNone(m, f"{f.name}: {m and m.group(0)}")

    def test_rx_so_le_do_store_e_nao_instala_tap(self):
        for f in CMD.glob("*.java"):
            s = src(f)
            self.assertIsNone(re.search(r"setFrameTap|NwdTripLog\.apply|beginSession|\.restore\(|store\.(put|clear)\(|NwdTripStore\.get\(\)\.(put|clear)", s), f.name)
            if f.stem != "NwdStoreRxObserver":
                self.assertNotRegex(s, r"\bNwdTripStore\b|\bNwdTripLog\b", f.name)


class NaoAfrouxa(unittest.TestCase):
    def test_classes_novas_nao_estao_na_lista_da_rom05_e_proibido_continua_pegando_transact(self):
        t = (ROOT / "tests/test_rom05_readonly.py").read_text(encoding="utf-8")
        self.assertNotIn("vehicle/command", t)
        self.assertIn(r"\.transact\(", t)
        novos = re.search(r"NOVOS = \[(.*?)\]", t, re.S).group(1)
        for nome in ("Raise", "Command", "Nwd" + "Query", "SimulatorTransport", "NwdTripQueryTransport"):
            self.assertNotIn(nome, novos)

    def test_flags_da_rom_continuam_sem_ligar_raise_tx(self):
        d = json.loads((ROOT / "rom/overlay/308os_rom_features.json").read_text(encoding="utf-8"))
        self.assertEqual("off", d["features"]["raise_tx"])
        self.assertEqual("off", d["features"].get("raise_trip_query", "off"), "flag nova só pode nascer off (decisão do arquiteto)")

    def test_contrato_json_bate_com_a_tabela(self):
        base = next((ROOT / "docs/esteira").rglob("RAISE_ACTIVE_CONTRACT.json"), None)
        if base is None:
            self.skipTest("pacote da esteira não está no checkout")
        c = json.loads(base.read_text(encoding="utf-8"))
        self.assertEqual(EXPECTED_BINDER, [r["binder_payload_hex"] for r in c["requested"]])
        self.assertEqual(EXPECTED_WIRE, [r["expected_wire_hex"] for r in c["requested"]])
        self.assertEqual(3, c["rate_limit"]["max_frames"])
        self.assertEqual(10, c["rate_limit"]["window_seconds"])
        self.assertFalse(c["rate_limit"]["auto_polling"])


class AutoTeste(unittest.TestCase):
    def test_padroes_detectam_o_que_proibem(self):
        self.assertTrue(TRANSACT.search("b.transact (5, d, r, 0)"))
        self.assertTrue(PUBLIC_BYTES.search("public byte[] payload() {"))
        self.assertTrue(PUBLIC_BYTES.search("public void send(byte [] x)"))
        self.assertFalse(PUBLIC_BYTES.search("static byte[] binderPayload(RaiseTripQuery q) {"))
        self.assertTrue(SEM_AGENDADOR.search("new Handler(Looper.getMainLooper()).postDelayed(r, 1)"))
        self.assertTrue(PROIBIDO.search("ctx.sendBroadcast(i)"))
        self.assertTrue(PROIBIDO.search('new File("/dev/ttyS4")'))
        self.assertTrue(TRANSPORT_NAMES.search("new NwdTripQueryTransport(src)"))
        self.assertNotIn("c", sem_comentario("x /* c */ // z\n y").replace("x", "").replace("y", "").replace("z", ""))
        self.assertEqual("x  y", " ".join(sem_comentario("x /* c */ // z\n y").split()).replace(" ", "  ", 1))
        row = HEXROW.findall("b(0xFD, 0x04, 0x8F, 0x33, 0xC6)")
        self.assertEqual(1, len(row))


if __name__ == "__main__":
    unittest.main()
