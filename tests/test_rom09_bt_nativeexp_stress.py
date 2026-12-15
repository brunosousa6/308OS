"""BT03 (ROM09 nativeexp): casos de stress (a)-(h) do 02_PATCH_BLUETOOTH.md sobre o CODIGO REAL de sub_104f0 (Unicorn, ARM Thumb),
original x candidato (passe duplo, 30 bytes em 0x104f6).

SIMULADO / ARM_EMULATED: funcao isolada; sequencias de eventos sao CHAMADAS SEQUENCIAIS encadeadas (o estado final da tabela vira a
entrada da proxima). Nao ha corrida real entre threads (sub_fb48 / sub_69efc nao sao emulados): (e) e so intercalacao ordenada.
Pula (skipTest) sem firmware/unicorn/pyelftools; localmente rodar com o venv de RE (sem skip).
"""
import importlib.util
import itertools
import os
import unittest

ROOT = os.path.join(os.path.dirname(__file__), '..')
BIN = os.path.join(ROOT, 'firmware', 'extracted', 'S212101', 'system', 'bin', 'gocsdk_xr829')
TOOL = os.path.join(ROOT, 'tools', 're', 'gocsdk', 'emulate_104f0.py')
FREE = (0, -1, 0xFF)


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
    pat, _off = mod.patched(data)
    return mod, data, pat


def ref_two_pass(slots, key):
    """Modelo de referencia do passe duplo: indice do slot a fechar, ou None."""
    for i, (fl, _fd, spp) in enumerate(slots):
        if fl and spp == key:
            return i
    if key != 0xFF:
        for i, (fl, _fd, spp) in enumerate(slots):
            if fl and spp == 0xFF:
                return i
    return None


