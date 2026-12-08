#!/system/bin/sh
# 308 OS - snapshot crash-consistente de um SQLite em modo WAL com o escritor vivo (vc27, API 25).
# Roda COMO ROOT NO APARELHO (ou em Linux no laboratorio). Nao usa sqlite3, nao usa run-as. So sh, kill, cat, sha1sum, sed, grep, wc, ls, readlink.
#
#   sh legacy_snapshot.sh <pacote> <caminho_abs_do_db> <dir_saida> [max_congelado_s=2]
#
# Mecanismo: confirma que ha exatamente UM processo com o banco aberto (o do pacote), congela-o (SIGSTOP), calcula sha1 de db/-wal/-shm,
# copia os tres, recalcula sha1 dos originais e das copias, retoma (SIGCONT) e so ENTAO escreve o manifesto.
# Um vigia independente (subshell em segundo plano) envia SIGCONT apos max_congelado_s mesmo que este script morra.
# Codigos de saida: 0 ok | 2 uso | 3 pid/abertores invalidos (nada foi congelado) | 4 falha durante o congelamento (processo retomado) | 5 nao retomou
# O manifesto (chave=valor) e a UNICA fonte para tools/legacy_snapshot_check.py; nenhum campo e inferido pelo verificador.

PKG="$1"; DB="$2"; OUT="$3"; MAXF="${4:-2}"
[ -n "$PKG" ] && [ -n "$DB" ] && [ -n "$OUT" ] || { echo "uso: $0 pacote db_abs out_dir [max_s]" >&2; exit 2; }
case "$DB" in /*) ;; *) echo "db deve ser caminho absoluto" >&2; exit 2;; esac
BASE=$(basename "$DB")
M="$OUT/manifest.txt"
PID=""; FROZEN=""; WD=""

cs() { sed 's/\.//;s/ .*//' /proc/uptime; }                   # centisegundos desde o boot (resolucao 10 ms)
state() { sed -n 's/^State:[[:space:]]*\(.\).*/\1/p' "/proc/$1/status" 2>/dev/null; }
hsh() { if [ -f "$1" ]; then sha1sum "$1" | sed 's/ .*//'; else echo absent; fi; }
siz() { if [ -f "$1" ]; then wc -c < "$1" | sed 's/ //g'; else echo -1; fi; }
openers() {   # pids (unicos, ordenados) com o db/-wal/-shm aberto por fd; pre-filtro por /proc/*/fd
  ls -l /proc/[0-9]*/fd 2>/dev/null | sed -n '/^\/proc\/[0-9]*\/fd:/{s/^\/proc\/\([0-9]*\)\/fd:.*/\1/;h;d};/'"$BASE"'/{g;p}' | sort -un | tr '\n' ',' | sed 's/,$//'
}
resume() { if [ -n "$FROZEN" ]; then kill -CONT "$PID" 2>/dev/null; FROZEN=""; fi; }
cleanup() { resume; [ -n "$WD" ] && kill "$WD" 2>/dev/null; }
trap cleanup EXIT HUP INT TERM

abort() {  # $1 = codigo, $2 = motivo ; nada foi congelado ou ja foi retomado
  mkdir -p "$OUT" 2>/dev/null
  { echo "schema=1"; echo "result=aborted"; echo "reason=$2"; echo "pkg=$PKG"; echo "pid=$PID"; } > "$M" 2>/dev/null
  echo "ABORT: $2" >&2; exit "$1"
}

PID=$(pidof "$PKG" | sed 's/ .*//')
[ -n "$PID" ] || abort 3 "pidof $PKG vazio"
case "$(pidof "$PKG")" in *\ *) abort 3 "mais de um pid para $PKG: $(pidof "$PKG")";; esac
OPEN0=$(openers)
[ "$OPEN0" = "$PID" ] || abort 3 "abertores do banco ($OPEN0) != pid do pacote ($PID)"
ST0=$(state "$PID")
[ "$ST0" != "T" ] && [ -n "$ST0" ] || abort 3 "estado inicial do processo invalido ($ST0)"
[ -d "$OUT" ] && [ -n "$(ls -A "$OUT" 2>/dev/null)" ] && abort 3 "dir de saida nao esta vazio: $OUT"
mkdir -p "$OUT" || abort 3 "mkdir $OUT"

