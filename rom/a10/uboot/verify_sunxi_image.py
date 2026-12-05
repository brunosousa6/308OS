#!/usr/bin/env python3
"""Verificacao OFFLINE de uma imagem U-Boot sunxi (u-boot-sunxi-with-spl.bin).

Somente leitura. Nao grava nada, nao acessa dispositivo. Confere:
  * cabecalho eGON.BT0 (offset 4), checksum BROM (stamp 0x5F0A6C39), tamanho;
  * assinatura "SPL" + versao do cabecalho (struct boot_file_head, include/sunxi_image.h);
  * u-boot.img (cabecalho legado uImage, magic 0x27051956, CRCs, load/entry) embutido em
    CONFIG_SPL_PAD_TO (padrao sunxi = 0x8000 = 32 KiB), comparado a CONFIG_TEXT_BASE;
  * tamanho do SPL contra o limite de SRAM (CONFIG_SPL_MAX_SIZE).
Saida: linhas "OK ..." / "FALHA ...". Codigo de saida != 0 se algo falhar.
"""
import argparse
import struct
import sys
import zlib

STAMP = 0x5F0A6C39
UIMAGE_MAGIC = 0x27051956


def parse_config(path):
    cfg = {}
    if not path:
        return cfg
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f:
            line = line.strip()
            if line.startswith("CONFIG_") and "=" in line:
                k, v = line.split("=", 1)
                cfg[k] = v.strip('"')
    return cfg


