#!/usr/bin/env bash
# Wi-Fi XR829: baixa a fonte PINADA, confere o hash, aplica patches/*.patch e compila xr829.ko
# fora da arvore contra o kernel mainline 6.12.120 ARMv7 (o mesmo do build_kernel.sh).
# RESULTADO: modulo COMPILADO. NAO carregado nem testado em hardware; nada e gravado em dispositivo.
# Executar no WSL, no disco do WSL (nao /mnt/c):
#   wsl -d Ubuntu -u root -- bash /mnt/c/308OS/rom/a10/drivers/xr829/wifi/build.sh
# Documentacao: docs/firmware/XR829_PORT.md
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=SOURCE.pin
. "$HERE/SOURCE.pin"

WORK="${WORK:-/root/xr829-build}"                     # fontes + cache (disco do WSL)
KSRC="${KSRC:-/root/k2001n/linux-6.12.120}"           # arvore do kernel (NAO e modificada)
KOUT="${KOUT:-/root/k2001n/out-xr829}"                # saida O= PROPRIA (nao toca /root/k2001n/out)
KREF="${KREF:-/root/k2001n/out/build}"                # build de referencia: .config e vmlinux.symvers (so leitura)
DEST="${DEST:-/mnt/c/308OS/firmware/builds/a10-bench-20261205/xr829}"   # fora do Git; vazio = nao copiar
JOBS="${JOBS:-4}"

