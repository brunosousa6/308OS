"""Testes do verificador de snapshot WAL (V4-13) + correcoes pos-A6 (V5). Os de laboratorio exigem Linux (kill -STOP real, /proc,
script real); no Windows sao pulados e DEVEM rodar no WSL (ver docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md, secao V5).

Os testes sem Linux cobrem o verificador com fixtures geradas em Python (nenhum aparelho). Esquema = o REAL do app (TripDbSchema.java)."""
import random
import re
import shutil
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import legacy_snapshot_check as chk  # noqa: E402
import legacy_snapshot_lab as lab  # noqa: E402

LINUX = sys.platform.startswith("linux") and shutil.which("sh") is not None
JAVA_SCHEMA = ROOT / "android" / "app" / "src" / "main" / "java" / "br" / "os308" / "shell" / "vehicle" / "TripDbSchema.java"
INVENTORY = ROOT / "diagnostics" / "session_20261127_175531" / "vendor" / "ls_system_bin.txt"


def default_build(con: sqlite3.Connection, rows: int = 50) -> None:
    lab.create_schema(con)
    rnd = random.Random(3)
    for i in range(1, rows + 1):
        con.execute("BEGIN")
        lab.insert_trip(con, i, i % 4, rnd)
        con.execute("COMMIT")


def make_snapshot(d: Path, rows: int = 50, frozen: str = "T", pid: str = "123", build=None, edit=None) -> Path:
    """Banco WAL real (escritor ainda aberto para o WAL nao ser consolidado) copiado byte a byte + manifesto schema=2 coerente.
    build(con): popula o banco (padrao: esquema real com `rows` viagens). edit(lista_de_linhas)->lista: altera o manifesto."""
    src = d / "src"
    src.mkdir()
    db = src / "mytrips.db"
    con = sqlite3.connect(str(db), isolation_level=None)
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA wal_autocheckpoint=0")
    (build or (lambda c: default_build(c, rows)))(con)
    out = d / "snap"
    out.mkdir()
    man = lab.fake_manifest(pid, frozen)
    man = [x for x in man if not x.startswith("state_after")] + ["state_after=S"]
    for suf, k in (("", "db"), ("-wal", "wal"), ("-shm", "shm")):
        s = src / ("mytrips.db" + suf)
        shutil.copyfile(s, out / s.name)
        h, n = chk.sha1_file(s), s.stat().st_size
        man += ["%s.%s.sha1=%s" % (w, k, h) for w in ("pre", "post", "copy")] + ["%s.%s.size=%d" % (w, k, n) for w in ("pre", "post", "copy")]
    (out / "manifest.txt").write_text("\n".join(edit(man) if edit else man) + "\n")
    con.close()
    return out


def setkey(lines, key, value):
    out = [x for x in lines if not x.startswith(key + "=")]
    if value is not None:
        out.append("%s=%s" % (key, value))
    return out


class Base(unittest.TestCase):
    def setUp(self):
        self.td = Path(tempfile.mkdtemp(prefix="snapt_"))
        self.addCleanup(shutil.rmtree, self.td, True)

    def snap_with(self, key, value, **kw):
        return make_snapshot(self.td, edit=lambda m: setkey(m, key, value), **kw)

    def rejected_with(self, snap, needle, **kw):
        r = chk.check_snapshot(snap, **kw)
        self.assertFalse(r["ok"], r)
        self.assertTrue(any(needle in x for x in r["reasons"]), (needle, r["reasons"]))


