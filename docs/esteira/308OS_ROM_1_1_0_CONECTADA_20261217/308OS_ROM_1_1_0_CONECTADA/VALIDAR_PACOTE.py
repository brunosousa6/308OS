#!/usr/bin/env python3
"""Confere o pacote: hashes, backlog, dependências e caminhos citados. Só leitura. Uso: python VALIDAR_PACOTE.py [--repo C:\\308OS] [--gerar]"""
import csv, hashlib, pathlib, re, sys
A = pathlib.Path(__file__).resolve().parent
SUM = A / "SHA256SUMS.txt"


def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def files():
    skip = {"SHA256SUMS.txt"}
    return sorted(p for p in A.rglob("*") if p.is_file() and p.name not in skip and not {"saida", "link_probe", "__pycache__"} & set(p.parts))


def main(argv):
    if "--gerar" in argv:
        SUM.write_text("".join(f"{sha(p)}  {p.relative_to(A).as_posix()}\n" for p in files()), encoding="utf-8", newline="\n")
        print("SHA256SUMS.txt gerado")
        return 0
    err, changed = [], []
    for line in SUM.read_text(encoding="utf-8").splitlines():
        h, n = line.split("  ", 1)
        if not (A / n).is_file():
            err.append("faltando: " + n)
        elif sha(A / n) != h:
            (changed if n in ("05_BACKLOG.csv", "TESTES/MATRIZ_CAMPO.csv") else err).append("alterado: " + n)
    rows = list(csv.DictReader(open(A / "05_BACKLOG.csv", encoding="utf-8-sig", newline="")))
    campo = {r["id"] for r in csv.DictReader(open(A / "TESTES/MATRIZ_CAMPO.csv", encoding="utf-8-sig", newline=""))}
    ids = [r["id"] for r in rows]
    if len(ids) != len(set(ids)):
        err.append("id repetido no backlog")
    known, new = {f"D{i}" for i in range(1, 5)}, set()
    for r in rows:
        for d in filter(None, r["depende"].split(",")):
            if d not in known:
                err.append(f"{r['id']}: depende de {d}, que não vem antes")
        known.add(r["id"])
        if r["campo"] and r["campo"] not in campo:
            err.append(f"{r['id']}: teste de campo {r['campo']} não existe")
        if not (A / "CARDS" / (r["id"] + ".md")).is_file():
            err.append("sem card: " + r["id"])
        for f in filter(None, r["arquivos"].split(";")):
            if f.startswith("+"):
                if f[1:] in new:
                    err.append(f"{r['id']}: {f[1:]} criado duas vezes")
                new.add(f[1:])
    if "--repo" in argv:
        repo = pathlib.Path(argv[argv.index("--repo") + 1])
        top = {p.name for p in repo.iterdir()}
        for r in rows:
            refs = [f.lstrip("+") for f in r["arquivos"].split(";") if f]
            refs += [x for x in re.findall(r"`([^`\s]+/[^`\s]+)`", (A / "CARDS" / (r["id"] + ".md")).read_text(encoding="utf-8")) if x.split("/")[0] in top]
            for f in sorted(set(refs)):
                if f not in new and not (repo / f).exists():
                    err.append(f"{r['id']}: caminho não existe no repositório: {f}")
            for f in (x[1:] for x in r["arquivos"].split(";") if x.startswith("+")):
                if r["estado"] == "A_FAZER" and (repo / f).exists():
                    err.append(f"{r['id']}: já existe (não recriar): {f}")
    for m in changed:
        print("normal durante a execução:", m)
    for m in err:
        print("ERRO", m)
    print(f"{'FALHOU' if err else 'OK'}: {len(rows)} cards, {len(campo)} testes de campo, {len(new)} arquivos novos")
    return 1 if err else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
