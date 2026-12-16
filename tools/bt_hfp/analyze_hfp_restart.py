#!/usr/bin/env python3
"""Analise offline (python stdlib) do ciclo HFP -> ExitProcess -> nwdbt_main exit,restarting no gocsdk_xr829 e logs de campo."""
from __future__ import annotations

import argparse
import os
import re
import struct
import subprocess
import sys
from pathlib import Path

ROOT = Path(r"C:\308OS")
DEFAULT_BIN = ROOT / "firmware" / "extracted" / "S212101" / "system" / "bin" / "gocsdk_xr829"
DEFAULT_GOC = ROOT / "firmware" / "extracted" / "S212101" / "system" / "bin" / "gocsdk"
DEFAULT_OBJDUMP = Path(
    r"C:\Users\CALC AUTOMACAO BRUNO\AppData\Local\Android\Sdk\ndk\29.0.14206865\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-objdump.exe"
)


class Elf32:
    def __init__(self, path: Path) -> None:
        self.path = path
        self.data = path.read_bytes()
        if self.data[:4] != b"\x7fELF" or self.data[4] != 1 or self.data[5] != 1:
            raise ValueError(f"{path}: nao e ELF32 little-endian")
        (
            self.e_type,
            self.e_machine,
            self.e_version,
            self.e_entry,
            self.e_phoff,
            self.e_shoff,
            self.e_flags,
            self.e_ehsize,
            self.e_phentsize,
            self.e_phnum,
            self.e_shentsize,
            self.e_shnum,
            self.e_shstrndx,
        ) = struct.unpack_from("<HHIIIIIHHHHHH", self.data, 16)

        self.segs = []
        for i in range(self.e_phnum):
            off = self.e_phoff + i * self.e_phentsize
            p_type, p_offset, p_vaddr, p_paddr, p_filesz, p_memsz, p_flags, p_align = struct.unpack_from(
                "<IIIIIIII", self.data, off
            )
            if p_type == 1:
                self.segs.append((p_vaddr, p_offset, p_filesz, p_memsz, p_flags))

        self.sections = {}
        sh_headers = []
        for i in range(self.e_shnum):
            off = self.e_shoff + i * self.e_shentsize
            sh = struct.unpack_from("<IIIIIIIIII", self.data, off)
            sh_headers.append(sh)
        shstr_off = sh_headers[self.e_shstrndx][4]
        for sh in sh_headers:
            name_off = sh[0]
            end = self.data.find(b"\x00", shstr_off + name_off)
            name = self.data[shstr_off + name_off : end].decode("latin1")
            self.sections[name] = {
                "name": name,
                "type": sh[1],
                "flags": sh[2],
                "addr": sh[3],
                "offset": sh[4],
                "size": sh[5],
                "link": sh[6],
                "entsize": sh[9],
            }

        self.exidx_funcs = self._parse_exidx()
        self.plt_map = self._parse_plt()

    def va_to_off(self, va: int) -> int | None:
        for vaddr, offset, filesz, _memsz, _flags in self.segs:
            if vaddr <= va < vaddr + filesz:
                return offset + (va - vaddr)
        return None

    def u32(self, va: int) -> int | None:
        off = self.va_to_off(va)
        if off is None or off + 4 > len(self.data):
            return None
        return struct.unpack_from("<I", self.data, off)[0]

    def u16(self, va: int) -> int | None:
        off = self.va_to_off(va)
        if off is None or off + 2 > len(self.data):
            return None
        return struct.unpack_from("<H", self.data, off)[0]

    def cstr(self, va: int, limit: int = 200) -> str:
        off = self.va_to_off(va)
        if off is None:
            return ""
        end = self.data.find(b"\x00", off, min(len(self.data), off + limit))
        if end < 0:
            end = min(len(self.data), off + limit)
        return self.data[off:end].decode("latin1", errors="replace")

    def _parse_exidx(self) -> list[int]:
        sec = self.sections.get(".ARM.exidx")
        if not sec:
            return []
        funcs = []
        base = sec["addr"]
        count = sec["size"] // 8
        for i in range(count):
            a = base + i * 8
            w0 = self.u32(a)
            if w0 is None or (w0 & 0x80000000):
                continue
            v31 = w0 & 0x7FFFFFFF
            if v31 & 0x40000000:
                v31 -= 0x80000000
            funcs.append((a + v31) & 0xFFFFFFFF)
        return sorted(set(funcs))

    def _parse_plt(self) -> dict[int, str]:
        dynsym = self.sections.get(".dynsym")
        dynstr = self.sections.get(".dynstr")
        relplt = self.sections.get(".rel.plt")
        plt = self.sections.get(".plt")
        if not (dynsym and dynstr and relplt and plt):
            return {}
        sym_names = {}
        n_syms = dynsym["size"] // 16
        for idx in range(n_syms):
            st_name = struct.unpack_from("<I", self.data, dynsym["offset"] + idx * 16)[0]
            end = self.data.find(b"\x00", dynstr["offset"] + st_name)
            sym_names[idx] = self.data[dynstr["offset"] + st_name : end].decode("latin1")
        got2sym = {}
        for off in range(relplt["offset"], relplt["offset"] + relplt["size"], 8):
            r_offset, r_info = struct.unpack_from("<II", self.data, off)
            got2sym[r_offset] = sym_names.get(r_info >> 8, f"sym_{r_info >> 8}")
        # Each PLT stub after PLT0 (20 bytes) is 12 bytes: add ip,pc,#A; add ip,ip,#B; ldr pc,[ip,#C]!
        out = {}
        va = plt["addr"] + 20
        end = plt["addr"] + plt["size"]
        while va + 12 <= end:
            w0, w1, w2 = struct.unpack_from("<III", self.data, self.va_to_off(va))
            if (w0 & 0xFFFFF000) == 0xE28FC000 and (w1 & 0xFFFFF000) == 0xE28CC000 and (w2 & 0xFFFFF000) == 0xE5BCF000:
                def ror12(v: int) -> int:
                    imm = v & 0xFF
                    rot = ((v >> 8) & 0xF) * 2
                    return ((imm >> rot) | (imm << (32 - rot))) & 0xFFFFFFFF if rot else imm
                got = (va + 8 + ror12(w0) + ror12(w1) + (w2 & 0xFFF)) & 0xFFFFFFFF
                out[va] = got2sym.get(got, f"got_{got:x}")
            va += 12
        return out

    def func_bounds(self, va: int) -> tuple[int, int]:
        import bisect
        i = bisect.bisect_right(self.exidx_funcs, va) - 1
        start = self.exidx_funcs[i] if i >= 0 else self.sections[".text"]["addr"]
        end = self.exidx_funcs[i + 1] if i + 1 < len(self.exidx_funcs) else (
            self.sections[".text"]["addr"] + self.sections[".text"]["size"]
        )
        return start, end

    def search_strings(self, pattern: str) -> list[tuple[int, str]]:
        rx = re.compile(pattern.encode("latin1"))
        out = []
        ro = self.sections.get(".rodata")
        if ro:
            chunk = self.data[ro["offset"] : ro["offset"] + ro["size"]]
            for m in re.finditer(rb"[\x20-\x7e\t\r\n]{4,}", chunk):
                if rx.search(m.group()):
                    out.append((ro["addr"] + m.start(), m.group().decode("latin1")))
        return out

    def find_pcrel_xrefs(self, targets: set[int]) -> dict[int, list[tuple[int, int]]]:
        """Encontra padroes Thumb-2 comuns `ldr rX,[pc,#imm] ... add rX,pc` em .text que resolvem para `targets`."""
        text = self.sections[".text"]
        t0, t1 = text["addr"], text["addr"] + text["size"]
        hits: dict[int, list[tuple[int, int]]] = {t: [] for t in targets}
        va = t0
        while va + 2 <= t1:
            hw = self.u16(va)
            # Thumb1 ldr Rt, [pc, #imm8*4] : 01001 Rt[10:8] imm8[7:0]
            if (hw & 0xF800) == 0x4800:
                rt = (hw >> 8) & 7
                imm = (hw & 0xFF) * 4
                pool = ((va + 4) & ~3) + imm
                val = self.u32(pool)
                if val is not None:
                    # Verifica proximas 10 halfwords por add Rt, pc (0x4478 | Rt)
                    for delta in range(2, 22, 2):
                        if va + delta + 2 > t1:
                            break
                        hw2 = self.u16(va + delta)
                        if hw2 == (0x4478 | rt):
                            resolved = (val + (va + delta) + 4) & 0xFFFFFFFF
                            if resolved in hits:
                                hits[resolved].append((va + delta, self.func_bounds(va + delta)[0]))
                            break
            # Thumb2 ldr.w Rt, [pc, #imm12] : 0xF8DF / 0xF85F
            elif (hw & 0xFF7F) == 0xF85F and va + 4 <= t1:
                hw2 = self.u16(va + 2)
                rt = (hw2 >> 12) & 0xF
                imm12 = hw2 & 0xFFF
                pool = ((va + 4) & ~3) + imm12 if (hw & 0x80) else ((va + 4) & ~3) - imm12
                val = self.u32(pool)
                if val is not None and rt < 15:
                    for delta in range(4, 24, 2):
                        if va + delta + 2 > t1:
                            break
                        hw3 = self.u16(va + delta)
                        # add Rd, pc (T2 high/low): 01000100 1 Rm(15=pc) Rd[2:0] -> 0x4478 + (rt&7) | ((rt&8)<<4)
                        want = 0x4478 | (rt & 7) | ((rt & 8) << 4)
                        if hw3 == want:
                            resolved = (val + (va + delta) + 4) & 0xFFFFFFFF
                            if resolved in hits:
                                hits[resolved].append((va + delta, self.func_bounds(va + delta)[0]))
                            break
            va += 2
        return hits

    def find_word_refs(self, targets: set[int]) -> list[tuple[str, int, int]]:
        """Procura palavras de 32 bits em secoes de dados/rodata que apontem para `targets`."""
        hits = []
        for sname in (".rodata", ".data.rel.ro", ".data.rel.ro.local", ".data"):
            sec = self.sections.get(sname)
            if not sec:
                continue
            off0, sz = sec["offset"], sec["size"]
            for rel in range(0, sz - 3, 4):
                w = struct.unpack_from("<I", self.data, off0 + rel)[0]
                if w in targets or (w & ~1) in targets:
                    hits.append((sname, sec["addr"] + rel, w))
        return hits

    def find_bl_callers(self, target: int) -> list[tuple[int, int, str]]:
        """Procura BL / BLX(imm) Thumb-2 para `target` em .text."""
        text = self.sections[".text"]
        t0, t1 = text["addr"], text["addr"] + text["size"]
        hits = []
        va = t0
        while va + 4 <= t1:
            hw1 = self.u16(va)
            if (hw1 & 0xF800) == 0xF000:
                hw2 = self.u16(va + 2)
                # BL: hw2 & 0xD000 == 0xD000; BLX: hw2 & 0xD001 == 0xC000
                is_bl = (hw2 & 0xD000) == 0xD000
                is_blx = (hw2 & 0xD001) == 0xC000
                if is_bl or is_blx:
                    s = (hw1 >> 10) & 1
                    j1 = (hw2 >> 13) & 1
                    j2 = (hw2 >> 11) & 1
                    i1 = (~(j1 ^ s)) & 1
                    i2 = (~(j2 ^ s)) & 1
                    imm10 = hw1 & 0x3FF
                    imm11 = hw2 & 0x7FF
                    imm = (s << 24) | (i1 << 23) | (i2 << 22) | (imm10 << 12) | (imm11 << 1)
                    if s:
                        imm -= 1 << 25
                    base = (va + 4) & ~3 if is_blx else (va + 4)
                    dst = (base + imm) & 0xFFFFFFFF
                    if dst == (target & ~1):
                        hits.append((va, self.func_bounds(va)[0], "blx" if is_blx else "bl"))
                va += 4
            else:
                va += 2
        return hits


