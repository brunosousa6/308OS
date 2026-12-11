import os
import sys
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import raise_speed_replay as r  # noqa: E402

FIXTURE = os.path.join(ROOT, "tests", "fixtures", "rom08_speed_excerpt.txt")


class RaiseSpeedReplayTest(unittest.TestCase):
    def test_frame_parser(self):
        self.assertEqual(r.parse_frame("FD087D0324130000BF"), 49.0)
        self.assertIsNone(r.parse_frame("FD087D0324130000BE"))   # checksum errado
        self.assertIsNone(r.parse_frame("FD087D0924130000C5"))   # sub 0x09 recusado

    def test_extract_accepts_Can_and_CAN_tags(self):
        a = "12-10 18:06:34.940 D/Can     ( 7993): x--distribution--443------FD087D0324130000BF"
        b = "12-06 10:54:41.966 D/CAN     ( 7899): SourceFile--distribution--1------FD087D0324130000BF"
        old = "12-06 10:54:41.966 D/CAN     ( 7899): SourceFile--distribution--1------FD077D09003D00CA"
        can, obd = r.extract([a, b, old])
        self.assertEqual([v for _, v in can], [49.0, 49.0])
        self.assertEqual(obd, [])

    def test_fixture_pairs(self):
        with open(FIXTURE, encoding="utf-8") as f:
            can, obd = r.extract(f)
        self.assertGreaterEqual(len(can), 10)
        self.assertGreaterEqual(len(obd), 3)
        s = r.summary(r.pair(can, obd))
        self.assertGreaterEqual(s["n"], 10)
        self.assertLessEqual(s["absdelta_max"], 5.0)
        self.assertLessEqual(s["absdelta_medio"], 2.0)

    def test_fixture_has_no_noise(self):
        with open(FIXTURE, encoding="utf-8") as f:
            lines = f.read().splitlines()
        self.assertLessEqual(len(lines), 40)
        for ln in lines:
            self.assertTrue("D/Can" in ln or "308os.obdraw" in ln, ln)
            self.assertIn("010D" if "obdraw" in ln else "FD087D03", ln)


if __name__ == "__main__":
    unittest.main()
