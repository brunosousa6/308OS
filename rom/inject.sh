#!/usr/bin/env bash
# ROM 308 OS 7.1 (ADR-010, injeção mínima), parametrizada por receita JSON. Roda em Linux/WSL com e2fsprogs.
# Uso: rom/inject.sh [--nativeexp-approved <manifesto>] <receita.json> <system.img original> <saida.img> [raiz_do_projeto] [apk]
#   --nativeexp-approved (variante nativeexp, EXPERIMENTO autorizado; ARM_EMULATED; NÃO é prova): única forma de aplicar a op replace_system_binary.
#     Sem a opção, qualquer plano com essa op é recusado (exit 3), seja qual for o ambiente. Com ela, o binário é
#     trocado SÓ na CÓPIA da imagem (debugfs -w), depois de conferir sha/bytes/metadados do original DENTRO da imagem; relido e conferido ao final.
#   apk (opcional): caminho do APK que substitui o "src" da receita; o SHA-256 da receita continua obrigatório (outro APK exige outra receita).
#   raiz_do_projeto: base para resolver "src" relativo da receita (padrão: pasta acima de rom/).
# O que a receita fornece (nada hardcoded aqui): APK (src + sha256), destino app|priv-app (campo "priv"),
# propriedades (set_prop) e o SHA-256 esperado do insumo (campo "image.orig_sha256").
# Nunca altera o original, nunca grava em dispositivo de bloco, nunca usa adb, nunca monta (só debugfs em CÓPIA da imagem).
# DRY_RUN=1: valida receita e original, imprime os comandos debugfs e termina SEM criar a cópia (ADR-017).
# Ops da receita: add_app, set_prop, remove_app (mode=disable: move o .apk p/ /.308os-removed; nada é apagado), add_file (só /etc/; perfil 1.1: + config/app/.app/CanAllInOne.apk com SHA-256 fixo, ADR-028).
# Diferenças em relação a rom/inject_alpha.sh (não alterado):
#   * restaura o xattr security.selinux nos inodes novos (rm+write de build.prop o perdia; novos arquivos nasciam sem rótulo);
#   * modo do diretório calculado com o bit de tipo correto (040000|permissões);
#   * destino app|priv-app vem da receita; modelo de metadados é um irmão do mesmo diretório;
#   * recusa se o pacote já existir em /app ou /priv-app;
#   * nativeexp: troca do binário aprovado (rm + write + mode/uid/gid + security.selinux do original; xattr extra, hardlink ou metadado diferente = recusa).
# Proteção do destino (P0, aplicada antes de qualquer leitura/escrita, inclusive em DRY_RUN):
#   * a saída é canonicalizada (realpath -m) e PRECISA ficar sob <raiz>/firmware/builds/ (raiz = 4º argumento);
#   * recusa: saída/.part symlink, saída = mesmo arquivo do original, caminhos sob backups/, /dev, /proc, /sys,
#     saída existente (exceto DRY_RUN), .part existente (sempre), diretório/arquivo especial, sidecars existentes;
#   * INJECT_OUT_ROOT=<dir> troca a raiz aprovada SÓ PARA TESTES (as proibições de backups/ e /dev|/proc|/sys continuam).
# Gate e2fsck: rom/fsck_gate.sh (original: só o aviso de padding tolerado; candidata: nada fora do conjunto do original).
# Limpeza: trap EXIT remove "$OUT.part" e os sidecars se o script sair antes do mv final; após o mv nada é removido.
# Sidecars de sucesso: <saida>.sha256 e <saida>.manifest.json (boot/recuperação/campo sempre NAO_TESTADO/R2_NAO_COMPROVADO/NAO_INSTALADO).
# APK medido (O-03, rom/apk_measure.py): package/versionCode/versionName/minSdk=25/categoria HOME (toolkit.apkinspect) e signer_sha256
#   (apksigner verify --print-certs) são MEDIDOS e comparados com o add_app da receita; o manifesto grava os valores medidos + a
#   ferramenta. Sem ferramenta => exit 2. Escape só p/ testes: INJECT_APK_MEASURE=fixture:<json> (exige INJECT_OUT_ROOT ou DRY_RUN=1).
# Códigos de saída: 2 recusa de destino/ferramenta/uso (inclui apksigner indisponível) · 3 receita/original/gate do original/APK medido
#   diverge da receita · 4 candidata reprovada (inclui gate)
#   · 5 debugfs · 7 e2fsck falhou operacionalmente (código fora de 0/4, imagem ilegível) · 130/143 INT/TERM.
set -euo pipefail

refuse() { echo "recusado: $*" >&2; exit 2; }
# seleção explícita da variante nativeexp: SÓ por argumento (nenhuma variável de ambiente a habilita)
NX_MANIFEST=""; NX_ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --nativeexp-approved) [ $# -ge 2 ] || { echo "uso: --nativeexp-approved <manifesto>" >&2; exit 2; }; NX_MANIFEST="$2"; shift 2;;
    *) NX_ARGS+=("$1"); shift;;
  esac
