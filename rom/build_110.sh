#!/usr/bin/env bash
# Build da ROM 1.1.0 (perfil 1.1, derivado da 1.0.0). O gocsdk_xr829 muda em relação à 1.0: 30 bytes (os da 1.0) + 2 bytes de texto de log
# (rom/gocsdk_talking_patch.py, ADR-031; experimento, não provado em hardware).
# = rom/build_09.sh --profile 1.1 --nativeexp-approved rom/rom110_talking_approval.json (WSL).
# Uso (raiz do projeto, no WSL): bash rom/build_110.sh <receita 1.1.0.json>      [receita: rom/make_recipe_110.py --shell-apk <apk> --out <json>]
# A guarda (rom/recipe_guard_09.py, perfil 1.1), a aprovação/hashes/janelas (rom/nativeexp_approval.py) e o SHA do original ficam em fontes únicas.
# build_dir exigido: firmware/builds/308os-7.1-1.1.0-conectada*. Escreve só lá; o original é lido somente-leitura. Sem opções: o manifesto de aprovação é fixo.
set -euo pipefail
[ $# -eq 1 ] && [ "${1#-}" = "$1" ] || { echo "uso: bash rom/build_110.sh <receita.json>" >&2; exit 2; }
exec bash "$(dirname "$0")/build_09.sh" --profile 1.1 --nativeexp-approved rom/rom110_talking_approval.json "$1"
