#!/usr/bin/env bash
# Checagens somente-leitura de uma imagem candidata contra o original (ext4). Roda em Linux/WSL com e2fsprogs.
# Uso: rom/check_images.sh <system.img original> <candidata.img> <pasta_de_relatorios> [--recipe <receita.json>]
#      (a receita também pode vir como 4º argumento posicional; INJECT_OPTIONAL=<id>[,<id>] inclui ops opcionais, como em inject.sh)
# Gera: e2fsck_*.txt, e2fsck_*_issues.txt, dumpe2fs_diff.txt, tree_{orig,cand}.tsv, xattr_{orig,cand}.txt, tree_diff.txt, blocks_diff.txt,
#       build_prop_{orig,cand}.txt, build_prop_diff.txt, SUMMARY.txt e (se houver violação) ALLOWLIST_VIOLATIONS.txt
# Nunca grava nas imagens (debugfs sem -w, e2fsck -fn, dumpe2fs -h). Não copia imagens (opera via /mnt/c).
# Gates (os relatórios são sempre gravados antes de sair):
#   * e2fsck (rom/fsck_gate.sh): original só com o aviso tolerado; candidata só com problemas já presentes no original;
#   * allowlist (com receita): só podem diferir os caminhos derivados da receita (add_app, set_prop => /build.prop, add_file,
#     remove_app disable => origem removida + /.308os-removed/...). Pais mudando só de tamanho são tolerados; xattr diferente NUNCA;
#   * build.prop: o conjunto de chaves alteradas tem de ser exatamente o dos set_prop da receita (e com os valores da receita).
#   Sem receita: a allowlist é só informativa, mas o gate e2fsck continua valendo.
# Códigos de saída: 0 ok · 2 uso/ferramenta ausente · 3 original reprovado no e2fsck · 4 candidata reprovada no e2fsck
#   · 5 falha ao gerar relatórios · 6 violação da allowlist/build.prop · 7 e2fsck falhou operacionalmente (código fora de 0/4).
set -euo pipefail

usage() { echo "uso: $0 <system.img original> <candidata.img> <pasta_de_relatorios> [--recipe <receita.json>]" >&2; exit 2; }
RECIPE=""; POS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --recipe) [ $# -ge 2 ] || usage; RECIPE="$2"; shift 2;;
    --recipe=*) RECIPE="${1#--recipe=}"; shift;;
    *) POS+=("$1"); shift;;
  esac
done
[ "${#POS[@]}" -ge 3 ] && [ "${#POS[@]}" -le 4 ] || usage
ORIG="${POS[0]}"; CAND="${POS[1]}"; OUT="${POS[2]}"
[ -n "$RECIPE" ] || RECIPE="${POS[3]:-}"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
for t in debugfs e2fsck dumpe2fs python3; do command -v "$t" >/dev/null || { echo "falta $t" >&2; exit 2; }; done
[ -f "$SCRIPT_DIR/fsck_gate.sh" ] || { echo "rom/fsck_gate.sh ausente" >&2; exit 2; }
# shellcheck disable=SC1091
. "$SCRIPT_DIR/fsck_gate.sh"
[ -f "$ORIG" ] || { echo "original inexistente: $ORIG" >&2; exit 2; }
[ -f "$CAND" ] || { echo "candidata inexistente: $CAND" >&2; exit 2; }
[ -z "$RECIPE" ] || [ -f "$RECIPE" ] || { echo "receita inexistente: $RECIPE" >&2; exit 2; }
mkdir -p -- "$OUT"
rm -f -- "$OUT/ALLOWLIST_VIOLATIONS.txt"

ORIG_G=0; CAND_G=0
fsck_gate "$ORIG" "" "$OUT/e2fsck_orig.txt" "$OUT/e2fsck_orig_issues.txt" || ORIG_G=$?
ORIG_V="$FSCK_VERDICT"; ORIG_CODE="$FSCK_RC"
BASE=""; if [ "$ORIG_G" -ne 2 ] && [ -f "$OUT/e2fsck_orig_issues.txt" ]; then BASE="$OUT/e2fsck_orig_issues.txt"; fi
fsck_gate "$CAND" "$BASE" "$OUT/e2fsck_cand.txt" "$OUT/e2fsck_cand_issues.txt" || CAND_G=$?
CAND_V="$FSCK_VERDICT"; CAND_CODE="$FSCK_RC"
dumpe2fs -h "$ORIG" 2>/dev/null > "$OUT/dumpe2fs_orig.txt" || true
dumpe2fs -h "$CAND" 2>/dev/null > "$OUT/dumpe2fs_cand.txt" || true
diff "$OUT/dumpe2fs_orig.txt" "$OUT/dumpe2fs_cand.txt" > "$OUT/dumpe2fs_diff.txt" || true

