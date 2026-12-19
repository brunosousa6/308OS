#!/usr/bin/env python3
"""radar_pack.py (C22, D3): prepara a base de radares OFFLINE no PC para o cartão (pendrive/SD) da central.

Recebe os `radares.csv` dos estados escolhidos (projeto Pardal, licença ODbL), valida, junta e grava, numa pasta de saída:
  radares.csv   cabeçalho lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg; só linhas válidas e ativas
  radares.meta  chave=valor (UTF-8): base_date, generated, origin_commit, count, sha256 (do radares.csv), states, attribution, license

Copie a PASTA INTEIRA para /sdcard/308os/radares (ou <volume>/308os/radares). A central não baixa nada e recusa o
arquivo se o SHA-256 não bater. A saída NUNCA vai para o Git (ver .gitignore); este script só usa a biblioteca padrão.

Uso:
  python tools/radar_pack.py --out C:\\cartao\\308os\\radares --origin-commit <hash do repositório Pardal> --base-date 2026-12-13 PR/radares.csv SC/radares.csv
"""
import argparse
import csv
import datetime
import hashlib
import io
import os
import sys

HEADER = ["lat", "lng", "kind", "limit_kmh", "source", "active", "end_lat", "end_lng", "direction_deg"]
HEADER_PREFIX = "lat,lng,kind,limit_kmh,source,active"   # mesma exigência do RadarIndex (o app aceita colunas extras no fim)
ATTRIBUTION = "Radares: Projeto Pardal (DNIT, ANTT, Inmetro, prefeituras e OpenStreetMap), licenca ODbL 1.0"
LICENSE = "ODbL-1.0"
# Caixa do Brasil, igual ao RadarIndex (fora disso a linha é recusada, nunca "corrigida")
LAT_MIN, LAT_MAX, LNG_MIN, LNG_MAX = -34.0, 6.0, -75.0, -28.0


class PackError(Exception):
    pass


def _num(text, lo=None, hi=None):
    v = float(text)
    if v != v or v in (float("inf"), float("-inf")):
        raise ValueError("nao finito")
    if lo is not None and not (lo < v < hi):
        raise ValueError("fora da faixa")
    return v


def validate_row(f):
    """Devolve a linha normalizada (9 campos) ou levanta ValueError. Campos opcionais vazios continuam vazios (nunca inventa)."""
    if len(f) < 6:
        raise ValueError("colunas a menos")
    f = [c.strip() for c in f] + [""] * (9 - len(f))
    f = f[:9]
    if any("," in c or '"' in c or "\n" in c or "\r" in c for c in f):
        raise ValueError("campo com virgula/aspas (o leitor do app nao entende)")
    _num(f[0], LAT_MIN, LAT_MAX)
    _num(f[1], LNG_MIN, LNG_MAX)
    if not f[2]:
        raise ValueError("kind vazio")
    if f[3]:
        v = _num(f[3])
        if not (0 <= v <= 200):
            raise ValueError("limite fora de 0..200")
    if f[5] not in ("0", "1"):
        raise ValueError("active deve ser 0 ou 1")
    for i in (6, 7):
        if f[i]:
            _num(f[i])
    if f[8]:
        v = _num(f[8])
        if not (0 <= v <= 360):
            raise ValueError("direcao fora de 0..360")
    return f


def read_csv(text):
    """(linhas ativas válidas, rejeitadas, inativas). Cabeçalho diferente = PackError (a base mudou de formato)."""
    rows = list(csv.reader(io.StringIO(text.lstrip("\ufeff"), newline="")))
    if not rows or ",".join(c.strip() for c in rows[0]).replace("\ufeff", "")[:len(HEADER_PREFIX)] != HEADER_PREFIX:
        raise PackError("cabecalho do CSV mudou (esperado %s...)" % HEADER_PREFIX)
    good, rejected, inactive = [], 0, 0
    for r in rows[1:]:
        if not r or all(not c.strip() for c in r):
            continue
        try:
            f = validate_row(r)
        except ValueError:
            rejected += 1
            continue
        if f[5] == "1":
            good.append(f)
        else:
            inactive += 1
    return good, rejected, inactive


