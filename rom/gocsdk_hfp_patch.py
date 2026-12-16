"""Patch candidato EXPERIMENTAL: hfstate=1 no handler HFP nao encerra o daemon gocsdk_xr829.

Aplica-se SOBRE o gocsdk ja com dual-pass (sha 13d84141...). Nao toca a janela do dual-pass
(0x104f6..0x10513). Uma unica instrucao Thumb-2 de 4 bytes em 0x5e56a:
  antes : bl  0x50a54      (f2f7 73fa)  -> caminho de saida: sub_50a54/sub_50308/sub_1020c + exit(0)
  depois: b.w 0x5e53e      (ffxx ...)   -> epilogo do handler (add sp,#0x10 ; pop {r4-r8,pc})
Os dois logs do erro (hfstate / ExitProcess) continuam sendo emitidos. Nenhum socket e fechado.
Classe de evidencia: experimental. hardware_field_proven=false. Nao e flash nem instalacao: so gera arquivos.
"""
import argparse, hashlib, json, os, sys

SCHEMA = "308os-bt-hfp-patch/1"
BASE_DUALPASS_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"
WINDOW_OFF = 0x5E56A          # VA == offset de arquivo (1o PT_LOAD)
WINDOW_LEN = 4
BEFORE = bytes.fromhex("f2f773fa")   # bl #0x50a54
TARGET_VA = 0x5E53E                  # epilogo do handler


def encode_bw(src, dst):
    """Thumb-2 B.W (T4)."""
    off = dst - (src + 4)
    if off % 2 or not -(1 << 24) <= off < (1 << 24):
        raise ValueError("offset invalido")
    u = off & 0x1FFFFFF
    s = (u >> 24) & 1
    i1 = (u >> 23) & 1
    i2 = (u >> 22) & 1
    imm10 = (u >> 12) & 0x3FF
    imm11 = (u >> 1) & 0x7FF
    j1 = (~(i1 ^ s)) & 1
    j2 = (~(i2 ^ s)) & 1
    hw1 = 0xF000 | (s << 10) | imm10
    hw2 = 0x9000 | (j1 << 13) | (j2 << 11) | imm11
    return hw1.to_bytes(2, "little") + hw2.to_bytes(2, "little")


AFTER = encode_bw(WINDOW_OFF, TARGET_VA)


def sha256(b):
    return hashlib.sha256(b).hexdigest()


def apply(data, base_sha=BASE_DUALPASS_SHA, off=WINDOW_OFF, before=BEFORE, after=AFTER):
    """Retorna bytes patchados. Recusa se sha de entrada ou janela divergirem."""
    if base_sha and sha256(data) != base_sha:
        raise ValueError("entrada nao e o gocsdk dual-pass esperado (sha256 diverge)")
    if len(after) != len(before):
        raise ValueError("janela before/after com tamanhos diferentes")
    if off < 0 or off + len(before) > len(data):
        raise ValueError("janela fora do arquivo")
    if data[off:off + len(before)] != before:
        raise ValueError("bytes originais da janela divergem; recusado")
    out = bytearray(data)
    out[off:off + len(after)] = after
    return bytes(out)


def manifest(src, dst, off=WINDOW_OFF, before=BEFORE, after=AFTER):
    return {
        "schema": SCHEMA,
        "evidence_class": "experimental",
        "hardware_field_proven": False,
        "input_sha256": sha256(src),
        "output_sha256": sha256(dst),
        "size_in": len(src), "size_out": len(dst),
        "windows": [{"offset": off, "offset_hex": "0x%x" % off, "length": len(before),
                     "before_hex": before.hex(), "after_hex": after.hex()}],
        "description": "hfstate=1 no handler HFP (sub_5e4e4): em vez de sub_50a54+sub_1020c+exit(0), "
                       "b.w para o epilogo em 0x5e53e; daemon continua vivo, SPP/A2DP preservados.",
        "rollback": "restaurar gocsdk_xr829 dual-pass sha " + BASE_DUALPASS_SHA,
    }


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--manifest")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args(argv)
    src = open(a.input, "rb").read()
    try:
        dst = apply(src)
    except ValueError as ex:
        print("RECUSADO:", ex, file=sys.stderr)
        return 2
    man = manifest(src, dst)
    print(json.dumps(man, indent=2))
    if a.dry_run:
        print("dry-run: nada escrito")
        return 0
    open(a.output, "wb").write(dst)
    open(a.manifest or a.output + ".manifest.json", "w", encoding="utf8").write(json.dumps(man, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
