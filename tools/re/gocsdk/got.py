"""Resolve slots do GOT (RELATIVE: addend in-place; GLOB_DAT: simbolo). Uso: got.py slot_hex [...]"""
import sys
sys.path.insert(0, r'C:\308OS\tools\re\gocsdk')
from common import Img
im = Img()
dynsym = im.elf.get_section_by_name('.dynsym')
rd = {}
for sec in ('.rel.dyn',):
    for r in im.elf.get_section_by_name(sec).iter_relocations():
        t = r['r_info_type']; s = r['r_info_sym']
        rd[r['r_offset']] = (t, dynsym.get_symbol(s).name if s else None)
for a in sys.argv[1:]:
    v = int(a, 16)
    t = rd.get(v)
    print('%x type=%s sym=%s inplace=%x' % (v, t[0] if t else None, t[1] if t else None, im.u32(v)))
