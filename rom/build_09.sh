#!/usr/bin/env bash
# Gera e confere a imagem da ROM 0.9 (WSL). Só escreve em firmware/builds/<nome>; o original é aberto só para leitura.
# Uso (na raiz do projeto, dentro do WSL): bash rom/build_09.sh <receita.json>
# Saída: imagem, .sha256, .manifest.json, inject.log, check_images.log, recipe.json (cópia da receita) e checks/ no build_dir. Código 0 só com APROVAVEL=SIM.
# Recusas (antes de escrever qualquer coisa): variante lab (lab_only/install=false/nome lab) = exit 4; receita fora da guarda 0.9
# (rom/recipe_guard_09.py: base errada, vc<50, remove_app, alvo fora da allowlist) = exit 4; build_dir fora de 308os-7.1-0.9-* = exit 2.
# A op replace_system_binary (variante native) NUNCA é aplicada aqui: INJECT_ENABLE_REPLACE_BINARY é desligada abaixo e o inject.sh sai com exit 3
# até existir ADR que autorize escrita de binário de sistema.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
RECIPE="${1:?uso: $0 <receita.json>}"
unset INJECT_ENABLE_REPLACE_BINARY INJECT_OPTIONAL
mapfile -t V < <(python3 -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8")); i = d["image"]
print(i["build_dir"]); print(i["output"]); print(i["orig_manifest"])' "$RECIPE")
DIR="${V[0]}"; OUT="$DIR/${V[1]}"; ORIG="$(dirname "${V[2]}")/system.img"
RC=0; python3 rom/recipe_guard_09.py check "$RECIPE" build || RC=$?
[ "$RC" = 0 ] || { echo "receita recusada pela guarda 0.9 (lab, base, vc, remove_app, alvo): $RECIPE" >&2; exit "$RC"; }
case "$DIR" in *lab*) echo "variante lab nunca constrói: $DIR" >&2; exit 4;; esac
case "$DIR" in firmware/builds/308os-7.1-0.9-*) ;; *) echo "build_dir recusado: $DIR" >&2; exit 2;; esac
[ ! -e "$OUT" ] || { echo "$OUT já existe: não sobrescrevo" >&2; exit 3; }
mkdir -p "$DIR"
if [ -e "$DIR/recipe.json" ]; then cmp -s "$RECIPE" "$DIR/recipe.json" || { echo "$DIR/recipe.json existe e difere da receita: não sobrescrevo" >&2; exit 3; }
else cp "$RECIPE" "$DIR/recipe.json"; fi
RC=0; bash rom/inject.sh "$RECIPE" "$ORIG" "$OUT" "$ROOT" > "$DIR/inject.log" 2>&1 || RC=$?
echo "exit=$RC" >> "$DIR/inject.log"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/inject.log" >&2; exit "$RC"; }
RC=0; CONTENT_TMPDIR="${CONTENT_TMPDIR:-/var/tmp}" bash rom/check_images.sh "$ORIG" "$OUT" "$DIR/checks" --recipe "$RECIPE" > "$DIR/check_images.log" 2>&1 || RC=$?
echo "exit=$RC" >> "$DIR/check_images.log"
cat "$DIR/checks/SUMMARY.txt"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/check_images.log" >&2; exit "$RC"; }
grep -q '^APROVAVEL=SIM' "$DIR/checks/SUMMARY.txt" || { echo "imagem não aprovável" >&2; exit 6; }
cat "$OUT.sha256"
