"""Verificador OFFLINE da cadeia de boot K2001N (BootROM -> boot0 -> U-Boot NWD -> kernel). Somente leitura.

Contexto e evidencias: docs/firmware/BOOTCHAIN_PRESERVATION.md. Este modulo NAO escreve em dispositivo, NAO grava particao e NAO
fala com a central. `build_bootimg` so produz bytes (o chamador grava em arquivo de laboratorio via pathguard). Nenhum blob entra no Git.

Fatos sobre o U-Boot NWD (2014.07, build 2022-12-27) vem de analise estatica do TOC1 real (desmontagem de `boota` em 0x4a00d4ac):
cada constante abaixo traz o nivel de evidencia (confirmado / provavel / nao verificado).
"""
from __future__ import annotations

import hashlib
import struct
import zlib
from typing import Any

from . import pathguard

# --- constantes do U-Boot NWD ------------------------------------------------------------------------------------------
DRAM_BASE = 0x40000000
DRAM_SIZE = 0x80000000            # 2 GiB (confirmado: diagnostico; DTB vendor declara so 1 GiB e o U-Boot corrige - provavel)
BOOT_LOAD_ADDR = 0x40007800       # env: `sunxi_flash read 40007800 boot;boota 40007800` (confirmado, env.img)
UBOOT_BASE = 0x4A000000           # cabecalho "uboot" +0x2c (confirmado)
UBOOT_SPAN = 0x02000000           # janela conservadora (texto 0x170000 + heap/stack; limite real nao verificado)
FDT_COPY_ADDR = 0x44000000        # boota copia o DTB do proprio U-Boot para ca e o passa em r2 (confirmado: mov r0,#0x44000000 em 0x4a00d558)
FDT_COPY_WINDOW = 0x00100000      # DTB vendor tem 0x2bbfa B; janela de 1 MiB (confirmado o tamanho; margem arbitraria)
ZRELADDR = DRAM_BASE + 0x8000     # AUTO_ZRELADDR + TEXT_OFFSET do ARM 32 bits (confirmado no fonte 6.12 head.S)
BOOT_PARTITION_SIZE = 0x1000000   # particao `boot` = 16 MiB (confirmado: backup boot.img)
STAMP = 0x5F0A6C39                # selo de checksum Allwinner (confirmado no boot0 e no cabecalho do U-Boot)
ENV_SIZE = 0x20000                # env.img: CRC32 bate com 128 KiB (confirmado)
ARM64_FLAG_LOW20 = 0x80000        # boota trata kernel_addr&0xfffff==0x80000 como Image arm64 (provavel: adc em 0x4a00d5a8)
ZIMAGE_MAGIC = 0x016F2818
FDT_MAGIC = 0xD00DFEED
PAGE_SIZES = (0x800, 0x1000, 0x2000, 0x4000)
DEFAULT_FOOTPRINT_FACTOR = 3      # estimativa grosseira (descomprimido ~ 3x gzip); use footprint= do System.map quando houver


class BootchainError(ValueError):
    pass


def _u32(b: bytes, o: int) -> int:
    return struct.unpack_from("<I", b, o)[0]


def _be32(b: bytes, o: int) -> int:
    return struct.unpack_from(">I", b, o)[0]


def _cstr(b: bytes) -> str:
    return b.split(b"\0", 1)[0].decode("latin1")


def _pad(n: int, a: int) -> int:
    return (n + a - 1) // a * a


