REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C16 — UX pendente (UX-05, UX-09, UX-12; corretivo §8)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/AGENTES/F_UX.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/UX/03_AUDIO_CONEXOES.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/26_ERGONOMIA_MODO_CONDUCAO.md, docs/field/VC43_CORTES_TEXTO_20261211.md, android/app/src/main/java/br/os308/shell/screens/HomeScreen.java, android/app/src/main/java/br/os308/shell/screens/CockpitVehicleStage.java (procure com grep; cartão Aberturas), o tema (procure ThemePrefs/Theme/Palette) e a tela de Conexões (ConnectionsViewModel e sua View).
Regras: NÃO redesenhar Home nem Cockpit V3; preservar seta de navegação, ECO, mídia e dados de viagem; navegação entre telas sem reiniciar o AA.
Fazer:
1. UX-09: cartão Aberturas sem corte da 2ª linha em 1024x600 e escalas de fonte 0,85/1,0/1,15/1,3 (ajuste maxLines/autoSize manual por medição de texto, sem libs).
2. UX-05: alertas discretos de falha OBD e Bluetooth na Home (chip pequeno no canto já usado para avisos; some sozinho quando recupera; toque abre Conexões). Sinais: procure o estado do OBD (ObdManager/ObdState) e do BT/SPP já existentes. Também exibir o alerta na própria tela de Conexões com o último motivo e atalho "ver na BlackBox" (abre a tela blackbox).
3. UX-12: tema claro e escuro consistentes nas telas novas (WheelControlScreen, BlackBoxScreen, TripXrayScreen, ElectricHealthScreen): troque cores fixas pelas do tema; fallback para 800x480 (layout não quebra: colunas viram rolagem).
4. Teste JVM da lógica de alerta (aparece após N falhas / some ao recuperar) em android/app/src/test/java/br/os308/shell/screens/HomeAlertModelTest.java (extraia HomeAlertModel.java).
Arquivos: android/app/src/main/java/br/os308/shell/screens/HomeScreen.java (só chip de alerta), cartão Aberturas (arquivo onde estiver), tela de Conexões (só alerta), android/app/src/main/java/br/os308/shell/screens/HomeAlertModel.java (novo), as 4 telas diag (só cores/layout), android/app/src/test/java/br/os308/shell/screens/HomeAlertModelTest.java