class Stress(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.m, cls.orig, cls.pat = _load()

    # --- utilidades -------------------------------------------------------------------------------------------------
    def S(self, *t):
        return [self.m.s(*x) if x is not None else None for x in t]

    def seq(self, data, slots, events):
        """Encadeia chamadas: devolve (lista de closes por evento, tabela final). Confere ABI/escritas a cada passo."""
        cur = list(slots)
        per_event = []
        for spp in events:
            r = self.m.run(data, cur, spp)
            self.assertTrue(r.regs_ok, ('regs', spp, r.reg_diff))
            self.assertEqual(r.bad_writes, [], ('writes', spp))
            per_event.append(r.closes)
            cur = [self.m.s(f, fd, sp) for (f, fd, sp, _b) in r.slots]
        return per_event, [(x['flag'], x['fd'], x['spp']) for x in cur]

    # --- (a) OBD primeiro, celular depois ----------------------------------------------------------------------------
    def test_a_obd_first_phone_second(self):
        tab = self.S((1, 10, 0), (1, 11, 1))
        ev_o, _ = self.seq(self.orig, tab, [1, 0])
        ev_p, fin = self.seq(self.pat, tab, [1, 0])
        self.assertEqual(ev_o, [[10], [11]], 'original reproduz o bug: celular cai e fecha o fd do OBD')
        self.assertEqual(ev_p, [[11], [10]], 'candidato: celular fecha so o proprio fd; OBD fecha depois')
        self.assertEqual(fin, [FREE, FREE, FREE])
        # NO CLOSE do OBD enquanto so o celular cai
        self.assertNotIn(10, self.seq(self.pat, tab, [1])[0][0])

    # --- (b) celular primeiro, OBD depois ----------------------------------------------------------------------------
    def test_b_phone_first_obd_second(self):
        tab = self.S((1, 10, 1), (1, 11, 0))
        ev_p, fin = self.seq(self.pat, tab, [1, 0])
        self.assertEqual(ev_p, [[10], [11]])
        self.assertEqual(fin, [FREE, FREE, FREE])
        ev_p, _ = self.seq(self.pat, tab, [0, 1])
        self.assertEqual(ev_p, [[11], [10]])

    # --- (c) SPP 0xff -------------------------------------------------------------------------------------------------
    def test_c_spp_ff(self):
        # pendente na posicao 1 e vinculado (OBD) na 0: 0xff fecha so o pendente
        tab = self.S((1, 10, 0), (1, 11, 0xFF))
        ev_p, fin = self.seq(self.pat, tab, [0xFF])
        self.assertEqual(ev_p, [[11]])
        self.assertEqual(fin[0], (1, 10, 0))
        # so vinculados: 0xff nao fecha nada (N3)
        ev_p, fin = self.seq(self.pat, self.S((1, 10, 0), (1, 11, 1)), [0xFF])
        self.assertEqual(ev_p, [[]])
        self.assertEqual(fin[:2], [(1, 10, 0), (1, 11, 1)])
        # original fecha o primeiro ativo (vinculado) -> motivo do patch
        self.assertEqual(self.seq(self.orig, self.S((1, 10, 0), (1, 11, 1)), [0xFF])[0], [[10]])

    # --- (d) 3 slots ocupados -----------------------------------------------------------------------------------------
    def test_d_three_slots_full(self):
        tab = self.S((1, 10, 0), (1, 11, 1), (1, 12, 2))
        ev_p, fin = self.seq(self.pat, tab, [2, 1, 0])
        self.assertEqual(ev_p, [[12], [11], [10]])
        self.assertEqual(fin, [FREE, FREE, FREE])
        ev_p, fin = self.seq(self.pat, tab, [3])           # indice sem slot e sem pendente: nada fecha
        self.assertEqual(ev_p, [[]])
        self.assertEqual(fin, [(1, 10, 0), (1, 11, 1), (1, 12, 2)])
        ev_p, _ = self.seq(self.pat, self.S((1, 10, 0), (1, 11, 1), (1, 12, 0xFF)), [2])   # sem exato: pendente cai (limite conhecido)
        self.assertEqual(ev_p, [[12]])

    # --- (e) queda simultanea / conexoes paralelas: TODAS as intercalacoes ordenadas -----------------------------------
    def test_e_all_interleavings_close_each_fd_once(self):
        tab = self.S((1, 10, 0), (1, 11, 1), (1, 12, 2))
        for order in itertools.permutations([0, 1, 2]):
            ev, fin = self.seq(self.pat, tab, list(order))
            self.assertEqual(sorted(sum(ev, [])), [10, 11, 12], order)
            self.assertEqual([c[0] for c in ev], [10 + k for k in order], order)      # cada evento fecha o PROPRIO fd
            self.assertEqual(fin, [FREE, FREE, FREE])
        # evento duplicado (segunda queda do mesmo SPP depois de limpo): sem close duplo
        ev, _ = self.seq(self.pat, tab, [1, 1, 1])
        self.assertEqual(ev, [[11], [], []])
        # original: o mesmo roteiro fecha fd errado
        self.assertNotEqual([c[0] for c in self.seq(self.orig, tab, [2, 1, 0])[0]], [12, 11, 10])

    # --- (f) EOF do socket -----------------------------------------------------------------------------------------------
    def test_f_eof_does_not_reach_sub_104f0(self):
        """BT_ROOT_CAUSE 9.x: EOF no read (0xfe0a..0xfe1a) segue para o proximo slot SEM close/limpeza; sub_104f0 nem e chamada.
        Modelo: slot 0 fica 'preso' (fd ja fechado pelo app, flag=1). Uma queda de SPP sem slot proprio NAO pode fechar esse fd obsoleto."""
        stale = self.S((1, 10, 0))
        self.assertEqual(self.seq(self.orig, stale, [1])[0], [[10]], 'original fecharia o fd obsoleto/reutilizavel')
        ev, fin = self.seq(self.pat, stale, [1])
        self.assertEqual(ev, [[]])
        self.assertEqual(fin[0], (1, 10, 0))
        # queda legitima do SPP do slot preso o limpa
        ev, fin = self.seq(self.pat, stale, [0])
        self.assertEqual((ev, fin[0]), ([[10]], FREE))

    # --- (g) reconexao apos erro -----------------------------------------------------------------------------------------
    def test_g_reconnect_after_error(self):
        # falha de conexao deixa slot pendente; queda com indice 2 libera o pendente (passe 2) e limpa
        ev, fin = self.seq(self.pat, self.S((1, 10, 0xFF)), [2])
        self.assertEqual((ev, fin[0]), ([[10]], FREE))
        # reconexao: novo slot pendente vinculado ao SPP 2; sua queda fecha so o fd novo; o OBD (slot 0) segue vivo
        tab = self.S((1, 10, 0), (1, 13, 2))
        ev, fin = self.seq(self.pat, tab, [2])
        self.assertEqual(ev, [[13]])
        self.assertEqual(fin[0], (1, 10, 0))
        # erro, reconexao e nova queda: sequencia completa encadeada
        ev, fin = self.seq(self.pat, self.S((1, 10, 0), (1, 11, 0xFF)), [2, 0])
        self.assertEqual(ev, [[11], [10]])
        self.assertEqual(fin, [FREE, FREE, FREE])

    # --- (h) indices fora da faixa ----------------------------------------------------------------------------------------
    def test_h_out_of_range_indices(self):
        full = self.S((1, 10, 0), (1, 11, 1), (1, 12, 2))
        for key in (3, 0x7F, 0x80, 0xFE, 0x100, 0x1FF, 0xFFFF, 0x80000000, 0xFFFFFFFF):
            ev, fin = self.seq(self.pat, full, [key])
            self.assertEqual(ev, [[]], hex(key))                       # nenhum vinculado e fechado
            self.assertEqual(fin, [(1, 10, 0), (1, 11, 1), (1, 12, 2)], hex(key))
        # com um pendente: indice fora da faixa cai no passe 2 e fecha SO o pendente (nunca um vinculado)
        mix = self.S((1, 10, 0), (1, 11, 0xFF), (1, 12, 2))
        for key in (3, 0xFE, 0x100, 0xFFFFFFFF):
            ev, fin = self.seq(self.pat, mix, [key])
            self.assertEqual(ev, [[11]], hex(key))
            self.assertEqual((fin[0], fin[2]), ((1, 10, 0), (1, 12, 2)), hex(key))

    # --- propriedade: candidato == modelo de referencia em TODAS as tabelas de 3 slots --------------------------------------
    def test_exhaustive_tables_match_reference_model(self):
        states = [FREE, (0, -1, 1), (1, None, 0), (1, None, 1), (1, None, 2), (1, None, 0xFF)]
        keys = (0, 1, 2, 3, 0x7F, 0xFE, 0xFF, 0x100, 0x1FF, 0xFFFFFFFF)
        n = 0
        for combo in itertools.product(states, repeat=3):
            slots = [(f, (10 + i) if fd is None else fd, sp) for i, (f, fd, sp) in enumerate(combo)]
            tab = [self.m.s(*x) for x in slots]
            for key in keys:
                idx = ref_two_pass(slots, key)
                r = self.m.run(self.pat, tab, key)
                self.assertTrue(r.regs_ok and r.ret_ok and not r.bad_writes, (combo, hex(key)))
                self.assertEqual(r.closes, [] if idx is None else [slots[idx][1]], (combo, hex(key)))
                for i in range(3):
                    want = FREE if i == idx else slots[i]
                    self.assertEqual(r.slots[i][:3], want, (combo, hex(key), i))
                n += 1
        self.assertEqual(n, 6 ** 3 * len(keys))

    def test_invariant_obd_never_closed_by_unrelated_phone_drop(self):
        """Se existe slot exato para o SPP que caiu, o fd de QUALQUER outro slot (inclusive OBD vinculado) nunca fecha."""
        for combo in itertools.product([FREE, (1, None, 0), (1, None, 1), (1, None, 2), (1, None, 0xFF)], repeat=3):
            slots = [(f, (10 + i) if fd is None else fd, sp) for i, (f, fd, sp) in enumerate(combo)]
            tab = [self.m.s(*x) for x in slots]
            for key in (0, 1, 2):
                exact = [i for i, (f, _fd, sp) in enumerate(slots) if f and sp == key]
                if not exact:
                    continue
                r = self.m.run(self.pat, tab, key)
                self.assertEqual(r.closes, [slots[exact[0]][1]], (combo, key))


if __name__ == '__main__':
    unittest.main()
