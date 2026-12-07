#!/usr/bin/env python3
"""Confere a linha do PREPARE_UPDATE POR CAMPOS (espelha TripBackup.REQUIRED/parse; stdlib).

Uso: python tools/prepare_check.py [ARQUIVO|-] [--json]     (sem argumento ou '-': stdin)
Aceita o involucro `data="..."` do `am broadcast`, ordem livre, campos extras; a 1a ocorrencia de um campo vence.
Subcomando `gate`: estados transporte/backup/capacidade/instalacao; 4 = timeout de PREPARE ou pull no PC.
Saidas: 0 = todos os REQUIRED confirmados; 1 = nao confirmado (ausente, timeout, pending ou valor diferente);
        3 = linha ilegivel (vazia, arquivo ausente, sem nenhum campo k=v).
Nunca trata ausencia/timeout como liberado.
"""
import argparse, hashlib, json, os, re, shutil, sqlite3, sys, tempfile
from pathlib import Path

# copia de TripBackup.REQUIRED (android/.../vehicle/TripBackup.java); tests/test_prepare_check.py confere contra o fonte
REQUIRED = [("aa", "prepared"), ("usb", "released"), ("audio", "released"), ("obd", "released"), ("trip_backup", "ok"),
            ("trip_integrity", "ok"), ("trip_queue", "drained"), ("trip_coherent", "true")]
EXTRA = ("trip_dir", "trip_file", "trip_sha256")


def parse(raw):
    s = raw or ""
    d = s.find('data="')
    if d >= 0:
        s = s[d + 6:]
        q = s.rfind('"')
        if q >= 0:
            s = s[:q]
    out = {}
    for part in re.split(r"[;\r\n]", s):
        eq = part.find("=")
        if eq <= 0:
            continue
        k, v = part[:eq].strip(), part[eq + 1:].strip()
        if k and k not in out:
            out[k] = v
    return out


def missing(fields):
    return [f"{k}={fields.get(k, 'ausente')}" for k, v in REQUIRED if fields.get(k) != v]


# ---------------------------------------------------------------- V3-02: gate por estágios (aditivo; CLI antiga intacta)
# Versões cujo PREPARE_UPDATE NÃO produz trip_* (confirmado no fonte 1f1526e/6ba7db5; a identidade real vem do dumpsys na visita).
LEGACY_NO_BACKUP = (27, 28)
EXIT_GATE_OK, EXIT_NOT_CONFIRMED, EXIT_UNREADABLE, EXIT_TIMEOUT = 0, 1, 3, 4
TRANSPORT = ("aa", "usb", "audio", "obd")


def _sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for b in iter(lambda: fh.read(65536), b""):
            h.update(b)
    return h.hexdigest()


def ids_hash(ids):
    h = hashlib.sha256()
    for i in sorted(ids):
        h.update(i.encode("utf-8"))
        h.update(b"\x0a")
    return h.hexdigest()


def verify_backup(directory, fields):
    """Verifica o export nativo JÁ NO PC. Só o arquivo principal tem SHA no manifesto.
    Retorna (ok, [motivos]). Compara sha, manifesto, integrity_check, contagens e trip_ids_sha256 (trip_content_sha256 NÃO é
    recalculado no PC: formatação de REAL difere entre Java e Python -> não verificado)."""
    why = []
    name = fields.get("trip_file", "")
    if not re.fullmatch(r"[a-zA-Z0-9_-]+\.db", name):
        return False, ["trip_file ausente/inválido"]
    src = os.path.join(directory, name)
    if not os.path.isfile(src):
        return False, ["arquivo ausente: " + name]
    if any(os.path.lexists(src + suffix) for suffix in ("-wal", "-shm", "-journal")):
        return False, ["export nativo acompanhado de sidecar SQLite; isolar nova transferência"]
    man = os.path.join(directory, name + ".manifest")
    if any(os.path.lexists(path + ".part") for path in (src, man)):
        return False, ["transferência parcial (.part) de banco ou manifesto; isolar nova transferência"]
    if not os.path.isfile(man):
        why.append("manifesto ausente")
    else:
        with open(man, "r", encoding="utf-8", errors="replace") as fh:
            mf = parse(fh.read())
        required = ("trip_file", "trip_bytes", "trip_sha256", "trip_n", "trip_closed", "trip_open", "trip_segs",
                    "trip_ids_sha256", "trip_content_sha256", "trip_integrity", "trip_queue", "trip_coherent", "trip_backup")
        for k in required:
            if not fields.get(k):
                why.append("resposta sem " + k)
        for k in sorted(fields.keys() | mf.keys()):
            if k.startswith("trip_") and mf.get(k) != fields.get(k):
                why.append("manifesto != resposta em " + k)
        if not re.fullmatch("[0-9a-f]{64}", fields.get("trip_content_sha256", "")):
            why.append("trip_content_sha256 ausente/inválido")
    if why:
        return False, why
    with tempfile.TemporaryDirectory() as td:
        dst = os.path.join(td, name)
        shutil.copyfile(src, dst)
        if _sha(dst) != fields.get("trip_sha256") or str(os.path.getsize(dst)) != fields.get("trip_bytes"):
            return False, ["sha256 ou tamanho da cópia diverge da resposta"]
        try:
            con = sqlite3.connect(Path(dst).as_uri() + "?mode=ro&immutable=1", uri=True)
            try:
                ic = con.execute("PRAGMA integrity_check").fetchone()[0]
                if ic != "ok":
                    return False, ["integrity_check=" + ic]
                ids = [r[0] for r in con.execute("SELECT id FROM trips")]
                if not all(isinstance(i, str) for i in ids):
                    return False, ["ID de viagem inválido na cópia"]
                closed = con.execute("SELECT COUNT(*) FROM trips WHERE closed=1").fetchone()[0]
                segs = con.execute("SELECT COUNT(*) FROM trip_segments").fetchone()[0]
            finally:
                con.close()
        except sqlite3.Error as e:
            return False, ["SQLite: " + str(e)]
    got = {"trip_n": str(len(ids)), "trip_closed": str(closed), "trip_open": str(len(ids) - closed),
           "trip_segs": str(segs), "trip_ids_sha256": ids_hash(ids)}
    for k, v in got.items():
        if fields.get(k) != v:
            why.append("%s resposta=%s cópia=%s" % (k, fields.get(k), v))
    return not why, why


