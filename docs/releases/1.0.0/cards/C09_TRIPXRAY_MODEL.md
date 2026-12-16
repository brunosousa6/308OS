REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C09 — Raio-X da viagem: modelo de análise (CAN-19, domínio 22)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/22_RAIO_X_DA_VIAGEM.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/UX/04_RAIO_X_CARRO.md, android/app/src/main/java/br/os308/shell/vehicle/TripSegment.java, android/app/src/main/java/br/os308/shell/vehicle/MyTripRecorder.java (como segmentos/amostras são gerados), android/app/src/main/java/br/os308/shell/vehicle/MyTrip.java, android/app/src/main/java/br/os308/shell/vehicle/CalibrationLedger.java, classes DailyEconomy/EcoWeekly (procure com grep), android/app/src/main/java/br/os308/shell/screens/diag/TripXrayScreen.java.
Regras: NÃO criar novo armazenamento de viagens; só ler o que MyTripRecorder/MyTrip/repositórios já guardam. Não alterar consumo histórico.
Criar android/app/src/main/java/br/os308/shell/vehicle/TripXrayModel.java (Java puro, testável):
- entrada: lista de TripSegment (+ preço do combustível e referência semanal opcional);
- classificação de cada trecho: PARTIDA (primeiros 3 min ou motor frio se houver dado), URBANO, ESTRADA, MARCHA_LENTA, SEM_SINAL (lacuna de amostras), com limiares como constantes documentadas;
- totais: distância, tempo, tempo parado, litros, custo, consumo médio; top-3 trechos de maior consumo (L/100);
- cobertura: % de distância com dado OEM vs estimado vs sem sinal (use a origem que TripSegment já carrega; se não houver, marque ESTIMADO e diga isso no javadoc);
- comparação com média semanal (delta %) quando houver referência;
- resumo automático em pt-BR (2–3 frases, sem inventar dados ausentes);
- filtro por tipo de trecho; exportCsv() e exportJson() com cabeçalho/versão "xray/1".
Criar android/app/src/test/java/br/os308/shell/vehicle/TripXrayModelTest.java: classificação de cada tipo, lacuna vira SEM_SINAL, top-3, cobertura soma 100%, custo com preço, CSV/JSON estáveis, viagem vazia não quebra.
Arquivos: android/app/src/main/java/br/os308/shell/vehicle/TripXrayModel.java, android/app/src/test/java/br/os308/shell/vehicle/TripXrayModelTest.java
