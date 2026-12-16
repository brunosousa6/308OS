REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C20 — OBD: recuperação rápida após reinício da pilha BT (gocsdk) + evento BlackBox
Leia: docs/research/BT_HFP_RESTART_20261216.md (seções 1, 2 e mitigação: sinais de reinício — PID novo, socket_listener, connect_spp; OBD ficou 36,76 s sem resposta), docs/research/NWD_BT_SPP_OBD.md, o código de conexão OBD do Shell (procure ObdConnection/BluetoothTransport/ObdReleaseReceiver/BtAutoReconnect em android/app/src/main/java/br/os308/shell/), e android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxBus.java.
Fazer:
1. android/app/src/main/java/br/os308/shell/connections/BtStackRestartDetector.java (Java puro + adaptador Android fino): detecta reinício da pilha (socket OBD cai com IOException + adaptador continua ON + em até 3 s o SPP volta a aceitar, OU mudança de PID do processo gocsdk lida de /proc se legível sem root; use o que o app já tiver acesso; não use adb/su).
2. Ao detectar: publicar BlackBoxBus evento "BT_STACK_RESTART" (horário, motivo, tempo sem OBD), e pedir ao gerenciador OBD reconexão imediata com backoff curto (0,5 s, 1 s, 2 s, 4 s, máx 8 s) em vez do backoff longo atual — sem conflitar com BtAutoReconnect (um dono só da reconexão).
3. Medir e expor "tempo de recuperação do OBD" (último e média) para a tela de Conexões (getter).
4. Testes android/app/src/test/java/br/os308/shell/connections/BtStackRestartDetectorTest.java: detecção, backoff curto, sem detecção quando BT desligado pelo usuário, evento publicado.
Arquivos: android/app/src/main/java/br/os308/shell/connections/BtStackRestartDetector.java, o gerenciador OBD existente (só o gancho de reconexão rápida), android/app/src/test/java/br/os308/shell/connections/BtStackRestartDetectorTest.java
