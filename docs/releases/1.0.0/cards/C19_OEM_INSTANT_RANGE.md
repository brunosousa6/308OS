REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C19 — Consumo instantâneo e autonomia OEM (quadro 0x33) + Trip A em km/L como no painel
Leia: docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md seções A e B (evidência de campo: 0x33 len 0E, bytes do instantâneo em décimos de L/100 com FFFF = indisponível, autonomia em km; 0x34 Trip A: distância, consumo médio, velocidade média), o decodificador atual de quadros Raise/NWD (procure em android/app/src/main/java/br/os308/shell/vehicle/ e android/app/src/main/java/br/os308/shell/vehicle/bridge/ quem trata 0x33 e 0x34 — NwdTripFrame, VehicleBridge, BridgeSignal), VehicleSnapshot, android/app/src/main/java/br/os308/shell/screens/TripAbScreen.java e a tela/cartões do computador de bordo (BordoScreen/BoardModel).
Fazer:
1. Decodificar 0x33 (somente leitura, RX) para dois sinais novos no snapshot/modelo existente: instantaneousLPer100 (Double, null se FFFF) e rangeKm (Integer, null se indisponível), com origem OEM e idade; sem inventar outros bytes (deixe os demais como "desconhecido" no javadoc).
2. Mostrar no computador de bordo (cartões já existentes que hoje estimam consumo instantâneo/autonomia): quando houver OEM fresco (< 5 s), usar o OEM com selo "OEM"; senão manter o estimado com selo "estimado".
3. Trip A: exibir também km/L (1/L100 × 100) ao lado de L/100 em TripAbScreen, igual ao painel (ex.: 16,3 L/100 = 6,13 km/L). Não alterar Trip B nem o histórico.
4. Testes android/app/src/test/java/br/os308/shell/vehicle/Frame0x33DecodeTest.java com os 3 quadros reais do relatório (FD0E33FFFF008C199900000000007D → instantâneo null, autonomia 140; FD0E330030008C19990000000000AF → 4,8 L/100, 140; FD0E33003C008219990000000000B1 → 6,0 L/100) e conversão km/L do 0x34 FD093400A3000E0003F1 (3 km, 16,3 L/100 = 6,13 km/L, 14 km/h). Confirme a autonomia pelo relatório; se o byte de autonomia divergir, siga o relatório.
Arquivos: decodificador 0x33 (arquivo existente que trata 0x33/0x34), VehicleSnapshot (se precisar de campos), cartões do computador de bordo (só origem/selo), android/app/src/main/java/br/os308/shell/screens/TripAbScreen.java, android/app/src/test/java/br/os308/shell/vehicle/Frame0x33DecodeTest.java