done
set -- ${NX_ARGS[@]+"${NX_ARGS[@]}"}
[ $# -ge 3 ] || { echo "uso: $0 [--nativeexp-approved <manifesto>] <receita.json> <system.img original> <saida.img> [raiz] [apk]" >&2; exit 2; }
RECIPE="$1"; ORIG="$2"; OUT="$3"
ROOT="${4:-$(cd "$(dirname "$0")/.." && pwd)}"
APK_ARG="${5:-}"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

for t in debugfs e2fsck python3 realpath sha256sum mktemp; do
  command -v "$t" >/dev/null 2>&1 || { echo "precisa de e2fsprogs/coreutils/python3 ($t ausente)" >&2; exit 2; }
done
[ -f "$SCRIPT_DIR/fsck_gate.sh" ] || { echo "rom/fsck_gate.sh ausente" >&2; exit 2; }
# shellcheck disable=SC1091
. "$SCRIPT_DIR/fsck_gate.sh"

# --- proteção do destino ---------------------------------------------------------------------------------------
case "$OUT" in /dev/*) echo "recusado: saída é dispositivo" >&2; exit 2;; esac
[ -n "$OUT" ] || refuse "saída vazia"
[ ! -L "$OUT" ] || refuse "saída é symlink: $OUT"
[ ! -L "$OUT.part" ] || refuse "saída.part é symlink: $OUT.part"
ROOT_C="$(realpath -m -- "$ROOT")"
ALLOWED="$(realpath -m -- "${INJECT_OUT_ROOT:-$ROOT_C/firmware/builds}")"
[ "$ALLOWED" != / ] || refuse "raiz aprovada de saída não pode ser /"
OUT_C="$(realpath -m -- "$OUT")"
ORIG_C="$(realpath -m -- "$ORIG")"
case "$OUT_C/" in
  /dev/*|/proc/*|/sys/*) refuse "saída em /dev, /proc ou /sys: $OUT_C";;
  */backups/*) refuse "saída sob backups/: $OUT_C";;
esac
case "$ORIG_C/" in /dev/*|/proc/*|/sys/*) refuse "original em /dev, /proc ou /sys: $ORIG_C";; esac
case "$OUT_C" in
  "$ALLOWED"/*) ;;
  *) refuse "saída fora de $ALLOWED/: $OUT_C";;
esac
[ "$OUT_C" != "$ORIG_C" ] && [ "$OUT_C.part" != "$ORIG_C" ] || refuse "saída é o próprio original"
if [ -e "$OUT_C" ] && [ "$OUT_C" -ef "$ORIG" ]; then refuse "saída resolve ao mesmo arquivo do original (hardlink)"; fi
[ ! -e "$OUT_C" ] || [ -f "$OUT_C" ] || refuse "saída existe e não é arquivo regular: $OUT_C"
{ [ ! -e "$OUT_C.part" ] && [ ! -L "$OUT_C.part" ]; } || refuse "$OUT_C.part já existe (resto de execução anterior? remova manualmente após conferir)"
[ -d "$(dirname "$OUT_C")" ] || refuse "diretório de saída inexistente: $(dirname "$OUT_C")"
if [ "${DRY_RUN:-0}" != 1 ]; then
  for f in "$OUT_C" "$OUT_C.sha256" "$OUT_C.manifest.json"; do
    { [ ! -e "$f" ] && [ ! -L "$f" ]; } || refuse "$f já existe"
  done
fi
OUT="$OUT_C"
[ -f "$ORIG" ] || { echo "original inexistente ou não é arquivo regular: $ORIG" >&2; exit 3; }

# --- limpeza garantida -----------------------------------------------------------------------------------------
WORK=""; PART_CREATED=0; SIDE_CREATED=0; DONE=0
cleanup() {
  if [ "$DONE" != 1 ]; then
    if [ "$PART_CREATED" = 1 ]; then rm -f -- "$OUT.part"; fi
    if [ "$SIDE_CREATED" = 1 ]; then rm -f -- "$OUT.sha256" "$OUT.manifest.json"; fi
  fi
  if [ -n "$WORK" ]; then rm -rf -- "$WORK"; fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
WORK="$(mktemp -d)"

# --- lê e valida a receita (rom/inject_plan.py: add_app + set_prop + remove_app(disable) + add_file; ADR-017) ---
# Ops opcionais (campo "optional"+"id") só entram com INJECT_OPTIONAL=<id>[,<id>] (ex.: privacy:hosts,privapp:whitelist).
if [ -n "$NX_MANIFEST" ]; then python3 "$SCRIPT_DIR/inject_plan.py" "$RECIPE" "$ROOT" "$WORK" --nativeexp-approved "$NX_MANIFEST"
else python3 "$SCRIPT_DIR/inject_plan.py" "$RECIPE" "$ROOT" "$WORK"; fi
# replace_system_binary (R09-09): o plano só a valida. A escrita só existe para a variante nativeexp selecionada com --nativeexp-approved; sem isso: recusa fechada.
[ ! -s "$WORK/replace_binary.tsv" ] || [ -n "$NX_MANIFEST" ] || { echo "recusado: replace_system_binary validada, mas a aplicação exige --nativeexp-approved (variante nativeexp; exige ADR)" >&2; exit 3; }
# shellcheck disable=SC1091
. "$WORK/recipe.env"
[ -z "$APK_ARG" ] || APK_SRC="$APK_ARG"

safe_name() { case "$1" in ''|*[!A-Za-z0-9._+/-]*) return 1;; esac; }  # sem espaço/aspas/glob: os comandos debugfs ficam sem aspas
safe_name "$APK_NAME" && [ "${APK_NAME#*/}" = "$APK_NAME" ] || { echo "nome do app inválido para debugfs: $APK_NAME" >&2; exit 3; }
if [ -s "$WORK/removes.tsv" ]; then
  while IFS=$'\t' read -r RP RPKG; do safe_name "$RP" || { echo "caminho de remove_app inválido: $RP" >&2; exit 3; }; done < "$WORK/removes.tsv"
