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

# Esquema REAL do app (android/.../vehicle/TripDbSchema.java DDL_TRIPS_V1 / DDL_SEGS, VERSION=1); tests/test_legacy_snapshot.py confere
# estes textos contra o .java. Uso sintetico do lab: trips.start_ms = n (txn), trips.resumes = k (no de segmentos da txn).
DDL_TRIPS = ("CREATE TABLE IF NOT EXISTS trips ("
             "id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL DEFAULT 0, closed INTEGER NOT NULL DEFAULT 0, "
             "reason TEXT, checkpoint_ms INTEGER NOT NULL DEFAULT 0, last_speed REAL NOT NULL DEFAULT 0, dist_km REAL NOT NULL DEFAULT 0, "
             "moving_ms INTEGER NOT NULL DEFAULT 0, stopped_ms INTEGER NOT NULL DEFAULT 0, gap_ms INTEGER NOT NULL DEFAULT 0, "
             "obd_fuel_l REAL NOT NULL DEFAULT 0, obd_fuel_km REAL NOT NULL DEFAULT 0, raise_l REAL NOT NULL DEFAULT 0, "
             "raise_km REAL NOT NULL DEFAULT 0, raise_obd_l REAL NOT NULL DEFAULT 0, raise_obd_km REAL NOT NULL DEFAULT 0, "
             "raise_trip TEXT NOT NULL DEFAULT '', price_per_l REAL, price_src TEXT NOT NULL DEFAULT '', simulated INTEGER NOT NULL DEFAULT 0, "
             "speed_src TEXT, resumes INTEGER NOT NULL DEFAULT 0, origin TEXT NOT NULL DEFAULT 'auto', ignition_seen INTEGER NOT NULL DEFAULT 0, "
             "no_ign_start INTEGER NOT NULL DEFAULT 0)")
DDL_SEGS = ("CREATE TABLE IF NOT EXISTS trip_segments ("
            "trip_id TEXT NOT NULL, idx INTEGER NOT NULL, start_ms INTEGER NOT NULL, km REAL NOT NULL, fuel_l REAL NOT NULL, "
            "fuel_km REAL NOT NULL, PRIMARY KEY (trip_id, idx))")
APP_PKG = "br.os308.shell"


def create_schema(con: sqlite3.Connection) -> None:
    con.execute(DDL_TRIPS)
    con.execute(DDL_SEGS)
    con.execute("PRAGMA user_version=1")


def insert_trip(con: sqlite3.Connection, n: int, k: int, rnd: random.Random, closed: int = 1) -> None:
    tid = "T%08d" % n
    con.execute("INSERT INTO trips(id,start_ms,closed,resumes) VALUES(?,?,?,?)", (tid, n, closed, k))
    for i in range(k):
        con.execute("INSERT INTO trip_segments VALUES(?,?,?,?,?,?)", (tid, i, n, rnd.random() * 9, rnd.random(), rnd.random() * 5))


