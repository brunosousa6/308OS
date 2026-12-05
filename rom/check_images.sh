#!/usr/bin/env bash
# Checagens somente-leitura de uma imagem candidata contra o original (ext4). Roda em Linux/WSL com e2fsprogs.
# Uso: rom/check_images.sh <system.img original> <candidata.img> <pasta_de_relatorios>
# Gera: e2fsck_*.txt, dumpe2fs_diff.txt, tree_{orig,cand}.tsv, xattr_{orig,cand}.txt, tree_diff.txt, blocks_diff.txt, SUMMARY.txt
# Nunca grava nas imagens (debugfs sem -w, e2fsck -fn, dumpe2fs -h). Não copia imagens (opera via /mnt/c).
set -euo pipefail
ORIG="$1"; CAND="$2"; OUT="$3"
mkdir -p "$OUT"
for t in debugfs e2fsck dumpe2fs python3; do command -v $t >/dev/null || { echo "falta $t" >&2; exit 2; }; done

e2fsck -fn "$ORIG" > "$OUT/e2fsck_orig.txt" 2>&1 || true
e2fsck -fn "$CAND" > "$OUT/e2fsck_cand.txt" 2>&1 || true
dumpe2fs -h "$ORIG" 2>/dev/null > "$OUT/dumpe2fs_orig.txt"
dumpe2fs -h "$CAND" 2>/dev/null > "$OUT/dumpe2fs_cand.txt"
diff "$OUT/dumpe2fs_orig.txt" "$OUT/dumpe2fs_cand.txt" > "$OUT/dumpe2fs_diff.txt" || true

python3 - "$ORIG" "$CAND" "$OUT" <<'PY'
import os, re, subprocess, sys, tempfile
orig, cand, out = sys.argv[1:4]

def dbg(img, cmds):
    with tempfile.NamedTemporaryFile("w", suffix=".cmds", delete=False) as f:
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
        text = dbg(img, [f"ls -p {d}" for d in level])
        nxt = []; cur = None
        for line in text.splitlines():
            if line.startswith("debugfs: ls -p "):
                cur = line[len("debugfs: ls -p "):]; continue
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
        text = dbg(img, [f"ea_list {p}" for p in paths[i:i + 4000]])
        for line in text.splitlines():
            if line.startswith("debugfs: ea_list "):
                cur = line[len("debugfs: ea_list "):]; res[cur] = []
            elif cur is not None and line.startswith("  ") and "(" in line:
                res[cur].append(line.strip())
    return res

to, tc = walk(orig), walk(cand)
with open(f"{out}/tree_orig.tsv", "w") as f:
    for p in sorted(to): f.write("\t".join(map(str, (p,) + to[p])) + "\n")
with open(f"{out}/tree_cand.tsv", "w") as f:
    for p in sorted(tc): f.write("\t".join(map(str, (p,) + tc[p])) + "\n")

added = sorted(set(tc) - set(to)); removed = sorted(set(to) - set(tc))
changed = sorted(p for p in set(to) & set(tc) if to[p][:4] != tc[p][:4])
inode_changed = sorted(p for p in set(to) & set(tc) if to[p][:4] == tc[p][:4] and to[p][4] != tc[p][4])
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

with open(f"{out}/SUMMARY.txt", "w") as f:
    f.write(f"added={len(added)} removed={len(removed)} changed={len(changed)} inode_new={len(inode_changed)} blocks_diff={n}/{total} xattr_diff={len(xdiff)} no_xattr={len(xmissing)}\n")
print(open(f"{out}/SUMMARY.txt").read())
PY
echo "relatórios em $OUT"
