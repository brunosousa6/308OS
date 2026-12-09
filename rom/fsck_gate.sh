#!/usr/bin/env bash
# Gate e2fsck compartilhado por rom/inject.sh e rom/check_images.sh. Para ser carregado com `source` (não executar).
# Somente leitura: roda `e2fsck -fn` (nunca grava na imagem), com LC_ALL=C para a saída não depender do idioma.
#
# fsck_gate <imagem> [baseline_file] [log_file] [issues_file]
#   baseline_file : conjunto de problemas tolerados (uma linha por problema, já normalizado, ordenado).
#                   Ausente/vazio => baseline = FSCK_TOLERATED_ORIG (caso do original).
#                   Para a candidata, passe o issues_file do original: nada novo é aceito.
#   log_file      : (opcional) recebe a saída COMPLETA do e2fsck.
#   issues_file   : (opcional) recebe o conjunto de problemas normalizado (ordenado, único); serve de baseline.
# Retorno (a função nunca chama exit; o chamador decide):
#   0 = aprovado (limpo, ou só problemas do baseline)
#   1 = há problema fora do baseline (listado em stderr e em FSCK_NEW)
#   2 = falha OPERACIONAL: e2fsck ausente, código fora de {0,4} (inclui >= 8: superbloco ruim/imagem não lida)
#       ou código 4 sem nenhum problema identificável. NUNCA tratar como limpo.
# Variáveis definidas: FSCK_RC (código do e2fsck), FSCK_VERDICT (limpo | tolerado | operacional | novo), FSCK_NEW.
# Classificação do conteúdo: código 0 => limpo; código 4 (erros não corrigidos, normal com -n) => compara o conjunto.
# Problema = toda linha da saída que não seja: versão, "Pass N:", linha em branco ou linha "<imagem>: ..." de
# resumo (WARNING/limpo/contagens). Prompts soltos ("Fix? no", "Clear? no") são colados à linha anterior.

FSCK_TOLERATED_ORIG='Padding at end of inode bitmap is not set. Fix? no'
FSCK_RC=""; FSCK_VERDICT=""; FSCK_NEW=""

fsck_gate() {
  local img="${1:-}" baseline="${2:-}" log="${3:-}" issues_out="${4:-}"
  FSCK_RC=""; FSCK_VERDICT="operacional"; FSCK_NEW=""
  if [ -z "$img" ] || [ ! -f "$img" ]; then echo "fsck_gate: imagem inexistente: $img" >&2; return 2; fi
  if ! command -v e2fsck >/dev/null 2>&1; then echo "fsck_gate: e2fsck não encontrado" >&2; return 2; fi
  if [ -n "$baseline" ] && [ ! -f "$baseline" ]; then echo "fsck_gate: baseline inexistente: $baseline" >&2; return 2; fi
  local tmp; tmp="$(mktemp -d)" || { echo "fsck_gate: mktemp falhou" >&2; return 2; }
  local rc=0 ret=0
  LC_ALL=C e2fsck -fn "$img" > "$tmp/out" 2>&1 || rc=$?
  FSCK_RC="$rc"
  [ -z "$log" ] || cp -- "$tmp/out" "$log" || ret=2
  if [ "$rc" -ne 0 ] && [ "$rc" -ne 4 ]; then
    echo "fsck_gate: e2fsck terminou com código $rc em $img (esperado 0 ou 4 com -fn; >=8 = erro operacional/imagem ilegível); NÃO é limpo" >&2
    rm -rf -- "$tmp"; return 2
  fi
  # conjunto de problemas (normalizado e ordenado)
  IMG="$img" awk '
    function trim(s) { sub(/[ \t\r]+$/, "", s); return s }
    function lit(s, a, b,   i, r) {   # troca literal (sem regex) de a por b
      r = ""
      while ((i = index(s, a)) > 0) { r = r substr(s, 1, i - 1) b; s = substr(s, i + length(a)) }
      return r s
    }
    BEGIN { img = ENVIRON["IMG"]; n = 0 }
    {
      line = trim($0)
      if (line == "") next
      if (line ~ /^e2fsck [0-9]/) next
      if (line ~ /^Pass [0-9]/) next
      if (index(line, img ": ") == 1) {
        rest = substr(line, length(img) + 3)
        if (rest ~ /^\*+ WARNING: Filesystem still has errors \*+$/) next
        if (rest ~ /^clean, [0-9]+\/[0-9]+ files, [0-9]+\/[0-9]+ blocks/) next
        if (rest ~ /^[0-9]+\/[0-9]+ files \(.*\), [0-9]+\/[0-9]+ blocks$/) next
      }
      line = lit(line, img, "<img>")
      if (line ~ /^[A-Z][A-Za-z ]*\? no$/ && n > 0) { it[n] = it[n] " " line; next }
      it[++n] = line
    }
    END { for (i = 1; i <= n; i++) print it[i] }' "$tmp/out" | LC_ALL=C sort -u > "$tmp/issues"
  [ -z "$issues_out" ] || cp -- "$tmp/issues" "$issues_out" || ret=2
  if [ "$ret" -ne 0 ]; then echo "fsck_gate: não consegui gravar log/issues" >&2; rm -rf -- "$tmp"; return 2; fi
  if [ "$rc" -eq 4 ] && [ ! -s "$tmp/issues" ]; then
    echo "fsck_gate: e2fsck código 4 mas nenhum problema identificado na saída; tratado como falha" >&2
    rm -rf -- "$tmp"; return 2
  fi
  if [ -n "$baseline" ]; then LC_ALL=C sort -u "$baseline" > "$tmp/base"; else printf '%s\n' "$FSCK_TOLERATED_ORIG" > "$tmp/base"; fi
  FSCK_NEW="$(LC_ALL=C comm -23 "$tmp/issues" "$tmp/base")"
  if [ -n "$FSCK_NEW" ]; then
    FSCK_VERDICT="novo"
    echo "fsck_gate: problema(s) fora do baseline em $img:" >&2; printf '  %s\n' "$FSCK_NEW" >&2
    rm -rf -- "$tmp"; return 1
  fi
  if [ -s "$tmp/issues" ]; then FSCK_VERDICT="tolerado"; else FSCK_VERDICT="limpo"; fi
  rm -rf -- "$tmp"; return 0
}
