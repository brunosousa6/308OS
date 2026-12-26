#!/usr/bin/env python3
"""Staging da ROM 1.1.0 = rom/ota/stage_09.py com o perfil 1.1 (pasta 308OS_STAGING/ROM_110_CONECTADA). OFFLINE; nunca detecta/escolhe pendrive.

  python rom/ota/stage_110.py build  --build-dir firmware/builds/308os-7.1-1.1.0-conectada [--out <pasta local>] [--doc <arquivo>]
  python rom/ota/stage_110.py verify --dir <pasta ROM_110_CONECTADA>
  python rom/ota/stage_110.py copy   --dir <pasta ROM_110_CONECTADA no PC> --dest <destino explicito>\\308OS_STAGING\\ROM_110_CONECTADA

`build` fixa --profile 1.1 e --nativeexp-approved rom/rom110_talking_approval.json (nao ha como omitir); sem --out usa firmware/builds/usb_ROM_110.
Gera 1_TESTE_nao_grava_1.1.0.zip, 2_INSTALAR_rom_1.1.0.zip, 3_RESTAURAR_original.zip (regrava o ORIGINAL ed8562d8...), MANIFEST_RELEASE.json
e SHA256SUMS.txt. O daemon esperado na imagem NAO mora aqui: vem da receita, validada pela guarda/provenance (rom/recipe_guard_09.py).
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import stage_09  # noqa: E402

APPROVAL = "rom/rom110_talking_approval.json"
OUT = "firmware/builds/usb_ROM_110"


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    if argv and argv[0] == "build":
        flags = [x.split("=", 1)[0] for x in argv]
        if "--profile" in flags or "--nativeexp-approved" in flags:
            raise SystemExit("stage_110 build: --profile/--nativeexp-approved sao fixos; nao informe")
        if "--out" not in flags:
            argv += ["--out", OUT]
        argv += ["--profile", "1.1", "--nativeexp-approved", APPROVAL]   # no argparse o ultimo vence (inclusive contra abreviacoes)
    return stage_09.main(argv)


if __name__ == "__main__":
    sys.exit(main())
