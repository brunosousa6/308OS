REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C10 — Smart Audio real: fonte ativa + atuador de volume + malha única (AU-11..14, domínio 17)
Leia: docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/17_SMART_AUDIO_VOLUME.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/java/SmartVolumePolicy308.java (+SelfTest), seção B de docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md,
android/app/src/main/java/br/os308/shell/audio/SmartVolumeController.java, android/app/src/main/java/br/os308/shell/audio/SmartVolumeCoordinator.java, android/app/src/main/java/br/os308/shell/MainActivity.java (installSmartVolume, linha ~731: hoje passa sink null),
android/aaengine/src/main/java/com/andrerinas/openheadunit/location/SpeedVolume.kt e SpeedVolumePolicy.kt, GpsLocation.kt.
Decisão do arquiteto (siga): atuador = volume mestre NWD via broadcast com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME (extra_volume int 0..40), já documentado em docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md; leitura do nível atual: procure no código/decompilado como o Shell ou a NWD expõe o nível (OsSystemVolumeManager / Settings / broadcast de mudança). Se não houver leitura comprovada, o atuador trabalha só com DELTA relativo ao último valor que ELE mesmo enviou e trata qualquer evento de tecla de volume do volante/painel como "manual" (nova referência).
Fazer:
1. android/app/src/main/java/br/os308/shell/audio/SmartAudioCoordinator.java: determina a fonte ativa (AA, FM, BT_NATIVE, LOCAL, NONE) a partir dos sinais já existentes (ProjectionHub/sessão AA, estado de fonte NWD/MediaHub, player local) — procure e reaproveite; expõe source() para o SmartVolumeController.Inputs. Fonte trocada => compensação volta a 0 e referência é relida.
2. android/app/src/main/java/br/os308/shell/audio/NwdMasterVolumeSink.java implementando o Sink do SmartVolumeController: limites (máx +6 passos sobre a referência, nunca > 40, nunca < referência), rampa 1 passo/2 s, histerese já do controller; recusa em chamada, ré, velocidade sem sinal (volta à referência com rampa). Interface Broadcaster injetável para testes.
3. Malha única: quando smart_volume_mode != OFF no Shell, o SpeedVolume do aaengine deve ficar desligado. Encontre a preferência/flag que liga SpeedVolume no aaengine e force OFF quando o Shell é dono (ou exponha método setEnabled(false) e chame-o). Documente no javadoc.
4. MainActivity.installSmartVolume: trocar o null pelo NwdMasterVolumeSink e usar SmartAudioCoordinator na source(). Modos OFF/LOW/HIGH já existem no controller: confirme que LOW/HIGH mapeiam para curvas diferentes da política de referência.
5. Testes: android/app/src/test/java/br/os308/shell/audio/NwdMasterVolumeSinkTest.java e android/app/src/test/java/br/os308/shell/audio/SmartAudioCoordinatorTest.java: rampa, teto, manual redefine referência, troca de fonte zera, chamada/ré/sem velocidade, OFF não envia nada, nunca duas malhas (aaengine desligado quando Shell ativo).
Arquivos: android/app/src/main/java/br/os308/shell/audio/SmartAudioCoordinator.java, android/app/src/main/java/br/os308/shell/audio/NwdMasterVolumeSink.java, android/app/src/main/java/br/os308/shell/MainActivity.java (só installSmartVolume), arquivos do aaengine estritamente necessários para o item 3, android/app/src/test/java/br/os308/shell/audio/NwdMasterVolumeSinkTest.java, android/app/src/test/java/br/os308/shell/audio/SmartAudioCoordinatorTest.java