fi
if [ -s "$WORK/files.tsv" ]; then
  while IFS=$'\t' read -r FP FSRC FMODE FU FG; do safe_name "$FP" || { echo "caminho de add_file inválido: $FP" >&2; exit 3; }; done < "$WORK/files.tsv"
fi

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
sha_of() { sha256sum -- "$1" | cut -d' ' -f1; }

echo "[0] APK da receita"
[ -f "$APK_SRC" ] || { echo "APK inexistente: $APK_SRC" >&2; exit 3; }
cp -- "$APK_SRC" "$WORK/apk.bin"      # o debugfs lê esta cópia (sem espaços no caminho; sha conferido sobre ela)
[ "$(sha_of "$WORK/apk.bin")" = "$APK_SHA" ] || { echo "SHA-256 do APK não confere com a receita" >&2; exit 3; }
echo "APK $APK_PKG ok ($APK_SHA) -> $DEST_APK"
# [0b] O-03: o manifesto NUNCA copia versionCode/versionName/signer da receita; mede o APK (já conferido por SHA-256 acima) e
# compara. Ferramenta ausente => exit 2 (falha fechada); divergência => exit 3. Tudo antes de qualquer cópia/escrita da imagem.
echo "[0b] medindo o APK (rom/apk_measure.py: manifest + apksigner) e comparando com a receita"
MEAS_RC=0
python3 "$SCRIPT_DIR/apk_measure.py" --apk "$WORK/apk.bin" --recipe "$RECIPE" --root "$ROOT" --out "$WORK/apk_measure.json" || MEAS_RC=$?
[ "$MEAS_RC" = 0 ] || { echo "recusado: medição do APK falhou ou diverge da receita (código $MEAS_RC)" >&2; exit "$MEAS_RC"; }

echo "[1] conferindo o original pelo manifesto E pela receita"
MAN_SHA="$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["items"]["system"]["sha256"])' "$(dirname "$ORIG")/manifest.json")"
[ "$MAN_SHA" = "$ORIG_SHA" ] || { echo "receita e manifesto discordam do SHA-256 do system" >&2; exit 3; }
[ "$(sha_of "$ORIG")" = "$MAN_SHA" ] || { echo "SHA-256 do original não confere" >&2; exit 3; }
ORIG_RC=0
fsck_gate "$ORIG" "" "$WORK/e2fsck_orig.txt" "$WORK/issues_orig.txt" || ORIG_RC=$?
case "$ORIG_RC" in
  0) ;;
  1) echo "original com problemas inesperados no e2fsck (fora do aviso tolerado)" >&2; exit 3;;
  *) echo "e2fsck não conseguiu verificar o original (falha operacional)" >&2; exit 7;;
esac
ORIG_VERDICT="$FSCK_VERDICT"; ORIG_FSCK_CODE="$FSCK_RC"
echo "e2fsck do original: $ORIG_VERDICT (código $ORIG_FSCK_CODE)"

echo "[2] lendo build.prop, modelos de metadado e rótulos SELinux do original"
debugfs -R "dump /build.prop $WORK/build.prop" "$ORIG" 2>/dev/null
[ -s "$WORK/build.prop" ] || { echo "não consegui ler /build.prop do original" >&2; exit 3; }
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

echo "[2b] remove_app (disable) e add_file: conferindo o original"
: > "$WORK/cmds.extra"; REMOVED_ROOT=/.308os-removed
if [ -s "$WORK/removes.tsv" ]; then
  if debugfs -R "ls -p /" "$ORIG" 2>/dev/null | grep -q "/.308os-removed/"; then echo "$REMOVED_ROOT já existe no original" >&2; exit 3; fi
  XM="$(meta "$ORIG" /app)"; read -r XMODE XUID XGID <<<"$XM"; XCTX="$(selinux "$ORIG" /app)"
  [ -n "$XCTX" ] || { echo "rótulo SELinux de /app ausente; abortando" >&2; exit 3; }
  printf '%s\0' "$XCTX" > "$WORK/ctx.xdir"; XMODE_FULL="0$(printf '%o' $((040000 | 8#$XMODE)))"
  MADE=" "
  mkd() {  # cria diretório novo na cópia com metadado/rótulo de /app
    case "$MADE" in *" $1 "*) return;; esac; MADE="$MADE$1 "
    printf 'mkdir %s\nset_inode_field %s mode %s\nset_inode_field %s uid %s\nset_inode_field %s gid %s\nea_set -f %s %s security.selinux\n' \
      "$1" "$1" "$XMODE_FULL" "$1" "$XUID" "$1" "$XGID" "$WORK/ctx.xdir" "$1" >> "$WORK/cmds.extra"; }
  while IFS=$'\t' read -r RP RPKG; do
    meta "$ORIG" "/$RP" >/dev/null || { echo "remove_app $RPKG: /$RP não existe no original" >&2; exit 3; }
    mkd "$REMOVED_ROOT"; mkd "$REMOVED_ROOT/$(dirname "$RP" | cut -d/ -f1)"; mkd "$REMOVED_ROOT/$(dirname "$RP")"
    printf 'ln /%s %s/%s\nunlink /%s\n' "$RP" "$REMOVED_ROOT" "$RP" "$RP" >> "$WORK/cmds.extra"   # debugfs não tem rename; ln+unlink preserva o inode
    echo "remove_app $RPKG: /$RP -> $REMOVED_ROOT/$RP (inode preservado; nada apagado)"
  done < "$WORK/removes.tsv"
