// 308 OS - duas redes CAN (2x SN65HVD230) e linha K (L9637D) com ESP32-C6. Substitui o ELM327.
// Placa no Arduino IDE: "ESP32C6 Dev Module". Pacote esp32 da Espressif, versao 3.3 ou mais nova.
//
// Rede A (modulo A) = conforto, 125 kbit/s, atras da central. Rede B (modulo B) = tomada OBD.
// As duas nascem em SO ESCUTA. A linha K pergunta ao motor, mas so o que esta na lista de leitura de linhak.h.
// Travas fisicas: CTX do modulo B soldado no 3V3;
// CTX do modulo A passa pela chave, que na posicao TRAVADO tambem vai no 3V3.
#include <WiFi.h>
#include <NetworkUdp.h>
#include <WebServer.h>
#include "esp_twai.h"
#include "esp_twai_onchip.h"
#include "esp_timer.h"
#include "HWCDC.h"
#include "config.h"
#include "segredo.h"
#include "sinais.h"
#include "pagina.h"
#include "linhak.h"
#include "pneus.h"
#if TEM_PNEUS
#include <BLEDevice.h>
#endif

#define FW "REV04"

struct Quadro { uint32_t id; uint8_t dlc; uint8_t d[8]; };
struct Visto  { uint32_t id, n, ms; uint8_t dlc, d[8]; };
enum Modo { ESCUTA, NORMAL, AUTOTESTE };

struct Rede {
  char nome;
  gpio_num_t tx, rx;
  int taxas[3];
  int iTaxa = 0;
  twai_node_handle_t no = nullptr;
  QueueHandle_t fila = nullptr;
  bool travada = false;
  uint32_t trocaMs = 0, total = 0;
  volatile uint32_t perdidos = 0, enviados = 0, falhas = 0;
  int nVistos = 0;
  Visto vistos[160];
};

Rede A, B;
Carro carro;
NetworkUDP udp;
WebServer web(80);
bool redePropria = false;

static uint32_t agora() { return (uint32_t)(esp_timer_get_time() / 1000); }

// ---------------------------------------------------------------- CAN
static bool IRAM_ATTR aoReceber(twai_node_handle_t no, const twai_rx_done_event_data_t *, void *ctx) {
  Rede *r = (Rede *)ctx;
  Quadro q = {};
  twai_frame_t f = {};
  f.buffer = q.d;
  f.buffer_len = sizeof q.d;
  BaseType_t acorda = pdFALSE;
  if (twai_node_receive_from_isr(no, &f) == ESP_OK && !f.header.ide && !f.header.rtr && f.header.dlc <= 8) {
    q.id = f.header.id;
    q.dlc = f.header.dlc;
    if (xQueueSendFromISR(r->fila, &q, &acorda) != pdTRUE) r->perdidos = r->perdidos + 1;
  }
  return acorda == pdTRUE;
}

static bool IRAM_ATTR aoEnviar(twai_node_handle_t, const twai_tx_done_event_data_t *e, void *ctx) {
  Rede *r = (Rede *)ctx;
  if (e->is_tx_success) r->enviados = r->enviados + 1; else r->falhas = r->falhas + 1;
  return false;
}

void desliga(Rede &r) {
  if (!r.no) return;
  twai_node_disable(r.no);
  twai_node_delete(r.no);
  r.no = nullptr;
}