def to_int(v, default=None):
    try:
        return int(v, 0)
    except (TypeError, ValueError):
        return default


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("image")
    ap.add_argument("--config")
    ap.add_argument("--spl", help="spl/sunxi-spl.bin (so o SPL, com cabecalho eGON)")
    ap.add_argument("--spl-raw", help="spl/u-boot-spl.bin (SPL sem cabecalho/padding eGON)")
    ap.add_argument("--uboot-img", help="u-boot.img (uImage legado)")
    a = ap.parse_args()

    cfg = parse_config(a.config)
    data = open(a.image, "rb").read()
    bad = 0

    def ok(msg):
        print("OK    " + msg)

    def fail(msg):
        nonlocal bad
        bad += 1
        print("FALHA " + msg)

    print("arquivo=%s tamanho=%d" % (a.image, len(data)))

    # --- cabecalho eGON ---------------------------------------------------
    b_insn, = struct.unpack_from("<I", data, 0)
    magic = data[4:12]
    check_sum, length, pub_head_size = struct.unpack_from("<III", data, 12)
    sig = data[20:24]
    if magic == b"eGON.BT0":
        ok("magic eGON.BT0 no offset 4")
    else:
        fail("magic em offset 4 = %r (esperado b'eGON.BT0')" % magic)
    # instrucao de salto ARM: 0xEA?????? = B <cond=always>
    if (b_insn >> 24) == 0xEA:
        ok("instrucao inicial 0x%08x e um branch ARM incondicional" % b_insn)
    else:
        fail("instrucao inicial 0x%08x nao e 'b' (0xEA......)" % b_insn)
    ok("length(cabecalho)=%d (0x%x)" % (length, length))
    if sig == b"SPL\x00" or sig[:3] == b"SPL":
        ok("assinatura SPL, versao de cabecalho major.minor = %d.%d" % (
            sig[3] >> 5, sig[3] & 0x1f))
    else:
        print("INFO  sem assinatura 'SPL' (pub_head_size=0x%x)" % pub_head_size)
    if length % 4 or length > len(data) or length < 64:
        fail("length invalido: %d (arquivo %d)" % (length, len(data)))
    else:
        words = list(struct.unpack_from("<%dI" % (length // 4), data, 0))
        words[3] = STAMP                       # campo check_sum = stamp antes da soma
        calc = sum(words) & 0xFFFFFFFF
        if calc == check_sum:
            ok("checksum BROM 0x%08x confere (stamp 0x%08X)" % (check_sum, STAMP))
        else:
            fail("checksum no cabecalho 0x%08x != recalculado 0x%08x" % (check_sum, calc))

    # campos adicionais do cabecalho (informativos)
    try:
        fel_script, fel_env, dt_off, dram_size, boot_media = struct.unpack_from("<IIIII", data, 24 + 0)
        print("INFO  fel_script=0x%x fel_uEnv=0x%x dt_name_offset=0x%x dram_size=0x%x boot_media=0x%x" % (
            fel_script, fel_env, dt_off, dram_size, boot_media))
    except struct.error:
        pass

    max_size = to_int(cfg.get("CONFIG_SPL_MAX_SIZE"))
    if max_size and a.spl_raw:
        import os
        raw = os.path.getsize(a.spl_raw)
        (ok if raw <= max_size else fail)(
            "SPL bruto %d bytes <= CONFIG_SPL_MAX_SIZE %d (eGON preenchido ate %d)" % (raw, max_size, length))
    elif max_size:
        print("INFO  CONFIG_SPL_MAX_SIZE=%d (passe --spl-raw para conferir)" % max_size)
    sram = to_int(cfg.get("CONFIG_SUNXI_SRAM_ADDRESS"))
    spl_text = to_int(cfg.get("CONFIG_SPL_TEXT_BASE"))
    if sram is not None:
        print("INFO  SRAM de carga do SPL (BROM): 0x%x; CONFIG_SPL_TEXT_BASE=%s" % (
            sram, hex(spl_text) if spl_text is not None else "?"))

    # --- u-boot.img dentro do pad ------------------------------------------
    # sunxi: binman posiciona o u-boot.img em 0x8000 (32 KiB) mesmo com SPL_PAD_TO=0
    pad = to_int(cfg.get("CONFIG_SPL_PAD_TO")) or 0x8000
    text_base = to_int(cfg.get("CONFIG_TEXT_BASE"))
    if text_base is None:
        text_base = to_int(cfg.get("CONFIG_SYS_TEXT_BASE"))
    print("INFO  CONFIG_SPL_PAD_TO=0x%x CONFIG_TEXT_BASE=%s" % (
        pad, hex(text_base) if text_base is not None else "?"))
    if length > pad:
        fail("SPL (%d) maior que o pad 0x%x" % (length, pad))
    if len(data) > pad + 64:
        hdr = data[pad:pad + 64]
        m, hcrc, ts, size, load, ep, dcrc = struct.unpack(">IIIIIII", hdr[:28])
        os_, arch, typ, comp = hdr[28], hdr[29], hdr[30], hdr[31]
        name = hdr[32:64].split(b"\0")[0].decode("ascii", "replace")
        if m == UIMAGE_MAGIC:
            ok("uImage legado em 0x%x: nome=%r tamanho=%d load=0x%x entry=0x%x" % (
                pad, name, size, load, ep))
            h = bytearray(hdr)
            h[4:8] = b"\0\0\0\0"
            (ok if (zlib.crc32(bytes(h)) & 0xFFFFFFFF) == hcrc else fail)("CRC32 do cabecalho uImage")
            payload = data[pad + 64:pad + 64 + size]
            (ok if (len(payload) == size and (zlib.crc32(payload) & 0xFFFFFFFF) == dcrc) else fail)(
                "CRC32 dos dados (%d bytes) do uImage" % size)
            if text_base is not None:
                (ok if load == text_base else fail)(
                    "endereco de carga 0x%x vs CONFIG_TEXT_BASE 0x%x" % (load, text_base))
                (ok if ep == text_base else fail)(
                    "entry 0x%x vs CONFIG_TEXT_BASE 0x%x" % (ep, text_base))
        else:
            fail("sem uImage legado em 0x%x (magic 0x%08x); pode ser FIT" % (pad, m))
    else:
        fail("imagem sem payload apos o pad 0x%x" % pad)

    # --- artefatos auxiliares ----------------------------------------------
    if a.spl:
        spl = open(a.spl, "rb").read()
        if spl[:len(data[:length])] == data[:length]:
            ok("%s == primeiros %d bytes da imagem combinada" % (a.spl, length))
        else:
            print("INFO  %s difere do prefixo da imagem combinada (tamanho %d)" % (a.spl, len(spl)))
    if a.uboot_img:
        ub = open(a.uboot_img, "rb").read()
        end = pad + len(ub)
        (ok if data[pad:end] == ub else fail)("u-boot.img (%d bytes) identico ao trecho em 0x%x" % (len(ub), pad))

    print("RESULTADO: %s" % ("FALHAS=%d" % bad if bad else "todas as verificacoes passaram"))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
