#!/usr/bin/env bash
# Build reproduzivel do U-Boot (SPL + proper) para a K2001N (Allwinner T3/R40).
# RESULTADO: BOOT EXPERIMENTAL NAO COMPROVADO NA K2001N. So compila; NAO grava nada em
# dispositivo algum (sem eMMC, sem SD, sem FEL, sem USB). Rodar dentro do WSL, no disco do WSL:
#   wsl -d Ubuntu -u root -- bash /mnt/c/308OS/rom/a10/uboot/build_uboot.sh [lpddr3|ddr3|all]
# Documentacao: docs/firmware/A10_BUILD.md (secao C2) e docs/firmware/UBOOT_DRAM_TRANSLATION.md
set -euo pipefail

UBOOT_TAG="v2026.10"
UBOOT_COMMIT="5508406582f6f7120dce0c4b3059819a41788db2"   # commit apontado pela tag (conferido apos o clone)
UBOOT_URL="https://github.com/u-boot/u-boot"
JOBS="${JOBS:-4}"
VARIANTS="${1:-all}"

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORK="${WORK:-/root/k2001n}"
SRC="$WORK/u-boot"
OUT="${OUT:-$WORK/uboot-out}"
# Copia final dos artefatos (pasta ignorada pelo Git). Vazio = nao copiar.
DEST="${DEST:-}"

