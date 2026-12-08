import struct, sys, unittest, zlib
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import ui_probe_run as u  # noqa: E402
import avd_adb  # noqa: E402


def png(w, h, rgb):
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + bytes(rgb) * w for _ in range(h))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


class UiProbeTests(unittest.TestCase):
    def test_parse_ok(self):
        self.assertTrue(u.parse_instrument("INSTRUMENTATION_STATUS_CODE\nV4VISUAL fails=0\nPASS  x\nOK (1 test)")["ok"])

    def test_parse_fail(self):
        r = u.parse_instrument("V4VISUAL fails=1\nFAIL  java.lang.X")
        self.assertFalse(r["ok"])
        self.assertEqual(r["fails"], 1)

    def test_black_rejected(self):
        ok, why, _ = u.validate_png(png(1024, 600, (0, 0, 0)))
        self.assertFalse(ok)
        self.assertIn("preta", why)

    def test_good_and_size(self):
        self.assertTrue(u.validate_png(png(1024, 600, (30, 40, 50)))[0])
        ok, why, _ = u.validate_png(png(800, 600, (30, 40, 50)))
        self.assertFalse(ok)
        self.assertIn("800x600", why)

    def test_garbage(self):
        self.assertFalse(u.validate_png(b"xx")[0])

    def test_serial_guard(self):
        with mock.patch.object(avd_adb, "devices", return_value=["emulator-5554", "192.168.0.5:5555"]):
            with self.assertRaises(SystemExit):
                avd_adb.guard()
        with mock.patch.object(avd_adb, "devices", return_value=["emulator-5554"]):
            avd_adb.guard()
        self.assertEqual(avd_adb.cmd("shell", "ls")[1:3], ["-s", "emulator-5554"])
        with self.assertRaises(ValueError):
            avd_adb.cmd("connect")


if __name__ == "__main__":
    unittest.main()
