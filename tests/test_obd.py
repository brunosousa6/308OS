"""Testes do provider OBD-II (ELM327): guarda, parsing, transcrições SIMULADAS, TCP em loopback. Stdlib apenas."""
from __future__ import annotations

import socket
import sys
import threading
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import obd_elm  # noqa: E402
from toolkit.obd_elm import (  # noqa: E402
    BlockedObdCommand, ElmObdProvider, ElmSession, ElmTransport, ObdTimeout, ReplayError, ReplayTransport,
    SerialTransport, TcpTransport, check_obd_command, make_obd_provider, parse_reply)
from toolkit.vehicle import Obd2Provider, validate_snapshot  # noqa: E402

OBD_DIR = ROOT / "simulation" / "obd"
FULL = {"speed_kmh": 60, "rpm": 1726.0, "coolant_temp_c": 83, "intake_temp_c": 19, "outside_temp_c": 25,
        "engine_load_pct": 36.08, "throttle_pct": 15.69, "fuel_level_pct": 61.96, "battery_v": 14.5, "maf_gs": 5.0}


def replay(name: str) -> ElmObdProvider:
    return ElmObdProvider(ReplayTransport.from_file(OBD_DIR / f"{name}.txt"), timeout=0.5, retries=2)


class TestGuard(unittest.TestCase):
    def test_allowed(self):
        for c in ("ATZ", "ate0", "AT L0", "ATS0", "ATH0", "ATSP0", "010D", "01 0C", "01 2f"):
            check_obd_command(c)
        for pid in obd_elm.POLL_PIDS:
            check_obd_command(f"01{pid:02X}")

    def test_blocked(self):
        for c in ("04", "0400", "04 00", "03", "07", "08", "0800", "09 02", "2F", "2F 00 00", "3B", "3B 00", "10 03", "22 F1 90",
                  "0100", "0101", "01FF", "ATSP6", "ATRV", "ATPC", "ATD", "ATWS", "ATE1", "AT", "", "   ", "010D\r04",
                  "010D\n0400", "010D\x00", "atz;04"):
            with self.assertRaises(BlockedObdCommand, msg=repr(c)):
                check_obd_command(c)

    def test_mode04_never_reaches_wire(self):
        t = ReplayTransport("# SIMULADO\n@ ATZ\nOK\n")
        for c in ("04", "0400", "2F", "3B"):
            with self.assertRaises(BlockedObdCommand):
                t.send_line(c)
            with self.assertRaises(BlockedObdCommand):
                ElmSession(t).send(c)
        self.assertEqual(t.sent, [])

    def test_transport_level_guard_on_real_transports(self):
        class Spy(ElmTransport):
            wrote: list = []

            def _write(self, data):
                self.wrote.append(data)
        s = Spy()
        with self.assertRaises(BlockedObdCommand):
            s.send_line("04")
        self.assertEqual(Spy.wrote, [])
        s.send_line("01 0d")
        self.assertEqual(Spy.wrote, [b"010D\r"])

    def test_replay_file_with_forbidden_command_rejected(self):
        for cmd in ("04", "2F", "3B", "08"):
            with self.assertRaises(ReplayError):
                ReplayTransport(f"# SIMULADO\n@ {cmd}\nOK\n")

    def test_polled_pids_are_exactly_the_decoder_pids(self):
        # o toolkit consulta o conjunto básico; o decodificador conhece todos os PIDs do app Java (paridade de fórmulas)
        self.assertTrue(set(obd_elm.POLL_PIDS) <= set(Obd2Provider.PIDS))
        self.assertEqual(set(Obd2Provider.PIDS), set(Obd2Provider.PID_LEN))
        for c in obd_elm.ALLOWED_COMMANDS:
            self.assertTrue(c.startswith("AT") or c.startswith("01"))


class TestParse(unittest.TestCase):
    def test_variants(self):
        for raw in ("41 0D 3C\r\r>", "410D3C\r\r>", "010D\r41 0D 3C\r\r>", "SEARCHING...\r410D3C\r\r>", "410D3C\r410D3C\r\r>"):
            r = parse_reply(raw, "010D")
            self.assertEqual(r.status, "DATA", raw)
            self.assertEqual(obd_elm.decode_pid_reply(r), ("speed_kmh", 60), raw)

    def test_errors(self):
        cases = {"NO DATA\r\r>": "NO DATA", "?\r\r>": "?", "STOPPED\r\r>": "STOPPED", "SEARCHING...\rUNABLE TO CONNECT\r\r>": "UNABLE TO CONNECT",
                 "BUS INIT: ...ERROR\r\r>": "ERROR", "\r\r>": "EMPTY", "41 0D\r\r>": "ERROR", "41 0C 3C\r\r>": "OTHER"}
        for raw, st in cases.items():
            self.assertEqual(parse_reply(raw, "010D").status, st, raw)

    def test_rpm_two_bytes_and_short(self):
        self.assertEqual(obd_elm.decode_pid_reply(parse_reply("410C1AF8>", "010C")), ("rpm", 1726.0))
        self.assertEqual(parse_reply("410C1A>", "010C").status, "ERROR")   # curta: não decodifica

    def test_same_formulas_as_decode(self):
        self.assertEqual(obd_elm.decode_pid_reply(parse_reply("41 05 7B>", "0105")), Obd2Provider.decode("41 05 7B"))


