import tempfile
import unittest
from pathlib import Path

from tools import field_timeline as ft

LOG = """12-06 10:00:00.000 D/308os.obdraw( 1): 010C DATA 400ms '41 0C 0B B8\\r\\r>'
12-06 10:00:01.000 D/308os.obdraw( 1): 010D NO DATA 400ms 'NO DATA\\r\\r>'
12-06 10:00:02.000 D/308os.obdraw( 1): 010B NO DATA 400ms 'SEARCHING...\\rNO DATA\\r\\r>'
12-06 10:00:03.000 W/308os.obd( 1): reinit do adaptador #1 (falha real; proximo so apos 30 s)
12-06 10:00:04.000 D/308os.obdraw( 1): 010F TIMEOUT 2000ms ''
12-06 10:00:09.000 D/308os.obdraw( 1): 010C DATA 400ms '41 0C 0B B8\\r\\r>'
12-06 10:00:10.000 D/CAN     ( 2): SourceFile--distribution--1------FD093400670029003D0A
12-06 10:00:11.000 D/CAN     ( 2): SourceFile--distribution--1------FD077D09003C00C9
01-01 08:00:00.000 D/308os.obdraw( 1): 010C DATA 400ms 'x'
12-06 10:00:12.000 D/nwdapp_SettingTableKey( 3): key = key_bt_state,value = 4,result = true
"""


class FieldTimelineTest(unittest.TestCase):
    def setUp(self):
        self.d = Path(tempfile.mkdtemp())
        (self.d / "a.txt").write_text(LOG, encoding="utf-8")
        (self.d / "b.txt").write_text(LOG, encoding="utf-8")  # sobreposição: deduplicada

    def test_parse_classify_dedupe(self):
        rep = ft.parse_files(sorted(self.d.glob("*.txt")))
        tx = [e for e in rep.events if e.kind == "tx"]
        self.assertEqual(len(tx), 5)  # linha 01-01 (antes do NTP) descartada
        self.assertEqual([e.cls for e in tx], ["DATA", "NO_DATA", "SEARCHING", "TIMEOUT", "DATA"])
        self.assertEqual(sum(e.kind == "reinit" for e in rep.events), 1)
        self.assertEqual(sum(e.kind == "call" for e in rep.events), 1)

    def test_blocks_and_fixtures(self):
        rep = ft.parse_files(sorted(self.d.glob("*.txt")))
        bl = ft.blocks(rep.events)
        self.assertEqual(len(bl), 1)
        out = self.d / "fx.txt"
        self.assertEqual(ft.write_fixtures(rep, out), 1)  # só FD 0x33-0x35
        self.assertIn("0\tFD093400670029003D0A", out.read_text(encoding="utf-8"))
        self.assertIn("Blocos de perda", ft.summarize(rep))


if __name__ == "__main__":
    unittest.main()