bool liga(Rede &r, int kbps, Modo modo) {
  desliga(r);
  twai_onchip_node_config_t c = {};
  c.io_cfg.tx = r.tx;
  c.io_cfg.rx = r.rx;
  c.io_cfg.quanta_clk_out = GPIO_NUM_NC;
  c.io_cfg.bus_off_indicator = GPIO_NUM_NC;
  c.bit_timing.bitrate = kbps * 1000;
  c.fail_retry_cnt = 1;          // nunca insiste sem fim na rede do carro
  c.tx_queue_depth = 2;
  c.flags.enable_listen_only = modo == ESCUTA;
  c.flags.enable_self_test = modo == AUTOTESTE;
  esp_err_t e = twai_new_node_onchip(&c, &r.no);
  if (e == ESP_OK) {
    twai_event_callbacks_t cb = {};
    cb.on_rx_done = aoReceber;
    if (modo != ESCUTA) cb.on_tx_done = aoEnviar;
    e = twai_node_register_event_callbacks(r.no, &cb, &r);
    if (e == ESP_OK) e = twai_node_enable(r.no);
    if (e != ESP_OK) { twai_node_delete(r.no); r.no = nullptr; }
  }
  r.trocaMs = agora();
  Serial.printf("Rede %c: %d kbit/s, %s, %s\n", r.nome, kbps,
                modo == ESCUTA ? "so escuta" : modo == AUTOTESTE ? "bancada" : "NORMAL", esp_err_to_name(e));
  return e == ESP_OK;
}

void prepara(Rede &r, char nome, int tx, int rx, int t0, int t1, int t2) {
  r.nome = nome; r.tx = (gpio_num_t)tx; r.rx = (gpio_num_t)rx;
  r.taxas[0] = t0; r.taxas[1] = t1; r.taxas[2] = t2;
  r.fila = xQueueCreate(256, sizeof(Quadro));
}

Visto *acha(Rede &r, uint32_t id) {
  for (int i = 0; i < r.nVistos; i++) if (r.vistos[i].id == id) return &r.vistos[i];
  return nullptr;
}

void le(Rede &r, bool procuraTaxa) {
  Quadro q;
  for (int i = 0; i < 256 && r.fila && xQueueReceive(r.fila, &q, 0) == pdTRUE; i++) {
    r.total++;
    r.travada = true;
    Visto *v = acha(r, q.id);
    if (!v && r.nVistos < 160) { v = &r.vistos[r.nVistos++]; v->id = q.id; v->n = 0; }
    if (v) { v->n++; v->ms = agora(); v->dlc = q.dlc; memcpy(v->d, q.d, 8); }
    if (&r == &A) decodificaA(q.id, q.d, q.dlc, agora(), carro);
    else          decodificaB(q.id, q.d, q.dlc, agora(), carro);
  }
  // Nada ouvido: tenta outra velocidade a cada 3 s. Em so escuta isso nao incomoda a rede.
  if (procuraTaxa && !r.travada && agora() - r.trocaMs > 3000) {
    r.iTaxa = (r.iTaxa + 1) % 3;
    liga(r, r.taxas[r.iTaxa], ESCUTA);
  }
}

// ---------------------------------------------------------------- comando da Trip
#if PERMITIR_TRIP && !BANCADA
String zeraTrip(int trip) {
  uint32_t t = agora();
  if (!A.travada || A.taxas[A.iTaxa] != 125) return "Recusado: a rede de conforto nao foi reconhecida em 125 kbit/s";
  if (!vale(carro.kmh, t, 500) || carro.kmh.v != 0) return "Recusado: preciso ver a velocidade em zero";
  Visto *v = acha(A, 0x167);
  if (!v || t - v->ms > 500) return "Recusado: o quadro 0x167 nao esta passando agora";
  uint8_t s[8];
  if (!montaZerarTrip(v->d, v->dlc, trip, s)) return "Recusado: o 0x167 atual nao esta no estado de repouso";

  A.enviados = 0; A.falhas = 0;
  if (!liga(A, 125, NORMAL)) { liga(A, 125, ESCUTA); return "Falha ao abrir a rede"; }
  static uint8_t envio[8];
  static twai_frame_t f;
  bool abortou = false;
  for (int k = 0; k < 3 && !abortou; k++) {
    uint32_t antes = v->n, ini = agora();
    while (v->n == antes && agora() - ini < 400) { le(A, false); delay(1); }   // logo depois do original
    if (v->n == antes || !montaZerarTrip(v->d, v->dlc, trip, s)) { abortou = true; break; }
    if (!vale(carro.kmh, agora(), 500) || carro.kmh.v != 0) { abortou = true; break; }
    memcpy(envio, s, 8);
    memset(&f, 0, sizeof f);
    f.header.id = 0x167; f.header.dlc = 8;
    f.buffer = envio; f.buffer_len = 8;
    if (twai_node_transmit(A.no, &f, 20) != ESP_OK) { abortou = true; break; }
    twai_node_transmit_wait_all_done(A.no, 50);
  }
  uint32_t ok = A.enviados;
  liga(A, 125, ESCUTA);
  if (ok == 0) return "Nada saiu: a chave deve estar em TRAVADO";
  return "Enviado " + String(ok) + " vez(es). Confira a Trip no painel e volte a chave para TRAVADO";
}

