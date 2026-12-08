#!/usr/bin/env python3
"""Verificador no PC do snapshot de SQLite WAL gerado por tools/legacy_snapshot.sh (V4-13).

Nao conecta a nenhum aparelho. Entrada: diretorio com manifest.txt + copias (db, -wal, [-shm]) ja puxadas.
Regras de REJEICAO (qualquer uma reprova): manifesto ausente/abortado; escritor nao ficou em estado T; nao retomou;
abertores != {pid} antes/depois; hash pre != post != copia (db, wal, shm); tamanho do arquivo local != manifesto ou != sha1 local;
-wal ausente (salvo --allow-no-wal); WAL truncado/nao alinhado/cabecalho invalido; congelamento acima do limite;
integrity_check != ok; sequencia (--seq tabela.coluna) com buracos.
integrity_check=ok sozinho NUNCA aprova: e apenas uma das condicoes.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import sqlite3
import struct
import sys
import tempfile
from pathlib import Path

WAL_MAGICS = (0x377F0682, 0x377F0683)


def parse_manifest(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            out[k.strip()] = v.strip()
    return out


def sha1_file(p: Path) -> str:
    h = hashlib.sha1()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _cksum(data: bytes, s0: int, s1: int, big: bool) -> tuple[int, int]:
    fmt = (">" if big else "<") + "%dI" % (len(data) // 4)
    w = struct.unpack(fmt, data)
    for i in range(0, len(w), 2):
        s0 = (s0 + w[i] + s1) & 0xFFFFFFFF
        s1 = (s1 + w[i + 1] + s0) & 0xFFFFFFFF
    return s0, s1


def wal_structure(path: Path) -> dict:
    """Valida o WAL pelo formato publico do SQLite (cabecalho, salts, checksums encadeados)."""
    d = path.read_bytes()
    r = {"size": len(d), "ok": False, "reason": "", "frames_total": 0, "frames_valid": 0, "commits": 0,
         "tail_uncommitted": 0, "page_size": 0}
    if len(d) < 32:
        r["reason"] = "wal menor que o cabecalho (32 B)"
        return r
    magic, ver, ps, seq, salt1, salt2, c1, c2 = struct.unpack(">8I", d[:32])
    if magic not in WAL_MAGICS:
        r["reason"] = "magic do WAL invalido %#x" % magic
        return r
    big = magic == 0x377F0683
    r["page_size"] = ps
    s0, s1 = _cksum(d[:24], 0, 0, big)
    if (s0, s1) != (c1, c2):
        r["reason"] = "checksum do cabecalho do WAL invalido"
        return r
    fsz = 24 + ps
    body = len(d) - 32
    r["frames_total"] = body // fsz
    if body % fsz:
        r["reason"] = "WAL truncado: %d B sobrando apos %d quadros inteiros" % (body % fsz, body // fsz)
        return r
    last_commit = 0
    for i in range(r["frames_total"]):
        off = 32 + i * fsz
        fh = d[off:off + 24]
        pgno, dbsize, f1, f2, k1, k2 = struct.unpack(">6I", fh)
        if (f1, f2) != (salt1, salt2) or pgno == 0:
            break
        s0, s1 = _cksum(fh[:8], s0, s1, big)
        s0, s1 = _cksum(d[off + 24:off + fsz], s0, s1, big)
        if (s0, s1) != (k1, k2):
            break
        r["frames_valid"] = i + 1
        if dbsize:
            r["commits"] += 1
            last_commit = i + 1
    r["tail_uncommitted"] = r["frames_valid"] - last_commit
    r["ok"] = True
    return r


def recover_and_inspect(db: Path, wal: Path | None, seq: str | None = None) -> dict:
    """Abre uma COPIA da copia num diretorio isolado (o SQLite roda a recuperacao do WAL) sem -shm."""
    res: dict = {"integrity": None, "tables": {}, "seq": None, "error": ""}
    with tempfile.TemporaryDirectory(prefix="snapchk_") as td:
        t = Path(td) / db.name
        shutil.copyfile(db, t)
        if wal is not None and wal.exists():
            shutil.copyfile(wal, Path(str(t) + "-wal"))
        try:
            con = sqlite3.connect(str(t))
            try:
                res["integrity"] = con.execute("PRAGMA integrity_check").fetchall()[0][0]
                for (name,) in con.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY 1").fetchall():
                    res["tables"][name] = con.execute('SELECT COUNT(*) FROM "%s"' % name.replace('"', '""')).fetchone()[0]
                if seq:
                    tb, col = seq.split(".", 1)
                    mn, mx, n = con.execute('SELECT MIN("%s"),MAX("%s"),COUNT(*) FROM "%s"' % (col, col, tb)).fetchone()
                    res["seq"] = {"min": mn, "max": mx, "count": n, "contiguous": (n == 0 or (mn == 1 and mx == n))}
            finally:
                con.close()
        except sqlite3.Error as e:
            res["error"] = "%s: %s" % (type(e).__name__, e)
    return res


def check_snapshot(d: Path, max_freeze_ms: int = 2000, allow_no_wal: bool = False, seq: str | None = None) -> dict:
    reasons: list[str] = []
    info: dict = {"dir": str(d)}
    mp = d / "manifest.txt"
    if not mp.exists():
        return {"ok": False, "reasons": ["manifest.txt ausente"], "info": info}
    m = parse_manifest(mp)
    info["manifest"] = {k: m[k] for k in ("pid", "freeze_ms", "state_frozen", "state_after") if k in m}
    if m.get("result") != "done":
        return {"ok": False, "reasons": ["snapshot abortado: %s" % m.get("reason", "?")], "info": info}
    if m.get("schema") != "1":
        reasons.append("schema de manifesto desconhecido")
    pid = m.get("pid", "")
    if m.get("openers_before") != pid or m.get("openers_after") != pid:
        reasons.append("abertores do banco != {pid}: antes=%r depois=%r pid=%r" % (m.get("openers_before"), m.get("openers_after"), pid))
    if m.get("maps_openers_frozen", pid) not in ("", pid):
        reasons.append("outro processo mapeia o banco durante o congelamento: %r" % m.get("maps_openers_frozen"))
    if m.get("state_frozen") != "T" or m.get("state_frozen_end") != "T":
        reasons.append("escritor NAO estava congelado (estado=%r/%r): copia nao e crash-consistente" % (m.get("state_frozen"), m.get("state_frozen_end")))
    if m.get("state_after") in (None, "", "T"):
        reasons.append("escritor nao retomou (estado_apos=%r): enviar kill -CONT %s" % (m.get("state_after"), pid))
    try:
        fz = int(m.get("freeze_ms", "-1"))
        info["freeze_ms"] = fz
        if fz < 0 or fz > max_freeze_ms:
            reasons.append("congelamento %d ms fora do limite %d ms" % (fz, max_freeze_ms))
    except ValueError:
        reasons.append("freeze_ms invalido")
    if m.get("copy_failed", "0") != "0":
        reasons.append("falha de copia no aparelho")
    base = m.get("base", "")
    files = {"db": base, "wal": base + "-wal", "shm": base + "-shm"}
    for n in ("db", "wal", "shm"):
        pre, post, cp = (m.get("%s.%s.sha1" % (w, n)) for w in ("pre", "post", "copy"))
        ps, qs, cs = (m.get("%s.%s.size" % (w, n)) for w in ("pre", "post", "copy"))
        if n == "db" and pre == "absent":
            reasons.append("db ausente no aparelho")
        if pre == "absent" and post == "absent":
            if n == "wal" and not allow_no_wal:
                reasons.append("-wal ausente com escritor vivo (use --allow-no-wal so se comprovado checkpoint limpo)")
            continue
        if not (pre == post == cp) or not (ps == qs == cs):
            reasons.append("%s: pre/post/copia divergem (sha1 %s/%s/%s, tam %s/%s/%s)" % (n, pre, post, cp, ps, qs, cs))
        lp = d / files[n]
        if not lp.exists():
            reasons.append("%s: arquivo local %s ausente" % (n, files[n]))
            continue
        if str(lp.stat().st_size) != cs:
            reasons.append("%s: tamanho local %d != manifesto %s (pull incompleto/truncado)" % (n, lp.stat().st_size, cs))
        if sha1_file(lp) != cp:
            reasons.append("%s: sha1 local != sha1 da copia no aparelho (corrompido no pull)" % n)
    wal = d / files["wal"]
    if wal.exists():
        ws = wal_structure(wal)
        info["wal"] = ws
        if not ws["ok"]:
            reasons.append("WAL invalido: " + ws["reason"])
        dbp = d / files["db"]
        if dbp.exists() and dbp.stat().st_size >= 100 and ws["page_size"]:
            hdr = dbp.read_bytes()[:100]
            dps = struct.unpack(">H", hdr[16:18])[0] or 65536
            if ws["ok"] and dps != ws["page_size"]:
                reasons.append("page_size do WAL (%d) != do db (%d)" % (ws["page_size"], dps))
    dbp = d / files["db"]
    if dbp.exists() and not reasons:
        rec = recover_and_inspect(dbp, wal if wal.exists() else None, seq)
        info["recovered"] = rec
        if rec["error"]:
            reasons.append("abrir/recuperar falhou: " + rec["error"])
        elif rec["integrity"] != "ok":
            reasons.append("integrity_check=%r" % rec["integrity"])
        if rec["seq"] and not rec["seq"]["contiguous"]:
            reasons.append("sequencia %s com buracos: %s" % (seq, rec["seq"]))
    return {"ok": not reasons, "reasons": reasons, "info": info}


def _recovered_con(d: Path, tmp: Path) -> sqlite3.Connection:
    base = next(x.name for x in d.iterdir() if x.name.endswith(".db"))
    t = tmp / base
    shutil.copyfile(d / base, t)
    if (d / (base + "-wal")).exists():
        shutil.copyfile(d / (base + "-wal"), str(t) + "-wal")
    return sqlite3.connect(str(t))


def compare_migration(old: Path, new: Path, tables: tuple[str, ...] = ("trips", "trip_segments"), key: str = "id",
                      frozen_where: dict[str, str] | None = None) -> dict:
    """Depois de instalar a vc31: toda linha do snapshot antigo (colunas em comum, mesma chave) deve existir IGUAL no snapshot novo.
    trips: so linhas fechadas (closed=1) sao comparadas; a viagem aberta pode ter sido retomada/alterada legitimamente."""
    frozen_where = frozen_where or {"trips": "closed=1"}
    res: dict = {"ok": True, "tables": {}, "reasons": []}
    with tempfile.TemporaryDirectory(prefix="mig_") as a, tempfile.TemporaryDirectory(prefix="mig_") as b:
        co, cn = _recovered_con(old, Path(a)), _recovered_con(new, Path(b))
        try:
            res["user_version"] = {"old": co.execute("PRAGMA user_version").fetchone()[0], "new": cn.execute("PRAGMA user_version").fetchone()[0]}
            if res["user_version"]["old"] != res["user_version"]["new"]:
                res["reasons"].append("user_version mudou %s: reverter a vc27 faria onDowngrade" % res["user_version"])
            for t in tables:
                oc = [r[1] for r in co.execute('PRAGMA table_info("%s")' % t)]
                nc = [r[1] for r in cn.execute('PRAGMA table_info("%s")' % t)]
                if not oc:
                    res["reasons"].append("tabela %s ausente no snapshot antigo" % t)
                    continue
                if not nc:
                    res["reasons"].append("tabela %s sumiu depois da migracao" % t)
                    continue
                common = [c for c in oc if c in nc]
                lost = [c for c in oc if c not in nc]
                if lost:
                    res["reasons"].append("%s: colunas perdidas %s" % (t, lost))
                cols = ",".join('"%s"' % c for c in common)
                w = frozen_where.get(t)
                q = 'SELECT %s FROM "%s"%s' % (cols, t, (" WHERE " + w) if w and w.split("=")[0] in oc else "")
                old_rows = {r[common.index(key)] if key in common else i: r for i, r in enumerate(co.execute(q))}
                new_rows = {r[common.index(key)] if key in common else i: r for i, r in enumerate(cn.execute('SELECT %s FROM "%s"' % (cols, t)))}
                missing = [k for k in old_rows if k not in new_rows]
                diff = [k for k, r in old_rows.items() if k in new_rows and new_rows[k] != r]
                res["tables"][t] = {"old_rows": len(old_rows), "new_rows": len(new_rows), "missing": len(missing), "different": len(diff),
                                    "added_cols": [c for c in nc if c not in oc]}
                if missing or diff:
                    res["reasons"].append("%s: %d linhas sumiram, %d diferentes" % (t, len(missing), len(diff)))
        finally:
            co.close()
            cn.close()
    res["ok"] = not res["reasons"]
    return res


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("dir", type=Path)
    ap.add_argument("--max-freeze-ms", type=int, default=2000)
    ap.add_argument("--allow-no-wal", action="store_true")
    ap.add_argument("--seq", help="tabela.coluna que deve ser 1..N sem buracos (so se o schema garantir)")
    ap.add_argument("--compare-with", type=Path, help="2o snapshot (pos-vc31): exige que linhas fechadas do 1o existam iguais")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args(argv)
    if a.compare_with:
        c = compare_migration(a.dir, a.compare_with)
        print(json.dumps(c, indent=2))
        return 0 if c["ok"] else 1
    r = check_snapshot(a.dir, a.max_freeze_ms, a.allow_no_wal, a.seq)
    if a.json:
        print(json.dumps(r, indent=2, default=str))
    else:
        print("APROVADO" if r["ok"] else "REJEITADO")
        for x in r["reasons"]:
            print(" -", x)
        rec = r["info"].get("recovered")
        if rec:
            print(" tabelas:", rec["tables"], "integrity:", rec["integrity"])
    return 0 if r["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
