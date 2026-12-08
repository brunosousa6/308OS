#!/usr/bin/env python3
"""Laboratorio do snapshot WAL (V4-13). Somente Linux/WSL (precisa de /proc, sh, kill -STOP real). Nunca toca aparelho.

  python3 tools/legacy_snapshot_lab.py run --n 25 [--autockpt 0]   # laboratorio positivo + casos negativos, imprime JSON
  python3 tools/legacy_snapshot_lab.py writer <db> <log> [autockpt] # escritor (processo separado)
"""
from __future__ import annotations

import json
import os
import random
import shutil
import signal
import sqlite3
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "tools" / "legacy_snapshot.sh"
sys.path.insert(0, str(ROOT / "tools"))
import legacy_snapshot_check as chk  # noqa: E402

SCHEMA = """
CREATE TABLE IF NOT EXISTS tx(txn INTEGER PRIMARY KEY, k INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS rows(id INTEGER PRIMARY KEY AUTOINCREMENT, txn INTEGER NOT NULL, pad BLOB);
"""


def writer(db: str, log: str, autockpt: int = 0) -> None:
    con = sqlite3.connect(db, isolation_level=None, timeout=30)
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA synchronous=NORMAL")
    con.execute("PRAGMA wal_autocheckpoint=%d" % autockpt)
    con.executescript(SCHEMA)
    fd = os.open(log, os.O_WRONLY | os.O_CREAT | os.O_APPEND)
    n = con.execute("SELECT COALESCE(MAX(txn),0) FROM tx").fetchone()[0]
    rnd = random.Random(7)
    while True:
        n += 1
        k = rnd.randint(1, 4)
        con.execute("BEGIN")
        con.execute("INSERT INTO tx VALUES(?,?)", (n, k))
        for _ in range(k):
            con.execute("INSERT INTO rows(txn,pad) VALUES(?,?)", (n, rnd.randbytes(120)))
        con.execute("COMMIT")
        os.write(fd, b"%d\n" % n)           # linha SO depois do COMMIT: confirmados_no_log <= confirmados_no_banco <= log+1
        time.sleep(0.004 + rnd.random() * 0.006)   # ~100-150 commits/s: WAL cresce ~1 MB/s (campo: 416 KB)


def logical_check(d: Path, base: str = "mytrips.db") -> dict:
    """Invariantes logicas do escritor sobre a copia recuperada (diretorio isolado, sem -shm)."""
    with tempfile.TemporaryDirectory(prefix="lab_") as td:
        t = Path(td) / base
        shutil.copyfile(d / base, t)
        if (d / (base + "-wal")).exists():
            shutil.copyfile(d / (base + "-wal"), str(t) + "-wal")
        con = sqlite3.connect(str(t))
        try:
            n, mx = con.execute("SELECT COUNT(*),COALESCE(MAX(txn),0) FROM tx").fetchone()
            bad = con.execute("SELECT COUNT(*) FROM tx t WHERE t.k != (SELECT COUNT(*) FROM rows r WHERE r.txn=t.txn)").fetchone()[0]
            orphan = con.execute("SELECT COUNT(*) FROM rows WHERE txn NOT IN (SELECT txn FROM tx)").fetchone()[0]
            ids = con.execute("SELECT COUNT(*),COALESCE(MAX(id),0) FROM rows").fetchone()
            return {"tx": n, "max_txn": mx, "contiguous": n == mx, "atomic_bad": bad, "orphan_rows": orphan,
                    "rows": ids[0], "rows_contiguous": ids[0] == ids[1]}
        finally:
            con.close()


def _logic_ok(lc: dict) -> bool:
    return lc["contiguous"] and lc["atomic_bad"] == 0 and lc["orphan_rows"] == 0 and lc["rows_contiguous"]


