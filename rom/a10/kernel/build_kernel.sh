#!/usr/bin/env bash
# Build reproduzivel do kernel mainline para a K2001N (Allwinner T3/R40).
# RESULTADO: kernel mainline compilado, NUNCA bootado na K2001N. Nao grava nada
# em dispositivo algum. Executar dentro do WSL (disco do WSL, NAO /mnt/c):
#   wsl -d Ubuntu -u root -- bash -lc 'bash /mnt/c/308OS/rom/a10/kernel/build_kernel.sh'
# Documentacao: docs/firmware/A10_BUILD.md
set -euo pipefail

KERNEL_TAG="v6.12.120"
KERNEL_COMMIT="fa3ff5a9ce6f5ada4510bda0d8b891018a0be4b7"   # commit apontado pela tag (tag anotada: 365082d7753d7bc2c5abe62252acfc50e1aaf8d7)
KERNEL_URL="https://git.kernel.org/pub/scm/linux/kernel/git/stable/linux.git"
JOBS="${JOBS:-4}"

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORK="${WORK:-/root/k2001n}"
SRC="$WORK/linux-${KERNEL_TAG#v}"
# TCON_VARIANT=2026-11: variante EXPERIMENTAL do TCON-LCD (serie de 2026-11-26) no lugar da linha de base
# (patches/0001 e 0002). Saida separada; ver patches-experimental/ e docs/firmware/A10_BUILD.md.
TCON_VARIANT="${TCON_VARIANT:-}"
if [ -n "$TCON_VARIANT" ]; then OUT="${OUT:-$WORK/out-tcon-$TCON_VARIANT}"; fi
OUT="${OUT:-$WORK/out}"
# Copia final dos artefatos (pasta ignorada pelo Git). Vazio = nao copiar.
DEST="${DEST:-/mnt/c/308OS/firmware/builds/a10-kernel}"