class VerifierTests(Base):
    def test_good_snapshot_approved(self):
        s = make_snapshot(self.td)
        r = chk.check_snapshot(s)
        self.assertTrue(r["ok"], r["reasons"])
        self.assertEqual(r["info"]["recovered"]["tables"]["trips"], 50)
        self.assertGreater(r["info"]["wal"]["commits"], 0)

    def test_integrity_ok_alone_is_not_enough_not_frozen(self):
        s = make_snapshot(self.td, frozen="S")
        self.rejected_with(s, "NAO estava congelado")

    def test_missing_wal_rejected(self):
        s = make_snapshot(self.td)
        (s / "mytrips.db-wal").unlink()
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_truncated_wal_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        w.write_bytes(w.read_bytes()[:-500])
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_wal_truncated_at_frame_boundary_rejected_by_manifest(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = w.read_bytes()
        fs = 24 + 4096
        w.write_bytes(b[:32 + ((len(b) - 32) // fs - 2) * fs])
        self.rejected_with(s, "tamanho local")

    def test_bitflip_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = bytearray(w.read_bytes())
        b[6000] ^= 1
        w.write_bytes(bytes(b))
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_post_hash_differs_rejected(self):
        s = make_snapshot(self.td)
        m = s / "manifest.txt"
        m.write_text(m.read_text().replace("post.wal.sha1=", "post.wal.sha1=ff", 1))
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_second_opener_rejected(self):
        s = make_snapshot(self.td)
        m = s / "manifest.txt"
        m.write_text(m.read_text().replace("openers_after=123", "openers_after=123,456"))
        self.assertTrue(any("abertores" in x for x in chk.check_snapshot(s)["reasons"]))

    def test_cont_not_executed_rejected(self):
        self.rejected_with(self.snap_with("state_after", "T"), "retomou")

    def test_freeze_too_long_rejected(self):
        self.assertFalse(chk.check_snapshot(self.snap_with("freeze_ms", "4000"))["ok"])

    def test_aborted_manifest_rejected(self):
        s = self.td / "a"
        s.mkdir()
        (s / "manifest.txt").write_text("schema=2\nresult=aborted\nreason=x\n")
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_no_manifest_rejected(self):
        self.assertFalse(chk.check_snapshot(self.td)["ok"])

    def test_wal_structure_counts_commits(self):
        s = make_snapshot(self.td, rows=10)
        ws = chk.wal_structure(s / "mytrips.db-wal")
        self.assertTrue(ws["ok"])
        self.assertGreaterEqual(ws["commits"], 10)

    # ---- V5 / A6 ------------------------------------------------------------------------------------------------------------
    def test_a6_03_04_copy_failed_rejected(self):          # A6-04: copy_failed=1 (a cadeia fail-closed do script produz result=rejected)
        self.rejected_with(self.snap_with("copy_failed", "1"), "falha de copia")

    def test_a6_04_result_rejected_manifest_rejected(self):
        s = self.td / "r"
        s.mkdir()
        (s / "manifest.txt").write_text("schema=2\nresult=rejected\nreason=copy_failed; estado congelado=S\n")
        self.rejected_with(s, "rejected")

    def test_a6_03_frozen_end_not_t_rejected(self):          # STF != T ao fim da janela
        self.rejected_with(self.snap_with("state_frozen_end", "S"), "NAO estava congelado")

    def test_a6_05_pid_starttime_changed_rejected(self):
        self.rejected_with(self.snap_with("pid_starttime_after", "10"), "starttime")

    def test_a6_05_starttime_missing_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: [x for x in m if not x.startswith("pid_starttime")])
        self.rejected_with(s, "starttime")

    def test_a6_05_cmdline_not_package_rejected(self):
        self.rejected_with(self.snap_with("pid_cmdline", "com.outro.app"), "cmdline")

    def test_a6_07_maps_key_missing_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: [x for x in m if not x.startswith("maps_openers_after")])
        self.rejected_with(s, "maps_openers_after")

    def test_a6_07_maps_empty_rejected(self):
        self.rejected_with(self.snap_with("maps_openers_before", ""), "maps_openers_before")

    def test_a6_07_maps_other_process_rejected(self):
        self.rejected_with(self.snap_with("maps_openers_before", "123,999"), "maps_openers_before")

    def test_a6_08_not_all_tasks_stopped_rejected(self):
        self.rejected_with(self.snap_with("tasks_stopped", "3"), "threads")

    def test_a6_08_tasks_missing_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: [x for x in m if not x.startswith("tasks_")])
        self.rejected_with(s, "tasks_")

    def test_a6_14_duplicate_key_rejected(self):             # antes: 'ultima vence' (state_frozen=S seguido de =T aprovava)
        s = make_snapshot(self.td, frozen="S", edit=lambda m: m + ["state_frozen=T", "state_frozen_end=T"])
        self.rejected_with(s, "duplicada")

    def test_a6_14_line_without_kv_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: m + ["lixo sem igual"])
        self.rejected_with(s, "chave=valor")

    def test_a6_14_injected_key_via_newline_in_value_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: setkey(m, "pkg", "p\nstate_frozen=T"))
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_a6_14_loose_wal_with_allow_no_wal_rejected(self):
        s = make_snapshot(self.td)
        m = s / "manifest.txt"
        t = m.read_text()
        t = re.sub(r"(pre|post|copy)\.wal\.sha1=[0-9a-f]+", r"\1.wal.sha1=absent", t)
        t = re.sub(r"(pre|post|copy)\.wal\.size=\d+", r"\1.wal.size=-1", t)
        m.write_text(t)                                       # manifesto declara -wal ausente, mas o -wal local ficou na pasta
        self.rejected_with(s, "nao declarados", allow_no_wal=True)

    def test_a6_14_other_capture_rejected(self):
        s = make_snapshot(self.td)
        self.assertTrue(chk.check_snapshot(s, expect_capture_id="lab-1")["ok"])
        self.rejected_with(s, "outra captura", expect_capture_id="captura-B")

    def test_a6_14_capture_id_missing_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: [x for x in m if not x.startswith("capture_id")])
        self.rejected_with(s, "capture_id")

    def test_a6_15_state_after_zombie_rejected(self):
        self.rejected_with(self.snap_with("state_after", "Z"), "estado_apos")

    def test_a6_28_max_freeze_s_above_3_rejected(self):
        for v in ("4", "5", "0"):
            with self.subTest(v=v):
                s = make_snapshot(self.td / ("m" + v) if (self.td / ("m" + v)).mkdir() is None else None, edit=lambda m: setkey(m, "max_freeze_s", v))
                self.rejected_with(s, "max_freeze_s=%s fora de 1..3" % v)

    def test_a6_32_db_canonical_missing_or_invalid_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: [x for x in m if not x.startswith("db_canonical")])
        self.rejected_with(s, "db_canonical")
        (self.td / "b").mkdir()
        s2 = make_snapshot(self.td / "b", edit=lambda m: setkey(m, "db_canonical", "/data/../x/mytrips.db"))
        self.rejected_with(s2, "db_canonical")
        (self.td / "c").mkdir()
        s3 = make_snapshot(self.td / "c", edit=lambda m: setkey(m, "db_canonical", "/data/data/p/databases/outro.db"))
        self.rejected_with(s3, "db_canonical")

    def test_a6_20_freeze_above_own_max_rejected(self):
        s = make_snapshot(self.td, edit=lambda m: setkey(setkey(m, "freeze_ms", "1500"), "max_freeze_s", "1"))
        self.rejected_with(s, "max_freeze_s")

    def test_a6_17_empty_trips_rejected(self):
        def build(con):
            lab.create_schema(con)
        self.rejected_with(make_snapshot(self.td, build=build), "trips com 0")

    def test_a6_17_missing_tables_rejected(self):
        def build(con):
            con.execute("CREATE TABLE tx(txn INTEGER PRIMARY KEY)")
            con.execute("PRAGMA user_version=1")
        self.rejected_with(make_snapshot(self.td, build=build), "tabela esperada ausente")

    def test_a6_17_two_open_trips_and_orphans_rejected(self):
        def build(con):
            default_build(con, 3)
            lab.insert_trip(con, 90, 1, random.Random(1), closed=0)
            lab.insert_trip(con, 91, 1, random.Random(1), closed=0)
            con.execute("INSERT INTO trip_segments VALUES('T-ORFA',0,1,1,1,1)")
        r = chk.check_snapshot(make_snapshot(self.td, build=build))
        self.assertFalse(r["ok"])
        self.assertTrue(any("viagens abertas" in x for x in r["reasons"]), r["reasons"])
        self.assertTrue(any("orfaos" in x for x in r["reasons"]), r["reasons"])

    def test_a6_17_user_version_mismatch_rejected(self):
        def build(con):
            default_build(con, 3)
            con.execute("PRAGMA user_version=7")
        self.rejected_with(make_snapshot(self.td, build=build), "user_version")