class TestTranscripts(unittest.TestCase):
    def test_all_transcripts_marked_simulated(self):
        files = sorted(OBD_DIR.glob("*.txt"))
        self.assertGreaterEqual(len(files), 5)
        for f in files:
            first = next(ln for ln in f.read_text(encoding="utf-8").splitlines() if ln.strip())
            self.assertTrue(first.upper().startswith("# SIMULADO"), f.name)
            ReplayTransport.from_file(f)   # valida cabeçalho + guarda

    def test_missing_header_rejected(self):
        with self.assertRaises(ReplayError):
            ReplayTransport("@ ATZ\nOK\n")

    def _assert_flags(self, snap):
        self.assertIs(snap["simulated"], True)
        self.assertEqual(snap["source"], "obd2_elm327_replay")
        self.assertEqual(validate_snapshot(snap), [])

    def test_happy_path(self):
        p = replay("happy_path")
        s = p.snapshot(1000.0)
        self._assert_flags(s)
        for k, v in FULL.items():
            self.assertAlmostEqual(s[k], v, places=2, msg=k)
        self.assertEqual(s["obd"]["status"], "ok")
        self.assertEqual(s["obd"]["adapter"], "ELM327 v1.5")
        self.assertEqual(s["obd"]["init_warnings"], [])
        self.assertEqual(s["timestamp_ms"], 1000000)
        self.assertEqual(p.transport.unmatched, [])
        self.assertEqual(p.transport.sent[:len(obd_elm.INIT_SEQUENCE)], list(obd_elm.INIT_SEQUENCE))
        self.assertTrue(all(c in obd_elm.ALLOWED_COMMANDS for c in p.transport.sent))
        self.assertIsNone(s["dtc_count"])           # não lido: não verificado
        self.assertEqual(s["gear"], "?")

    def test_ignition_off(self):
        p = replay("ignition_off")
        s = p.snapshot()
        self._assert_flags(s)
        self.assertEqual(s["obd"]["status"], "no_ecu")
        self.assertIsNone(s["speed_kmh"])
        self.assertEqual(s["obd"]["pids_ok"], [])
        self.assertLess(len(p.transport.sent), 12)   # parou no primeiro UNABLE TO CONNECT

    def test_no_response(self):
        p = replay("no_response")
        s = p.snapshot()
        self._assert_flags(s)
        self.assertEqual(s["obd"]["status"], "no_response")
        self.assertEqual(p.transport.sent, ["ATZ"] * 3)   # 1 + 2 retries
        self.assertIsNone(s["rpm"])
        with self.assertRaises(ObdTimeout):
            ElmSession(ReplayTransport.from_file(OBD_DIR / "no_response.txt"), timeout=0.2).send("ATZ")

    def test_fragmented(self):
        p = replay("fragmented")
        s = p.snapshot()
        self._assert_flags(s)
        for k, v in FULL.items():
            self.assertAlmostEqual(s[k], v, places=2, msg=k)
        self.assertEqual(s["obd"]["status"], "ok")
        self.assertEqual(p.transport.unmatched, [])

    def test_mixed_errors(self):
        p = replay("mixed_errors")
        s = p.snapshot()
        self._assert_flags(s)
        self.assertEqual(s["obd"]["status"], "partial")
        self.assertEqual(s["speed_kmh"], 60)
        self.assertEqual(s["rpm"], 1726.0)          # após STOPPED + retry
        self.assertEqual(s["coolant_temp_c"], 83)   # após timeout + retry
        self.assertEqual(s["maf_gs"], 5.0)          # após resposta sem prompt + retry
        self.assertEqual(s["battery_v"], 14.5)
        self.assertEqual(s["obd"]["pids_failed"], {"0104": "NO DATA", "010F": "?", "0111": "NO DATA", "012F": "NO DATA", "0146": "NO DATA"})
        self.assertIsNone(s["engine_load_pct"])

    def test_second_snapshot_does_not_reinit(self):
        p = replay("happy_path")
        p.snapshot()
        n = len(p.transport.sent)
        p.snapshot()
        self.assertEqual(len(p.transport.sent), n + len(obd_elm.POLL_PIDS))