case "$WORK" in /mnt/*) echo "ERRO: WORK deve estar no disco do WSL, nao em /mnt/*" >&2; exit 2;; esac
for t in curl tar patch make sha256sum modinfo arm-linux-gnueabihf-gcc; do
  command -v "$t" >/dev/null || { echo "ERRO: falta '$t'" >&2; exit 2; }
done
[ -f "$KSRC/Makefile" ] || { echo "ERRO: kernel nao encontrado em $KSRC" >&2; exit 2; }

export ARCH=arm CROSS_COMPILE=arm-linux-gnueabihf- LC_ALL=C

# --- 1. kernel pronto para modulos externos (O= separado) ---------------------------------
if [ ! -f "$KOUT/include/generated/autoconf.h" ]; then
  [ -f "$KREF/.config" ] || { echo "ERRO: sem $KREF/.config (rode rom/a10/kernel/build_kernel.sh antes)" >&2; exit 3; }
  [ -f "$KREF/vmlinux.symvers" ] || { echo "ERRO: sem $KREF/vmlinux.symvers (kernel nao foi ligado)" >&2; exit 3; }
  mkdir -p "$KOUT"
  cp "$KREF/.config" "$KOUT/.config"
  make -C "$KSRC" O="$KOUT" olddefconfig >"$KOUT/prep.log" 2>&1
  make -C "$KSRC" O="$KOUT" -j"$JOBS" modules_prepare >>"$KOUT/prep.log" 2>&1
  cp "$KREF/vmlinux.symvers" "$KOUT/Module.symvers"
fi
KREL="$(cat "$KOUT/include/config/kernel.release")"
[ "$KREL" = "$KERNEL_RELEASE_EXPECTED" ] || { echo "ERRO: kernel.release=$KREL != $KERNEL_RELEASE_EXPECTED" >&2; exit 3; }

# --- 2. fonte pinada ------------------------------------------------------------------------
mkdir -p "$WORK/cache"
TB="$WORK/cache/xr829-$XR829_COMMIT.tar.gz"
[ -s "$TB" ] || curl -fsSL -m 300 -o "$TB" "$XR829_TARBALL_URL"
TB_SHA="$(sha256sum "$TB" | cut -d' ' -f1)"
[ "$TB_SHA" = "$XR829_TARBALL_SHA256" ] || echo "AVISO: sha256 do tar.gz difere do pin ($TB_SHA); o que vale e o hash da arvore" >&2

SRC="$WORK/src"
rm -rf "$SRC"; mkdir -p "$SRC"
tar xzf "$TB" -C "$SRC" --strip-components=1
rm -rf "$SRC/firmware" "$SRC/README.md" "$SRC/.HEAD_SHA"       # blobs de terceiros: descartados
N="$(cd "$SRC" && find . -type f | wc -l)"
H="$(cd "$SRC" && LC_ALL=C find . -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum | sha256sum | cut -d' ' -f1)"
[ "$N" = "$XR829_TREE_FILES" ] && [ "$H" = "$XR829_TREE_SHA256" ] \
  || { echo "ERRO: arvore diverge do pin (arquivos=$N hash=$H)" >&2; exit 4; }

# --- 3. patches (em ordem; falha = para) -------------------------------------------------
PLOG=""
for p in "$HERE"/patches/*.patch; do
  patch -p1 --dry-run -s -d "$SRC" <"$p" >/dev/null || { echo "ERRO: nao aplica: $p" >&2; exit 5; }
  patch -p1 -s --no-backup-if-mismatch -d "$SRC" <"$p"
  PLOG="$PLOG$(basename "$p")=$(sha256sum "$p" | cut -d' ' -f1);"
done

# --- 4. compilacao -------------------------------------------------------------------------------
LOG="$WORK/build.log"
START=$(date +%s)
make -C "$KSRC" O="$KOUT" M="$SRC" -j"$JOBS" CONFIG_XR829_WLAN=m modules >"$LOG" 2>&1 \
  || { grep -E 'error|ERROR' "$LOG" | head -30 >&2; echo "ERRO: compilacao falhou (log: $LOG)" >&2; exit 6; }
END=$(date +%s)
KO="$SRC/xr829.ko"
[ -f "$KO" ] || { echo "ERRO: xr829.ko nao gerado" >&2; exit 6; }
NWARN="$(grep -c 'warning:' "$LOG" || true)"

# --- 5. verificacoes do modulo ---------------------------------------------------------------
VM="$(modinfo -F vermagic "$KO" | sed 's/[[:space:]]*$//')"
[ "$VM" = "$VERMAGIC_EXPECTED" ] || { echo "ERRO: vermagic '$VM' != '$VERMAGIC_EXPECTED'" >&2; exit 7; }
modinfo -F alias "$KO" | grep -qxF 'sdio:c*v0A9Ed2282*' || { echo "ERRO: sem alias sdio:c*v0A9Ed2282*" >&2; exit 7; }
arm-linux-gnueabihf-readelf -h "$KO" | grep -q 'Machine:.*ARM' || { echo "ERRO: nao e ARM" >&2; exit 7; }
# simbolos nao resolvidos contra vmlinux (modpost ja falharia); registra a contagem
NUND="$(arm-linux-gnueabihf-nm -u "$KO" | wc -l)"

# --- 6. artefatos (fora do Git) ----------------------------------------------------------------------
if [ -n "$DEST" ]; then
  mkdir -p "$DEST"
  cp "$KO" "$DEST/xr829.ko"
  cp "$LOG" "$DEST/xr829-build.log"
  {
    echo "XR829 Wi-Fi (out-of-tree) -- COMPILADO, NAO VALIDADO NA PLACA (nunca carregado nem testado)"
    echo "data=$(date -u +%FT%TZ)  tempo_compilacao=$((END-START))s  avisos=$NWARN  simbolos_indefinidos(nm -u)=$NUND"
    echo "fonte=$XR829_REPO@$XR829_BRANCH commit=$XR829_COMMIT tree_sha256=$XR829_TREE_SHA256"
    echo "kernel=$KREL vermagic='$VM'  gcc=$(arm-linux-gnueabihf-gcc -dumpfullversion)"
    echo "patches=$PLOG"
  } >"$DEST/XR829_WIFI_BUILD_INFO.txt"
  ( cd "$DEST" && grep -v ' xr829\.ko$\| xr829-build\.log$\| XR829_WIFI_BUILD_INFO\.txt$' SHA256SUMS 2>/dev/null > SHA256SUMS.new || true
    sha256sum xr829.ko xr829-build.log XR829_WIFI_BUILD_INFO.txt >> SHA256SUMS.new; mv SHA256SUMS.new SHA256SUMS )
  echo "artefatos em $DEST"
fi
echo "OK xr829.ko sha256=$(sha256sum "$KO" | cut -d' ' -f1) avisos=$NWARN vermagic='$VM'"
