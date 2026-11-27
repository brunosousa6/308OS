#!/usr/bin/env python3
"""Gera a bootanimation do 308 OS (fonte; NAO instala nada na central).

Saida (pasta ignorada pelo Git: assets/bootanimation/build/):
  build/frames/desc.txt, build/frames/part0/NNNNN.png, build/frames/part1/NNNNN.png
  build/bootanimation.zip   (metodo STORE, sem compressao - requisito do Android)

Somente stdlib (zlib + struct + zipfile). Uso:
  python tools/gen_bootanimation.py [--out DIR] [--width 1024] [--height 600] [--fps 24] [--frames 24]
"""
from __future__ import annotations

import argparse
import math
import struct
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_OUT = ROOT / "assets" / "bootanimation" / "build"
ACCENT = (0x3D, 0x8B, 0xFF)   # accent do tema escuro (Palette.java)
BG = (0x0B, 0x0E, 0x14)
MAX_FRAMES = 30

# Fonte bitmap 5x7 minima para "308 OS" (1 = pixel aceso).
FONT = {
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    " ": ["000"] * 7,
}
TEXT = "308 OS"


def desc_text(width: int, height: int, fps: int) -> str:
    """desc.txt: cabecalho 'W H FPS' e uma linha por parte 'p LOOPS PAUSA PASTA'."""
    return f"{width} {height} {fps}\np 1 0 part0\np 0 0 part1\n"


def png_bytes(width: int, height: int, rows) -> bytes:
    """PNG RGB 8 bits, filtro 0. `rows` = iteravel de bytes(width*3)."""
    raw = bytearray()
    for r in rows:
        raw.append(0)
        raw += r

    def chunk(tag: bytes, data: bytes) -> bytes:
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b""))


def _glyph_lines() -> list[str]:
    """Linhas de bits do texto inteiro (7 linhas), com 1 coluna entre letras."""
    lines = [""] * 7
    for i, ch in enumerate(TEXT):
        g = FONT[ch]
        for y in range(7):
            lines[y] += g[y] + ("0" if i < len(TEXT) - 1 else "")
    return lines


class Renderer:
    def __init__(self, width: int, height: int):
        self.w, self.h = width, height
        lines = _glyph_lines()
        cols = len(lines[0])
        self.cell = max(1, min(width * 6 // 10 // cols, height // 3 // 7))
        self.logo_w, self.logo_h = cols * self.cell, 7 * self.cell
        self.x0 = (width - self.logo_w) // 2
        self.y0 = (height - self.logo_h) // 2 - height // 12
        # mascara (0/255) por linha de pixel-fonte, ja expandida na largura final
        self.masks = []
        for y in range(7):
            m = bytearray(width)
            for x, b in enumerate(lines[y]):
                if b == "1":
                    m[self.x0 + x * self.cell: self.x0 + (x + 1) * self.cell] = b"\xff" * self.cell
            self.masks.append(bytes(m))
        self.bar_y = self.y0 + self.logo_h + max(8, height // 12)
        self.bar_h = max(2, height // 100)
        self.bar_x0, self.bar_w = self.x0, self.logo_w
        self.bg_row = bytes(BG) * width

    def _tinted(self, mask: bytes, level: float) -> bytes:
        """Linha RGB: BG + (ACCENT-BG)*level onde a mascara esta acesa."""
        row = bytearray(self.bg_row)
        for ch in range(3):
            tbl = bytes(int(BG[ch] + (ACCENT[ch] - BG[ch]) * level * v / 255) for v in range(256))
            row[ch::3] = mask.translate(tbl)
        return bytes(row)

    def frame(self, level: float, bar_pos: float | None = None) -> bytes:
        glyph_rows = [self._tinted(m, level) for m in self.masks]
        bar_row = None
        if bar_pos is not None:
            seg = max(8, self.bar_w // 5)
            start = self.bar_x0 + int(bar_pos * (self.bar_w - seg))
            m = bytearray(self.w)
            m[self.bar_x0:self.bar_x0 + self.bar_w] = b"\x30" * self.bar_w   # trilho tenue
            m[start:start + seg] = b"\xff" * seg                              # trecho brilhante
            bar_row = self._tinted(bytes(m), 1.0)

        def rows():
            for y in range(self.h):
                if self.y0 <= y < self.y0 + self.logo_h:
                    yield glyph_rows[(y - self.y0) // self.cell]
                elif bar_row is not None and self.bar_y <= y < self.bar_y + self.bar_h:
                    yield bar_row
                else:
                    yield self.bg_row
        return png_bytes(self.w, self.h, rows())


def generate(out: Path, width: int = 1024, height: int = 600, fps: int = 24, frames: int = 24) -> Path:
    if not 20 <= fps <= 25:
        raise ValueError("fps deve ficar entre 20 e 25")
    if not 1 <= frames <= MAX_FRAMES:
        raise ValueError(f"frames por parte deve ficar entre 1 e {MAX_FRAMES}")
    out = Path(out)
    fdir = out / "frames"
    (fdir / "part0").mkdir(parents=True, exist_ok=True)
    (fdir / "part1").mkdir(parents=True, exist_ok=True)
    (fdir / "desc.txt").write_text(desc_text(width, height, fps), encoding="ascii", newline="\n")
    r = Renderer(width, height)
    for i in range(frames):                       # intro: fade-in (ease-out), logo fixo
        t = (i + 1) / frames
        (fdir / "part0" / f"{i:05d}.png").write_bytes(r.frame(1 - (1 - t) ** 2))
    for i in range(frames):                       # loop: pulso senoidal + barra varrendo
        phase = i / frames
        level = 0.75 + 0.25 * math.cos(2 * math.pi * phase)   # frame N == frame 0: loop continuo
        pos = 0.5 - 0.5 * math.cos(2 * math.pi * phase)
        (fdir / "part1" / f"{i:05d}.png").write_bytes(r.frame(level, pos))
    zpath = out / "bootanimation.zip"
    with zipfile.ZipFile(zpath, "w", compression=zipfile.ZIP_STORED) as z:
        z.write(fdir / "desc.txt", "desc.txt")
        for part in ("part0", "part1"):
            for f in sorted((fdir / part).glob("*.png")):
                z.write(f, f"{part}/{f.name}")
    return zpath


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--out", type=Path, default=DEFAULT_OUT)
    ap.add_argument("--width", type=int, default=1024)
    ap.add_argument("--height", type=int, default=600)
    ap.add_argument("--fps", type=int, default=24)
    ap.add_argument("--frames", type=int, default=24)
    a = ap.parse_args()
    z = generate(a.out, a.width, a.height, a.fps, a.frames)
    print(f"gerado: {z} ({z.stat().st_size} bytes) - NAO instalar nesta fase (requer escrita em /system ou /oem)")


if __name__ == "__main__":
    main()