# --- U-Boot (cabecalho "uboot" do item do TOC1) ---------------------------------------------------------------------------
def uboot_checksum(b: bytes) -> int:
    """Soma de palavras de 32 bits sobre `length` bytes, com o campo +0xC trocado pelo selo (confirmado em 2 U-Boot reais)."""
    ln = _u32(b, 0x14)
    if ln % 4 or ln > len(b):
        raise BootchainError("length do cabecalho U-Boot invalido")
    buf = bytearray(b[:ln])
    struct.pack_into("<I", buf, 0xC, STAMP)
    return sum(struct.unpack("<%dI" % (ln // 4), bytes(buf))) & 0xFFFFFFFF


def parse_uboot_header(b: bytes) -> dict[str, Any]:
    if len(b) < 0x30 or b[4:9] != b"uboot":
        raise BootchainError("sem magic 'uboot' em +4")
    h = {
        "jump": _u32(b, 0), "checksum": _u32(b, 0xC), "align": _u32(b, 0x10), "length": _u32(b, 0x14), "uboot_length": _u32(b, 0x18),
        "version": _cstr(b[0x1C:0x24]), "platform": _cstr(b[0x24:0x2C]), "run_addr": _u32(b, 0x2C),
    }
    h["jump_is_arm_branch"] = (h["jump"] >> 24) == 0xEA
    h["checksum_ok"] = uboot_checksum(b) == h["checksum"]
    i = b.find(b"U-Boot 20")
    h["banner"] = _cstr(b[i:i + 80]) if i >= 0 else None
    return h


# --- env.img -----------------------------------------------------------------------------------------------------------------
def parse_env(b: bytes, size: int = ENV_SIZE) -> dict[str, Any]:
    """env sunxi: CRC32 (LE) das `size`-4 bytes seguintes, depois `nome=valor\\0...` terminado por \\0\\0."""
    if len(b) < size:
        raise BootchainError("env menor que o tamanho esperado")
    stored = _u32(b, 0)
    crc = zlib.crc32(b[4:size]) & 0xFFFFFFFF
    body = b[4:size]
    end = body.find(b"\0\0")
    vars_: dict[str, str] = {}
    for item in body[: end if end >= 0 else len(body)].split(b"\0"):
        if b"=" in item:
            k, v = item.split(b"=", 1)
            vars_[k.decode("latin1")] = v.decode("latin1")
    return {"crc_stored": stored, "crc_calc": crc, "crc_ok": stored == crc, "size": size, "vars": vars_}


# --- Android boot.img v0 ---------------------------------------------------------------------------------------------------
def parse_android(b: bytes) -> dict[str, Any]:
    if len(b) < 0x660 or b[:8] != b"ANDROID!":
        raise BootchainError("sem magic ANDROID!")
    f = struct.unpack_from("<10I", b, 8)
    h = dict(zip(("kernel_size", "kernel_addr", "ramdisk_size", "ramdisk_addr", "second_size", "second_addr", "tags_addr", "page_size",
                  "header_version", "os_version"), f))
    h["name"] = _cstr(b[0x30:0x40])
    h["cmdline"] = _cstr(b[0x40:0x240])
    h["id"] = b[0x240:0x260].hex()
    ps = h["page_size"]
    if ps not in PAGE_SIZES:
        raise BootchainError("page_size inesperado: 0x%x" % ps)
    h["kernel_off"] = ps
    h["ramdisk_off"] = ps + _pad(h["kernel_size"], ps)
    h["second_off"] = h["ramdisk_off"] + _pad(h["ramdisk_size"], ps)
    h["total_size"] = h["second_off"] + _pad(h["second_size"], ps)
    return h


def build_bootimg(kernel: bytes, ramdisk: bytes, *, kernel_addr: int, ramdisk_addr: int, page_size: int = 0x800,
                  tags_addr: int = 0x40000100, cmdline: str = "", name: str = "308os-poc", pad_to: int | None = None) -> bytes:
    """Monta um boot.img v0 (so bytes; nao grava nada). `kernel` ja deve conter o DTB anexado (ver `append_dtb`)."""
    hdr = bytearray(page_size)
    hdr[:8] = b"ANDROID!"
    struct.pack_into("<10I", hdr, 8, len(kernel), kernel_addr, len(ramdisk), ramdisk_addr, 0, 0x40F00000, tags_addr, page_size, 0, 0)
    hdr[0x30:0x30 + len(name[:15])] = name[:15].encode()
    hdr[0x40:0x40 + len(cmdline[:511])] = cmdline[:511].encode()
    sha = hashlib.sha1()
    for part in (kernel, ramdisk, b""):
        sha.update(part)
        sha.update(struct.pack("<I", len(part)))
    hdr[0x240:0x254] = sha.digest()
    out = bytes(hdr) + kernel + b"\0" * (_pad(len(kernel), page_size) - len(kernel)) + ramdisk + b"\0" * (_pad(len(ramdisk), page_size) - len(ramdisk))
    if pad_to is not None:
        if len(out) > pad_to:
            raise BootchainError("boot.img (%d) excede a particao (%d)" % (len(out), pad_to))
        out += b"\0" * (pad_to - len(out))
    return out


def write_lab_file(dst: str, data: bytes, *, roots=None) -> str:
    """Unica rota de escrita deste modulo: arquivo de laboratorio validado por pathguard (recusa /dev, \\\\.\\PhysicalDrive etc.)."""
    p = pathguard.check_output(dst, need_bytes=len(data), roots=roots)
    with open(p, "wb") as fh:
        fh.write(data)
    return str(p)


# --- zImage / DTB ----------------------------------------------------------------------------------------------------------
def parse_zimage(b: bytes) -> dict[str, Any]:
    """zImage ARM: magic 0x016f2818 em +0x24, start em +0x28, end em +0x2c; DTB anexado = FDT magic em `end`."""
    z: dict[str, Any] = {"is_zimage": False, "appended_dtb": None}
    if len(b) >= 0x30 and _u32(b, 0x24) == ZIMAGE_MAGIC:
        z["is_zimage"] = True
        z["start"], z["end"] = _u32(b, 0x28), _u32(b, 0x2C)
        e = z["end"]
        if 0 < e <= len(b) - 8 and _be32(b, e) == FDT_MAGIC:
            sz = _be32(b, e + 4)
            if e + sz <= len(b):
                z["appended_dtb"] = {"offset": e, "size": sz, "bytes": b[e:e + sz]}
        z["trailing_after_end"] = len(b) - e
    else:
        # Image arm "cru" (kernel 3.10 BSP): primeira instrucao `mrs r9, cpsr` (0xe10f9000) do stext
        z["raw_image_hint"] = len(b) >= 4 and _u32(b, 0) == 0xE10F9000
    return z


def append_dtb(zimage: bytes, dtb: bytes) -> bytes:
    z = parse_zimage(zimage)
    if not z["is_zimage"]:
        raise BootchainError("nao e zImage ARM")
    if z["appended_dtb"]:
        raise BootchainError("zImage ja tem DTB anexado")
    if len(zimage) != z["end"]:
        raise BootchainError("zImage com bytes alem de `end`")
    if len(dtb) < 8 or _be32(dtb, 0) != FDT_MAGIC or _be32(dtb, 4) != len(dtb):
        raise BootchainError("DTB invalido (magic/totalsize)")
    return zimage + dtb


def parse_fdt(b: bytes) -> dict[str, Any]:
    """Leitor minimo de FDT (versao 17): devolve {'nodes': {caminho: {prop: bytes}}}. Somente leitura."""
    if len(b) < 40 or _be32(b, 0) != FDT_MAGIC:
        raise BootchainError("FDT sem magic")
    total, off_struct, off_str = _be32(b, 4), _be32(b, 8), _be32(b, 12)
    if total > len(b) or off_struct >= total or off_str >= total:
        raise BootchainError("FDT com offsets fora do totalsize")
    size_str, size_struct = _be32(b, 32), _be32(b, 36)
    strings = b[off_str:off_str + size_str]
    nodes: dict[str, dict[str, bytes]] = {}
    path: list[str] = []
    o, end = off_struct, off_struct + size_struct
    while o + 4 <= end:
        tok = _be32(b, o)
        o += 4
        if tok == 1:
            e = b.index(b"\0", o)
            name = b[o:e].decode("latin1")
            o = _pad(e + 1, 4)
            path.append(name)
            nodes.setdefault("/" + "/".join(p for p in path if p), {})
        elif tok == 2:
            if not path:
                raise BootchainError("FDT: END_NODE sem BEGIN_NODE")
            path.pop()
        elif tok == 3:
            ln, noff = _be32(b, o), _be32(b, o + 4)
            o += 8
            if noff >= len(strings) or o + ln > total:
                raise BootchainError("FDT: propriedade fora dos limites")
            pname = _cstr(strings[noff:noff + 64])
            nodes["/" + "/".join(p for p in path if p)][pname] = bytes(b[o:o + ln])
            o = _pad(o + ln, 4)
        elif tok == 4:
            continue
        elif tok == 9:
            break
        else:
            raise BootchainError("FDT: token desconhecido 0x%x" % tok)
    return {"totalsize": total, "nodes": nodes}


def fdt_set_chosen(dtb: bytes, props: dict[str, bytes]) -> bytes:
    """Devolve um FDT novo com `props` gravadas em /chosen (substitui se existir). Funcao pura, so bytes; o DTB original nao e alterado."""
    t = parse_fdt(dtb)
    if "/chosen" not in t["nodes"]:
        raise BootchainError("DTB sem /chosen")
    total, off_struct, off_str, off_rsv = _be32(dtb, 4), _be32(dtb, 8), _be32(dtb, 12), _be32(dtb, 16)
    size_str, size_struct = _be32(dtb, 32), _be32(dtb, 36)
    strings = bytearray(dtb[off_str:off_str + size_str])
    sblk = dtb[off_struct:off_struct + size_struct]

    def name_off(nm: str) -> int:
        needle = nm.encode() + b"\0"
        i = strings.find(needle)
        while i > 0 and strings[i - 1] != 0:          # so casa inicio de string, nao sufixo
            i = strings.find(needle, i + 1)
        if i < 0:
            i = len(strings)
            strings.extend(needle)
        return i

    out = bytearray()
    o, depth, path, done = 0, 0, [], False
    while o < len(sblk):
        tok = struct.unpack_from(">I", sblk, o)[0]
        if tok == 1:
            e = sblk.index(b"\0", o + 4)
            nm = sblk[o + 4:e].decode("latin1")
            nxt = _pad(e + 1, 4)
            path.append(nm)
            out += sblk[o:nxt]
            o = nxt
        elif tok == 2:
            if path == ["", "chosen"] and not done:
                for k, v in props.items():
                    out += struct.pack(">III", 3, len(v), name_off(k)) + v + b"\0" * (_pad(len(v), 4) - len(v))
                done = True
            path.pop()
            out += sblk[o:o + 4]
            o += 4
        elif tok == 3:
            ln, noff = struct.unpack_from(">II", sblk, o + 4)
            nxt = _pad(o + 12 + ln, 4)
            if path == ["", "chosen"] and _cstr(strings[noff:noff + 64]) in props:
                pass                                   # sera regravada ao fechar o no
            else:
                out += sblk[o:nxt]
            o = nxt
        else:
            out += sblk[o:o + 4]
            o += 4
            if tok == 9:
                break
    new_off_struct = _pad(off_rsv + (off_struct - off_rsv), 8)
    rsv = dtb[off_rsv:off_struct]
    new_off_str = new_off_struct + len(out)
    hdr = struct.pack(">10I", FDT_MAGIC, 0, new_off_struct, new_off_str, off_rsv, _be32(dtb, 20), _be32(dtb, 24), _be32(dtb, 28),
                      len(strings), len(out))
    body = bytearray(hdr) + b"\0" * (off_rsv - 40) + rsv
    body += b"\0" * (new_off_struct - len(body)) + out + strings
    struct.pack_into(">I", body, 4, len(body))
    parse_fdt(bytes(body))                                 # valida o resultado
    return bytes(body)


def _cells(data: bytes, n: int) -> list[int]:
    return list(struct.unpack(">%dI" % (len(data) // 4), data[: len(data) // 4 * 4])) if n else []


def fdt_summary(dtb: bytes) -> dict[str, Any]:
    t = parse_fdt(dtb)
    n = t["nodes"]
    root = n.get("/", {})
    ac = _be32(root["#address-cells"], 0) if "#address-cells" in root else 2
    sc = _be32(root["#size-cells"], 0) if "#size-cells" in root else 1
    out: dict[str, Any] = {"totalsize": t["totalsize"], "compatible": [s for s in root.get("compatible", b"").decode("latin1").split("\0") if s],
                           "model": _cstr(root.get("model", b"")) or None, "memory": [], "bootargs": None, "initrd": None}
    for path, props in n.items():
        if path.rsplit("/", 1)[-1].split("@")[0] == "memory" and "reg" in props:
            w = _cells(props["reg"], 1)
            step = ac + sc
            for i in range(0, len(w) - step + 1, step):
                base = 0
                for c in w[i:i + ac]:
                    base = (base << 32) | c
                size = 0
                for c in w[i + ac:i + step]:
                    size = (size << 32) | c
                out["memory"].append((base, size))
    ch = n.get("/chosen", {})
    if "bootargs" in ch:
        out["bootargs"] = _cstr(ch["bootargs"])
    if "linux,initrd-start" in ch and "linux,initrd-end" in ch:
        def val(x: bytes) -> int:
            return int.from_bytes(x, "big")
        out["initrd"] = (val(ch["linux,initrd-start"]), val(ch["linux,initrd-end"]))
    out["stdout_path"] = _cstr(ch["stdout-path"]) if "stdout-path" in ch else None
    return out


# --- verificador -------------------------------------------------------------------------------------------------------------
def _f(sev: str, code: str, msg: str, ev: str) -> dict[str, str]:
    return {"severity": sev, "code": code, "message": msg, "evidence": ev}


def _overlap(a: tuple[int, int], b: tuple[int, int]) -> bool:
    return a[0] < b[1] and b[0] < a[1]


def verify_bootimg(img: bytes, *, partition_size: int = BOOT_PARTITION_SIZE, footprint: int | None = None,
                   expect_dtb_compat: tuple[str, ...] = ("allwinner,sun8i-r40", "allwinner,sun8i-t3")) -> dict[str, Any]:
    """Confere um boot.img contra o que o U-Boot NWD (`boota`) faz. `footprint` = bytes do kernel descomprimido + BSS
    (System.map `_end-_text`); sem ele usa-se estimativa e o achado vira AVISO."""
    F: list[dict[str, str]] = []
    h = parse_android(img)
    if h["header_version"] != 0:
        F.append(_f("WARN", "hdr-version", "header_version=%d; o boota NWD foi analisado so com v0" % h["header_version"], "nao verificado"))
    if h["total_size"] > len(img):
        F.append(_f("ERROR", "truncated", "imagem menor que o declarado no cabecalho (%d < %d)" % (len(img), h["total_size"]), "confirmado"))
    if len(img) > partition_size:
        F.append(_f("ERROR", "too-big", "boot.img (%d) excede a particao boot (%d)" % (len(img), partition_size), "confirmado (16 MiB)"))
    if h["second_size"]:
        F.append(_f("WARN", "second-ignored", "area `second` nao e lida pelo boota (nenhuma referencia na desmontagem); DTB la NAO chega ao kernel",
                    "provavel"))
    ka, ra, rs = h["kernel_addr"], h["ramdisk_addr"], h["ramdisk_size"]
    if ka & 0xFFFFF == ARM64_FLAG_LOW20:
        F.append(_f("ERROR", "arm64-flag", "kernel_addr com low20=0x80000 aciona o ramo arm64 do boota", "provavel"))
    for nm, a in (("kernel_addr", ka), ("ramdisk_addr", ra)):
        if not (DRAM_BASE <= a < DRAM_BASE + DRAM_SIZE) or a % 4:
            F.append(_f("ERROR", "addr-range", "%s 0x%x fora da DRAM ou nao alinhado" % (nm, a), "confirmado"))
    kernel = img[h["kernel_off"]:h["kernel_off"] + h["kernel_size"]]
    z = parse_zimage(kernel)
    zsize = h["kernel_size"]
    dtb_info = None
    if z["is_zimage"]:
        if not z["appended_dtb"]:
            F.append(_f("ERROR", "no-appended-dtb", "zImage sem DTB anexado: o boota entrega o DTB VENDOR do U-Boot (sun8iw11p1), incompativel "
                        "com bindings mainline", "confirmado (boota) + confirmado (head.S usa DTB anexado)"))
        else:
            try:
                dtb_info = fdt_summary(z["appended_dtb"]["bytes"])
            except BootchainError as e:
                F.append(_f("ERROR", "bad-dtb", "DTB anexado invalido: %s" % e, "confirmado"))
        F.append(_f("INFO", "atag-fallback", "com ARM_ATAG_DTB_COMPAT o zImage ainda sonda ATAGs em RAM+0x100 (0x40000100); sem ATAG_CORE e inofensivo",
                    "confirmado (head.S 6.12)"))
    elif z.get("raw_image_hint"):
        F.append(_f("INFO", "raw-image", "Image ARM cru (estilo BSP 3.10): usa o DTB do U-Boot (vendor)", "confirmado"))
    else:
        F.append(_f("ERROR", "kernel-format", "kernel nao e zImage ARM nem Image cru reconhecido", "provavel"))
    if dtb_info:
        if not any(c in dtb_info["compatible"] for c in expect_dtb_compat):
            F.append(_f("ERROR", "dtb-compat", "compatible raiz %r nao contem %r" % (dtb_info["compatible"], expect_dtb_compat), "confirmado"))
        if not any(b <= DRAM_BASE and b + s >= DRAM_BASE + 0x40000000 for b, s in dtb_info["memory"]):
            F.append(_f("ERROR", "dtb-memory", "DTB sem /memory cobrindo ao menos 1 GiB a partir de 0x40000000: %r" % dtb_info["memory"],
                        "confirmado (o U-Boot NAO corrige o DTB anexado)"))
        elif not any(b == DRAM_BASE and s >= DRAM_SIZE for b, s in dtb_info["memory"]):
            F.append(_f("WARN", "dtb-memory-size", "DTB declara menos de 2 GiB: %r" % dtb_info["memory"], "provavel"))
        if not dtb_info["bootargs"]:
            F.append(_f("ERROR", "dtb-bootargs", "DTB anexado sem /chosen/bootargs: o fdt_chosen do U-Boot atua so no DTB dele; "
                        "cmdline do cabecalho/env NAO chega ao kernel", "confirmado (0x4a012d58 fdt_chosen sobre o fdt do U-Boot)"))
        if rs:
            if not dtb_info["initrd"]:
                F.append(_f("ERROR", "dtb-initrd", "ramdisk presente mas DTB sem linux,initrd-start/end (fdt_initrd do U-Boot atua no DTB dele)",
                            "confirmado"))
            elif dtb_info["initrd"] != (ra, ra + rs):
                F.append(_f("ERROR", "dtb-initrd-mismatch", "initrd do DTB %s != ramdisk_addr..+size (0x%x,0x%x)" %
                            (tuple(hex(x) for x in dtb_info["initrd"]), ra, ra + rs), "confirmado"))
    # --- mapa de memoria no momento da entrada do kernel -------------------------------------------------------------------
    est = footprint is None and parse_zimage(img[h["kernel_off"]:h["kernel_off"] + h["kernel_size"]])["is_zimage"]
    fp = footprint if footprint is not None else max(zsize * DEFAULT_FOOTPRINT_FACTOR, 8 << 20)
    if est:
        F.append(_f("WARN", "footprint-estimate", "pegada descomprimida estimada em %d B (use System.map _end-_text)" % fp, "nao verificado"))
    regions = {
        "uboot": (UBOOT_BASE, UBOOT_BASE + UBOOT_SPAN),
        "fdt_copy": (FDT_COPY_ADDR, FDT_COPY_ADDR + FDT_COPY_WINDOW),
        "kernel_load": (ka, ka + zsize),
        "ramdisk": (ra, ra + rs),
    }
    decomp = (ZRELADDR, ZRELADDR + fp)
    # destinos escritos pelo boota ENQUANTO o U-Boot corre: nao podem tocar U-Boot nem a copia do FDT
    for nm in ("kernel_load", "ramdisk"):
        for other in ("uboot", "fdt_copy"):
            if rs or nm != "ramdisk":
                if _overlap(regions[nm], regions[other]):
                    F.append(_f("ERROR", "overlap-" + nm + "-" + other, "%s %s sobrepoe %s %s" % (nm, _fmt(regions[nm]), other, _fmt(regions[other])),
                                "confirmado (enderecos) / provavel (janela do U-Boot)"))
    if rs and _overlap(regions["kernel_load"], regions["ramdisk"]):
        F.append(_f("ERROR", "overlap-kernel-ramdisk", "kernel_load sobrepoe ramdisk de destino", "confirmado"))
    # destino do kernel sobre a ORIGEM do ramdisk na imagem em RAM (so se o kernel nao fica no lugar)
    src_rd = (BOOT_LOAD_ADDR + h["ramdisk_off"], BOOT_LOAD_ADDR + h["ramdisk_off"] + rs)
    in_place = ka == BOOT_LOAD_ADDR + h["kernel_off"]
    if rs and not in_place and _overlap(regions["kernel_load"], src_rd):
        F.append(_f("ERROR", "kernel-dest-clobbers-ramdisk-src", "o destino do kernel %s apaga a origem do ramdisk %s antes da copia" %
                    (_fmt(regions["kernel_load"]), _fmt(src_rd)), "provavel (ordem kernel->ramdisk vista na desmontagem)"))
    # pos-salto: kernel descomprimido nao pode pisar o initramfs nem o FDT (U-Boot ja nao importa)
    if not z["is_zimage"]:
        decomp = regions["kernel_load"]            # Image cru: executa no lugar, nada e descomprimido
    if rs and _overlap(decomp, regions["ramdisk"]) and z["is_zimage"]:
        F.append(_f("ERROR", "decompress-clobbers-ramdisk", "kernel descomprimido %s cobre o ramdisk %s" % (_fmt(decomp), _fmt(regions["ramdisk"])),
                    "confirmado" if not est else "provavel (pegada estimada)"))
    if z["is_zimage"] and _overlap(decomp, regions["kernel_load"]):
        F.append(_f("WARN", "zimage-self-overlap", "zImage em %s sobrepoe o destino da descompressao %s: head.S relocaliza (wont_overwrite) mas nunca "
                    "foi exercitado na central" % (_fmt(regions["kernel_load"]), _fmt(decomp)), "provavel (fonte) / nao verificado (hardware)"))
    if _overlap(decomp, regions["fdt_copy"]):
        F.append(_f("INFO", "decompress-fdt", "descompressao alcanca a copia do FDT vendor (nao usada com DTB anexado)", "provavel"))
    if h["cmdline"]:
        F.append(_f("INFO", "hdr-cmdline", "cmdline do cabecalho e ignorada pelo kernel quando o DTB anexado define bootargs; o boota monta bootargs "
                    "a partir do env (nao verificado se le a do cabecalho)", "nao verificado"))
    errs = [x for x in F if x["severity"] == "ERROR"]
    return {"header": {k: v for k, v in h.items() if k != "id"}, "zimage": {k: v for k, v in z.items() if k != "appended_dtb"} |
            ({"appended_dtb_size": z["appended_dtb"]["size"]} if z.get("appended_dtb") else {}),
            "dtb": dtb_info, "regions": {k: _fmt(v) for k, v in regions.items()} | {"decompress_target": _fmt(decomp)},
            "findings": F, "ok": not errs}


def _fmt(r: tuple[int, int]) -> str:
    return "0x%08x-0x%08x" % r


def verify_env_for_bootimg(env: dict[str, Any]) -> list[dict[str, str]]:
    """Confere que o env original ainda e o fluxo assumido (leitura de `boot` em 0x40007800 + boota)."""
    F = []
    v = env["vars"]
    if not env["crc_ok"]:
        F.append(_f("ERROR", "env-crc", "CRC do env nao bate", "confirmado"))
    if v.get("boot_normal") != "sunxi_flash read 40007800 boot;boota 40007800":
        F.append(_f("WARN", "env-boot-normal", "boot_normal difere do esperado: %r" % v.get("boot_normal"), "confirmado"))
    if v.get("bootdelay") == "0":
        F.append(_f("INFO", "env-bootdelay", "bootdelay=0: sem janela de interrupcao por console; entrada por chave (recovery/fastboot key) ou GPIO", "confirmado"))
    return F


def main(argv: list[str] | None = None) -> int:
    import argparse
    import json
    p = argparse.ArgumentParser(prog="python -m toolkit.fwlib.bootchain", description=__doc__.split("\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    v = sub.add_parser("verify", help="verifica boot.img contra o U-Boot NWD (somente leitura)")
    v.add_argument("image")
    v.add_argument("--footprint", type=lambda x: int(x, 0), default=None, help="bytes de _end-_text do System.map")
    v.add_argument("--partition-size", type=lambda x: int(x, 0), default=BOOT_PARTITION_SIZE, help="boot=16 MiB (padrao), recovery=32 MiB")
    u = sub.add_parser("uboot", help="cabecalho de um item u-boot extraido do TOC1")
    u.add_argument("payload")
    e = sub.add_parser("env", help="env.img: CRC e variaveis")
    e.add_argument("image")
    a = p.parse_args(argv)
    if a.cmd == "verify":
        r = verify_bootimg(open(a.image, "rb").read(), footprint=a.footprint, partition_size=a.partition_size)
        r["dtb"] = r["dtb"] and {k: (list(v) if isinstance(v, tuple) else v) for k, v in r["dtb"].items()}
        print(json.dumps(r, indent=1, default=str))
        return 0 if r["ok"] else 2
    if a.cmd == "uboot":
        print(json.dumps(parse_uboot_header(open(a.payload, "rb").read()), indent=1))
    else:
        r = parse_env(open(a.image, "rb").read())
        print(json.dumps(r, indent=1))
    return 0


if __name__ == "__main__":
    import sys
    sys.exit(main())
