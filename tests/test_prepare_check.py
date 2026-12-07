import contextlib, io, json, re, sys, tempfile, unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import prepare_check as pc  # noqa: E402

GOOD = ("aa=prepared;usb=released;audio=released;obd=released;trip_backup=ok;trip_integrity=ok;trip_queue=drained;"
        "trip_coherent=true;trip_dir=/sdcard/x;trip_file=trip.db;trip_sha256=abc123")


def run(text, *flags):
    with tempfile.TemporaryDirectory() as d:
        p = Path(d) / "l.txt"
        p.write_text(text, encoding="utf-8")
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code = pc.main([str(p), *flags])
        return code, buf.getvalue()


class PrepareCheck(unittest.TestCase):
    def test_ok(self):
        self.assertEqual(run(GOOD)[0], 0)

    def test_ordem_inversa_e_campos_extras(self):
        rev = ";".join(reversed(GOOD.split(";"))) + ";novo=1"
        self.assertEqual(run(rev)[0], 0)

    def test_invólucro_am_broadcast(self):
        self.assertEqual(run('Broadcast completed: result=0, data="' + GOOD + '"\n')[0], 0)

    def test_timeout_pending_ou_ausente_nao_confirma(self):
        self.assertEqual(run(GOOD.replace("usb=released", "usb=timeout"))[0], 1)
        self.assertEqual(run(GOOD.replace("trip_queue=drained", "trip_queue=pending"))[0], 1)
        self.assertEqual(run(GOOD.replace("trip_coherent=true;", ""))[0], 1)
        code, out = run(GOOD.replace("obd=released;", ""), "--json")
        j = json.loads(out)
        self.assertEqual((code, j["confirmed"], j["missing"]), (1, False, ["obd=ausente"]))

    def test_primeira_ocorrencia_vence(self):
        self.assertEqual(run(GOOD + ";aa=timeout")[0], 0)
        self.assertEqual(run("aa=timeout;" + GOOD)[0], 1)

    def test_json_traz_trip_campos(self):
        code, out = run(GOOD, "--json")
        j = json.loads(out)
        self.assertEqual((code, j["trip_dir"], j["trip_file"], j["trip_sha256"]), (0, "/sdcard/x", "trip.db", "abc123"))

    def test_ilegivel(self):
        self.assertEqual(run("")[0], 3)
        self.assertEqual(run("lixo sem campos")[0], 3)
        self.assertEqual(pc.main([str(ROOT / "nao_existe.txt")]) if False else run("")[0], 3)
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            self.assertEqual(pc.main([str(ROOT / "nao_existe.txt")]), 3)

    def test_required_igual_ao_fonte_java(self):
        src = ROOT / "android/app/src/main/java/br/os308/shell/vehicle/TripBackup.java"
        if not src.is_file():
            self.skipTest("fonte ausente")
        t = src.read_text(encoding="utf-8")
        blk = t[t.index("REQUIRED = {"):]
        blk = blk[:blk.index("};")]
        self.assertEqual(re.findall(r'\{"(\w+)", "(\w+)"\}', blk), pc.REQUIRED)


if __name__ == "__main__":
    unittest.main()
