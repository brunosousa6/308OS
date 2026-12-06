#!/usr/bin/env bash
# ROM 308 OS 7.1 (ADR-010, injeção mínima), parametrizada por receita JSON. Roda em Linux/WSL com e2fsprogs.
# Uso: rom/inject.sh <receita.json> <system.img original> <saida.img> [raiz_do_projeto] [apk]
#   apk (opcional): caminho do APK que substitui o "src" da receita; o SHA-256 da receita continua obrigatório (outro APK exige outra receita).
#   raiz_do_projeto: base para resolver "src" relativo da receita (padrão: pasta acima de rom/).
# O que a receita fornece (nada hardcoded aqui): APK (src + sha256), destino app|priv-app (campo "priv"),
# propriedades (set_prop) e o SHA-256 esperado do insumo (campo "image.orig_sha256").
# Nunca altera o original, nunca grava em dispositivo de bloco, nunca usa adb, nunca monta (só debugfs em CÓPIA da imagem).
# DRY_RUN=1: valida receita e original, imprime os comandos debugfs e termina SEM criar a cópia (ADR-017).
# Ops da receita: add_app, set_prop, remove_app (mode=disable: move o .apk p/ /.308os-removed; nada é apagado), add_file (só /etc/).
# Diferenças em relação a rom/inject_alpha.sh (não alterado):
#   * restaura o xattr security.selinux nos inodes novos (rm+write de build.prop o perdia; novos arquivos nasciam sem rótulo);
#   * modo do diretório calculado com o bit de tipo correto (040000|permissões);
#   * destino app|priv-app vem da receita; modelo de metadados é um irmão do mesmo diretório;
#   * recusa se o pacote já existir em /app ou /priv-app.
set -euo pipefail
RECIPE="$1"; ORIG="$2"; OUT="$3"
ROOT="${4:-$(cd "$(dirname "$0")/.." && pwd)}"
APK_ARG="${5:-}"

case "$OUT" in /dev/*) echo "recusado: saída é dispositivo" >&2; exit 2;; esac
[ -e "$OUT" ] && [ "${DRY_RUN:-0}" != 1 ] && { echo "recusado: $OUT já existe" >&2; exit 2; }
command -v debugfs >/dev/null && command -v e2fsck >/dev/null || { echo "precisa de e2fsprogs" >&2; exit 2; }

WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT

# --- lê e valida a receita (rom/inject_plan.py: add_app + set_prop + remove_app(disable) + add_file; ADR-017) ---
# Ops opcionais (campo "optional"+"id") só entram com INJECT_OPTIONAL=<id>[,<id>] (ex.: privacy:hosts,privapp:whitelist).
python3 "$(dirname "$0")/inject_plan.py" "$RECIPE" "$ROOT" "$WORK"
# shellcheck disable=SC1091
. "$WORK/recipe.env"
[ -z "$APK_ARG" ] || APK_SRC="$APK_ARG"

if [ "$APK_PRIV" = 1 ]; then DEST_PARENT=/priv-app; MODEL_DIR=/priv-app/Settings; MODEL_APK=/priv-app/Settings/Settings.apk
else DEST_PARENT=/app; MODEL_DIR=/app/Bluetooth; MODEL_APK=/app/Bluetooth/Bluetooth.apk; fi
DEST_DIR="$DEST_PARENT/$APK_NAME"; DEST_APK="$DEST_DIR/$APK_NAME.apk"

# meta <imagem> <caminho> -> "MODO_OCTAL UID GID"
meta() {
  debugfs -R "stat $2" "$1" 2>/dev/null | awk '
    /Mode:/ { for (i=1;i<=NF;i++) if ($i=="Mode:") m=$(i+1) }
    /User:/ { for (i=1;i<=NF;i++) { if ($i=="User:") u=$(i+1); if ($i=="Group:") g=$(i+1) } }
    END { if (m=="" || u=="" || g=="") exit 1; print m, u, g }'
}
expect_meta() {  # <imagem> <caminho> <esperado "MODO UID GID">
  local got; got="$(meta "$1" "$2")" || { echo "sem metadado: $2" >&2; exit 4; }
  [ "$got" = "$3" ] || { echo "metadado errado em $2: '$got' (esperado '$3')" >&2; exit 4; }
}
# xattr <imagem> <caminho> -> valor do security.selinux (sem o NUL final)
selinux() { debugfs -R "ea_list $2" "$1" 2>/dev/null | sed -n 's/.*security\.selinux (.*) = "\(.*\)\\000".*/\1/p'; }
fsck_issues() { e2fsck -fn "$1" 2>&1 | grep -E '\? no$' | sort -u || true; }
TOLERATED='Padding at end of inode bitmap is not set. Fix? no'