void rotaTrip() {
  if (web.arg("senha") != SENHA_COMANDO || strlen(SENHA_COMANDO) < 8) { delay(1000); web.send(403, "text/plain", "Senha errada\n"); return; }
  web.send(200, "text/plain; charset=utf-8", zeraTrip(web.arg("n").toInt()) + "\n");
}
#endif

// ---------------------------------------------------------------- linha K
#if TEM_LINHA_K
struct FioUart : Fio {
  void abre() { Serial1.begin(10400, SERIAL_8N1, PINO_K_RX, PINO_K_TX); }
  void manda(uint8_t b) override { Serial1.write(b); Serial1.flush(); }
  int le(uint32_t t) override {
    uint32_t i = agora();
    while (!Serial1.available()) { if (agora() - i >= t) return -1; delay(1); }
    return Serial1.read();
  }
  void espera(uint32_t t) override { delay(t); }
  uint32_t ms() override { return agora(); }
  void pulso() override {
    Serial1.end();
    pinMode(PINO_K_TX, OUTPUT);
    digitalWrite(PINO_K_TX, HIGH); delay(310);
    digitalWrite(PINO_K_TX, LOW);
    int64_t t = esp_timer_get_time(); while (esp_timer_get_time() - t < 25000) {}
    digitalWrite(PINO_K_TX, HIGH);
    t = esp_timer_get_time();
    abre();
    while (esp_timer_get_time() - t < 25000) {}
    while (Serial1.available()) Serial1.read();
  }
} fioK;
LinhaK linhaK(fioK);
#if TEM_USB
HWCDC usbCentral;                              // porta "USB" da placa, ligada na central
#endif
NetworkServer servidorElm(PORTA_ELM);
struct PidK { uint8_t pid; const char *nome; int casas; Valor v; };
PidK pidsK[] = {{0x0C, "k_rpm", 0, {}}, {0x04, "k_carga_pct", 1, {}}, {0x06, "k_curta_pct", 1, {}}, {0x07, "k_longa_pct", 1, {}},
                {0x0B, "k_map_kpa", 0, {}}, {0x0E, "k_avanco", 1, {}}, {0x0F, "k_ar_c", 0, {}}, {0x11, "k_borboleta_pct", 1, {}},
                {0x05, "k_agua_c", 0, {}}, {0x0D, "k_kmh", 0, {}}};
volatile bool elmLigado = false, querFalhas = false;
char falhas[400] = "Ainda nao lido. Atualize esta pagina em 3 segundos.\n";

float valorPid(uint8_t pid, int a, int b) {
  switch (pid) {
    case 0x0C: return (a * 256 + b) / 4.0f;
    case 0x04: case 0x11: return a * 100 / 255.0f;
    case 0x06: case 0x07: return (a - 128) * 100 / 128.0f;
    case 0x05: case 0x0F: return a - 40;
    case 0x0E: return a / 2.0f - 64;
    default: return a;
  }
}

String json();

