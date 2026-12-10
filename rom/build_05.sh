#!/usr/bin/env bash
# Gera e confere a imagem da ROM 0.5 (WSL). Só escreve em firmware/builds/<nome>; o original é aberto só para leitura.
# Uso (na raiz do projeto, dentro do WSL): bash rom/build_05.sh <receita.json>
# Saída: imagem, .sha256, .manifest.json, inject.log, check_images.log e checks/ no build_dir da receita. Código 0 só com APROVAVEL=SIM.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
RECIPE="${1:?uso: $0 <receita.json>}"
mapfile -t V < <(python3 -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8")); i = d["image"]
print(i["build_dir"]); print(i["output"]); print(i["orig_manifest"])' "$RECIPE")
DIR="${V[0]}"; OUT="$DIR/${V[1]}"; ORIG="$(dirname "${V[2]}")/system.img"
case "$DIR" in firmware/builds/308os-7.1-0.5-*) ;; *) echo "build_dir recusado: $DIR" >&2; exit 2;; esac
[ ! -e "$OUT" ] || { echo "$OUT já existe: não sobrescrevo" >&2; exit 3; }
mkdir -p "$DIR"
RC=0; bash rom/inject.sh "$RECIPE" "$ORIG" "$OUT" "$ROOT" > "$DIR/inject.log" 2>&1 || RC=$?
echo "exit=$RC" >> "$DIR/inject.log"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/inject.log" >&2; exit "$RC"; }
RC=0; CONTENT_TMPDIR="${CONTENT_TMPDIR:-/var/tmp}" bash rom/check_images.sh "$ORIG" "$OUT" "$DIR/checks" --recipe "$RECIPE" > "$DIR/check_images.log" 2>&1 || RC=$?
echo "exit=$RC" >> "$DIR/check_images.log"
cat "$DIR/checks/SUMMARY.txt"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/check_images.log" >&2; exit "$RC"; }
grep -q '^APROVAVEL=SIM' "$DIR/checks/SUMMARY.txt" || { echo "imagem não aprovável" >&2; exit 6; }
cat "$OUT.sha256"