echo "[0] APK da receita"
[ -f "$APK_SRC" ] || { echo "APK inexistente: $APK_SRC" >&2; exit 3; }
[ "$(sha256sum "$APK_SRC" | cut -d' ' -f1)" = "$APK_SHA" ] || { echo "SHA-256 do APK não confere com a receita" >&2; exit 3; }
echo "APK $APK_PKG ok ($APK_SHA) -> $DEST_APK"

echo "[1] conferindo o original pelo manifesto E pela receita"
MAN_SHA="$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["items"]["system"]["sha256"])' "$(dirname "$ORIG")/manifest.json")"
[ "$MAN_SHA" = "$ORIG_SHA" ] || { echo "receita e manifesto discordam do SHA-256 do system" >&2; exit 3; }
[ "$(sha256sum "$ORIG" | cut -d' ' -f1)" = "$MAN_SHA" ] || { echo "SHA-256 do original não confere" >&2; exit 3; }
ORIG_ISSUES="$(fsck_issues "$ORIG")"
if [ -n "$ORIG_ISSUES" ] && [ "$ORIG_ISSUES" != "$TOLERATED" ]; then echo "original com problemas inesperados: $ORIG_ISSUES" >&2; exit 3; fi
echo "e2fsck do original: ${ORIG_ISSUES:-limpo}"

echo "[2] lendo build.prop, modelos de metadado e rótulos SELinux do original"
debugfs -R "dump /build.prop $WORK/build.prop" "$ORIG" 2>/dev/null
PROP_META="$(meta "$ORIG" /build.prop)"; read -r PMODE PUID PGID <<<"$PROP_META"
DIR_META="$(meta "$ORIG" "$MODEL_DIR")"; read -r DMODE DUID DGID <<<"$DIR_META"
APK_META_MODEL="$(meta "$ORIG" "$MODEL_APK")"
PROP_CTX="$(selinux "$ORIG" /build.prop)"; DIR_CTX="$(selinux "$ORIG" "$MODEL_DIR")"; APK_CTX="$(selinux "$ORIG" "$MODEL_APK")"
echo "build.prop: $PROP_META [$PROP_CTX] · $MODEL_DIR: $DIR_META [$DIR_CTX] · $MODEL_APK: $APK_META_MODEL [$APK_CTX]"
for v in "$PROP_CTX" "$DIR_CTX" "$APK_CTX"; do [ -n "$v" ] || { echo "rótulo SELinux do modelo ausente; abortando" >&2; exit 3; }; done
for d in /app /priv-app; do
  if debugfs -R "ls -p $d" "$ORIG" 2>/dev/null | grep -q "/$APK_NAME/"; then echo "$APK_NAME já existe em $d no original" >&2; exit 3; fi
done
printf '%s\0' "$PROP_CTX" > "$WORK/ctx.prop"; printf '%s\0' "$DIR_CTX" > "$WORK/ctx.dir"; printf '%s\0' "$APK_CTX" > "$WORK/ctx.apk"
[ "$(stat -c %s "$WORK/ctx.prop")" = 26 ] || { echo "tamanho inesperado do rótulo (esperado 26 B como no original)" >&2; exit 3; }