def writer(db: str, log: str, autockpt: int = 0) -> None:
    con = sqlite3.connect(db, isolation_level=None, timeout=30)
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA synchronous=NORMAL")
    con.execute("PRAGMA wal_autocheckpoint=%d" % autockpt)
    create_schema(con)
    fd = os.open(log, os.O_WRONLY | os.O_CREAT | os.O_APPEND)
    n = con.execute("SELECT COALESCE(MAX(start_ms),0) FROM trips").fetchone()[0]
    rnd = random.Random(7)
    while True:
        n += 1
        k = rnd.randint(1, 4)
        con.execute("BEGIN")
        insert_trip(con, n, k, rnd)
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
            n, mx = con.execute("SELECT COUNT(*),COALESCE(MAX(start_ms),0) FROM trips").fetchone()
            bad = con.execute("SELECT COUNT(*) FROM trips t WHERE t.resumes != (SELECT COUNT(*) FROM trip_segments s WHERE s.trip_id=t.id)").fetchone()[0]
            orphan = con.execute("SELECT COUNT(*) FROM trip_segments WHERE trip_id NOT IN (SELECT id FROM trips)").fetchone()[0]
            segs = con.execute("SELECT COUNT(*), COALESCE((SELECT SUM(resumes) FROM trips),0) FROM trip_segments").fetchone()
            return {"tx": n, "max_txn": mx, "contiguous": n == mx, "atomic_bad": bad, "orphan_rows": orphan,
                    "rows": segs[0], "rows_contiguous": segs[0] == segs[1]}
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
        # argv[0] = pacote: o script de campo exige /proc/PID/cmdline com o pacote como 1o token (A6-05)
        self.proc = subprocess.Popen([APP_PKG, __file__, "writer", str(self.db), str(self.log), str(autockpt)], executable=sys.executable)
        (self.bin / "pidof").write_text('#!/bin/sh\ncat "%s/pid"\n' % self.td)
        (self.bin / "pidof").chmod(0o755)
        (self.td / "pid").write_text(str(self.proc.pid))
        for _ in range(200):
            if self.log.exists() and self.log.stat().st_size > 200:
                break
            time.sleep(0.05)

    def env(self, extra=None):
        e = dict(os.environ, PATH=str(self.bin) + os.pathsep + os.environ["PATH"], SNAP_LAB="1", SNAP_LAB_MARK=str(self.log))
        e.update(extra or {})
        return e

    def snapshot(self, out: Path, maxf=2, extra_env=None) -> subprocess.CompletedProcess:
        return subprocess.run(["sh", str(SCRIPT), APP_PKG, str(self.db), str(out), str(maxf)], env=self.env(extra_env),
                              capture_output=True, text=True, timeout=60)

    def set_pidof(self, text: str) -> None:
        (self.td / "pid").write_text(text)

    def snapshot_popen(self, out: Path, maxf=2, extra_env=None) -> subprocess.Popen:
        """Script real em sessao propria (como uma sessao adb shell): permite SIGTERM/SIGHUP no grupo e SIGKILL."""
        return subprocess.Popen(["sh", str(SCRIPT), APP_PKG, str(self.db), str(out), str(maxf)], env=self.env(extra_env),
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, start_new_session=True)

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
            r = chk.check_snapshot(out)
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


def fake_manifest(pid, frozen: str) -> list[str]:
    """Manifesto schema=2 coerente exceto pelo estado do escritor (o lab N1 simula a copia ingenua SEM STOP)."""
    pid = str(pid)
    return ["schema=2", "result=done", "pkg=" + APP_PKG, "pid=" + pid, "base=mytrips.db", "db_canonical=/data/data/br.os308.shell/databases/mytrips.db", "capture_id=lab-1", "boot_id=lab", "captured_at=1",
            "pid_cmdline=" + APP_PKG, "pid_cmdline_after=" + APP_PKG, "pid_starttime=9", "pid_starttime_end=9", "pid_starttime_after=9",
            "openers_before=" + pid, "openers_after=" + pid, "maps_openers_before=" + pid, "maps_openers_after=" + pid,
            "tasks_total=1", "tasks_stopped=1", "tasks_total_end=1", "tasks_stopped_end=1",
            "state_frozen=" + frozen, "state_frozen_end=" + frozen, "state_after=S", "freeze_ms=0", "max_freeze_s=2", "copy_failed=0"]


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
            man = fake_manifest(lab.proc.pid, "S")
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
        con.execute("SELECT COUNT(*) FROM trips").fetchone()
        o2 = lab.td / "second_opener"
        cp2 = lab.snapshot(o2)
        st = lab.state()
        sp = subprocess.Popen([sys.executable, "-c", "import sqlite3,time,sys;c=sqlite3.connect(sys.argv[1]);c.execute('select count(*) from trips').fetchone();time.sleep(30)", str(lab.db)])
        time.sleep(0.5)
        o3 = lab.td / "second_opener2"
        cp3 = lab.snapshot(o3)
        st3 = lab.state()
        sp.kill()
        con.close()
        out["N10_segundo_processo_real"] = {"rc_script": cp3.returncode, "escritor_continuou_vivo": st3 != "T", "stderr": cp3.stderr.strip()[-120:],
                                            "verificador_rejeita": not chk.check_snapshot(o3)["ok"], "rc_sem_segundo_aberto(_proprio_pytest_conecta?)": cp2.returncode}
        out.update(run_script_negatives(lab))
        return out
    finally:
        lab.close()


def _manifest(out: Path) -> dict:
    return chk.parse_manifest(out / "manifest.txt") if (out / "manifest.txt").exists() else {}


