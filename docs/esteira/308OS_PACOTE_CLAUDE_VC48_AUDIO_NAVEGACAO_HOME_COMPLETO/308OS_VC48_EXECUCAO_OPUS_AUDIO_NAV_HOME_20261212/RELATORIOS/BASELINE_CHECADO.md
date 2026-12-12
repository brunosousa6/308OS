# Baseline conferida (T00, 2026-12-12)

| Item | Valor |
|---|---|
| HEAD de partida | `0d70d5f38dad9d194a584a816e8d3113cc31c373` (`main` = `origin/main`, conferido com `ls-remote`) |
| Versão | 0.14.5-alpha, versionCode 47 |
| CI da baseline | run `48878420671`, success |
| Branch de trabalho | `feat/vc48-native-audio-boot-mini-navigation` |
| Disco C: | 22 GB livres (o CLAUDE.md ainda diz 77 GB) |

`validar_pacote.py`: a única falha é o smoke Java. O `java` do PATH é 1.8 e o `javac` usado é o 17 (class file 61). Problema do ambiente, não do pacote.

## Fatos do código que mudam a receita

1. **A navegação não chega à Home hoje.** `onNavigation` só sai por `showNotification`, que depende de `Settings.showNavigationNotifications`. O padrão é `false` e nenhum código do repositório o liga. Além disso, `INSTRUMENT_CLUSTER_NAVIGATION_STATE` e `CURRENT_POSITION` nunca passam por esse caminho. O evento tipado sai por `sendFullNavigationBroadcast`, que não depende da preferência.
2. **A manobra tipada já existe** em `NightOverlayState.NavigationIcon`. Não há segundo parser.
3. **Versão do AIDL:** o Shell exige igualdade estrita de `PROTOCOL_VERSION`, e o motor `:aa` vai no mesmo APK. Não existe combinação v6/v7, então não há fallback a implementar.
4. **`effectStore` é apagado em toda aplicação** (`NativeAudioStateRepository.run`). O atestado do usuário precisa de arquivo próprio.
5. **`ObdOwnership` só vira OWNER com o OBD em uso.** A restauração de áudio usa um socket abstrato próprio, com o mesmo padrão de backend.
6. **Caminhos congelados** (`tests/test_fe_frozen_paths.py`): `android/aaengine/` e `android/version.properties` mudam de propósito. A BASE precisa ser movida no fechamento.

## Comandos de teste

- `python -m unittest discover -s tests`
- `pwsh tests/test_scripts.ps1`
- `gradlew testEvalDebugUnitTest testLauncherDebugUnitTest :aaengine:testDebugUnitTest lintEvalDebug lintLauncherDebug`

## Risco principal

Nenhuma prova de laboratório demonstra efeito acústico nem eventos reais do Waze. Esses itens ficam `PENDENTE` de campo.
