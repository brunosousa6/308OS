REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C02 — Volante: evento tipado + normalizador (WH-02, WH-03, WH-08)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/13_WHEEL_CONTROL_V2.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CONTRATOS/wheel_event.schema.json, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/java/WheelRoutePolicy308.java,
android/app/src/main/java/br/os308/shell/keys/WheelGesturePolicy.java, android/app/src/main/java/br/os308/shell/keys/KeyEventAdapter.java, android/app/src/main/java/br/os308/shell/keys/KeyEventReceiver.java, android/app/src/main/java/br/os308/shell/keys/SteeringKeyMap.java, docs/releases/1.0.0/WHEEL_EVENT_CONTRACT.md.
Criar:
1. android/app/src/main/java/br/os308/shell/keys/WheelEvent.java: imutável, campos do schema (source NWD_BROADCAST|ANDROID_KEYEVENT|AA_ENGINE, rawCode, logicalKey, kind, tMs, seq, routeId). toJson() compatível com o schema.
2. android/app/src/main/java/br/os308/shell/keys/WheelEventNormalizer.java: converte cada origem (broadcast NWD já interpretado por SteeringKeyMap, KeyEvent Android keyCode, evento AA) em WheelEvent com logicalKey único.
   Dedupe entre rotas: mesma logicalKey vinda de outra origem em janela <= WheelGesturePolicy.DUP_MS => descartada com motivo "DUP_CROSS_ROUTE". Use a constante de WheelGesturePolicy (não duplique). Contador de descartes por motivo.
   Não substitui WheelGesturePolicy: só normaliza e deduplica; KeyEventAdapter NÃO é alterado neste cartão.
3. android/app/src/test/java/br/os308/shell/keys/WheelEventNormalizerTest.java: cada origem, dedupe cruzado, mesma origem não é dedupe cruzado, fora da janela passa, json válido (campos obrigatórios do schema).
Arquivos: android/app/src/main/java/br/os308/shell/keys/WheelEvent.java, android/app/src/main/java/br/os308/shell/keys/WheelEventNormalizer.java, android/app/src/test/java/br/os308/shell/keys/WheelEventNormalizerTest.java
