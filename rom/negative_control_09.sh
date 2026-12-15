#!/usr/bin/env bash
# Controle negativo da ROM 0.9 (WSL). Três partes; todas têm de abortar/reprovar:
#  A) PLANO (sem imagem): python3 rom/recipe_guard_09.py negative = hash de base errado, arquivo fora da allowlist em system/bin, ELF x86/ARM64,
#     remover com.nwd.audioset via receita, alvo boot/recovery/env/carconfig, native sem manifesto / BT_PATCH_PROVEN=0, lab em build e em staging.
#  B) SCRIPT: rom/build_09.sh recusa receita lab e receita com base errada (exit 4) sem criar pasta; e a receita nativeexp versionada, se existir,
#     sem --nativeexp-approved (exit 4, nada criado).
#  C) IMAGEM: troca 1 byte de UM arquivo NWD dentro da imagem DESCARTÁVEL (*-dryrun), sem mudar tamanho, data ou inode, e exige que
#     check_images.sh reprove (exit 6, APROVAVEL=NAO). Só aceita build 308os-7.1-0.9-dryrun; nunca toca na candidata nem no original.
# Uso: bash rom/negative_control_09.sh <receita da imagem dryrun>     (PLAN_ONLY=1 roda só A e B, sem imagem; NÃO conta como controle completo)
set -euo pipefail
cd "$(dirname "$0")/.."
RECIPE="${1:?uso: $0 <receita.json>}"
python3 rom/recipe_guard_09.py negative
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
python3 - "$RECIPE" "$T" <<'PY'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
lab = json.loads(json.dumps(d)); lab.update({"name": "308os-7.1-0.9-lab", "lab_only": True, "install": False})
lab["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-lab"
json.dump(lab, open(sys.argv[2] + "/lab.json", "w"))
bad = json.loads(json.dumps(d)); bad["image"]["orig_sha256"] = "00" * 32; bad["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-negbase"
json.dump(bad, open(sys.argv[2] + "/base_errada.json", "w"))
PY
for R in lab base_errada; do
  RC=0; bash rom/build_09.sh "$T/$R.json" >/dev/null 2>&1 || RC=$?
  [ "$RC" = 4 ] || { echo "FALHA: build_09.sh NÃO recusou a receita $R (exit $RC, esperado 4)" >&2; exit 1; }
done
[ ! -e firmware/builds/308os-7.1-0.9-lab ] && [ ! -e firmware/builds/308os-7.1-0.9-negbase ] || { echo "FALHA: pasta criada por receita recusada" >&2; exit 1; }
echo "build_09.sh recusou lab e base errada (exit 4), sem criar pasta"
if [ -f rom/308os-7.1-0.9-nativeexp.json ]; then
  B0="$(ls firmware/builds 2>/dev/null | sort || true)"
  RC=0; bash rom/build_09.sh rom/308os-7.1-0.9-nativeexp.json >/dev/null 2>&1 || RC=$?
  [ "$RC" = 4 ] || { echo "FALHA: build_09.sh NÃO recusou a receita nativeexp sem --nativeexp-approved (exit $RC, esperado 4)" >&2; exit 1; }
  [ "$B0" = "$(ls firmware/builds 2>/dev/null | sort || true)" ] || { echo "FALHA: pasta criada por receita nativeexp recusada" >&2; exit 1; }
  echo "build_09.sh recusou a receita nativeexp sem --nativeexp-approved (exit 4), sem criar pasta"
fi
[ "${PLAN_ONLY:-0}" != 1 ] || { echo "PLAN_ONLY=1: partes A e B OK; controle de IMAGEM (C) NÃO executado" ; exit 0; }
mapfile -t V < <(python3 -c '
import json, sys
i = json.load(open(sys.argv[1], encoding="utf-8"))["image"]
print(i["build_dir"]); print(i["output"]); print(i["orig_manifest"])' "$RECIPE")
DIR="${V[0]}"; IMG="$DIR/${V[1]}"; ORIG="$(dirname "${V[2]}")/system.img"
case "$DIR" in firmware/builds/308os-7.1-0.9-dryrun) ;; *) echo "recusado: só a imagem descartável ($DIR)" >&2; exit 2;; esac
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
