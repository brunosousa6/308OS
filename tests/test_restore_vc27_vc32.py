"""B1 (V6): restaurar um snapshot APROVADO numa copia descartavel com a DDL da vc27 e abri-lo/migra-lo com a DDL da vc32, preservando
IDs, timestamps e segmentos, e depois inserir uma linha nova. Tudo em arquivos temporarios (nenhum aparelho, nenhum AVD).

DDL vc27: literal abaixo = TripDbSchema.java no commit 1f1526e (0.6.6-alpha, vc 27; commit 2 min depois da instalacao das 08:18 de
2026-12-07; o arquivo so mudou depois, em 265b864/fec7088). Se o git estiver disponivel o teste confere o literal contra o commit.
Ressalva: a DDL e a do codigo-fonte, nao um `.schema` lido do aparelho (campo BLOQUEADO)."""
import random
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tests"))
import legacy_snapshot_check as chk  # noqa: E402
import legacy_snapshot_lab as lab  # noqa: E402
from test_legacy_snapshot import make_snapshot  # noqa: E402

SCHEMA_REL = "android/app/src/main/java/br/os308/shell/vehicle/TripDbSchema.java"
VC27_COMMIT = "1f1526e"
JAVA = ROOT / SCHEMA_REL

VC27_DDL_TRIPS = ("CREATE TABLE trips ("
                  "id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL DEFAULT 0, closed INTEGER NOT NULL DEFAULT 0, "
                  "reason TEXT, checkpoint_ms INTEGER NOT NULL DEFAULT 0, last_speed REAL NOT NULL DEFAULT 0, dist_km REAL NOT NULL DEFAULT 0, "
                  "moving_ms INTEGER NOT NULL DEFAULT 0, stopped_ms INTEGER NOT NULL DEFAULT 0, gap_ms INTEGER NOT NULL DEFAULT 0, "
                  "obd_fuel_l REAL NOT NULL DEFAULT 0, obd_fuel_km REAL NOT NULL DEFAULT 0, raise_l REAL NOT NULL DEFAULT 0, "
                  "raise_km REAL NOT NULL DEFAULT 0, raise_obd_l REAL NOT NULL DEFAULT 0, raise_obd_km REAL NOT NULL DEFAULT 0, "
                  "raise_trip TEXT NOT NULL DEFAULT '', price_per_l REAL, price_src TEXT NOT NULL DEFAULT '', simulated INTEGER NOT NULL DEFAULT 0, speed_src TEXT, "
                  "resumes INTEGER NOT NULL DEFAULT 0, origin TEXT NOT NULL DEFAULT 'auto', ignition_seen INTEGER NOT NULL DEFAULT 0, "
                  "no_ign_start INTEGER NOT NULL DEFAULT 0)")
VC27_DDL_SEGS = ("CREATE TABLE trip_segments ("
                 "trip_id TEXT NOT NULL, idx INTEGER NOT NULL, start_ms INTEGER NOT NULL, km REAL NOT NULL, fuel_l REAL NOT NULL, "
                 "fuel_km REAL NOT NULL, PRIMARY KEY (trip_id, idx))")
VC27_DDL_INDEX = "CREATE INDEX idx_trips_closed_start ON trips (closed, start_ms)"
V1_TRIP_COLS = ["id", "start_ms", "end_ms", "closed", "reason", "checkpoint_ms", "last_speed", "dist_km", "moving_ms", "stopped_ms",
                "gap_ms", "obd_fuel_l", "obd_fuel_km", "raise_l", "raise_km", "raise_obd_l", "raise_obd_km", "raise_trip", "price_per_l",
                "price_src", "simulated", "speed_src", "resumes", "origin", "ignition_seen", "no_ign_start"]


def vc32_extra_cols() -> list[tuple[str, str]]:
    """EXTRA_COLS lidas do TripDbSchema.java atual (a lista de ALTER aditivo que o repositorio vc32 aplica ao abrir)."""
    src = JAVA.read_text(encoding="utf-8")
    block = re.search(r"EXTRA_COLS = \{(.*?)\};", src, re.S).group(1)
    return re.findall(r'\{"(\w+)", "([^"]+)"\}', block)


