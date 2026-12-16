REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C11c — 308 Audio: indicação "Personalizado" após ajuste manual (AU-08)
Contexto: os presets do app (Audio308Presets) são macros aplicados por Audio308Pane.applyPreset(name) (linha ~814). Um ajuste manual de graves/agudos já faz a central ir para mcu_eq=0 pelo próprio comando de tom (ver Audio308ViewModel.planManualNativeEdit/presetAfterManualEdit — prontos e testados; use presetAfterManualEdit).
Fazer em android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java:
1. Campo private String activePreset = null. Em applyPreset(name), após o envio, activePreset = name.
2. Onde o usuário move os faders de graves/agudos (callback que enfileira o envio de tom; procure faders[0]/faders[1] e o listener) — e SOMENTE no ajuste manual, não quando applyPreset atualiza os faders por código — fazer activePreset = Audio308ViewModel.presetAfterManualEdit(activePreset) (null continua null).
3. Destacar o botão do preset ativo em presetBtn (setSelected(true) no índice de Audio308Presets.NAMES igual a activePreset, false nos outros) e, quando activePreset == ParamEdit.CUSTOM, mostrar via say(...) uma vez "Personalizado: preset <anterior> preservado; toque nele para voltar". Atualize o destaque dentro de paint() ou syncControls() (o que já repinta os botões).
4. Não envie tipo 5, não mude layout, não toque no fluxo de Desfazer/Salvar.
Arquivos: android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java