void tarefaK(void *) {                         // tudo da linha K roda aqui, um pedido por vez
  Elm elm(linhaK);
#if TEM_USB
  Elm elmUsb(linhaK);
  std::string bufUsb;
#endif
  NetworkClient cli;
  std::string buf;
  uint32_t ultCli = 0;
  int vez = 0;
  bool servindo = false;
  fioK.abre();
  for (;;) {
    if (!servindo && (WiFi.status() == WL_CONNECTED || redePropria)) { servidorElm.begin(); servidorElm.setNoDelay(true); servindo = true; }
    if (servindo) {
      NetworkClient novo = servidorElm.accept();
      if (novo) { if (cli) cli.stop(); cli = novo; cli.setNoDelay(true); buf.clear(); elm.comando("ATZ"); ultCli = agora(); }
    }
    bool porRede = cli && cli.connected();
    elmLigado = (porRede || TEM_USB) && ultCli != 0 && agora() - ultCli < 5000;
    while (porRede && cli.available()) {
      char c = (char)cli.read();
      ultCli = agora();
      if (c == '\r') { std::string r = elm.comando(buf); buf.clear(); cli.write((const uint8_t *)r.data(), r.size()); }
      else if (c != '\n' && buf.size() < 40) buf += c;
    }
#if TEM_USB
    // Mesmo "ELM", agora pelo cabo USB. ATJ e um comando so nosso: devolve o JSON com tudo.
    while (usbCentral.available()) {
      char c = (char)usbCentral.read();
      ultCli = agora();
      if (c == '\r') {
        std::string r;
        if (bufUsb == "ATJ") { r = json().c_str(); r += "\r\r>"; }
        else r = elmUsb.comando(bufUsb);
        bufUsb.clear();
        usbCentral.write((const uint8_t *)r.data(), r.size());
      } else if (c != '\n' && bufUsb.size() < 40) bufUsb += c;
    }
#endif
    if (querFalhas) {
      querFalhas = false;
      const uint8_t m3[1] = {0x03}, m7[1] = {0x07};
      std::string a = linhaK.pergunta(m3, 1), b = linhaK.pergunta(m7, 1);
      snprintf(falhas, sizeof falhas, "Gravadas (modo 03):\n%s\nPendentes (modo 07):\n%s\n", a.empty() ? "sem resposta" : a.c_str(), b.empty() ? "sem resposta" : b.c_str());
    } else if (!elmLigado) {     // ninguem perguntando: a ESP32 le sozinha
      PidK &p = pidsK[vez = (vez + 1) % (int)(sizeof pidsK / sizeof *pidsK)];
      const uint8_t q[2] = {0x01, p.pid};
      std::string r = linhaK.pergunta(q, 2);
      int s1, pid, a = 0, b = 0;
      int n = sscanf(r.c_str(), "%2x%2x%2x%2x", (unsigned *)&s1, (unsigned *)&pid, (unsigned *)&a, (unsigned *)&b);
      if (n >= (p.pid == 0x0C ? 4 : 3) && s1 == 0x41 && pid == p.pid) grava(p.v, valorPid(p.pid, a, b), agora());
      if (linhaK.estado != K_OK) delay(500);
    } else linhaK.mantem();
    delay(2);
  }
}
#endif

// ---------------------------------------------------------------- saida
void campo(String &s, const char *nome, const Valor &x, int casas) {
  s += ",\""; s += nome; s += "\":";
  s += vale(x, agora()) ? String(x.v, (unsigned int)casas) : String("null");
}

