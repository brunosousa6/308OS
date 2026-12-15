"""Emula o CODIGO REAL de sub_104f0 (socket_on_spp_disconnected) do gocsdk_xr829 com Unicorn (ARM Thumb).

SIMULADO: funcao isolada emulada; nao e o daemon rodando, nem a central, nem campo.
Le o binario do caminho dado (nao grava nada, exceto com --write-lab), confere o sha256 do original e o
"antes" dos 30 bytes, aplica o patch de passe duplo (BT_ROOT_CAUSE.md 9.5) apenas em memoria e roda os casos C1..C7.
Stubs: blx 0xba00 (log) e blx 0xbbc8 (close) sao interceptados; registram args e retornam.
Uso: python -I emulate_104f0.py <gocsdk_xr829> [--write-lab SAIDA]
Requer: unicorn, pyelftools."""
import hashlib, os, struct, sys

ORIG_SHA = '3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17'
PATCH_VA = 0x104f6
ORIG30 = bytes.fromhex('1a78012a0ad093f82440012c07d093f84830012b08bf022423d100e00024')
PATCH30 = bytes.fromhex('0024' '1a78' '12b1' '1a7a' '8242' '08d0' '2433' '0134' '032c' 'f6d1' '6c3b' 'ff28' '23d0' 'ff20' 'f0e7')
FUNC = 0x104f0
TABLE = 0xFBB14
SLOT = 0x24
PLT_LOG, PLT_CLOSE = 0xBA00, 0xBBC8
SENTINEL = 0x7F000000
STACK_TOP = 0x7FF00000
STACK_SIZE = 0x10000
CANARY = {i: 0xC0DE0000 + i for i in range(4, 12)}   # r4..r11
FREE = dict(flag=0, fd=-1, spp=0xFF)
assert len(ORIG30) == len(PATCH30) == 30


def load_segments(data):
    """PT_LOAD (vaddr, offset, filesz, memsz) lidos do cabecalho ELF32 LE (sem depender de pyelftools)."""
    if data[:4] != b'\x7fELF' or data[4] != 1 or data[5] != 1:
        raise ValueError('nao e ELF32 LE')
    phoff, = struct.unpack_from('<I', data, 0x1C)
    phentsize, phnum = struct.unpack_from('<HH', data, 0x2A)
    segs = []
    for i in range(phnum):
        p_type, p_off, p_va, _pa, p_fsz, p_msz, _fl, _al = struct.unpack_from('<8I', data, phoff + i * phentsize)
        if p_type == 1:
            segs.append((p_va, p_off, p_fsz, p_msz))
    return segs


def va_to_off(segs, va):
    for v, o, fs, _ms in segs:
        if v <= va < v + fs:
            return o + va - v
    raise ValueError('VA fora dos PT_LOAD: %#x' % va)


def check_original(data):
    sha = hashlib.sha256(data).hexdigest()
    if sha != ORIG_SHA:
        raise ValueError('sha256 do original difere: %s' % sha)
    segs = load_segments(data)
    off = va_to_off(segs, PATCH_VA)
    if data[off:off + 30] != ORIG30:
        raise ValueError('bytes "antes" em %#x nao conferem' % off)
    return segs, off


def patched(data):
    """Retorna (bytes patchados, offset de arquivo). So em memoria."""
    segs, off = check_original(data)
    b = bytearray(data)
    b[off:off + 30] = PATCH30
    return bytes(b), off


def relocs_in_window(data, lo, hi):
    """R_ARM_RELATIVE/outras em .rel.dyn com r_offset em [lo,hi). Base de carga = 0 => RELATIVE e no-op."""
    from elftools.elf.elffile import ELFFile
    import io
    elf = ELFFile(io.BytesIO(data))
    n = []
    for sec in elf.iter_sections():
        if sec['sh_type'] in ('SHT_REL', 'SHT_RELA'):
            for r in sec.iter_relocations():
                if lo <= r['r_offset'] < hi:
                    n.append((sec.name, hex(r['r_offset']), r['r_info_type']))
    return n


class Result(object):
    def __init__(self):
        self.closes = []     # fds passados a close()
        self.logs = []       # (fmt, spp_arg)
        self.slots = []      # estado final (flag, fd, spp, b14)
        self.bad_writes = []
        self.regs_ok = True
        self.reg_diff = []
        self.ret_ok = True
        self.steps = 0


def _cstr(uc, addr, mx=120):
    b = bytes(uc.mem_read(addr, mx))
    return b.split(b'\0')[0].decode('latin1')