PY_RC=0
python3 - "$ORIG" "$CAND" "$OUT" "$RECIPE" <<'PY' || PY_RC=$?
import difflib, json, os, re, subprocess, sys, tempfile
orig, cand, out, recipe_path = sys.argv[1:5]

def q(p):
    """debugfs aceita aspas duplas; só cita quando há espaço/aspas (nomes comuns seguem iguais)."""
    return '"' + p.replace('"', '\\"') + '"' if re.search(r'[\s"]', p) else p

def unq(s):
    return s[1:-1].replace('\\"', '"') if len(s) >= 2 and s[0] == '"' and s[-1] == '"' else s

def dbg(img, cmds):
    with tempfile.NamedTemporaryFile("w", suffix=".cmds", delete=False, encoding="utf-8") as f:
        f.write("\n".join(cmds) + "\n"); p = f.name
    try:
        r = subprocess.run(["debugfs", "-f", p, img], capture_output=True, text=True, errors="replace")
    finally:
        os.unlink(p)
    return r.stdout

def walk(img):
    """{caminho: (modo_octal, uid, gid, tamanho, inode)} varrendo por nível com 1 debugfs por nível."""
    tree = {}; level = ["/"]
    while level:
        text = dbg(img, [f"ls -p {q(d)}" for d in level])
        nxt = []; cur = None
        for line in text.splitlines():
            if line.startswith("debugfs: ls -p "):
                cur = unq(line[len("debugfs: ls -p "):]); continue
            m = re.match(r"^/(\d+)/(\d+)/(\d+)/(\d+)/(.*)/(\d*)/$", line)
            if not m or cur is None:
                continue
            ino, mode, uid, gid, name, size = m.groups()
            if name in (".", ".."):
                continue
            path = (cur.rstrip("/") + "/" + name)
            mo = int(mode, 8)
            tree[path] = (f"{mo:o}", int(uid), int(gid), int(size or 0), int(ino))
            if (mo & 0o170000) == 0o040000:
                nxt.append(path)
        level = nxt
    return tree

def xattrs(img, paths):
    res = {}; cur = None
    for i in range(0, len(paths), 4000):
        text = dbg(img, [f"ea_list {q(p)}" for p in paths[i:i + 4000]])
        for line in text.splitlines():
            if line.startswith("debugfs: ea_list "):
                cur = unq(line[len("debugfs: ea_list "):]); res[cur] = []
            elif cur is not None and line.startswith("  ") and "(" in line:
                res[cur].append(line.strip())
    return res

def dump_file(img, path):
    fd, tmp = tempfile.mkstemp(); os.close(fd)
    try:
        dbg(img, [f"dump {q(path)} {tmp}"])
        with open(tmp, "rb") as f:
            return f.read().decode("utf-8", "replace")
    finally:
        os.unlink(tmp)

def parse_props(text):
    d = {}
    for ln in text.splitlines():
        ln = ln.strip()
        if ln and not ln.startswith("#") and "=" in ln:
            k, v = ln.split("=", 1); d[k] = v
    return d

to, tc = walk(orig), walk(cand)
with open(f"{out}/tree_orig.tsv", "w") as f:
    for p in sorted(to): f.write("\t".join(map(str, (p,) + to[p])) + "\n")
with open(f"{out}/tree_cand.tsv", "w") as f:
    for p in sorted(tc): f.write("\t".join(map(str, (p,) + tc[p])) + "\n")