case "$WORK" in /mnt/*) echo "ERRO: WORK deve estar no disco do WSL, nao em /mnt/*" >&2; exit 2;; esac

export ARCH=arm
export CROSS_COMPILE=arm-linux-gnueabihf-
export KBUILD_BUILD_TIMESTAMP="Thu Jan  1 00:00:00 UTC 1970"
export KBUILD_BUILD_USER="k2001n"
export KBUILD_BUILD_HOST="308os"
export SOURCE_DATE_EPOCH=0
export LC_ALL=C
unset BL31 SCP   # ARMv7 (sun8i): sem BL31/SCP

for t in make bc bison flex dtc swig python3 mkimage dumpimage "${CROSS_COMPILE}gcc"; do
  command -v "$t" >/dev/null || { echo "ERRO: falta '$t' (apt install build-essential gcc-arm-linux-gnueabihf bc bison flex swig python3-dev python3-libfdt python3-pyelftools python3-setuptools libssl-dev libgnutls28-dev uuid-dev u-boot-tools device-tree-compiler)" >&2; exit 2; }
done
python3 -c 'import libfdt, elftools' 2>/dev/null || { echo "ERRO: faltam python3-libfdt / python3-pyelftools (binman)" >&2; exit 2; }

mkdir -p "$WORK" "$OUT"
if [ ! -d "$SRC/.git" ]; then
  git clone --depth 1 --branch "$UBOOT_TAG" "$UBOOT_URL" "$SRC"
fi
cd "$SRC"
HEAD_SHA="$(git rev-parse HEAD)"
if [ "$HEAD_SHA" != "$UBOOT_COMMIT" ]; then
  echo "ERRO: HEAD $HEAD_SHA != $UBOOT_COMMIT fixado para $UBOOT_TAG" >&2; exit 3
fi

APPLIED=()   # patches aplicados POR ESTE script (so estes sao revertidos ao sair)
cleanup() {
  rm -f configs/k2001n_defconfig configs/k2001n_ddr3_defconfig arch/arm/dts/sun8i-t3-k2001n.dts
  local i
  for ((i=${#APPLIED[@]}-1; i>=0; i--)); do git apply -R "${APPLIED[$i]}" 2>/dev/null || true; done
  APPLIED=()
}
trap cleanup EXIT
cleanup

PATCH_LOG=""
for p in "$HERE"/patches/*.patch; do
  [ -e "$p" ] || continue
  if git apply -R --check "$p" 2>/dev/null; then
    PATCH_LOG+="$(basename "$p"): ja aplicado (pulado)"$'\n'
  elif git apply --check "$p" 2>/dev/null; then
    git apply "$p"; APPLIED+=("$p")
    PATCH_LOG+="$(basename "$p"): aplicado"$'\n'
  else
    echo "ERRO: patch $p nao aplica sobre $UBOOT_TAG" >&2; exit 4
  fi
done
install -m 0644 "$HERE/configs/k2001n_defconfig" "$HERE/configs/k2001n_ddr3_defconfig" configs/
install -m 0644 "$HERE/dts/sun8i-t3-k2001n.dts" arch/arm/dts/

build_one() {   # $1 = lpddr3|ddr3
  local v="$1" cfg o
  case "$v" in lpddr3) cfg=k2001n_defconfig;; ddr3) cfg=k2001n_ddr3_defconfig;; *) echo "variante invalida: $v" >&2; exit 2;; esac
  o="$OUT/$v"
  rm -rf "$o"; mkdir -p "$o"
  make O="$o" "$cfg" >"$o/defconfig.log" 2>&1
  # Falha se o Kconfig descartou/alterou qualquer linha CONFIG_ do defconfig (dependencia nao satisfeita)
  local line missing=0
  while IFS= read -r line; do
    case "$line" in CONFIG_*) grep -qxF "$line" "$o/.config" || { echo "SIMBOLO DESCARTADO/ALTERADO: $line" >&2; missing=1; };; esac
  done < "$HERE/configs/$cfg"
  [ "$missing" = 0 ] || { echo "ERRO: .config final nao contem todo o defconfig ($cfg)" >&2; return 5; }
  make O="$o" -j"$JOBS" >"$o/build.log" 2>&1 || { tail -40 "$o/build.log" >&2; echo "FALHA no build $v" >&2; return 1; }
  grep -E '^CONFIG_(AXP[A-Z0-9_]*_VOLT|AXP[0-9]+_POWER|DRAM_[A-Z0-9_]+|SUNXI_DRAM_[A-Z0-9_]+|SPL_PAD_TO|TEXT_BASE|SPL_TEXT_BASE|SYS_TEXT_BASE|SPL_MAX_SIZE|MMC_SUNXI_SLOT_EXTRA|DEFAULT_DEVICE_TREE|OF_UPSTREAM)=' "$o/.config" | sort > "$o/effective_config.txt"
  # Politica de PMIC contra a leitura viva (nunca aborta o build; o resultado vai para DEV_ONLY_DO_NOT_FLASH.txt)
  local pmic_rc=0
  python3 "$HERE/check_pmic_policy.py" "$o/.config" --live "${PMIC_LIVE:-$HERE/../../../diagnostics/session_20261130_174049/hw_a10_readonly.txt}" --out "$o/pmic_policy.txt" || pmic_rc=$?
  {
    echo "DEV-ONLY - NAO GRAVAR (PMIC nao validado). Variante: $v. check_pmic_policy.py rc=$pmic_rc (0=sem divergencia, 2=trilhos em risco, 3=nao verificavel, 4=config ilegivel)."
    echo "Boot experimental NAO comprovado na K2001N; ver docs/firmware/DRAM_PMIC_REPORT.md."
    [ -f "$o/pmic_policy.txt" ] && cat "$o/pmic_policy.txt"
  } > "$o/DEV_ONLY_DO_NOT_FLASH.txt"
  python3 "$HERE/verify_sunxi_image.py" "$o/u-boot-sunxi-with-spl.bin" --config "$o/.config" --spl "$o/spl/sunxi-spl.bin" --spl-raw "$o/spl/u-boot-spl.bin" --uboot-img "$o/u-boot.img" | tee "$o/verify.txt"
  ( cd "$o" && sha256sum u-boot-sunxi-with-spl.bin spl/sunxi-spl.bin u-boot.img u-boot.bin spl/u-boot-spl effective_config.txt .config 2>/dev/null > SHA256SUMS ) || true
  if [ -n "$DEST" ]; then
    mkdir -p "$DEST/$v"
    cp "$o"/u-boot-sunxi-with-spl.bin "$o"/u-boot.img "$o"/spl/sunxi-spl.bin "$o"/.config "$o"/effective_config.txt "$o"/verify.txt "$o"/DEV_ONLY_DO_NOT_FLASH.txt "$DEST/$v/"
    ( cd "$DEST/$v" && sha256sum u-boot-sunxi-with-spl.bin sunxi-spl.bin u-boot.img effective_config.txt .config verify.txt > SHA256SUMS )
  fi
}

printf '%s' "$PATCH_LOG" > "$OUT/patch.log"
case "$VARIANTS" in
  all) build_one lpddr3; build_one ddr3;;
  *)   build_one "$VARIANTS";;
esac
echo "U-Boot $UBOOT_TAG ($HEAD_SHA) -> $OUT  [BOOT EXPERIMENTAL NAO COMPROVADO NA K2001N]"
