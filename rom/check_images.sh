#!/usr/bin/env bash
# Checagens somente-leitura de uma imagem candidata contra o original (ext4). Roda em Linux/WSL com e2fsprogs.
# Uso: rom/check_images.sh <system.img original> <candidata.img> <pasta_de_relatorios> [--recipe <receita.json>]
#      (a receita também pode vir como 4º argumento posicional; INJECT_OPTIONAL=<id>[,<id>] inclui ops opcionais, como em inject.sh)
# Gera: e2fsck_*.txt, e2fsck_*_issues.txt, dumpe2fs_diff.txt, tree_{orig,cand}.tsv, xattr_{orig,cand}.txt, tree_diff.txt, blocks_diff.txt,
#       build_prop_{orig,cand}.txt, build_prop_diff.txt, content_manifest_{orig,cand}.tsv (com receita), SUMMARY.txt e (se houver
#       violação) ALLOWLIST_VIOLATIONS.txt. SUMMARY: allowlist=OK|VIOLACOES(n)|NAO_AVALIADA content=OK|VIOLADO|NAO_AVALIADO e, no fim,
#       APROVAVEL=SIM só com receita + e2fsck ok + allowlist=OK + content=OK (sem receita: sempre APROVAVEL=NAO).
# Nunca grava nas imagens (debugfs sem -w, e2fsck -fn, dumpe2fs -h). Não copia imagens (opera via /mnt/c).
# Gate de CONTEÚDO (O-02, só com receita): manifesto SHA-256 por caminho de cada imagem (debugfs rdump / <dir> sem -p, em CONTENT_TMPDIR
#   nativo do WSL, nunca /mnt/*; um rdump por vez, apagado ao fim, também por trap). Todo arquivo regular/symlink FORA da allowlist
#   precisa ter o mesmo hash/alvo do original; add_app/add_file = sha256 da receita; remove_app(disable) no caminho novo = hash antigo;
#   /build.prop = bytes reconstruídos do original + set_prop da receita. Symlinks entram à parte (readlink, nunca seguidos).
#   Todo arquivo regular/symlink da árvore tem de aparecer no manifesto (se faltar, é violação). Cache do original:
#   CONTENT_CACHE_DIR (padrão firmware/builds/content_manifests)/<sha256_do_original>.tsv, cabeçalho validado contra o sha calculado.
#   Espaço: estimado por (Block count - Free blocks) x Block size x 1,05 + CONTENT_RESERVE_MB (64); /tmp do WSL costuma ser tmpfs
#   (= RAM): então MemAvailable também conta. Insuficiente => exit 5 com mensagem. CONTENT_TMPDIR=/var/tmp usa o disco do WSL.
#   Sem receita o gate de conteúdo (e o rdump) é pulado: content=NAO_AVALIADO.
# Gates (os relatórios são sempre gravados antes de sair):
#   * e2fsck (rom/fsck_gate.sh): original só com o aviso tolerado; candidata só com problemas já presentes no original;
#   * allowlist (com receita): só podem diferir os caminhos derivados da receita (add_app, set_prop => /build.prop, add_file,
#     remove_app disable => origem removida + /.308os-removed/...). Pais mudando só de tamanho são tolerados; xattr diferente NUNCA;
#     variante nativeexp (rótulo ro.308os.rom=7.1-0.9-nativeexp + op validada por rom/nativeexp_approval.py): admite SOMENTE a troca de
#     /bin/gocsdk_xr829 (mesmo tamanho/modo/uid/gid/xattr; sha = candidato aprovado; só as janelas do perfil diferem do original: 30 B na 0.9/1.0.0, 30 B + 2 B na 1.1.0);
#   * build.prop: o conjunto de chaves alteradas tem de ser exatamente o dos set_prop da receita (e com os valores da receita).
#   Sem receita: allowlist/conteúdo NAO_AVALIADOS (APROVAVEL=NAO), mas o gate e2fsck continua valendo.
# Códigos de saída: 0 ok · 2 uso/ferramenta ausente · 3 original reprovado no e2fsck · 4 candidata reprovada no e2fsck
#   · 5 falha ao gerar relatórios/conteúdo não avaliável (espaço insuficiente, rdump com erro) · 6 violação da allowlist/build.prop/conteúdo
#   · 7 e2fsck falhou operacionalmente (código fora de 0/4).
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
rm -f -- "$OUT/ALLOWLIST_VIOLATIONS.txt" "$OUT/SUMMARY.txt" "$OUT/content_manifest_orig.tsv" "$OUT/content_manifest_cand.tsv"

