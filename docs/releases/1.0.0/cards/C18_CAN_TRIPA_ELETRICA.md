REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C18 — CAN/Trip A/relógio/tensão: pesquisa + infraestrutura independente do hardware (domínios 18–21)
Regras extras: não invente mensagens CAN; consulta ≠ comando de reset; Trip B intocada; comandos não comprovados ficam desabilitados.
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/18_TRIP_A_CALIBRACAO.md, 19_CAN_RESET_TRIP_A.md, 20_RELOGIO_VISOR_SUPERIOR.md, 21_SAUDE_ELETRICA.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CONTRATOS/can_trip_a_reset_candidate.template.json, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/java/OemFuelWindow308.java, android/app/src/main/java/br/os308/shell/vehicle/command/*, android/app/src/main/java/br/os308/shell/vehicle/NwdTripFrame.java, NwdTripLog.java, CalibrationLedger.java, android/app/src/main/java/br/os308/shell/screens/diag/ElectricHealthScreen.java, docs/field/CAMPO_20261215_ROM09_NATIVEEXP.md (CanAllInOne v26.10.30A, CarInfo 143 campos com mEngineOil), diagnostics/re_tripbutton/.
Fazer:
1. Relatório docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md: (a) layout dos campos Trip A após o CanAllInOne novo e se o decodificador atual (vc54+) interpreta certo — e o que é "3, 6 e 14" relatado pelo usuário vs 5 km/15,0 L/100/17 km/h (hipóteses); (b) consumo instantâneo e autonomia originais: em que quadro/campo aparecem (evidência) ou o que falta; (c) protocolo de reset Trip A: candidatos com evidência, status; (d) relógio do visor superior: quem envia a hora (NWD→MCU→CAN?) e se há comando comprovado; (e) fonte de tensão elétrica válida (MCU/battery sysfs/quadro Raise/OBD ATRV) com evidência.
2. android/app/src/main/java/br/os308/shell/vehicle/ElectricHistory.java (Java puro): amostras de tensão com origem, mín/máx/média por ciclo de ignição, histórico dos últimos 30 ciclos em JSON via interface de persistência simples, evento para BlackBox quando < 11,8 V ou > 15,0 V (constantes); origem "SEM_FONTE" quando não houver leitura (nunca inventar valor). Teste android/app/src/test/java/br/os308/shell/vehicle/ElectricHistoryTest.java.
3. android/app/src/main/java/br/os308/shell/screens/diag/ElectricHealthScreen.java: mostrar ciclo atual (mín/máx/atual), histórico em barras simples e a origem do dado; sem fonte => mensagem clara.
Arquivos: docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md, android/app/src/main/java/br/os308/shell/vehicle/ElectricHistory.java, android/app/src/test/java/br/os308/shell/vehicle/ElectricHistoryTest.java, android/app/src/main/java/br/os308/shell/screens/diag/ElectricHealthScreen.java
