#!/usr/bin/env python3
"""C37: leitura da BSI pelo ELM327 no notebook. SO LEITURA (lista fechada da ADR-026).

Carro PARADO, ignicao ligada, motor DESLIGADO, cabo PSA DIAG ja conferido no multimetro.
Uso:  py -m pip install pyserial
      py tools/c37_bsi_leitura.py --port COM5
Enderecos 0x752/0x652 e pedidos: PSA-RE (nunca vistos neste carro).
O log sai em diagnostics/c37/c37_AAAAMMDD_HHMMSS.log (ou em --outdir). Nao coloque no Git.
"""
import argparse, datetime, os, re, sys, time

SETUP = ["ATZ", "ATE0", "ATL0", "ATS1", "ATH0", "ATSP6", "ATCAF1", "ATSH752", "ATCRA652",
         "ATFCSH752", "ATFCSD300000", "ATFCSM1", "ATSTFF"]
ALLOWED = re.compile(r"^(2180|21C9|21C0|35C00000[0-9A-F]{2}11)$")
MAX_TABLE = 0x20


def payload(reply):
    """Remonta a resposta do ELM327 (quadro unico ou varios) em bytes. None se nao for hex."""
    lines = [l.strip() for l in reply.replace("\r", "\n").split("\n") if l.strip()]
    length, parts = None, []
    for l in lines:
        m = re.match(r"^[0-9A-F]:\s*(.*)$", l)
        if m:
            parts.append(m.group(1))
        elif re.match(r"^[0-9A-F]{3}$", l):
            length = int(l, 16)
        elif re.match(r"^([0-9A-F]{2}\s*)+$", l):
            if re.match(r"^7F\s*[0-9A-F]{2}\s*78$", l):
                continue  # "resposta pendente": espera a definitiva
            parts.append(l)
    if not parts:
        return None
    data = bytes.fromhex("".join(parts).replace(" ", ""))
    return data[:length] if length else data


class Elm:
    def __init__(self, ser, log):
        self.ser, self.log = ser, log

    def _send(self, cmd, timeout=8.0):
        self.ser.reset_input_buffer()
        self.ser.write((cmd + "\r").encode("ascii"))
        buf, end = b"", time.time() + timeout
        while b">" not in buf and time.time() < end:
            buf += self.ser.read(64)
        text = buf.decode("ascii", "replace").replace(">", "").strip()
        self.log(">> %s\n%s" % (cmd, text.replace("\r", "\n")))
        return text

    def at(self, cmd):
        return self._send(cmd)

    def bsi(self, cmd):
        if not ALLOWED.match(cmd):
            raise ValueError("pedido fora da lista fechada: " + cmd)
        return payload(self._send(cmd))


def run(elm):
    for c in SETUP:
        r = elm.at(c)
        if c != "ATZ" and "OK" not in r:
            return "o adaptador recusou %s (clone limitado?). Nada foi pedido a BSI." % c
    ident = elm.bsi("2180")
    if not ident or ident[:2] != b"\x61\x80":
        return "a BSI nao respondeu a 21 80. PARE: nao abra sessao; mande o log."
    for n in range(1, MAX_TABLE + 1):
        t = elm.bsi("35C00000%02X11" % n)
        # PSA-RE: repetir n ate o 3o byte da resposta ser FF
        if not t or t[0] != 0x75 or (len(t) > 2 and t[2] == 0xFF):
            break
    elm.bsi("21C9")
    elm.bsi("21C0")
    return "leitura terminada. Mande o log e uma foto do ponteiro de combustivel."


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", required=True)
    ap.add_argument("--baud", type=int, default=38400)
    ap.add_argument("--outdir", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "diagnostics", "c37"))
    a = ap.parse_args()
    import serial
    os.makedirs(a.outdir, exist_ok=True)
    name = os.path.join(os.path.normpath(a.outdir), "c37_%s.log" % datetime.datetime.now().strftime("%Y%m%d_%H%M%S"))
    with serial.Serial(a.port, a.baud, timeout=0.2) as ser, open(name, "w", encoding="utf-8") as f:
        def log(s):
            print(s)
            f.write(s + "\n")
            f.flush()
        elm = Elm(ser, log)
        try:
            log(run(elm))
        finally:
            elm.at("ATZ")  # devolve o adaptador ao padrao
    print("log:", name)


if __name__ == "__main__":
    sys.exit(main())
