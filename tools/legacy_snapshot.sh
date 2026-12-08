#!/system/bin/sh
# 308 OS - snapshot crash-consistente de um SQLite em modo WAL com o escritor vivo (vc27, API 25).   Manifesto schema=2 (V5, pos-A6).
# Roda COMO ROOT NO APARELHO (ou em Linux no laboratorio). Nao usa sqlite3, nao usa run-as.
# Binarios usados (todos confirmados em diagnostics/session_20261127_175531/vendor/ls_system_bin.txt: /system/bin/sh, grep (proprio),
# e links para toybox: cat sleep kill setsid pidof sha1sum sed sort tr wc ls cut date mv mkdir basename; 'trap/read/test' sao builtins do sh).
# NAO confirmado (nao usado): sleep fracionario, stat -c, readlink -f, mksh builtins alem do POSIX, versao do toybox.
#
#   sh legacy_snapshot.sh <pacote> <caminho_abs_do_db> <dir_saida_inexistente_ou_vazio> [max_congelado_s=2 (inteiro 1..3; ANR do AVD ~5,9 s)]
#
# Mecanismo: exatamente UM pid em pidof (cmdline + starttime registrados), varredura de abertores/maps ANTES do STOP, vigia independente
# (setsid, ignora HUP, CONT repetido) armado imediatamente antes do STOP, SIGSTOP, todas as threads em T, sha1 pre, cat dos 3 arquivos,
# sha1 post/copia, SIGCONT. Dentro da janela so ha leituras via builtin e hash/cat (sem varredura de /proc). Orcamento: 60% de max_congelado_s.
# Fail-closed: qualquer rejeicao => manifesto result=rejected/aborted e saida != 0 (o verificador do PC continua sendo portao independente).
# Codigos: 0 ok | 2 uso | 3 pre-condicao (nada congelado) | 4 falha na janela (retomado) | 5 nao retomou | 6 rejeitado | 129/130/143 sinal
# Ganchos de laboratorio (SNAP_LAB_*) so valem com SNAP_LAB=1 e nunca devem ser definidos em campo.

umask 077
PKG="$1"; DB="$2"; OUT="$3"; MAXF="${4:-2}"
[ -n "$PKG" ] && [ -n "$DB" ] && [ -n "$OUT" ] || { echo "uso: $0 pacote db_abs out_dir [max_s]" >&2; exit 2; }
for v in "$PKG" "$DB" "$OUT"; do
  case "$v" in *[!A-Za-z0-9._/-]*|*..*) echo "argumento com caractere/sequencia nao permitida: $v" >&2; exit 2;; esac