added = sorted(set(tc) - set(to)); removed = sorted(set(to) - set(tc))
both = set(to) & set(tc)
changed = sorted(p for p in both if to[p][:4] != tc[p][:4])
inode_changed = sorted(p for p in both if to[p][:4] == tc[p][:4] and to[p][4] != tc[p][4])
inode_any = sorted(p for p in both if to[p][4] != tc[p][4])
# um diretório pai muda de tamanho só se o bloco de entradas crescer; registrado em 'changed' e explicado no relatório
with open(f"{out}/tree_diff.txt", "w") as f:
    f.write(f"entradas original: {len(to)}  candidata: {len(tc)}\n")
    f.write(f"ADICIONADAS ({len(added)}):\n" + "".join(f"  + {p} {tc[p][:4]}\n" for p in added))
    f.write(f"REMOVIDAS ({len(removed)}):\n" + "".join(f"  - {p} {to[p][:4]}\n" for p in removed))
    f.write(f"METADADO/TAMANHO ALTERADO ({len(changed)}):\n" + "".join(f"  ~ {p} {to[p][:4]} -> {tc[p][:4]}\n" for p in changed))
    f.write(f"MESMO METADADO, INODE NOVO ({len(inode_changed)}):\n" + "".join(f"  i {p} {to[p][4]} -> {tc[p][4]}\n" for p in inode_changed))

# xattrs: todos os caminhos da candidata (é onde o risco está: inode recriado ou novo)
allp = sorted(tc)
xo, xc = xattrs(orig, sorted(to)), xattrs(cand, allp)
with open(f"{out}/xattr_orig.txt", "w") as f:
    for p in sorted(xo): f.write(p + "\t" + " | ".join(xo[p]) + "\n")
with open(f"{out}/xattr_cand.txt", "w") as f:
    for p in sorted(xc): f.write(p + "\t" + " | ".join(xc[p]) + "\n")
xdiff = sorted(p for p in set(xo) & set(xc) if xo[p] != xc[p])
xmissing = sorted(p for p in set(xc) if not xc[p])
with open(f"{out}/xattr_diff.txt", "w") as f:
    f.write(f"caminhos com xattr diferente do original ({len(xdiff)}):\n" + "".join(f"  {p}\n    orig: {xo[p]}\n    cand: {xc[p]}\n" for p in xdiff))
    f.write(f"caminhos da candidata SEM xattr ({len(xmissing)}), amostra:\n" + "".join(f"  {p}\n" for p in xmissing[:20]))
    f.write("xattr dos adicionados:\n" + "".join(f"  {p}: {xc.get(p)}\n" for p in added))

# build.prop: dump dos dois lados + diff (sempre; é o gate de chaves quando há receita)
bo, bc = dump_file(orig, "/build.prop"), dump_file(cand, "/build.prop")
with open(f"{out}/build_prop_orig.txt", "w", encoding="utf-8") as f: f.write(bo)
with open(f"{out}/build_prop_cand.txt", "w", encoding="utf-8") as f: f.write(bc)
with open(f"{out}/build_prop_diff.txt", "w", encoding="utf-8") as f:
    f.write("".join(difflib.unified_diff(bo.splitlines(True), bc.splitlines(True), "orig/build.prop", "cand/build.prop")))
po, pc = parse_props(bo), parse_props(bc)
props_changed = sorted(k for k in set(po) | set(pc) if po.get(k) != pc.get(k))

# blocos de 4 KiB diferentes (informativo)
B = 4096; n = 0; total = 0; first = []
with open(orig, "rb") as a, open(cand, "rb") as b:
    blk = 0
    while True:
        x = a.read(B * 256); y = b.read(B * 256)
        if not x and not y: break
        for i in range(0, max(len(x), len(y)), B):
            total += 1
            if x[i:i + B] != y[i:i + B]:
                n += 1
                if len(first) < 100000: first.append(blk)
            blk += 1
with open(f"{out}/blocks_diff.txt", "w") as f:
    f.write(f"blocos de 4 KiB diferentes: {n} de {total}\n")
    # faixas contíguas
    ranges = []
    for b_ in first:
        if ranges and b_ == ranges[-1][1] + 1: ranges[-1][1] = b_
        else: ranges.append([b_, b_])
    f.write(f"faixas contíguas: {len(ranges)}\n")
    for r in ranges[:200]: f.write(f"  {r[0]}-{r[1]}\n")

