#!/sbin/busybox sh
# 308 OS - instalador de system.img para o recovery NWD (K2001N, Android 7.1.1). Executado pelo recovery como update-binary:
#   $1 = versão da API do updater, $2 = fd de saída para o recovery (ui_print), $3 = caminho do pacote .zip
# Só toca a partição "system". Nunca grava boot0/U-Boot/boot/recovery/env/misc/data/MCU. Sem wipe.
# Configuração em 308os/config dentro do pacote: MODE (verify|write), IMG (caminho no pendrive), SHA256, SIZE.
# Ordem de segurança: confere imagem (tamanho + SHA-256) e partição ANTES de qualquer escrita; MODE=verify nunca escreve.
BB=/sbin/busybox
OUTFD="$2"
ZIP="$3"
ui() { echo "ui_print $1" >&"$OUTFD"; echo "ui_print" >&"$OUTFD"; echo "308os: $1"; }
falha() { ui "308OS ERRO: $1"; ui "NADA foi gravado neste ponto." ; exit 1; }

ui "308 OS - instalador de /system"
CFG=/tmp/308os_config
$BB unzip -p "$ZIP" 308os/config > "$CFG" 2>/dev/null || falha "config ausente no pacote"
MODE="$($BB sed -n 's/^MODE=//p' "$CFG")"
IMG="$($BB sed -n 's/^IMG=//p' "$CFG")"
SHA="$($BB sed -n 's/^SHA256=//p' "$CFG")"
SIZE="$($BB sed -n 's/^SIZE=//p' "$CFG")"
SECTORS="$($BB sed -n 's/^SECTORS=//p' "$CFG")"   # SIZE/512, em texto: o ash do busybox 1.18 faz contas em 32 bits
MB="$($BB sed -n 's/^MB=//p' "$CFG")"             # SIZE/1048576
[ -n "$SIZE" ] && [ -n "$SECTORS" ] && [ -n "$MB" ] || falha "config incompleto (SIZE/SECTORS/MB)"
ui "modo=$MODE imagem=$IMG"
case "$MODE" in verify|write) ;; *) falha "MODE invalido: $MODE";; esac

# pendrive: o recovery ja monta /usbhost para ler o pacote; garante mesmo assim
$BB grep -q " /usbhost " /proc/mounts || $BB mount -t vfat /dev/block/sda1 /usbhost 2>/dev/null || $BB mount -t vfat /dev/block/sda /usbhost 2>/dev/null
[ -f "$IMG" ] || falha "imagem nao encontrada: $IMG"
GOT_SIZE="$($BB ls -ln "$IMG" | $BB awk '{print $5}')"   # sem ler o arquivo; sem aritmetica de 32 bits
[ "$GOT_SIZE" = "$SIZE" ] || falha "tamanho errado: $GOT_SIZE (esperado $SIZE)"

# particao alvo: by-name/system, bloco inteiro do tamanho exato da imagem
DEV="$($BB readlink -f /dev/block/by-name/system)"
[ -b "$DEV" ] || falha "by-name/system nao e dispositivo de bloco: $DEV"
SYS="$($BB basename "$DEV")"
PSECT="$($BB cat /sys/class/block/$SYS/size)"
[ "$PSECT" = "$SECTORS" ] || falha "particao $SYS tem $PSECT setores (imagem $SECTORS)"
ui "particao $DEV ok ($PSECT setores de 512 B)"

ui "conferindo SHA-256 da imagem (1-3 min)..."
GOT_SHA="$($BB sha256sum "$IMG" | $BB cut -d' ' -f1)"
[ "$GOT_SHA" = "$SHA" ] || falha "SHA-256 da imagem nao confere: $GOT_SHA"
ui "imagem conferida: $SHA"

if [ "$MODE" = verify ]; then
  ui "TESTE OK: pacote aceito, imagem e particao conferidas. Nada foi gravado."
  exit 0
fi

$BB umount /system 2>/dev/null
$BB grep -q " /system " /proc/mounts && falha "/system ainda montado"
ui "GRAVANDO /system (2 GiB, alguns minutos). NAO desligue a central."
$BB dd if="$IMG" of="$DEV" bs=1048576 conv=fsync 2>/tmp/308os_dd.log || { ui "ERRO no dd (ver /tmp/308os_dd.log). /system em estado desconhecido: use o pacote de restauracao."; exit 1; }
$BB sync
ui "relendo a particao para conferir..."
BACK="$($BB dd if="$DEV" bs=1048576 count="$MB" 2>/dev/null | $BB sha256sum | $BB cut -d' ' -f1)"
if [ "$BACK" != "$SHA" ]; then
  ui "ERRO: particao relida nao confere ($BACK). Use o pacote de restauracao."
  exit 1
fi
ui "OK: /system gravado e relido identico ($SHA)."
exit 0