def disasm_func(elf: Elf32, addr: int, end_addr: int | None = None) -> str:
    start, end = elf.func_bounds(addr)
    if end_addr is not None:
        end = end_addr
    if not DEFAULT_OBJDUMP.is_file():
        return f"llvm-objdump nao encontrado em {DEFAULT_OBJDUMP}"
    cmd = [
        str(DEFAULT_OBJDUMP),
        "-d",
        "--triple=thumbv7-none-linux-androideabi",
        f"--start-address=0x{start:x}",
        f"--stop-address=0x{end:x}",
        str(elf.path),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True, check=False)
    lines = []
    for line in res.stdout.splitlines():
        m = re.match(r"^\s*([0-9a-f]+):\s+([0-9a-f ]+?)\t(.*)$", line)
        if m:
            ins_va = int(m.group(1), 16)
            body = m.group(3)
            note = ""
            m_bl = re.search(r"\bblx?\s+0x([0-9a-f]+)", body)
            if m_bl:
                dst = int(m_bl.group(1), 16)
                if dst in elf.plt_map:
                    note = f" ; PLT:{elf.plt_map[dst]}"
                else:
                    note = f" ; sub_{dst:x}"
            m_lit = re.search(r"@ 0x([0-9a-f]+)", body)
            if m_lit:
                pool = int(m_lit.group(1), 16)
                val = elf.u32(pool)
                if val is not None:
                    note += f" ; lit=0x{val:08x}"
            lines.append(f"{ins_va:06x}: {m.group(2):10s} {body}{note}")
        else:
            lines.append(line)
    return "\n".join(lines)


