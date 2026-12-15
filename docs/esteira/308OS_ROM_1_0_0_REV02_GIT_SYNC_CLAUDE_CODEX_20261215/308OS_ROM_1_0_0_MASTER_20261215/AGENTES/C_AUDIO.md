> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente C — 308 Audio final e Smart Audio
MODEL Sonnet high, WORKTREE worktrees/rom100-audio. OWNER `screens/audio`, `audio`, `media/NativeAudio*`, `media/NwdMediaControl` sob contrato; nao tocar AA AIDL simultaneamente com B.

1. Integrar AudioProfileStore+NativeAudioStateRepository como perfil atomicamente commitado, com `CURRENT/PREVIOUS/PENDING`, hash e build fingerprint. Antigo dado vc51 migrado sem sobrescrever, teste de corrupcao e power-loss.
2. `Audio308Pane.undo()` deve reconstruir plano de restauracao com PRESET e LOUDNESS, alem HEAVY/BASS/TREBLE/TENOR/BALANCE/FADER, e DSP. Testes para atual preset0->1, 1->0, grave altera preset, loud 1->0 e volta; readonly readback.
3. Revisar `NwdEqBaseline.restorePlan`, `NativeAudioBootCoordinator` e `audio_param_memory` firmware; esperar NWD ready antes de aplicar, nao competir com inicializacao; proteger re/chamada. Testar repetibilidade de 5 boots no log e som.
4. Opcional tx7 getAudioParam(type) READ ONLY com timeout e sem travar UI para ativos de preset, compare Settings vs ativo, grade de hardware; nao habilitar tipos bloqueados.
5. Implementar Smart Audio com dono unico; adaptador AA SpeedVolumePolicy existente, AudioManager, NWD com teste por fonte. Desligar politica AA autonoma quando 308OS coordenador assumir, ou manter modo original quando feature OFF, jamais ambos. Histerese, rampa, manual override, fonte mutavel e sem som de chamada alterado.
6. UX 308 Audio: perfil, banda digital, hw real, Teste A/B, diagnostico de readback e indicadores de DSP somente em PCM, sem '31 bandas' fingidas. Conferir HPF 90Hz para fronts sem sub, se usado, e clipping.
7. Registrar `AUDIO_PROFILE_COMMIT`, `NWD_APPLY`, `NWD_READBACK`, `DSP_CLIP` no Blackbox quando E integrar.

**DONT:** escrever Settings.System como substituto de NWD; alterar sistema de chamada/FM em dsp de sessao; sobrescrever backup anterior no boot; UI verde so porque valores em Settings coincidiram.
