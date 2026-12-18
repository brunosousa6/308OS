#!/usr/bin/env bash
# Build da ROM 1.1.0 (perfil 1.1, derivado da 1.0.0: NENHUM binário de sistema muda nesta versão; a op gocsdk de 30 bytes é a MESMA da 1.0)
# = rom/build_09.sh --profile 1.1 --nativeexp-approved rom/rom09_nativeexp_approval.json (WSL).
# Uso (raiz do projeto, no WSL): bash rom/build_110.sh <receita 1.1.0.json>      [receita: rom/make_recipe_110.py --shell-apk <apk> --out <json>]
# Nada novo aqui: a guarda (rom/recipe_guard_09.py, perfil 1.1), o gocsdk de 30 bytes (herdado da 1.0) e o SHA do original ficam nas fontes únicas da 0.9.
# build_dir exigido: firmware/builds/308os-7.1-1.1.0-conectada*. Escreve só lá; o original é lido somente-leitura. Sem opções: o manifesto de aprovação é fixo.
set -euo pipefail
[ $# -eq 1 ] && [ "${1#-}" = "$1" ] || { echo "uso: bash rom/build_110.sh <receita.json>" >&2; exit 2; }
exec bash "$(dirname "$0")/build_09.sh" --profile 1.1 --nativeexp-approved rom/rom09_nativeexp_approval.json "$1"