def scan_logs() -> None:
    diag = ROOT / "diagnostics"
    patterns = (
        "nwdbt_main exit,restarting",
        "HfActivatedStateHfServiceConnectReq",
        "ExitProcess",
        "hfp_connect_auto",
        "hfp_connect_delay",
        "handle_hfp_connectInd",
        "watch_dog_thread",
    )
    print("=== Ocorrencias de restart e HFP nos logs ===")
    for p in sorted(diag.rglob("*.txt")):
        try:
            with p.open("r", encoding="utf-8", errors="replace") as fh:
                lines = fh.readlines()
        except OSError:
            continue
        hits = [i for i, l in enumerate(lines) if "nwdbt_main exit,restarting" in l]
        if not hits:
            continue
        rel = p.relative_to(ROOT)
        print(f"\n--- {rel} ({len(hits)} restart(s)) ---")
        for idx in hits:
            lo = max(0, idx - 350)
            hi = min(len(lines), idx + 25)
            nw = [
                f"  L{k+1}: {lines[k].rstrip()}"
                for k in range(lo, hi)
                if any(tag in lines[k] for tag in ("nwdbt", "308os.obd", "btMusic", "PlayerService", "OPENHU"))
            ]
            # Filtra excesso de ALREADY ACK e 308os.obdraw
            filtered = [x for x in nw if "ALREADY ACK" not in x]
            for x in filtered[-35:]:
                print(x)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--bin", type=Path, default=DEFAULT_BIN)
    sub = ap.add_subparsers(dest="cmd", required=True)

    p_str = sub.add_parser("strings")
    p_str.add_argument("regex")

    p_xref = sub.add_parser("xref")
    p_xref.add_argument("addrs", nargs="+")

    p_call = sub.add_parser("callers")
    p_call.add_argument("addr")

    p_ptr = sub.add_parser("ptrs")
    p_ptr.add_argument("addrs", nargs="+")

    p_dis = sub.add_parser("func")
    p_dis.add_argument("addr")
    p_dis.add_argument("end", nargs="?")

    sub.add_parser("logs")
    sub.add_parser("info")

    a = ap.parse_args()
    if a.cmd == "logs":
        scan_logs()
        return 0

    elf = Elf32(a.bin)
    if a.cmd == "info":
        print(f"bin={a.bin} size={len(elf.data)} funcs={len(elf.exidx_funcs)} plt={len(elf.plt_map)}")
        for name, sec in sorted(elf.sections.items()):
            print(f"  {name:16s} addr=0x{sec['addr']:06x} off=0x{sec['offset']:06x} size=0x{sec['size']:06x}")
        return 0
    if a.cmd == "strings":
        hits = elf.search_strings(a.regex)
        targets = {va for va, _ in hits}
        xrefs = elf.find_pcrel_xrefs(targets)
        for va, s in hits:
            print(f"0x{va:06x}: {s!r}")
            for xva, fva in xrefs.get(va, []):
                print(f"    xref 0x{xva:06x} in sub_{fva:x}")
        return 0
    if a.cmd == "xref":
        targets = {int(x, 16) for x in a.addrs}
        xrefs = elf.find_pcrel_xrefs(targets)
        for t in sorted(targets):
            print(f"Target 0x{t:x}:")
            for xva, fva in xrefs.get(t, []):
                print(f"  0x{xva:06x} in sub_{fva:x}")
        return 0
    if a.cmd == "callers":
        t = int(a.addr, 16)
        for cva, fva, kind in elf.find_bl_callers(t):
            print(f"0x{cva:06x} in sub_{fva:x} ({kind})")
        return 0
    if a.cmd == "ptrs":
        targets = {int(x, 16) for x in a.addrs}
        for sname, va, val in elf.find_word_refs(targets):
            print(f"{sname} 0x{va:06x} -> 0x{val:08x}")
        return 0
    if a.cmd == "func":
        va = int(a.addr, 16)
        end = int(a.end, 16) if a.end else None
        print(disasm_func(elf, va, end))
        return 0
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
