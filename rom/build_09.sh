#!/usr/bin/env bash
# Gera e confere a imagem da ROM 0.9 (WSL). Só escreve em firmware/builds/<nome>; o original é aberto só para leitura.
# Uso (na raiz do projeto, dentro do WSL): bash rom/build_09.sh <receita.json>
#      variante nativeexp (EXPERIMENTO autorizado; ARM_EMULATED; NÃO é prova de campo): bash rom/build_09.sh --nativeexp-approved rom/rom09_nativeexp_approval.json <receita nativeexp>
#      perfil 1.0.0 (nativeexp-derivado): via rom/build_100.sh (= --profile 1.0 --nativeexp-approved ...). perfil 1.1.0 (derivado da 1.0.0; o gocsdk_xr829
#      muda: 30 B + 2 B, ADR-031): via rom/build_110.sh (= --profile 1.1 --nativeexp-approved rom/rom110_talking_approval.json). Sem --profile o comportamento é o da 0.9, inalterado.
#      A opção é a ÚNICA forma de construir nativeexp; sem ela a receita nativeexp é recusada (exit 4) e nenhuma variável de ambiente a habilita.
# Saída: imagem, .sha256, .manifest.json, inject.log, check_images.log, recipe.json (cópia da receita), checks/ e provenance.json no build_dir
# (provenance.json: sha da receita, variante, sha da imagem e sha do gocsdk_xr829 lido por debugfs DENTRO da imagem; o stage_09 o exige). Código 0 só com APROVAVEL=SIM.
# Recusas (antes de escrever qualquer coisa): variante lab (lab_only/install=false/nome lab) = exit 4; receita fora da guarda 0.9
# (rom/recipe_guard_09.py: base errada, vc<50, remove_app, alvo fora da allowlist) = exit 4; build_dir diferente de firmware/builds/<308os-7.1-0.9-nome> (com '..', absoluto, fora de firmware/builds) = exit 4 (guarda) ou 2 (realpath), antes de qualquer mkdir/cp.
# A op replace_system_binary (variante native) NUNCA é aplicada aqui: INJECT_ENABLE_REPLACE_BINARY é desligada abaixo e o inject.sh sai com exit 3
# até existir ADR que autorize escrita de binário de sistema. Só a variante nativeexp (opção explícita acima, manifesto validado) a aplica, na CÓPIA da imagem.
set -euo pipefail
# RAM: no WSL /tmp é tmpfs (RAM do VM). Temporários do inject/fsck vão para disco (/var/tmp), como o CONTENT_TMPDIR do check_images.
export TMPDIR="${TMPDIR:-/var/tmp}"
# o ambiente do chamador nunca muda o destino, a medição do APK, o modo seco nem liga a op de binário (P2-5)
unset INJECT_OUT_ROOT INJECT_APK_MEASURE DRY_RUN INJECT_ENABLE_REPLACE_BINARY INJECT_OPTIONAL
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
NX_MANIFEST=""; RECIPE=""; PROFILE="0.9"
while [ $# -gt 0 ]; do
  case "$1" in
    --nativeexp-approved) [ $# -ge 2 ] || { echo "uso: --nativeexp-approved <manifesto>" >&2; exit 2; }; NX_MANIFEST="$2"; shift 2;;
    --profile) [ $# -ge 2 ] || { echo "uso: --profile <0.9|1.0|1.1>" >&2; exit 2; }; PROFILE="$2"; shift 2;;
    -h|--help) sed -n '2,12p' "$0"; exit 0;;
    -*) echo "opção desconhecida: $1" >&2; exit 2;;
    *) [ -z "$RECIPE" ] || { echo "uso: $0 [--nativeexp-approved <manifesto>] <receita.json>" >&2; exit 2; }; RECIPE="$1"; shift;;
  esac