fi
NF=0
# mkdirs.tsv (ADR-028; só config/app/.app do CanAllInOne original, 1.1): diretório novo na CÓPIA com modo/uid/gid/rótulo SELinux do pai-modelo
# que JÁ existe no original (config/app). Diretório já existente no original = recusa (nada é sobrescrito); pai-modelo ausente = recusa.
NEWDIRS=" "
if [ -s "$WORK/mkdirs.tsv" ]; then
  while IFS=$'\t' read -r ND NMODEL; do
    safe_name "$ND" && safe_name "$NMODEL" || { echo "caminho de diretório novo inválido: $ND / $NMODEL" >&2; exit 3; }
    if meta "$ORIG" "/$ND" >/dev/null 2>&1; then echo "diretório novo /$ND já existe no original" >&2; exit 3; fi
    NM="$(meta "$ORIG" "/$NMODEL")" || { echo "diretório-modelo /$NMODEL ausente no original" >&2; exit 3; }
    read -r NDMODE NDUID NDGID <<<"$NM"; NDCTX="$(selinux "$ORIG" "/$NMODEL")"
    [ -n "$NDCTX" ] || { echo "rótulo SELinux de /$NMODEL ausente; abortando" >&2; exit 3; }
    printf '%s\0' "$NDCTX" > "$WORK/ctx.nd"; NDMODE_FULL="0$(printf '%o' $((040000 | 8#$NDMODE)))"
    printf 'mkdir /%s\nset_inode_field /%s mode %s\nset_inode_field /%s uid %s\nset_inode_field /%s gid %s\nea_set -f %s /%s security.selinux\n' \
      "$ND" "$ND" "$NDMODE_FULL" "$ND" "$NDUID" "$ND" "$NDGID" "$WORK/ctx.nd" "$ND" >> "$WORK/cmds.extra"
    NEWDIRS="$NEWDIRS$ND|$NMODEL "
    echo "mkdir /$ND (modo/dono/rótulo de /$NMODEL; diretório novo)"
  done < "$WORK/mkdirs.tsv"
fi
if [ -s "$WORK/files.tsv" ]; then
  while IFS=$'\t' read -r FP FSRC FMODE FU FG; do
    NF=$((NF+1)); FDIR="$(dirname "$FP")"; MDIR="$FDIR"
    case "$NEWDIRS" in *" $FDIR|"*) MDIR="$(printf '%s' "$NEWDIRS" | tr ' ' '\n' | awk -F'|' -v d="$FDIR" '$1==d {print $2; exit}')";; esac   # pasta nova: o modelo de rótulo vem do pai-modelo
    [ -f "$FSRC" ] || { echo "add_file /$FP: origem inexistente: $FSRC" >&2; exit 3; }
    cp -- "$FSRC" "$WORK/file.$NF"    # o debugfs lê esta cópia
    if meta "$ORIG" "/$FP" >/dev/null 2>&1; then MODEL="/$FP"; REPL=1
    else MODEL="$(debugfs -R "ls -p /$MDIR" "$ORIG" 2>/dev/null | awk -F/ -v d="/$MDIR/" '$3 ~ /^100/ && $6 !~ /^[.]/ {print d $6; exit}')"; REPL=0; fi
    [ -n "$MODEL" ] || { echo "add_file /$FP: sem arquivo-modelo para o rótulo SELinux" >&2; exit 3; }
    FCTX="$(selinux "$ORIG" "$MODEL")"; [ -n "$FCTX" ] || { echo "add_file /$FP: rótulo do modelo $MODEL ausente" >&2; exit 3; }
    printf '%s\0' "$FCTX" > "$WORK/ctx.f$NF"; FMODE_FULL="0$(printf '%o' $((0100000 | 8#$FMODE)))"
    if [ "$REPL" = 1 ]; then printf 'rm /%s\n' "$FP" >> "$WORK/cmds.extra"; fi
    printf 'write %s /%s\nset_inode_field /%s mode %s\nset_inode_field /%s uid %s\nset_inode_field /%s gid %s\nea_set -f %s /%s security.selinux\n' \
      "$WORK/file.$NF" "$FP" "$FP" "$FMODE_FULL" "$FP" "$FU" "$FP" "$FG" "$WORK/ctx.f$NF" "$FP" >> "$WORK/cmds.extra"
    echo "add_file /$FP (modelo $MODEL, $( [ "$REPL" = 1 ] && echo substitui || echo novo ))"
  done < "$WORK/files.tsv"
fi