done
case "$DB" in /*) ;; *) echo "db deve ser caminho absoluto" >&2; exit 2;; esac
case "$OUT" in /*) ;; *) echo "dir de saida deve ser caminho absoluto" >&2; exit 2;; esac
case "$MAXF" in 1|2|3) ;; *) echo "max_congelado_s deve ser inteiro 1..3 (recebido: $MAXF)" >&2; exit 2;; esac
[ -L "$DB" ] && { echo "db e symlink: recusado" >&2; exit 2; }
BASE=$(basename "$DB")
# A6-22: /proc/PID/fd mostra o caminho CANONICO (AVD API 25: /data/user/0 -> /data/data; fd aponta /data/data/...). Canonicaliza o DIRETORIO
# do db (pwd -P, builtin) e usa so o canonico daqui em diante; o argumento original vai ao manifesto (db=) para auditoria.
DB_ARG="$DB"
DBDIR=$(cd "$(dirname "$DB")" 2>/dev/null && pwd -P) || { echo "diretorio do db inexistente: $DB" >&2; exit 2; }
DB="$DBDIR/$BASE"
M="$OUT/manifest.txt"
PID=""; FROZEN=""; WD=""; OUT_OK=""; COPYFAIL=0; CAPID=""; REJ=""; CS=0; ST=""; STT=""; TT=0; TS=0; PIDS=""

# --- dir de saida: nunca escreve (nem manifesto) em dir rejeitado ---------------------------------------------------------------
[ -L "$OUT" ] && { echo "dir de saida e symlink: recusado" >&2; exit 3; }
if [ -e "$OUT" ]; then
  [ -d "$OUT" ] || { echo "saida existe e nao e diretorio: $OUT" >&2; exit 3; }
  [ -z "$(ls -A "$OUT" 2>/dev/null)" ] || { echo "dir de saida nao esta vazio (preservado): $OUT" >&2; exit 3; }
else
  mkdir "$OUT" || { echo "mkdir $OUT falhou (pai deve existir)" >&2; exit 3; }
fi
OUT_OK=1

cs() { read -r _u _ < /proc/uptime; CS="${_u%.*}${_u#*.}"; }                  # centisegundos desde o boot (builtin, sem fork)
lstate() { ST=""; { while read -r _k _v; do [ "$_k" = "State:" ] && { ST=${_v%% *}; break; }; done < "/proc/$1/status"; } 2>/dev/null; }
stt() { STT=""; _l=""; { read -r _l < "/proc/$1/stat"; } 2>/dev/null; _r=${_l##*) }; set -- $_r; [ $# -ge 20 ] && { shift 19; STT=$1; }; }   # campo 22
tasks() {   # TT = threads, TS = threads em T (estado lido de /proc/PID/task/*/status, builtin)
  TT=0; TS=0
  for _t in /proc/$PID/task/*; do
    [ -e "$_t/status" ] || continue
    TT=$((TT+1))
    { while read -r _k _v; do [ "$_k" = "State:" ] && { case "$_v" in T*) TS=$((TS+1));; esac; break; }; done < "$_t/status"; } 2>/dev/null
  done
}
hsh() { if [ -f "$1" ]; then HSH=$(sha1sum "$1"); HSH=${HSH%% *}; else HSH=absent; fi; }
siz() { if [ -f "$1" ]; then set -- $(wc -c < "$1"); SIZ=$1; else SIZ=-1; fi; }
setv() { eval "$1=\$2"; }          # nomes fixos PRE_H_db etc.; nunca recebe dado externo no nome
getv() { eval "GOT=\$$1"; }
rec() { REJ="$REJ$1; "; }
openers() {   # pids unicos com db/-wal/-shm abertos por fd: compara o ALVO do link com o caminho EXATO (sem regex)
  ls -l /proc/[0-9]*/fd 2>/dev/null | while IFS= read -r _line; do
    case "$_line" in
      /proc/*/fd:) _p=${_line#/proc/}; _p=${_p%%/*};;
      *" -> $DB"|*" -> $DB-wal"|*" -> $DB-shm") echo "$_p";;
    esac
  done | sort -un | tr '\n' ',' | sed 's/,$//'
}
# A6-06/AVD: casa o CAMINHO canonico completo (outro app com o mesmo basename mytrips.db em /data/data/<outro>/ NAO e abertor)
maps_pids() { grep -l -F "$DB" /proc/[0-9]*/maps 2>/dev/null | sed 's/[^0-9]//g' | sort -un | tr '\n' ',' | sed 's/,$//'; }
resume() { if [ -n "$FROZEN" ]; then kill -CONT "$PID" 2>/dev/null; FROZEN=""; fi; }
write_aborted() {
  { echo "schema=2"; echo "result=aborted"; echo "reason=$1"; echo "pkg=$PKG"; echo "pid=$PID"; echo "capture_id=$CAPID"; } > "$M.tmp" 2>/dev/null && mv "$M.tmp" "$M" 2>/dev/null
}
abort() {  # $1 = codigo, $2 = motivo. Retoma ANTES de escrever. Manifesto so em dir que este script criou/validou vazio.
  resume
  [ -n "$OUT_OK" ] && [ ! -e "$M" ] && write_aborted "$2"
  echo "ABORT: $2" >&2; exit "$1"
}
fin() {
  _rc=$?
  resume
  [ -n "$WD" ] && kill "$WD" 2>/dev/null
  if [ -n "$OUT_OK" ] && [ ! -e "$M" ]; then write_aborted "interrompido (saida $_rc)"; fi
}
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
trap fin EXIT

