"""V3-02: gate por estágios e verificação do backup no PC (WAL, hash, manifesto, original intacto)."""
import hashlib, os, shutil, sqlite3, sys, tempfile, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "tools"))
import prepare_check as pc  # noqa: E402

TRANSPORT = "aa=prepared;usb=released;audio=released;obd=released"
LEGACY_LINE = "aa=prepared;hold=on;session=ended;usb=released;audio=released;ms=410;obd=released"


def make_live(d):
    """Banco WAL com autocheckpoint desligado: linhas ficam SÓ no -wal. Devolve a conexão viva (escritor aberto)."""
    db = os.path.join(d, "mytrips.db")
    c = sqlite3.connect(db)
    c.execute("PRAGMA journal_mode=WAL")
    c.execute("PRAGMA wal_autocheckpoint=0")
    c.execute("CREATE TABLE trips (id TEXT PRIMARY KEY, closed INTEGER)")
    c.execute("CREATE TABLE trip_segments (trip_id TEXT, idx INTEGER)")
    c.commit()
    c.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    for i, cl in (("t1", 1), ("t2", 1), ("t3", 0)):
        c.execute("INSERT INTO trips VALUES (?,?)", (i, cl)); c.commit()
    c.execute("INSERT INTO trip_segments VALUES ('t1',0)"); c.commit()
    return c, db


def fields_for(path, name="b.db"):
    c = sqlite3.connect(path)
    ids = [r[0] for r in c.execute("select id from trips")]
    closed = c.execute("select count(*) from trips where closed=1").fetchone()[0]
    segs = c.execute("select count(*) from trip_segments").fetchone()[0]
    c.close()
    return {"trip_backup": "ok", "trip_integrity": "ok", "trip_queue": "drained", "trip_coherent": "true", "trip_file": name,
            "trip_sha256": pc._sha(path), "trip_n": str(len(ids)), "trip_closed": str(closed), "trip_open": str(len(ids) - closed),
            "trip_segs": str(segs), "trip_ids_sha256": pc.ids_hash(ids)}


def write_manifest(d, name, f):
    Path(d, name + ".manifest").write_text("".join("%s=%s\n" % kv for kv in f.items()), encoding="utf-8")


def line(f):
    return TRANSPORT + ";" + ";".join("%s=%s" % kv for kv in f.items())


