"""Acha palavras literais (alinhadas 4B) no .text com valor dado e as funcoes dona; 
tambem refs PC-relativas diretas a um endereco. Uso: litfind.py valor_hex"""
import sys, struct
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
import disasm as d
v = int(sys.argv[1], 16) & 0xffffffff
lo, hi = d.TEXT_LO, d.TEXT_HI
data = d.im.read(lo, hi - lo)
for o in range(0, len(data) - 3, 4):
    if struct.unpack_from('<I', data, o)[0] == v:
        a = lo + o; f = d.func_of(a)
        print('literal@%x in sub_%x' % (a, f))
