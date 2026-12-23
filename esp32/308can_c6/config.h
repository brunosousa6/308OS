// 308can C6 - ajustes. Mude aqui; nao precisa mexer no 308can_c6.ino.
#pragma once

// 1 = teste de bancada, FORA do carro: o modulo A fala e o modulo B escuta.
// 0 = uso no carro. O programa so transmite se PERMITIR_TRIP tambem for 1.
#define BANCADA 1

// Modulo B, ligado aos pinos 6 e 14 da tomada OBD. So escuta.
#define TEM_REDE_B 1

// Comando de zerar a Trip. Deixe 0 ate a etapa "Zerar a Trip" do manual.
#define PERMITIR_TRIP 0

// Pinos do ESP32-C6 (numero impresso na PLACA ESP32, nao na placa de bornes).
#define PINO_A_CRX 23   // <- CRX do modulo A (conforto)
#define PINO_A_CTX 22   // -> chave -> CTX do modulo A
#define PINO_B_CRX 21   // <- CRX do modulo B (tomada OBD)
#define PINO_B_NADA 20  // exigido pelo driver. Deixe o borne VAZIO

// Linha K (pino 7 da tomada), com o chip L9637D. Substitui o ELM327.
#define TEM_LINHA_K 1
#define PINO_K_TX 19    // -> pino 4 (TX) do L9637D
#define PINO_K_RX 18    // <- pino 1 (RX) do L9637D

// Porta "USB" da placa, ligada na central: alimenta e tambem responde como ELM327.
#define TEM_USB 1

// Tampinhas de pneu por Bluetooth LE. Ligue so depois de ter as tampinhas. Com 1, escolha na IDE uma particao com 2 MB
// ou mais para o programa ("Huge APP" ou "16M Flash (3MB APP/9.9MB FATFS)"): o Bluetooth nao cabe na particao padrao.
#define TEM_PNEUS 0
#define AR_PSI 13.1f    // pressao do ar em Curitiba (935 m). So usada pelas tampinhas que mandam pressao absoluta

#define PORTA_UDP 30812 // contrato v4: a central manda "ola" aqui e recebe os dados direto
#define PORTA_ELM 35000 // o 308 OS conecta aqui como se fosse um ELM327 Wi-Fi
