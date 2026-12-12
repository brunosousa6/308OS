# 04 — Áudio nativo: hipótese de reset, investigação e captura antes/depois

## Objetivo de diagnóstico
Identificar **qual estado sonoro se perde** e **quem o reseta**. Não assumir que todo efeito visual de EQ é efeito no hardware; não confundir perda de preferências na NWD com perda das configurações no 308OS.

## Evidência de código já identificada

`docs/research/NWD_AUDIO_KEYS_CONTRACT.md` contém decompilação que aponta resets de volume/fonte/mudo no arranque de componentes NWD (ex.: `SettingManager`, `OsSystemVolumeManager`). O EQ nativo passa pelo serviço NWD, `SettingFeature`, `McuAudioManager` e uma camada de hardware que ainda necessita prova física. **Não há dump de antes/depois do reboot relatado pelo usuário neste pacote.**

### Árvore de hipóteses — colher evidência, não escolher por intuição

| ID | Hipótese | Como confirmar/refutar |
|---|---|---|
| A-H1 | NWD `SettingManager` restaura preset padrão após boot | Diff de `mcu_eq`, `mcu_bass`, `mcu_treble`, `mcu_tenor` depois de cada fase do boot; log de serviço |
| A-H2 | `Settings.System` mantém ajuste, mas hardware recomeça em outro estado | Chaves iguais, **som diferente**, reaplicação manual tx6 muda audivelmente |
| A-H3 | Perfil somente da aplicação NWD não é salvo/reconstruído corretamente | Comparar arquivo/prefs da NWD em bancada e leitura via `NwdEqBaseline` |
| A-H4 | Preset >0 sobrescreve tonalidades ajustadas individualmente | Capturar `mcu_eq` + tons antes/depois; lembrar `NwdEqBaseline.restorePlan` trata preset e tons de modo diferente |
| A-H5 | Ordem de boot/reinício de serviço causa corrida: o 308OS aplica cedo demais e NWD reseta depois | Registrar tempos `mcu_state`, `arm_ctrl_ic`, chaves de áudio e PID/serviço, aplicar só depois de estabilidade |
| A-H6 | O DSP do 308OS e o EQ nativo estão em cascata e o usuário percebe um reset | Comparar AA/FM/BT; verificar DSP de AA, modo `bypass`, sem ligar equalizadores duplos |
| A-H7 | Só a fonte de mídia muda e altera a percepção do som | registrar `mcu_current_source` no mesmo tempo; comparar fonte fixa |

## Protocolo de coleta — somente leitura

**Carro parado**; proprietário orienta a coleta. Não mudar áudio por script. Ferramenta fornecida: `SCRIPTS/coleta_audio_readonly.ps1`.

1. Com a central tocando na fonte escolhida e o ajuste bom, executar `coleta_audio_readonly.ps1` e salvar `ANTES_BOA_EQ`.
2. Registrar fonte, música/teste, volume **observado** (sem comando de alteração), se há chamada/ré, momento e os controles da interface NWD.
3. Capturar estado do 308OS em Som > `Meu som — Peugeot 308` — **somente leitura** primeiro.
4. Realizar reboot normal apenas se usuário autorizar e carro parado; o processo de coleta não reinicia a central.
5. Após a inicialização, coletar instantâneos por leitura passiva em `+5s`, `+15s`, `+30s`, `+60s`, `+90s` (a contar do instante em que a central permitir ADB). Em ambientes sem ADB, colher manualmente depois do boot.
6. Comparar chaves e registrar se o som realmente perdeu graves/médios/agudos, preset ou volume. Se perdeu no som mas não nas chaves, classificar como **H2 provável**, não 'persistência simples'.
7. Somente numa etapa de teste autorizada, usar o botão do 308OS `Aplicar meu som` e comparar; registrar se o serviço aceitou, publicou de volta e se o ouvido confirma.
8. Repetir separadamente **reboot Android**, **ACC desligado/ligado** e **reinício somente da app 308OS** — não presumir que os três são equivalentes.

## Campos obrigatórios da prova

`at_wall`, `at_elapsed`, `event` (ANTES / BOOT+N / APOS_APLICAR), `source`, `mcu_state`, `arm_ctrl_ic`, `mcu_eq`, `mcu_treble`, `mcu_tenor`, `mcu_bass`, `mcu_heavy_bass`, `mcu_fader`, `mcu_balance`, `mcu_state_equal`, `mcu_max_treble_tenor_bass_volume`, `mcu_max_balance_fader`, `mcu_current_source`, `key_bt_state`, `mcu_backcar_state`, `audible_difference`, `user_confirmed`.

Não incluir comandos de escrita no script de coleta. Se alguma chave devolver `null`/ausente, registrá-la como desconhecida e manter o gate fechado.

## Critérios para escolher solução

- Se H1 ou H5: implementar coordenador de restauração após READY, opt-in.
- Se H2: antes de automatizar, localizar reativação de hardware/NWD sem alterar volume; testar em bancada/usuário.
- Se H4: corrigir ordem de aplicação dos controles sem TX31; preservar preset e tonalidades corretamente.
- Se o EQ nativo não cobre todas as frequências desejadas: manter a curva de 31 pontos como **referência**, não criar '32 bandas NWD' falsas.
- Não usar root/scripts de boot adicionados à ROM como primeira solução.

## Evidência de campo que encerra a hipótese

O relatório deve conter `antes`, `depois`, `diferença`, `comando manual`, `resultado leitura`, `percepção audível`, `classificação`. Se antes/depois forem iguais e o som diferente, a **causa NÃO é simplesmente ausência de persistência dos valores em Settings**.