def run(data, slots, spp_num):
    """slots: lista de 3 dicts (flag, fd, spp) ou None (livre). Retorna Result."""
    from unicorn import Uc, UC_ARCH_ARM, UC_MODE_THUMB, UC_PROT_ALL, UC_HOOK_CODE, UC_HOOK_MEM_WRITE
    from unicorn.arm_const import (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3, UC_ARM_REG_SP,
                                   UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R4)
    segs = load_segments(data)
    uc = Uc(UC_ARCH_ARM, UC_MODE_THUMB)
    page = 0x1000
    mapped = []
    for v, o, fs, ms in segs:
        lo = v & ~(page - 1)
        hi = (v + ms + page - 1) & ~(page - 1)
        if mapped and lo < mapped[-1][1]:
            lo = mapped[-1][1]
        uc.mem_map(lo, hi - lo, UC_PROT_ALL)
        mapped.append((lo, hi))
        uc.mem_write(v, data[o:o + fs])
    uc.mem_map(STACK_TOP - STACK_SIZE, STACK_SIZE, UC_PROT_ALL)
    uc.mem_map(SENTINEL, page, UC_PROT_ALL)
    uc.mem_write(SENTINEL, b'\x00\xbf' * 4)

    # tabela: livre, depois slots pedidos; bytes +0xc..+0x23 com marcador para detectar escrita indevida
    for i in range(3):
        s = (slots[i] if i < len(slots) else None) or FREE
        raw = bytearray(b'\xa5' * SLOT)
        raw[0] = s['flag'] & 0xFF
        struct.pack_into('<i', raw, 4, s['fd'])
        raw[8] = s['spp'] & 0xFF
        raw[0x14] = 0x5A
        uc.mem_write(TABLE + i * SLOT, bytes(raw))
    before = bytes(uc.mem_read(TABLE, 3 * SLOT))

    res = Result()
    sp0 = STACK_TOP - 0x100
    uc.reg_write(UC_ARM_REG_SP, sp0)
    uc.reg_write(UC_ARM_REG_R0, spp_num)
    for i in range(1, 4):
        uc.reg_write(UC_ARM_REG_R1 + (i - 1), 0x11110000 + i)
    for i, v in CANARY.items():
        uc.reg_write(UC_ARM_REG_R4 + (i - 4), v)
    uc.reg_write(UC_ARM_REG_LR, SENTINEL | 1)

    def on_write(u, access, addr, size, value, ud):
        in_tab = TABLE <= addr < TABLE + 3 * SLOT
        in_stack = sp0 - 0x80 <= addr < sp0
        if not (in_tab or in_stack):
            res.bad_writes.append((hex(addr), size))
    uc.hook_add(UC_HOOK_MEM_WRITE, on_write)

    stopped = {'call': None}

    def on_code(u, addr, size, ud):
        res.steps += 1
        if addr in (PLT_LOG, PLT_CLOSE):
            lr = u.reg_read(UC_ARM_REG_LR)
            sp = u.reg_read(UC_ARM_REG_SP)
            if addr == PLT_CLOSE:
                res.closes.append(u.reg_read(UC_ARM_REG_R0) & 0xFFFFFFFF)
            else:
                spp_arg = struct.unpack('<I', bytes(u.mem_read(sp, 4)))[0]
                res.logs.append((_cstr(u, u.reg_read(UC_ARM_REG_R1 + 1)), spp_arg))
            stopped['call'] = lr
            u.emu_stop()
    uc.hook_add(UC_HOOK_CODE, on_code, begin=PLT_LOG, end=PLT_LOG)
    uc.hook_add(UC_HOOK_CODE, on_code, begin=PLT_CLOSE, end=PLT_CLOSE)

    pc = FUNC | 1
    for _ in range(16):
        uc.emu_start(pc, SENTINEL, count=2000)
        if stopped['call'] is None:
            break
        pc = stopped['call'] | 1 if stopped['call'] & 1 else stopped['call']
        stopped['call'] = None
        uc.reg_write(UC_ARM_REG_R0, 0)         # retorno do stub
    res.ret_ok = (uc.reg_read(UC_ARM_REG_PC) & ~1) == SENTINEL
    res.reg_diff = []
    for i, v in CANARY.items():
        if uc.reg_read(UC_ARM_REG_R4 + (i - 4)) != v:
            res.reg_diff.append('r%d' % i)
    if uc.reg_read(UC_ARM_REG_SP) != sp0:
        res.reg_diff.append('sp')
    res.regs_ok = not res.reg_diff and res.ret_ok
    after = bytes(uc.mem_read(TABLE, 3 * SLOT))
    for i in range(3):
        a = after[i * SLOT:(i + 1) * SLOT]
        b = before[i * SLOT:(i + 1) * SLOT]
        res.slots.append((a[0], struct.unpack_from('<i', a, 4)[0], a[8], a[0x14]))
        # so +0,+4,+8,+0x14 podem mudar
        for k in range(SLOT):
            if a[k] != b[k] and k not in (0, 4, 5, 6, 7, 8, 0x14):
                res.bad_writes.append((hex(TABLE + i * SLOT + k), 1))
    return res