def vc27_build(con: sqlite3.Connection, n_closed: int = 6, open_trip: bool = True) -> None:
    con.execute(VC27_DDL_TRIPS)
    con.execute(VC27_DDL_SEGS)
    con.execute(VC27_DDL_INDEX)
    con.execute("PRAGMA user_version=1")
    rnd = random.Random(7)
    base = 1_765_000_000_000
    for i in range(1, n_closed + 1):
        con.execute("BEGIN")
        tid = "uuid-%04d" % i
        con.execute("INSERT INTO trips(id,start_ms,end_ms,closed,reason,checkpoint_ms,dist_km,moving_ms,resumes) VALUES(?,?,?,?,?,?,?,?,?)",
                    (tid, base + i * 10_000_000, base + i * 10_000_000 + 1_234_567, 1, "IGNITION_OFF", base + i * 10_000_000 + 1_000_000,
                     rnd.random() * 30, 900_000 + i, i % 3))
        for k in range(1 + i % 4):
            con.execute("INSERT INTO trip_segments VALUES(?,?,?,?,?,?)", (tid, k, base + i * 10_000_000 + k * 60_000, rnd.random() * 2, rnd.random() * .2, rnd.random() * 2))
        con.execute("COMMIT")
    if open_trip:
        con.execute("BEGIN")
        con.execute("INSERT INTO trips(id,start_ms,closed,checkpoint_ms,dist_km) VALUES('uuid-open',?,0,?,3.5)", (base + 99_000_000, base + 99_500_000))
        con.execute("INSERT INTO trip_segments VALUES('uuid-open',0,?,1.1,0.1,1.0)", (base + 99_000_000,))
        con.execute("COMMIT")


def fingerprint(con: sqlite3.Connection) -> dict:
    """Linhas tipadas (typeof) das colunas v1 de trips e de todos os segmentos, indexadas pela chave."""
    cols = ",".join(V1_TRIP_COLS)
    tcast = ",".join("typeof(%s)" % c for c in V1_TRIP_COLS)
    trips = {r[0]: r for r in con.execute("SELECT %s,%s FROM trips" % (cols, tcast))}
    segs = {(r[0], r[1]): r for r in con.execute("SELECT trip_id,idx,start_ms,km,fuel_l,fuel_km,typeof(km),typeof(start_ms) FROM trip_segments")}
    return {"trips": trips, "segs": segs}


def restore_and_migrate(snap: Path, tamper=None) -> dict:
    """Restaura (db+wal) numa pasta descartavel, abre com a DDL vc27, migra como o repositorio vc32 (ALTER aditivo, user_version intacto),
    reconfere IDs/timestamps/segmentos e insere uma viagem nova. Devolve {ok, reasons, ...}. `tamper(con)` simula corrupcao pos-migracao."""
    res: dict = {"ok": False, "reasons": []}
    ap = chk.check_snapshot(snap)
    if not ap["ok"]:
        res["reasons"] = ["snapshot reprovado: " + "; ".join(ap["reasons"])]
        return res
    dest = Path(tempfile.mkdtemp(prefix="restore_"))
    try:
        for n in ("mytrips.db", "mytrips.db-wal"):
            if (snap / n).exists():
                shutil.copyfile(snap / n, dest / n)
        con = sqlite3.connect(str(dest / "mytrips.db"), isolation_level=None)
        try:
            before = fingerprint(con)                                    # abre (replay do WAL) com o esquema vc27
            uv = con.execute("PRAGMA user_version").fetchone()[0]
            have = {r[1] for r in con.execute("PRAGMA table_info(trips)")}
            res["colunas_antes"] = len(have)
            for name, frag in vc32_extra_cols():                         # = TripDbSchema.addMissingColumns
                if name not in have:
                    con.execute("ALTER TABLE trips ADD COLUMN %s %s" % (name, frag))
            if tamper:
                tamper(con)
            after = fingerprint(con)
            if con.execute("PRAGMA user_version").fetchone()[0] != uv:
                res["reasons"].append("user_version mudou na migracao")
            for k in before["trips"].keys() - after["trips"].keys():
                res["reasons"].append("viagem perdida: %s" % k)
            for k in after["trips"].keys() - before["trips"].keys():
                res["reasons"].append("viagem inesperada: %s" % k)
            for k in before["trips"].keys() & after["trips"].keys():
                if before["trips"][k] != after["trips"][k]:
                    res["reasons"].append("viagem alterada: %s" % k)
            if before["segs"].keys() != after["segs"].keys():
                res["reasons"].append("segmentos: chaves diferentes (perdidos %d, novos %d)" % (len(before["segs"].keys() - after["segs"].keys()), len(after["segs"].keys() - before["segs"].keys())))
            for k in before["segs"].keys() & after["segs"].keys():
                if before["segs"][k] != after["segs"][k]:
                    res["reasons"].append("segmento alterado: %s" % (k,))
            if not res["reasons"]:
                n0 = con.execute("SELECT count(*) FROM trips").fetchone()[0]
                con.execute("INSERT INTO trips(id,start_ms,closed,quality) VALUES('uuid-new',1765999999999,1,'completa')")
                con.execute("INSERT INTO trip_segments VALUES('uuid-new',0,1765999999999,1.0,0.1,1.0)")
                res["inserida"] = con.execute("SELECT count(*) FROM trips").fetchone()[0] == n0 + 1
                res["integrity"] = con.execute("PRAGMA integrity_check").fetchone()[0]
                if not res["inserida"] or res["integrity"] != "ok":
                    res["reasons"].append("insercao/integridade falhou: %r" % res)
            res["extra_ok"] = {r[1] for r in con.execute("PRAGMA table_info(trips)")} >= {n for n, _ in vc32_extra_cols()}
            res["legado"] = [tuple(r) for r in con.execute("SELECT quality,fuel_gap_ms,calc_ver FROM trips WHERE id='uuid-0001'")]
            res["trips_antes"] = len(before["trips"])
            res["segs_antes"] = len(before["segs"])
            res["user_version"] = uv
        finally:
            con.close()
    finally:
        shutil.rmtree(dest, True)
    res["ok"] = not res["reasons"]
    return res


