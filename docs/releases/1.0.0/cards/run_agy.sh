#!/usr/bin/env bash
# uso: run_agy.sh <CARTAO.md> <low|medium|high>   (Antigravity CLI, Gemini 4 Hydrogen)
set -u
card="$1"; effort="$2"; name=$(basename "$card" .md); d="$(cd "$(dirname "$0")" && pwd)"
AGY="/c/Users/CALC AUTOMACAO BRUNO/AppData/Local/agy/bin/agy"
cd /c/308OS && "$AGY" --model "gemini-4-hydrogen-$effort" --sandbox --dangerously-skip-permissions \
  --print-timeout 1500s --print="$(cat "$d/$card")" > "$d/out/${name}.tmp" 2> "$d/out/${name}.log"; rc=$?; mv -f "$d/out/${name}.tmp" "$d/out/${name}.txt"; (exit $rc)
echo "exit=$? -> out/${name}.txt"
