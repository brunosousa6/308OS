#!/usr/bin/env bash
# ROM alfa 308 OS (ADR-010): injeção mínima numa CÓPIA do system.img original. Roda em Linux/WSL com e2fsprogs.
# Uso: rom/inject_alpha.sh <system.img original> <Os308Shell.apk> <saida.img>
# Nunca altera o original, nunca grava em dispositivo de bloco, nunca usa adb.
# STATUS: NÃO EXECUTADO ainda (sem Linux no PC). Revisar a saída da 1ª execução linha a linha.
set -euo pipefail
ORIG="$1"; APK="$2"; OUT="$3"
EXPECTED_SHA256="$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["items"]["system"]["sha256"])' "$(dirname "$ORIG")/manifest.json")"

case "$OUT" in /dev/*) echo "recusado: saída é dispositivo" >&2; exit 2;; esac
[ -e "$OUT" ] && { echo "recusado: $OUT já existe" >&2; exit 2; }
command -v debugfs >/dev/null && command -v e2fsck >/dev/null || { echo "precisa de e2fsprogs" >&2; exit 2; }

# meta <imagem> <caminho> -> "MODO_OCTAL UID GID" (MODO = 4 dígitos de permissão, ex.: 0644)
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

# Problemas que o e2fsck aponta (sem corrigir). Só "Padding at end of inode bitmap is not set" é tolerado:
# artefato conhecido das imagens do make_ext4fs do Android, já presente no original (2026-11-30).
fsck_issues() { e2fsck -fn "$1" 2>&1 | grep -E '\? no$' | sort -u || true; }
TOLERATED='Padding at end of inode bitmap is not set. Fix? no'

echo "[1] conferindo o original pelo manifesto"
[ "$(sha256sum "$ORIG" | cut -d' ' -f1)" = "$EXPECTED_SHA256" ] || { echo "SHA-256 do original não confere" >&2; exit 3; }
ORIG_ISSUES="$(fsck_issues "$ORIG")"
if [ -n "$ORIG_ISSUES" ] && [ "$ORIG_ISSUES" != "$TOLERATED" ]; then echo "original com problemas inesperados: $ORIG_ISSUES" >&2; exit 3; fi
echo "e2fsck do original: ${ORIG_ISSUES:-limpo}"

WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
cp --sparse=always "$ORIG" "$OUT.part"

echo "[2] lendo build.prop e metadados originais"
debugfs -R "dump /build.prop $WORK/build.prop" "$ORIG" 2>/dev/null
PROP_META="$(meta "$ORIG" /build.prop)"; read -r PMODE PUID PGID <<<"$PROP_META"
PRIV_META="$(meta "$ORIG" /priv-app/Settings)"; read -r DMODE DUID DGID <<<"$PRIV_META"
echo "build.prop: $PROP_META · priv-app/Settings: $PRIV_META"
if debugfs -R "ls -p /priv-app" "$ORIG" 2>/dev/null | grep -q '/Os308Shell/'; then echo "Os308Shell já existe no original?" >&2; exit 3; fi

echo "[3] novo build.prop (só 2 chaves)"
sed -e 's/^persist\.nwd\.launcher\.default=.*/persist.nwd.launcher.default=br.os308.shell/' "$WORK/build.prop" > "$WORK/build.prop.new"
grep -q '^persist.nwd.launcher.default=br.os308.shell$' "$WORK/build.prop.new"
echo 'ro.308os.rom=7.1-alpha' >> "$WORK/build.prop.new"
[ "$(diff "$WORK/build.prop" "$WORK/build.prop.new" | grep -c '^[<>]')" = 3 ] || { echo "diff do build.prop inesperado" >&2; exit 3; }

echo "[4] injeção (debugfs -w na cópia)"
cat > "$WORK/cmds" <<EOF
rm /build.prop
write $WORK/build.prop.new /build.prop
set_inode_field /build.prop mode 0100$PMODE
set_inode_field /build.prop uid $PUID
set_inode_field /build.prop gid $PGID
mkdir /priv-app/Os308Shell
set_inode_field /priv-app/Os308Shell mode 040$DMODE
set_inode_field /priv-app/Os308Shell uid $DUID
set_inode_field /priv-app/Os308Shell gid $DGID
write $APK /priv-app/Os308Shell/Os308Shell.apk
set_inode_field /priv-app/Os308Shell/Os308Shell.apk mode 0100644
set_inode_field /priv-app/Os308Shell/Os308Shell.apk uid 0
set_inode_field /priv-app/Os308Shell/Os308Shell.apk gid 0
EOF
# debugfs não muda o código de saída quando um comando falha: checar a saída.
debugfs -w -f "$WORK/cmds" "$OUT.part" > "$WORK/debugfs.log" 2>&1
if grep -Eiq 'error|invalid|not found|couldn|cannot|unknown|usage' "$WORK/debugfs.log"; then
  cat "$WORK/debugfs.log" >&2; echo "debugfs relatou erro; imagem descartada" >&2; rm -f "$OUT.part"; exit 5
fi

echo "[5] verificação"
OUT_ISSUES="$(fsck_issues "$OUT.part")"
# Pode ter os mesmos avisos do original ou menos (o debugfs regrava os bitmaps e acerta o padding), nunca um novo.
if [ -n "$OUT_ISSUES" ] && [ "$OUT_ISSUES" != "$ORIG_ISSUES" ]; then
  echo "e2fsck da candidata com problema novo: '$OUT_ISSUES'" >&2; rm -f "$OUT.part"; exit 4
fi
echo "e2fsck da candidata: ${OUT_ISSUES:-limpo} (original: ${ORIG_ISSUES:-limpo})"
expect_meta "$OUT.part" /build.prop "$PROP_META"
expect_meta "$OUT.part" /priv-app/Os308Shell "$PRIV_META"
expect_meta "$OUT.part" /priv-app/Os308Shell/Os308Shell.apk "0644 0 0"
debugfs -R "dump /build.prop $WORK/check.prop" "$OUT.part" 2>/dev/null; cmp "$WORK/check.prop" "$WORK/build.prop.new"
debugfs -R "dump /priv-app/Os308Shell/Os308Shell.apk $WORK/check.apk" "$OUT.part" 2>/dev/null; cmp "$WORK/check.apk" "$APK"
for p in /bin/sh /bin/toolbox /bin/didisrv /priv-app/Settings /framework/framework-res.apk /lib/hw/gps.zkwAT6558R.so; do
  a="$(debugfs -R "stat $p" "$ORIG" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  b="$(debugfs -R "stat $p" "$OUT.part" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  [ "$a" = "$b" ] || { echo "metadado mudou em $p" >&2; exit 4; }
done
# Contagem leve de blocos de 4 KiB diferentes (cmp -l sobre 2 GiB esgotou a memória em 2026-11-30).
python3 - "$ORIG" "$OUT.part" <<'PY'
import sys
B = 4096; n = 0; total = 0
with open(sys.argv[1], "rb") as a, open(sys.argv[2], "rb") as b:
    while True:
        x = a.read(B * 256); y = b.read(B * 256)
        if not x and not y: break
        for i in range(0, max(len(x), len(y)), B):
            total += 1
            if x[i:i+B] != y[i:i+B]: n += 1
print(f"blocos de 4 KiB diferentes do original: {n} de {total} (esperado: metadados do ext4 + 2 arquivos)")
PY
mv "$OUT.part" "$OUT"
sha256sum "$ORIG" "$APK" "$OUT" | tee "$OUT.sha256"
echo "OK: imagem candidata (NÃO gravada em lugar nenhum)."
