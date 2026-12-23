#!/usr/bin/env python3
"""Simulador do kit do carro (contrato v4). Responde ao "ola" da central como o ESP32 responderia. Só biblioteca padrão.

  python kit_sim.py                      volta de 3 minutos, em laço
  python kit_sim.py --cenario pneu       um cenário só: volta, pneu, re, radar, abs, mudo, reinicio, lixo
  python kit_sim.py --ver                NÃO simula: chama o kit de verdade e mostra o que ele responde

Tudo o que ele manda leva "sim": true. O app do carro recusa; só o flavor eval aceita. No emulador, a central chama 10.0.2.2.
"""
import argparse, json, math, random, socket, sys, time

PORTA, OLA = 30812, b'{"v":4,"ola":"308os"}'
IDS = {"can": "51a1ad", "radar_t": "51a1ae", "radar_f": "51a1af", "ar": "51a1b0"}
PNEUS = ["5e0001", "5e0002", "5e0003", "5e0004"]


def carro(t, cen):
    """Estado do carro simulado no instante t (s). Ciclo de 180 s: parado, sai, cruza, freia, estaciona de ré."""
    c = t % 180
    if c < 10: kmh = 0
    elif c < 25: kmh = 60 * (c - 10) / 15
    elif c < 110: kmh = 60 + 15 * math.sin((c - 25) / 8)
    elif c < 130: kmh = 60 * (130 - c) / 20
    else: kmh = 4 if 140 < c < 165 else 0
    if cen in ("re",): kmh = 4
    if cen in ("radar", "pneu"): kmh = 80
    re = cen == "re" or 135 < c < 170 and cen == "volta"
    marcha = next((k for lim, k in ((18, 7.6), (35, 14.1), (52, 21.3), (70, 28.4), (999, 36.0)) if kmh < lim))
    rpm = max(800, kmh / marcha * 1000)
    s = {"kmh": round(kmh, 1), "rpm": round(rpm), "re": int(re)}
    for i, base in enumerate((160, 120, 110, 150)):
        cm = base - 8 * (c - 140 if cen == "volta" else t % 18)
        s[f"re_{i + 1}_cm"] = (255 if cm > 180 else max(15, round(cm))) if re else None
    lento = {"tanque_pct": max(0, round(62 - t / 600)), "autonomia_km": max(0, round(430 - t / 60)), "reserva": 0, "odometro_km": round(123456 + t * 0.012, 1),
             "externa_c": 21.5, "agua_c": round(min(91, 24 + t / 4)), "oleo_c": round(min(96, 22 + t / 6)), "l100_inst": round(7 + 3 * math.sin(t / 5), 1) if kmh > 5 else None,
             "trip1_km": round(312 + t * 0.012), "trip1_l100": 8.4, "trip1_kmh": 31, "trip2_km": 1204, "trip2_l100": 8.9, "trip2_kmh": 28,
             "porta_de": int(c < 4), "porta_dd": 0, "porta_te": 0, "porta_td": 0, "mala": 0, "freio_mao": int(kmh == 0 and not re),
             "abs_falha": int(cen == "abs"), "sensor_roda_te": int(cen == "abs"), "sensor_roda_td": 0, "fluido_freio": 0, "pastilha": 0,
             "tanque_l": None, "bateria_v": None, "ar_c": None}
    psi = [32.0, 31.6, 31.9, 32.2]
    if cen == "pneu": psi[2] -= min(16, t / 20)
    pneus = [{"id": p, "kpa": round(x * 6.894757, 1), "c": 24 + i, "pilha": 90 - i, "ha_ms": 300 * i} for i, (p, x) in enumerate(zip(PNEUS, psi))]
    tras = []
    if cen in ("volta", "radar") and kmh > 15:
        u = t % 20                                     # um carro alcança pela esquerda; depois uma moto pela direita
        if u < 8: tras.append(["e", round(45 - 5.2 * u, 1), 18.7, -9])
        elif 10 < u < 14: tras.append(["d", round(max(1, 40 - 9 * (u - 10)), 1), 32.4, 11])
    frente = [["f", round(18 + 12 * math.sin(t / 3), 1), round(12 * math.cos(t / 3), 1), 0], ["f", 28.0, round(kmh, 1), 14]] if kmh > 15 else []
    return s, lento, pneus, tras, frente


