#!/usr/bin/env bash
# Confere (e opcionalmente separa) os blobs XR829 da copia LOCAL da firmware NWD.
# NUNCA versiona blob: so fw_expected.sha256 (hashes) vai para o Git. Somente leitura sobre a origem;
# so escreve em --stage DIR, que nao pode estar dentro do repositorio.
#
# uso: fw_check.sh [--src DIR] [--stage DIR]
#   --src    pasta com os .bin (padrao: /mnt/c/308OS/firmware/extracted/S212101/system/etc/firmware)
#   --stage  copia os blobs verificados para DIR/xr829/ (caminho que o driver pede: "xr829/<arquivo>")
#            e o firmware de BT para DIR/bt/ (para o xr829_btinit --fw)
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../../../../.." && pwd)"
SRC="/mnt/c/308OS/firmware/extracted/S212101/system/etc/firmware"
STAGE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --src) SRC="$2"; shift 2;;
    --stage) STAGE="$2"; shift 2;;
    *) echo "uso: $0 [--src DIR] [--stage DIR]" >&2; exit 2;;
  esac
done

[ -d "$SRC" ] || { echo "ERRO: origem inexistente: $SRC" >&2; exit 2; }
bad=0
while read -r want name; do
  case "$want" in ''|\#*) continue;; esac
  if [ ! -f "$SRC/$name" ]; then echo "FALTA   $name"; bad=1; continue; fi
  got="$(sha256sum "$SRC/$name" | cut -d' ' -f1)"
  if [ "$got" = "$want" ]; then echo "OK      $name ($(stat -c %s "$SRC/$name") B)"
  else echo "DIFERE  $name: $got != $want"; bad=1; fi
done < "$HERE/fw_expected.sha256"
[ "$bad" = 0 ] || { echo "ERRO: firmware local nao confere com fw_expected.sha256" >&2; exit 3; }

if [ -n "$STAGE" ]; then
  STAGE_ABS="$(realpath -m "$STAGE")"          # resolve SEM criar nada
  case "$STAGE_ABS/" in "$REPO"/*) echo "ERRO: --stage dentro do repositorio ($REPO): blobs nunca entram no Git" >&2; exit 4;; esac
  mkdir -p "$STAGE_ABS"
  mkdir -p "$STAGE_ABS/xr829" "$STAGE_ABS/bt"
  for f in boot_xr829.bin fw_xr829.bin sdd_xr829.bin etf_xr829.bin; do cp "$SRC/$f" "$STAGE_ABS/xr829/$f"; done
  for f in fw_xr829_bt.bin fw_xr829_bt_sco_hci_uart.bin; do cp "$SRC/$f" "$STAGE_ABS/bt/$f"; done
  echo "separados em $STAGE_ABS/{xr829,bt}"
fi
echo "OK: blobs conferem com a firmware NWD S212101 (versao do driver original XR_V02.16.77; firmware XR_C09.08.52.75_DBG_02.135)"
echo "AVISO: compatibilidade do firmware NWD com o driver 5.15 portado (v2.18.13) NAO VERIFICADA."