String json() {
  String s;
  s.reserve(1500);
  s = "{\"v\":3,\"origem\":\"308can-c6\",\"provado\":false";
  s += ",\"a_kbps\":" + String(A.travada ? A.taxas[A.iTaxa] : 0) + ",\"a_quadros\":" + String(A.total);
  s += ",\"b_kbps\":" + String(B.travada ? B.taxas[B.iTaxa] : 0) + ",\"b_quadros\":" + String(B.total);
  campo(s, "tanque_pct", carro.tanquePct, 0);   campo(s, "tanque_l", carro.tanqueL, 1);
  campo(s, "autonomia_km", carro.autonomia, 0); campo(s, "reserva", carro.reserva, 0);
  campo(s, "odometro_km", carro.odometro, 1);   campo(s, "externa_c", carro.tempExt, 1);
  campo(s, "agua_c", carro.agua, 0);            campo(s, "oleo_c", carro.oleo, 0);
  campo(s, "ar_c", carro.arAdm, 0);             campo(s, "bateria_v", carro.bateria, 2);
  campo(s, "rpm", carro.rpm, 0);                campo(s, "kmh", carro.kmh, 1);
  campo(s, "l100_inst", carro.consumoInst, 1);
  campo(s, "trip1_km", carro.trip1Km, 0);       campo(s, "trip1_l100", carro.trip1L100, 1);
  campo(s, "trip1_kmh", carro.trip1Kmh, 0);     campo(s, "trip1_min", carro.trip1Min, 0);
  campo(s, "trip2_km", carro.trip2Km, 0);       campo(s, "trip2_l100", carro.trip2L100, 1);
  campo(s, "trip2_kmh", carro.trip2Kmh, 0);     campo(s, "trip2_min", carro.trip2Min, 0);
  campo(s, "porta_de", carro.portaDE, 0);       campo(s, "porta_dd", carro.portaDD, 0);
  campo(s, "porta_te", carro.portaTE, 0);       campo(s, "porta_td", carro.portaTD, 0);
  campo(s, "mala", carro.mala, 0);              campo(s, "freio_mao", carro.freioMao, 0);
  campo(s, "re", carro.re, 0);                  campo(s, "abs_falha", carro.absFalha, 0);
  campo(s, "sensor_roda_te", carro.rodaTE, 0);  campo(s, "sensor_roda_td", carro.rodaTD, 0);
  campo(s, "fluido_freio", carro.fluido, 0);    campo(s, "pastilha", carro.pastilha, 0);
#if TEM_LINHA_K
  static const char *const NOMES[] = {"parada", "sem eco", "sem resposta", "ok"};
  s += ",\"k_estado\":\""; s += NOMES[linhaK.estado]; s += "\",\"elm_porta\":" + String(PORTA_ELM);
  s += ",\"elm_em_uso\":"; s += elmLigado ? "true" : "false";
  for (PidK &p : pidsK) { const Valor &x = p.v; s += ",\""; s += p.nome; s += "\":"; s += vale(x, agora(), 10000) ? String(x.v, (unsigned int)p.casas) : String("null"); }
#endif
  return s + "}";
}

// ---------------------------------------------------------------- contrato v4 (ver CONTRATO_KIT_V4.md)
struct Cliente { IPAddress ip; uint16_t porta = 0; uint32_t ms = 0; };
Cliente clientes[3];
uint32_t boot = 0, seqV4 = 0;
char idV4[7] = "000000";

void escutaOla() {
  char b[65];
  for (int n; (n = udp.parsePacket()) > 0;) {
    int k = udp.read((uint8_t *)b, 64);
    if (k <= 0 || n > 64) continue;
    b[k] = 0;
    if (!strstr(b, "\"ola\":\"308os\"")) continue;
    Cliente *alvo = nullptr;
    for (Cliente &c : clientes) if (c.porta == udp.remotePort() && c.ip == udp.remoteIP()) alvo = &c;
    if (!alvo) for (Cliente &c : clientes) if (!alvo || c.ms < alvo->ms) alvo = &c;    // vaga mais antiga
    alvo->ip = udp.remoteIP(); alvo->porta = udp.remotePort(); alvo->ms = max((uint32_t)1, agora());
  }
}

bool temCliente() { for (Cliente &c : clientes) if (c.ms && agora() - c.ms < 15000) return true; return false; }

String cabeca() {
  char b[110];
  snprintf(b, sizeof b, "{\"v\":4,\"no\":\"can\",\"id\":\"%s\",\"fw\":\"%s\",\"boot\":%lu,\"seq\":%lu", idV4, FW, (unsigned long)boot, (unsigned long)++seqV4);
  String s; s.reserve(900); s = b;
  return s;
}

void despacha(const String &s) {
  for (Cliente &c : clientes) {
    if (!c.ms || agora() - c.ms >= 15000) continue;
    udp.beginPacket(c.ip, c.porta);
    udp.write((const uint8_t *)s.c_str(), s.length());
    udp.endPacket();
  }
}