class Modulo:
    def __init__(self, no): self.no, self.boot, self.seq = no, random.getrandbits(31), 0

    def pacote(self, **extra):
        self.seq += 1
        d = {"v": 4, "no": self.no, "id": IDS[self.no], "fw": "SIM", "boot": self.boot, "seq": self.seq, "sim": True, **extra}
        return json.dumps(d, separators=(",", ":")).encode()


def lote(mods, i, t, cen):
    """Pacotes do instante i (10 por segundo)."""
    s, lento, pneus, tras, frente = carro(t, cen)
    out = []
    if i % 2 == 0: out.append(mods["can"].pacote(s=s))
    if i % 10 == 1:
        out.append(mods["can"].pacote(s=lento, rede={"a_kbps": 125, "a_q": i * 40, "b_kbps": 0, "k": "sem resposta", "usb": 0}))
    if i % 50 == 3: out.append(mods["can"].pacote(pneus=pneus))
    out.append(mods["radar_t"].pacote(alvos=tras))
    out.append(mods["radar_f"].pacote(alvos=frente))
    if i % 20 == 5: out.append(mods["ar"].pacote(s={"cabine_c": 27.5, "cabine_ur": 48, "saida_1_c": 9.5, "saida_2_c": 10.2}))
    return out


def ver(host, seg):
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1); u.settimeout(0.5)
    fim, prox, n = time.monotonic() + seg, 0, 0
    while time.monotonic() < fim:
        if time.monotonic() > prox: u.sendto(OLA, (host, PORTA)); prox = time.monotonic() + 3
        try: d, a = u.recvfrom(2048)
        except socket.timeout: continue
        n += 1; print(a[0], len(d), d.decode("utf-8", "replace"), flush=True)
    print(f"{n} pacotes em {seg} s" if n else "nada respondeu: mesma rede? o hotspot isola os aparelhos?")
    return 0 if n else 1


def main():
    p = argparse.ArgumentParser(); p.add_argument("--cenario", default="volta", choices="volta pneu re radar abs mudo reinicio lixo".split())
    p.add_argument("--porta", type=int, default=PORTA); p.add_argument("--segundos", type=float, default=0); p.add_argument("--ver", action="store_true"); p.add_argument("--host", default="255.255.255.255")
    a = p.parse_args()
    if a.ver: return ver(a.host, a.segundos or 15)
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.bind(("0.0.0.0", a.porta)); u.settimeout(0.001)
    mods, cli, ini, i = {n: Modulo(n) for n in IDS}, {}, time.monotonic(), 0
    print(f"kit SIMULADO na porta {a.porta}, cenário {a.cenario}. Ctrl+C encerra.", flush=True)
    while not a.segundos or time.monotonic() - ini < a.segundos:
        try:
            d, quem = u.recvfrom(256)
            if b'"ola"' in d:
                if quem not in cli: print("central em", quem, flush=True)
                cli[quem] = time.monotonic()
        except (socket.timeout, ConnectionError): pass
        t = time.monotonic() - ini
        if t * 10 < i: time.sleep(0.005); continue
        if a.cenario == "reinicio" and i and i % 100 == 0: mods["can"] = Modulo("can")
        pac = [] if a.cenario == "mudo" and i % 200 > 100 else lote(mods, i, t, a.cenario)
        if a.cenario == "lixo": pac += [b"{", b'{"v":3}', bytes(random.getrandbits(8) for _ in range(60)), b"x" * 1500, pac[0], pac[0]]
        for q in [q for q, z in cli.items() if time.monotonic() - z > 15]: del cli[q]
        for q in cli:
            for b in pac:
                try: u.sendto(b, q)
                except OSError: pass
        i += 1
    return 0


if __name__ == "__main__":
    try: sys.exit(main())
    except KeyboardInterrupt: sys.exit(0)
