REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C11b — 308 Audio: tela usa a transição para "Personalizado" (AU-08, continuação do C11)
Leia android/app/src/main/java/br/os308/shell/screens/audio/Audio308ViewModel.java (métodos planManualNativeEdit e presetAfterManualEdit, já prontos e testados) e android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java perto da linha 863 (envio eqSetAudioParam ao mover graves/agudos/médios).
Fazer: no Audio308Pane, ao aplicar um ajuste manual de tom nativo, usar Audio308ViewModel.planManualNativeEdit(presetAtivo, model, type, value): enviar o command retornado (se não nulo) e, após sucesso, atualizar o preset ativo exibido para o retornado (ParamEdit.CUSTOM => rótulo "Personalizado", como os outros painéis já fazem com setName(ParamEdit.CUSTOM)). Persistir o preset ativo como hoje é persistido. Não mudar layout. Não enviar tipo 5.
Arquivos: android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java
