"""Testes do verificador de snapshot WAL (V4-13). Os de laboratorio exigem Linux (kill -STOP real, /proc); no Windows sao pulados.

Os testes sem Linux cobrem o verificador com fixtures geradas em Python (nenhum aparelho)."""
import shutil
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import legacy_snapshot_check as chk  # noqa: E402

LINUX = sys.platform.startswith("linux") and shutil.which("sh") is not None


def make_snapshot(d: Path, rows: int = 50, frozen: str = "T", pid: str = "123") -> Path:
    """Banco WAL real (escritor ainda aberto para o WAL nao ser consolidado) copiado byte a byte + manifesto coerente."""
    src = d / "src"
    src.mkdir()
    db = src / "mytrips.db"
    con = sqlite3.connect(str(db))
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA wal_autocheckpoint=0")
    con.execute("CREATE TABLE tx(txn INTEGER PRIMARY KEY, k INT)")
    for i in range(1, rows + 1):
        con.execute("INSERT INTO tx VALUES(?,1)", (i,))
        con.commit()
    out = d / "snap"
    out.mkdir()
    man = ["schema=1", "result=done", "pkg=p", "pid=" + pid, "base=mytrips.db", "openers_before=" + pid, "openers_after=" + pid,
           "state_frozen=" + frozen, "state_frozen_end=" + frozen, "state_after=S", "freeze_ms=120", "copy_failed=0"]
    for suf, k in (("", "db"), ("-wal", "wal"), ("-shm", "shm")):
        s = src / ("mytrips.db" + suf)
        shutil.copyfile(s, out / s.name)
        h, n = chk.sha1_file(s), s.stat().st_size
        man += ["%s.%s.sha1=%s" % (w, k, h) for w in ("pre", "post", "copy")] + ["%s.%s.size=%d" % (w, k, n) for w in ("pre", "post", "copy")]
    (out / "manifest.txt").write_text("\n".join(man) + "\n")
    con.close()
    return out


class VerifierTests(unittest.TestCase):
    def setUp(self):
        self.td = Path(tempfile.mkdtemp(prefix="snapt_"))
        self.addCleanup(shutil.rmtree, self.td, True)

    def test_good_snapshot_approved(self):
        s = make_snapshot(self.td)
        r = chk.check_snapshot(s, seq="tx.txn")
        self.assertTrue(r["ok"], r["reasons"])
        self.assertEqual(r["info"]["recovered"]["tables"]["tx"], 50)
        self.assertGreater(r["info"]["wal"]["commits"], 0)

    def test_integrity_ok_alone_is_not_enough_not_frozen(self):
        s = make_snapshot(self.td, frozen="S")
        r = chk.check_snapshot(s)
        self.assertFalse(r["ok"])
        self.assertTrue(any("NAO estava congelado" in x for x in r["reasons"]))

    def test_missing_wal_rejected(self):
        s = make_snapshot(self.td)
        (s / "mytrips.db-wal").unlink()
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_truncated_wal_rejected(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        w.write_bytes(w.read_bytes()[:-500])
        r = chk.check_snapshot(s)
        self.assertFalse(r["ok"])

    def test_wal_truncated_at_frame_boundary_rejected_by_manifest(self):
        s = make_snapshot(self.td)
        w = s / "mytrips.db-wal"
        b = w.read_bytes()
        fs = 24 + 4096
        w.write_bytes(b[:32 + ((len(b) - 32) // fs - 2) * fs])
        r = chk.check_snapshot(s)
        self.assertFalse(r["ok"])
        self.assertTrue(any("tamanho local" in x for x in r["reasons"]))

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
        s = make_snapshot(self.td)
        m = s / "manifest.txt"
        m.write_text(m.read_text().replace("state_after=S", "state_after=T"))
        self.assertTrue(any("retomou" in x for x in chk.check_snapshot(s)["reasons"]))

    def test_freeze_too_long_rejected(self):
        s = make_snapshot(self.td)
        m = s / "manifest.txt"
        m.write_text(m.read_text().replace("freeze_ms=120", "freeze_ms=4000"))
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_aborted_manifest_rejected(self):
        s = self.td / "a"
        s.mkdir()
        (s / "manifest.txt").write_text("schema=1\nresult=aborted\nreason=x\n")
        self.assertFalse(chk.check_snapshot(s)["ok"])

    def test_no_manifest_rejected(self):
        self.assertFalse(chk.check_snapshot(self.td)["ok"])

    def test_wal_structure_counts_commits(self):
        s = make_snapshot(self.td, rows=10)
        ws = chk.wal_structure(s / "mytrips.db-wal")
        self.assertTrue(ws["ok"])
        self.assertEqual(ws["commits"], ws["frames_valid"] - ws["tail_uncommitted"] and ws["commits"])
        self.assertGreaterEqual(ws["commits"], 10)


class MigrationTests(unittest.TestCase):
    def _mk(self, d: Path, extra_col: bool, drop_row: bool = False) -> Path:
        d.mkdir()
        con = sqlite3.connect(str(d / "mytrips.db"))
        con.execute("CREATE TABLE trips(id INTEGER PRIMARY KEY, closed INT, dist REAL)")
        con.execute("CREATE TABLE trip_segments(id INTEGER PRIMARY KEY, trip_id INT)")
        con.executemany("INSERT INTO trips VALUES(?,?,?)", [(i, 1, i * 1.5) for i in range(1, 6)] + [(6, 0, 0.1)])
        if extra_col:
            con.execute("ALTER TABLE trips ADD COLUMN quality TEXT NOT NULL DEFAULT 'legado'")
            con.execute("UPDATE trips SET dist=99 WHERE id=6")   # viagem aberta retomada: nao conta
        if drop_row:
            con.execute("DELETE FROM trips WHERE id=3")
        con.commit()
        con.close()
        return d

    def test_additive_migration_ok_and_loss_detected(self):
        td = Path(tempfile.mkdtemp(prefix="migt_"))
        self.addCleanup(shutil.rmtree, td, True)
        old = self._mk(td / "o", False)
        self.assertTrue(chk.compare_migration(old, self._mk(td / "n", True))["ok"])
        r = chk.compare_migration(old, self._mk(td / "n2", True, drop_row=True))
        self.assertFalse(r["ok"])
        self.assertEqual(r["tables"]["trips"]["missing"], 1)


@unittest.skipUnless(LINUX, "laboratorio exige Linux/WSL (kill -STOP real)")
class LabTests(unittest.TestCase):
    def test_lab_positive_and_negative(self):
        import legacy_snapshot_lab as lab
        pos = lab.run_positive(6, 0)
        self.assertEqual(pos["approved"], 6, pos["failures"])
        neg = lab.run_negative(0)
        for k, v in neg.items():
            if k.startswith(("N2", "N3", "N4", "N5", "N6", "N7", "N8", "N9")):
                self.assertTrue(v["rejeitado"] and v["motivo_esperado_presente"], (k, v))
        self.assertGreater(neg["N1_copia_sequencial_sem_stop"]["rejeitadas_pelo_verificador"], 0)
        self.assertTrue(neg["N11_vigia_independente"]["retomou"])
        rs = lab.run_restore()
        self.assertTrue(rs["mantem_linhas"], rs)


if __name__ == "__main__":
    unittest.main()
