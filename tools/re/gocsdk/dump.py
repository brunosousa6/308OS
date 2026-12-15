"""Dump hex/ascii de um VA. Uso: dump.py va n"""
import sys
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
from common import Img
im = Img(); va = int(sys.argv[1], 16); n = int(sys.argv[2], 0)
d = im.read(va, n)
for i in range(0, len(d), 16):
    c = d[i:i+16]
    print('%08x  %s  %s' % (va+i, c.hex(' '), ''.join(chr(x) if 32 <= x < 127 else '.' for x in c)))
