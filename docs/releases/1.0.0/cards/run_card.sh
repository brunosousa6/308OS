#!/usr/bin/env bash
# uso: run_card.sh <CARTAO.md> <modelo> <esforco>
set -u
card="$1"; model="$2"; effort="$3"
name=$(basename "$card" .md)
out="$(dirname "$0")/out/${name}.txt"
codex exec -m "$model" -c model_reasoning_effort="$effort" -s workspace-write \
  --skip-git-repo-check -C 'C:\308OS' -o "$out" - < "$card" > "$(dirname "$0")/out/${name}.log" 2>&1
echo "exit=$? -> $out"