class Gate(unittest.TestCase):
    def setUp(self):
        self.td = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.td, True)

    def native(self):
        src = tempfile.mkdtemp(dir=self.td)
        c, db = make_live(src)
        bk = tempfile.mkdtemp(dir=self.td)
        # snapshot "limpo" do app nativo: checkpoint antes da cópia
        c.execute("PRAGMA wal_checkpoint(TRUNCATE)"); shutil.copyfile(db, os.path.join(bk, "b.db")); c.close()
        f = fields_for(os.path.join(bk, "b.db")); write_manifest(bk, "b.db", f)
        return bk, f

    def test_legado_sem_trip_e_capacidade_ausente_nunca_liberado(self):
        for vc in (27, 28):
            st = pc.gate(LEGACY_LINE, vc)
            self.assertTrue(st["transporte_liberado"]); self.assertTrue(st["capacidade_ausente"])
            self.assertFalse(st["backup_confirmado"]); self.assertFalse(st["instalacao_liberada"]); self.assertEqual(st["exit"], 1)

    def test_versao_desconhecida_sem_trip_nao_e_capacidade_ausente_nem_liberada(self):
        for vc in (None, 29, 99):
            st = pc.gate(LEGACY_LINE, vc)
            self.assertFalse(st["capacidade_ausente"]); self.assertFalse(st["instalacao_liberada"])

    def test_trip_parcial_em_versao_legada_aplica_ramo_nativo_estrito(self):
        st = pc.gate(LEGACY_LINE + ";trip_backup=ok", 27)
        self.assertFalse(st["capacidade_ausente"]); self.assertFalse(st["instalacao_liberada"])

    def test_nativo_completo_verificado_libera(self):
        bk, f = self.native()
        st = pc.gate(line(f), 29, bk)
        self.assertEqual((st["transporte_liberado"], st["backup_confirmado"], st["instalacao_liberada"], st["exit"]), (True, True, True, 0), st)

    def test_trip_backup_ok_sem_arquivo_no_pc_nao_libera(self):
        _, f = self.native()
        st = pc.gate(line(f), 29, None)
        self.assertFalse(st["backup_confirmado"]); self.assertFalse(st["instalacao_liberada"])
        st = pc.gate(line(f), 29, os.path.join(self.td, "vazio"))
        self.assertFalse(st["instalacao_liberada"])

    def test_sucesso_parcial_transporte_sem_backup_nao_libera(self):
        bk, f = self.native()
        bad = line(f).replace("obd=released", "obd=timeout(liberando)")
        st = pc.gate(bad, 29, bk)
        self.assertTrue(st["backup_confirmado"]); self.assertFalse(st["transporte_liberado"]); self.assertFalse(st["instalacao_liberada"])

    def test_hash_divergente_e_ids_divergentes(self):
        bk, f = self.native()
        with open(os.path.join(bk, "b.db"), "ab") as fh: fh.write(b"\0")
        self.assertFalse(pc.gate(line(f), 29, bk)["backup_confirmado"])
        bk, f = self.native()
        g = dict(f, trip_ids_sha256="0" * 64); write_manifest(bk, "b.db", g)
        st = pc.gate(line(g), 29, bk)
        self.assertFalse(st["backup_confirmado"]); self.assertTrue(any("trip_ids_sha256" in m for m in st["motivos"]))

    def test_manifesto_ausente_ou_diferente(self):
        bk, f = self.native()
        os.remove(os.path.join(bk, "b.db.manifest"))
        self.assertFalse(pc.gate(line(f), 29, bk)["backup_confirmado"])
        write_manifest(bk, "b.db", dict(f, trip_n="99"))
        self.assertFalse(pc.gate(line(f), 29, bk)["backup_confirmado"])

    def test_timeout_e_ilegivel_tem_codigos_proprios(self):
        self.assertEqual(pc.gate("", 29, None, timed_out=True)["exit"], 4)
        self.assertEqual(pc.gate("lixo", 29)["exit"], 3)

    def test_original_nao_e_modificado_e_wal_so_e_visto_na_copia(self):
        src = os.path.join(self.td, "s"); os.mkdir(src)
        c, db = make_live(src)                       # escritor VIVO, 3 viagens só no -wal
        self.assertGreater(os.path.getsize(db + "-wal"), 0)
        bk = os.path.join(self.td, "bk"); os.mkdir(bk)
        for suf in ("", "-wal"): shutil.copyfile(db + suf, os.path.join(bk, "b.db" + suf))
        c.close()
        only_db = os.path.join(self.td, "so_db.db"); shutil.copyfile(os.path.join(bk, "b.db"), only_db)
        con = sqlite3.connect(only_db); n_db = con.execute("select count(*) from trips").fetchone()[0]; con.close()
        self.assertEqual(n_db, 0)                    # copiar só o .db perde os commits
        ref = {"trip_backup": "ok", "trip_integrity": "ok", "trip_queue": "drained", "trip_coherent": "true", "trip_file": "b.db",
               "trip_sha256": pc._sha(os.path.join(bk, "b.db")), "trip_n": "3", "trip_closed": "2", "trip_open": "1", "trip_segs": "1",
               "trip_ids_sha256": pc.ids_hash(["t1", "t2", "t3"])}
        write_manifest(bk, "b.db", ref)
        before = {n: hashlib.sha256(Path(bk, n).read_bytes()).hexdigest() for n in os.listdir(bk)}
        ok, why = pc.verify_backup(bk, ref)
        self.assertTrue(ok, why)                     # com -wal ao lado, o verificador enxerga as 3 viagens
        after = {n: hashlib.sha256(Path(bk, n).read_bytes()).hexdigest() for n in os.listdir(bk)}
        self.assertEqual(before, after)              # original intacto (verificação em cópia)
        self.assertEqual(sorted(os.listdir(bk)), ["b.db", "b.db-wal", "b.db.manifest"])

    def test_cli_gate_timeout_e_json(self):
        import contextlib, io
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code = pc.main(["gate", "--version-code", "27", "--timed-out", "--json"])
        self.assertEqual(code, 4)


if __name__ == "__main__":
    unittest.main()
