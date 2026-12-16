REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C12 — Botão do computador de bordo: 308OS permanece na tela atual
Leia seção A de docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md (a NWD faz startActivity explícito de com.nwd.can.setting/.ui.MainActivity ao receber a tecla interna 56; não dá para interceptar o broadcast).
Leia android/app/src/main/java/br/os308/shell/MainActivity.java (onResume/onPause/onStop, como a tela atual é guardada) e procure no Shell quem já ouve com.nwd.action.ACTION_START_NWD_ACTIVITY / key_top_app (grep); se ninguém ouve, crie o receptor.
Fazer:
1. android/app/src/main/java/br/os308/shell/navigation/BcReturnPolicy.java (Java puro): decide voltar ao 308OS quando: o Shell estava em primeiro plano (resumed) há <= 1500 ms, o app que subiu é com.nwd.can.setting, e o Shell NÃO lançou esse app nos últimos 5 s (o usuário abrindo o app NWD pelo 308OS deve funcionar). No máximo 1 retorno a cada 3 s (anti-loop). Pref "bc_keep_shell" padrão true.
2. Receptor + ação: ao decidir voltar, trazer o MainActivity de volta com FLAG_ACTIVITY_REORDER_TO_FRONT|NEW_TASK preservando a tela atual (não recriar; não reiniciar AA — confira que onNewIntent não troca de tela). Registrar evento "BC_RETURN" no BlackBoxBus.
3. Marcar no ponto onde o Shell abre apps NWD (procure startActivity para com.nwd.*) a chamada BcReturnPolicy.noteShellLaunched(pkg, now).
4. Teste android/app/src/test/java/br/os308/shell/navigation/BcReturnPolicyTest.java: retorno quando subiu sozinho; não retorna quando o Shell lançou; não retorna se Shell não estava no topo; anti-loop; pref desligada.
Javadoc: "implementado, aguardando homologação física"; o computador de bordo do painel (visor) não é afetado porque a tecla segue para a NWD normalmente.
Arquivos: android/app/src/main/java/br/os308/shell/navigation/BcReturnPolicy.java, android/app/src/main/java/br/os308/shell/MainActivity.java (registro do receptor e retorno), arquivos onde o Shell abre apps com.nwd.* (só a linha noteShellLaunched), android/app/src/test/java/br/os308/shell/navigation/BcReturnPolicyTest.java
