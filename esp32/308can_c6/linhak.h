// Linha K (ISO 14230-4, KWP rapido, 10400 bps) e a imitacao de um ELM327. Sem nada de Arduino: da para testar no PC.
// SO LEITURA. A lista de permitidos e fechada: nao existe caminho para apagar falhas (04), escrever ou acionar.
#pragma once
#include <stdint.h>
#include <string.h>
#include <string>

struct Fio {                                   // o "fio" real (UART) ou o simulado
  virtual void manda(uint8_t b) = 0;
  virtual int le(uint32_t ms) = 0;             // -1 = nada chegou no prazo
  virtual void pulso() = 0;                    // 300 ms em repouso, 25 ms em 0, 25 ms em 1
  virtual void espera(uint32_t ms) = 0;
  virtual uint32_t ms() = 0;
  virtual ~Fio() {}
};

enum EstadoK { K_PARADA, K_SEM_ECO, K_SEM_RESPOSTA, K_OK };

inline bool permitido(const uint8_t *p, int n) {
  if (n == 2 && p[0] == 0x01) return true;                     // dados atuais
  if (n == 1 && (p[0] == 0x03 || p[0] == 0x07 || p[0] == 0x0A)) return true;   // ler falhas
  if (n == 2 && p[0] == 0x09) return p[1] == 0x00 || p[1] == 0x04 || p[1] == 0x0A;   // sem 0902 (chassi)
  return false;
}

class LinhaK {
 public:
  explicit LinhaK(Fio &f) : fio(f) {}
  EstadoK estado = K_PARADA;
  uint32_t esperaMs = 200;                     // o ATST do ELM muda isto

  // Pergunta e devolve as respostas, uma por linha, em hexadecimal sem espacos. "" = sem dados.
  std::string pergunta(const uint8_t *p, int n) {
    if (!permitido(p, n)) return "";
    if (estado != K_OK && !conecta()) return "";
    std::string r = troca(p, n, p[0] != 0x01);
    if (r.empty()) { if (++vazias >= 3) { estado = K_SEM_RESPOSTA; vazias = 0; } }
    else vazias = 0;
    return r;
  }

  bool conecta() {
    if (tentou && fio.ms() - ultTentativa < 1500) return false;   // nao martela a linha
    tentou = true;
    static const uint8_t ini[1] = {0x81};
    fio.pulso();
    ultimo = fio.ms() - 1000;
    std::string r = troca(ini, 1, false);
    ultTentativa = fio.ms();
    if (r.compare(0, 2, "C1") == 0) { estado = K_OK; vazias = 0; return true; }
    if (estado != K_SEM_ECO) estado = K_SEM_RESPOSTA;
    return false;
  }

  void mantem() {                              // a ECU encerra a conversa depois de 5 s calada
    if (estado != K_OK || fio.ms() - ultimo < 3000) return;
    static const uint8_t vivo[1] = {0x3E};
    if (troca(vivo, 1, false).empty()) estado = K_SEM_RESPOSTA;
  }

 private:
  Fio &fio;
  uint32_t ultimo = 0, ultTentativa = 0;
  int vazias = 0;
  bool tentou = false;

  static void hex(std::string &s, uint8_t b) { const char *h = "0123456789ABCDEF"; s += h[b >> 4]; s += h[b & 15]; }

  std::string troca(const uint8_t *p, int n, bool varias) {
    while (fio.le(0) >= 0) {}
    uint32_t dt = fio.ms() - ultimo;
    if (dt < 56) fio.espera(56 - dt);          // P3: 55 ms entre a resposta e a pergunta seguinte
    uint8_t q[8] = {(uint8_t)(0xC0 | n), 0x33, 0xF1};
    memcpy(q + 3, p, n);
    uint8_t cs = 0;
    for (int i = 0; i < n + 3; i++) cs += q[i];
    q[n + 3] = cs;
    for (int i = 0; i < n + 4; i++) {          // a linha e um fio so: cada byte volta como eco
      fio.manda(q[i]);
      int e = fio.le(20);
      if (e != q[i]) { estado = K_SEM_ECO; ultimo = fio.ms(); return ""; }
      if (i < n + 3) fio.espera(5);            // P4
    }
    if (estado == K_SEM_ECO) estado = K_SEM_RESPOSTA;
    std::string tudo;
    uint32_t prazo = esperaMs;
    for (int voltas = 0; voltas < 12; voltas++) {
      uint8_t f[80];
      int k = quadro(f, prazo);
      ultimo = fio.ms();
      if (k == 0) break;
      if (k < 0) continue;                     // soma errada: descarta, nunca inventa
      if (k == 3 && f[0] == 0x7F && f[2] == 0x78) { prazo = 1000; continue; }   // "aguarde"
      if (!tudo.empty()) tudo += '\n';
      for (int i = 0; i < k; i++) hex(tudo, f[i]);
      if (!varias) break;
      prazo = 80;
    }
    return tudo;
  }

