"""Desmontador anotado (Thumb-2) do gocsdk_xr829. Analise estatica; nao altera o binario.
Uso:
  disasm.py func ADDR [FIM]      lista funcao anotada (strings, PLT, subs)
  disasm.py xref ADDR            quem referencia o endereco (string/dado) por literal PC-relativo/MOVW+MOVT
  disasm.py callers ADDR         quem faz bl/blx/b para a funcao
  disasm.py funcs                lista funcoes (.ARM.exidx)
  disasm.py grepstr REGEX        strings rodata + xrefs (funcao que usa)
"""
import sys, re, struct, bisect
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
from common import Img
from capstone.arm import *

im = Img()
# funcoes via .ARM.exidx (prel31)
def funcs_from_exidx():
    ex = im.elf.get_section_by_name('.ARM.exidx')
    base = ex['sh_addr']; n = ex['sh_size'] // 8
    out = []
    for i in range(n):
        a = base + 8 * i
        v = im.u32(a)
        if v & 0x80000000: continue
        v31 = v & 0x7fffffff
        if v31 & 0x40000000: v31 -= 0x80000000
        out.append((a + v31) & 0xffffffff)
    return sorted(set(out))
FUNCS = funcs_from_exidx()
TEXT_LO, TEXT_HI = im.text

def func_of(va):
    i = bisect.bisect_right(FUNCS, va) - 1
    return FUNCS[i] if i >= 0 else None
def func_end(f):
    i = bisect.bisect_right(FUNCS, f)
    return FUNCS[i] if i < len(FUNCS) else TEXT_HI

_cache = {}
def listing(f, end=None):
    """Desmonta [f,end) em Thumb pulando literal pools (palavras alvo de ldr pc-rel)."""
    end = end or func_end(f)
    key = (f, end)
    if key in _cache: return _cache[key]
    # passe 1: achar pools
    pools = set()
    def sweep(skip):
        out = []; va = f
        while va < end:
            if va in skip or (va & ~3) in skip and False:
                va += 4 if va % 4 == 0 else 2; continue
            if any((va & ~3) == p for p in skip) and (va & 2) == 0 and va in skip:
                va += 4; continue
            ins = list(im.thumb.disasm(im.read(va, 4), va, 1))
            if not ins:
                va += 2; continue
            out.append(ins[0]); va += ins[0].size
        return out
    first = sweep(set())
    for i in first:
        if i.mnemonic.startswith('ldr') and 'pc' in i.op_str and '[' in i.op_str:
            try:
                m = i.operands[1].mem
                if m.base == ARM_REG_PC:
                    pools.add(((i.address + 4) & ~3) + m.disp)
                    if i.mnemonic in ('ldrd',) : pools.add(((i.address + 4) & ~3) + m.disp + 4)
            except Exception: pass
    # remove pool words (4B-aligned) from sweep
    out = []; va = f
    while va < end:
        if va in pools:
            va += 4; continue
        ins = list(im.thumb.disasm(im.read(va, 4), va, 1))
        if not ins:
            va += 2; continue
        # if instruction overlaps a pool, skip
        if any(p < va + ins[0].size and p + 4 > va for p in pools if va - 4 < p < va + 4):
            va += 2; continue
        out.append(ins[0]); va += ins[0].size
    _cache[key] = out
    return out

def annotate_value(t):
    if not any(v <= t < v + ms for v, o, fs, ms in im.segs): return None
    s = None
    if 0xd5980 <= t < 0xd5980 + 0x19830:
        s = im.cstr(t, 120)
        if len(s) >= 3 and all(32 <= ord(c) < 127 or c in '\r\n\t' for c in s):
            return 'str %r' % s
    if t >= 0xf0920: return 'data@%x' % t
    if TEXT_LO <= t < TEXT_HI: return 'code@%x' % t
    return 'addr@%x' % t