done
[ -n "$RECIPE" ] || { echo "uso: $0 [--nativeexp-approved <manifesto>] <receita.json>" >&2; exit 2; }
mapfile -t V < <(python3 -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8")); i = d["image"]
print(i["build_dir"]); print(i["output"]); print(i["orig_manifest"])' "$RECIPE" | tr -d '\r')
DIR="${V[0]}"; OUT="$DIR/${V[1]}"; ORIG="$(dirname "${V[2]}")/system.img"
RC=0
case "$PROFILE" in 0.9) PFX="firmware/builds/308os-7.1-0.9-"; PARGS=();; 1.0) PFX="firmware/builds/308os-7.1-1.0.0-"; PARGS=(--profile 1.0);; 1.1) PFX="firmware/builds/308os-7.1-1.1.0-"; PARGS=(--profile 1.1);; *) echo "perfil desconhecido: $PROFILE" >&2; exit 2;; esac
if [ "$PROFILE" != 0.9 ] && [ -z "$NX_MANIFEST" ]; then echo "perfil $PROFILE exige --nativeexp-approved <manifesto>" >&2; exit 4; fi
if [ -n "$NX_MANIFEST" ]; then python3 rom/recipe_guard_09.py check "$RECIPE" build_nativeexp "$NX_MANIFEST" ${PARGS[@]+"${PARGS[@]}"} || RC=$?
else python3 rom/recipe_guard_09.py check "$RECIPE" build || RC=$?; fi
[ "$RC" = 0 ] || { echo "receita recusada pela guarda 0.9 (lab, base, vc, remove_app, alvo): $RECIPE" >&2; exit "$RC"; }
case "$DIR" in *lab*) echo "variante lab nunca constrói: $DIR" >&2; exit 4;; esac
case "$DIR" in "$PFX"*) ;; *) echo "build_dir recusado: $DIR" >&2; exit 2;; esac
# P2-5: sem '..', sem caminho absoluto/barra invertida, exatamente firmware/builds/<nome> (realpath -m + prefixo), output = nome puro; tudo ANTES de mkdir/cp
case "$DIR" in /*|*..*|*\\*) echo "build_dir recusado (absoluto/'..'/barra invertida): $DIR" >&2; exit 2;; esac
case "${V[1]}" in ''|*/*|*..*|*\\*) echo "output recusado (só nome de arquivo): ${V[1]}" >&2; exit 2;; esac
BUILDS_C="$(realpath -m -- "$ROOT/firmware/builds")"
DIR_C="$(realpath -m -- "$ROOT/$DIR")"
case "$DIR_C" in "$BUILDS_C"/*) ;; *) echo "build_dir fora de firmware/builds: $DIR_C" >&2; exit 2;; esac
[ "$(dirname "$DIR_C")" = "$BUILDS_C" ] || { echo "build_dir deve ser exatamente firmware/builds/<nome>: $DIR_C" >&2; exit 2; }
[ ! -L "$DIR" ] || { echo "build_dir é symlink: $DIR" >&2; exit 2; }
[ ! -e "$OUT" ] || { echo "$OUT já existe: não sobrescrevo" >&2; exit 3; }
mkdir -p "$DIR"
if [ -e "$DIR/recipe.json" ]; then cmp -s "$RECIPE" "$DIR/recipe.json" || { echo "$DIR/recipe.json existe e difere da receita: não sobrescrevo" >&2; exit 3; }
else cp "$RECIPE" "$DIR/recipe.json"; fi
RC=0
if [ -n "$NX_MANIFEST" ]; then bash rom/inject.sh --nativeexp-approved "$NX_MANIFEST" "$RECIPE" "$ORIG" "$OUT" "$ROOT" > "$DIR/inject.log" 2>&1 || RC=$?
else bash rom/inject.sh "$RECIPE" "$ORIG" "$OUT" "$ROOT" > "$DIR/inject.log" 2>&1 || RC=$?; fi
echo "exit=$RC" >> "$DIR/inject.log"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/inject.log" >&2; exit "$RC"; }
RC=0; CONTENT_TMPDIR="${CONTENT_TMPDIR:-/var/tmp}" bash rom/check_images.sh "$ORIG" "$OUT" "$DIR/checks" --recipe "$RECIPE" > "$DIR/check_images.log" 2>&1 || RC=$?
echo "exit=$RC" >> "$DIR/check_images.log"
cat "$DIR/checks/SUMMARY.txt"
[ "$RC" = 0 ] || { tail -n 20 "$DIR/check_images.log" >&2; exit "$RC"; }
grep -q '^APROVAVEL=SIM' "$DIR/checks/SUMMARY.txt" || { echo "imagem não aprovável" >&2; exit 6; }
# P1-2: amarra receita <-> imagem (sha da receita copiada, variante, sha da imagem, gocsdk_xr829 lido dentro da imagem via debugfs, só leitura)
python3 rom/recipe_guard_09.py provenance "$DIR/recipe.json" "$OUT" "$DIR/provenance.json" || { echo "provenance não gravada: imagem NÃO utilizável para staging" >&2; exit 7; }
cat "$OUT.sha256"