  // Le um quadro. Devolve o numero de bytes de dados, 0 = nada, -1 = ruim ou para outro destino.
  int quadro(uint8_t *f, uint32_t prazo) {
    int b = fio.le(prazo);
    if (b < 0) return 0;
    uint8_t cs = (uint8_t)b;
    int n = b & 0x3F, destino = 0xF1;
    if (b & 0xC0) {
      int d = fio.le(30), o = fio.le(30);
      if (d < 0 || o < 0) return -1;
      destino = d; cs += (uint8_t)(d + o);
    }
    if (n == 0) { n = fio.le(30); if (n <= 0) return -1; cs += (uint8_t)n; }
    if (n > 79) return -1;
    for (int i = 0; i < n; i++) { int x = fio.le(30); if (x < 0) return -1; f[i] = (uint8_t)x; cs += f[i]; }
    int c = fio.le(30);
    return (c == cs && destino == 0xF1) ? n : -1;
  }
};

// Fala como um ELM327 em KWP rapido (protocolo 5). Recebe uma linha sem o CR e devolve a resposta com o '>'.
class Elm {
 public:
  explicit Elm(LinhaK &k) : linha(k) {}
  std::string comando(const std::string &cru) {
    std::string c;
    for (char x : cru) if (x > 32 && x < 127) c += (x >= 'a' && x <= 'z') ? (char)(x - 32) : x;
    std::string s = eco ? cru + "\r" : "";
    if (c.empty()) return s + ">";
    return s + responde(c) + fim() + fim() + ">";
  }
 private:
  LinhaK &linha;
  bool eco = true, esp = true, lf = false, automatico = true;
  std::string fim() const { return lf ? "\r\n" : "\r"; }
  static int hexv(char c) { return c >= '0' && c <= '9' ? c - '0' : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1; }

  std::string responde(const std::string &c) {
    if (c.compare(0, 2, "AT") == 0) return at(c.substr(2));
    if (c.size() % 2 || c.size() > 4) return "?";
    uint8_t p[2]; int n = (int)c.size() / 2;
    for (int i = 0; i < n; i++) {
      int a = hexv(c[2 * i]), b = hexv(c[2 * i + 1]);
      if (a < 0 || b < 0) return "?";
      p[i] = (uint8_t)(a * 16 + b);
    }
    if (!permitido(p, n)) return "?";
    std::string r = linha.pergunta(p, n);
    if (r.empty()) return linha.estado == K_OK ? "NO DATA" : "UNABLE TO CONNECT";
    std::string s;
    for (size_t i = 0, col = 0; i < r.size(); i++) {
      if (r[i] == '\n') { s += fim(); col = 0; continue; }
      if (esp && col && col % 2 == 0) s += ' ';
      s += r[i]; col++;
    }
    return s;
  }

  std::string at(const std::string &a) {
    if (a == "Z") { eco = true; esp = true; lf = false; automatico = true; linha.esperaMs = 200; return fim() + "ELM327 v1.5"; }
    if (a == "I") return "ELM327 v1.5";
    if (a == "E0" || a == "E1") { eco = a[1] == '1'; return "OK"; }
    if (a == "L0" || a == "L1") { lf = a[1] == '1'; return "OK"; }
    if (a == "S0" || a == "S1") { esp = a[1] == '1'; return "OK"; }
    if (a == "H0" || a == "AT0" || a == "AT1" || a == "AT2") return "OK";
    if (a == "SP0") { automatico = true; return "OK"; }
    if (a == "SP5" || a == "SPA5") { automatico = a != "SP5"; return "OK"; }
    if (a == "DPN") return automatico ? "A5" : "5";
    if (a == "DP") return "ISO 14230-4 (KWP FAST)";
    if (a.size() == 4 && a.compare(0, 2, "ST") == 0 && hexv(a[2]) >= 0 && hexv(a[3]) >= 0) {
      uint32_t t = (uint32_t)(hexv(a[2]) * 16 + hexv(a[3])) * 4;
      linha.esperaMs = t < 60 ? 60 : t;
      return "OK";
    }
    return "?";                                // inclusive ATSP6 (CAN), ATSH e ATMA: aqui nao existem
  }
};
