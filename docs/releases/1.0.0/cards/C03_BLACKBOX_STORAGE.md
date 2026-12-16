REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C03 — BlackBox: armazenamento persistente (BOX-04, BOX-13, QA-06 parte)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/15_BLACKBOX_DIAGNOSTICOS.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/java/BlackBoxRing308.java (+SelfTest), docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CONTRATOS/blackbox_event.schema.json,
android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxRing.java, BlackBoxEvent.java, BlackBoxBus.java, IncidentRecorder.java, BlackBoxRedactor.java (preserve todos; não altere).
Criar android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxStorage.java (java.io puro, sem Android, diretório raiz recebido no construtor):
- segmentos de operação normal em "normal/seg-<seq>.jsonl" com teto total 10 MiB (apaga os mais antigos);
- incidentes em "incidents/<id>/" (pre.jsonl, post.jsonl, meta.json) com teto 30 MiB e no máximo 10 incidentes (apaga o mais antigo inteiro);
- escrita atômica: grava "<nome>.part", fsync (FileOutputStream.getFD().sync()), renomeia; meta.json guarda sha256 de cada arquivo;
- recoverOnBoot(): .part órfão vira incidente "INTERRUPTED" (status interrupted=true) se tiver conteúdo, senão apagado; verifica sha256 e marca "corrupt" sem apagar;
- disco cheio (IOException no write): não lança para fora, conta falha e devolve false;
- thread-safe (synchronized ou lock único); limites como constantes públicas e construtor alternativo com limites menores para teste.
Criar android/app/src/test/java/br/os308/shell/diagnostics/BlackBoxStorageTest.java (TemporaryFolder): saturação dos 10 MiB/30 MiB, 11º incidente remove o 1º, 4 threads x 500 gravações sem perda/corrupção, .part interrompido recuperado, sha divergente marcado corrupt, IOException simulada (subclasse com hook) não propaga.
Arquivos: android/app/src/main/java/br/os308/shell/diagnostics/BlackBoxStorage.java, android/app/src/test/java/br/os308/shell/diagnostics/BlackBoxStorageTest.java