class Base(unittest.TestCase):
    def setUp(self):
        self.td = Path(tempfile.mkdtemp(prefix="b1_"))
        self.addCleanup(shutil.rmtree, self.td, True)


class DdlProvenance(unittest.TestCase):
    def test_vc27_literal_matches_git_commit(self):
        try:
            out = subprocess.run(["git", "show", "%s:%s" % (VC27_COMMIT, SCHEMA_REL)], cwd=str(ROOT), capture_output=True, timeout=20)
        except (OSError, subprocess.SubprocessError):
            self.skipTest("git indisponivel")
        if out.returncode != 0:
            self.skipTest("commit %s ausente deste clone" % VC27_COMMIT)
        src = out.stdout.decode("utf-8")
        lit = lambda name: "".join(re.findall(r'"([^"]*)"', re.search(r"String %s = (.*?);" % name, src, re.S).group(1)))
        self.assertEqual(lit("DDL_TRIPS"), VC27_DDL_TRIPS)
        self.assertEqual(lit("DDL_SEGS"), VC27_DDL_SEGS)
        self.assertEqual(lit("DDL_INDEX"), VC27_DDL_INDEX)
        self.assertIn("VERSION = 1;", src)

    def test_vc27_ddl_equals_lab_ddl_and_v1_columns(self):
        self.assertEqual(lab.DDL_TRIPS.replace("IF NOT EXISTS ", ""), VC27_DDL_TRIPS)
        self.assertEqual(lab.DDL_SEGS.replace("IF NOT EXISTS ", ""), VC27_DDL_SEGS)
        con = sqlite3.connect(":memory:")
        con.execute(VC27_DDL_TRIPS)
        self.assertEqual([r[1] for r in con.execute("PRAGMA table_info(trips)")], V1_TRIP_COLS)

    def test_vc32_extra_cols_parsed(self):
        names = [n for n, _ in vc32_extra_cols()]
        self.assertEqual(len(names), 20)   # 14 da vc32 + 6 aditivas do motor de viagens v4 (2026-12-10, TRIP01-03)
        self.assertIn("quality", names)
        self.assertFalse(set(names) & set(V1_TRIP_COLS))


class RestorePositive(Base):
    def test_restore_migrate_preserves_and_inserts(self):
        snap = make_snapshot(self.td, build=vc27_build)
        r = restore_and_migrate(snap)
        self.assertTrue(r["ok"], r)
        self.assertEqual((r["trips_antes"], r["colunas_antes"], r["user_version"]), (7, 26, 1))
        self.assertGreaterEqual(r["segs_antes"], 7)
        self.assertTrue(r["inserida"] and r["extra_ok"])
        self.assertEqual(r["integrity"], "ok")
        self.assertEqual(r["legado"], [("legado", -1, 0)])           # linhas antigas nunca viram "completas"

    def test_open_trip_is_preserved_by_id(self):
        snap = make_snapshot(self.td, build=vc27_build)
        r = restore_and_migrate(snap, tamper=lambda c: c.execute("UPDATE trips SET checkpoint_ms=checkpoint_ms WHERE closed=0"))
        self.assertTrue(r["ok"], r)

    def test_restore_is_on_scratch_copy_source_untouched(self):
        snap = make_snapshot(self.td, build=vc27_build)
        h = {p.name: chk.sha1_file(p) for p in snap.iterdir()}
        restore_and_migrate(snap)
        self.assertEqual(h, {p.name: chk.sha1_file(p) for p in snap.iterdir()})

    def test_vc27_reader_still_reads_after_migration(self):
        """Retorno ao vc27: SELECT com lista explicita de colunas v1 continua valido com as colunas extras presentes."""
        snap = make_snapshot(self.td, build=vc27_build)
        seen = {}
        def probe(con):
            seen["n"] = con.execute("SELECT %s FROM trips ORDER BY start_ms" % ",".join(V1_TRIP_COLS)).fetchall()
        self.assertTrue(restore_and_migrate(snap, tamper=probe)["ok"])
        self.assertEqual(len(seen["n"]), 7)