CONTENT_WORK=""
cleanup() { if [ -n "$CONTENT_WORK" ]; then rm -rf -- "$CONTENT_WORK"; fi; }
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

ORIG_G=0; CAND_G=0
fsck_gate "$ORIG" "" "$OUT/e2fsck_orig.txt" "$OUT/e2fsck_orig_issues.txt" || ORIG_G=$?
ORIG_V="$FSCK_VERDICT"; ORIG_CODE="$FSCK_RC"
BASE=""; if [ "$ORIG_G" -ne 2 ] && [ -f "$OUT/e2fsck_orig_issues.txt" ]; then BASE="$OUT/e2fsck_orig_issues.txt"; fi
fsck_gate "$CAND" "$BASE" "$OUT/e2fsck_cand.txt" "$OUT/e2fsck_cand_issues.txt" || CAND_G=$?
CAND_V="$FSCK_VERDICT"; CAND_CODE="$FSCK_RC"
dumpe2fs -h "$ORIG" 2>/dev/null > "$OUT/dumpe2fs_orig.txt" || true
dumpe2fs -h "$CAND" 2>/dev/null > "$OUT/dumpe2fs_cand.txt" || true
diff "$OUT/dumpe2fs_orig.txt" "$OUT/dumpe2fs_cand.txt" > "$OUT/dumpe2fs_diff.txt" || true