class Lab:
    def __init__(self, autockpt: int = 0):
        self.td = Path(tempfile.mkdtemp(prefix="walab_"))
        self.dbdir = self.td / "data"
        self.dbdir.mkdir()
        self.db = self.dbdir / "mytrips.db"
        self.log = self.td / "confirmed.log"
        self.bin = self.td / "bin"
        self.bin.mkdir()
        self.proc = subprocess.Popen([sys.executable, __file__, "writer", str(self.db), str(self.log), str(autockpt)])
        (self.bin / "pidof").write_text('#!/bin/sh\ncat "%s/pid"\n' % self.td)
        (self.bin / "pidof").chmod(0o755)
        (self.td / "pid").write_text(str(self.proc.pid))
        for _ in range(200):
            if self.log.exists() and self.log.stat().st_size > 200:
                break
            time.sleep(0.05)

    def env(self, extra=None):
        e = dict(os.environ, PATH=str(self.bin) + os.pathsep + os.environ["PATH"], SNAP_LAB_MARK=str(self.log))
        e.update(extra or {})
        return e

    def snapshot(self, out: Path, maxf: int = 2, extra_env=None) -> subprocess.CompletedProcess:
        return subprocess.run(["sh", str(SCRIPT), "br.os308.shell", str(self.db), str(out), str(maxf)], env=self.env(extra_env),
                              capture_output=True, text=True, timeout=60)

    def state(self) -> str:
        for line in Path("/proc/%d/status" % self.proc.pid).read_text().splitlines():
            if line.startswith("State:"):
                return line.split()[1]
        return "?"

    def lines(self) -> int:
        return self.log.read_bytes().count(b"\n")

    def close(self):
        try:
            os.kill(self.proc.pid, signal.SIGCONT)
        except OSError:
            pass
        self.proc.kill()
        self.proc.wait()
        shutil.rmtree(self.td, ignore_errors=True)


def run_positive(n: int, autockpt: int) -> dict:
    lab = Lab(autockpt)
    res = {"n": n, "autockpt": autockpt, "approved": 0, "freeze_ms": [], "wal_bytes": [], "mark_gap": [], "failures": [], "writer_resumed": 0}
    try:
        for i in range(n):
            time.sleep(random.uniform(0.02, 0.25))
            out = lab.td / ("snap%02d" % i)
            before = lab.lines()
            cp = lab.snapshot(out)
            r = chk.check_snapshot(out, seq="tx.txn")
            m = chk.parse_manifest(out / "manifest.txt") if (out / "manifest.txt").exists() else {}
            lc = logical_check(out) if (out / "mytrips.db").exists() else None
            mark = int(m.get("lab_mark_lines", -1))
            ok = cp.returncode == 0 and r["ok"] and lc and _logic_ok(lc) and mark >= 0 and lc["tx"] in (mark, mark + 1)
            time.sleep(0.15)
            resumed = lab.state() != "T" and lab.lines() > mark
            res["writer_resumed"] += 1 if resumed else 0
            if ok and resumed:
                res["approved"] += 1
            else:
                res["failures"].append({"i": i, "rc": cp.returncode, "stderr": cp.stderr[-200:], "reasons": r["reasons"], "lc": lc, "mark": mark})
            res["freeze_ms"].append(int(m.get("freeze_ms", -1)))
            res["wal_bytes"].append(int(m.get("copy.wal.size", -1)))
            if lc:
                res["mark_gap"].append(lc["tx"] - mark)
            res["mark_gap_max_confirmed_before_stop_missing"] = sum(1 for g in res["mark_gap"] if g < 0)
        return res
    finally:
        lab.close()