NX_ACTIVE=0
if [ -n "$NX_MANIFEST" ]; then
  echo "[2c] nativeexp (EXPERIMENTO autorizado; emulação/análise; não é prova de campo): conferindo o binário dentro do original"
  [ "$(wc -l < "$WORK/replace_binary.tsv")" = 1 ] || { echo "nativeexp: o plano deve ter exatamente uma troca de binário" >&2; exit 3; }
  IFS=$'\t' read -r NX_REL NX_FILE NX_MODE NX_UID NX_GID NX_KIND NX_NEW_SHA NX_SRC_SHA NX_AID NX_ASHA NX_LABEL NX_EVID < "$WORK/replace_binary.tsv"
  [ "$NX_KIND" = nativeexp ] || { echo "nativeexp: a troca planejada não é da variante nativeexp" >&2; exit 3; }
  safe_name "$NX_REL" && [ "${NX_REL#bin/}" != "$NX_REL" ] || { echo "nativeexp: caminho inválido: $NX_REL" >&2; exit 3; }
  NX_P="/$NX_REL"
  [ -f "$NX_FILE" ] && [ ! -L "$NX_FILE" ] || { echo "nativeexp: binário novo inexistente ou symlink: $NX_FILE" >&2; exit 3; }
  cp -- "$NX_FILE" "$WORK/nx_new.bin"
  [ "$(sha_of "$WORK/nx_new.bin")" = "$NX_NEW_SHA" ] || { echo "nativeexp: SHA-256 do binário novo não confere com o plano" >&2; exit 3; }
  debugfs -R "dump $NX_P $WORK/nx_orig.bin" "$ORIG" 2>/dev/null || true
  [ -s "$WORK/nx_orig.bin" ] || { echo "nativeexp: $NX_P ausente no original" >&2; exit 3; }
  [ "$(sha_of "$WORK/nx_orig.bin")" = "$NX_SRC_SHA" ] || { echo "nativeexp: SHA-256 de $NX_P DENTRO do original difere da base conhecida" >&2; exit 3; }
  python3 "$SCRIPT_DIR/nativeexp_approval.py" check-binaries "$WORK/nx_orig.bin" "$WORK/nx_new.bin" --label "$NX_LABEL" || { echo "nativeexp: bytes do original/novo reprovados (janelas do perfil)" >&2; exit 3; }
  NX_META="$(meta "$ORIG" "$NX_P")" || { echo "nativeexp: sem metadado de $NX_P no original" >&2; exit 3; }
  [ "$NX_META" = "$NX_MODE $NX_UID $NX_GID" ] || { echo "nativeexp: metadado de $NX_P no original ('$NX_META') difere do plano ('$NX_MODE $NX_UID $NX_GID')" >&2; exit 3; }
  NX_CTX="$(selinux "$ORIG" "$NX_P")"; [ -n "$NX_CTX" ] || { echo "nativeexp: rótulo SELinux de $NX_P ausente no original" >&2; exit 3; }
  [ "$(debugfs -R "ea_list $NX_P" "$ORIG" 2>/dev/null | grep -c ' = ' || true)" = 1 ] || { echo "nativeexp: $NX_P tem xattr além de security.selinux; abortando" >&2; exit 3; }
  debugfs -R "stat $NX_P" "$ORIG" 2>/dev/null | grep -Eq 'Links: 1( |$)' || { echo "nativeexp: $NX_P com hardlink ou sem Links: 1" >&2; exit 3; }
  NX_FLAGS="$(debugfs -R "stat $NX_P" "$ORIG" 2>/dev/null | sed -n 's/.*Flags: \(0x[0-9a-fA-F]*\).*/\1/p' | head -1)"
  [ -n "$NX_FLAGS" ] || { echo "nativeexp: flags do inode de $NX_P ilegíveis no original" >&2; exit 3; }
  printf '%s\0' "$NX_CTX" > "$WORK/ctx.nx"
  NX_MODE_FULL="0$(printf '%o' $((0100000 | 8#$NX_MODE)))"
  printf 'rm %s\nwrite %s %s\nset_inode_field %s mode %s\nset_inode_field %s uid %s\nset_inode_field %s gid %s\nset_inode_field %s flags %s\nea_set -f %s %s security.selinux\n' \
    "$NX_P" "$WORK/nx_new.bin" "$NX_P" "$NX_P" "$NX_MODE_FULL" "$NX_P" "$NX_UID" "$NX_P" "$NX_GID" "$NX_P" "$NX_FLAGS" "$WORK/ctx.nx" "$NX_P" >> "$WORK/cmds.extra"
  NX_ACTIVE=1
  echo "nativeexp $NX_P: original $NX_SRC_SHA -> novo $NX_NEW_SHA (aprovação $NX_AID); mode/uid/gid/xattr do original preservados"
fi

echo "[3] novo build.prop (somente as chaves da receita)"
cp "$WORK/build.prop" "$WORK/build.prop.new"
EXPECT_DIFF=0
[ "$(tail -c1 "$WORK/build.prop.new" | od -An -c | tr -d ' ')" = '\n' ] || { echo "build.prop sem newline final" >&2; exit 3; }
while IFS=$'\t' read -r K V; do
  # chave/valor vão por ENVIRON (o awk -v interpretaria barras invertidas; grep trataria a chave como regex)
  NK="$(K="$K" awk 'index($0, ENVIRON["K"] "=") == 1 { n++ } END { print n + 0 }' "$WORK/build.prop.new")"
  if [ "$NK" -gt 1 ]; then echo "chave duplicada: $K" >&2; exit 3; fi
  if [ "$NK" = 1 ]; then
    K="$K" V="$V" awk 'index($0, ENVIRON["K"] "=") == 1 { print ENVIRON["K"] "=" ENVIRON["V"]; next } { print }' "$WORK/build.prop.new" > "$WORK/p.tmp"
    mv "$WORK/p.tmp" "$WORK/build.prop.new"; EXPECT_DIFF=$((EXPECT_DIFF+2))
  else
    printf '%s=%s\n' "$K" "$V" >> "$WORK/build.prop.new"; EXPECT_DIFF=$((EXPECT_DIFF+1))
  fi
  grep -qxF -- "$K=$V" "$WORK/build.prop.new" || { echo "chave não aplicada: $K" >&2; exit 3; }
