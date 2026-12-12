# A1 RED — restauração do som ao ligar (vc48, T02+T03+T04)

Data: 2026-12-12. Resultado de software na JVM (SIMULADO: `Central`/`Env` do teste não são a central); nada de hardware.

Comando: `./gradlew testEvalDebugUnitTest --tests 'br.os308.shell.media.NativeAudioBootRestoreTest.a1_*' --offline` (JDK 17).

Pré-condição do RED: esqueletos que COMPILAM (API final, corpos `throw new UnsupportedOperationException("RED")`), para o RED ser de
comportamento e não de compilação.

| Teste | Resultado | Leitura |
|---|---|---|
| `a1_current_behaviour_rebootResetsEq_andNothingRestoresWithoutApply` | PASSOU | Caracteriza a lacuna atual: depois que a NWD volta aos padrões, `mineMatchesCurrent == false` e o repositório não envia nada sem `apply()`. |
| `a1_bootRestore_afterNwdReboot_restoresConfirmedProfile_exactlyOnce` | FALHOU (`UnsupportedOperationException`, `setEnabled`/`applyAfterBoot` ausentes) | Passo A1.1-A1.3: não existe caminho que reponha o perfil. |
| `a1_onLauncherReadyTwice_sameInitialization_singleWindow_singleGroup` | FALHOU (idem) | Passo A1.4: idempotência de `onCreate` sem implementação. |
| `a1_toggleCannotBeEnabled_withoutExplicitAttestation` | FALHOU (idem) | Passo A1.5: não há atestado nem toggle com portão. |

Totais: 4 testes, 3 falhas, 1 passou. Log completo não anexado (somente linhas relevantes). Após a implementação ver o estado final no
relatório da sessão (suite `NativeAudioBootRestoreTest` inteira).

## Estado depois da implementação (GREEN)

`NativeAudioBootRestoreTest`: 58 testes, 0 falhas (inclui os 4 acima); `NativeAudioStateRepositoryTest`: 29, 0 falhas (inalterado).
Suite `testEvalDebugUnitTest` inteira (`--rerun-tasks`): 0 falhas. Uma execução anterior teve 1 falha em `ObdFieldModelTest`
(teste de tempo real do OBD, não relacionado; passou isolado e na reexecução completa).
Mutação feita só para provar o poder dos testes (revertida): sem a checagem de ré antes de cada tx 6, sem a marca "tentado" ou
gravando `nwd_native_prev` no boot, 9 testes A-ID falharam.
