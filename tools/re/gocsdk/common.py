"""Utilitarios comuns: carrega o ELF, strings, PLT, disassembly ARM/Thumb (capstone). Analise estatica."""
import re, struct, sys
from elftools.elf.elffile import ELFFile
from capstone import Cs, CS_ARCH_ARM, CS_MODE_ARM, CS_MODE_THUMB, CS_MODE_LITTLE_ENDIAN
from capstone.arm import *

BIN = r'C:\308OS\firmware\extracted\S212101\system\bin\gocsdk_xr829'

class Img:
    def __init__(self, path=BIN):
        self.data = open(path, 'rb').read()
        self.elf = ELFFile(open(path, 'rb'))
        self.segs = [(s['p_vaddr'], s['p_offset'], s['p_filesz'], s['p_memsz']) for s in self.elf.iter_segments() if s['p_type'] == 'PT_LOAD']
        t = self.elf.get_section_by_name('.text')
        self.text = (t['sh_addr'], t['sh_addr'] + t['sh_size'])
        self.arm = Cs(CS_ARCH_ARM, CS_MODE_ARM); self.arm.detail = True
        self.thumb = Cs(CS_ARCH_ARM, CS_MODE_THUMB); self.thumb.detail = True
        self._plt()
    def off(self, va):
        for v, o, fs, ms in self.segs:
            if v <= va < v + fs:
                return o + va - v
        return None
    def read(self, va, n):
        o = self.off(va)
        return self.data[o:o + n]
    def u32(self, va):
        return struct.unpack('<I', self.read(va, 4))[0]
    def cstr(self, va, mx=300):
        b = self.read(va, mx)
        i = b.find(b'\0')
        return b[:i if i >= 0 else mx].decode('latin1')
    def dis(self, va, n, thumb=False):
        md = self.thumb if thumb else self.arm
        return list(md.disasm(self.read(va, n), va))
    def _plt(self):
        # .rel.plt: GOT slot -> symbol ; PLT stub (ARM) 'add ip,pc,#..; add ip,ip,#..; ldr pc,[ip,#..]!'
        dynsym = self.elf.get_section_by_name('.dynsym')
        rel = self.elf.get_section_by_name('.rel.plt')
        got2sym = {}
        for r in rel.iter_relocations():
            got2sym[r['r_offset']] = dynsym.get_symbol(r['r_info_sym']).name
        self.got2sym = got2sym
        self.plt = {}
        pl = self.elf.get_section_by_name('.plt')
        a = pl['sh_addr']; end = a + pl['sh_size']
        va = a + 20  # skip PLT0
        # each entry 12 bytes: add ip,pc,#X,rot ; add ip,ip,#Y,rot ; ldr pc,[ip,#Z]!
        while va + 12 <= end:
            ins = self.dis(va, 12)
            if len(ins) == 3:
                try:
                    pc = va + 8
                    v1 = ins[0].op_str; v2 = ins[1].op_str; v3 = ins[2].op_str
                    i0 = ins[0]; i1 = ins[1]; i2 = ins[2]
                    imm0 = i0.operands[2].imm; imm1 = i1.operands[2].imm
                    z = i2.operands[1].mem.disp
                    got = (pc + imm0 + imm1 + z) & 0xffffffff
                    # ldr pc,[ip,#z]! : address = ip+z
                    got = ((va + 8) + imm0 + imm1 + z) & 0xffffffff
                    self.plt[va] = got2sym.get(got, 'got_%x' % got)
                except Exception as e:
                    pass
            va += 12
    def strings(self, lo=0xd5980, hi=0xd5980 + 0x19830):
        d = self.read(lo, hi - lo)
        out = []
        for m in re.finditer(rb'[\x20-\x7e\t\n\r]{4,}', d):
            out.append((lo + m.start(), m.group().decode('latin1')))
        return out