# vigia independente: sessao propria (setsid), ignora HUP/INT, CONT repetido 6x (1 s) depois do prazo, so se pid+starttime coincidirem
WDCODE='trap "" HUP INT
p=$1; s=$2; m=$3
sleep "$m"
n=0
while [ "$n" -lt 6 ]; do
  _l=""; { read -r _l < "/proc/$p/stat"; } 2>/dev/null
  _r=${_l##*) }; set -- $_r
  [ $# -ge 20 ] || exit 0
  shift 19
  [ "$1" = "$s" ] || exit 0
  kill -CONT "$p" 2>/dev/null
  sleep 1
  n=$((n+1))
done'

# --- pre-condicoes (nada congelado ainda) ----------------------------------------------------------------------------------------
command -v setsid >/dev/null 2>&1 || abort 3 "setsid ausente: sem vigia seguro, nao congela"
{ read -r BOOTID < /proc/sys/kernel/random/boot_id; } 2>/dev/null
PIDS=$(pidof "$PKG")
set -- $PIDS
[ $# -ge 1 ] || abort 3 "pidof $PKG vazio"
[ $# -eq 1 ] || abort 3 "pidof $PKG retornou $# pids ($PIDS): ambiguo, nenhum sera pausado"
PID=$1
case "$PID" in *[!0-9]*) abort 3 "pid invalido: $PID";; esac
CMDLINE=$(tr '\0' ' ' < "/proc/$PID/cmdline" 2>/dev/null); CMD=${CMDLINE%% *}
[ "$CMD" = "$PKG" ] || abort 3 "cmdline do pid $PID ('$CMD') != pacote $PKG"
stt "$PID"; ST_START=$STT
[ -n "$ST_START" ] || abort 3 "starttime de $PID ilegivel"
cs; CAPID="${BOOTID:-noboot}-$CS-$$"
OPEN0=$(openers)
[ "$OPEN0" = "$PID" ] || abort 3 "abertores do banco ($OPEN0) != pid do pacote ($PID)"
MAPS0=$(maps_pids)
[ "$MAPS0" = "$PID" ] || abort 3 "processos com o banco em maps ($MAPS0) != pid ($PID)"
lstate "$PID"; ST0=$ST
{ [ "$ST0" != "T" ] && [ -n "$ST0" ]; } || abort 3 "estado inicial do processo invalido ($ST0)"
tasks; [ "$TT" -gt 0 ] || abort 3 "sem threads legiveis em /proc/$PID/task"
LIMIT=$((MAXF * 60))        # 60% do prazo, em centisegundos
budget() { cs; [ $((CS - T0)) -le $LIMIT ] || abort 4 "orcamento do congelamento excedido ($1): $(( (CS - T0) * 10 )) ms"; }

# ---- inicio da janela: vigia armado imediatamente antes do STOP; nenhuma varredura de /proc daqui ate o CONT ----------------------
cs; T0=$CS
setsid sh -c "$WDCODE" wd "$PID" "$ST_START" "$MAXF" </dev/null >/dev/null 2>&1 &
WD=$!
FROZEN=1
kill -STOP "$PID" || abort 3 "kill -STOP falhou"
budget "apos STOP"
i=0
while [ $i -lt 200 ]; do tasks; [ "$TT" -gt 0 ] && [ "$TS" -eq "$TT" ] && break; i=$((i+1)); done
TT1=$TT; TS1=$TS
[ "$TS1" -eq "$TT1" ] || abort 4 "nem todas as threads pararam ($TS1/$TT1)"
lstate "$PID"; STF=$ST
stt "$PID"; [ "$STT" = "$ST_START" ] || abort 4 "starttime mudou apos STOP ($ST_START -> $STT): pid reciclado"
[ "$SNAP_LAB" = "1" ] && [ -n "$SNAP_LAB_MARK" ] && MARK=$(wc -l < "$SNAP_LAB_MARK" | sed 's/ //g')
for n in db wal shm; do
  case $n in db) f="$DB";; *) f="$DB-$n";; esac
  hsh "$f"; setv "PRE_H_$n" "$HSH"; siz "$f"; setv "PRE_S_$n" "$SIZ"
done
budget "apos hash pre"
[ "$SNAP_LAB" = "1" ] && [ -n "$SNAP_LAB_HOLD" ] && sleep "$SNAP_LAB_HOLD"
[ "$SNAP_LAB" = "1" ] && [ "$SNAP_LAB_BREAK" = "copy" ] && mkdir "$OUT/$BASE-wal"          # laboratorio: forca falha real do cat
[ "$SNAP_LAB" = "1" ] && [ "$SNAP_LAB_BREAK" = "cont" ] && kill -CONT "$PID"                # laboratorio: escritor volta durante a janela
for n in db wal shm; do
  case $n in db) f="$DB"; S="";; *) f="$DB-$n"; S="-$n";; esac
  if [ -f "$f" ]; then cat "$f" > "$OUT/$BASE$S" || COPYFAIL=1; fi
done
budget "apos copia"
for n in db wal shm; do
  case $n in db) f="$DB"; S="";; *) f="$DB-$n"; S="-$n";; esac
  hsh "$f"; setv "POST_H_$n" "$HSH"; siz "$f"; setv "POST_S_$n" "$SIZ"
  hsh "$OUT/$BASE$S"; setv "COPY_H_$n" "$HSH"; siz "$OUT/$BASE$S"; setv "COPY_S_$n" "$SIZ"
done
budget "apos hash post"          # achado AVD: o hash pos/copia pode levar centenas de ms sob carga
lstate "$PID"; STF2=$ST
tasks; TT2=$TT; TS2=$TS
stt "$PID"; STT2=$STT
resume
cs; T1=$CS
# ---- fim da janela ------------------------------------------------------------------------------------------------------------
kill "$WD" 2>/dev/null; WD=""
j=0; STA=""
while [ $j -lt 20 ]; do lstate "$PID"; STA=$ST; [ "$STA" != "T" ] && break; j=$((j+1)); done
k=0
while [ "$STA" = "T" ] && [ $k -lt 3 ]; do kill -CONT "$PID" 2>/dev/null; sleep 1; lstate "$PID"; STA=$ST; k=$((k+1)); done
stt "$PID"; STT3=$STT
CMDLINE2=$(tr '\0' ' ' < "/proc/$PID/cmdline" 2>/dev/null); CMD2=${CMDLINE2%% *}
OPEN1=$(openers)
MAPS1=$(maps_pids)