echo "[2b] remove_app (disable) e add_file: conferindo o original"
: > "$WORK/cmds.extra"; REMOVED_ROOT=/.308os-removed
if [ -s "$WORK/removes.tsv" ]; then
  if debugfs -R "ls -p /" "$ORIG" 2>/dev/null | grep -q "/.308os-removed/"; then echo "$REMOVED_ROOT já existe no original" >&2; exit 3; fi
  XM="$(meta "$ORIG" /app)"; read -r XMODE XUID XGID <<<"$XM"; XCTX="$(selinux "$ORIG" /app)"
  [ -n "$XCTX" ] || { echo "rótulo SELinux de /app ausente; abortando" >&2; exit 3; }
  printf '%s\0' "$XCTX" > "$WORK/ctx.xdir"; XMODE_FULL="0$(printf '%o' $((040000 | 8#$XMODE)))"
  MADE=" "
  mkd() {  # cria diretório novo na cópia com metadado/rótulo de /app
    case "$MADE" in *" $1 "*) return;; esac; MADE="$MADE$1 "
    printf 'mkdir %s\nset_inode_field %s mode %s\nset_inode_field %s uid %s\nset_inode_field %s gid %s\nea_set -f %s %s security.selinux\n' \
      "$1" "$1" "$XMODE_FULL" "$1" "$XUID" "$1" "$XGID" "$WORK/ctx.xdir" "$1" >> "$WORK/cmds.extra"; }
  while IFS=$'\t' read -r RP RPKG; do
    meta "$ORIG" "/$RP" >/dev/null || { echo "remove_app $RPKG: /$RP não existe no original" >&2; exit 3; }
    mkd "$REMOVED_ROOT"; mkd "$REMOVED_ROOT/$(dirname "$RP" | cut -d/ -f1)"; mkd "$REMOVED_ROOT/$(dirname "$RP")"
    printf 'ln /%s %s/%s\nunlink /%s\n' "$RP" "$REMOVED_ROOT" "$RP" "$RP" >> "$WORK/cmds.extra"   # debugfs não tem rename; ln+unlink preserva o inode
    echo "remove_app $RPKG: /$RP -> $REMOVED_ROOT/$RP (inode preservado; nada apagado)"
  done < "$WORK/removes.tsv"
fi
NF=0
if [ -s "$WORK/files.tsv" ]; then
  while IFS=$'\t' read -r FP FSRC FMODE FU FG; do
    NF=$((NF+1)); FDIR="$(dirname "$FP")"
    if meta "$ORIG" "/$FP" >/dev/null 2>&1; then MODEL="/$FP"; REPL=1
    else MODEL="$(debugfs -R "ls -p /$FDIR" "$ORIG" 2>/dev/null | awk -F/ -v d="/$FDIR/" '$3 ~ /^100/ && $6 !~ /^[.]/ {print d $6; exit}')"; REPL=0; fi
    [ -n "$MODEL" ] || { echo "add_file /$FP: sem arquivo-modelo para o rótulo SELinux" >&2; exit 3; }
    FCTX="$(selinux "$ORIG" "$MODEL")"; [ -n "$FCTX" ] || { echo "add_file /$FP: rótulo do modelo $MODEL ausente" >&2; exit 3; }
    printf '%s\0' "$FCTX" > "$WORK/ctx.f$NF"; FMODE_FULL="0$(printf '%o' $((0100000 | 8#$FMODE)))"
    [ "$REPL" = 1 ] && printf 'rm /%s\n' "$FP" >> "$WORK/cmds.extra"
    printf 'write %s /%s\nset_inode_field /%s mode %s\nset_inode_field /%s uid %s\nset_inode_field /%s gid %s\nea_set -f %s /%s security.selinux\n' \
      "$FSRC" "$FP" "$FP" "$FMODE_FULL" "$FP" "$FU" "$FP" "$FG" "$WORK/ctx.f$NF" "$FP" >> "$WORK/cmds.extra"
    echo "add_file /$FP (modelo $MODEL, $( [ $REPL = 1 ] && echo substitui || echo novo ))"
  done < "$WORK/files.tsv"
