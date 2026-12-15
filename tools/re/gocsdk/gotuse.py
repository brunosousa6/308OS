"""Usos de uma variavel via GOT: acha ldr pc-rel cuja literal == valor e imprime as instrucoes seguintes e
anteriores (contexto). Uso: gotuse.py literal_hex [nseg=8]"""
import sys
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
import disasm as d
v = int(sys.argv[1], 16) & 0xffffffff
n = int(sys.argv[2]) if len(sys.argv) > 2 else 8
for f in d.FUNCS:
    lst = d.listing(f)
    for k, i in enumerate(lst):
        if i.mnemonic in ('ldr', 'ldr.w') and i.operands[1].type == d.ARM_OP_MEM and i.operands[1].mem.base == d.ARM_REG_PC:
            a = ((i.address + 4) & ~3) + i.operands[1].mem.disp
            if d.im.u32(a) == v:
                print('--- sub_%x @%x' % (f, i.address))
                for j in lst[k:k + n]:
                    print('  %06x %-8s %s' % (j.address, j.mnemonic, j.op_str))