def label_of(path):
    """Rótulo do estado: nome da pasta quando o arquivo é radares.csv (PR/radares.csv -> PR), senão o nome do arquivo."""
    p = os.path.abspath(path)
    base = os.path.splitext(os.path.basename(p))[0]
    return os.path.basename(os.path.dirname(p)) if base.lower() == "radares" else base


def pack(inputs, out_dir, origin_commit, base_date, today=None):
    """Gera radares.csv + radares.meta em out_dir. Devolve o dicionário da meta."""
    if not inputs:
        raise PackError("nenhum CSV de entrada")
    try:
        datetime.date.fromisoformat(base_date)
    except ValueError:
        raise PackError("base_date deve ser AAAA-MM-DD")
    seen, merged, states = set(), [], []
    rejected = inactive = dup = 0
    for path in inputs:
        with open(path, "r", encoding="utf-8-sig", newline="") as fh:
            g, rj, ia = read_csv(fh.read())
        rejected += rj
        inactive += ia
        states.append(label_of(path))
        for f in g:
            k = (f[0], f[1], f[2], f[8])   # mesmo ponto, tipo e direcao = repetido entre estados vizinhos
            if k in seen:
                dup += 1
                continue
            seen.add(k)
            merged.append(f)
    if not merged:
        raise PackError("nenhum radar ativo valido nas entradas")
    merged.sort(key=lambda f: (float(f[0]), float(f[1])))
    body = io.StringIO(newline="")
    w = csv.writer(body, lineterminator="\n", quoting=csv.QUOTE_NONE, escapechar="\\")
    w.writerow(HEADER)
    w.writerows(merged)
    data = body.getvalue().encode("utf-8")
    meta = {
        "format": "1",
        "base_date": base_date,
        "generated": (today or datetime.date.today()).isoformat(),
        "origin_commit": origin_commit,
        "count": str(len(merged)),
        "sha256": hashlib.sha256(data).hexdigest(),
        "states": ",".join(states),
        "license": LICENSE,
        "attribution": ATTRIBUTION,
    }
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(out_dir, "radares.csv"), "wb") as fh:
        fh.write(data)
    with open(os.path.join(out_dir, "radares.meta"), "w", encoding="utf-8", newline="\n") as fh:
        for k, v in meta.items():
            fh.write("%s=%s\n" % (k, v))
    meta["_rejected"], meta["_inactive"], meta["_duplicates"] = rejected, inactive, dup
    return meta


def main(argv=None):
    ap = argparse.ArgumentParser(description="Gera a base de radares (cartao da central) a partir dos CSV do Pardal.")
    ap.add_argument("csv", nargs="+", help="radares.csv de cada estado")
    ap.add_argument("--out", required=True, help="pasta de saida (copiar para <cartao>/308os/radares); fora do Git")
    ap.add_argument("--origin-commit", default="desconhecido", help="commit do repositorio Pardal de onde vieram os CSV")
    ap.add_argument("--base-date", default=datetime.date.today().isoformat(), help="data da base Pardal (AAAA-MM-DD)")
    a = ap.parse_args(argv)
    try:
        m = pack(a.csv, a.out, a.origin_commit, a.base_date)
    except (PackError, OSError) as e:
        print("ERRO: %s" % e, file=sys.stderr)
        return 1
    if a.origin_commit == "desconhecido":
        print("AVISO: --origin-commit nao informado; a meta registra 'desconhecido'.", file=sys.stderr)
    print("radares: %s | rejeitadas %d | inativas %d | repetidas %d | sha256 %s" % (m["count"], m["_rejected"], m["_inactive"], m["_duplicates"], m["sha256"]))
    print("Copie %s para <cartao>/308os/radares. NAO versione.  %s" % (a.out, ATTRIBUTION))
    return 0


if __name__ == "__main__":
    sys.exit(main())
