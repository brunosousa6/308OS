REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C06 — Volante: interpretador de gestos + coordenador único (WH-04, WH-05, WH-20, WH-21, QA-01)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/13_WHEEL_CONTROL_V2.md e 14_WHEEL_APRENDER_DIAGNOSTICO.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/java/WheelRoutePolicy308.java (+SelfTest), docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/EXEMPLOS/casos_volante.jsonl,
android/app/src/main/java/br/os308/shell/keys/WheelGesturePolicy.java (DUP_MS=40, HOLD_CADENCE_MS=260, HOLD_RUN_MIN=3), android/app/src/main/java/br/os308/shell/keys/WheelEvent.java, android/app/src/main/java/br/os308/shell/keys/WheelEventNormalizer.java, android/app/src/main/java/br/os308/shell/keys/KeyEventAdapter.java, seção C de docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md.
Fato de hardware (C05): o broadcast NWD NÃO tem key-up; segurar gera repetições a ~180–190 ms; toques humanos rápidos ficam tipicamente >=250 ms. Não invente key-up.
Criar:
1. android/app/src/main/java/br/os308/shell/keys/WheelGestureInterpreter.java: recebe WheelEvent (já normalizado) por logicalKey e classifica SHORT, DOUBLE, MULTI(n>=3), LONG.
   - intervalo <= DUP_MS: duplicata (ignora);
   - cadeia de intervalos <= HOLD_CADENCE_MS com >= HOLD_RUN_MIN eventos E cadência regular (desvio entre intervalos <= 60 ms e intervalo médio <= 220 ms) => LONG; 3 toques humanos com intervalos irregulares ou > 220 ms => MULTI(3), nunca LONG;
   - janela de agrupamento de toques: 450 ms (constante); emite o gesto ao fechar a janela (flush(nowMs) com relógio injetado);
   - teclas VOLUME_UP/DOWN/MUTE e CALL/ENDCALL: passthrough imediato (sem janela), marcadas NATIVE_PASSTHROUGH.
   - Javadoc: LONG/MULTI aguardam homologação física (WH-22).
2. android/app/src/main/java/br/os308/shell/keys/WheelRouteCoordinator.java: dono único do roteamento. Entrada: gesto + Role ativa (AA, FM, BT_NATIVE, LOCAL, CALL). Interface WheelActionResolver { String resolve(LogicalKey key, Gesture g, Role role); } com resolver padrão (SHORT NEXT/PREV = faixa; DOUBLE = 2 ações, como UD-08s; LONG = nada por padrão).
   Regras: volume/mudo/telefone NUNCA consumidos (sempre devolvidos ao nativo); em chamada ou ré só passthrough; NEXT/PREV com A2DP nativo conectado não reenvia ao AA (regra vc53 já existente — confira em KeyEventAdapter).
   Cada decisão gera um registro Decision {origem, logicalKey, gesto, destino, latênciaMs, motivoDescarte} entregue a um Listener (será a BlackBox/diagnóstico). Guarda as últimas 64 decisões.
3. android/app/src/test/java/br/os308/shell/keys/WheelGestureInterpreterTest.java e android/app/src/test/java/br/os308/shell/keys/WheelRouteCoordinatorTest.java (QA-01): curto, duplo, 3 toques irregulares = MULTI(3) e não LONG, segurar 8 eventos a 185 ms = LONG, duplicata 30 ms, volume passthrough, chamada bloqueia, A2DP não reenvia, latência registrada. Reaproveite casos de casos_volante.jsonl.
Não altere KeyEventAdapter nem WheelGesturePolicy neste cartão.
Arquivos: android/app/src/main/java/br/os308/shell/keys/WheelGestureInterpreter.java, android/app/src/main/java/br/os308/shell/keys/WheelRouteCoordinator.java, android/app/src/test/java/br/os308/shell/keys/WheelGestureInterpreterTest.java, android/app/src/test/java/br/os308/shell/keys/WheelRouteCoordinatorTest.java
