REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C11 — 308 Audio: preset ao mexer em graves/agudos (AU-08, domínio 16)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/16_AUDIO_308_FINAL.md, android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java, Audio308Presets.java, Audio308ViewModel.java, AudioProfileStore.java, android/app/src/main/java/br/os308/shell/audio/EqPresets.java, testes existentes em android/app/src/test/java/br/os308/shell/screens/audio/.
Requisito: quando o usuário altera graves, agudos ou outro parâmetro manual com um preset de fábrica ativo, o estado passa a "Personalizado" (HWPreset claim conforme domínio 16: graves/agudos manuais exigem preset 0/usuário no hardware NWD — confirme no domínio e no código qual comando já é enviado). O preset anterior não é sobrescrito; voltar ao preset restaura os valores dele. Salvar perfil guarda o personalizado.
Implemente a regra no ViewModel (não na View), reaproveitando o que existe. Teste em android/app/src/test/java/br/os308/shell/screens/audio/Audio308PresetClaimTest.java: preset ativo + graves => Personalizado + comando de claim enviado uma vez; voltar ao preset restaura; salvar perfil persiste.
Arquivos: android/app/src/main/java/br/os308/shell/screens/audio/Audio308ViewModel.java, android/app/src/main/java/br/os308/shell/screens/audio/Audio308Presets.java (se necessário), android/app/src/test/java/br/os308/shell/screens/audio/Audio308PresetClaimTest.java