def gate(raw, version_code, backup_dir=None, timed_out=False, pull_timed_out=False):
    """Quatro estados distintos. instalacao_liberada exige transporte E backup_confirmado (arquivo verificado no PC)."""
    st = {"transporte_liberado": False, "capacidade_ausente": False, "backup_confirmado": False,
          "instalacao_liberada": False, "motivos": [], "exit": EXIT_NOT_CONFIRMED}
    if timed_out:
        st["motivos"].append("timeout do PREPARE no PC: não confirmado")
        st["exit"] = EXIT_TIMEOUT
        return st
    f = parse(raw)
    if not f:
        st["motivos"].append("linha ilegível")
        st["exit"] = EXIT_UNREADABLE
        return st
    st["transporte_liberado"] = all(f.get(k) == v for k, v in REQUIRED if k in TRANSPORT)
    if not st["transporte_liberado"]:
        st["motivos"].append("transporte: " + ", ".join(m for m in missing(f) if m.split("=")[0] in TRANSPORT))
    has_trip = any(k.startswith("trip_") for k in f)
    if not has_trip:
        if version_code in LEGACY_NO_BACKUP:
            st["capacidade_ausente"] = True
            st["motivos"].append("backup nativo indisponível (vc%s legada); exige método independente antes de instalar" % version_code)
        else:
            st["motivos"].append("sem trip_* e versão %s não reconhecida como legada: sem aprovação por semelhança" % version_code)
        return st
    if version_code is None or version_code < 29:
        st["motivos"].append("identidade instalada incompatível com resposta de backup nativo")
        return st
    miss = [m for m in missing(f) if m.split("=")[0].startswith("trip_")]
    if miss:
        st["motivos"].append("backup nativo não confirmado: " + ", ".join(miss))
        return st
    if pull_timed_out:
        st["motivos"].append("timeout do pull no PC: backup não confirmado")
        st["exit"] = EXIT_TIMEOUT
        return st
    if not backup_dir:
        st["motivos"].append("arquivo do backup não verificado no PC (trip_backup=ok do aparelho não basta)")
        return st
    try:
        ok, why = verify_backup(backup_dir, f)
    except OSError as e:
        ok, why = False, ["falha de leitura/cópia do backup: " + str(e)]
    st["backup_confirmado"] = ok
    st["motivos"].extend(why)
    st["instalacao_liberada"] = ok and st["transporte_liberado"]
    if st["instalacao_liberada"]:
        st["exit"] = EXIT_GATE_OK
    return st


def gate_main(args):
    parser = argparse.ArgumentParser(prog="prepare_check.py gate", allow_abbrev=False)
    parser.add_argument("response", nargs="?", default="-")
    parser.add_argument("--version-code", type=int)
    parser.add_argument("--backup-dir")
    timeout = parser.add_mutually_exclusive_group()
    timeout.add_argument("--timed-out", action="store_true", help="o comando PREPARE expirou no PC")
    timeout.add_argument("--pull-timed-out", action="store_true", help="a transferência do banco ou manifesto expirou no PC")
    parser.add_argument("--json", action="store_true")
    opts = parser.parse_args(args)
    raw = ""
    if not opts.timed_out:
        try:
            raw = sys.stdin.read() if opts.response == "-" else Path(opts.response).read_text(encoding="utf-8-sig", errors="replace")
        except OSError:
            raw = ""
    st = gate(raw, opts.version_code, opts.backup_dir, opts.timed_out, opts.pull_timed_out)
    if opts.json:
        print(json.dumps(st, ensure_ascii=False))
    else:
        print(("INSTALACAO LIBERADA" if st["instalacao_liberada"] else "INSTALACAO BLOQUEADA") + " | transporte_liberado=%s backup_confirmado=%s capacidade_ausente=%s | %s"
              % (st["transporte_liberado"], st["backup_confirmado"], st["capacidade_ausente"], "; ".join(st["motivos"])))
    return st["exit"]


def main(argv=None):
    args = list(sys.argv[1:] if argv is None else argv)
    if args and args[0] == "gate":
        return gate_main(args[1:])
    as_json = "--json" in args
    args = [a for a in args if a != "--json"]
    try:
        if not args or args[0] == "-":
            raw = sys.stdin.read()
        else:
            with open(args[0], "r", encoding="utf-8", errors="replace") as fh:
                raw = fh.read()
    except OSError as ex:
        print(json.dumps({"confirmed": False, "error": str(ex)}) if as_json else f"ILEGIVEL: {ex}")
        return 3
    fields = parse(raw)
    if not fields:
        print(json.dumps({"confirmed": False, "error": "linha ilegivel"}) if as_json else "ILEGIVEL: nenhum campo k=v")
        return 3
    miss = missing(fields)
    ok = not miss
    if as_json:
        print(json.dumps({"confirmed": ok, "missing": miss, **{k: fields.get(k) for k in EXTRA}}, ensure_ascii=False))
    else:
        print("CONFIRMADO" if ok else "NAO CONFIRMADO: " + ", ".join(miss))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
