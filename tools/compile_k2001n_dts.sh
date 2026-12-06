#!/usr/bin/env bash
# Compila (cpp + dtc) os DTS da K2001N contra a arvore mainline 6.12.120 JA existente no WSL
# (so leitura da arvore; copia o diretorio de dts para um temporario e aplica o patch 0004 la).
# Nao grava nada na central. Uso (WSL): KSRC=/root/k2001n/linux-6.12.120 bash tools/compile_k2001n_dts.sh [saida]
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
KSRC="${KSRC:-/root/k2001n/linux-6.12.120}"
OUT="${1:-$(mktemp -d)}"
KD="$KSRC/arch/arm/boot/dts/allwinner"
[ -f "$KD/sun8i-r40.dtsi" ] || { echo "ERRO: sem $KD/sun8i-r40.dtsi" >&2; exit 2; }
for t in cpp dtc patch; do command -v "$t" >/dev/null || { echo "ERRO: falta $t" >&2; exit 2; }; done
W="$(mktemp -d)"; trap 'rm -rf "$W"' EXIT
mkdir -p "$W/dts"; cp "$KD"/sun8i-r40*.dtsi "$KD"/axp22x.dtsi "$KD"/sunxi-*.dtsi "$W/dts/" 2>/dev/null || true
cp "$HERE"/rom/a10/kernel/*.dts "$HERE"/rom/a10/kernel/*.dtsi "$W/dts/"
# patch 0004 (no pwm, disabled): so a parte do dtsi
( cd "$W/dts" && sed -n '/^diff --git a\/arch\/arm\/boot\/dts\/allwinner\/sun8i-r40.dtsi/,$p' \
  "$HERE/rom/a10/kernel/patches/0004-ARM-dts-sun8i-r40-add-PWM-controller-node-disabled.patch" \
  | sed 's#a/arch/arm/boot/dts/allwinner/#a/#; s#b/arch/arm/boot/dts/allwinner/#b/#' | patch -p1 -s )
mkdir -p "$OUT"; rc=0
for f in "$W"/dts/sun8i-t3-k2001n*.dts; do
  b="$(basename "$f" .dts)"
  cpp -nostdinc -undef -x assembler-with-cpp -I "$W/dts" -I "$KSRC/include" -I "$KSRC/scripts/dtc/include-prefixes" \
      -o "$W/$b.pp" "$f"
  if dtc -I dts -O dtb -@ -W no-unit_address_vs_reg -o "$OUT/$b.dtb" "$W/$b.pp" 2> "$OUT/$b.dtc.log"; then
    dtc -I dtb -O dts -o "$OUT/$b.dts.txt" "$OUT/$b.dtb" 2>/dev/null
    echo "OK   $b ($(grep -c -i warning "$OUT/$b.dtc.log" || true) avisos)"
  else echo "FALHA $b"; tail -5 "$OUT/$b.dtc.log"; rc=1; fi
done
echo "saida: $OUT"; exit $rc