# ---- decisao fail-closed no aparelho --------------------------------------------------------------------------------------------
[ "$STF" = "T" ] || rec "estado congelado=$STF"
[ "$STF2" = "T" ] || rec "estado congelado no fim=$STF2"
[ "$TS2" -eq "$TT2" ] && [ "$TT2" -eq "$TT1" ] || rec "threads paradas no fim $TS2/$TT2 (inicio $TT1)"
[ "$COPYFAIL" = "0" ] || rec "falha de copia (cat)"
[ "$OPEN1" = "$PID" ] || rec "abertores depois=$OPEN1"
[ "$MAPS1" = "$PID" ] || rec "maps depois=$MAPS1"
{ [ "$STT2" = "$ST_START" ] && [ "$STT3" = "$ST_START" ]; } || rec "starttime mudou ($ST_START/$STT2/$STT3)"
[ "$CMD2" = "$PKG" ] || rec "cmdline depois=$CMD2"
case "$STA" in R|S|D) ;; *) rec "estado apos CONT=$STA";; esac
[ "$PRE_H_db" != "absent" ] || rec "db ausente"
for n in db wal shm; do
  getv "PRE_H_$n"; a=$GOT; getv "POST_H_$n"; b=$GOT; getv "COPY_H_$n"; c=$GOT
  getv "PRE_S_$n"; d=$GOT; getv "POST_S_$n"; e=$GOT; getv "COPY_S_$n"; g=$GOT
  { [ "$a" = "$b" ] && [ "$b" = "$c" ] && [ "$d" = "$e" ] && [ "$e" = "$g" ]; } || rec "$n pre/post/copia divergem"
done
[ "$PRE_H_wal" != "absent" ] || rec "-wal ausente com escritor vivo"
FZ=$(( (T1 - T0) * 10 ))
[ "$FZ" -le $((MAXF * 1000)) ] || rec "freeze_ms $FZ > max_freeze_s*1000"
[ "$STA" = "T" ] && rec "processo ainda parado"

RES=done; [ -n "$REJ" ] && RES=rejected
{
  echo "schema=2"; echo "result=$RES"; echo "pkg=$PKG"; echo "pid=$PID"; echo "db=$DB_ARG"; echo "db_canonical=$DB"; echo "base=$BASE"
  [ -n "$REJ" ] && echo "reason=$REJ"
  echo "capture_id=$CAPID"; echo "boot_id=${BOOTID:-}"; echo "captured_at=$(date +%s)"
  echo "pid_cmdline=$CMD"; echo "pid_cmdline_after=$CMD2"; echo "pid_starttime=$ST_START"; echo "pid_starttime_end=$STT2"; echo "pid_starttime_after=$STT3"
  echo "openers_before=$OPEN0"; echo "openers_after=$OPEN1"; echo "maps_openers_before=$MAPS0"; echo "maps_openers_after=$MAPS1"
  echo "tasks_total=$TT1"; echo "tasks_stopped=$TS1"; echo "tasks_total_end=$TT2"; echo "tasks_stopped_end=$TS2"
  echo "state_before=$ST0"; echo "state_frozen=$STF"; echo "state_frozen_end=$STF2"; echo "state_after=$STA"
  echo "freeze_ms=$FZ"; echo "max_freeze_s=$MAXF"; echo "copy_failed=$COPYFAIL"; [ -n "$MARK" ] && echo "lab_mark_lines=$MARK"
  for n in db wal shm; do
    getv "PRE_S_$n"; echo "pre.$n.size=$GOT"; getv "PRE_H_$n"; echo "pre.$n.sha1=$GOT"
    getv "POST_S_$n"; echo "post.$n.size=$GOT"; getv "POST_H_$n"; echo "post.$n.sha1=$GOT"
    getv "COPY_S_$n"; echo "copy.$n.size=$GOT"; getv "COPY_H_$n"; echo "copy.$n.sha1=$GOT"
  done
} > "$M.tmp" && mv "$M.tmp" "$M" || { echo "ERRO: manifesto nao gravado" >&2; exit 4; }
[ "$STA" = "T" ] && { echo "ERRO: processo ainda parado" >&2; exit 5; }
[ -z "$REJ" ] || { echo "REJEITADO: $REJ" >&2; exit 6; }
exit 0
