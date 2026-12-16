REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C07 — Volante: perfis versionados + assistente de aprendizado (WH-16, WH-18)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/14_WHEEL_APRENDER_DIAGNOSTICO.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/UX/01_WHEEL_CONTROL.md, android/app/src/main/java/br/os308/shell/keys/SteeringKeyMap.java, android/app/src/main/java/br/os308/shell/keys/WheelEvent.java, android/app/src/main/java/br/os308/shell/core/KeyValueStore.java.
Criar (Java puro, sem Android, persistência via interface KeyValueStore existente ou uma interface mínima própria de String get/put):
1. android/app/src/main/java/br/os308/shell/keys/WheelProfileStore.java: perfil = mapa (logicalKey, gesto SHORT|DOUBLE|MULTI|LONG, fonte AA|FM|BT_NATIVE|LOCAL) -> ação (String id: NEXT, PREVIOUS, PLAY_PAUSE, VOICE, MUTE_NATIVE, NONE, OPEN_HOME, OPEN_NAV...). JSON com "schema":"wheel_profile/1", "version" incrementado a cada save, até 5 versões anteriores guardadas (rollback(versão)), restoreFactory() que volta ao padrão de fábrica (equivalente ao comportamento atual vc102). Volume/mudo/telefone não podem ser remapeados (save recusa). JSON inválido => carrega fábrica e registra motivo.
   Implementa interface resolve(key, gesture, role) compatível com: String resolve(WheelEvent.LogicalKey key, String gesture, WheelEvent.Role role).
2. android/app/src/main/java/br/os308/shell/keys/WheelLearnSession.java: assistente passo a passo: lista de botões a aprender; para cada um "pressione o botão" -> captura rawCode/keyType do evento NWD -> pede repetição para confirmar (2 capturas iguais) -> estado CONFIRMED; timeout 10 s => TIMEOUT com opção pular; conflito (rawCode já usado por outro botão) => CONFLICT; cancel() não altera nada; commit() devolve o SteeringKeyMap/aliases aprendidos para salvar. Máquina de estados explícita, relógio injetado.
3. Testes: android/app/src/test/java/br/os308/shell/keys/WheelProfileStoreTest.java (save/versão/rollback/fábrica/recusa volume/JSON corrompido) e android/app/src/test/java/br/os308/shell/keys/WheelLearnSessionTest.java (fluxo feliz, timeout, conflito, cancel).
Arquivos: android/app/src/main/java/br/os308/shell/keys/WheelProfileStore.java, android/app/src/main/java/br/os308/shell/keys/WheelLearnSession.java, android/app/src/test/java/br/os308/shell/keys/WheelProfileStoreTest.java, android/app/src/test/java/br/os308/shell/keys/WheelLearnSessionTest.java
