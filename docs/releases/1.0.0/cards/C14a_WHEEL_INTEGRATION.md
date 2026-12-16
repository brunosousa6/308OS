REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C14a — Volante: ligar normalizador → interpretador → coordenador no fluxo real (WH-05/08/20/21, WH-11..15 reclassificar)
Leia (prontos, não reescreva): android/app/src/main/java/br/os308/shell/keys/WheelEvent.java, WheelEventNormalizer.java, WheelGestureInterpreter.java, WheelRouteCoordinator.java, WheelProfileStore.java. Fluxo atual: android/app/src/main/java/br/os308/shell/keys/KeyEventReceiver.java → KeyEventAdapter.java (usa WheelGesturePolicy, UD-08s) → ações de mídia/AA; MainActivity PREF_WHEEL_TYPED_BRIDGE (padrão true) envia ao AA pelo evento tipado do motor.
Fazer:
1. KeyEventAdapter passa a: normalizar (WheelEventNormalizer.fromNwd), alimentar WheelGestureInterpreter e despachar pelo WheelRouteCoordinator com resolver = WheelProfileStore (fábrica = comportamento vc102). Preserve EXATAMENTE o comportamento atual de 1 toque e 2 toques (testes existentes de KeyEventAdapter/WheelGesturePolicy devem continuar passando sem alteração de asserts). Volume/mudo/telefone continuam passando ao nativo sem consumo.
   LATÊNCIA: se o perfil NÃO tem ação para DOUBLE/MULTI/LONG daquela tecla+fonte (caso de fábrica), cada toque age IMEDIATAMENTE como na vc102 (sem esperar GROUP_WINDOW_MS); só quando houver gesto configurado a ação espera o fechamento da janela. Teste isso.
2. Eventos AA/KeyEvent Android que já chegam ao Shell (procure onKeyDown/dispatchKeyEvent em MainActivity e o caminho do aaengine) passam pelo mesmo normalizador (dedupe cruzado).
3. Registro de decisões do coordenador → BlackBoxBus (tipo "WHEEL", campos origem/destino/latência/motivo) e acessível por um getter estático para a tela.
4. Singleton/holder simples (WheelControl.get()) que expõe normalizer, coordinator, profileStore e últimas decisões, criado em MainActivity onCreate.
5. Ajuste/adicione testes em android/app/src/test/java/br/os308/shell/keys/ para o fluxo integrado (1 toque, 2 toques, 3 toques irregulares, segurar, volume passthrough, dedupe NWD+AA).
Arquivos: android/app/src/main/java/br/os308/shell/keys/KeyEventAdapter.java, android/app/src/main/java/br/os308/shell/keys/WheelControl.java (novo), android/app/src/main/java/br/os308/shell/MainActivity.java (só criação do WheelControl e encaminhamento de KeyEvent), android/app/src/test/java/br/os308/shell/keys/WheelIntegrationTest.java