// Troca a primeira virgula de "campo" pela abertura do objeto s.
String sinais(const String &campos) { return ",\"s\":{" + campos.substring(1) + "}"; }

void mandaRapido() {
  String c; c.reserve(80);
  campo(c, "kmh", carro.kmh, 1); campo(c, "rpm", carro.rpm, 0); campo(c, "re", carro.re, 0);
  despacha(cabeca() + sinais(c) + "}");
}

void mandaLento() {
  String c; c.reserve(1000);
  campo(c, "tanque_pct", carro.tanquePct, 0);   campo(c, "tanque_l", carro.tanqueL, 1);   campo(c, "autonomia_km", carro.autonomia, 0);
  campo(c, "reserva", carro.reserva, 0);        campo(c, "odometro_km", carro.odometro, 1); campo(c, "externa_c", carro.tempExt, 1);
  campo(c, "agua_c", carro.agua, 0);            campo(c, "oleo_c", carro.oleo, 0);        campo(c, "ar_c", carro.arAdm, 0);
  campo(c, "bateria_v", carro.bateria, 2);      campo(c, "l100_inst", carro.consumoInst, 1);
  campo(c, "trip1_km", carro.trip1Km, 0);       campo(c, "trip1_l100", carro.trip1L100, 1); campo(c, "trip1_kmh", carro.trip1Kmh, 0);
  campo(c, "trip2_km", carro.trip2Km, 0);       campo(c, "trip2_l100", carro.trip2L100, 1); campo(c, "trip2_kmh", carro.trip2Kmh, 0);
  campo(c, "porta_de", carro.portaDE, 0);       campo(c, "porta_dd", carro.portaDD, 0);   campo(c, "porta_te", carro.portaTE, 0);
  campo(c, "porta_td", carro.portaTD, 0);       campo(c, "mala", carro.mala, 0);          campo(c, "freio_mao", carro.freioMao, 0);
  campo(c, "abs_falha", carro.absFalha, 0);     campo(c, "sensor_roda_te", carro.rodaTE, 0); campo(c, "sensor_roda_td", carro.rodaTD, 0);
  campo(c, "fluido_freio", carro.fluido, 0);    campo(c, "pastilha", carro.pastilha, 0);
  despacha(cabeca() + sinais(c) + "}");
  // segundo pacote: linha K e estado das redes. Separado para nunca passar de 1400 bytes
  String s = cabeca();
#if TEM_LINHA_K
  String k; k.reserve(250);
  for (PidK &p : pidsK) { k += ",\""; k += p.nome; k += "\":"; k += vale(p.v, agora(), 10000) ? String(p.v.v, (unsigned int)p.casas) : String("null"); }
  s += sinais(k);
#endif
  char b[190];
  snprintf(b, sizeof b, ",\"rede\":{\"a_kbps\":%d,\"a_q\":%lu,\"a_perd\":%lu,\"b_kbps\":%d,\"b_q\":%lu,\"b_perd\":%lu,\"ligado_s\":%lu",
           A.travada ? A.taxas[A.iTaxa] : 0, (unsigned long)A.total, (unsigned long)A.perdidos,
           B.travada ? B.taxas[B.iTaxa] : 0, (unsigned long)B.total, (unsigned long)B.perdidos, (unsigned long)(agora() / 1000));
  s += b;
#if TEM_LINHA_K
  static const char *const NOMES[] = {"parada", "sem eco", "sem resposta", "ok"};
  s += ",\"k\":\""; s += NOMES[linhaK.estado]; s += "\",\"elm\":"; s += elmLigado ? "1" : "0";
#endif
  despacha(s + "}}");
}

#if TEM_PNEUS
Pneu pneus[8];
int nPneus = 0;
portMUX_TYPE trancaPneu = portMUX_INITIALIZER_UNLOCKED;

