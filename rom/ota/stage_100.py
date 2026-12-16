#!/usr/bin/env python3
"""Staging da ROM 1.0.0 = rom/ota/stage_09.py com o perfil 1.0 (pasta 308OS_STAGING/ROM_100_NATIVE). OFFLINE; nunca detecta/escolhe pendrive.

  python rom/ota/stage_100.py build  --build-dir firmware/builds/308os-7.1-1.0.0-native --out <pasta local> [--doc <arquivo>]
  python rom/ota/stage_100.py verify --dir <pasta ROM_100_NATIVE>
  python rom/ota/stage_100.py copy   --dir <pasta ROM_100_NATIVE no PC> --dest <destino explicito>\\308OS_STAGING\\ROM_100_NATIVE

`build` fixa --profile 1.0 e --nativeexp-approved rom/rom09_nativeexp_approval.json (nao ha como omitir). Gera 1_TESTE_nao_grava_1.0.0.zip,
2_INSTALAR_rom_1.0.0.zip, 3_RESTAURAR_original.zip (regrava o ORIGINAL ed8562d8...), MANIFEST_RELEASE.json e SHA256SUMS.txt.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import stage_09  # noqa: E402

APPROVAL = "rom/rom09_nativeexp_approval.json"


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    if argv and argv[0] == "build":
        if any(x in ("--profile", "--nativeexp-approved") for x in argv):
            raise SystemExit("stage_100 build: --profile/--nativeexp-approved sao fixos; nao informe")
        argv += ["--profile", "1.0", "--nativeexp-approved", APPROVAL]
    return stage_09.main(argv)


if __name__ == "__main__":
    sys.exit(main())
