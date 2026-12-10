#!/usr/bin/env bash
# Controle negativo da ROM 0.7 (WSL): troca 1 byte de UM arquivo NWD dentro da imagem DESCARTÁVEL, sem mudar tamanho, data ou inode,
# e exige que check_images.sh reprove. Só aceita build *-dryrun; nunca toca na candidata nem no original.
# Uso: bash rom/negative_control_07.sh <receita da imagem dryrun>
set -euo pipefail
cd "$(dirname "$0")/.."
RECIPE="${1:?uso: $0 <receita.json>}"
mapfile -t V < <(python3 -c '
import json, sys
i = json.load(open(sys.argv[1], encoding="utf-8"))["image"]
print(i["build_dir"]); print(i["output"]); print(i["orig_manifest"])' "$RECIPE")
DIR="${V[0]}"; IMG="$DIR/${V[1]}"; ORIG="$(dirname "${V[2]}")/system.img"
case "$DIR" in firmware/builds/308os-7.1-0.7-dryrun) ;; *) echo "recusado: só a imagem descartável ($DIR)" >&2; exit 2;; esac
[ -f "$IMG" ] || { echo "sem $IMG" >&2; exit 2; }
ALVO="${ALVO:-/etc/hosts}"
BLK="$(debugfs -R "blocks $ALVO" "$IMG" 2>/dev/null | awk '{print $1}')"
[[ "$BLK" =~ ^[0-9]+$ ]] || { echo "bloco de $ALVO não encontrado" >&2; exit 2; }
python3 - "$IMG" "$BLK" <<'PY'
import sys
with open(sys.argv[1], "r+b") as f:
    f.seek(int(sys.argv[2]) * 4096)
    b = f.read(1)
    f.seek(-1, 1)
    f.write(bytes([b[0] ^ 1]))
print(f"mutado: bloco {sys.argv[2]}, byte 0: {b[0]:#x} -> {b[0] ^ 1:#x}")
PY
RC=0; CONTENT_TMPDIR="${CONTENT_TMPDIR:-/var/tmp}" bash rom/check_images.sh "$ORIG" "$IMG" "$DIR/checks_negativo" --recipe "$RECIPE" > "$DIR/negativo.log" 2>&1 || RC=$?
cat "$DIR/checks_negativo/SUMMARY.txt"
cat "$DIR/checks_negativo/ALLOWLIST_VIOLATIONS.txt" 2>/dev/null || true
[ "$RC" = 6 ] && grep -q '^APROVAVEL=NAO' "$DIR/checks_negativo/SUMMARY.txt" || { echo "FALHA: o verificador NÃO reprovou a mutação (exit $RC)" >&2; exit 1; }
echo "CONTROLE NEGATIVO OK: mutação em $ALVO reprovada (exit 6)"
