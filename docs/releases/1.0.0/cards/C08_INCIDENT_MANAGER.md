REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C08 — BlackBox: gerente de incidentes 5 min antes / 1 min depois (BOX-05, BOX-16, domínio 15)
Pré-requisito: android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxStorage.java (criado no C03). Pode ACRESCENTAR beginIncident(id, preJsonl) (grava pre.jsonl final + post.jsonl.part + meta com status open) e appendPost/finishIncident(id, postJsonl) (fecha atômico); recoverOnBoot já trata .part órfão como INTERRUPTED — preserve isso e os testes existentes.
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/15_BLACKBOX_DIAGNOSTICOS.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/UX/02_BLACKBOX.md, android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxRing.java, IncidentRecorder.java, IncidentTrigger.java, BlackBoxBus.java, BlackBoxExporter.java, DiagnosticsHub.java.
Fazer:
1. BlackBoxRing: capacidade até 4 MiB (contagem por bytes estimados de cada evento serializado) e janela de 5 min; preserve API atual (ajuste mínimo).
2. android/app/src/main/java/br/os308/shell/diagnostics/IncidentManager.java: trigger(IncidentTrigger, nota) => congela os últimos 5 min do ring em pre.jsonl, continua gravando 60 s em post.jsonl, fecha com meta.json (gatilho, horário, versão app, consentimento, hipótese de causa). Um incidente por vez; gatilho durante incidente aberto vira anotação. Relógio/scheduler injetáveis.
   Pausa de proteção (BOX-16): em ACC desligado ou energia baixa, fecha o incidente aberto imediatamente (sem perder pre) e para de gravar até ACC voltar.
   Consentimento: sem consentimento salvo, grava só eventos técnicos sem campos pessoais (use BlackBoxRedactor) e marca consent=false.
   Análise de causa: regra simples sobre eventos do incidente -> "correlação" (eventos próximos ao gatilho: queda BT, reinício nwdbt_main, OBD timeout, AA desconectado, tensão baixa) nunca "causa comprovada"; texto explica isso.
3. IncidentRecorder: delegar ao IncidentManager mantendo a API usada pelas telas.
4. Testes android/app/src/test/java/br/os308/shell/diagnostics/IncidentManagerTest.java: janela pre/post, gatilho duplo, ACC off fecha, sem consentimento redige, persistência via BlackBoxStorage, recuperação após "reboot" (novo IncidentManager sobre a mesma pasta lista o incidente interrompido), saturação do ring 4 MiB.
Arquivos: android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxStorage.java (só acréscimos), android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxRing.java, android/app/src/main/java/br/os308/shell/diagnostics/IncidentManager.java, android/app/src/main/java/br/os308/shell/diagnostics/IncidentRecorder.java, android/app/src/test/java/br/os308/shell/diagnostics/IncidentManagerTest.java (e ajuste de testes existentes de BlackBoxRing se quebrarem)
