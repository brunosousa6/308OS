#!/usr/bin/env python3
"""Gera a bootanimation do 308 OS (fonte; NAO instala nada na central).

Saida (pasta ignorada pelo Git: assets/bootanimation/build/):
  build/frames/desc.txt, build/frames/part0/NNNNN.png, build/frames/part1/NNNNN.png
  build/bootanimation.zip   (metodo STORE, sem compressao - requisito do Android)

Somente stdlib (zlib + struct + zipfile). Uso:
  python tools/gen_bootanimation.py [--out DIR] [--width 1024] [--height 600] [--fps 24] [--frames 24] [--logo logo.png]

--logo: PNG LOCAL (8 bits; cinza, RGB, RGBA ou paleta; sem entrelacamento) desenhado acima do texto, com fade-in.
O logo e marca registrada: NAO versionar nem baixar da internet (assets/bootanimation/build/ e ignorado pelo Git).
Instalar o bootanimation.zip na central exige escrever em /system ou /oem: so via ROM futura (ROM_BUILD_PLAN.md).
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


def read_png(path: Path):
    """Decodifica um PNG nao entrelacado de 8 bits (stdlib). Devolve (w, h, linhas RGBA: lista de bytes w*4)."""
    data = Path(path).read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("nao e PNG")
    pos, idat, plte, trns, hdr = 8, b"", None, None, None
    while pos + 8 <= len(data):
        n, tag = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if tag == b"IHDR":
            hdr = struct.unpack(">IIBBBBB", body)
        elif tag == b"PLTE":
            plte = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break
    if hdr is None:
        raise ValueError("PNG sem IHDR")
    w, h, depth, ctype, _comp, _filt, interlace = hdr
    if depth != 8 or interlace != 0 or ctype not in (0, 2, 3, 4, 6):
        raise ValueError("PNG nao suportado (use 8 bits, sem entrelacamento; cinza/RGB/RGBA/paleta)")
    bpp = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    raw = zlib.decompress(idat)
    stride = w * bpp
    prev = bytearray(stride)
    rows = []
    for y in range(h):
        f = raw[y * (stride + 1)]
        cur = bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a = cur[i - bpp] if i >= bpp else 0
            b = prev[i]
            c = prev[i - bpp] if i >= bpp else 0
            if f == 1:
                cur[i] = (cur[i] + a) & 255
            elif f == 2:
                cur[i] = (cur[i] + b) & 255
            elif f == 3:
                cur[i] = (cur[i] + ((a + b) >> 1)) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                cur[i] = (cur[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        prev = cur
        out = bytearray(w * 4)
        for x in range(w):
            if ctype == 6:
                out[x * 4:x * 4 + 4] = cur[x * 4:x * 4 + 4]
            elif ctype == 2:
                out[x * 4:x * 4 + 4] = bytes(cur[x * 3:x * 3 + 3]) + b"\xff"
            elif ctype == 0:
                out[x * 4:x * 4 + 4] = bytes((cur[x],) * 3) + b"\xff"
            elif ctype == 4:
                out[x * 4:x * 4 + 4] = bytes((cur[x * 2],) * 3) + bytes((cur[x * 2 + 1],))
            else:
                i = cur[x]
                a = trns[i] if trns and i < len(trns) else 255
                out[x * 4:x * 4 + 4] = bytes(plte[i * 3:i * 3 + 3]) + bytes((a,))
        rows.append(bytes(out))
    return w, h, rows


def scale_rgba(rows, w: int, h: int, tw: int, th: int):
    """Vizinho mais proximo (suficiente para um logo pequeno)."""
    return [b"".join(rows[y * h // th][(x * w // tw) * 4:(x * w // tw) * 4 + 4] for x in range(tw)) for y in range(th)]


def _glyph_lines() -> list[str]:
    """Linhas de bits do texto inteiro (7 linhas), com 1 coluna entre letras."""
    lines = [""] * 7
    for i, ch in enumerate(TEXT):
        g = FONT[ch]
        for y in range(7):
            lines[y] += g[y] + ("0" if i < len(TEXT) - 1 else "")
    return lines


class Renderer:
    def __init__(self, width: int, height: int, logo=None):
        self.w, self.h = width, height
        lines = _glyph_lines()
        cols = len(lines[0])
        self.cell = max(1, min(width * 6 // 10 // cols, height // 3 // 7))
        self.logo_w, self.logo_h = cols * self.cell, 7 * self.cell
        self.x0 = (width - self.logo_w) // 2
        self.y0 = (height - self.logo_h) // 2 - height // 12
        self.logo = None
        if logo is not None:                       # logo local acima do texto: bloco logo + texto fica centrado
            lw0, lh0, lrows = logo
            self.lh = height // 4
            self.lw = max(1, lw0 * self.lh // lh0)
            self.logo = scale_rgba(lrows, lw0, lh0, self.lw, self.lh)
            self.lx0 = (width - self.lw) // 2
            gap = max(6, height // 24)
            self.ly0 = max(0, (height - (self.lh + gap + self.logo_h)) // 2 - height // 14)
            self.y0 = self.ly0 + self.lh + gap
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

    def _logo_row(self, i: int, level: float) -> bytes:
        row = bytearray(self.bg_row)
        px = self.logo[i]
        for k in range(self.lw):
            a = px[k * 4 + 3] * level / 255
            if a > 0:
                o = (self.lx0 + k) * 3
                for ch in range(3):
                    row[o + ch] = int(row[o + ch] + (px[k * 4 + ch] - row[o + ch]) * a)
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
                if self.logo is not None and self.ly0 <= y < self.ly0 + self.lh:
                    yield self._logo_row(y - self.ly0, level)
                elif self.y0 <= y < self.y0 + self.logo_h:
                    yield glyph_rows[(y - self.y0) // self.cell]
                elif bar_row is not None and self.bar_y <= y < self.bar_y + self.bar_h:
                    yield bar_row
                else:
                    yield self.bg_row
        return png_bytes(self.w, self.h, rows())


def generate(out: Path, width: int = 1024, height: int = 600, fps: int = 24, frames: int = 24, logo: Path | None = None) -> Path:
    if not 20 <= fps <= 25:
        raise ValueError("fps deve ficar entre 20 e 25")
    if not 1 <= frames <= MAX_FRAMES:
        raise ValueError(f"frames por parte deve ficar entre 1 e {MAX_FRAMES}")
    out = Path(out)
    fdir = out / "frames"
    (fdir / "part0").mkdir(parents=True, exist_ok=True)
    (fdir / "part1").mkdir(parents=True, exist_ok=True)
    (fdir / "desc.txt").write_text(desc_text(width, height, fps), encoding="ascii", newline="\n")
    r = Renderer(width, height, read_png(logo) if logo else None)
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
    ap.add_argument("--logo", type=Path, default=None, help="PNG local (nao versionado) desenhado acima do texto")
    a = ap.parse_args()
    z = generate(a.out, a.width, a.height, a.fps, a.frames, a.logo)
    print(f"gerado: {z} ({z.stat().st_size} bytes) - NAO instalar nesta fase (requer escrita em /system ou /oem)")


if __name__ == "__main__":
    main()
