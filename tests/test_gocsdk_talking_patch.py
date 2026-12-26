import os, re, struct, sys, unittest
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)
from rom import gocsdk_talking_patch as p
from rom import nativeexp_approval as NX

REAL = os.path.join(ROOT, "firmware", "modified", "rom09-nativeexp", "gocsdk_xr829")


class Synthetic(unittest.TestCase):
    def blob(self):
        return b"\x11" * 16 + p.FORMAT_BEFORE + b"\x22" * 16

    def test_troca_so_dois_bytes(self):
        d = self.blob()
        o = p.apply(d, base_sha=None, off=16)
        self.assertEqual(len(o), len(d))
        diff = [i for i in range(len(d)) if d[i] != o[i]]
        w = 16 + p.WINDOW_OFF - p.FORMAT_OFF
        self.assertEqual(diff, [w, w + 1])
        self.assertEqual((d[w:w + 2], o[w:w + 2]), (p.BEFORE, p.AFTER))

    def test_formato_consome_os_tres_argumentos(self):
        conv = lambda s: re.findall(rb"%([a-z)])", s)
        self.assertEqual(conv(p.FORMAT_BEFORE), [b"s", b")", b"s"])
        self.assertEqual(conv(p.FORMAT_AFTER), [b"s", b"d", b"s"])
        self.assertEqual((p.FORMAT_AFTER[:-1] % (b"f", 2, b"010C")), b"f because cur talking(2) skip obd data 010C")

    def test_recusa_divergente(self):
        with self.assertRaises(ValueError):
            p.apply(self.blob())                                   # sha
        with self.assertRaises(ValueError):
            p.apply(p.apply(self.blob(), None, 16), None, 16)      # ja corrigido


class Aprovacao(unittest.TestCase):
    """As constantes do perfil 1.1 batem com o patch; o manifesto versionado so vale na 1.1."""
    def test_constantes_iguais_as_do_patch(self):
        self.assertEqual((NX.TALK_OFF, NX.TALK_BEFORE, NX.TALK_AFTER), (p.WINDOW_OFF, p.BEFORE, p.AFTER))
        self.assertEqual(NX.NEW_SHA, p.BASE_DUALPASS_SHA)
        self.assertNotEqual(NX.TALK_NEW_SHA, NX.NEW_SHA)

    def test_manifesto_versionado_so_vale_na_110(self):
        path = os.path.join(ROOT, NX.TALK_APPROVAL_REL)
        self.assertEqual(NX.read_approval(path, label=NX.TALK_LABEL)[2], [])
        for label in (NX.LABELS[0], NX.LABELS[1], None):
            self.assertTrue(NX.read_approval(path, label=label)[2], label)
        self.assertTrue(NX.read_approval(os.path.join(ROOT, NX.APPROVAL_REL), label=NX.TALK_LABEL)[2])


@unittest.skipUnless(os.path.exists(REAL), "binario proprietario ausente")
class Real(unittest.TestCase):
    def test_real(self):
        with open(REAL, "rb") as f:
            d = f.read()
        if p.sha256(d) != p.BASE_DUALPASS_SHA:
            self.skipTest("binario local nao e o dual-pass")
        o = p.apply(d)
        self.assertEqual([i for i in range(len(d)) if d[i] != o[i]], [p.WINDOW_OFF, p.WINDOW_OFF + 1])
        self.assertEqual(d.count(p.FORMAT_BEFORE), 1)
        self.assertEqual(p.sha256(o), NX.TALK_NEW_SHA)
        # o texto e mesmo o usado em 0x6a1ee (ldr r2,[pc,#0x88] em 0x6a1e6; add r2,pc)
        lit = struct.unpack("<I", d[0x6A270:0x6A274])[0]
        self.assertEqual((lit + 0x6A1EE + 4) & 0xFFFFFFFF, p.FORMAT_OFF)


if __name__ == "__main__":
    unittest.main()
