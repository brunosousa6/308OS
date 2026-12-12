# Agente A — Som nativo persistente após reboot

**Modelo:** Claude Sonnet · **Esforço:** alto · **Branch/worktree:** `feat/vc48-audio-restore` · **Base:** main vc47 SHA `0d70d5f...` atualizado pelo Opus.

## Missão
Executar exatamente `04_AUDIO_CAUSA_RAIZ_E_CAPTURA.md` e `05_AUDIO_RESTORE_BOOT_RECEITA.md`. NÃO criar novo DSP ou mexer em HAL do Android. Integração efetiva entre perfil nativo capturado e boot estável da NWD. Padrão **nenhum comando automático** até usuário confirmar perfil, autorizar e dispositivo real passar gates.

## Posse de arquivos

- `android/app/src/main/java/br/os308/shell/media/NativeAudioStateRepository.java`
- `android/app/src/main/java/br/os308/shell/media/NativeAudioBootPolicy.java` (novo)
- `android/app/src/main/java/br/os308/shell/media/NativeAudioBootCoordinator.java` (novo)
- `android/app/src/main/java/br/os308/shell/media/NativeAudioBootPrefs.java` (novo)
- `android/app/src/main/java/br/os308/shell/media/NwdMediaControl.java`
- `android/app/src/test/java/br/os308/shell/media/NativeAudioStateRepositoryTest.java` (estender)
- `android/app/src/test/java/br/os308/shell/media/NativeAudioBootPolicyTest.java` (novo)
- `android/app/src/test/java/br/os308/shell/media/NativeAudioBootCoordinatorTest.java` (novo)

**Não editar `EqScreen.java`**: será exclusivo do agente UI após contrato publicado. **Não editar `MainActivity.java` sozinho**, marcar interface de `coordinator.onLauncherReady` para o Opus integrar no ponto correto.

## Ordem exata

1. Ler política de `eqBlockReason`, Snapshot e `NativeAudioStateRepository.run()` atual.
2. Criar teste RED: auto-boot com `apply()` sobrescreveria `prevStore`; corrigir sem mudar `apply()` do usuário.
3. Implementar `NativeAudioBootPolicy` (referência compilada no pacote) com `enabled`, perfil, hash/fingerprint, token real de boot, dono do processo, mcu_state, arm_ctrl_ic, reverse/call, 3 snapshots estáveis.
4. `NativeAudioBootPrefs` store independente; `commit()` antes de qualquer tx; se faltar boot token, não enviar.
5. Criar caminho separado `applyAfterBoot()`, com `nwd_native_boot_before`, sem escrever o `nwd_native_prev` manual.
6. Criar mecanismo de confirmação de **perfil capturado diretamente na NWD**, sem precisar que o 308OS antes faça envio artificial: validar leitura de volta, hash e confirmação explícita do usuário.
7. Coordenar apenas um worker, com reconhecimento de NWD estabilizada, sem polling ocupado ou UI bloqueada.
8. Cancelar/abortar se ré ou chamada/ACC mudarem no meio; evitar qualquer reenfileiramento agressivo.
9. Executar 24 testes A01–A24, registrar saída. `eqSetAudioParam(tx6)` via guarda somente; `tx31` não entra.
10. Escrever `RELATORIOS/AGENTE_A_RESULTADO.md`: métodos alterados, padrões de boot, testes e gates `SOFTWARE` versus `CAMPO`.

## Rejeitar explicitamente

- `apply()` chamado em `onCreate` sem policy;
- Settings.System `.putInt()` direto;
- automatizar sem opt-in;
- auto-restore sobrescrevendo `nwd_native_prev`;
- simular que `Settings.System` refletido prova efeito sonoro;
- instrução de `adb shell su`/`setprop` sem ensaio controlado;
- projeto paralelo `AudioManager` que ignora a NWD.
