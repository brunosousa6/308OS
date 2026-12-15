"""Todas as refs PC-relativas resolvidas a [lo,hi). Uso: xrefrange.py lo hi"""
import sys
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
import disasm as d
lo = int(sys.argv[1], 16); hi = int(sys.argv[2], 16)
for f in d.FUNCS:
    for ins, t, k in d.reftargets(f):
        if lo <= t < hi: print('%06x in sub_%x -> %x' % (ins.address, f, t))