done < "$WORK/props.tsv"
GOT_DIFF="$(diff "$WORK/build.prop" "$WORK/build.prop.new" | grep -c '^[<>]' || true)"
[ "$GOT_DIFF" = "$EXPECT_DIFF" ] || { echo "diff do build.prop inesperado ($GOT_DIFF linhas, esperado $EXPECT_DIFF)" >&2; exit 3; }
diff "$WORK/build.prop" "$WORK/build.prop.new" || true

echo "[4] cópia de trabalho + injeção (debugfs -w na cópia)"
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
write $WORK/apk.bin $DEST_APK
set_inode_field $DEST_APK mode $AMODE_FULL
set_inode_field $DEST_APK uid 0
set_inode_field $DEST_APK gid 0
ea_set -f $WORK/ctx.apk $DEST_APK security.selinux
EOF
cat "$WORK/cmds.extra" >> "$WORK/cmds"
if [ "${DRY_RUN:-0}" = 1 ]; then
  echo "[DRY_RUN] comandos debugfs que seriam aplicados à CÓPIA (nada foi criado):"; sed "s#$WORK#<work>#g" "$WORK/cmds"
  echo "DRY_RUN OK: receita e original conferidos; nenhuma imagem gerada."; exit 0
fi
PART_CREATED=1     # a partir daqui o trap EXIT remove "$OUT.part" se o script sair antes do mv final
cp "$ORIG" "$OUT.part"
DBG_RC=0
debugfs -w -f "$WORK/cmds" "$OUT.part" > "$WORK/debugfs.log" 2>&1 || DBG_RC=$?
if [ "$DBG_RC" != 0 ]; then echo "debugfs saiu com código $DBG_RC (log abaixo)" >&2; cat "$WORK/debugfs.log" >&2; exit 5; fi
if grep -v '^debugfs: ' "$WORK/debugfs.log" | grep -Eiq 'error|invalid|not found|couldn|cannot|unknown|usage|exceed|too big|bad'; then
  cat "$WORK/debugfs.log" >&2; echo "debugfs relatou erro; imagem descartada" >&2; exit 5
fi

echo "[5] verificação"
CAND_RC=0
fsck_gate "$OUT.part" "$WORK/issues_orig.txt" "$WORK/e2fsck_cand.txt" "$WORK/issues_cand.txt" || CAND_RC=$?
case "$CAND_RC" in
  0) ;;
  1) echo "e2fsck da candidata com problema novo (fora do conjunto do original); imagem descartada" >&2; exit 4;;
  *) echo "e2fsck não conseguiu verificar a candidata (falha operacional); imagem descartada" >&2; exit 7;;
esac
CAND_VERDICT="$FSCK_VERDICT"; CAND_FSCK_CODE="$FSCK_RC"
echo "e2fsck da candidata: $CAND_VERDICT (código $CAND_FSCK_CODE) · original: $ORIG_VERDICT (código $ORIG_FSCK_CODE)"
expect_meta "$OUT.part" /build.prop "$PROP_META"
expect_meta "$OUT.part" "$DEST_DIR" "$DIR_META"
expect_meta "$OUT.part" "$DEST_APK" "$APK_MODE 0 0"
[ "$(selinux "$OUT.part" /build.prop)" = "$PROP_CTX" ] || { echo "rótulo do build.prop errado" >&2; exit 4; }
[ "$(selinux "$OUT.part" "$DEST_DIR")" = "$DIR_CTX" ] || { echo "rótulo do diretório errado" >&2; exit 4; }
[ "$(selinux "$OUT.part" "$DEST_APK")" = "$APK_CTX" ] || { echo "rótulo do APK errado" >&2; exit 4; }
debugfs -R "stat $DEST_DIR" "$OUT.part" 2>/dev/null | grep -q 'Type: directory' || { echo "$DEST_DIR não é diretório" >&2; exit 4; }
debugfs -R "dump /build.prop $WORK/check.prop" "$OUT.part" 2>/dev/null
cmp -s "$WORK/check.prop" "$WORK/build.prop.new" || { echo "build.prop gravado difere do esperado" >&2; exit 4; }
debugfs -R "dump $DEST_APK $WORK/check.apk" "$OUT.part" 2>/dev/null
cmp -s "$WORK/check.apk" "$WORK/apk.bin" || { echo "APK gravado difere do APK da receita" >&2; exit 4; }
if [ -s "$WORK/removes.tsv" ]; then
  while IFS=$'\t' read -r RP RPKG; do
    if meta "$OUT.part" "/$RP" >/dev/null 2>&1; then echo "remove_app: /$RP ainda existe" >&2; exit 4; fi
    [ "$(meta "$OUT.part" "$REMOVED_ROOT/$RP")" = "$(meta "$ORIG" "/$RP")" ] || { echo "remove_app: metadado de $RP mudou ao mover" >&2; exit 4; }
  done < "$WORK/removes.tsv"
fi
if [ -s "$WORK/mkdirs.tsv" ]; then
  while IFS=$'\t' read -r ND NMODEL; do
    debugfs -R "stat /$ND" "$OUT.part" 2>/dev/null | grep -q 'Type: directory' || { echo "/$ND não é diretório na candidata" >&2; exit 4; }
    expect_meta "$OUT.part" "/$ND" "$(meta "$ORIG" "/$NMODEL")"      # debugfs stat mostra só as permissões: iguais às do pai-modelo
    [ "$(selinux "$OUT.part" "/$ND")" = "$(selinux "$ORIG" "/$NMODEL")" ] || { echo "rótulo do diretório novo /$ND errado" >&2; exit 4; }
  done < "$WORK/mkdirs.tsv"
