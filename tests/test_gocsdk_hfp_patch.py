import os, sys, unittest, tempfile, json
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)
from rom import gocsdk_hfp_patch as p

REAL = os.path.join(ROOT, "firmware", "modified", "rom09-nativeexp", "gocsdk_xr829")


class Synthetic(unittest.TestCase):
    def blob(self):
        b = bytearray(b"\x00" * 64)
        b[16:20] = p.BEFORE
        return bytes(b)

    def test_apply_changes_only_window(self):
        d = self.blob()
        o = p.apply(d, base_sha=None, off=16)
        self.assertEqual(o[16:20], p.AFTER)
        self.assertEqual(o[:16], d[:16]); self.assertEqual(o[20:], d[20:])

    def test_refuses_divergent(self):
        with self.assertRaises(ValueError):
            p.apply(b"\x01" * 64, base_sha=None, off=16)
        with self.assertRaises(ValueError):
            p.apply(self.blob())  # sha base nao confere

    def test_manifest(self):
        d = self.blob(); o = p.apply(d, base_sha=None, off=16)
        m = p.manifest(d, o, off=16)
        self.assertFalse(m["hardware_field_proven"])
        self.assertEqual(m["evidence_class"], "experimental")
        self.assertEqual(m["windows"][0]["before_hex"], p.BEFORE.hex())
        json.dumps(m)

    def test_encoding(self):
        self.assertEqual(p.AFTER.hex(), p.encode_bw(p.WINDOW_OFF, p.TARGET_VA).hex())
        self.assertEqual(len(p.AFTER), 4)


@unittest.skipUnless(os.path.exists(REAL), "binario proprietario ausente")
class Real(unittest.TestCase):
    def test_real(self):
        d = open(REAL, "rb").read()
        if p.sha256(d) != p.BASE_DUALPASS_SHA:
            self.skipTest("binario local nao e o dual-pass")
        o = p.apply(d)
        diff = [i for i in range(len(d)) if d[i] != o[i]]
        self.assertTrue(all(p.WINDOW_OFF <= i < p.WINDOW_OFF + 4 for i in diff))
        try:
            import capstone
        except ImportError:
            return
        ins = list(capstone.Cs(capstone.CS_ARCH_ARM, capstone.CS_MODE_THUMB).disasm(o[p.WINDOW_OFF:p.WINDOW_OFF + 4], p.WINDOW_OFF))
        self.assertEqual(len(ins), 1)
        self.assertEqual(ins[0].mnemonic, "b.w")
        self.assertEqual(ins[0].op_str, "#0x%x" % p.TARGET_VA)


if __name__ == "__main__":
    unittest.main()
