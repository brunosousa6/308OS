#!/usr/bin/env bash
# Compila BusyBox ARMv7 estatico a partir da receita (busybox.recipe). Executar no WSL:
#   wsl -d Ubuntu -u root -- bash /mnt/c/308OS/rom/a10/qemu/build_busybox.sh
# Nao toca em dispositivo algum. Build no disco do WSL (/root/bb308), saida copiada para o cache fora do Git.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. <(grep -E '^[A-Z0-9_]+=' "$HERE/busybox.recipe" | sed -E 's/^([A-Z0-9_]+)=(.*)$/\1="\2"/')
CACHE_WSL="/mnt/$(echo "${CACHE_DIR%%:*}" | tr 'A-Z' 'a-z')${CACHE_DIR#*:}"
mkdir -p "$CACHE_WSL"
TB="$CACHE_WSL/busybox-$VERSION.tar.bz2"
[ -f "$TB" ] || curl -fsSL -m 300 -o "$TB" "$URL"
GOT="$(sha256sum "$TB" | cut -d' ' -f1)"
[ "$GOT" = "$TARBALL_SHA256" ] || { echo "ERRO: SHA-256 do tarball $GOT != $TARBALL_SHA256" >&2; exit 3; }
W=/root/bb308; rm -rf "$W"; mkdir -p "$W"; tar -xjf "$TB" -C "$W"
cd "$W/busybox-$VERSION"
export ARCH=arm CROSS_COMPILE=arm-linux-gnueabihf- KBUILD_BUILD_TIMESTAMP="Thu Jan  1 00:00:00 UTC 1970" LC_ALL=C
make defconfig >/dev/null
for kv in $CONFIG_OVERRIDES; do k="${kv%%=*}"; v="${kv#*=}"
  sed -i "/^# $k is not set/d;/^$k=/d" .config
  if [ "$v" = n ]; then echo "# $k is not set" >> .config; else echo "$k=$v" >> .config; fi
done
{ yes "" || true; } | make oldconfig >/dev/null || true
make -j"${JOBS:-8}" EXTRA_CFLAGS="-march=armv7-a+fp -Os" >/dev/null
arm-linux-gnueabihf-strip -o "$CACHE_WSL/$OUTPUT_NAME" busybox
file "$CACHE_WSL/$OUTPUT_NAME" || true
sha256sum "$CACHE_WSL/$OUTPUT_NAME" | tee "$CACHE_WSL/$OUTPUT_NAME.sha256"