case "$WORK" in /mnt/*) echo "ERRO: WORK deve estar no disco do WSL, nao em /mnt/*" >&2; exit 2;; esac

# Reprodutibilidade
export ARCH=arm
export CROSS_COMPILE=arm-linux-gnueabihf-
export KBUILD_BUILD_TIMESTAMP="Thu Jan  1 00:00:00 UTC 1970"
export KBUILD_BUILD_USER="k2001n"
export KBUILD_BUILD_HOST="308os"
export LC_ALL=C

for t in git make bc bison flex dtc cpp "${CROSS_COMPILE}gcc"; do
  command -v "$t" >/dev/null || { echo "ERRO: falta '$t' (apt install build-essential gcc-arm-linux-gnueabihf bc bison flex libssl-dev libelf-dev u-boot-tools device-tree-compiler git)" >&2; exit 2; }
done

mkdir -p "$WORK" "$OUT"
if [ ! -d "$SRC/.git" ]; then
  git clone --depth 1 --branch "$KERNEL_TAG" "$KERNEL_URL" "$SRC"
fi
cd "$SRC"
HEAD_SHA="$(git rev-parse HEAD)"
if [ "$HEAD_SHA" != "$KERNEL_COMMIT" ]; then
  echo "ERRO: HEAD $HEAD_SHA != $KERNEL_COMMIT fixado para $KERNEL_TAG" >&2; exit 3
fi

DTS_DIR=arch/arm/boot/dts/allwinner
APPLIED=()   # patches aplicados POR ESTE script (so estes sao revertidos ao sair)
cleanup() {
  git checkout -q -- "$DTS_DIR/Makefile" 2>/dev/null || true
  rm -f "$DTS_DIR/sun8i-t3-k2001n.dts" "$DTS_DIR/sun8i-r40-tcon-lcd.dtsi"
  local i
  for ((i=${#APPLIED[@]}-1; i>=0; i--)); do git apply -R "${APPLIED[$i]}" 2>/dev/null || true; done
  APPLIED=()
}
trap cleanup EXIT
cleanup
# Patches do 308 OS (rom/a10/kernel/patches/*.patch), idempotente: ja aplicado (reverso
# confere) = pula; aplicavel = aplica no working tree (revertido ao sair); senao erro.
PATCH_LOG=""
PATCH_LIST=()
for p in "$HERE"/patches/*.patch; do
  [ -e "$p" ] || continue
  # na variante, 0001/0002 (TCON-LCD da linha de base) sao substituidos pelos do diretorio experimental
  if [ -n "$TCON_VARIANT" ]; then case "$(basename "$p")" in 0001-*|0002-*) continue;; esac; fi
  PATCH_LIST+=("$p")
done
if [ -n "$TCON_VARIANT" ]; then
  for p in "$HERE/patches-experimental/tcon-$TCON_VARIANT"/*.patch; do
    [ -e "$p" ] || { echo "ERRO: variante $TCON_VARIANT sem patches" >&2; exit 2; }
    PATCH_LIST+=("$p")
  done
fi
for p in "${PATCH_LIST[@]}"; do
  if git apply --check -R "$p" 2>/dev/null; then st="ja-aplicado"
  elif git apply --check "$p" 2>/dev/null; then git apply "$p"; APPLIED+=("$p"); st="aplicado-pelo-script"
  else echo "ERRO: patch nao aplica nem esta aplicado: $p" >&2; exit 6; fi
  PATCH_LOG="$PATCH_LOG$(basename "$p")=$(sha256sum "$p" | cut -d' ' -f1)($st);"
done
# Instala o DTS da placa e o dtsi do TCON-LCD na arvore (revertidos ao sair) e registra o dtb no Makefile.
cp "$HERE/sun8i-t3-k2001n.dts" "$HERE/sun8i-r40-tcon-lcd.dtsi" "$DTS_DIR/"
awk '{print} /sun8i-t3-cqa3t-bv3\.dtb/ {print "	sun8i-t3-k2001n.dtb \\"}' "$DTS_DIR/Makefile" > "$DTS_DIR/Makefile.new" && mv "$DTS_DIR/Makefile.new" "$DTS_DIR/Makefile"
grep -q 'sun8i-t3-k2001n.dtb' "$DTS_DIR/Makefile" || { echo "ERRO: nao registrou o dtb no Makefile" >&2; exit 4; }

B="$OUT/build"
rm -rf "$B"; mkdir -p "$B"
M="make -C $SRC O=$B"

START=$(date +%s)
$M sunxi_defconfig
KCONFIG_CONFIG="$B/.config" "$SRC/scripts/kconfig/merge_config.sh" -m -O "$B" "$B/.config" "$HERE/k2001n.config" >/dev/null
$M olddefconfig

# Falha se o merge descartou qualquer simbolo do fragmento (dependencia nao satisfeita).
missing=0
while IFS= read -r line; do
  case "$line" in ''|\#*) continue;; esac
  grep -qxF "$line" "$B/.config" || { echo "SIMBOLO DESCARTADO/ALTERADO: $line" >&2; missing=1; }
done < "$HERE/k2001n.config"
[ "$missing" = 0 ] || { echo "ERRO: .config final nao contem todo o fragmento" >&2; exit 5; }

$M -j"$JOBS" zImage dtbs
END=$(date +%s)

# Verificacoes extras (nao alteram os artefatos). Os patches so existem na arvore durante este
# script, entao o W=1 tem de rodar aqui: driver PWM experimental (patches/0003) e o DTS da K2001N.
W1_NOTE=""
if [ -f drivers/pwm/pwm-sun8i-r40.c ]; then
  touch drivers/pwm/pwm-sun8i-r40.c
  $M W=1 drivers/pwm/pwm-sun8i-r40.o >"$OUT/pwm_w1.log" 2>&1 || { tail -30 "$OUT/pwm_w1.log" >&2; echo "ERRO: pwm-sun8i-r40.o falhou com W=1" >&2; exit 7; }
  W1_NOTE="pwm-sun8i-r40.o W=1: $(grep -c 'warning:' "$OUT/pwm_w1.log" || true) avisos; "
fi
touch "$DTS_DIR/sun8i-t3-k2001n.dts"
$M W=1 allwinner/sun8i-t3-k2001n.dtb >"$OUT/dts_w1.log" 2>&1 || { tail -30 "$OUT/dts_w1.log" >&2; echo "ERRO: sun8i-t3-k2001n.dtb falhou com W=1" >&2; exit 8; }
W1_NOTE="${W1_NOTE}sun8i-t3-k2001n.dtb W=1: $(grep -c -i 'warning' "$OUT/dts_w1.log" || true) avisos (dtc -W; dtbs_check indisponivel: sem dtschema no apt)"

# Coleta de artefatos
A="$OUT/artifacts"; rm -rf "$A"; mkdir -p "$A"
cp "$B/arch/arm/boot/zImage" "$A/zImage"
cp "$B"/arch/arm/boot/dts/allwinner/sun8i-r40-*.dtb "$B"/arch/arm/boot/dts/allwinner/sun8i-t3-*.dtb "$A/"
cp "$B/.config" "$A/config-6.12.120-k2001n"
{
  echo "kernel_tag=$KERNEL_TAG"
  echo "kernel_commit=$HEAD_SHA"
  echo "fragment_sha256=$(sha256sum "$HERE/k2001n.config" | cut -d' ' -f1)"
  echo "dts_sha256=$(sha256sum "$HERE/sun8i-t3-k2001n.dts" | cut -d' ' -f1)"
  echo "tcon_lcd_dtsi_sha256=$(sha256sum "$HERE/sun8i-r40-tcon-lcd.dtsi" | cut -d' ' -f1)"
  echo "patches=$PATCH_LOG"
  echo "w1=$W1_NOTE"
  echo "toolchain=$(dpkg-query -W gcc-arm-linux-gnueabihf 2>/dev/null | tr '\t' ' ') / $(${CROSS_COMPILE}gcc --version | head -1)"
  echo "dtc=$(dtc --version)"
  echo "jobs=$JOBS"
  echo "build_seconds=$((END-START))"
  echo "rotulo=kernel mainline compilado, NUNCA bootado na K2001N"
} > "$A/BUILD_INFO.txt"
( cd "$A" && sha256sum zImage *.dtb config-6.12.120-k2001n BUILD_INFO.txt > SHA256SUMS )
cat "$A/SHA256SUMS"
echo "Artefatos: $A"

if [ -n "$DEST" ]; then
  mkdir -p "$DEST"
  cp "$A"/* "$DEST"/
  echo "Copiado para $DEST"
fi
