REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C14b — Volante: tela de gerenciamento completa (WH-17, UX/01)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/UX/01_WHEEL_CONTROL.md, android/app/src/main/java/br/os308/shell/screens/diag/WheelControlScreen.java (atual, só leitura), android/app/src/main/java/br/os308/shell/keys/WheelControl.java, WheelProfileStore.java, WheelLearnSession.java, WheelRouteCoordinator.java (decisões), e uma tela existente bem acabada como referência visual (android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java ou android/app/src/main/java/br/os308/shell/screens/TripScreen.java) — use o mesmo helper ui (ui.dp, ui.row, cores do tema).
Fazer em android/app/src/main/java/br/os308/shell/screens/diag/WheelControlScreen.java (pode criar android/app/src/main/java/br/os308/shell/screens/diag/WheelLearnPanel.java):
- Aba "Botões": grade botão × fonte (AA, Rádio FM, Bluetooth, Mídia local) × gesto (curto, duplo, múltiplo, longo) com seletor de ação; volume/mudo/telefone aparecem bloqueados com selo "nativo".
- Aba "Aprender": assistente passo a passo sobre WheelLearnSession (pressione, confirme, timeout/pular, conflito, cancelar, salvar).
- Aba "Perfis": versão atual, histórico (rollback), "Restaurar original" com confirmação em 2 toques (sem dialog modal do sistema).
- Aba "Diagnóstico": últimas decisões (origem, tecla, gesto, destino, latência ms, motivo de descarte), contadores de descarte, exportar JSON (getExternalFilesDir("exports")).
- Selo discreto "Longo e múltiplo aguardam homologação no carro (WH-22)".
Regras: Views nativas, API 25, 1024x600, alvos >= 48 dp, sem cortes de texto, temas claro/escuro pelas cores do tema existente.
Arquivos: android/app/src/main/java/br/os308/shell/screens/diag/WheelControlScreen.java, android/app/src/main/java/br/os308/shell/screens/diag/WheelLearnPanel.java (novo, opcional)
