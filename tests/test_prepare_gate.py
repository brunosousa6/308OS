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
            "trip_sha256": pc._sha(path), "trip_bytes": str(os.path.getsize(path)),
            "trip_content_sha256": hashlib.sha256(b"fixture").hexdigest(),
            "trip_n": str(len(ids)), "trip_closed": str(closed), "trip_open": str(len(ids) - closed),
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
            bk, _ = self.native()
            self.assertEqual(pc.gate(LEGACY_LINE, vc, bk), st)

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

    def test_identidade_incompativel_com_resposta_de_outra_versao(self):
        bk, f = self.native()
        for vc in (None, 26, 27, 28):
            with self.subTest(vc=vc):
                st = pc.gate(line(f), vc, bk)
                self.assertTrue(st["transporte_liberado"])
                self.assertFalse(st["instalacao_liberada"])
                self.assertEqual(st["exit"], 1)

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
        replay = Path(self.td, "replay.db")
        shutil.copyfile(Path(bk, "b.db"), replay)
        shutil.copyfile(Path(bk, "b.db-wal"), str(replay) + "-wal")
        con = sqlite3.connect(replay)
        try:
            self.assertEqual(con.execute("select count(*) from trips").fetchone()[0], 3)
            self.assertEqual(con.execute("PRAGMA integrity_check").fetchone()[0], "ok")
        finally:
            con.close()
        ok, why = pc.verify_backup(bk, ref)
        self.assertFalse(ok)
        self.assertIn("sidecar", why[0])
        after = {n: hashlib.sha256(Path(bk, n).read_bytes()).hexdigest() for n in os.listdir(bk)}
        self.assertEqual(before, after)              # original intacto (verificação em cópia)
        self.assertEqual(sorted(os.listdir(bk)), ["b.db", "b.db-wal", "b.db.manifest"])

    def test_snapshot_transacional_com_escritor_ativo_e_retorno_em_outra_base(self):
        writer, path = make_live(self.td)
        reader = sqlite3.connect(path)
        saved = sqlite3.connect(os.path.join(self.td, "snapshot.db"))
        self.addCleanup(writer.close)
        self.addCleanup(reader.close)
        self.addCleanup(saved.close)
        reader.execute("BEGIN")
        ids = "SELECT id FROM trips ORDER BY id"
        expected = reader.execute(ids).fetchall()     # fixa a visão do leitor
        wal = path + "-wal"
        before = pc._sha(wal)
        writer.execute("INSERT INTO trips VALUES ('t4', 1)")
        writer.commit()
        self.assertNotEqual(before, pc._sha(wal))
        reader.backup(saved)
        self.assertEqual(saved.execute(ids).fetchall(), expected)
        self.assertEqual(len(expected), 3)
        self.assertEqual(saved.execute("PRAGMA integrity_check").fetchone(), ("ok",))
        self.assertEqual(len(writer.execute(ids).fetchall()), 4)
        restored = sqlite3.connect(os.path.join(self.td, "restaurado.db"))
        self.addCleanup(restored.close)
        saved.backup(restored)
        restored.execute("DELETE FROM trips")
        restored.rollback()
        self.assertEqual(restored.execute(ids).fetchall(), expected)
        self.assertEqual(restored.execute("SELECT * FROM trip_segments").fetchall(), [("t1", 0)])

    def test_checkpoint_entre_copias_pode_gerar_base_integra_sem_viagens(self):
        writer, db = make_live(self.td)
        self.addCleanup(writer.close)
        mixed = os.path.join(self.td, "misto.db")
        before = pc._sha(db)
        shutil.copyfile(db, mixed)
        self.assertEqual(writer.execute("PRAGMA wal_checkpoint(TRUNCATE)").fetchone(), (0, 0, 0))
        writer.execute("INSERT INTO trip_segments VALUES ('t2',0)")
        writer.commit()
        shutil.copyfile(db + "-wal", mixed + "-wal")
        self.assertNotEqual(before, pc._sha(db))
        replay = sqlite3.connect(mixed)
        self.addCleanup(replay.close)
        self.assertEqual(replay.execute("PRAGMA integrity_check").fetchone(), ("ok",))
        self.assertEqual(replay.execute("SELECT id FROM trips").fetchall(), [])
        self.assertEqual(replay.execute("SELECT trip_id FROM trip_segments ORDER BY trip_id").fetchall(), [("t1",), ("t2",)])
        self.assertEqual(writer.execute("SELECT COUNT(*) FROM trips").fetchone(), (3,))
        self.assertFalse(pc.gate(LEGACY_LINE, 27, self.td)["instalacao_liberada"])

    def test_transferencia_truncada_ou_vazia(self):
        for length in (0, 128):
            with self.subTest(length=length):
                bk, f = self.native()
                with open(os.path.join(bk, "b.db"), "r+b") as out:
                    out.truncate(length)
                self.assertFalse(pc.gate(line(f), 29, bk)["backup_confirmado"])

    def test_transferencia_parcial_com_arquivos_finais_de_tentativa_anterior(self):
        bk, f = self.native()
        for partial in ("b.db.part", "b.db.manifest.part"):
            with self.subTest(partial=partial):
                path = Path(bk, partial)
                path.write_bytes(b"interrompido")
                st = pc.gate(line(f), 29, bk)
                self.assertFalse(st["backup_confirmado"])
                self.assertIn(".part", st["motivos"][0])
                path.unlink()
        self.assertTrue(pc.gate(line(f), 29, bk)["instalacao_liberada"])

    def test_base_vazia_integra_com_historico_esperado(self):
        bk, f = self.native()
        path = os.path.join(bk, "b.db")
        c = sqlite3.connect(path)
        c.execute("DELETE FROM trip_segments")
        c.execute("DELETE FROM trips")
        c.commit()
        self.assertEqual(c.execute("PRAGMA integrity_check").fetchone(), ("ok",))
        c.close()
        # Isola a checagem das contagens: o SHA do arquivo recebido também está no manifesto.
        f.update(trip_sha256=pc._sha(path), trip_bytes=str(os.path.getsize(path)))
        write_manifest(bk, "b.db", f)
        st = pc.gate(line(f), 29, bk)
        self.assertEqual(st["exit"], 1)
        self.assertTrue(any("trip_n resposta=3 cópia=0" in reason for reason in st["motivos"]))

    def test_integridade_corrompida_com_sha_e_contagens_corretos(self):
        bk, f = self.native()
        path = os.path.join(bk, "b.db")
        c = sqlite3.connect(path)
        c.execute("CREATE INDEX por_estado ON trips(closed)")
        c.execute("PRAGMA writable_schema=ON")
        c.execute("UPDATE sqlite_schema SET sql='CREATE INDEX por_estado ON trips(id)' WHERE name='por_estado'")
        c.commit()
        c.close()
        f.update(trip_sha256=pc._sha(path), trip_bytes=str(os.path.getsize(path)))
        write_manifest(bk, "b.db", f)
        st = pc.gate(line(f), 29, bk)
        self.assertEqual(st["exit"], 1)
        self.assertTrue(any("integrity_check=" in msg for msg in st["motivos"]), st)

    def test_manifesto_diverge_da_fila_e_conteudo(self):
        bk, f = self.native()
        for key, value in (("trip_queue", "pending"), ("trip_content_sha256", "0" * 64), ("trip_file", "antigo.db")):
            with self.subTest(key=key):
                write_manifest(bk, "b.db", dict(f, **{key: value}))
                self.assertFalse(pc.gate(line(f), 29, bk)["instalacao_liberada"])

    def test_manifesto_de_outra_exportacao_com_mesmo_sha(self):
        bk, f = self.native()
        f.update(trip_created_ms="1", trip_dir="/lab/backup")
        write_manifest(bk, "b.db", dict(f, trip_created_ms="2"))
        st = pc.gate(line(f), 29, bk)
        self.assertFalse(st["backup_confirmado"])
        self.assertIn("manifesto != resposta em trip_created_ms", st["motivos"])

    def test_nome_do_export_e_estritamente_local_em_qualquer_so(self):
        for name in ("../b.db", "folder\\b.db", "C:b.db", "b.db:stream", "b.db "):
            with self.subTest(name=name):
                self.assertEqual(pc.verify_backup(self.td, {"trip_file": name}),
                                 (False, ["trip_file ausente/inválido"]))

    def test_wal_de_outra_captura_preserva_contagens_mas_altera_trecho(self):
        bk, f = self.native()
        path = Path(bk, "b.db")
        other = Path(self.td, "outro.db")
        shutil.copyfile(path, other)
        c = sqlite3.connect(other)
        try:
            c.execute("PRAGMA journal_mode=WAL")
            c.execute("UPDATE trip_segments SET idx=64")
            c.commit()
            shutil.copyfile(str(other) + "-wal", str(path) + "-wal")
        finally:
            c.close()
        self.assertEqual(pc._sha(path), f["trip_sha256"])
        st = pc.gate(line(f), 29, bk)
        self.assertFalse(st["instalacao_liberada"])
        self.assertIn("sidecar", st["motivos"][0])

    def test_cli_gate_timeout_e_json(self):
        import contextlib, io, json
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code = pc.main(["gate", "--version-code", "27", "--timed-out", "--json"])
        self.assertEqual(code, 4)
        st = json.loads(buf.getvalue())
        self.assertFalse(st["transporte_liberado"])
        self.assertIn("timeout do PREPARE", st["motivos"][0])
        bk, f = self.native()
        response = Path(self.td, "prepare.txt")
        response.write_text(line(f), encoding="utf-8-sig")
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code = pc.main(["gate", str(response), "--version-code", "29", "--backup-dir", bk, "--pull-timed-out", "--json"])
        self.assertEqual(code, 4)
        st = json.loads(buf.getvalue())
        self.assertTrue(st["transporte_liberado"])
        self.assertFalse(st["backup_confirmado"])
        self.assertFalse(st["instalacao_liberada"])
        self.assertIn("timeout do pull", st["motivos"][0])


if __name__ == "__main__":
    unittest.main()