fi
NF=0
if [ -s "$WORK/files.tsv" ]; then
  while IFS=$'\t' read -r FP FSRC FMODE FU FG; do
    NF=$((NF+1)); expect_meta "$OUT.part" "/$FP" "$FMODE $FU $FG"
    [ "$(selinux "$OUT.part" "/$FP")" = "$(tr -d '\0' < "$WORK/ctx.f$NF")" ] || { echo "rótulo de /$FP errado" >&2; exit 4; }
    debugfs -R "dump /$FP $WORK/check.f" "$OUT.part" 2>/dev/null
    cmp -s "$WORK/check.f" "$WORK/file.$NF" || { echo "conteúdo de /$FP difere da origem" >&2; exit 4; }
  done < "$WORK/files.tsv"
fi
if [ "$NX_ACTIVE" = 1 ]; then
  debugfs -R "dump $NX_P $WORK/nx_check.bin" "$OUT.part" 2>/dev/null || true
  [ -s "$WORK/nx_check.bin" ] || { echo "nativeexp: $NX_P ausente na candidata" >&2; exit 4; }
  [ "$(sha_of "$WORK/nx_check.bin")" = "$NX_NEW_SHA" ] || { echo "nativeexp: SHA-256 de $NX_P RELIDO da candidata difere do aprovado" >&2; exit 4; }
  cmp -s "$WORK/nx_check.bin" "$WORK/nx_new.bin" || { echo "nativeexp: binário gravado difere do novo" >&2; exit 4; }
  python3 "$SCRIPT_DIR/nativeexp_approval.py" check-binaries "$WORK/nx_orig.bin" "$WORK/nx_check.bin" --label "$NX_LABEL" || { echo "nativeexp: diferença fora da janela na candidata" >&2; exit 4; }
  expect_meta "$OUT.part" "$NX_P" "$NX_META"
  [ "$(selinux "$OUT.part" "$NX_P")" = "$NX_CTX" ] || { echo "nativeexp: rótulo SELinux de $NX_P mudou" >&2; exit 4; }
  [ "$(debugfs -R "ea_list $NX_P" "$OUT.part" 2>/dev/null | grep -c ' = ' || true)" = 1 ] || { echo "nativeexp: xattr de $NX_P mudou" >&2; exit 4; }
  debugfs -R "stat $NX_P" "$OUT.part" 2>/dev/null | grep -Eq 'Type: regular' || { echo "nativeexp: $NX_P não é arquivo regular" >&2; exit 4; }
  [ "$(debugfs -R "stat $NX_P" "$OUT.part" 2>/dev/null | sed -n 's/.*Flags: \(0x[0-9a-fA-F]*\).*/\1/p' | head -1)" = "$NX_FLAGS" ] || { echo "nativeexp: flags do inode de $NX_P difere do original ($NX_FLAGS)" >&2; exit 4; }
  echo "nativeexp: $NX_P relido da imagem candidata: sha $NX_NEW_SHA, metadados e rótulo iguais aos do original"
fi
for p in /bin/sh /bin/toolbox /bin/didisrv "$MODEL_DIR" "$MODEL_APK" /framework/framework-res.apk /lib/hw/gps.zkwAT6558R.so; do
  a="$(debugfs -R "stat $p" "$ORIG" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  b="$(debugfs -R "stat $p" "$OUT.part" 2>/dev/null | grep -E 'Mode|User|Size' || true)"
  [ "$a" = "$b" ] || { echo "metadado mudou em $p" >&2; exit 4; }
done

echo "[6] manifesto + sidecars"
CAND_SHA="$(sha_of "$OUT.part")"
RECIPE_C="$(realpath -m -- "$RECIPE")"; RECIPE_SHA="$(sha_of "$RECIPE")"
GIT_COMMIT="$(git -c safe.directory="$ROOT_C" -C "$ROOT_C" rev-parse HEAD 2>/dev/null || true)"
DEBUGFS_V="$(debugfs -V 2>&1 | head -n1 || true)"; E2FSCK_V="$(e2fsck -V 2>&1 | head -n1 || true)"
M_RECIPE="$RECIPE_C" M_RECIPE_SHA="$RECIPE_SHA" M_ORIG_SHA="$ORIG_SHA" M_CAND_SHA="$CAND_SHA" M_GIT="$GIT_COMMIT" \
M_OPTIONAL="${INJECT_OPTIONAL:-}" M_DEBUGFS_V="$DEBUGFS_V" M_E2FSCK_V="$E2FSCK_V" M_WORK="$WORK" \
M_ORIG_VERDICT="$ORIG_VERDICT" M_ORIG_CODE="$ORIG_FSCK_CODE" M_CAND_VERDICT="$CAND_VERDICT" M_CAND_CODE="$CAND_FSCK_CODE" \
M_DEST_APK="$DEST_APK" M_APK_PKG="$APK_PKG" M_APK_SRC="$APK_SRC" M_APK_SHA="$APK_SHA" M_OUT="$OUT" \
M_NX_ACTIVE="$NX_ACTIVE" M_NX_PATH="${NX_P:-}" M_NX_SRC="${NX_SRC_SHA:-}" M_NX_NEW="${NX_NEW_SHA:-}" M_NX_AID="${NX_AID:-}" M_NX_ASHA="${NX_ASHA:-}" M_NX_EVID="${NX_EVID:-}" \
python3 - <<'PY'
import datetime, json, os
E = os.environ
w = E["M_WORK"]
recipe = json.load(open(E["M_RECIPE"], encoding="utf-8"))
app = next(o for o in recipe["operations"] if o.get("op") == "add_app")
meas = json.load(open(os.path.join(w, "apk_measure.json"), encoding="utf-8"))
assert meas.get("compare") == "OK" and meas.get("package") == app.get("package")
def tsv(name):
    p = os.path.join(w, name)
    return [l.rstrip("\n").split("\t") for l in open(p, encoding="utf-8")] if os.path.exists(p) and os.path.getsize(p) else []