def run_negative(autockpt: int = 0) -> dict:
    out: dict = {}
    lab = Lab(autockpt)
    try:
        time.sleep(0.3)
        # N1: copia sequencial SEM STOP com escritor ativo (modelo do ensaio de campo): hashes pre/post/copia divergem
        rejected = changed = 0
        logic_bad = 0
        for i in range(20):
            d = lab.td / ("naive%02d" % i)
            d.mkdir()
            names = ["mytrips.db", "mytrips.db-wal", "mytrips.db-shm"]
            pre = {n: chk.sha1_file(lab.dbdir / n) for n in names}
            for n in names:
                shutil.copyfile(lab.dbdir / n, d / n)
            post = {n: chk.sha1_file(lab.dbdir / n) for n in names}
            man = ["schema=1", "result=done", "pid=%d" % lab.proc.pid, "base=mytrips.db", "openers_before=%d" % lab.proc.pid,
                   "openers_after=%d" % lab.proc.pid, "state_frozen=S", "state_frozen_end=S", "state_after=S", "freeze_ms=0", "copy_failed=0"]
            for n, k in (("mytrips.db", "db"), ("mytrips.db-wal", "wal"), ("mytrips.db-shm", "shm")):
                sz = (d / n).stat().st_size
                man += ["pre.%s.sha1=%s" % (k, pre[n]), "post.%s.sha1=%s" % (k, post[n]), "copy.%s.sha1=%s" % (k, chk.sha1_file(d / n)),
                        "pre.%s.size=%d" % (k, sz), "post.%s.size=%d" % (k, (lab.dbdir / n).stat().st_size), "copy.%s.size=%d" % (k, sz)]
            (d / "manifest.txt").write_text("\n".join(man) + "\n")
            r = chk.check_snapshot(d)
            rejected += 0 if r["ok"] else 1
            changed += 1 if pre != post else 0
            try:
                if not _logic_ok(logical_check(d)):
                    logic_bad += 1
            except sqlite3.Error:
                logic_bad += 1
        out["N1_copia_sequencial_sem_stop"] = {"tentativas": 20, "rejeitadas_pelo_verificador": rejected, "arquivos_mudaram_durante_copia": changed,
                                                "logicamente_inconsistentes": logic_bad}
        # base boa para mutacoes
        good = lab.td / "good"
        cp = lab.snapshot(good)
        assert cp.returncode == 0 and chk.check_snapshot(good)["ok"], cp.stderr

        def mutate(name, fn, expect_substr):
            d = lab.td / ("neg_" + name)
            shutil.copytree(good, d)
            fn(d)
            r = chk.check_snapshot(d)
            out[name] = {"rejeitado": not r["ok"], "motivo_esperado_presente": any(expect_substr in x for x in r["reasons"]), "motivos": r["reasons"][:3]}

        def trunc_mid(d):
            p = d / "mytrips.db-wal"
            p.write_bytes(p.read_bytes()[:-1000])

        def trunc_frame(d):
            p = d / "mytrips.db-wal"
            ps = 4096 + 24
            b = p.read_bytes()
            p.write_bytes(b[:32 + ((len(b) - 32) // ps - 3) * ps])

        def nowal(d):
            (d / "mytrips.db-wal").unlink()

        def flip(d):
            p = d / "mytrips.db-wal"
            b = bytearray(p.read_bytes())
            b[5000] ^= 0xFF
            p.write_bytes(bytes(b))

        def post_ne_pre(d):
            t = (d / "manifest.txt").read_text().replace("post.wal.sha1=", "post.wal.sha1=00", 1)
            (d / "manifest.txt").write_text(t)

        def two_openers(d):
            t = (d / "manifest.txt").read_text()
            pid = chk.parse_manifest(d / "manifest.txt")["pid"]
            (d / "manifest.txt").write_text(t.replace("openers_after=%s" % pid, "openers_after=%s,99999" % pid))

        def cont_missing(d):
            import re
            t = re.sub(r"state_after=.*", "state_after=T", (d / "manifest.txt").read_text())
            (d / "manifest.txt").write_text(t)

        def not_frozen(d):
            t = (d / "manifest.txt").read_text().replace("state_frozen=T", "state_frozen=S", 1)
            (d / "manifest.txt").write_text(t)

        mutate("N2_wal_truncado_meio_quadro", trunc_mid, "WAL")
        mutate("N3_wal_truncado_em_quadro_inteiro", trunc_frame, "tamanho local")
        mutate("N4_sem_wal", nowal, "-wal")
        mutate("N5_wal_corrompido_1_byte", flip, "sha1 local")
        mutate("N6_hash_pos_diferente_do_pre", post_ne_pre, "divergem")
        mutate("N7_segundo_processo_com_db_aberto", two_openers, "abertores")
        mutate("N8_cont_nao_executado", cont_missing, "retomou")
        mutate("N9_sem_congelar", not_frozen, "NAO estava congelado")
        # N10: segundo processo REAL com o db aberto -> o script aborta SEM congelar o escritor
        con = sqlite3.connect(str(lab.db))
        con.execute("SELECT COUNT(*) FROM tx").fetchone()
        o2 = lab.td / "second_opener"
        cp2 = lab.snapshot(o2)
        st = lab.state()
        sp = subprocess.Popen([sys.executable, "-c", "import sqlite3,time,sys;c=sqlite3.connect(sys.argv[1]);c.execute('select count(*) from tx').fetchone();time.sleep(30)", str(lab.db)])
        time.sleep(0.5)
        o3 = lab.td / "second_opener2"
        cp3 = lab.snapshot(o3)
        st3 = lab.state()
        sp.kill()
        con.close()
        out["N10_segundo_processo_real"] = {"rc_script": cp3.returncode, "escritor_continuou_vivo": st3 != "T", "stderr": cp3.stderr.strip()[-120:],
                                            "verificador_rejeita": not chk.check_snapshot(o3)["ok"], "rc_sem_segundo_aberto(_proprio_pytest_conecta?)": cp2.returncode}
        # N11: o script morre (SIGKILL) durante a janela: o vigia deve retomar o escritor em <= max_freeze_s
        t0 = time.time()
        sc = subprocess.Popen(["sh", "-c", "kill -STOP %d; ( sleep 2; kill -CONT %d ) >/dev/null 2>&1 &\nsleep 60" % (lab.proc.pid, lab.proc.pid)])
        time.sleep(0.3)
        stopped = lab.state() == "T"
        sc.kill()
        for _ in range(60):
            if lab.state() != "T":
                break
            time.sleep(0.1)
        out["N11_vigia_independente"] = {"parou": stopped, "retomou_em_s": round(time.time() - t0, 2), "retomou": lab.state() != "T"}
        return out
    finally:
        lab.close()


def run_restore() -> dict:
    """Restaura um snapshot em diretorio descartavel (sem -shm e sem sobras) e abre como o 'app' faria."""
    lab = Lab(0)
    try:
        time.sleep(0.3)
        snap = lab.td / "snap"
        cp = lab.snapshot(snap)
        r = chk.check_snapshot(snap)
        lc0 = logical_check(snap)
        dest = lab.td / "restore"
        dest.mkdir()
        for n in ("mytrips.db", "mytrips.db-wal"):
            shutil.copyfile(snap / n, dest / n)
        con = sqlite3.connect(str(dest / "mytrips.db"))
        n0 = con.execute("SELECT COUNT(*) FROM tx").fetchone()[0]
        con.execute("PRAGMA journal_mode=WAL")
        con.execute("INSERT INTO tx VALUES(?,0)", (n0 + 1,))
        con.commit()
        n1 = con.execute("SELECT COUNT(*) FROM tx").fetchone()[0]
        con.close()
        # armadilha: restaurar por cima de -wal/-shm de um banco mais novo (sobras) corrompe/mistura -> o procedimento manda apagar
        return {"verificador": r["ok"], "linhas_snapshot": lc0["tx"], "linhas_apos_abrir_restaurado": n0, "apos_inserir": n1,
                "mantem_linhas": n0 == lc0["tx"] and n1 == n0 + 1, "logica_ok": _logic_ok(lc0)}
    finally:
        lab.close()


if __name__ == "__main__":
    if sys.argv[1] == "writer":
        writer(sys.argv[2], sys.argv[3], int(sys.argv[4]) if len(sys.argv) > 4 else 0)
    elif sys.argv[1] == "run":
        n = int(sys.argv[sys.argv.index("--n") + 1]) if "--n" in sys.argv else 25
        ck = int(sys.argv[sys.argv.index("--autockpt") + 1]) if "--autockpt" in sys.argv else 0
        print(json.dumps({"positivo": run_positive(n, ck), "negativos": run_negative(ck), "restauracao": run_restore()}, indent=1))