class RestoreNegative(Base):
    def test_swapped_ids_same_count_rejected(self):
        snap = make_snapshot(self.td, build=vc27_build)
        def swap(con):
            con.execute("UPDATE trips SET id='tmp' WHERE id='uuid-0001'")
            con.execute("UPDATE trips SET id='uuid-0001' WHERE id='uuid-0002'")
            con.execute("UPDATE trips SET id='uuid-0002' WHERE id='tmp'")
        r = restore_and_migrate(snap, tamper=swap)
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagem alterada: uuid-0001" in x for x in r["reasons"]), r["reasons"])

    def test_renamed_ids_same_count_rejected(self):
        snap = make_snapshot(self.td, build=vc27_build)
        r = restore_and_migrate(snap, tamper=lambda c: c.execute("UPDATE trips SET id='x-'||id WHERE id='uuid-0003'"))
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagem perdida: uuid-0003" in x for x in r["reasons"]), r["reasons"])

    def test_timestamp_changed_rejected(self):
        snap = make_snapshot(self.td, build=vc27_build)
        r = restore_and_migrate(snap, tamper=lambda c: c.execute("UPDATE trips SET start_ms=start_ms+1 WHERE id='uuid-0004'"))
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagem alterada: uuid-0004" in x for x in r["reasons"]), r["reasons"])

    def test_segment_dropped_and_one_added_same_count_rejected(self):
        snap = make_snapshot(self.td, build=vc27_build)
        def f(con):
            con.execute("DELETE FROM trip_segments WHERE trip_id='uuid-0003' AND idx=0")
            con.execute("INSERT INTO trip_segments VALUES('uuid-0006',77,1,1,1,1)")
        r = restore_and_migrate(snap, tamper=f)
        self.assertFalse(r["ok"])
        self.assertTrue(any("segmentos: chaves diferentes" in x for x in r["reasons"]), r["reasons"])

    def test_segment_without_trip_snapshot_rejected(self):
        def build(con):
            vc27_build(con)
            con.execute("INSERT INTO trip_segments VALUES('uuid-fantasma',0,1,1,1,1)")
        r = restore_and_migrate(make_snapshot(self.td, build=build))
        self.assertFalse(r["ok"])
        self.assertTrue(any("orfaos" in x for x in r["reasons"]), r["reasons"])

    def test_incompatible_user_version_rejected(self):
        def build(con):
            vc27_build(con)
            con.execute("PRAGMA user_version=2")
        r = restore_and_migrate(make_snapshot(self.td, build=build))
        self.assertFalse(r["ok"])
        self.assertTrue(any("user_version" in x for x in r["reasons"]), r["reasons"])

    def test_two_open_trips_rejected(self):
        def build(con):
            vc27_build(con)
            con.execute("INSERT INTO trips(id,start_ms,closed) VALUES('uuid-open2',5,0)")
        r = restore_and_migrate(make_snapshot(self.td, build=build))
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagens abertas" in x for x in r["reasons"]), r["reasons"])

    def test_open_trip_lost_in_restore_rejected(self):
        snap = make_snapshot(self.td, build=vc27_build)
        def f(con):
            con.execute("DELETE FROM trips WHERE closed=0")
            con.execute("DELETE FROM trip_segments WHERE trip_id='uuid-open'")
        r = restore_and_migrate(snap, tamper=f)
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagem perdida: uuid-open" in x for x in r["reasons"]), r["reasons"])

    def test_unapproved_snapshot_never_restored(self):
        snap = make_snapshot(self.td, build=vc27_build, frozen="S")
        r = restore_and_migrate(snap)
        self.assertFalse(r["ok"])
        self.assertTrue(r["reasons"][0].startswith("snapshot reprovado"), r["reasons"])


if __name__ == "__main__":
    unittest.main()