def s(flag, fd, spp):
    return dict(flag=flag, fd=fd, spp=spp)


CASES = [
    # id, descricao, slots, spp_num, close_orig, close_patch
    ('C1', 'incidente: OBD slot0{1,10,0}, celular spp=1', [s(1, 10, 0)], 1, [10], []),
    ('C2', 'queda legitima do OBD: slot0{1,10,0}, spp=0', [s(1, 10, 0)], 0, [10], [10]),
    ('C3', 'dois sockets slot0{1,10,0} slot1{1,11,1}, spp=1', [s(1, 10, 0), s(1, 11, 1)], 1, [10], [11]),
    ('C4', 'pendente vs exato slot0{1,10,ff} slot1{1,11,1}, spp=1', [s(1, 10, 0xFF), s(1, 11, 1)], 1, [10], [11]),
    ('C5a', 'so pendente slot0{1,10,ff}, spp=1 (limitacao conhecida)', [s(1, 10, 0xFF)], 1, [10], [10]),
    ('C5b', 'so pendente slot0{1,10,ff}, spp=ff', [s(1, 10, 0xFF)], 0xFF, [10], [10]),
    ('C6', 'tabela vazia, spp=1', [], 1, [], []),
    ('C7a', 'falha de conexao: slot0{1,10,ff}, spp=2 (pendente cai no passe 2)', [s(1, 10, 0xFF)], 2, [10], [10]),
    ('C7b', 'spp_num=ff com slot vinculado slot0{1,10,0}: nao fechar vinculado (N3)', [s(1, 10, 0)], 0xFF, [10], []),
    ('C7c', 'slot2 vinculado {1,12,2}, spp=2', [None, None, s(1, 12, 2)], 2, [12], [12]),
]


def run_all(orig, pat, out=None):
    """Roda CASES nos dois binarios. Retorna (linhas, ok)."""
    rows, ok = [], True
    for cid, desc, slots, spp, exp_o, exp_p in CASES:
        ro, rp = run(orig, slots, spp), run(pat, slots, spp)
        good = (ro.closes == exp_o and rp.closes == exp_p and ro.regs_ok and rp.regs_ok
                and not ro.bad_writes and not rp.bad_writes)
        ok = ok and good
        rows.append((cid, desc, spp, ro, rp, exp_o, exp_p, good))
    return rows, ok


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    path = argv[1]
    with open(path, 'rb') as f:
        data = f.read()
    segs, off = check_original(data)
    pat, off2 = patched(data)
    diff = [i for i in range(len(data)) if data[i] != pat[i]]
    print('sha256 original : %s (ok)' % ORIG_SHA)
    print('sha256 patchado : %s (memoria)' % hashlib.sha256(pat).hexdigest())
    print('offset arquivo  : %#x (VA %#x), bytes que diferem: %d de 30 na janela (%#x..%#x; um byte coincide)' % (off, PATCH_VA, len(diff), diff[0], diff[-1]))
    print('relocs em 0x104f0..0x10598: %s' % (relocs_in_window(data, 0x104f0, 0x10598) or 'nenhum'))
    rows, ok = run_all(data, pat)
    for cid, desc, spp, ro, rp, eo, ep, good in rows:
        print('%-4s spp=%#x orig close=%s patch close=%s %s | %s' % (cid, spp, ro.closes, rp.closes, 'OK' if good else 'FALHOU', desc))
        print('       orig slots=%s regs=%s writes_fora=%s | patch slots=%s regs=%s writes_fora=%s | logs patch=%s' % (
            ro.slots, 'ok' if ro.regs_ok else ro.reg_diff, ro.bad_writes, rp.slots, 'ok' if rp.regs_ok else rp.reg_diff, rp.bad_writes, rp.logs))
    if '--write-lab' in argv:
        outp = argv[argv.index('--write-lab') + 1]
        os.makedirs(os.path.dirname(os.path.abspath(outp)), exist_ok=True)
        with open(outp, 'wb') as f:
            f.write(pat)
        h = hashlib.sha256(pat).hexdigest()
        with open(outp + '.sha256', 'w') as f:
            f.write('%s *%s\n' % (h, os.path.basename(outp)))
        print('lab escrito: %s sha256=%s' % (outp, h))
    print('RESULTADO: %s (SIMULADO: funcao isolada emulada)' % ('TODOS OK' if ok else 'FALHAS'))
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main(sys.argv))