# --- preparo do gate de conteúdo (só com receita e imagens legíveis) ---------------------------------------------------
CONTENT_ERR=""; CONTENT_SKIP=0; ORIG_SHA256=""
export CONTENT_CACHE_DIR="${CONTENT_CACHE_DIR:-$SCRIPT_DIR/../firmware/builds/content_manifests}"
if [ -n "$RECIPE" ]; then
  if [ "$ORIG_G" = 2 ] || [ "$CAND_G" = 2 ]; then
    CONTENT_SKIP=1
  else
    CT="${CONTENT_TMPDIR:-/tmp}"
    case "$CT" in
      /mnt|/mnt/*) CONTENT_ERR="CONTENT_TMPDIR não pode ficar em /mnt (disco do Windows via 9p): $CT";;
      /*) case "$CT" in *[!A-Za-z0-9._/+-]*) CONTENT_ERR="CONTENT_TMPDIR com caracteres inseguros para o debugfs: $CT";; esac;;
      *) CONTENT_ERR="CONTENT_TMPDIR deve ser caminho absoluto: $CT";;
    esac
    if [ -z "$CONTENT_ERR" ]; then
      [ -d "$CT" ] && [ -w "$CT" ] || CONTENT_ERR="CONTENT_TMPDIR inexistente ou sem escrita: $CT"
    fi
    if [ -z "$CONTENT_ERR" ]; then
      CONTENT_WORK="$(mktemp -d "$CT/t308content.XXXXXX")" || { CONTENT_WORK=""; CONTENT_ERR="mktemp falhou em $CT"; }
    fi
    if [ -z "$CONTENT_ERR" ]; then
      ORIG_SHA256="$(sha256sum -- "$ORIG" | cut -d' ' -f1)"
    fi
  fi
fi
export CONTENT_WORK CONTENT_ERR CONTENT_SKIP ORIG_SHA256

PY_RC=0
export SCRIPT_DIR
python3 - "$ORIG" "$CAND" "$OUT" "$RECIPE" <<'PY' || PY_RC=$?
import difflib, hashlib, json, os, re, shutil, subprocess, sys, tempfile
orig, cand, out, recipe_path = sys.argv[1:5]
MIB = 1 << 20
C_WORK, C_ERR = os.environ.get("CONTENT_WORK", ""), os.environ.get("CONTENT_ERR", "")
C_SKIP, C_CACHE = os.environ.get("CONTENT_SKIP") == "1", os.environ.get("CONTENT_CACHE_DIR", "")
ORIG_SHA256 = os.environ.get("ORIG_SHA256", "")
try:
    C_RESERVE = max(0, int(os.environ.get("CONTENT_RESERVE_MB", "64"))) * MIB
except ValueError:
    C_RESERVE = 64 * MIB
HDR = "# 308os-content-manifest/1 orig_sha256="


class ContentError(Exception):
    """Conteúdo não avaliável (espaço, rdump com erro, ...): content=NAO_AVALIADO, exit 5."""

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

def dump_bytes(img, path):
    fd, tmp = tempfile.mkstemp(); os.close(fd)
    try:
        dbg(img, [f"dump {q(path)} {tmp}"])
        with open(tmp, "rb") as f:
            return f.read()
    finally:
        os.unlink(tmp)

def used_bytes(img):
    o = subprocess.run(["dumpe2fs", "-h", img], capture_output=True, text=True, errors="replace").stdout
    v = {}
    for ln in o.splitlines():
        k, _, x = ln.partition(":"); v[k.strip()] = x.strip()
    try:
        return (int(v["Block count"]) - int(v["Free blocks"])) * int(v["Block size"])
    except (KeyError, ValueError) as ex:
        raise ContentError(f"dumpe2fs -h de {img} sem Block count/Free blocks/Block size ({ex}); não consigo estimar o espaço")

def mem_available():
    try:
        for ln in open("/proc/meminfo"):
            if ln.startswith("MemAvailable:"):
                return int(ln.split()[1]) * 1024
    except OSError:
        pass
    return None

def check_space(img, workdir):
    used = used_bytes(img)
    need = int(used * 1.05) + C_RESERVE
    st = os.statvfs(workdir); free = st.f_bavail * st.f_frsize
    ft = subprocess.run(["stat", "-f", "-c", "%T", workdir], capture_output=True, text=True).stdout.strip()
    if free < need:
        raise ContentError(f"espaco insuficiente em {os.path.dirname(workdir)} ({ft}): livre {free // MIB} MiB < necessario {need // MIB} MiB "
                           f"(usado {used // MIB} MiB x 1,05 + reserva {C_RESERVE // MIB} MiB). Defina CONTENT_TMPDIR=<dir nativo do WSL com espaço> (ex.: /var/tmp)")
    if ft == "tmpfs":
        mem = mem_available()
        if mem is None or mem < need + 256 * MIB:
            raise ContentError(f"{os.path.dirname(workdir)} é tmpfs (RAM): MemAvailable {None if mem is None else mem // MIB} MiB < necessario {need // MIB} MiB + 256 MiB. "
                               f"Defina CONTENT_TMPDIR=/var/tmp (ext4 do WSL) ou libere memória")

def hash_tree(root):
    """{caminho: (kind, valor)}: f=sha256 de arquivo regular · l=alvo do symlink (readlink; nunca seguido) · o=outro tipo."""
    def onerr(e):
        raise ContentError(f"varredura do rdump falhou: {e}")
    m = {}
    for dp, dn, fn in os.walk(root, followlinks=False, onerror=onerr):
        rel0 = os.path.relpath(dp, root)
        base = "/" if rel0 == "." else "/" + rel0.replace(os.sep, "/") + "/"
        for n in dn:
            full = os.path.join(dp, n)
            if os.path.islink(full):             # symlink para diretório aparece em dirnames e não é descido
                m[base + n] = ("l", os.readlink(full))
        for n in fn:
            full = os.path.join(dp, n)
            if os.path.islink(full):
                m[base + n] = ("l", os.readlink(full))
            elif os.path.isfile(full):
                h = hashlib.sha256()
                with open(full, "rb") as f:
                    for b in iter(lambda: f.read(MIB), b""):
                        h.update(b)
                m[base + n] = ("f", h.hexdigest())
            else:
                m[base + n] = ("o", "")
    return m

def content_manifest(img, label):
    """rdump (sem -p) da imagem para <CONTENT_WORK>/<label>, hashes, e APAGA o rdump antes de voltar (um por vez)."""
    work = os.path.join(C_WORK, label)
    os.mkdir(work)
    try:
        check_space(img, work)
        r = subprocess.run(["debugfs", "-R", f"rdump / {work}", img], capture_output=True, text=True, errors="replace")
        errs = [l for l in r.stderr.splitlines() if l.strip() and not l.startswith("debugfs ")]
        if r.returncode != 0 or errs:
            raise ContentError(f"debugfs rdump de {img} reportou erro (rc={r.returncode}): {' | '.join(errs[:5])}")
        return hash_tree(work)
    finally:
        shutil.rmtree(work, ignore_errors=True)

def write_manifest(path, man, header_sha):
    with open(path, "w", encoding="utf-8") as f:
        f.write(HDR + header_sha + "\n")
        for p in sorted(man):
            k, v = man[p]
            f.write(f"{k}\t{json.dumps(v) if k == 'l' else v}\t{json.dumps(p)}\n")

def read_manifest(path, sha):
    """None se ausente/inválido/de outra imagem (=> recalcular)."""
    try:
        lines = open(path, encoding="utf-8").read().split("\n")
        if lines[0] != HDR + sha:
            return None
        man = {}
        for ln in lines[1:]:
            if not ln:
                continue
            k, v, p = ln.split("\t", 2)
            man[json.loads(p)] = (k, json.loads(v) if k == "l" else v)
        return man
    except (OSError, ValueError, IndexError):
        return None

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
allow_state = "NAO_AVALIADA"
content_state, content_err, content_note = "NAO_AVALIADO", "", ""
if recipe_path:
    optional = {x for x in os.environ.get("INJECT_OPTIONAL", "").split(",") if x}
    d = json.load(open(recipe_path, encoding="utf-8"))
    def ip(rel):                       # caminho da receita (relativo a /system) -> caminho dentro da imagem
        s = str(rel).replace("\\", "/").lstrip("/")
        return "/" + (s[len("system/"):] if s.startswith("system/") else s)
    added_ok, removed_ok, mod_ok, want_props = set(), set(), set(), {}
    want_hash, moved_new = {}, {}          # caminho -> sha256 da receita ; caminho novo (/.308os-removed/...) -> caminho original
    nx_path, nx_mod = None, None           # variante nativeexp: caminho da única troca de binário admitida
    for o in d.get("operations", []):
        k = o.get("op")
        if k == "replace_system_binary":
            # só a variante nativeexp: rótulo + op validada pelo validador único (constantes do código, manifesto, bytes); qualquer outra = violação
            sys.path.insert(0, os.environ["SCRIPT_DIR"])
            import nativeexp_approval as NX
            lab_nx = next((x.get("value") for x in d.get("operations", []) if x.get("op") == "set_prop" and x.get("key") == "ro.308os.rom"), None)
            pr = NX.op_problems(o, os.path.dirname(os.environ["SCRIPT_DIR"]), None, check_files=False, label=lab_nx) if lab_nx in NX.LABELS else ["fora da variante nativeexp"]
            if pr or nx_path:
                violations.append("replace_system_binary não admitida: " + "; ".join(pr or ["mais de uma troca"]))
            else:
                nx_path = ip(o["path"]); mod_ok.add(nx_path); want_hash[nx_path] = NX.spec_for(lab_nx).new_sha
        elif k == "add_app":
            base = "/priv-app" if o.get("priv") else "/app"
            added_ok |= {f"{base}/{o['name']}", f"{base}/{o['name']}/{o['name']}.apk"}
            want_hash[f"{base}/{o['name']}/{o['name']}.apk"] = str(o.get("sha256", "")).lower()
        elif k == "set_prop":
            want_props[o["key"]] = o["value"]; mod_ok.add("/build.prop")
        elif k == "add_file":
            if o.get("optional") and o.get("id") not in optional:
                continue
            p = ip(o["to"])
            if not p.startswith("/etc/"):
                # ADR-028: unico add_file fora de /etc/ = CanAllInOne original (perfil 1.1, SHA-256 fixo); qualquer outro caminho e violacao
                sys.path.insert(0, os.environ["SCRIPT_DIR"])
                import recipe_guard_09 as RG
                lab_cai = next((x.get("value") for x in d.get("operations", []) if x.get("op") == "set_prop" and x.get("key") == "ro.308os.rom"), None)
                pr = RG.cai_problems(o, RG.PROFILES["1.1"]) if o.get("to") == RG.CAI_DST else [f"add_file fora de /etc/: {o.get('to')}"]
                if lab_cai != RG.PROFILES["1.1"]["label"]:
                    pr = pr + [f"add_file {o.get('to')} só na receita {RG.PROFILES['1.1']['label']} (ro.308os.rom={lab_cai!r})"]
                if pr:
                    violations.append("add_file não admitido: " + "; ".join(pr)); continue
                added_ok.add(os.path.dirname(p))              # diretório novo (config/app/.app); o pai-modelo só muda de tamanho/nlink (size_ok)
            (mod_ok if p in to else added_ok).add(p)
            want_hash[p] = str(o.get("sha256", "")).lower()
        elif k == "remove_app":
            p = ip(o["apk_path"]); removed_ok.add(p)
            moved_new["/.308os-removed" + p] = p
            parts = ("/.308os-removed" + p).split("/")
            added_ok |= {"/".join(parts[:i]) for i in range(2, len(parts) + 1)}
    size_ok = {os.path.dirname(p) or "/" for p in (added_ok | removed_ok | mod_ok)}   # pais (/, /app, /priv-app, /etc, ...) só podem mudar de tamanho
    for p in added:
        if p not in added_ok: violations.append(f"ADICIONADA fora da allowlist: {p} {tc[p][:4]}")
        elif not xc.get(p): violations.append(f"ADICIONADA sem xattr: {p}")
    for p in removed:
        if p not in removed_ok: violations.append(f"REMOVIDA fora da allowlist: {p} {to[p][:4]}")
    for p in changed:
        if p == nx_path:
            violations.append(f"ALTERADA (nativeexp exige mesmo modo/uid/gid/tamanho): {p} {to[p][:4]} -> {tc[p][:4]}"); continue
        if to[p][:3] == tc[p][:3] and (p in size_ok or p in mod_ok): continue
        violations.append(f"ALTERADA fora da allowlist: {p} {to[p][:4]} -> {tc[p][:4]}")
    for p in inode_any:
        if p not in mod_ok: violations.append(f"INODE NOVO fora da allowlist: {p} {to[p][4]} -> {tc[p][4]}")
    for p in xdiff:
        violations.append(f"XATTR diferente: {p}: {xo[p]} -> {xc[p]}")
    if nx_path:
        if nx_path not in to or nx_path not in tc:
            violations.append(f"nativeexp: {nx_path} ausente em uma das imagens")
        else:
            for pb in NX.binary_problems(dump_bytes(orig, nx_path), dump_bytes(cand, nx_path), lab_nx):
                violations.append(f"nativeexp {nx_path}: {pb}")
    if not bo or not bc:
        violations.append("build.prop ilegível em uma das imagens")
    elif set(props_changed) != set(want_props):
        violations.append(f"build.prop: chaves alteradas {props_changed} != set_prop da receita {sorted(want_props)}")
    for k, v in want_props.items():
        if pc.get(k) != v:
            violations.append(f"build.prop: {k}={pc.get(k)!r} na candidata, receita pede {v!r}")
    allow_state = "OK" if not violations else f"VIOLACOES({len(violations)})"

    # ---------- gate de CONTEÚDO (O-02): manifesto SHA-256 por caminho ----------
    def kinds(tree):
        return {p: int(v[0], 8) & 0o170000 for p, v in tree.items()}
    def expected_build_prop(raw):
        """bytes que inject.sh produz: troca a linha K= ou acrescenta K=V\\n no fim (build.prop precisa terminar em newline)."""
        if not raw.endswith(b"\n"):
            return None
        lines = raw.splitlines(True)
        for k, v in want_props.items():
            kb = k.encode() + b"="
            idx = [i for i, l in enumerate(lines) if l.startswith(kb)]
            if len(idx) > 1:
                return None
            nl = kb + v.encode() + b"\n"
            if idx: lines[idx[0]] = nl
            else: lines.append(nl)
        return b"".join(lines)
    cviol = []
    if C_SKIP:
        content_err = "imagem ilegível para o e2fsck: gate de conteúdo não executado"
    elif C_ERR:
        content_err = C_ERR
    elif not ORIG_SHA256 or not C_WORK:
        content_err = "gate de conteúdo sem diretório de trabalho/sha do original"
    else:
        try:
            mo = None
            cpath = os.path.join(C_CACHE, f"{ORIG_SHA256}.tsv") if C_CACHE else ""
            if cpath:
                mo = read_manifest(cpath, ORIG_SHA256)
                if mo is not None and any(
                        (t == 0o100000 and mo.get(p, ("",))[0] != "f") or (t == 0o120000 and mo.get(p, ("",))[0] != "l")
                        for p, t in kinds(to).items()):
                    mo = None                                  # cache incompleto para esta árvore: recalcula
            content_note = "original=cache" if mo is not None else "original=calculado"
            if mo is None:
                mo = content_manifest(orig, "orig")
                if cpath:
                    try:
                        os.makedirs(C_CACHE, exist_ok=True)
                        write_manifest(cpath + ".tmp", mo, ORIG_SHA256); os.replace(cpath + ".tmp", cpath)
                    except OSError as ex:
                        content_note += f" (cache não gravado: {ex})"
            write_manifest(f"{out}/content_manifest_orig.tsv", mo, ORIG_SHA256)
            mc = content_manifest(cand, "cand")
            write_manifest(f"{out}/content_manifest_cand.tsv", mc, "CANDIDATA(" + ORIG_SHA256 + ")")
            # completude (falha fechada): todo regular/symlink da árvore precisa estar no manifesto, com o mesmo tipo
            for label, tree, man in (("original", to, mo), ("candidata", tc, mc)):
                for p, t in sorted(kinds(tree).items()):
                    need = "f" if t == 0o100000 else "l" if t == 0o120000 else None
                    if need and man.get(p, ("",))[0] != need:
                        cviol.append(f"CONTEUDO nao avaliado ({label}): {p} ausente/tipo diferente no rdump")
                for p in sorted(set(man) - set(tree)):
                    cviol.append(f"CONTEUDO ({label}): {p} existe no rdump mas não na árvore do debugfs")
            raw_bp = dump_bytes(orig, "/build.prop")
            bp_sha = None
            if want_props:
                eb = expected_build_prop(raw_bp)
                bp_sha = hashlib.sha256(eb).hexdigest() if eb is not None else None
                if bp_sha is None:
                    cviol.append("CONTEUDO: não consegui reconstruir o build.prop esperado do original")
            for p in sorted(mc):
                if p == "/build.prop" and want_props:
                    want = ("f", bp_sha)
                elif p in want_hash:
                    want = ("f", want_hash[p])
                elif p in moved_new:
                    want = mo.get(moved_new[p])
                else:
                    want = mo.get(p)
                if want is None or not want[1] and want[0] != "o":
                    cviol.append(f"CONTEUDO sem referência (novo fora da receita): {p} {mc[p]}")
                elif mc[p] != want:
                    cviol.append(f"CONTEUDO DIFERENTE: {p}: candidata {mc[p]} != esperado {want}")
            content_state = "VIOLADO" if cviol else "OK"
        except ContentError as ex:
            content_err = str(ex)
    violations += cviol
    if violations:
        with open(f"{out}/ALLOWLIST_VIOLATIONS.txt", "w", encoding="utf-8") as f:
            f.write("\n".join(violations) + "\n")

with open(f"{out}/SUMMARY.txt", "w") as f:
    f.write(f"added={len(added)} removed={len(removed)} changed={len(changed)} inode_new={len(inode_changed)} blocks_diff={n}/{total} xattr_diff={len(xdiff)} no_xattr={len(xmissing)} build_prop_keys_changed={len(props_changed)} allowlist={allow_state} content={content_state}\n")
    if recipe_path:
        f.write(f"content_detail={content_note or '-'}" + (f" ERRO: {content_err}" if content_err else "") + "\n")
print(open(f"{out}/SUMMARY.txt").read())
for v in violations[:50]:
    print("VIOLACAO:", v, file=sys.stderr)
if content_err and recipe_path:
    print("CONTEUDO NAO AVALIADO:", content_err, file=sys.stderr)
sys.exit(6 if violations else (5 if (content_err and recipe_path and not C_SKIP) else 0))
PY

{
  echo "e2fsck_original=$ORIG_V (codigo $ORIG_CODE, gate $ORIG_G)"
  echo "e2fsck_candidata=$CAND_V (codigo $CAND_CODE, gate $CAND_G)"
} | tee -a "$OUT/SUMMARY.txt"

# Códigos de saída: operacional (7) > original (3) > candidata (4) > allowlist/build.prop/conteúdo (6) > relatório/conteúdo não avaliável (5)
RC=0; MSG=""
if [ "$ORIG_G" = 2 ] || [ "$CAND_G" = 2 ]; then RC=7; MSG="FALHA: e2fsck não conseguiu verificar uma das imagens (ver e2fsck_*.txt)"
elif [ "$ORIG_G" = 1 ]; then RC=3; MSG="FALHA: original com problemas fora do aviso tolerado (e2fsck_orig_issues.txt)"
elif [ "$CAND_G" = 1 ]; then RC=4; MSG="FALHA: candidata com problemas novos em relação ao original (e2fsck_cand_issues.txt)"
elif [ "$PY_RC" = 6 ]; then RC=6; MSG="FALHA: violações da allowlist/build.prop/conteúdo (ALLOWLIST_VIOLATIONS.txt)"
elif [ "$PY_RC" != 0 ]; then RC=5; MSG="FALHA: relatórios/conteúdo não avaliados (código $PY_RC; ver mensagem acima e SUMMARY.txt)"
fi
APROV=NAO
if [ "$RC" = 0 ] && [ -n "$RECIPE" ] && grep -qE ' allowlist=OK content=OK$' "$OUT/SUMMARY.txt" 2>/dev/null; then APROV=SIM; fi
echo "APROVAVEL=$APROV" | tee -a "$OUT/SUMMARY.txt"
echo "relatórios em $OUT"
if [ "$RC" != 0 ]; then echo "$MSG" >&2; fi
exit "$RC"