class OuvePneu : public BLEAdvertisedDeviceCallbacks {
  void onResult(BLEAdvertisedDevice d) override {
    if (!d.haveManufacturerData()) return;
    String m = d.getManufacturerData();
    Pneu p = {};
    unsigned x[6] = {};
    uint8_t mac[6];
    if (sscanf(d.getAddress().toString().c_str(), "%2x:%2x:%2x:%2x:%2x:%2x", x, x + 1, x + 2, x + 3, x + 4, x + 5) != 6) return;
    for (int i = 0; i < 6; i++) mac[i] = (uint8_t)x[i];
    if (!decodificaPneu((const uint8_t *)m.c_str(), m.length(), mac, AR_PSI, p)) return;
    p.ms = max((uint32_t)1, agora());
    portENTER_CRITICAL(&trancaPneu);
    int i = 0;
    while (i < nPneus && strcmp(pneus[i].id, p.id)) i++;
    if (i < 8) { pneus[i] = p; if (i == nPneus) nPneus++; }
    portEXIT_CRITICAL(&trancaPneu);
  }
} ouvePneu;

void comecaPneus() {
  BLEDevice::init("");
  BLEScan *s = BLEDevice::getScan();
  s->setAdvertisedDeviceCallbacks(&ouvePneu, true);
  s->setActiveScan(false);         // so escuta: nao gasta a pilha da tampinha
  s->setInterval(320); s->setWindow(80);   // 1/4 do tempo: o Wi-Fi divide o mesmo radio
  s->start(0, nullptr, false);
}

void mandaPneus() {
  Pneu c[8]; int n;
  portENTER_CRITICAL(&trancaPneu); n = nPneus; memcpy(c, pneus, sizeof c); portEXIT_CRITICAL(&trancaPneu);
  if (!n) return;
  String s = cabeca() + ",\"pneus\":[";
  for (int i = 0; i < n; i++) {
    char b[96];
    snprintf(b, sizeof b, "%s{\"id\":\"%.6s\",\"kpa\":%.1f,\"c\":%.1f,\"pilha\":%.0f,\"ha_ms\":%lu}", i ? "," : "", c[i].id, c[i].kpa, c[i].tempC, c[i].pilha, (unsigned long)(agora() - c[i].ms));
    s += b;
  }
  despacha(s + "]}");
}
#endif

// Lista crua para captura. Pode conter o numero do chassi: nao publicar nem por no Git.
String quadros() {
  String s;
  char b[48];
  for (Rede *r : {&A, &B}) {
    snprintf(b, sizeof b, "== rede %c, perdidos %lu\n", r->nome, (unsigned long)r->perdidos); s += b;
    for (int i = 0; i < r->nVistos; i++) {
      Visto &v = r->vistos[i];
      snprintf(b, sizeof b, "%03lX [%u] ", (unsigned long)v.id, v.dlc); s += b;
      for (int k = 0; k < v.dlc; k++) { snprintf(b, sizeof b, "%02X ", v.d[k]); s += b; }
      snprintf(b, sizeof b, " x%lu\n", (unsigned long)v.n); s += b;
    }
  }
  return s;
}

#if BANCADA
void bancada() {
  static uint32_t ult = 0, tela = 0, seq = 0, tEnv = 0, tOuv = 0;
  static uint8_t d[8];
  static twai_frame_t f;
  if (A.no && agora() - ult >= 200) {
    ult = agora();
    twai_node_transmit_wait_all_done(A.no, 20);
    seq++;
    for (int i = 0; i < 8; i++) d[i] = (uint8_t)(seq + i);
    memset(&f, 0, sizeof f);
    f.header.id = 0x7F0; f.header.dlc = 8;
    f.buffer = d; f.buffer_len = 8;
    twai_node_transmit(A.no, &f, 0);
    twai_node_status_t st;
    if (twai_node_get_info(A.no, &st, nullptr) == ESP_OK && st.state == TWAI_ERROR_BUS_OFF) liga(A, 125, AUTOTESTE);
  }
  if (agora() - tela >= 2000) {
    tela = agora();
    uint32_t e = A.enviados - tEnv, o = B.total - tOuv;
    tEnv = A.enviados; tOuv = B.total;
    Serial.printf("BANCADA: A enviou %lu, B ouviu %lu  ->  %s\n", (unsigned long)e, (unsigned long)o,
                  o >= 8 ? "LIBERADO: os dois modulos funcionam" : o == 0 ? "TRAVADO (ou ligacao errada)" : "falhando");
  }
}
#endif

