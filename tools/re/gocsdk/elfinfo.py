"""Lista secoes/segmentos, PLT->simbolo e strings-ancora do gocsdk_xr829 (analise estatica)."""
import sys
from elftools.elf.elffile import ELFFile
from elftools.elf.relocation import RelocationSection
p = sys.argv[1]
f = ELFFile(open(p, 'rb'))
for s in f.iter_sections():
    print('SEC %-16s addr=%08x off=%08x size=%08x' % (s.name, s['sh_addr'], s['sh_offset'], s['sh_size']))
for s in f.iter_segments():
    print('SEG %-10s vaddr=%08x off=%08x filesz=%08x memsz=%08x flags=%x' % (s['p_type'], s['p_vaddr'], s['p_offset'], s['p_filesz'], s['p_memsz'], s['p_flags']))
