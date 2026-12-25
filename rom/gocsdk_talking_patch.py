"""Patch candidato EXPERIMENTAL: a protecao "em chamada, descarta dado do OBD" do gocsdk_xr829 deixa de derrubar o daemon.

Defeito da NWD em sub_6a138 (0x6a1e2..0x6a1f6): o formato
  "%s because cur talking(%), skip obd data %s"
recebe (funcao, estado, dados), mas "%)" nao consome argumento. O segundo %s le o estado (1 ou 2) como ponteiro e o
processo cai em strlen((char *) 2). A correcao troca 2 bytes do TEXTO, sem tocar codigo nem tamanho:
  0xdecd0: ")," (29 2c) -> "d)" (64 29)   =>   "talking(%d) skip obd data %s"
O daemon passa a fazer o que ja pretendia: registrar, descartar o dado e continuar vivo.

Aplica-se SOBRE o gocsdk com dual-pass (sha 13d84141...), o da ROM 1.0.0. Independente de gocsdk_hfp_patch.py (outra falha).
Classe de evidencia: experimental. hardware_field_proven=false. Nao e flash nem instalacao: so gera arquivos.
"""
import argparse, hashlib, json, sys

SCHEMA = "308os-bt-talking-patch/1"
BASE_DUALPASS_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"
FORMAT_OFF = 0xDECB8          # VA == offset de arquivo (1o PT_LOAD)
FORMAT_BEFORE = b"%s because cur talking(%), skip obd data %s\0"
FORMAT_AFTER = b"%s because cur talking(%d) skip obd data %s\0"
WINDOW_OFF = 0xDECD0
BEFORE, AFTER = b"),", b"d)"


def sha256(b):
    return hashlib.sha256(b).hexdigest()


def apply(data, base_sha=BASE_DUALPASS_SHA, off=FORMAT_OFF):
    """Retorna os bytes corrigidos. Recusa se o sha de entrada ou o formato original divergirem."""
    if base_sha and sha256(data) != base_sha:
        raise ValueError("entrada nao e o gocsdk dual-pass esperado (sha256 diverge)")
    end = off + len(FORMAT_BEFORE)
    if off < 0 or data[off:end] != FORMAT_BEFORE:
        raise ValueError("formato original nao encontrado no offset; recusado")
    return data[:off] + FORMAT_AFTER + data[end:]


def manifest(src, dst):
    return {
        "schema": SCHEMA,
        "evidence_class": "experimental",
        "hardware_field_proven": False,
        "input_sha256": sha256(src),
        "output_sha256": sha256(dst),
        "size_in": len(src), "size_out": len(dst),
        "windows": [{"offset": WINDOW_OFF, "offset_hex": "0x%x" % WINDOW_OFF, "length": len(BEFORE),
                     "before_hex": BEFORE.hex(), "after_hex": AFTER.hex()}],
        "description": "texto de log em sub_6a138: '%)' vira '%d)'; o dado do OBD em chamada e descartado sem SIGSEGV.",
        "rollback": "restaurar gocsdk_xr829 dual-pass sha " + BASE_DUALPASS_SHA,
    }


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--manifest")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args(argv)
    with open(a.input, "rb") as f:
        src = f.read()
    try:
        dst = apply(src)
    except ValueError as ex:
        print("RECUSADO:", ex, file=sys.stderr)
        return 2
    man = json.dumps(manifest(src, dst), indent=2)
    print(man)
    if a.dry_run:
        print("dry-run: nada escrito")
        return 0
    with open(a.output, "wb") as f:
        f.write(dst)
    with open(a.manifest or a.output + ".manifest.json", "w", encoding="utf8") as f:
        f.write(man)
    return 0


if __name__ == "__main__":
    sys.exit(main())