void setup() {
  Serial.begin(115200);
  delay(300);
  Serial.println("\n308can C6");
#if BANCADA
  prepara(A, 'A', PINO_A_CTX, PINO_A_CRX, 125, 125, 125);
  prepara(B, 'B', PINO_B_NADA, PINO_B_CRX, 125, 125, 125);
  liga(B, 125, ESCUTA);
  liga(A, 125, AUTOTESTE);
#else
  prepara(A, 'A', PINO_A_CTX, PINO_A_CRX, 125, 500, 250);
  liga(A, 125, ESCUTA);
  prepara(B, 'B', PINO_B_NADA, PINO_B_CRX, 500, 250, 125);
  if (TEM_REDE_B) liga(B, 500, ESCUTA);
#endif
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_NOME, WIFI_SENHA);
  uint8_t mac[6];
  WiFi.macAddress(mac);
  snprintf(idV4, sizeof idV4, "%02x%02x%02x", mac[3], mac[4], mac[5]);
  boot = esp_random() >> 1;        // muda a cada partida: a central descarta o que era de antes
  web.on("/", [] { web.send_P(200, "text/html", PAGINA); });
  web.on("/json", [] { web.send(200, "application/json", json()); });
  web.on("/quadros", [] { web.send(200, "text/plain", quadros()); });
#if TEM_LINHA_K
  web.on("/falhas", [] { web.send(200, "text/plain", falhas); querFalhas = true; });
#if TEM_USB
  usbCentral.setTxBufferSize(2048);
  usbCentral.setTxTimeoutMs(50);   // cabo sem ninguem lendo nao trava a ESP32
  usbCentral.begin();
#endif
  xTaskCreate(tarefaK, "linhaK", 8192, nullptr, 2, nullptr);
#endif
#if PERMITIR_TRIP && !BANCADA
  web.on("/trip", HTTP_POST, rotaTrip);
#endif
  web.begin();
#if TEM_PNEUS
  comecaPneus();
#endif
}

void loop() {
  static uint32_t envio = 0, tela = 0;
#if BANCADA
  le(A, false); le(B, false);
  bancada();
#else
  le(A, true);
  if (TEM_REDE_B) le(B, true);
#endif
  web.handleClient();

  bool noHotspot = WiFi.status() == WL_CONNECTED;
  if (!noHotspot && !redePropria && agora() > 25000) {     // sem hotspot: cria a propria rede
    redePropria = true;
    WiFi.mode(WIFI_AP_STA);
    WiFi.softAP(REDE_PROPRIA, SENHA_PROPRIA);
    Serial.printf("Sem hotspot. Conecte o celular em \"%s\" e abra http://%s/\n", REDE_PROPRIA, WiFi.softAPIP().toString().c_str());
  }
  static bool ouvindo = false;
  if ((noHotspot || redePropria) && !ouvindo) ouvindo = udp.begin(PORTA_UDP) == 1;
  if (ouvindo) {                   // so fala com quem chamou nos ultimos 15 s
    escutaOla();
    static uint32_t lento = 0;
    if (temCliente() && agora() - envio >= 200) { envio = agora(); mandaRapido(); }
    if (temCliente() && agora() - lento >= 1000) { lento = agora(); mandaLento(); }
#if TEM_PNEUS
    static uint32_t tPneu = 0;
    if (temCliente() && agora() - tPneu >= 5000) { tPneu = agora(); mandaPneus(); }
#endif
  }
  if (agora() - tela >= 5000) {
    tela = agora();
    Serial.printf("IP %s  A=%lu  B=%lu quadros\n", WiFi.localIP().toString().c_str(), (unsigned long)A.total, (unsigned long)B.total);
  }
  delay(1);
}
