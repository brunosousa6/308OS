#!/usr/bin/env python3
"""Compila no PC (g++) o trecho do firmware que monta os pacotes v4 e gera o arquivo que o teste Java KitFirmwareFixtureTest le.
Uso: python firmware_no_pc.py [arquivo_de_saida]. Sem placa e sem carro. Rode de novo quando o contrato mudar."""
import pathlib, subprocess, sys, tempfile
FW = pathlib.Path(__file__).resolve().parent / "308can_c6"
TMP = pathlib.Path(tempfile.mkdtemp())
s=(FW / '308can_c6.ino').read_text(encoding='utf-8')
campo=s[s.index('void campo(String &s'):s.index('String json() {')]
v4=s[s.index('// ---------------------------------------------------------------- contrato v4'):s.index('#if TEM_PNEUS\nPneu pneus[8]')]
mp=s[s.index('void mandaPneus()'):s.index('// Lista crua para captura.')].replace('#endif','')
(TMP / 'h.cpp').write_text(('''
#include <cstdio>
#include <algorithm>
using std::max;
#include <cstdarg>
#include <string>
#include <cstring>
#include <math.h>
#include <stdint.h>
#define TEM_LINHA_K 1
#define FW "REV04"
struct String { std::string v; String(){} String(const char*c):v(c){} String(float f,unsigned c){char b[40];snprintf(b,40,"%.*f",(int)c,f);v=b;} void reserve(int){} String&operator+=(const char*c){v+=c;return*this;} String&operator+=(const String&o){v+=o.v;return*this;} String substring(int i)const{return String(v.substr(i).c_str());} const char*c_str()const{return v.c_str();} size_t length()const{return v.size();} };
String operator+(const String&a,const String&b){String r=a;r+=b;return r;} String operator+(const char*a,const String&b){return String(a)+b;} String operator+(const String&a,const char*b){return a+String(b);}
uint32_t T=100000; uint32_t agora(){return T;}
struct IPAddress{int a=0;bool operator==(const IPAddress&o)const{return a==o.a;}};
struct U{ std::string in; int ip=1,porta=5000; int parsePacket(){return in.size();} int read(uint8_t*b,int n){int k=std::min<int>(n,in.size());memcpy(b,in.data(),k);in.clear();return k;} IPAddress remoteIP(){IPAddress x;x.a=ip;return x;} int remotePort(){return porta;} void beginPacket(IPAddress,int p){fprintf(stderr,"para %d\\n",p);} void write(const uint8_t*b,size_t n){fwrite(b,1,n,stdout);puts("");} void endPacket(){} } udp;
#include "@FW@/sinais.h"
#include "@FW@/pneus.h"
Carro carro; struct Rede{bool travada=true;int taxas[3]={125,500,250};int iTaxa=0;uint32_t total=4000000000u,perdidos=4000000000u;}A,B; struct{int estado=2;}linhaK; bool elmLigado=true;
struct PidK { uint8_t pid; const char *nome; int casas; Valor v; };
'''+s[s.index('PidK pidsK[]'):s.index('volatile bool elmLigado')]+campo+v4+'''
Pneu pneus[8];int nPneus=0;
#define portENTER_CRITICAL(x)
#define portEXIT_CRITICAL(x)
int trancaPneu;
'''+mp+'''
#include <assert.h>
#include <algorithm>
int main(int c,char**){
 uint8_t mac[6]={1,2,3,0xab,0xcd,0xef}; Pneu p{};
 const uint8_t v[18]={0x00,0x01,0x80,0xEA,0xCA,0x10,0x8A,0x78,0xE3,0x6D,0,0,0xE6,0x0A,0,0,0x5B,0};
 assert(decodificaPneu(v,18,mac,13.1f,p)); assert(!strcmp(p.id,"108a78")); assert(fabs(p.kpa-28.131)<.01&&fabs(p.tempC-27.9)<.01&&p.pilha==91);
 const uint8_t r[7]={0x28,0x1d,0x13,0x01,0x05,0xa3,0x76}; Pneu q{}; assert(decodificaPneu(r,7,mac,14.5f,q)); assert(!strcmp(q.id,"abcdef")&&fabs(q.kpa/6.894757-11.6)<.05&&q.tempC==19);
 uint8_t x[18]; memcpy(x,v,18); x[11]=0xff; assert(!decodificaPneu(x,18,mac,13,p)); for(int n=0;n<18;n++) if(n!=7) assert(!decodificaPneu(v,n,mac,13,p));
 assert(!temCliente()); udp.in="lixo"; escutaOla(); assert(!temCliente()); udp.in="{\\"v\\":4,\\"ola\\":\\"308os\\"}"; escutaOla(); assert(temCliente());
 // sem nada, depois tudo no maximo
 boot=4294967295u; mandaRapido(); mandaLento();
 uint8_t d[8]; for(uint32_t id:{0x0B6,0x0F6,0x0E6,0x128,0x161,0x220,0x221,0x2A1,0x261}) { memset(d,0x61,8); decodificaA(id,d,8,T,carro);} for(uint32_t id:{0x612,0x488,0x592}){memset(d,0x55,8);decodificaB(id,d,8,T,carro);}
 for(auto&k:pidsK) grava(k.v,99.9f,T);
 mandaRapido(); mandaLento(); for(int i=0;i<8;i++){pneus[i]=p; pneus[i]={"aabbcc",228.5f,-12.5f,100,T-4000000000u}; pneus[i].id[5]='0'+i;} nPneus=8; mandaPneus();
 T+=16000; assert(!temCliente()); fprintf(stderr,"nativo ok\\n"); }
''').replace('@FW@', FW.as_posix()), encoding='utf-8')
subprocess.run(['g++', '-std=c++17', '-w', '-o', str(TMP / 'h'), str(TMP / 'h.cpp')], check=True)
out = subprocess.run([str(TMP / 'h')], check=True, capture_output=True, text=True)
linhas = [l for l in out.stdout.splitlines() if l.startswith('{')]
maior = max(len(l.encode()) for l in linhas)
assert maior <= 1400, 'pacote grande demais: %d' % maior
if len(sys.argv) > 1:
    pathlib.Path(sys.argv[1]).write_text('\n'.join(linhas) + '\n', encoding='utf-8', newline='\n')
print('OK: %d pacotes, maior %d bytes' % (len(linhas), maior))
