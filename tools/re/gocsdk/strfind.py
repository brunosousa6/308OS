"""Acha strings no rodata e imprime enderecos. Uso: strfind.py padrao [padrao...]"""
import sys, re
sys.path.insert(0, __file__.rsplit('\\',1)[0] if '\\' in __file__ else __file__.rsplit('/',1)[0])
from common import Img
im = Img()
ss = im.strings()
for pat in sys.argv[1:]:
    for a, s in ss:
        if re.search(pat, s):
            print('%08x %r' % (a, s[:120]))
