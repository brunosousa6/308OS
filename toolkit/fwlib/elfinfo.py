"""Leitor ELF mínimo (Python puro, somente leitura) para a matriz de reaproveitamento.

Equivalente enxuto de ``readelf -d``/``modinfo``/``ldd`` estático:
- cabeçalho: classe (32/64 bits), endianness, ``e_machine``, ``e_type``;
- ``PT_INTERP``;
- ``DT_NEEDED``, ``DT_SONAME``, ``DT_RPATH``/``DT_RUNPATH`` (via ``PT_DYNAMIC``);
- ``.modinfo`` de módulos de kernel (``.ko``): licença, vermagic, depends, alias, parm;
- ``.comment``: strings do compilador (pista de proveniência: toolchain AOSP vs. BSP).

Nada é executado nem carregado; os arquivos são só lidos. O formato ELF é público
(System V ABI / ELF-ARM). Os campos aqui lidos são os que a matriz de reaproveitamento
(``docs/firmware/A10_REUSE_MATRIX.md``) precisa; não há tentativa de reconstruir símbolos.
"""
from __future__ import annotations

import struct
from pathlib import Path

ELF_MAGIC = b"\x7fELF"
MACHINES = {3: "x86", 8: "mips", 20: "ppc", 40: "arm", 62: "x86_64", 183: "aarch64", 243: "riscv"}
ET = {0: "none", 1: "rel", 2: "exec", 3: "dyn", 4: "core"}
PT_LOAD, PT_DYNAMIC, PT_INTERP = 1, 2, 3
DT_NEEDED, DT_STRTAB, DT_SONAME, DT_RPATH, DT_RUNPATH = 1, 5, 14, 15, 29
SHT_STRTAB = 3


class ElfError(ValueError):
    pass


def _cstr(blob: bytes, off: int) -> str:
    if off < 0 or off >= len(blob):
        return ""
    end = blob.find(b"\x00", off)
    return blob[off:end if end >= 0 else len(blob)].decode("latin1")


