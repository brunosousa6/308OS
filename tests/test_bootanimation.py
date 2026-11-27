"""Testes do gerador de bootanimation (stdlib). python -m unittest discover -s tests"""
from __future__ import annotations

import re
import struct
import sys
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))

import gen_bootanimation as gb  # noqa: E402


def png_info(data: bytes):
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    w, h, depth, ctype = struct.unpack(">IIBB", data[16:26])
    return w, h, depth, ctype


class BootAnimationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._td = tempfile.TemporaryDirectory()
        cls.out = Path(cls._td.name)
        cls.zpath = gb.generate(cls.out, 1024, 600, 24, 6)   # poucos frames: teste rapido

    @classmethod
    def tearDownClass(cls):
        cls._td.cleanup()

    def test_zip_is_store(self):
        with zipfile.ZipFile(self.zpath) as z:
            self.assertIsNone(z.testzip())
            for i in z.infolist():
                self.assertEqual(i.compress_type, zipfile.ZIP_STORED, i.filename)

    def test_desc_txt_at_root_and_valid(self):
        with zipfile.ZipFile(self.zpath) as z:
            self.assertIn("desc.txt", z.namelist())
            lines = z.read("desc.txt").decode("ascii").splitlines()
        self.assertEqual(lines[0], "1024 600 24")
        self.assertEqual(lines[1:], ["p 1 0 part0", "p 0 0 part1"])

    def test_reference_desc_matches_generator(self):
        ref = (ROOT / "assets" / "bootanimation" / "desc.txt").read_text(encoding="ascii")
        self.assertEqual(ref, gb.desc_text(1024, 600, 24))

    def test_folders_and_frame_names(self):
        with zipfile.ZipFile(self.zpath) as z:
            names = z.namelist()
        dirs = {n.split("/")[0] for n in names if "/" in n}
        self.assertEqual(dirs, {"part0", "part1"})
        for part in ("part0", "part1"):
            frames = sorted(n for n in names if n.startswith(part + "/"))
            self.assertEqual(frames, [f"{part}/{i:05d}.png" for i in range(6)])

    def test_png_dimensions_and_integrity(self):
        with zipfile.ZipFile(self.zpath) as z:
            for n in z.namelist():
                if not n.endswith(".png"):
                    continue
                data = z.read(n)
                self.assertEqual(png_info(data)[:2], (1024, 600), n)
                self.assertEqual(png_info(data)[2:], (8, 2), n)
                # IDAT descomprime para h * (1 + w*3) bytes
                idat = data[data.index(b"IDAT") + 4: data.rindex(b"IEND") - 8]
                self.assertEqual(len(zlib.decompress(idat)), 600 * (1 + 1024 * 3), n)

    def test_frame_limit_and_fps(self):
        with tempfile.TemporaryDirectory() as td:
            with self.assertRaises(ValueError):
                gb.generate(Path(td), frames=gb.MAX_FRAMES + 1)
            with self.assertRaises(ValueError):
                gb.generate(Path(td), fps=30)
        self.assertLessEqual(24, gb.MAX_FRAMES)  # default do CLI respeita o limite
        self.assertTrue(re.fullmatch(r"\d+ \d+ \d+\np 1 0 part0\np 0 0 part1\n", gb.desc_text(1024, 600, 24)))


if __name__ == "__main__":
    unittest.main()
