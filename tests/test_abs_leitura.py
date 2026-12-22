import os
import sys
import unittest
from unittest import mock

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "tools"))
import abs_leitura as m


class FakeElm:
    """Porta falsa (respostas SINTETICAS): responde conforme o ATSH atual."""
    def __init__(self, replies, heard=b"00 11 22 33 \r"):
        self.replies, self.heard, self.sent, self.buf, self.node = replies, heard, [], b"", None

    def reset_input_buffer(self): self.buf = b""

    def read(self, n):
        r, self.buf = self.buf, b""
        return r

    def write(self, b):
        c = b.decode().strip()
        if not c:
            return
        self.sent.append(c)
        if c.startswith("ATSH"):
            self.node = c[4:]
        if c == "ATMA":
            self.buf = self.heard + b">"
        elif c.startswith("AT"):
            self.buf = b"OK\r>"
        else:
            self.buf = self.replies.get((self.node, c), b"NO DATA\r") + b"\r>"


def run(replies, **kw):
    s = FakeElm(replies, **kw)
    return m.run(m.Elm(s, lambda _: None)), s.sent


ID = {("6AD", "2180"): b"61 80 96 65 "}


class AbsLeituraTest(unittest.TestCase):
    def test_multiframe_diz_a_roda(self):
        r, _ = run({**ID, ("6AD", "17FF00"): b"008 \r0: 57 02 53 35 60 53 \r1: 20 20 00 00 00 00 00 "})
        self.assertIn("C1335  sensor da roda TRASEIRA DIREITA  estado 60 (PRESENTE agora", r)
        self.assertIn("C1320  sensor da roda DIANTEIRA ESQUERDA  estado 20 (memorizada", r)

    def test_sem_quadros_nao_transmite(self):
        for heard in (b"", b"CAN ERROR\r"):
            r, sent = run(ID, heard=heard)
            self.assertIn("Nada foi transmitido", r)
            self.assertFalse([c for c in sent if not c.startswith("AT")])

    def test_abs_mudo_usa_bsi_de_controle(self):
        self.assertIn("RESPONDEU", run({("752", "2180"): b"61 80 01 "})[0])
        self.assertIn("nao alcanca", run({})[0])

    def test_recusa_e_truncada_nunca_viram_sem_falha(self):
        for bad in (b"7F 17 11 ", b"57 02 53 35 60 ", b"NO DATA"):
            r, _ = run({**ID, ("6AD", "17FF00"): bad})
            self.assertIn("PARE", r)
        self.assertIn("nenhum codigo", run({**ID, ("6AD", "17FF00"): b"57 00 "})[0])

    def test_lista_fechada(self):
        s = FakeElm({})
        for c in ("14FF00", "10C0", "81", "3E", "21C0"):
            with self.assertRaises(ValueError):
                m.ask(m.Elm(s, lambda _: None), m.ABS, c)
        self.assertEqual([], s.sent)


if __name__ == "__main__":
    unittest.main()
