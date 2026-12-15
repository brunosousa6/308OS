# 308 Audio - correcoes para incluir no APK da ROM experimental

## Problemas concretos no commit inicial (d27f55a)

1. `android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java`, metodo `undo()`: reenvia graves/agudos/fader/balanco, mas OMITE preset `mcu_eq` (tipo 5) e loudness (tipo 17). Com preset NWD ativo, mexer no tipo 0/2 forca modo personalizado, portanto nao retorna ao estado anterior.
2. O botao `Salvar Meu Som` usa `AudioProfileStore` (prefs `308os_audio_profiles`) e, separadamente, `NativeAudioStateRepository.capture()` que alimenta `NativeAudioBootCoordinator`; falha parcial pode deixar estado apresentado diferente do estado que restaura ao ligar.
3. `Audio308Pane.confirmHeard()` marca multiplos controles com um toque; isso e autoatesto da pessoa, nao prova acustica por controle. Texto precisa distinguir.
4. O readback atual usa `Settings.System`, que pode refletir memoria de graves/agudos de preset personalizado e nao o som ATIVO. NWD possui `SettingFeature` Binder tx 7 `getAudioParam(type)` no codigo analisado; nao esta usada pelo 308OS.
5. Bass Boost digital `:audiodsp` atua no player e audio MEDIA do Android Auto quando esta realmente na rota. FM e A2DP nativos sao diferentes e nao devem mostrar 'DSP aplicado'. `mcu_heavy_bass` tipo 7 nao prova Bass Boost nativo.
6. NWD redefine agudos e loudness no boot; vc49 corrigiu a corrida conhecida, preservar `NativeAudioBootCoordinator` como aplicador unico e testar nova ROM.

## Mudancas obrigatorias

AU-01. Criar teste puro do estado antes/depois para `preset 1..5`, `preset 0`, `loudness 0/1`. Ao pressionar `Desfazer`, voltar ao snapshot exatamente, preservando a ordem necessaria: restaurar preset por ultimo ou primeiro conforme comprovado pela NWD, sem alterar valor ativo com escrita residual. Nao considerar apenas igualdade do Settings, tambem comparar `getAudioParam` quando possivel.
AU-02. Snapshot completo inclui: EQ preset, agudos, medios se disponiveis, graves, fader, balanco, loudness, heavy_bass se modificavel e DSP local. Se algum elemento nao pode ser restaurado, a UI deve declarar 'reversao parcial' com detalhe e NAO marcar sucesso total.
AU-03. Criar operacao versionada unica `SaveProfileCoordinator` ou equivalente para gravar `AudioProfileStore` + `NativeAudioStateRepository` com staging/commit recuperavel. Ativar restauracao ao ligar somente apos perfil novo relido e atestado; em falha, manter perfil anterior de boot. Testar morte do processo entre cada fase e reentrada idempotente.
AU-04. Adicionar leitura tipada `NwdMediaControl.getAudioParam(type)` via Binder tx 7 SOMENTE leitura, com allowlist 0/1/2/5/12/13/17, timeout e erros explicitos, se o stub NWD realmente responder na central. Comparar leitura de 'ativo' vs 'gravado' e testar preset 1/2/3. Sem permissao/canal: fallback claro 'ativo nao confirmado' e nunca escrever Settings para simular leitura.
AU-05. Confirmar estado do DSP A/B: tela diz 'configurado, sem efeito (bypass)' e nunca 'aplicado' enquanto fora do caminho. Individualizar confirmacao por controle ou rotular 'marcado pelo usuario' (nao prova fisica).
AU-06. `NativeAudioBootCoordinator`: testar 5 boots FRIO + despertar de sono, ordem de init NWD, timeout, nao interferir com chamada/re/alteracao manual, manter ultimo resultado por controle. Sem reenvio automatico a cada troca de fonte.
AU-07. Testar volume baixo a medio e ouvir em FM, musica BT, Android Auto, player, mute/volante, balance/fader. Nao supor que EQ 31 bandas seja hardware nativo: mapa atual confirma 3 controles nativos e DSP digital parcial.
AU-08. Preservar `com.nwd.audioset` e `com.nwd.setting.service` no firmware; se quiser esconder apenas a Activity antiga, apos teste de audio usar o procedimento ADR-019, reversivel por `pm enable`.

## Criterios de pronto

- Undo volta a todos os parametros que a tela efetivamente modificou (ou explica o que nao pode reverter), com testes automatizados e de campo.
- `Meu Som` mostrado = `Meu Som` gravado = perfil que restaura ao boot, mesma versao/hash, inclusive apos falha de escrita ou reinicio.
- Boot nao retorna agudos para 7 apos aplicacao do perfil, validado por leitura e escuta em 5 boots.
- FM/BT/AA/Player rotulados conforme efeito realmente disponivel. Nenhum controle diz 'validado no hardware' por causa apenas de Settings.
- Tela 1024x600 sem cortes, botoes >=48dp, testes no AVD clicavel.

## Arquivos para ler antes

`docs/rom09/AUDIO_SOURCE_CAPABILITIES.md`, `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md`, `android/app/src/main/java/br/os308/shell/screens/audio/Audio308Pane.java`, `AudioProfileStore.java`, `Audio308ViewModel.java`, `android/app/src/main/java/br/os308/shell/media/NativeAudioStateRepository.java`, `NativeAudioBootCoordinator.java`, `NwdMediaGuard.java`, `NwdMediaControl.java`.