def reftargets(f, end=None):
    """gera (ins, alvo) para refs PC-relativas resolvidas."""
    lst = listing(f, end)
    regs = {}   # reg -> (valor, origem)
    res = []
    for i in lst:
        mn = i.mnemonic
        ops = i.operands
        try:
            if mn.startswith('ldr') and mn in ('ldr', 'ldr.w') and len(ops) == 2 and ops[1].type == ARM_OP_MEM and ops[1].mem.base == ARM_REG_PC:
                a = ((i.address + 4) & ~3) + ops[1].mem.disp
                regs[ops[0].reg] = (im.u32(a), i.address, 'lit'); continue
            if mn in ('movw', 'mov.w') and ops[1].type == ARM_OP_IMM:
                regs[ops[0].reg] = (ops[1].imm & 0xffff, i.address, 'movw'); continue
            if mn == 'movt':
                v = regs.get(ops[0].reg)
                if v and v[2] == 'movw':
                    regs[ops[0].reg] = (v[0] | (ops[1].imm << 16), i.address, 'movwt')
                continue
            if mn in ('add', 'add.w') and ops[-1].type == ARM_OP_REG and ops[-1].reg == ARM_REG_PC and len(ops) in (2, 3):
                rd = ops[0].reg
                if len(ops) == 2 or ops[1].reg == rd:
                    v = regs.get(rd)
                    if v and v[2] in ('lit', 'movwt'):
                        t = (v[0] + i.address + 4) & 0xffffffff
                        res.append((i, t, 'pcrel')); regs[rd] = (t, i.address, 'addr'); continue
            if mn in ('add', 'add.w') and len(ops) == 3 and ops[1].type == ARM_OP_REG and ops[1].reg == ARM_REG_PC and ops[2].type == ARM_OP_REG:
                v = regs.get(ops[2].reg)
                if v and v[2] in ('lit', 'movwt'):
                    t = (v[0] + i.address + 4) & 0xffffffff
                    res.append((i, t, 'pcrel')); regs[ops[0].reg] = (t, i.address, 'addr'); continue
            # adr
            if mn in ('adr', 'adr.w'):
                t = ((i.address + 4) & ~3) + ops[1].imm if ops[1].type == ARM_OP_IMM else None
        except Exception:
            pass
        # invalidar regs escritos
        try:
            _, w = i.regs_access()
            for r in w:
                if r in regs and not (mn.startswith('ldr') and False): 
                    if (i.address != regs[r][1]): regs.pop(r, None)
        except Exception: pass
        if mn.startswith(('bl', 'b')) and mn in ('bl', 'blx'): regs.clear()
    return res

def call_name(t):
    t &= ~1
    if t in im.plt: return 'PLT:' + im.plt[t]
    if t in FUNCS: return 'sub_%x' % t
    f = func_of(t)
    return 'sub_%x+%x' % (f, t - f) if f else hex(t)

def show(f, end=None):
    lst = listing(f, end)
    ann = {}
    for ins, t, k in reftargets(f, end):
        a = annotate_value(t)
        if a: ann[ins.address] = '; ' + a
    print('; sub_%x [%x..%x)' % (f, f, end or func_end(f)))
    for i in lst:
        extra = ann.get(i.address, '')
        try:
            if i.mnemonic in ('ldr', 'ldr.w') and i.operands[1].type == ARM_OP_MEM and i.operands[1].mem.base == ARM_REG_PC:
                a = ((i.address + 4) & ~3) + i.operands[1].mem.disp
                lv = im.u32(a)
                extra = (extra + ' ' if extra else '') + '; lit=%08x' % lv
                slot = (0xf5d3c + lv) & 0xffffffff
                if 0xf5478 <= slot < 0xf5478 + 0xb88:
                    extra += ' GOT[%x]->%x' % (slot, im.u32(slot))
        except Exception: pass
        if i.mnemonic in ('bl', 'blx', 'b', 'b.w') or i.mnemonic.startswith('b') and i.op_str.startswith('#0x'):
            try:
                if i.operands[0].type == ARM_OP_IMM:
                    extra = '; ' + call_name(i.operands[0].imm)
            except Exception: pass
        print('%06x  %-8s %-28s %s' % (i.address, i.mnemonic, i.op_str, extra))

def xref(t):
    hits = []
    for f in FUNCS:
        for ins, tt, k in reftargets(f):
            if tt == t: hits.append((ins.address, f))
    return hits

def callers(t):
    hits = []
    for f in FUNCS:
        for i in listing(f):
            if i.mnemonic in ('bl', 'blx', 'b', 'b.w') or (i.mnemonic.startswith('b') and i.op_str.startswith('#0x')):
                try:
                    if i.operands[0].type == ARM_OP_IMM and (i.operands[0].imm & ~1) == t:
                        hits.append((i.address, f, i.mnemonic))
                except Exception: pass
    return hits

if __name__ == '__main__':
    c = sys.argv[1]
    if c == 'func':
        f = int(sys.argv[2], 16)
        show(f, int(sys.argv[3], 16) if len(sys.argv) > 3 else None)
    elif c == 'xref':
        for a, f in xref(int(sys.argv[2], 16)): print('%06x in sub_%x' % (a, f))
    elif c == 'callers':
        for a, f, m in callers(int(sys.argv[2], 16)): print('%06x in sub_%x (%s)' % (a, f, m))
    elif c == 'funcs':
        for f in FUNCS: print('%06x %x' % (f, func_end(f) - f))
    elif c == 'grepstr':
        pat = sys.argv[2]
        # indexa todos os xrefs uma vez
        idx = {}
        for f in FUNCS:
            for ins, tt, k in reftargets(f):
                idx.setdefault(tt, []).append((ins.address, f))
        for a, s in im.strings():
            if re.search(pat, s):
                print('%06x %r' % (a, s[:100]))
                for h in idx.get(a, []): print('      xref %06x in sub_%x' % h)