# vigia independente: retoma sozinho mesmo se este script for morto (adb cair, SIGKILL)
( sleep "$MAXF"; kill -CONT "$PID" 2>/dev/null ) >/dev/null 2>&1 &
WD=$!

# ---- inicio da janela congelada: nada abaixo faz fork pesado, so hash/cat dos 3 arquivos --------------------------------------
T0=$(cs)
kill -STOP "$PID" || abort 3 "kill -STOP falhou"
FROZEN=1
i=0; STF=""
while [ $i -lt 50 ]; do STF=$(state "$PID"); [ "$STF" = "T" ] && break; i=$((i+1)); done
[ -n "$SNAP_LAB_MARK" ] && MARK=$(wc -l < "$SNAP_LAB_MARK" | sed 's/ //g')   # SO laboratorio: marca de confirmados no instante do STOP
MAPS=$(grep -l "$BASE" /proc/[0-9]*/maps 2>/dev/null | sed 's/[^0-9]//g' | sort -un | tr '\n' ',' | sed 's/,$//')
for s in "" -wal -shm; do
  k=${s#-}; eval "PRE_H$k=\$(hsh \"\$DB\$s\")"; eval "PRE_S$k=\$(siz \"\$DB\$s\")"
done
for s in "" -wal -shm; do
  if [ -f "$DB$s" ]; then cat "$DB$s" > "$OUT/$BASE$s" || COPYFAIL=1; fi
done
for s in "" -wal -shm; do
  k=${s#-}; eval "POST_H$k=\$(hsh \"\$DB\$s\")"; eval "POST_S$k=\$(siz \"\$DB\$s\")"
  eval "COPY_H$k=\$(hsh \"\$OUT/\$BASE\$s\")"; eval "COPY_S$k=\$(siz \"\$OUT/\$BASE\$s\")"
done
STF2=$(state "$PID")
resume
T1=$(cs)
# ---- fim da janela congelada ------------------------------------------------------------------------------------------------
kill "$WD" 2>/dev/null; WD=""
j=0; STA=""
while [ $j -lt 20 ]; do STA=$(state "$PID"); [ "$STA" != "T" ] && break; j=$((j+1)); done
OPEN1=$(openers)
chmod 755 "$OUT" 2>/dev/null; chmod 644 "$OUT"/* 2>/dev/null

{
  echo "schema=1"; echo "result=done"; echo "pkg=$PKG"; echo "pid=$PID"; echo "db=$DB"; echo "base=$BASE"
  echo "openers_before=$OPEN0"; echo "openers_after=$OPEN1"; echo "maps_openers_frozen=$MAPS"
  echo "state_before=$ST0"; echo "state_frozen=$STF"; echo "state_frozen_end=$STF2"; echo "state_after=$STA"
  echo "freeze_ms=$(( (T1 - T0) * 10 ))"; echo "max_freeze_s=$MAXF"; echo "copy_failed=${COPYFAIL:-0}"; [ -n "$MARK" ] && echo "lab_mark_lines=$MARK"
  for k in "" wal shm; do
    n=${k:-db}
    eval "echo pre.$n.size=\$PRE_S$k; echo pre.$n.sha1=\$PRE_H$k; echo post.$n.size=\$POST_S$k; echo post.$n.sha1=\$POST_H$k; echo copy.$n.size=\$COPY_S$k; echo copy.$n.sha1=\$COPY_H$k"
  done
} > "$M"
[ "$STA" = "T" ] && { echo "ERRO: processo ainda parado" >&2; exit 5; }
exit 0