def _wait_not_stopped(lab: "Lab", limit_s: float) -> float:
    t0 = time.time()
    while time.time() - t0 < limit_s and lab.state() == "T":
        time.sleep(0.05)
    return round(time.time() - t0, 2)


def run_script_negatives(lab: "Lab") -> dict:
    """Casos negativos do SCRIPT REAL (A6-01/03/04/05/10/12). Cada um exige: rc != 0, escritor nao fica em T, verificador rejeita."""
    res: dict = {}
    # A6-10: MAXF invalido => uso (rc 2), nada congelado
    for v in ("abc", "0", "3600", "-1", "2;x", "4", "5"):
        cp = lab.snapshot(lab.td / ("maxf_" + str(abs(hash(v)))), v)
        res["MAXF_" + v] = {"rc": cp.returncode, "escritor_vivo": lab.state() != "T"}
    # A6-12: OUT nao vazio com manifesto valido => rc 3 e manifesto original preservado
    good = lab.td / "n_good"
    cp = lab.snapshot(good)
    before = (good / "manifest.txt").read_bytes() if (good / "manifest.txt").exists() else b""
    cp2 = lab.snapshot(good)
    after = (good / "manifest.txt").read_bytes() if (good / "manifest.txt").exists() else b""
    res["N12_out_nao_vazio_preserva_manifesto"] = {"rc_primeiro": cp.returncode, "rc_reuso": cp2.returncode, "manifesto_preservado": before == after and before != b"",
                                                   "verificador_ok_no_original": chk.check_snapshot(good)["ok"]}
    link = lab.td / "out_link"
    os.symlink(str(lab.td), str(link))
    cp = lab.snapshot(link)
    res["N12b_out_symlink"] = {"rc": cp.returncode, "nada_gravado": not (lab.td / "manifest.txt").exists()}
    cp = lab.snapshot(lab.td / ".." / "x")
    res["N12c_out_com_ponto_ponto"] = {"rc": cp.returncode}
    # A6-22: db informado por caminho com symlink de diretorio (modelo de /data/user/0 -> /data/data): fd mostra o canonico, script canonicaliza
    lnk = lab.td / "datalink"
    os.symlink(str(lab.dbdir), str(lnk))
    o = lab.td / "n_symlink_dir"
    cp = subprocess.run(["sh", str(SCRIPT), APP_PKG, str(lnk / "mytrips.db"), str(o), "2"], env=lab.env(), capture_output=True, text=True, timeout=60)
    m = _manifest(o)
    res["N18_db_via_symlink_de_diretorio"] = {"rc": cp.returncode, "verificador_ok": chk.check_snapshot(o)["ok"], "db_canonical": m.get("db_canonical", "") == str(lab.dbdir.resolve() / "mytrips.db"),
                                              "db_arg_preservado": m.get("db", "").endswith("datalink/mytrips.db"), "stderr": cp.stderr[-120:]}
    # A6-06 (achado no AVD): outro processo com banco de MESMO basename em outro caminho (fd + mmap do -shm) nao pode abortar nem contar como abertor
    odir = lab.td / "outro_app"
    odir.mkdir()
    sp2 = subprocess.Popen([sys.executable, "-c", "import sqlite3,time,sys;c=sqlite3.connect(sys.argv[1]);c.execute('pragma journal_mode=wal');c.execute('create table t(x)');c.execute('insert into t values(1)');c.commit();time.sleep(40)", str(odir / "mytrips.db")])
    time.sleep(0.6)
    o = lab.td / "n_mesmo_basename"
    cp = lab.snapshot(o)
    sp2.kill()
    sp2.wait()
    res["N19_outro_processo_mesmo_basename_outro_caminho"] = {"rc": cp.returncode, "verificador_ok": chk.check_snapshot(o)["ok"], "stderr": cp.stderr[-150:]}
    # A6-05: dois pids no pidof (prova de campo: 2 processos br.os308.shell simultaneos) => aborta, ninguem pausado
    other = subprocess.Popen(["sleep", "60"])
    try:
        lab.set_pidof("%d %d" % (lab.proc.pid, other.pid))
        o = lab.td / "n_multi"
        cp = lab.snapshot(o)
        res["N13_pidof_com_2_pids"] = {"rc": cp.returncode, "escritor_vivo": lab.state() != "T", "outro_vivo": open("/proc/%d/status" % other.pid).read().count("State:\tT") == 0,
                                       "motivo": _manifest(o).get("reason", ""), "verificador_rejeita": not chk.check_snapshot(o)["ok"]}
        # A6-05: pid reciclado/errado: cmdline nao e o pacote
        lab.set_pidof(str(other.pid))
        o = lab.td / "n_cmd"
        cp = lab.snapshot(o)
        res["N14_cmdline_diferente_do_pacote"] = {"rc": cp.returncode, "outro_vivo": open("/proc/%d/status" % other.pid).read().count("State:\tT") == 0,
                                                  "motivo": _manifest(o).get("reason", "")}
        lab.set_pidof("")
        cp = lab.snapshot(lab.td / "n_empty")
        res["N14b_pidof_vazio"] = {"rc": cp.returncode, "motivo": _manifest(lab.td / "n_empty").get("reason", "")}
    finally:
        other.kill()
        other.wait()
        lab.set_pidof(str(lab.proc.pid))
    # A6-04: copia falha de verdade (cat) => rc != 0; verificador rejeita
    o = lab.td / "n_copyfail"
    cp = lab.snapshot(o, extra_env={"SNAP_LAB_BREAK": "copy"})
    m = _manifest(o)
    res["N15_copy_failed"] = {"rc": cp.returncode, "result": m.get("result"), "copy_failed": m.get("copy_failed"), "escritor_vivo": lab.state() != "T",
                              "verificador_rejeita": not chk.check_snapshot(o)["ok"]}
    # A6-04: escritor retomado dentro da janela (STF != T) => rc != 0
    o = lab.td / "n_cont"
    cp = lab.snapshot(o, extra_env={"SNAP_LAB_BREAK": "cont"})
    m = _manifest(o)
    res["N16_escritor_retomado_na_janela"] = {"rc": cp.returncode, "result": m.get("result"), "state_frozen_end": m.get("state_frozen_end"),
                                              "verificador_rejeita": not chk.check_snapshot(o)["ok"]}
    # A6-03: SIGTERM durante a janela => rc != 0, escritor retomado, sem result=done
    for sig, name in ((signal.SIGTERM, "N17_sigterm_na_janela"), (signal.SIGHUP, "N17b_sighup_na_janela")):
        o = lab.td / name
        sc = lab.snapshot_popen(o, 2, {"SNAP_LAB_HOLD": "1"})
        time.sleep(0.4)
        stopped = lab.state() == "T"
        os.kill(sc.pid, sig)
        sc.communicate(timeout=20)
        m = _manifest(o)
        res[name] = {"parou": stopped, "rc": sc.returncode, "result": m.get("result"), "escritor_vivo": lab.state() != "T",
                     "verificador_rejeita": not chk.check_snapshot(o)["ok"]}
    # A6-01: SIGKILL do script + SIGHUP/SIGKILL do grupo (queda de sessao adb) => o vigia (setsid) retoma em <= MAXF + ~7 s
    o = lab.td / "n_kill"
    t0 = time.time()
    sc = lab.snapshot_popen(o, 2, {"SNAP_LAB_HOLD": "5"})
    time.sleep(0.5)
    stopped = lab.state() == "T"
    os.kill(sc.pid, signal.SIGKILL)
    try:
        os.killpg(sc.pid, signal.SIGHUP)
        os.killpg(sc.pid, signal.SIGKILL)
    except OSError:
        pass
    sc.communicate(timeout=20)
    waited = _wait_not_stopped(lab, 12)
    res["N11_vigia_sobrevive_a_kill9_e_hup_do_grupo"] = {"parou": stopped, "retomou": lab.state() != "T", "retomou_em_s": round(time.time() - t0, 2),
                                                          "manifesto_done": _manifest(o).get("result") == "done"}
    return res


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
        n0 = con.execute("SELECT COUNT(*) FROM trips").fetchone()[0]
        con.execute("PRAGMA journal_mode=WAL")
        insert_trip(con, n0 + 1, 0, random.Random(1))
        con.commit()
        n1 = con.execute("SELECT COUNT(*) FROM trips").fetchone()[0]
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
