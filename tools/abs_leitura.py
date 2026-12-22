#!/usr/bin/env python3
"""Leitura dos codigos de falha do ABS pelo ELM327 no notebook (Bluetooth). SO LEITURA, lista fechada.

Carro PARADO, ignicao ligada. O ELM precisa estar pareado no Windows e livre (308 OS com o OBD liberado).
Uso:  python tools/abs_leitura.py --mac AA:BB:CC:DD:EE:FF
Enderecos (PSA-RE 67f7581): ABS 0x6AD/0x68D, BSI 0x752/0x652 (so controle). Nunca vistos neste carro.
17FF00 = ler todos os codigos (arduino-psa-diag). Apagar (14), sessao (10/81) e escrita ficam de fora.
O log sai em diagnostics/abs/ (fora do Git).
"""
import argparse, datetime, os, re, socket, sys, time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from c37_bsi_leitura import Elm, payload

BASE = ["ATZ", "ATE0", "ATL0", "ATS1", "ATH0", "ATSP6", "ATCAF1"]
ABS, BSI = ("6AD", "68D"), ("752", "652")
ALLOWED = {"2180", "17FF00"}
RODAS = {0x5320: "dianteira esquerda", 0x5321: "dianteira esquerda", 0x5325: "traseira esquerda", 0x5326: "traseira esquerda",
         0x5330: "dianteira direita", 0x5331: "dianteira direita", 0x5335: "traseira direita", 0x5336: "traseira direita"}
# Bits 5-6 do estado no KWP2000 (ISO 14230-3). Uso pelo ABS deste carro: NAO VERIFICADO; o byte cru sai junto.
ESTADO = {0x00: "sem falha", 0x20: "memorizada, ausente agora", 0x40: "em confirmacao/intermitente", 0x60: "PRESENTE agora"}


def dtcs(data):
    """57 COUNT [HI LO STATUS]... -> lista de (codigo, roda ou None, status). None se nao for a resposta esperada."""
    if not data or len(data) < 2 or data[0] != 0x57 or len(data) < 2 + 3 * data[1]:
        return None
    out = []
    for i in range(data[1]):
        hi, lo, st = data[2 + 3 * i:5 + 3 * i]
        raw = hi << 8 | lo
        out.append(("PCBU"[hi >> 6] + "%X%X%02X" % (hi >> 4 & 3, hi & 15, lo), RODAS.get(raw), st))
    return out


class BtSerial:
    """Socket RFCOMM com a mesma interface minima da porta serial usada por Elm."""
    def __init__(self, mac, channel):
        self.s = socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM)
        self.s.settimeout(12)
        self.s.connect((mac, channel))
        self.s.settimeout(0.2)

    def read(self, n):
        try:
            return self.s.recv(n)
        except socket.timeout:
            return b""

    def write(self, b): self.s.sendall(b)

    def reset_input_buffer(self):
        while self.read(256):
            pass

    def close(self): self.s.close()


def listen(elm, seconds=2.0):
    """Escuta passiva (ATMA): nao transmite no barramento. Devolve o texto recebido."""
    elm.ser.reset_input_buffer()
    elm.ser.write(b"ATMA\r")
    buf, end = b"", time.time() + seconds
    while time.time() < end and b">" not in buf:
        buf += elm.ser.read(256)
    if b">" not in buf:
        elm.ser.write(b" ")            # encerra a escuta (CR sozinho repetiria o comando)
        end = time.time() + 3
        while b">" not in buf and time.time() < end:
            buf += elm.ser.read(256)
    text = buf.decode("ascii", "replace").replace("\r", "\n")
    elm.log(">> ATMA (escuta)\n" + text[:1500])
    return text


def ask(elm, node, cmd):
    if cmd not in ALLOWED:
        raise ValueError("pedido fora da lista fechada: " + cmd)
    tx, rx = node
    for c in ("ATSH" + tx, "ATCRA" + rx, "ATFCSH" + tx, "ATFCSD300000", "ATFCSM1", "ATSTFF"):
        if "OK" not in elm.at(c):
            elm.log("aviso: o adaptador recusou %s" % c)
            if c.startswith(("ATSH", "ATCRA")):
                return None
    return payload(elm.at(cmd))


def run(elm):
    for c in BASE:
        if "OK" not in elm.at(c) and c != "ATZ":
            return "o adaptador recusou %s. Nada foi pedido ao carro." % c
    heard = listen(elm)
    if not re.search(r"(?m)^\s*([0-9A-F]{2} ){2,}", heard):
        return "nenhum quadro CAN valido nos pinos 6/14 a 500 kbps. Nada foi transmitido. Provavel: precisa de cabo para os pinos 3/8."
    ident = ask(elm, ABS, "2180")
    if ident is None:
        bsi = ask(elm, BSI, "2180")
        return "o ABS nao respondeu; a BSI %s." % ("RESPONDEU: suspeitar do modulo, fusivel ou chicote do ABS" if bsi
                                                      else "tambem nao: este adaptador nao alcanca o diagnostico PSA")
    faults = dtcs(ask(elm, ABS, "17FF00"))
    if faults is None:
        return "o ABS respondeu, mas nao entregou a lista de codigos. PARE e analise o log (7F xx = recusa)."
    if not faults:
        return "o ABS respondeu: nenhum codigo gravado."
    return "\n".join(["%d codigo(s) no ABS:" % len(faults)] + ["  %s  %s  estado %02X (%s, provavel)" % (
        c, "sensor da roda " + w.upper() if w else "(ver catalogo PSA-RE)", s, ESTADO[s & 0x60]) for c, w, s in faults])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mac", required=True)
    ap.add_argument("--channel", type=int, default=1)
    a = ap.parse_args()
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "diagnostics", "abs")
    os.makedirs(out, exist_ok=True)
    name = os.path.normpath(os.path.join(out, "abs_%s.log" % datetime.datetime.now().strftime("%Y%m%d_%H%M%S")))
    with open(name, "w", encoding="utf-8") as f:
        def log(s):
            print(s, flush=True)
            f.write(s + "\n")
            f.flush()
        ser = BtSerial(a.mac, a.channel)
        elm = Elm(ser, log)
        try:
            log(run(elm))
        finally:
            try:
                elm.at("ATZ")          # devolve o adaptador ao padrao
            finally:
                ser.close()
    print("log:", name)


if __name__ == "__main__":
    sys.exit(main())
