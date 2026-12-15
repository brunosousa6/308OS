"""Verifica EM MEMORIA (nao grava binario) o candidato de patch para sub_104f0 (socket_on_spp_disconnected).
Monta bytes Thumb-2 a mao, desmonta de volta com capstone e checa relocs. Saida so texto. Uso: python -I patch_candidate_check.py"""
import sys, struct
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
from common import Img
im = Img()
START, END = 0x104f6, 0x10514           # trecho original substituido (30 bytes)
orig = im.read(START, END - START)
def h(x): return struct.pack('<H', x)
ERR, DONE = 0x10558, 0x10514
code = []
def b_cond(cc, at, tgt):
    off = (tgt - (at + 4)) // 2
    assert -128 <= off <= 127
    return 0xd000 | (cc << 8) | (off & 0xff)
def b_unc(at, tgt):
    off = (tgt - (at + 4)) // 2
    assert -1024 <= off <= 1023
    return 0xe000 | (off & 0x7ff)
a = START
seq = []
def emit(op): 
    global a
    seq.append((a, op)); a += 2
LOOP = START + 2 + 2 + 2 + 2  # nao usado; calculado abaixo
# layout (cada instrucao 16-bit):
# 104f6 movs r4,#0
# 104f8 L: ldrb r1,[r3]        ; flag
# 104fa cmp r1,#1
# 104fc bne NEXT
# 104fe ldrb r2,[r3,#8]        ; spp_num
# 10500 cmp r2,r0
# 10502 beq DONE
# 10504 cmp r2,#0xff
# 10506 beq DONE
# 10508 NEXT: adds r3,#0x24
# 1050a adds r4,#1
# 1050c cmp r4,#3
# 1050e bne L
# 10510 b ERR
# 10512 nop
L = START + 2; NEXT = START + 0x12
emit(0x2400)                                   # movs r4,#0
emit(0x7819)                                   # ldrb r1,[r3]
emit(0x2901)                                   # cmp r1,#1
emit(b_cond(1, a, NEXT))                       # bne NEXT
emit(0x7a1a)                                   # ldrb r2,[r3,#8]
emit(0x4282)                                   # cmp r2,r0
emit(b_cond(0, a, DONE))                       # beq DONE
emit(0x2aff)                                   # cmp r2,#0xff
emit(b_cond(0, a, DONE))                       # beq DONE
assert a == NEXT, hex(a)
emit(0x3324)                                   # adds r3,#0x24
emit(0x3401)                                   # adds r4,#1
emit(0x2c03)                                   # cmp r4,#3
emit(b_cond(1, a, L))                          # bne L
emit(b_unc(a, ERR))                            # b ERR
emit(0xbf00)                                   # nop
assert a == END, hex(a)
new = b''.join(h(op) for _, op in seq)
assert len(new) == len(orig) == 30
print('orig  ', orig.hex(' '))
print('novo  ', new.hex(' '))
print('--- original (capstone)')
for i in im.dis(START, 30, True): print('  %05x %-8s %s' % (i.address, i.mnemonic, i.op_str))
print('--- proposto (capstone, round-trip)')
for i in im.thumb.disasm(new, START): print('  %05x %-8s %s' % (i.address, i.mnemonic, i.op_str))
# relocs na faixa
rd = im.elf.get_section_by_name('.rel.dyn')
hits = [hex(r['r_offset']) for r in rd.iter_relocations() if 0x104f0 <= r['r_offset'] < 0x10598 or 0xf6efc <= r['r_offset'] < 0xf6f10]
print('relocs em [104f0,10598) ou [f6efc,f6f10):', hits)
txt = im.elf.get_section_by_name('.rel.plt')
print('textrel(DT_TEXTREL)?', any(t.entry.d_tag == 'DT_TEXTREL' for t in im.elf.get_section_by_name('.dynamic').iter_tags()))
# bytes .data (ATST19)
print('file off 0xf5f00:', im.data[0xf5f00:0xf5f0c].hex(' '))