# ---------- allowlist derivada da receita ----------
violations = []
allow_state = "INFORMATIVO (sem receita)"
if recipe_path:
    optional = {x for x in os.environ.get("INJECT_OPTIONAL", "").split(",") if x}
    d = json.load(open(recipe_path, encoding="utf-8"))
    def ip(rel):                       # caminho da receita (relativo a /system) -> caminho dentro da imagem
        s = str(rel).replace("\\", "/").lstrip("/")
        return "/" + (s[len("system/"):] if s.startswith("system/") else s)
    added_ok, removed_ok, mod_ok, want_props = set(), set(), set(), {}
    for o in d.get("operations", []):
        k = o.get("op")
        if k == "add_app":
            base = "/priv-app" if o.get("priv") else "/app"
            added_ok |= {f"{base}/{o['name']}", f"{base}/{o['name']}/{o['name']}.apk"}
        elif k == "set_prop":
            want_props[o["key"]] = o["value"]; mod_ok.add("/build.prop")
        elif k == "add_file":
            if o.get("optional") and o.get("id") not in optional:
                continue
            p = ip(o["to"])
            (mod_ok if p in to else added_ok).add(p)
        elif k == "remove_app":
            p = ip(o["apk_path"]); removed_ok.add(p)
            parts = ("/.308os-removed" + p).split("/")
            added_ok |= {"/".join(parts[:i]) for i in range(2, len(parts) + 1)}
    size_ok = {os.path.dirname(p) or "/" for p in (added_ok | removed_ok | mod_ok)}   # pais (/, /app, /priv-app, /etc, ...) só podem mudar de tamanho
    for p in added:
        if p not in added_ok: violations.append(f"ADICIONADA fora da allowlist: {p} {tc[p][:4]}")
        elif not xc.get(p): violations.append(f"ADICIONADA sem xattr: {p}")
    for p in removed:
        if p not in removed_ok: violations.append(f"REMOVIDA fora da allowlist: {p} {to[p][:4]}")
    for p in changed:
        if to[p][:3] == tc[p][:3] and (p in size_ok or p in mod_ok): continue
        violations.append(f"ALTERADA fora da allowlist: {p} {to[p][:4]} -> {tc[p][:4]}")
    for p in inode_any:
        if p not in mod_ok: violations.append(f"INODE NOVO fora da allowlist: {p} {to[p][4]} -> {tc[p][4]}")
    for p in xdiff:
        violations.append(f"XATTR diferente: {p}: {xo[p]} -> {xc[p]}")
    if not bo or not bc:
        violations.append("build.prop ilegível em uma das imagens")
    elif set(props_changed) != set(want_props):
        violations.append(f"build.prop: chaves alteradas {props_changed} != set_prop da receita {sorted(want_props)}")
    for k, v in want_props.items():
        if pc.get(k) != v:
            violations.append(f"build.prop: {k}={pc.get(k)!r} na candidata, receita pede {v!r}")
    allow_state = "OK" if not violations else f"VIOLACOES({len(violations)})"
    if violations:
        with open(f"{out}/ALLOWLIST_VIOLATIONS.txt", "w", encoding="utf-8") as f:
            f.write("\n".join(violations) + "\n")

with open(f"{out}/SUMMARY.txt", "w") as f:
    f.write(f"added={len(added)} removed={len(removed)} changed={len(changed)} inode_new={len(inode_changed)} blocks_diff={n}/{total} xattr_diff={len(xdiff)} no_xattr={len(xmissing)} build_prop_keys_changed={len(props_changed)} allowlist={allow_state}\n")
print(open(f"{out}/SUMMARY.txt").read())
for v in violations[:50]:
    print("VIOLACAO:", v, file=sys.stderr)
sys.exit(6 if violations else 0)
PY

{
  echo "e2fsck_original=$ORIG_V (codigo $ORIG_CODE, gate $ORIG_G)"
  echo "e2fsck_candidata=$CAND_V (codigo $CAND_CODE, gate $CAND_G)"
} | tee -a "$OUT/SUMMARY.txt"
echo "relatórios em $OUT"

# Códigos de saída: operacional (7) > original (3) > candidata (4) > allowlist/build.prop (6) > relatório (5)
if [ "$ORIG_G" = 2 ] || [ "$CAND_G" = 2 ]; then echo "FALHA: e2fsck não conseguiu verificar uma das imagens (ver e2fsck_*.txt)" >&2; exit 7; fi
if [ "$ORIG_G" = 1 ]; then echo "FALHA: original com problemas fora do aviso tolerado (e2fsck_orig_issues.txt)" >&2; exit 3; fi
if [ "$CAND_G" = 1 ]; then echo "FALHA: candidata com problemas novos em relação ao original (e2fsck_cand_issues.txt)" >&2; exit 4; fi
if [ "$PY_RC" = 6 ]; then echo "FALHA: violações da allowlist/build.prop (ALLOWLIST_VIOLATIONS.txt)" >&2; exit 6; fi
if [ "$PY_RC" != 0 ]; then echo "FALHA: geração dos relatórios terminou com código $PY_RC" >&2; exit 5; fi
exit 0
