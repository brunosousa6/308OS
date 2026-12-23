// Decodificacao dos quadros do Peugeot 308 T7 (AEE2004.ev). Fonte: PSA-RE (Apache-2.0).
// NADA disto foi provado neste carro ainda. d[0] e o "byte 1" do PSA-RE.
#pragma once
#include <stdint.h>
#include <string.h>
#include <math.h>

struct Valor { float v = NAN; uint32_t ms = 0; };

struct Carro {
  // rede A, conforto
  Valor tanquePct, autonomia, odometro, tempExt, agua, oleo, rpm, kmh, consumoInst;
  Valor trip1Km, trip1L100, trip1Kmh, trip1Min, trip2Km, trip2L100, trip2Kmh, trip2Min;
  Valor portaDE, portaDD, portaTE, portaTD, mala, freioMao, reserva, re;
  Valor absFalha, rodaTE, rodaTD, fluido, pastilha;
  // rede B, motor
  Valor tanqueL, bateria, arAdm;
};

inline void grava(Valor &x, float v, uint32_t t) { x.v = v; x.ms = t ? t : 1; }
inline float bitDe(uint8_t b, int n) { return (b >> n) & 1; }
inline uint16_t u16(const uint8_t *p) { return (uint16_t)((p[0] << 8) | p[1]); }
inline float u8v(uint8_t b, float f, float o) { return b == 0xFF ? NAN : b * f + o; }
inline float u16v(const uint8_t *p, float f) { uint16_t r = u16(p); return r == 0xFFFF ? NAN : r * f; }

inline void viagem(const uint8_t *d, uint32_t t, Valor &km, Valor &l, Valor &v, Valor &m) {
  grava(v, u8v(d[0], 1, 0), t);
  grava(km, u16v(d + 1, 1), t);
  grava(l, u16v(d + 3, 0.1f), t);
  grava(m, u16v(d + 5, 1), t);
}

// Rede A: conforto, 125 kbit/s. Invalido vira NAN (sem dado), nunca zero.
inline bool decodificaA(uint32_t id, const uint8_t *d, uint8_t n, uint32_t t, Carro &c) {
  switch (id) {
    case 0x0B6:
      if (n < 8) return false;
      grava(c.rpm, u16v(d, 0.125f), t);
      grava(c.kmh, u16v(d + 2, 0.01f), t);
      return true;
    case 0x0F6: {
      if (n < 8) return false;
      grava(c.agua, u8v(d[1], 1, -40), t);
      uint32_t km = ((uint32_t)d[2] << 16) | ((uint32_t)d[3] << 8) | d[4];
      grava(c.odometro, km == 0xFFFFFF ? NAN : km * 0.1f, t);
      grava(c.tempExt, u8v(d[6], 0.5f, -40), t);
      grava(c.re, bitDe(d[7], 7), t);
      return true;
    }
    case 0x0E6:   // o quadro do ABS repassado pela BSI
      if (n < 7) return false;
      grava(c.absFalha, bitDe(d[0], 6), t);
      grava(c.pastilha, bitDe(d[0], 2), t);
      grava(c.fluido, bitDe(d[0], 1), t);
      grava(c.rodaTE, bitDe(d[1], 7), t);
      grava(c.rodaTD, bitDe(d[3], 7), t);
      return true;
    case 0x128:
      if (n < 8) return false;
      grava(c.freioMao, bitDe(d[0], 5), t);
      grava(c.reserva, bitDe(d[0], 4), t);
      return true;
    case 0x161:
      if (n < 7) return false;
      grava(c.oleo, u8v(d[2], 1, -40), t);
      grava(c.tanquePct, d[3] > 100 ? NAN : d[3], t);
      return true;
    case 0x220:
      if (n < 2) return false;
      grava(c.portaDE, bitDe(d[0], 7), t);
      grava(c.portaDD, bitDe(d[0], 6), t);
      grava(c.portaTE, bitDe(d[0], 5), t);
      grava(c.portaTD, bitDe(d[0], 4), t);
      grava(c.mala, bitDe(d[0], 3), t);
      return true;
    case 0x221:
      if (n < 7) return false;
      grava(c.consumoInst, (d[0] & 0x80) ? NAN : u16v(d + 1, 0.1f), t);
      grava(c.autonomia, (d[0] & 0x40) ? NAN : u16v(d + 3, 1), t);
      return true;
    case 0x2A1:
      if (n < 7) return false;
      viagem(d, t, c.trip1Km, c.trip1L100, c.trip1Kmh, c.trip1Min);
      return true;
    case 0x261:
      if (n < 7) return false;
      viagem(d, t, c.trip2Km, c.trip2L100, c.trip2Kmh, c.trip2Min);
      return true;
  }
  return false;
}

// Rede B: motor (HS.IS), 500 kbit/s. So o que a rede A nao tem.
inline bool decodificaB(uint32_t id, const uint8_t *d, uint8_t n, uint32_t t, Carro &c) {
  switch (id) {
    case 0x612:
      if (n < 6) return false;
      grava(c.tanqueL, u8v(d[3], 0.5f, 0), t);
      return true;
    case 0x488:
      if (n < 8) return false;
      grava(c.arAdm, u8v(d[7], 1, -40), t);
      return true;
    case 0x592: {
      if (n < 8) return false;
      uint16_t b = ((d[3] & 0x1F) << 6) | (d[4] >> 2);
      grava(c.bateria, b == 2047 ? NAN : 5.0f + b * 0.01f, t);
      return true;
    }
  }
  return false;
}

// Valor velho nao e valor: passou do prazo, sai como null.
inline bool vale(const Valor &x, uint32_t agora, uint32_t prazo = 3000) {
  return x.ms != 0 && !isnan(x.v) && (uint32_t)(agora - x.ms) <= prazo;
}

// Monta o pedido de zerar a Trip a partir do ULTIMO 0x167 visto. Muda um unico bit.
// Recusa se o quadro ja trouxer outro pedido. Bit 1.3 e invertido: 0 = zerar a REVISAO.
inline bool montaZerarTrip(const uint8_t *visto, uint8_t dlc, int trip, uint8_t *saida) {
  if (dlc != 8 || (trip != 1 && trip != 2)) return false;
  if ((visto[0] & 0x08) == 0) return false;   // revisao: tem de estar em 1 = nao zerar
  if (visto[0] & 0xE0) return false;          // Trip 1, Trip 2 ou Check ja pedidos
  if (visto[1] & 0xC0) return false;          // pre-condicionamento ou pressao dos pneus
  if (visto[6] & 0xF0) return false;          // resposta a uma mensagem na tela
  memcpy(saida, visto, 8);
  saida[0] |= trip == 1 ? 0x80 : 0x40;
  return true;
}
