// Tampinhas de pressao dos pneus que anunciam por Bluetooth LE. Sem nada de Arduino: da para testar no PC.
// Formatos publicados por ra6070/BLE-TPMS (VSTM, ZEEPIN, TP630) e andi38/TPMS ("BR"). NAO provado com as tampinhas do Bruno.
#pragma once
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <math.h>

struct Pneu { char id[7]; float kpa, tempC, pilha; uint32_t ms; };

// d = dados do fabricante, ja com os 2 bytes do codigo da empresa. arPsi = pressao do ar do lugar, para o formato que manda pressao absoluta.
inline bool decodificaPneu(const uint8_t *d, int n, const uint8_t mac[6], float arPsi, Pneu &p) {
  if (n == 18 && d[0] == 0x00 && d[1] == 0x01 && d[2] >= 0x80 && d[2] <= 0x87) {
    uint32_t pr = d[8] | (d[9] << 8) | ((uint32_t)d[10] << 16) | ((uint32_t)d[11] << 24);
    int32_t t = (int32_t)(d[12] | (d[13] << 8) | ((uint32_t)d[14] << 16) | ((uint32_t)d[15] << 24));
    if (pr > 700000 || t < -4000 || t > 12500 || d[16] > 100) return false;
    snprintf(p.id, sizeof p.id, "%02x%02x%02x", d[5], d[6], d[7]);
    p.kpa = pr / 1000.0f; p.tempC = t / 100.0f; p.pilha = d[16];
    return true;
  }
  if (n == 7) {   // "BR": estado, pilha em 0,1 V, temperatura, pressao ABSOLUTA em 0,1 psi, soma
    float abs = ((d[3] << 8) | d[4]) / 10.0f, v = d[1] / 10.0f;
    if (abs > 100 || v < 1.8f || v > 3.6f || (int8_t)d[2] < -40) return false;
    snprintf(p.id, sizeof p.id, "%02x%02x%02x", mac[3], mac[4], mac[5]);
    p.kpa = fmaxf(0, abs - arPsi) * 6.894757f; p.tempC = (int8_t)d[2];
    p.pilha = fminf(100, fmaxf(0, (v - 2.0f) * 100));   // 3,0 V = 100%, 2,0 V = 0%: aproximado
    return true;
  }
  return false;
}
