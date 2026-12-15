"""Emulacao (Unicorn, ARM Thumb) do CODIGO REAL de sub_104f0 do gocsdk_xr829, original x patch de passe duplo.

SIMULADO: funcao isolada emulada; nao e o daemon, nem a central, nem campo. Ver docs/rom09/BT_ROOT_CAUSE.md secao 10.
Pula (skipTest) se o firmware ou o `unicorn`/`pyelftools` nao estiverem disponiveis (CI nao tem firmware).
"""
import importlib.util
import os
import unittest

ROOT = os.path.join(os.path.dirname(__file__), '..')
BIN = os.path.join(ROOT, 'firmware', 'extracted', 'S212101', 'system', 'bin', 'gocsdk_xr829')
TOOL = os.path.join(ROOT, 'tools', 're', 'gocsdk', 'emulate_104f0.py')


def _load():
    if not os.path.isfile(BIN):
        raise unittest.SkipTest('gocsdk_xr829 ausente (firmware fora do Git)')
    try:
        import unicorn  # noqa: F401
        import elftools  # noqa: F401
    except ImportError as e:
        raise unittest.SkipTest('dependencia ausente: %s' % e)
    spec = importlib.util.spec_from_file_location('emulate_104f0', TOOL)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    with open(BIN, 'rb') as f:
        data = f.read()
    mod.check_original(data)
    pat, off = mod.patched(data)
    return mod, data, pat, off


class Emulate104f0Tests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.mod, cls.orig, cls.pat, cls.off = _load()

    def both(self, slots, spp):
        return self.mod.run(self.orig, slots, spp), self.mod.run(self.pat, slots, spp)

    def s(self, *a):
        return self.mod.s(*a)

    def test_patch_window_is_30_bytes_at_va_104f6(self):
        self.assertEqual(self.off, 0x104F6)
        diff = [i for i, (a, b) in enumerate(zip(self.orig, self.pat)) if a != b]
        self.assertEqual(len(self.orig), len(self.pat))
        self.assertGreaterEqual(diff[0], 0x104F6)
        self.assertLess(diff[-1], 0x104F6 + 30)

    def test_c1_incident_original_closes_obd_patch_does_not(self):
        o, p = self.both([self.s(1, 10, 0)], 1)
        self.assertEqual(o.closes, [10])
        self.assertEqual(p.closes, [])
        self.assertEqual(p.slots[0][:3], (1, 10, 0))  # slot do OBD intacto
        self.assertIn('uninited', p.logs[0][0])

    def test_c2_legit_obd_drop_closes_and_clears_in_both(self):
        for r in self.both([self.s(1, 10, 0)], 0):
            self.assertEqual(r.closes, [10])
            self.assertEqual(r.slots[0][:3], (0, -1, 0xFF))

    def test_c3_two_sockets(self):
        o, p = self.both([self.s(1, 10, 0), self.s(1, 11, 1)], 1)
        self.assertEqual(o.closes, [10])
        self.assertEqual(p.closes, [11])
        self.assertEqual(p.slots[0][:3], (1, 10, 0))
        self.assertEqual(p.slots[1][:3], (0, -1, 0xFF))

    def test_c4_exact_beats_pending(self):
        o, p = self.both([self.s(1, 10, 0xFF), self.s(1, 11, 1)], 1)
        self.assertEqual(o.closes, [10])
        self.assertEqual(p.closes, [11])
        self.assertEqual(p.slots[0][:3], (1, 10, 0xFF))

    def test_c5_only_pending_known_limitation(self):
        o, p = self.both([self.s(1, 10, 0xFF)], 1)
        self.assertEqual((o.closes, p.closes), ([10], [10]))
        # spp_num=0xff: o passe 1 ja casa o pendente (spp==0xff) e o fecha em ambos.
        o, p = self.both([self.s(1, 10, 0xFF)], 0xFF)
        self.assertEqual((o.closes, p.closes), ([10], [10]))

    def test_c6_empty_table_no_close(self):
        o, p = self.both([], 1)
        self.assertEqual((o.closes, p.closes), ([], []))
        self.assertIn('uninited', o.logs[0][0])
        self.assertIn('uninited', p.logs[0][0])

    def test_c7_failed_connect_and_bound_slot_with_ff(self):
        o, p = self.both([self.s(1, 10, 0xFF)], 2)       # falha de conexao: pendente fecha (passe 2)
        self.assertEqual((o.closes, p.closes), ([10], [10]))
        o, p = self.both([self.s(1, 10, 0)], 0xFF)       # N3: vinculado nao fecha com 0xff
        self.assertEqual((o.closes, p.closes), ([10], []))
        o, p = self.both([None, None, self.s(1, 12, 2)], 2)
        self.assertEqual((o.closes, p.closes), ([12], [12]))

    def test_all_cases_callee_saved_sp_and_no_stray_writes(self):
        rows, ok = self.mod.run_all(self.orig, self.pat)
        self.assertTrue(ok, [r[0] for r in rows if not r[7]])
        for cid, _d, _s, ro, rp, _eo, _ep, _g in rows:
            for r in (ro, rp):
                self.assertEqual(r.reg_diff, [], cid)
                self.assertTrue(r.ret_ok, cid)
                self.assertEqual(r.bad_writes, [], cid)

    def test_no_relocations_in_function_window(self):
        self.assertEqual(self.mod.relocs_in_window(self.orig, 0x104F0, 0x10598), [])


if __name__ == '__main__':
    unittest.main()
