REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C04 — Docs de base (BASE-06, BASE-07, BASE-08)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/06_BACKLOG_EXECUTAVEL.csv (linhas BASE-06/07/08), docs/releases/1.0.0/RC1.md, TASKS.md (só o topo), docs/releases/1.0.0/DRIVE_OFFLOAD_lote1.tsv e lote2.tsv.
Criar:
1. docs/releases/1.0.0/OWNERS.md: tabela módulo/pasta -> responsável lógico (frentes A..G do pacote: Firmware, Wheel, Audio, Trip/CAN, BlackBox, UX, QA) cobrindo android/app (pacotes shell/*), android/aaengine, rom/, toolkit/, scripts/, tests/. Use 'git ls-files' para listar pastas reais.
2. docs/releases/1.0.0/STORAGE.md: onde estão as imagens/APKs/backups (firmware/builds/*, backups/apk/*, Drive G:\Meu Drive\308OS_arquivo_PC conforme os .tsv) com tamanho (use 'du -sh' ou equivalente só leitura) e sha256 quando já registrado em RC1.md. Não calcule hash de arquivos > 200 MB.
3. TASKS.md: inserir no TOPO uma seção "## Release 1.0.0 (REV02 + REV03 corretivo)" com link para docs/releases/1.0.0/BACKLOG_FECHAMENTO.csv e mover as tarefas antigas concluídas para uma seção "## Arquivo" no fim (não apagar nada).
Arquivos: docs/releases/1.0.0/OWNERS.md, docs/releases/1.0.0/STORAGE.md, TASKS.md
