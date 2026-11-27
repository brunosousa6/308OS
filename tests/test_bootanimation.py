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


def rgba_png(w: int, h: int, px) -> bytes:
    """PNG RGBA 8 bits (para o teste). px(x, y) -> (r, g, b, a)."""
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            raw += bytes(px(x, y))

    def chunk(tag: bytes, data: bytes) -> bytes:
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(raw))) + chunk(b"IEND", b""))


class BootAnimationLogoTest(unittest.TestCase):
    def test_logo_png_gera_zip_valido_e_muda_os_quadros(self):
        with tempfile.TemporaryDirectory() as td:
            td = Path(td)
            logo = td / "logo.png"
            # placeholder generico (circulo + fundo transparente): nao imita nenhuma marca
            logo.write_bytes(rgba_png(40, 40, lambda x, y: (255, 140, 0, 255) if (x - 20) ** 2 + (y - 20) ** 2 < 300 else (0, 0, 0, 0)))
            w, h, rows = gb.read_png(logo)
            self.assertEqual((w, h, len(rows), len(rows[0])), (40, 40, 40, 160))
            self.assertEqual(rows[20][20 * 4:20 * 4 + 4], bytes((255, 140, 0, 255)))
            self.assertEqual(rows[0][3], 0)                                   # canto transparente
            with_logo = gb.generate(td / "a", 320, 200, 24, 2, logo)
            without = gb.generate(td / "b", 320, 200, 24, 2)
            with zipfile.ZipFile(with_logo) as z1, zipfile.ZipFile(without) as z2:
                self.assertIsNone(z1.testzip())
                for i in z1.infolist():
                    self.assertEqual(i.compress_type, zipfile.ZIP_STORED)
                self.assertEqual(z1.namelist(), z2.namelist())
                self.assertNotEqual(z1.read("part0/00001.png"), z2.read("part0/00001.png"))
                self.assertEqual(png_info(z1.read("part1/00000.png"))[:2], (320, 200))

    def test_png_invalido_e_recusado(self):
        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "x.png"
            bad.write_bytes(b"nao e png")
            with self.assertRaises(ValueError):
                gb.read_png(bad)


if __name__ == "__main__":
    unittest.main()
