#!/usr/bin/env bash
# ROM alfa 308 OS (ADR-010): injeção mínima numa CÓPIA do system.img original. Roda em Linux/WSL com e2fsprogs.
# Uso: rom/inject_alpha.sh <system.img original> <Os308Shell.apk> <saida.img>
# Nunca altera o original, nunca grava em dispositivo de bloco, nunca usa adb.
set -euo pipefail
ORIG="$1"; APK="$2"; OUT="$3"
EXPECTED_SHA256="$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["items"]["system"]["sha256"])' "$(dirname "$ORIG")/manifest.json")"

case "$OUT" in /dev/*) echo "recusado: saída é dispositivo" >&2; exit 2;; esac
[ -e "$OUT" ] && { echo "recusado: $OUT já existe" >&2; exit 2; }
command -v debugfs >/dev/null && command -v e2fsck >/dev/null || { echo "precisa de e2fsprogs" >&2; exit 2; }

echo "[1] conferindo o original pelo manifesto"
[ "$(sha256sum "$ORIG" | cut -d' ' -f1)" = "$EXPECTED_SHA256" ] || { echo "SHA-256 do original não confere" >&2; exit 3; }
e2fsck -fn "$ORIG" >/dev/null

WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
cp --sparse=always "$ORIG" "$OUT.part"

echo "[2] lendo build.prop e metadados originais"
debugfs -R "dump /build.prop $WORK/build.prop" "$ORIG" 2>/dev/null
read -r MODE UID_ GID_ < <(debugfs -R "stat /build.prop" "$ORIG" 2>/dev/null | awk '/Mode:/{m=$NF} /User:/{u=$2; g=$4} END{print m, u, g}')
debugfs -R "ls -p /" "$ORIG" 2>/dev/null | grep -q '/Os308Shell/' && { echo "Os308Shell já existe no original?" >&2; exit 3; }

echo "[3] novo build.prop (só 2 chaves)"
sed -e 's/^persist\.nwd\.launcher\.default=.*/persist.nwd.launcher.default=br.os308.shell/' "$WORK/build.prop" > "$WORK/build.prop.new"
grep -q '^persist.nwd.launcher.default=br.os308.shell$' "$WORK/build.prop.new"
echo 'ro.308os.rom=7.1-alpha' >> "$WORK/build.prop.new"

echo "[4] injeção (debugfs -w na cópia)"
PRIV_META="$(debugfs -R "stat /priv-app/Settings" "$ORIG" 2>/dev/null | awk '/User:/{print $2, $4}')"
cat > "$WORK/cmds" <<EOF
rm /build.prop
write $WORK/build.prop.new /build.prop
set_inode_field /build.prop mode 0100$MODE
set_inode_field /build.prop uid $UID_
set_inode_field /build.prop gid $GID_
mkdir /priv-app/Os308Shell
set_inode_field /priv-app/Os308Shell mode 040755
set_inode_field /priv-app/Os308Shell uid ${PRIV_META%% *}
set_inode_field /priv-app/Os308Shell gid ${PRIV_META##* }
write $APK /priv-app/Os308Shell/Os308Shell.apk
set_inode_field /priv-app/Os308Shell/Os308Shell.apk mode 0100644
set_inode_field /priv-app/Os308Shell/Os308Shell.apk uid 0
set_inode_field /priv-app/Os308Shell/Os308Shell.apk gid 0
EOF
debugfs -w -f "$WORK/cmds" "$OUT.part"

echo "[5] verificação"
e2fsck -fn "$OUT.part"
echo "bytes diferentes do original: $(cmp -l "$ORIG" "$OUT.part" | wc -l) (esperado: só metadados do ext4 + 2 arquivos)"
for p in /bin/sh /bin/toolbox /xbin/su /bin/didisrv /priv-app/Settings /framework/framework-res.apk; do
  a="$(debugfs -R "stat $p" "$ORIG" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  b="$(debugfs -R "stat $p" "$OUT.part" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  [ "$a" = "$b" ] || { echo "metadado mudou em $p" >&2; exit 4; }
done
debugfs -R "dump /build.prop $WORK/check.prop" "$OUT.part" 2>/dev/null; cmp "$WORK/check.prop" "$WORK/build.prop.new"
debugfs -R "dump /priv-app/Os308Shell/Os308Shell.apk $WORK/check.apk" "$OUT.part" 2>/dev/null; cmp "$WORK/check.apk" "$APK"
debugfs -R "stat /priv-app/Os308Shell/Os308Shell.apk" "$OUT.part" 2>/dev/null | grep -E "Mode|User"
mv "$OUT.part" "$OUT"
sha256sum "$ORIG" "$APK" "$OUT" | tee "$OUT.sha256"
echo "OK: imagem candidata (NÃO gravada em lugar nenhum)."
