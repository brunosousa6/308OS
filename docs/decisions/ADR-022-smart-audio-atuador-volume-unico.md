# ADR-022 — Smart Audio: atuador de volume único (volume mestre NWD)

- Data: 2026-12-16 · Estado: ACEITA (pedido explícito do proprietário, pacote REV02 + corretivo REV03 §4)
- Contexto: o `SmartVolumeController` existia com sink nulo (não atuava). A guarda `test_rom05_readonly` proibia qualquer comando de volume pelo app desde a ROM 0.5.
- Evidência: `docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md` §B — `com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME` (`extra_volume` 0..40) é o caminho comprovado no código NWD (`SettingManager` → `McuAudioManager.setAudioParam(14)`), o mesmo usado pelas teclas de volume; leitura do nível por `mcu_system_volume` (`SettingTableKey`). Cobre FM, A2DP nativo e AA (mixagem pelo MCU). Não há setter de volume por fonte (FM/A2DP) comprovado.
- Decisão: `NwdMasterVolumeSink` é o ÚNICO arquivo autorizado a enviar esse broadcast; só atua com `smart_volume_mode != OFF`, teto +6 passos sobre a referência manual, rampa 1 passo/2 s, suspenso em chamada/ré/sem velocidade. A malha `SpeedVolume` do aaengine fica desligada quando o Shell é dono (`SpeedVolumeOwnership`, provider no processo `:aa`): nunca duas malhas.
- Guarda: `test_rom05_readonly` continua proibindo escrita de volume/mudo em todos os outros arquivos.
- Reversão: modo OFF (padrão) não envia nada; remover o sink volta ao estado anterior.
- Estado de homologação: implementada, aguardando homologação física (efeito por fonte e leitura de retorno).
