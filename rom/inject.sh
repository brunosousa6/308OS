#!/usr/bin/env bash
# ROM 308 OS 7.1 (ADR-010, injeção mínima), parametrizada por receita JSON. Roda em Linux/WSL com e2fsprogs.
# Uso: rom/inject.sh <receita.json> <system.img original> <saida.img> [raiz_do_projeto] [apk]
#   apk (opcional): caminho do APK que substitui o "src" da receita; o SHA-256 da receita continua obrigatório (outro APK exige outra receita).
#   raiz_do_projeto: base para resolver "src" relativo da receita (padrão: pasta acima de rom/).
# O que a receita fornece (nada hardcoded aqui): APK (src + sha256), destino app|priv-app (campo "priv"),
# propriedades (set_prop) e o SHA-256 esperado do insumo (campo "image.orig_sha256").
# Nunca altera o original, nunca grava em dispositivo de bloco, nunca usa adb.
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
[ -e "$OUT" ] && { echo "recusado: $OUT já existe" >&2; exit 2; }
command -v debugfs >/dev/null && command -v e2fsck >/dev/null || { echo "precisa de e2fsprogs" >&2; exit 2; }

WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT

# --- lê a receita (python3 só como leitor de JSON) ---
python3 - "$RECIPE" "$ROOT" "$WORK" <<'PY'
import json, os, sys
recipe, root, work = sys.argv[1:4]
d = json.load(open(recipe, encoding="utf-8"))
ops = d["operations"]
apps = [o for o in ops if o.get("op") == "add_app"]
if len(apps) != 1:
    sys.exit("receita deve ter exatamente 1 add_app")
a = apps[0]
src = a["src"]
if not os.path.isabs(src):
    src = os.path.join(root, src)
for k in ("name", "sha256", "package"):
    if not a.get(k):
        sys.exit(f"add_app sem '{k}'")
meta = a.get("meta", {})
if int(meta.get("uid", 0)) != 0 or int(meta.get("gid", 0)) != 0:
    sys.exit("uid/gid do APK devem ser 0 nesta receita")
with open(os.path.join(work, "recipe.env"), "w") as f:
    f.write("APK_SRC=%r\nAPK_SHA=%r\nAPK_NAME=%r\nAPK_PKG=%r\nAPK_PRIV=%r\nAPK_MODE=%r\nORIG_SHA=%r\n" % (
        src, a["sha256"], a["name"], a["package"], "1" if a.get("priv") else "0",
        str(meta.get("mode", "0644")), d["image"]["orig_sha256"]))
bad = ("ro.product.", "ro.build.fingerprint", "ro.hardware", "ro.board.")
with open(os.path.join(work, "props.tsv"), "w") as f:
    for o in ops:
        if o.get("op") == "set_prop":
            if o["key"].startswith(bad):
                sys.exit(f"set_prop recusado (identidade do aparelho): {o['key']}")
            f.write(f"{o['key']}\t{o['value']}\n")
        elif o.get("op") != "add_app":
            sys.exit(f"operação não suportada por inject.sh: {o.get('op')}")
PY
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
cp "$ORIG" "$OUT.part"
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
debugfs -w -f "$WORK/cmds" "$OUT.part" > "$WORK/debugfs.log" 2>&1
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
for p in /bin/sh /bin/toolbox /bin/didisrv "$MODEL_DIR" "$MODEL_APK" /framework/framework-res.apk /lib/hw/gps.zkwAT6558R.so; do
  a="$(debugfs -R "stat $p" "$ORIG" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  b="$(debugfs -R "stat $p" "$OUT.part" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  [ "$a" = "$b" ] || { echo "metadado mudou em $p" >&2; exit 4; }
done
mv "$OUT.part" "$OUT"
sha256sum "$ORIG" "$APK_SRC" "$OUT" | tee "$OUT.sha256"
echo "OK: imagem candidata (NÃO gravada em lugar nenhum). Rode rom/check_images.sh para o diff lógico completo."
