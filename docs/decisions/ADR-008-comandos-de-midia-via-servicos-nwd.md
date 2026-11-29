# ADR-008 — Comandos de mídia e áudio pelos serviços da NWD

**Status:** aceito em 2026-11-29, por decisão do usuário ("siga"), depois da visita em que ele relatou que rádio, BT e equalizador não funcionam dentro do 308 OS. A validação física fica para a próxima visita, com o usuário ouvindo o resultado.

**Contexto.**
- O 308 OS virou a tela inicial (H5, 2026-11-29). A exibição de BT funciona (ADR-007), mas os comandos ainda abrem os apps da NWD.
- A análise em NWD_REVERSE_ENGINEERING §13 encontrou serviços da NWD, **exportados e sem permissão**, que os próprios apps dela usam e que **não montam quadro MCU**:
  - **BT:** `com.bt.BTFeature` tx 23 `playControl` → AT# na UART do módulo BT.
  - **EQ:** `SettingFeature` (setting.service) tx 6/31 → `Hardware.setAudioParamArm`, no ramo `arm_ctrl_ic==1`.
  - **Rádio:** sintonia pelo tuner do Allwinner (`NwdFmManager`).
- **Confirmado na central em 2026-11-29:**
  - `arm_ctrl_ic=1`, `audio_ic=1`, `arm_ctrl_dsp=0`;
  - `requestPlayControl command=1 → AT#MA` (arg 0 da UI);
  - com o rádio, `mcu_current_source=4` e `tuneStation=10230`, sem quadro MCU na sintonia;
  - com o Shell em primeiro plano, a fonte **continuou 4** (fecha o bloqueio 13.1(a)).

**Decisão.** É permitido **só** o que está abaixo. Tudo passa por um guarda puro (`NwdMediaGuard`), com lista de permissões por **descritor + tx + argumentos**, e testes negativos.
1. **BT música:** `com.bt.BTFeature` tx 23 com arg ∈ {0 alternar, 1 pausar, 2 próxima, 3 anterior}; tx 24 `isBTMusicPlaying` é leitura.
   - Guardas: `mcu_current_source==0`, `mcu_state==1`, `mcu_backcar_state!=1`, `key_bt_state!=5`, `key_bt_a2dp_state>=2`; intervalo ≥ 300 ms.
   - Args 2/3 são **prováveis** (AT# `MD`/`ME` não observados): ficam ligados, mas marcados para validar.
   - Bind com Intent explícito `com.bt.ACTION_START_SERVICE` (ele faz 7 consultas AT#, o que é aceito).
2. **Equalizador:** `SettingFeature` tx 6 com tipo ∈ {0 agudos, 1 médios, 2 graves, 5 preset, 7 grave pesado, 12 fader, 13 balanço, 17 loudness}; tx 31 só com bandas 11..20.
   - **Recusar tudo se `arm_ctrl_ic!=1`** (no outro ramo o mesmo Binder vira quadro MCU 13/x).
   - Valores dentro da faixa lida em `Settings.System` (`mcu_max_*`); fora dela, recusar.
   - Antes do primeiro ajuste, ler e guardar o estado atual (`Settings.System mcu_*`). Há botão "Restaurar como estava".
3. **Rádio:** **só com `mcu_current_source==4`** (o rádio já é a fonte; o Shell nunca troca a fonte).
   - Frequência: broadcast `com.nwd.action.radiowidget_request_frequence` (pedido de leitura, que faz a NWD reemitir `ACTION_SEND_RADIO_FREQUENCE_NEW`).
   - Sintonia: `com.nwd.action.ACTION_SET_RADIO_FREQUENCE` (`extra_radio_frequence` int, FM 8750..10800 em 10 kHz).
   - Seek, banda e predefinida: Binder `RadioFeature` tx 3/4/5/26. **Nunca** `registCallback` (dispara InitFM → quadro MCU), AMS, INTRO ou save.

**Continua proibido.**
- Troca de fonte (`ACTION_REQUEST_CHANGE_SOURCE`, `ACTION_A2DP_CONTROL_COMMAND`, `ACTION_APP_IN_OUT`).
- Volume e mudo, `setGainParam` (tx 8), `requestOSFactoryReset`, teclas e EMU.
- Discar e qualquer leitura de agenda ou SMS. Atender e desligar ficam para outro ADR (sem chamada observada ainda).
- Qualquer CAN/MCU direto.

**Consequências.**
- O Shell passa a **escrever em hardware por meio de serviço da NWD** (módulo BT, IC de áudio, tuner). A Vehicle API continua só leitura (ADR-004); isto vale só para mídia e áudio.
- **Riscos:** áudio mudo se a fonte mudar no meio, EQ com som distorcido, comando ignorado em silêncio. Mitigação: guardas, faixas, reversão do EQ e estado mostrado honestamente ("comando enviado; sem confirmação" até a NWD refletir).
- **Validação física:** cada comando com o usuário ouvindo. Logcat antes e depois, para conferir AT# e ausência de quadro MCU (`F0…` tipo 1/3/13).

**Revisitar quando:** a validação física contradisser a análise, ou se a NWD mudar os Binders.
