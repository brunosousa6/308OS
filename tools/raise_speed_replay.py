#!/usr/bin/env python3
"""Replay offline do candidato de velocidade Raise 0x7D contra o OBD 010D do mesmo logcat.

Uso: python tools/raise_speed_replay.py <logcat> [--delay 0.5] [--tol 0.5] [--table]

Le linhas `Can`/`CAN` com o quadro FD 08 7D 03 LL HH xx xx CS (km/h = (HH<<8|LL)/100, checksum = soma(len..payload)&0xFF)
e respostas `010D DATA ... '410Dxx'` da tag 308os.obdraw. Pareia cada 0x7D com a amostra OBD mais proxima de
(t_can + delay), dentro de +-tol s, com reuso da amostra OBD (010D e mais lento que o 0x7D: pares nao independentes). Evidencia OFFLINE (log de campo ja gravado); nao
confirma o significado do quadro.
"""
import re
import sys
from datetime import datetime

STAMP = re.compile(r"^(\d{2}-\d{2})\s+(\d{2}:\d{2}:\d{2}\.\d{3})\s")
CAN = re.compile(r"D/Can\s*\(|D/CAN\s*\(")
FRAME = re.compile(r"distribution--\d+------(FD087D03[0-9A-Fa-f]{10})\s*$")
OBD = re.compile(r"308os\.obdraw.*?\b010D DATA\b.*?'410D([0-9A-Fa-f]{2})")


def ts(line):
    m = STAMP.match(line)
    if not m:
        return None
    d = datetime.strptime("2000-" + m.group(1) + " " + m.group(2), "%Y-%m-%d %H:%M:%S.%f")
    return d.timestamp()


def parse_frame(hex_):
    b = bytes.fromhex(hex_)
    if len(b) != 9 or b[0] != 0xFD or b[1] != 8 or b[2] != 0x7D or b[3] != 0x03:
        return None
    if sum(b[1:-1]) & 0xFF != b[-1]:
        return None
    return (b[5] << 8 | b[4]) / 100.0


def extract(lines):
    can, obd = [], []
    for ln in lines:
        t = ts(ln)
        if t is None:
            continue
        if CAN.search(ln):
            m = FRAME.search(ln)
            if m:
                v = parse_frame(m.group(1).upper())
                if v is not None:
                    can.append((t, v))
            continue
        m = OBD.search(ln)
        if m:
            obd.append((t, float(int(m.group(1), 16))))
    return can, obd


def pair(can, obd, delay=0.5, tol=0.5):
    """Cada 0x7D com a amostra OBD mais proxima de t_can+delay (|dt|<=tol). A amostra OBD PODE repetir (o 010D e mais lento que o 0x7D)."""
    out = []
    for t, v in can:
        best = None
        for to, vo in obd:
            d = abs(to - (t + delay))
            if d <= tol and (best is None or d < best[0]):
                best = (d, to, vo)
        if best:
            out.append((t, v, best[1], best[2]))
    return out


def summary(pairs):
    n = len(pairs)
    if not n:
        return {"n": 0}
    d = [c - o for _, c, _, o in pairs]
    return {"n": n, "delta_medio": sum(d) / n, "absdelta_medio": sum(abs(x) for x in d) / n, "absdelta_max": max(abs(x) for x in d)}


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    delay = float(argv[argv.index("--delay") + 1]) if "--delay" in argv else 0.5
    tol = float(argv[argv.index("--tol") + 1]) if "--tol" in argv else 0.5
    with open(argv[1], encoding="utf-8", errors="replace") as f:
        can, obd = extract(f)
    pairs = pair(can, obd, delay, tol)
    s = summary(pairs)
    print("quadros 0x7D validos: %d | respostas OBD 010D: %d | delay=%.2fs tol=%.2fs" % (len(can), len(obd), delay, tol))
    if "--table" in argv:
        print("t_can      can_kmh  obd_kmh  delta")
        for t, c, to, o in pairs:
            print("%s  %7.2f  %7.0f  %+6.2f" % (datetime.fromtimestamp(t).strftime("%H:%M:%S.%f")[:-3], c, o, c - o))
    if s["n"]:
        print("pares n=%d | delta medio (CAN-OBD)=%+.2f km/h | |delta| medio=%.2f | |delta| max=%.2f"
              % (s["n"], s["delta_medio"], s["absdelta_medio"], s["absdelta_max"]))
    else:
        print("pares n=0")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