def resign(snap: Path, kind: str = "wal") -> None:
    """Recalcula sha1/size de `kind` (wal|shm) no manifesto: simula perda/corrupcao ocorrida NO APARELHO antes da copia (hashes coerentes)."""
    f = snap / ("mytrips.db-" + kind)
    exists = f.exists()
    h = chk.sha1_file(f) if exists else "absent"
    n = f.stat().st_size if exists else -1
    m = snap / "manifest.txt"
    t = m.read_text()
    for w in ("pre", "post", "copy"):
        t = re.sub(r"%s\.%s\.sha1=\S+" % (w, kind), "%s.%s.sha1=%s" % (w, kind, h), t)
        t = re.sub(r"%s\.%s\.size=\S+" % (w, kind), "%s.%s.size=%d" % (w, kind, n), t)
    m.write_text(t)


class WalLossTests(Base):
    FS = 24 + 4096

    def test_a6_09_baseline_has_shm_mxframe_and_is_approved(self):
        s = make_snapshot(self.td)
        r = chk.check_snapshot(s)
        self.assertTrue(r["ok"], r["reasons"])
        self.assertGreater(r["info"]["shm_mxframe"], 0)
        self.assertEqual(r["info"]["wal"]["last_commit_frame"], r["info"]["shm_mxframe"])

    def test_a6_09_last_frame_corrupted_manifest_coherent_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = bytearray(w.read_bytes())
        b[-100] ^= 0xFF                                         # payload do ultimo quadro
        w.write_bytes(bytes(b))
        resign(s)
        self.rejected_with(s, "mxFrame")

    def test_a6_09_last_frame_corrupted_accepted_only_with_explicit_flag_and_recorded(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = bytearray(w.read_bytes())
        b[-100] ^= 0xFF
        w.write_bytes(bytes(b))
        resign(s)
        r = chk.check_snapshot(s, allow_wal_loss=True)
        self.assertTrue(any("mxFrame" in x for x in r["info"].get("wal_loss_accepted", [])), r)

    def test_a6_09_last_frame_dropped_at_boundary_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        w.write_bytes(w.read_bytes()[:-self.FS])
        resign(s)
        self.rejected_with(s, "mxFrame")

    def test_a6_09_without_shm_invalid_tail_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = bytearray(w.read_bytes())
        b[-100] ^= 0xFF
        w.write_bytes(bytes(b))
        resign(s)
        (s / "mytrips.db-shm").unlink()
        resign(s, "shm")
        self.rejected_with(s, "sem shm")

    def test_a6_09_stale_trailing_frame_with_shm_is_legitimate(self):   # resto pre-checkpoint: salt diferente DEPOIS do mxFrame
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        w.write_bytes(w.read_bytes() + bytes([1]) * self.FS)
        resign(s)
        r = chk.check_snapshot(s)
        self.assertTrue(r["ok"], r["reasons"])
        self.assertEqual(r["info"]["wal"]["invalid_after_valid"], 1)

    def test_a6_09_shm_header_copies_differ_means_no_evidence(self):
        s = make_snapshot(self.td)
        b = bytearray((s / "mytrips.db-shm").read_bytes())
        b[16] ^= 1
        (s / "mytrips.db-shm").write_bytes(bytes(b))
        resign(s, "shm")
        self.assertIsNone(chk.check_snapshot(s)["info"]["shm_mxframe"])

    def test_a6_16_wal_zero_bytes_after_truncate_checkpoint_defined(self):
        def build(con):
            default_build(con, 5)
            con.execute("PRAGMA wal_checkpoint(TRUNCATE)")
        s = make_snapshot(self.td, build=build)
        self.assertEqual((s / "mytrips.db-wal").stat().st_size, 0)
        self.rejected_with(s, "0 bytes")                           # padrao: fail-closed com mensagem clara
        r = chk.check_snapshot(s, allow_no_wal=True)               # regra explicita: checkpoint limpo comprovado
        self.assertTrue(r["ok"], r["reasons"])
        self.assertEqual(r["info"]["recovered"]["tables"]["trips"], 5)

    def test_a6_16_wal_zero_bytes_but_shm_has_commits_rejected_even_with_flag(self):
        s = make_snapshot(self.td)
        (s / "mytrips.db-wal").write_bytes(b"")
        resign(s)
        self.rejected_with(s, "commits perdidos", allow_no_wal=True)

    def test_a6_16_wal_shorter_than_header_rejected(self):
        s = make_snapshot(self.td)
        (s / "mytrips.db-wal").write_bytes(bytes([0x37, 0x7F, 0x06, 0x82]) * 3)
        resign(s)
        self.rejected_with(s, "cabecalho", allow_no_wal=True)


class SchemaAlignmentTests(unittest.TestCase):
    """A6-18: o esquema sintetico do lab e o do app. Falha se TripDbSchema.java mudar sem o lab acompanhar."""

    @staticmethod
    def _java_ddl(src: str, name: str) -> str:
        m = re.search(r"String %s = (.*?);" % name, src, re.S)
        return "".join(re.findall(r'"([^"]*)"', m.group(1)))

    def test_lab_ddl_equals_java_ddl(self):
        if not JAVA_SCHEMA.exists():
            self.skipTest("TripDbSchema.java ausente")
        src = JAVA_SCHEMA.read_text(encoding="utf-8")
        self.assertEqual(lab.DDL_SEGS.replace("IF NOT EXISTS ", ""), self._java_ddl(src, "DDL_SEGS"))
        self.assertEqual(lab.DDL_TRIPS.replace("IF NOT EXISTS ", ""), self._java_ddl(src, "DDL_TRIPS"))
        self.assertIn("PRIMARY KEY (trip_id, idx)", lab.DDL_SEGS)
        self.assertIn("id TEXT PRIMARY KEY", lab.DDL_TRIPS)
        self.assertIn("VERSION = 1;", src)

    def test_script_binaries_exist_in_nwd_inventory(self):
        """A6-01: so binarios que EXISTEM na central (inventario session_20261127_175531). Builtins do sh nao entram."""
        if not INVENTORY.exists():
            self.skipTest("inventario local ausente")
        inv = INVENTORY.read_text(encoding="utf-8", errors="replace").replace("\r", "")
        names = {l.split()[-1] if "->" not in l else l.split()[-3] for l in inv.splitlines() if l.startswith(("-", "l")) and len(l.split()) >= 7}
        used = {"sh", "setsid", "sleep", "kill", "pidof", "sha1sum", "sed", "sort", "tr", "wc", "ls", "grep", "cat", "basename", "date", "mv", "mkdir"}
        self.assertEqual(used - names, set(), "binarios usados pelo script ausentes do inventario NWD")
        script = "\n".join(l for l in (ROOT / "tools" / "legacy_snapshot.sh").read_text(encoding="utf-8").splitlines() if not l.lstrip().startswith("#"))
        for banned in ("nohup ", "timeout ", "stat -c", "readlink -f", "usleep", "sleep 0."):
            self.assertNotIn(banned, script.replace("\n", " "), "binario/flag nao confirmado no inventario")
        self.assertNotIn(bytes([13]), (ROOT / "tools" / "legacy_snapshot.sh").read_bytes(), "CRLF quebra o sh do aparelho")
        self.assertIn("setsid sh -c", script)
        self.assertIn('trap "" HUP INT', script)                                   # vigia ignora HUP
        self.assertIn("trap 'exit 143' TERM", script)


class MigrationTests(Base):
    def _pair(self, build_old, build_new, **kw):
        (self.td / "o").mkdir()
        (self.td / "n").mkdir()
        old = make_snapshot(self.td / "o", build=build_old)
        new = make_snapshot(self.td / "n", build=build_new)
        return chk.compare_migration(old, new, **kw)

    @staticmethod
    def _base(con):
        default_build(con, 6)
        lab.insert_trip(con, 100, 2, random.Random(5), closed=0)

    def test_additive_migration_ok_and_open_trip_may_change(self):
        def new(con):
            self._base(con)
            con.execute("ALTER TABLE trips ADD COLUMN quality TEXT NOT NULL DEFAULT 'legado'")
            con.execute("UPDATE trips SET dist_km=99 WHERE closed=0")                  # aberta retomada: nao conta
            con.execute("INSERT INTO trip_segments VALUES('T00000100',2,9,1,1,1)")      # segmento novo da aberta: nao conta
        r = self._pair(self._base, new)
        self.assertTrue(r["ok"], r)
        self.assertEqual(r["tables"]["trip_segments"]["key"], ["trip_id", "idx"])

    def test_a6_02_segment_removed_mid_plus_one_added_at_end_rejected(self):   # contagem igual: perda mascarada por acrescimo
        def new(con):
            self._base(con)
            con.execute("DELETE FROM trip_segments WHERE trip_id='T00000003' AND idx=1")
            con.execute("INSERT INTO trip_segments VALUES('T00000006',50,9,1,1,1)")
        r = self._pair(self._base, new)
        self.assertFalse(r["ok"])
        self.assertEqual(r["tables"]["trip_segments"]["missing"], 1)

    def test_a6_02_closed_trip_removed_rejected(self):
        def new(con):
            self._base(con)
            con.execute("DELETE FROM trips WHERE id='T00000003'")
            con.execute("DELETE FROM trip_segments WHERE trip_id='T00000003'")
        r = self._pair(self._base, new)
        self.assertFalse(r["ok"])
        self.assertEqual(r["tables"]["trips"]["missing"], 1)

    def test_a6_02_open_trip_removed_rejected(self):
        def new(con):
            self._base(con)
            con.execute("DELETE FROM trips WHERE closed=0")
            con.execute("DELETE FROM trip_segments WHERE trip_id='T00000100'")
        r = self._pair(self._base, new)
        self.assertFalse(r["ok"])
        self.assertTrue(any("aberta" in x for x in r["reasons"]), r["reasons"])

    def test_a6_02_duplicate_key_table_without_pk_rejected(self):
        def old(con):
            con.execute("CREATE TABLE t(id INTEGER, v INTEGER)")
            con.execute("INSERT INTO t VALUES(1,1)")
            con.execute("INSERT INTO t VALUES(1,2)")
        def new(con):
            con.execute("CREATE TABLE t(id INTEGER, v INTEGER)")
            con.execute("INSERT INTO t VALUES(1,1)")
        r = self._pair(old, new, tables=("t",), expect_tables=None, expect_user_version=None, min_trips=0)
        self.assertFalse(r["ok"])
        self.assertTrue(any("PK ausente" in x for x in r["reasons"]), r["reasons"])

    def test_a6_02_typeof_int_vs_real_rejected(self):                       # 1 == 1.0 em Python: o typeof() pega
        def old(con):
            con.execute("CREATE TABLE t(id INTEGER PRIMARY KEY, v)")
            con.execute("INSERT INTO t VALUES(1, 1)")
        def new(con):
            con.execute("CREATE TABLE t(id INTEGER PRIMARY KEY, v)")
            con.execute("INSERT INTO t VALUES(1, 1.0)")
        r = self._pair(old, new, tables=("t",), expect_tables=None, expect_user_version=None, min_trips=0)
        self.assertFalse(r["ok"])
        self.assertEqual(r["tables"]["t"]["different"], 1)

    def test_a6_19_unapproved_snapshot_rejected(self):
        (self.td / "o").mkdir()
        old = make_snapshot(self.td / "o", frozen="S")
        (self.td / "n").mkdir()
        new = make_snapshot(self.td / "n")
        r = chk.compare_migration(old, new)
        self.assertFalse(r["ok"])
        self.assertTrue(any("reprovado" in x for x in r["reasons"]), r["reasons"])

    def test_a6_19_uses_manifest_base_not_first_db(self):
        (self.td / "o").mkdir()
        s = make_snapshot(self.td / "o")
        (s / "a_primeiro.db").write_bytes(b"x")                              # 2o .db no diretorio: nao e declarado => reprovado
        self.assertFalse(chk.check_snapshot(s)["ok"])


@unittest.skipUnless(LINUX, "laboratorio exige Linux/WSL (kill -STOP real)")
class LabTests(unittest.TestCase):
    def test_lab_positive_and_negative(self):
        pos = lab.run_positive(6, 0)
        self.assertEqual(pos["approved"], 6, pos["failures"])
        neg = lab.run_negative(0)
        for k, v in neg.items():
            if k.startswith(("N2_", "N3_", "N4_", "N5_", "N6_", "N7_", "N8_", "N9_")):
                self.assertTrue(v["rejeitado"] and v["motivo_esperado_presente"], (k, v))
        self.assertGreater(neg["N1_copia_sequencial_sem_stop"]["rejeitadas_pelo_verificador"], 0)
        rs = lab.run_restore()
        self.assertTrue(rs["mantem_linhas"], rs)

    def test_lab_script_real_negatives(self):
        l = lab.Lab(0)
        try:
            import time
            time.sleep(0.3)
            n = lab.run_script_negatives(l)
        finally:
            l.close()
        for k in ("abc", "0", "3600", "-1", "2;x", "4", "5"):                                   # A6-10
            self.assertEqual(n["MAXF_" + k]["rc"], 2, (k, n["MAXF_" + k]))
            self.assertTrue(n["MAXF_" + k]["escritor_vivo"])
        a = n["N12_out_nao_vazio_preserva_manifesto"]                                 # A6-12
        self.assertEqual((a["rc_primeiro"], a["rc_reuso"]), (0, 3), a)
        self.assertTrue(a["manifesto_preservado"] and a["verificador_ok_no_original"], a)
        self.assertNotEqual(n["N12b_out_symlink"]["rc"], 0)
        self.assertTrue(n["N12b_out_symlink"]["nada_gravado"])
        self.assertNotEqual(n["N12c_out_com_ponto_ponto"]["rc"], 0)
        m = n["N13_pidof_com_2_pids"]                                                 # A6-05 (2 processos vivos no campo)
        self.assertEqual(m["rc"], 3, m)
        self.assertTrue(m["escritor_vivo"] and m["outro_vivo"] and m["verificador_rejeita"], m)
        self.assertIn("ambiguo", m["motivo"])
        c = n["N14_cmdline_diferente_do_pacote"]
        self.assertEqual(c["rc"], 3, c)
        self.assertTrue(c["outro_vivo"], c)
        self.assertEqual(n["N14b_pidof_vazio"]["rc"], 3)
        cf = n["N15_copy_failed"]                                                     # A6-04
        self.assertEqual(cf["rc"], 6, cf)
        self.assertEqual((cf["result"], cf["copy_failed"]), ("rejected", "1"))
        self.assertTrue(cf["escritor_vivo"] and cf["verificador_rejeita"], cf)
        ct = n["N16_escritor_retomado_na_janela"]                                     # A6-04: STF != T
        self.assertNotEqual(ct["rc"], 0, ct)
        self.assertNotEqual(ct["result"], "done")
        self.assertTrue(ct["verificador_rejeita"], ct)
        for k in ("N17_sigterm_na_janela", "N17b_sighup_na_janela"):                  # A6-03
            t = n[k]
            self.assertTrue(t["parou"], t)
            self.assertNotEqual(t["rc"], 0, t)
            self.assertNotEqual(t["result"], "done", t)
            self.assertTrue(t["escritor_vivo"] and t["verificador_rejeita"], t)
        q = n["N18_db_via_symlink_de_diretorio"]                                      # A6-22
        self.assertEqual(q["rc"], 0, q)
        self.assertTrue(q["verificador_ok"] and q["db_canonical"] and q["db_arg_preservado"], q)
        z = n["N19_outro_processo_mesmo_basename_outro_caminho"]                      # A6-06 (AVD)
        self.assertEqual(z["rc"], 0, z)
        self.assertTrue(z["verificador_ok"], z)
        w = n["N11_vigia_sobrevive_a_kill9_e_hup_do_grupo"]                           # A6-01
        self.assertTrue(w["parou"] and w["retomou"] and not w["manifesto_done"], w)
        self.assertLessEqual(w["retomou_em_s"], 2 + 2 + 3, w)


if __name__ == "__main__":
    unittest.main()
