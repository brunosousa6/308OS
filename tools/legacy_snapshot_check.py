#!/usr/bin/env python3
"""Verificador no PC do snapshot de SQLite WAL gerado por tools/legacy_snapshot.sh (V4-13).

Nao conecta a nenhum aparelho. Entrada: diretorio com manifest.txt + copias (db, -wal, [-shm]) ja puxadas.
Manifesto schema=2 estrito (chave duplicada/linha fora de k=v/arquivo local nao declarado reprovam). Regras de REJEICAO (qualquer uma reprova): manifesto ausente/abortado/rejeitado; escritor nao ficou em estado T; nao retomou;
abertores != {pid} antes/depois; hash pre != post != copia (db, wal, shm); tamanho do arquivo local != manifesto ou != sha1 local;
-wal ausente (salvo --allow-no-wal); WAL truncado/nao alinhado/cabecalho invalido; congelamento acima do limite;
integrity_check != ok; sequencia (--seq tabela.coluna) com buracos.
integrity_check=ok sozinho NUNCA aprova: e apenas uma das condicoes.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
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


KEY_RE = re.compile(r"^[A-Za-z0-9_.]+$")


def parse_manifest_strict(path: Path) -> tuple[dict[str, str], list[str]]:
    """Manifesto estrito (A6-14): linha vazia ignorada; linha sem k=v, chave invalida ou chave DUPLICADA => erro (nunca 'ultima vence')."""
    out: dict[str, str] = {}
    errs: list[str] = []
    for n, line in enumerate(path.read_text(encoding="utf-8", errors="replace").split("\n"), 1):
        line = line.rstrip("\r")
        if not line.strip():
            continue
        if "=" not in line:
            errs.append("manifesto linha %d fora do formato chave=valor" % n)
            continue
        k, v = line.split("=", 1)
        if not KEY_RE.match(k):
            errs.append("manifesto linha %d com chave invalida %r" % (n, k[:40]))
            continue
        if k in out:
            errs.append("manifesto com chave duplicada %r (linha %d)" % (k, n))
            continue
        out[k] = v
    return out, errs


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
    r["empty"] = len(d) == 0
    if len(d) == 0:
        r["reason"] = "wal vazio (0 bytes)"
        return r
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
    r["last_commit_frame"] = last_commit
    r["invalid_after_valid"] = r["frames_total"] - r["frames_valid"]
    r["ok"] = True
    return r


DEFAULT_TABLES = ("trips", "trip_segments")
SAFE_NAME = re.compile(r"^[A-Za-z0-9._-]+$")
STATES_OK = ("R", "S", "D")
MAX_FREEZE_S_LIMIT = 3


def shm_mxframe(path: Path) -> int | None:
    """mxFrame do wal-index (formato publico do SQLite: cabecalho de 48 B duplicado, mxFrame em +16, ordem nativa LE; isInit em +12).
    None se o -shm nao existe/e curto/cabecalhos divergem/nao inicializado (nao ha evidencia; nunca assume 0)."""
    try:
        b = path.read_bytes()[:96]
    except OSError:
        return None
    if len(b) < 96 or b[:48] != b[48:96] or b[12] != 1:
        return None
    return struct.unpack("<I", b[16:20])[0]


def wal_loss_reasons(ws: dict, mx: int | None) -> list[str]:
    """A6-09: quadro invalido/ausente que NAO e resto legitimo de WAL reciclado. Com mxFrame (shm): exige frames_valid >= mxFrame e o
    ultimo commit valido >= mxFrame; quadros invalidos DEPOIS disso sao resto pre-checkpoint (legitimo). Sem shm: qualquer quadro invalido apos
    o ultimo valido e indistinguivel de corrupcao => rejeita."""
    out: list[str] = []
    if mx is not None:
        if ws["frames_valid"] < mx:
            out.append("WAL com %d quadros validos < mxFrame=%d do shm (quadro final corrompido/perdido)" % (ws["frames_valid"], mx))
        elif ws.get("last_commit_frame", 0) < mx:
            out.append("ultimo commit valido no quadro %d < mxFrame=%d do shm" % (ws.get("last_commit_frame", 0), mx))
    elif ws.get("invalid_after_valid", 0) > 0:
        out.append("%d quadro(s) invalido(s) apos o ultimo valido e sem shm/mxFrame para distinguir de corrupcao" % ws["invalid_after_valid"])
    return out


def recover_and_inspect(db: Path, wal: Path | None, seq: str | None = None) -> dict:
    """Abre uma COPIA da copia num diretorio isolado (o SQLite roda a recuperacao do WAL) sem -shm."""
    res: dict = {"integrity": None, "tables": {}, "seq": None, "error": "", "user_version": None, "open_trips": None, "orphan_segments": None}
    with tempfile.TemporaryDirectory(prefix="snapchk_") as td:
        t = Path(td) / db.name
        shutil.copyfile(db, t)
        if wal is not None and wal.exists():
            shutil.copyfile(wal, Path(str(t) + "-wal"))
        try:
            con = sqlite3.connect(str(t))
            try:
                res["integrity"] = con.execute("PRAGMA integrity_check").fetchall()[0][0]
                res["user_version"] = con.execute("PRAGMA user_version").fetchone()[0]
                for (name,) in con.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY 1").fetchall():
                    res["tables"][name] = con.execute('SELECT COUNT(*) FROM "%s"' % name.replace('"', '""')).fetchone()[0]
                if "trips" in res["tables"]:
                    res["open_trips"] = con.execute("SELECT COUNT(*) FROM trips WHERE closed=0").fetchone()[0]
                if "trips" in res["tables"] and "trip_segments" in res["tables"]:
                    res["orphan_segments"] = con.execute("SELECT COUNT(*) FROM trip_segments WHERE trip_id NOT IN (SELECT id FROM trips)").fetchone()[0]
                if seq:
                    tb, col = seq.split(".", 1)
                    mn, mx, n = con.execute('SELECT MIN("%s"),MAX("%s"),COUNT(*) FROM "%s"' % (col, col, tb)).fetchone()
                    res["seq"] = {"min": mn, "max": mx, "count": n, "contiguous": (n == 0 or (mn == 1 and mx == n))}
            finally:
                con.close()
        except sqlite3.Error as e:
            res["error"] = "%s: %s" % (type(e).__name__, e)
    return res


def _manifest_reasons(m: dict[str, str], max_freeze_ms: int, expect_capture_id: str | None) -> list[str]:
    """Regras que dependem so do manifesto (schema=2). Chave ausente/vazia nunca e aceita onde o script de campo a produz."""
    reasons: list[str] = []
    if m.get("schema") != "2":
        reasons.append("schema de manifesto desconhecido (%r; esperado 2)" % m.get("schema"))
    pid = m.get("pid", "")
    if not pid.isdigit():
        reasons.append("pid ausente/invalido no manifesto")
    for k in ("capture_id", "boot_id", "captured_at"):
        if not m.get(k):
            reasons.append("identificador de captura ausente: %s" % k)
    if expect_capture_id is not None and m.get("capture_id") != expect_capture_id:
        reasons.append("capture_id %r != esperado %r (manifesto de outra captura)" % (m.get("capture_id"), expect_capture_id))
    if m.get("openers_before") != pid or m.get("openers_after") != pid:
        reasons.append("abertores do banco != {pid}: antes=%r depois=%r pid=%r" % (m.get("openers_before"), m.get("openers_after"), pid))
    for k in ("maps_openers_before", "maps_openers_after"):
        if m.get(k) != pid:
            reasons.append("%s=%r != {pid} (chave ausente/vazia/outro processo mapeia o banco)" % (k, m.get(k)))
    base_m, dbc = m.get("base", ""), m.get("db_canonical", "")           # A6-32
    if not (dbc.startswith("/") and ".." not in dbc.split("/") and base_m and dbc.endswith("/" + base_m)):
        reasons.append("db_canonical ausente/invalido (%r; base=%r)" % (dbc[:80], base_m))
    pkg = m.get("pkg", "")
    if not pkg or m.get("pid_cmdline") != pkg or m.get("pid_cmdline_after") != pkg:
        reasons.append("cmdline do pid (%r/%r) != pacote %r" % (m.get("pid_cmdline"), m.get("pid_cmdline_after"), pkg))
    sts = [m.get(k) for k in ("pid_starttime", "pid_starttime_end", "pid_starttime_after")]
    if not sts[0] or len(set(sts)) != 1:
        reasons.append("starttime do pid mudou ou ausente %r: pid reciclado/outro processo" % (sts,))
    try:
        tt, ts, tte, tse = (int(m[k]) for k in ("tasks_total", "tasks_stopped", "tasks_total_end", "tasks_stopped_end"))
        if tt <= 0 or ts != tt or tte != tt or tse != tt:
            reasons.append("nem todas as threads em T durante a janela (%d/%d no inicio, %d/%d no fim)" % (ts, tt, tse, tte))
    except (KeyError, ValueError):
        reasons.append("contagem de threads (tasks_*) ausente/invalida")
    if m.get("state_frozen") != "T" or m.get("state_frozen_end") != "T":
        reasons.append("escritor NAO estava congelado (estado=%r/%r): copia nao e crash-consistente" % (m.get("state_frozen"), m.get("state_frozen_end")))
    if m.get("state_after") not in STATES_OK:
        reasons.append("escritor nao retomou com estado valido (estado_apos=%r; esperado R/S/D): enviar kill -CONT %s" % (m.get("state_after"), pid))
    try:
        fz = int(m.get("freeze_ms", "-1"))
        if fz < 0 or fz > max_freeze_ms:
            reasons.append("congelamento %d ms fora do limite %d ms" % (fz, max_freeze_ms))
        mf = int(m.get("max_freeze_s", "0"))
        if not 1 <= mf <= MAX_FREEZE_S_LIMIT:
            reasons.append("max_freeze_s=%d fora de 1..%d (A6-28: >3 s aproxima o ANR de ~5 s)" % (mf, MAX_FREEZE_S_LIMIT))
        if mf < 1 or fz > mf * 1000:
            reasons.append("congelamento %d ms acima de max_freeze_s=%d do proprio manifesto" % (fz, mf))
    except ValueError:
        reasons.append("freeze_ms/max_freeze_s invalido")
    if m.get("copy_failed") != "0":
        reasons.append("falha de copia no aparelho (copy_failed=%r)" % m.get("copy_failed"))
    return reasons


def check_snapshot(d: Path, max_freeze_ms: int = 2000, allow_no_wal: bool = False, seq: str | None = None,
                   expect_tables: tuple[str, ...] | None = DEFAULT_TABLES, min_trips: int = 1, expect_user_version: int | None = 1,
                   expect_capture_id: str | None = None, allow_wal_loss: bool = False) -> dict:
    reasons: list[str] = []
    info: dict = {"dir": str(d)}
    mp = d / "manifest.txt"
    if not mp.exists():
        return {"ok": False, "reasons": ["manifest.txt ausente"], "info": info}
    m, perrs = parse_manifest_strict(mp)
    info["manifest"] = {k: m[k] for k in ("pid", "freeze_ms", "state_frozen", "state_after", "capture_id") if k in m}
    if perrs:
        return {"ok": False, "reasons": perrs, "info": info}
    if m.get("result") != "done":
        return {"ok": False, "reasons": ["snapshot %s: %s" % (m.get("result", "?"), m.get("reason", "?"))], "info": info}
    reasons += _manifest_reasons(m, max_freeze_ms, expect_capture_id)
    base = m.get("base", "")
    if not SAFE_NAME.match(base) or base in (".", ".."):
        return {"ok": False, "reasons": reasons + ["base invalida no manifesto: %r" % base[:60]], "info": info}
    files = {"db": base, "wal": base + "-wal", "shm": base + "-shm"}
    declared = {"manifest.txt"}
    for n in ("db", "wal", "shm"):
        pre, post, cp = (m.get("%s.%s.sha1" % (w, n)) for w in ("pre", "post", "copy"))
        ps, qs, cs = (m.get("%s.%s.size" % (w, n)) for w in ("pre", "post", "copy"))
        if n == "db" and pre == "absent":
            reasons.append("db ausente no aparelho")
        if pre == "absent" and post == "absent":
            if n == "wal" and not allow_no_wal:
                reasons.append("-wal ausente com escritor vivo (use --allow-no-wal so se comprovado checkpoint limpo)")
            continue
        declared.add(files[n])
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
    extra = sorted(x.name for x in d.iterdir() if x.name not in declared)
    if extra:
        reasons.append("arquivos locais nao declarados no manifesto: %s (ex.: -wal solto altera o que foi aprovado)" % extra[:5])
    wal = d / files["wal"]
    if files["wal"] in declared and wal.exists():
        ws = wal_structure(wal)
        info["wal"] = ws
        mx = shm_mxframe(d / files["shm"]) if files["shm"] in declared else None
        info["shm_mxframe"] = mx
        if ws.get("empty"):                                    # A6-16: 0 bytes so com --allow-no-wal e shm sem commits pendentes
            if not allow_no_wal:
                reasons.append("WAL de 0 bytes: so aceito com --allow-no-wal (checkpoint truncate comprovado)")
            elif mx:
                reasons.append("WAL de 0 bytes mas shm indica mxFrame=%d (commits perdidos)" % mx)
        elif not ws["ok"]:
            reasons.append("WAL invalido: " + ws["reason"])
        else:
            loss = wal_loss_reasons(ws, mx)
            if loss and allow_wal_loss:
                info["wal_loss_accepted"] = loss
            else:
                reasons += loss
        dbp = d / files["db"]
        if dbp.exists() and dbp.stat().st_size >= 100 and ws["page_size"]:
            hdr = dbp.read_bytes()[:100]
            dps = struct.unpack(">H", hdr[16:18])[0] or 65536
            if ws["ok"] and dps != ws["page_size"]:
                reasons.append("page_size do WAL (%d) != do db (%d)" % (ws["page_size"], dps))
    dbp = d / files["db"]
    if dbp.exists() and not reasons:
        rec = recover_and_inspect(dbp, wal if files["wal"] in declared and wal.exists() else None, seq)
        info["recovered"] = rec
        if rec["error"]:
            reasons.append("abrir/recuperar falhou: " + rec["error"])
        elif rec["integrity"] != "ok":
            reasons.append("integrity_check=%r" % rec["integrity"])
        else:
            if expect_tables is not None:
                for t in expect_tables:
                    if t not in rec["tables"]:
                        reasons.append("tabela esperada ausente: %s" % t)
                if "trips" in expect_tables and rec["tables"].get("trips", 0) < min_trips:
                    reasons.append("trips com %d linhas (< %d): perda de dados ou banco vazio" % (rec["tables"].get("trips", 0), min_trips))
                if rec["open_trips"] is not None and rec["open_trips"] > 1:
                    reasons.append("%d viagens abertas (closed=0); invariante do app: no maximo 1" % rec["open_trips"])
                if rec["orphan_segments"]:
                    reasons.append("%d segmentos orfaos (trip_id sem viagem)" % rec["orphan_segments"])
            if expect_user_version is not None and rec["user_version"] != expect_user_version:
                reasons.append("user_version=%r != esperado %r" % (rec["user_version"], expect_user_version))
        if rec["seq"] and not rec["seq"]["contiguous"]:
            reasons.append("sequencia %s com buracos: %s" % (seq, rec["seq"]))
    return {"ok": not reasons, "reasons": reasons, "info": info}


def _recovered_con(d: Path, tmp: Path) -> sqlite3.Connection:
    """Abre a copia recuperada do banco DECLARADO no manifesto (nunca o primeiro *.db do diretorio)."""
    m, errs = parse_manifest_strict(d / "manifest.txt")
    base = m.get("base", "")
    if errs or not SAFE_NAME.match(base) or not (d / base).exists():
        raise ValueError("snapshot sem base valida no manifesto: %s" % (errs or base))
    t = tmp / base
    shutil.copyfile(d / base, t)
    if (d / (base + "-wal")).exists():
        shutil.copyfile(d / (base + "-wal"), str(t) + "-wal")
    return sqlite3.connect(str(t))


def _pk_cols(con: sqlite3.Connection, t: str) -> list[str]:
    rows = [r for r in con.execute('PRAGMA table_info("%s")' % t) if r[5] > 0]
    return [r[1] for r in sorted(rows, key=lambda r: r[5])]


def _typed_rows(con: sqlite3.Connection, t: str, common: list[str], key: list[str], where: str | None, reasons: list[str], side: str) -> dict:
    sel = ",".join('"%s",typeof("%s")' % (c, c) for c in common)
    order = ",".join('"%s"' % k for k in key)
    q = 'SELECT %s FROM "%s"%s ORDER BY %s' % (sel, t, (" WHERE " + where) if where else "", order)
    idx = [common.index(k) * 2 for k in key]
    out: dict = {}
    for r in con.execute(q):
        k = tuple((r[i], r[i + 1]) for i in idx)
        if any(v is None for v, _ in k):
            reasons.append("%s: chave NULL em %s" % (t, side))
            continue
        if k in out:
            reasons.append("%s: chave duplicada %s em %s" % (t, [v for v, _ in k], side))
            continue
        out[k] = r
    return out


def compare_migration(old: Path, new: Path, tables: tuple[str, ...] = DEFAULT_TABLES, frozen_where: dict[str, str] | None = None,
                      require_approved: bool = True, **check_kw) -> dict:
    """Depois de instalar a vc31: toda linha FECHADA do snapshot antigo (colunas em comum, mesma PK composta REAL, mesmo typeof)
    deve existir igual no novo. Chave = PRAGMA table_info(pk) (trips: id; trip_segments: (trip_id, idx)); chave duplicada/NULL/ausente
    reprova. Viagem aberta (closed=0): so a EXISTENCIA e exigida (pode ter sido retomada). Segmentos: so os de viagens fechadas.
    Ambos os snapshots precisam passar em check_snapshot (require_approved)."""
    frozen_where = frozen_where or {"trips": "closed=1",
                                    "trip_segments": "trip_id IN (SELECT id FROM trips WHERE closed=1)"}
    res: dict = {"ok": True, "tables": {}, "reasons": []}
    if require_approved:
        for tag, d in (("antigo", old), ("novo", new)):
            c = check_snapshot(d, **check_kw)
            if not c["ok"]:
                res["reasons"].append("snapshot %s reprovado: %s" % (tag, c["reasons"][:3]))
        if res["reasons"]:
            res["ok"] = False
            return res
    with tempfile.TemporaryDirectory(prefix="mig_") as a, tempfile.TemporaryDirectory(prefix="mig_") as b:
        try:
            co, cn = _recovered_con(old, Path(a)), _recovered_con(new, Path(b))
        except ValueError as e:
            res["reasons"].append(str(e))
            res["ok"] = False
            return res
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
                key = _pk_cols(co, t)
                if not key or _pk_cols(cn, t) != key or any(k not in common for k in key):
                    res["reasons"].append("%s: PK ausente/diferente entre snapshots (antiga=%s nova=%s)" % (t, key, _pk_cols(cn, t)))
                    continue
                w = frozen_where.get(t)
                if w and any(c.split()[0] not in oc for c in (w.split("=")[0],)):
                    w = None
                rs: list[str] = []
                old_rows = _typed_rows(co, t, common, key, w, rs, "antigo")
                new_rows = _typed_rows(cn, t, common, key, None, rs, "novo")
                res["reasons"] += rs
                missing = [k for k in old_rows if k not in new_rows]
                diff = [k for k, r in old_rows.items() if k in new_rows and new_rows[k] != r]
                res["tables"][t] = {"key": key, "old_rows": len(old_rows), "new_rows": len(new_rows), "missing": len(missing), "different": len(diff),
                                    "added_cols": [c for c in nc if c not in oc]}
                if missing or diff:
                    res["reasons"].append("%s: %d linhas sumiram, %d diferentes" % (t, len(missing), len(diff)))
            if "closed" in [r[1] for r in co.execute('PRAGMA table_info("trips")')]:
                open_old = {r[0] for r in co.execute("SELECT id FROM trips WHERE closed=0")}
                present = {r[0] for r in cn.execute("SELECT id FROM trips")}
                gone = sorted(open_old - present)
                res["open_trips_removed"] = gone
                if gone:
                    res["reasons"].append("trips: viagem(ns) aberta(s) do snapshot antigo sumiram: %s" % gone[:5])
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
    ap.add_argument("--min-trips", type=int, default=1)
    ap.add_argument("--user-version", type=int, default=1)
    ap.add_argument("--expect-capture-id", help="capture_id impresso no momento da captura (anti mistura de sessoes)")
    ap.add_argument("--allow-wal-loss", action="store_true", help="aceita (e registra em info.wal_loss_accepted) quadro final perdido/invalido")
    ap.add_argument("--any-schema", action="store_true", help="nao exige trips/trip_segments (so integridade/estrutura)")
    a = ap.parse_args(argv)
    if a.compare_with:
        c = compare_migration(a.dir, a.compare_with, max_freeze_ms=a.max_freeze_ms, allow_no_wal=a.allow_no_wal)
        print(json.dumps(c, indent=2))
        return 0 if c["ok"] else 1
    r = check_snapshot(a.dir, a.max_freeze_ms, a.allow_no_wal, a.seq, None if a.any_schema else DEFAULT_TABLES, a.min_trips,
                       None if a.any_schema else a.user_version, a.expect_capture_id, a.allow_wal_loss)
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