def lines(name):
    return [l.rstrip("\n") for l in open(os.path.join(w, name), encoding="utf-8")]
ops = [{"op": "add_app", "dest": E["M_DEST_APK"], "package": E["M_APK_PKG"]}]
ops += [{"op": "set_prop", "key": k, "value": v} for k, v in tsv("props.tsv")]
ops += [{"op": "remove_app", "mode": "disable", "package": pkg, "from": "/" + p, "moved_to": "/.308os-removed/" + p} for p, pkg in tsv("removes.tsv")]
ops += [{"op": "add_file", "path": "/" + p, "mode": m, "src_basename": os.path.basename(s)} for p, s, m, u, g in tsv("files.tsv")]
if E.get("M_NX_ACTIVE") == "1":
    # EXPERIMENTO autorizado (variante nativeexp): NÃO é prova de campo; o sha novo foi RELIDO de dentro da imagem candidata (etapa [5])
    ops.append({"op": "replace_system_binary", "variant": "nativeexp", "path": E["M_NX_PATH"], "src_sha256": E["M_NX_SRC"],
                "new_sha256": E["M_NX_NEW"], "read_back_sha256_from_image": E["M_NX_NEW"], "approval_id": E["M_NX_AID"],
                "approval_manifest_sha256": E["M_NX_ASHA"], "evidence_class": E["M_NX_EVID"], "hardware_field_proven": False})
man = {
    "schema": "308os-inject-manifest/1",
    "generated_utc": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "source_image_sha256": E["M_ORIG_SHA"],
    "candidate_sha256": E["M_CAND_SHA"],
    "candidate_image": os.path.basename(E["M_OUT"]),
    "recipe": {"path": E["M_RECIPE"], "sha256": E["M_RECIPE_SHA"], "name": recipe.get("name"),
               "image_output": (recipe.get("image") or {}).get("output")},
    "git_commit": E["M_GIT"] or None,
    # valores MEDIDOS (apk_measure.py); a receita só entra como "recipe_declared" para comparação
    "apk": {"sha256": E["M_APK_SHA"], "package": meas.get("package"), "versionCode": meas.get("versionCode"),
            "versionName": meas.get("versionName"), "minSdk": meas.get("minSdk"), "home_activity": meas.get("home_activity"),
            "signer_sha256": meas.get("signer_sha256"), "src": E["M_APK_SRC"], "dest": E["M_DEST_APK"],
            "measurement": {"real": meas.get("real"), "tool": meas.get("tool"), "compare": meas.get("compare"),
                            "recipe_declared": meas.get("recipe_declared")}},
    "operations": ops,
    "inject_optional": [x for x in E["M_OPTIONAL"].split(",") if x],
    "tools": {"debugfs": E["M_DEBUGFS_V"], "e2fsck": E["M_E2FSCK_V"]},
    "fsck_gate": {
        "original": {"verdict": E["M_ORIG_VERDICT"], "e2fsck_exit": int(E["M_ORIG_CODE"]), "issues": lines("issues_orig.txt")},
        "candidate": {"verdict": E["M_CAND_VERDICT"], "e2fsck_exit": int(E["M_CAND_CODE"]), "issues": lines("issues_cand.txt"),
                      "baseline": "conjunto de problemas do original"},
    },
    "boot_status": "NAO_TESTADO",
    "recovery_status": "R2_NAO_COMPROVADO",
    "field_status": "NAO_INSTALADO",
}
with open(os.path.join(w, "manifest.json"), "w", encoding="utf-8") as f:
    json.dump(man, f, indent=2, ensure_ascii=False)
    f.write("\n")
PY
SIDE_CREATED=1     # sidecars antes do mv final: se algo falhar daqui até o mv, o trap remove .part E sidecars
printf '%s  %s\n%s  %s\n%s  %s\n' "$ORIG_SHA" "$ORIG" "$APK_SHA" "$APK_SRC" "$CAND_SHA" "$OUT" > "$OUT.sha256"
cp -- "$WORK/manifest.json" "$OUT.manifest.json"
[ ! -e "$OUT" ] || { echo "recusado: $OUT surgiu durante a execução" >&2; exit 2; }
mv -- "$OUT.part" "$OUT"
DONE=1
cat "$OUT.sha256"
echo "manifesto: $OUT.manifest.json (boot NAO_TESTADO · recuperação R2_NAO_COMPROVADO · campo NAO_INSTALADO)"
echo "OK: imagem candidata (NÃO gravada em lugar nenhum). Rode rom/check_images.sh --recipe <receita> para o diff lógico e a allowlist."
