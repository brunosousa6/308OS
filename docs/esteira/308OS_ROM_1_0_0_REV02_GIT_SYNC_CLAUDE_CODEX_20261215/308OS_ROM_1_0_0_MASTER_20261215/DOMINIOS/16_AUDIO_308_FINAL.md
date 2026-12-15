> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# 308 Audio v1 — fim da tela NWD para uso normal

### Objetivo
`Audio308Pane` vira interface real definitiva. Manter `com.nwd.audioset` instalado como backend/fallback, mas retirar seus botoes visiveis/atalhos de usuario; nao desativar dependencias NWD ate testes, preservar radio e chamada. A ROM inicializa 308 Audio sem interferir no canal nativo antes de boot estar pronto.

### Correcoes dirigidas a codigo
- `Audio308Pane.undo()`: antes de aplicar, guardar snapshot completo de NWD (preset mcu_eq 0..5, loudness, heavy, treble, tenor, bass, fader, balance) e DSP; no desfazer restaurar **preset antes dos tons** de acordo com `NwdEqBaseline.restorePlan` e evitar que um tone mude preset 1..5 para personalizado 0; restaurar loudness sempre que alterou. Marcar operacao parcial se readback divergir.
- `screens/audio/AudioProfileStore` e `media/NativeAudioStateRepository`: unificar perfil visto na UI com perfil consumido pelo `NativeAudioBootCoordinator`, usando `ProfileTransaction {uuid,ver,nativeSha,dspSha,bootAck,previous}`. Fluxo `prepare writes -> readback -> commit pointer -> boot profile activated`; se commit falhar, volta ao anterior.
- `NwdMediaControl` e `NwdMediaGuard`: investigar `tx7 getAudioParam(type)` read-only via `NwdMediaBinderLink`; quando valido, mostrar `ativo` vs `salvo`. Settings.System refletido nao prova hardware nem efeito audivel.
- Manter `tx6` controles reais: 0 treble, 1 tenor, 2 bass, 5 preset, 7 `mcu_heavy_bass`, 12 fader, 13 balance, 17 loudness. `mcu_heavy_bass` e Grave pesado OEM e NAO e BassBoost digital. `tx31` bandas sem a capacidade de hardware nao viram 31-band hardware ficticio.
- DSP local/AA: `BassBoost`, loudness digital e HPF so em PCM que o 308OS processa. FM/HFP/BT NWD nao passam necessariamente por esse DSP. Preservar clipping protection e faixa segura sem subwoofer. Evitar controle global como AudioEffect sessao 0.

### Experiencia de produto
Tela tabs `Hardware | Digital | Perfis | Diagnostico`, fonte ativa sempre visivel, labels `COMPROVADO_ATIVO`, `REFLETIDO`, `SOLICITADO`, `NAO_SUPORTADO`; curva ilustrativa distinguida da real. Botao A/B = comparar perfil atual com anterior com nivel equivalente, compensar volumes para nao confundir 'mais alto' com 'melhor'. Botao Desfazer claro e persistente na sessao.

### Testes
30 mudancas de preset/loudness/sons no AVD, 5 boots fisicos, FM/A2DP/AA/player, chamadas/re, test A/B; capturar Settings antes/depois e log NWD com horario monotonic; nao escrever enquanto NWD ainda reconfigura. Nenhuma alteracao em chamada/re, boot nao sobrescreve perfil de referencia manual.