fi

echo "[3] novo build.prop (somente as chaves da receita)"
cp "$WORK/build.prop" "$WORK/build.prop.new"
EXPECT_DIFF=0
[ "$(tail -c1 "$WORK/build.prop.new" | od -An -c | tr -d ' ')" = '\n' ] || { echo "build.prop sem newline final" >&2; exit 3; }
while IFS=$'\t' read -r K V; do
  if grep -q "^${K//./\\.}=" "$WORK/build.prop.new"; then
    [ "$(grep -c "^${K//./\\.}=" "$WORK/build.prop.new")" = 1 ] || { echo "chave duplicada: $K" >&2; exit 3; }
    awk -v k="$K" -v v="$V" 'BEGIN{FS=OFS="="} index($0,k"=")==1 {print k"="v; next} {print}' "$WORK/build.prop.new" > "$WORK/p.tmp"
    mv "$WORK/p.tmp" "$WORK/build.prop.new"; EXPECT_DIFF=$((EXPECT_DIFF+2))
  else
    printf '%s=%s\n' "$K" "$V" >> "$WORK/build.prop.new"; EXPECT_DIFF=$((EXPECT_DIFF+1))
  fi
  grep -qxF "$K=$V" "$WORK/build.prop.new" || { echo "chave não aplicada: $K" >&2; exit 3; }
done < "$WORK/props.tsv"
[ "$(diff "$WORK/build.prop" "$WORK/build.prop.new" | grep -c '^[<>]')" = "$EXPECT_DIFF" ] || { echo "diff do build.prop inesperado" >&2; exit 3; }
diff "$WORK/build.prop" "$WORK/build.prop.new" || true

echo "[4] cópia de trabalho + injeção (debugfs -w na cópia)"
DMODE_FULL="0$(printf '%o' $((040000 | 8#$DMODE)))"      # S_IFDIR | permissões (o alfa usava "0100"+"0644" = valor fora de 16 bits)
PMODE_FULL="0$(printf '%o' $((0100000 | 8#$PMODE)))"    # S_IFREG | permissões
AMODE_FULL="0$(printf '%o' $((0100000 | 8#$APK_MODE)))"
cat > "$WORK/cmds" <<EOF
rm /build.prop
write $WORK/build.prop.new /build.prop
set_inode_field /build.prop mode $PMODE_FULL
set_inode_field /build.prop uid $PUID
set_inode_field /build.prop gid $PGID
ea_set -f $WORK/ctx.prop /build.prop security.selinux
mkdir $DEST_DIR
set_inode_field $DEST_DIR mode $DMODE_FULL
set_inode_field $DEST_DIR uid $DUID
set_inode_field $DEST_DIR gid $DGID
ea_set -f $WORK/ctx.dir $DEST_DIR security.selinux
write $APK_SRC $DEST_APK
set_inode_field $DEST_APK mode $AMODE_FULL
set_inode_field $DEST_APK uid 0
set_inode_field $DEST_APK gid 0
ea_set -f $WORK/ctx.apk $DEST_APK security.selinux
EOF
cat "$WORK/cmds.extra" >> "$WORK/cmds"
if [ "${DRY_RUN:-0}" = 1 ]; then
  echo "[DRY_RUN] comandos debugfs que seriam aplicados à CÓPIA (nada foi criado):"; sed "s#$WORK#<work>#g" "$WORK/cmds"
  echo "DRY_RUN OK: receita e original conferidos; nenhuma imagem gerada."; exit 0
fi
cp "$ORIG" "$OUT.part"
debugfs -w -f "$WORK/cmds" "$OUT.part" > "$WORK/debugfs.log" 2>&1 || { echo "debugfs saiu com código $? (log abaixo)" >&2; cat "$WORK/debugfs.log" >&2; rm -f "$OUT.part"; exit 5; }
if grep -v '^debugfs: ' "$WORK/debugfs.log" | grep -Eiq 'error|invalid|not found|couldn|cannot|unknown|usage|exceed|too big|bad'; then
  cat "$WORK/debugfs.log" >&2; echo "debugfs relatou erro; imagem descartada" >&2; rm -f "$OUT.part"; exit 5
fi

echo "[5] verificação"
OUT_ISSUES="$(fsck_issues "$OUT.part")"
if [ -n "$OUT_ISSUES" ] && [ "$OUT_ISSUES" != "$ORIG_ISSUES" ]; then
  echo "e2fsck da candidata com problema novo: '$OUT_ISSUES'" >&2; rm -f "$OUT.part"; exit 4
fi
echo "e2fsck da candidata: ${OUT_ISSUES:-limpo} (original: ${ORIG_ISSUES:-limpo})"
expect_meta "$OUT.part" /build.prop "$PROP_META"
expect_meta "$OUT.part" "$DEST_DIR" "$DIR_META"
expect_meta "$OUT.part" "$DEST_APK" "$APK_MODE 0 0"
[ "$(selinux "$OUT.part" /build.prop)" = "$PROP_CTX" ] || { echo "rótulo do build.prop errado" >&2; exit 4; }
[ "$(selinux "$OUT.part" "$DEST_DIR")" = "$DIR_CTX" ] || { echo "rótulo do diretório errado" >&2; exit 4; }
[ "$(selinux "$OUT.part" "$DEST_APK")" = "$APK_CTX" ] || { echo "rótulo do APK errado" >&2; exit 4; }
debugfs -R "stat $DEST_DIR" "$OUT.part" 2>/dev/null | grep -q 'Type: directory' || { echo "$DEST_DIR não é diretório" >&2; exit 4; }
debugfs -R "dump /build.prop $WORK/check.prop" "$OUT.part" 2>/dev/null; cmp "$WORK/check.prop" "$WORK/build.prop.new"
debugfs -R "dump $DEST_APK $WORK/check.apk" "$OUT.part" 2>/dev/null; cmp "$WORK/check.apk" "$APK_SRC"
if [ -s "$WORK/removes.tsv" ]; then
  while IFS=$'\t' read -r RP RPKG; do
    meta "$OUT.part" "/$RP" >/dev/null 2>&1 && { echo "remove_app: /$RP ainda existe" >&2; exit 4; }
    [ "$(meta "$OUT.part" "$REMOVED_ROOT/$RP")" = "$(meta "$ORIG" "/$RP")" ] || { echo "remove_app: metadado de $RP mudou ao mover" >&2; exit 4; }
  done < "$WORK/removes.tsv"
fi
NF=0
if [ -s "$WORK/files.tsv" ]; then
  while IFS=$'\t' read -r FP FSRC FMODE FU FG; do
    NF=$((NF+1)); expect_meta "$OUT.part" "/$FP" "$FMODE $FU $FG"
    [ "$(selinux "$OUT.part" "/$FP")" = "$(tr -d '\0' < "$WORK/ctx.f$NF")" ] || { echo "rótulo de /$FP errado" >&2; exit 4; }
    debugfs -R "dump /$FP $WORK/check.f" "$OUT.part" 2>/dev/null; cmp "$WORK/check.f" "$FSRC"
  done < "$WORK/files.tsv"
fi
for p in /bin/sh /bin/toolbox /bin/didisrv "$MODEL_DIR" "$MODEL_APK" /framework/framework-res.apk /lib/hw/gps.zkwAT6558R.so; do
  a="$(debugfs -R "stat $p" "$ORIG" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  b="$(debugfs -R "stat $p" "$OUT.part" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  [ "$a" = "$b" ] || { echo "metadado mudou em $p" >&2; exit 4; }
done
mv "$OUT.part" "$OUT"
sha256sum "$ORIG" "$APK_SRC" "$OUT" | tee "$OUT.sha256"
echo "OK: imagem candidata (NÃO gravada em lugar nenhum). Rode rom/check_images.sh para o diff lógico completo."
