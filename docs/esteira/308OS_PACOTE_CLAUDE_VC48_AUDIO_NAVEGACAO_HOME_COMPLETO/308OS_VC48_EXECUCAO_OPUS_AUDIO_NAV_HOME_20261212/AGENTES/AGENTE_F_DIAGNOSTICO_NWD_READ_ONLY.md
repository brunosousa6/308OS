# Agente F — Engenharia reversa da inicialização NWD (somente leitura)

**Modelo:** Claude Sonnet · **Esforço:** médio/alto · **Branch/worktree:** docs separadas, sem código de envio.

## Missão
Encontrar origem real da perda de ajustes no reboot usando **logs preexistentes e coletas read-only**, sem especular que a culpa é do driver.

## Fontes locais

- `docs/research/AUDIO_NATIVE_PATH.md`
- `docs/research/NWD_AUDIO_KEYS_CONTRACT.md`
- `docs/field/AUDIO_BORDO_2026-12-08.md`
- `diagnostics/nwd_re/session_20261127_121524_full/jadx` se existir localmente
- `diagnostics/session_20261127_121524_full/vendor_files/system` se existir localmente
- `diagnostics/campo_20261210_rom08/` e o próximo conjunto do usuário

## Receita

1. Mapear sequência `SettingManager`/`OsSystemVolumeManager`/`McuAudioManager` no boot e reinício do serviço; diferenciar reset de volume/fonte de reset de EQ.
2. Encontrar onde `mcu_eq`, `mcu_bass`, `mcu_treble`, `mcu_tenor`, `mcu_state_equal`, `dsp_eq_*` são salvos/restaurados.
3. Comparar valores lidos no Android e efeito sonoro relatado antes/depois (se disponível).
4. Localizar `arm_ctrl_ic` e maxes no firmware real. Sem `arm_ctrl_ic=1` não sugerir comandos tx6.
5. Registrar matrizes de evidência CONFIRMADO / PROVÁVEL / NÃO VERIFICADO com caminhos/linhas e horário do evento.
6. Propor teste A/B por fonte: FM, BT, AA, player local; preservar chamada/ré.
7. Dar ao Opus decisão ROM 0.9: necessária? qual arquivo/serviço, qual prova, rollback. Se não comprovada, resposta **NÃO JUSTIFICADA**.

## Restrições

Nenhuma escrita em Settings, kernel, partição; nenhum reboot, nenhuma alteração de volume ou de mudo; nenhuma instalação. Se dados atuais forem insuficientes, fornecer plano de captura read-only por pessoa com a central estacionada e consentimento.