class FakeElm(threading.Thread):
    """Servidor ELM327 falso em 127.0.0.1 (loopback) — não é hardware nem rede externa."""
    REPLIES = {"ATZ": "ELM327 v1.5", "ATE0": "OK", "ATL0": "OK", "ATS0": "OK", "ATH0": "OK", "ATAT0": "OK", "ATSTC8": "OK", "ATSP0": "OK",
               "010D": "SEARCHING...\r410D3C", "010C": "410C1AF8"}

    def __init__(self):
        super().__init__(daemon=True)
        self.srv = socket.socket()
        self.srv.bind(("127.0.0.1", 0))
        self.srv.listen(1)
        self.port = self.srv.getsockname()[1]
        self.received: list[str] = []

    def run(self):
        try:
            c, _ = self.srv.accept()
        except OSError:
            return
        buf = b""
        with c:
            while True:
                try:
                    d = c.recv(256)
                except OSError:
                    return
                if not d:
                    return
                buf += d
                while b"\r" in buf:
                    line, buf = buf.split(b"\r", 1)
                    cmd = line.decode()
                    self.received.append(cmd)
                    rep = self.REPLIES.get(cmd, "NO DATA")
                    out = (rep + "\r\r>").encode()
                    c.sendall(out[:3]); c.sendall(out[3:])   # fragmenta de propósito


class TestTcpLoopback(unittest.TestCase):
    def test_constructor_does_not_connect(self):
        t = TcpTransport("203.0.113.1", 1)   # TEST-NET-3: jamais alcançado, pois nada conecta
        self.assertIsNone(t._sock)
        p = ElmObdProvider(t)
        self.assertIsNone(t._sock)
        self.assertFalse(p.simulated)

    def test_real_transport_flags_and_polling(self):
        srv = FakeElm()
        srv.start()
        p = ElmObdProvider(TcpTransport("127.0.0.1", srv.port), timeout=1.0, retries=0)
        try:
            s = p.snapshot()
        finally:
            p.close()
            srv.srv.close()
        self.assertIs(s["simulated"], False)       # transporte real => simulated False
        self.assertEqual(s["source"], "obd2_elm327")
        self.assertEqual((s["speed_kmh"], s["rpm"]), (60, 1726.0))
        self.assertEqual(s["obd"]["status"], "partial")
        self.assertEqual(srv.received[:len(obd_elm.INIT_SEQUENCE)], list(obd_elm.INIT_SEQUENCE))
        self.assertTrue(all(c in obd_elm.ALLOWED_COMMANDS for c in srv.received))
        self.assertEqual(validate_snapshot(s), [])

    def test_connection_refused_is_reported_not_raised(self):
        s0 = socket.socket()
        s0.bind(("127.0.0.1", 0))
        port = s0.getsockname()[1]
        s0.close()   # porta livre => recusada
        p = ElmObdProvider(TcpTransport("127.0.0.1", port, connect_timeout=1.0))
        s = p.snapshot()
        self.assertEqual(s["obd"]["status"], "transport_error")
        self.assertIs(s["simulated"], False)


class TestSerialAndFactory(unittest.TestCase):
    def test_serial_optional(self):
        t = SerialTransport("COM_INEXISTENTE")
        if not SerialTransport.available():
            with self.assertRaises(obd_elm.ObdTransportError):
                t.open()

    def test_factory(self):
        self.assertIsNone(make_obd_provider())
        p = make_obd_provider(replay=str(OBD_DIR / "happy_path.txt"))
        self.assertTrue(p.simulated)
        self.assertIsInstance(make_obd_provider(host="192.168.0.10").transport, TcpTransport)
        with self.assertRaises(obd_elm.ObdError):
            make_obd_provider(replay="x", host="y")

    def test_cli_replay(self):
        import contextlib
        import io
        import json
        from toolkit.__main__ import main
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            rc = main(["--obd-replay", str(OBD_DIR / "happy_path.txt"), "vehicle", "--count", "1"])
        self.assertEqual(rc, 0)
        d = json.loads(buf.getvalue())
        self.assertTrue(d["simulated"])
        self.assertEqual(d["source"], "obd2_elm327_replay")
        self.assertEqual(d["speed_kmh"], 60)


if __name__ == "__main__":
    unittest.main()
