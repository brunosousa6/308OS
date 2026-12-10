#!/usr/bin/env python3
"""R2 agente H: monta lado a lado V2 x Classico (mesma fixture) e folha de contato dos 4 estados ECO + vazio/sem ref/marcha lenta/stale a partir das PNG reais do AVD."""
import sys
from pathlib import Path
from PIL import Image, ImageDraw

out = Path(sys.argv[1] if len(sys.argv) > 1 else "diagnostics/avd_r2_fixtures")


def load(n):
    p = out / (n + ".png")
    if not p.exists():
        raise SystemExit("falta " + p)
    im = Image.open(p).convert("RGB")
    if im.size != (1024, 600):
        raise SystemExit("%s nao e 1024x600: %s" % (p, im.size))
    return im


def sheet(names, labels, cols, dest):
    rows = (len(names) + cols - 1) // cols
    w, h, lab = 1024, 600, 28
    img = Image.new("RGB", (cols * w + (cols + 1) * 8, rows * (h + lab) + (rows + 1) * 8), (20, 20, 20))
    d = ImageDraw.Draw(img)
    for i, (n, t) in enumerate(zip(names, labels)):
        x, y = 8 + (i % cols) * (w + 8), 8 + (i // cols) * (h + lab + 8)
        d.text((x + 4, y + 8), t, fill=(255, 255, 255))
        img.paste(load(n), (x, y + lab))
    img.save(out / dest)
    print("ok", out / dest, img.size)


sheet(["R2-02-home-classico-noite-cheia", "R2-01-home-v2-noite-cheia"], ["CLASSICO (mesma fixture SIMULADA)", "COCKPIT V2 (mesma fixture SIMULADA)"], 2, "14_v2_classico_lado_a_lado.png")
sheet(["R2-05-eco-plus", "R2-06-eco-normal", "R2-07-eco-alto-consumo", "R2-08-eco-sem-referencia", "R2-04-home-v2-vazio", "R2-09-eco-marcha-lenta", "R2-10-eco-stale"],
      ["ECO+", "NORMAL", "ALTO CONSUMO", "SEM REFERENCIA", "VAZIO (sem viagem)", "MARCHA LENTA", "STALE"], 2, "15_eco_estados.png")
