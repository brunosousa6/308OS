#!/usr/bin/env bash
# Build da ROM 1.0.0 (perfil nativeexp-derivado) = rom/build_09.sh --profile 1.0 --nativeexp-approved rom/rom09_nativeexp_approval.json (WSL).
# Uso (raiz do projeto, no WSL): bash rom/build_100.sh <receita 1.0.0.json>      [receita: rom/make_recipe_100.py --shell-apk <apk> --out <json>]
# Nada novo aqui: a guarda (rom/recipe_guard_09.py, perfil 1.0), o gocsdk de 30 bytes e o SHA do original ficam nas fontes unicas da 0.9.
# build_dir exigido: firmware/builds/308os-7.1-1.0.0-native*. Escreve so la; o original e lido somente-leitura. Sem opcoes: o manifesto de aprovacao e fixo.
set -euo pipefail
[ $# -eq 1 ] && [ "${1#-}" = "$1" ] || { echo "uso: bash rom/build_100.sh <receita.json>" >&2; exit 2; }
exec bash "$(dirname "$0")/build_09.sh" --profile 1.0 --nativeexp-approved rom/rom09_nativeexp_approval.json "$1"