def parse(data: bytes) -> dict:
    """Interpreta um ELF em memória. Levanta ``ElfError`` se não for ELF coerente."""
    if len(data) < 52 or data[:4] != ELF_MAGIC:
        raise ElfError("não é ELF")
    ei_class, ei_data = data[4], data[5]
    if ei_class not in (1, 2) or ei_data not in (1, 2):
        raise ElfError("EI_CLASS/EI_DATA inválido")
    e = "<" if ei_data == 1 else ">"
    is64 = ei_class == 2
    if is64:
        if len(data) < 64:
            raise ElfError("cabeçalho ELF64 truncado")
        (e_type, e_machine, _v, _entry, e_phoff, e_shoff, _flags, _ehsize, e_phentsize, e_phnum,
         e_shentsize, e_shnum, e_shstrndx) = struct.unpack_from(e + "HHIQQQIHHHHHH", data, 16)
    else:
        (e_type, e_machine, _v, _entry, e_phoff, e_shoff, _flags, _ehsize, e_phentsize, e_phnum,
         e_shentsize, e_shnum, e_shstrndx) = struct.unpack_from(e + "HHIIIIIHHHHHH", data, 16)
    info: dict = {
        "bits": 64 if is64 else 32,
        "endian": "little" if e == "<" else "big",
        "machine": MACHINES.get(e_machine, f"desconhecida({e_machine})"),
        "type": ET.get(e_type, f"desconhecido({e_type})"),
        "interp": None, "needed": [], "soname": None, "rpath": None, "modinfo": {}, "comment": [],
    }

    # --- cabeçalhos de programa -------------------------------------------------
    phs = []
    for i in range(e_phnum if e_phoff else 0):
        off = e_phoff + i * e_phentsize
        if off + e_phentsize > len(data):
            break
        if is64:
            p_type, _fl, p_off, p_vaddr, _pa, p_filesz, _ms, _al = struct.unpack_from(e + "IIQQQQQQ", data, off)
        else:
            p_type, p_off, p_vaddr, _pa, p_filesz, _ms, _fl, _al = struct.unpack_from(e + "IIIIIIII", data, off)
        phs.append((p_type, p_off, p_vaddr, p_filesz))

    def vaddr_to_off(va: int) -> int | None:
        for t, po, pv, pf in phs:
            if t == PT_LOAD and pv <= va < pv + pf:
                return po + (va - pv)
        return None

    for t, po, _pv, pf in phs:
        if t == PT_INTERP:
            info["interp"] = _cstr(data[po:po + pf], 0)
        elif t == PT_DYNAMIC:
            esz = 16 if is64 else 8
            ents = []
            for o in range(po, min(po + pf, len(data)) - esz + 1, esz):
                tag, val = struct.unpack_from(e + ("qQ" if is64 else "iI"), data, o)
                if tag == 0:
                    break
                ents.append((tag, val))
            strtab = next((v for tg, v in ents if tg == DT_STRTAB), None)
            so = vaddr_to_off(strtab) if strtab is not None else None
            if so is None:
                continue
            for tag, val in ents:
                if tag == DT_NEEDED:
                    info["needed"].append(_cstr(data, so + val))
                elif tag == DT_SONAME:
                    info["soname"] = _cstr(data, so + val)
                elif tag in (DT_RPATH, DT_RUNPATH):
                    info["rpath"] = _cstr(data, so + val)

    # --- seções: .modinfo (módulos de kernel) ----------------------------------
    if e_shoff and e_shnum and e_shentsize:
        secs = []
        for i in range(e_shnum):
            off = e_shoff + i * e_shentsize
            if off + e_shentsize > len(data):
                break
            if is64:
                sh_name, sh_type, _f, _a, sh_off, sh_size = struct.unpack_from(e + "IIQQQQ", data, off)
            else:
                sh_name, sh_type, _f, _a, sh_off, sh_size = struct.unpack_from(e + "IIIIII", data, off)
            secs.append((sh_name, sh_type, sh_off, sh_size))
        if 0 <= e_shstrndx < len(secs):
            _n, _t, so_, ss_ = secs[e_shstrndx][0], secs[e_shstrndx][1], secs[e_shstrndx][2], secs[e_shstrndx][3]
            shstr = data[so_:so_ + ss_]
            for sh_name, sh_type, sh_off, sh_size in secs:
                nm = _cstr(shstr, sh_name)
                if nm == ".comment":
                    # strings do compilador (ex.: "GCC: (GNU) 4.9.x") => evidência de proveniência do build
                    info["comment"] = sorted({c.decode("latin1") for c in
                                              data[sh_off:sh_off + sh_size].split(b"\x00") if c})
                if nm == ".modinfo":
                    mi: dict[str, list[str]] = {}
                    for item in data[sh_off:sh_off + sh_size].split(b"\x00"):
                        if b"=" in item:
                            k, v = item.split(b"=", 1)
                            mi.setdefault(k.decode("latin1"), []).append(v.decode("latin1"))
                    info["modinfo"] = mi
    return info


def parse_file(path: str | Path) -> dict | None:
    """Como ``parse``, mas devolve ``None`` para arquivo que não é ELF (sem exceção)."""
    p = Path(path)
    try:
        head = p.read_bytes()
    except OSError:
        return None
    try:
        return parse(head)
    except ElfError:
        return None


def modinfo_summary(info: dict) -> dict:
    """Campos úteis de um ``.ko``: licença, vermagic, dependências, descrição, parâmetros."""
    mi = info.get("modinfo") or {}

    def first(k: str) -> str:
        v = mi.get(k) or [""]
        return v[0]

    deps = [d for d in first("depends").split(",") if d]
    return {
        "license": first("license"), "vermagic": first("vermagic"), "depends": deps,
        "description": first("description"), "author": first("author"),
        "intree": first("intree") == "Y", "alias": mi.get("alias", []),
        "parm": [p.split(":", 1)[0] for p in mi.get("parm", [])],
    }
