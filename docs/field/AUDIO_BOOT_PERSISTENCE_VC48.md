# Áudio nativo após reinício: causa e plano de prova (vc48, T09)

Análise offline em 2026-12-12. Nada foi executado na central.

Fontes: `com.nwd.setting.service` decompilado (`diagnostics/nwd_re/session_20261127_121524_full`) e o `/nwdappconfig/app/UartConfig.ini` **coletado da própria central** (`diagnostics/session_20261127_175531/vendor_files`).

## Causa

O serviço de ajustes da NWD tem uma chave de memória de áudio, e ela não está configurada nesta central.

| Passo | Evidência | Classificação |
|---|---|---|
| `mFirstInit` nasce `true` | `McuAudioManager.java:74` | confirmado (código) |
| Só muda se `UartConfig.ini` tiver `audio_param_memory` | `McuAudioManager.java:1070-1083` | confirmado (código) |
| O arquivo lido é `/nwdappconfig/app/UartConfig.ini` | `system/platform.prop:15` (`ro.nwd.config.path`) | confirmado (imagem) |
| A chave não existe no arquivo da central | cópia coletada em 2026-11-27, idêntica à da imagem S212101 | confirmado (arquivo) |
| Então, a cada partida do serviço: preset = 1, fader = 7, balanço = 7, loudness = 0 | `McuAudioManager.java:540-552` | confirmado (código) |
| É isso que se ouve depois do reinício | falta o antes/depois em campo | **provável** |

Detalhes que importam:

- **Graves, médios e agudos não se perdem em `Settings`.** Eles ficam gravados, mas inativos: com preset 1 a NWD aplica 7/7/7. A coleta de campo de 2026-12-10 mostra exatamente essa combinação (`mcu_eq=1`, `mcu_bass=12`, `mcu_treble=10`, `mcu_tenor=6`). Comparar só os três tons daria "nada mudou".
- **Grave pesado** (`mcu_heavy_bass`): o valor continua em `Settings`, mas `initVolume` não o reenvia ao hardware no ramo `arm_ctrl_ic` (`:596-599` enviam só 5, 17, 12 e 13). Se o circuito perde o valor sem energia, a tela mostra um número que não está ativo. Não verificado.
- `init()` roda de novo em `ACTION_INIT_FINISH` (`SettingManager.java:375-376`). Da segunda vez em diante ele relê `Settings`, sem zerar. Uma reaplicação feita depois da estabilização não deve ser desfeita por ele.
- `BOOT_COUNT` existe nesta central (`boot_count=220` na coleta de 2026-12-10).

## Hipóteses do pacote

| ID | Situação |
|---|---|
| A-H1 (a NWD volta ao preset padrão) | **confirmada em código e configuração**; falta o registro em campo |
| A-H4 (preset sobrepõe os tons) | confirmada em código; explica por que os tons parecem intactos |
| A-H5 (corrida no boot) | tratada: 15 s mínimos, serviço de som da NWD de pé e três leituras iguais. `mcu_state=1` sozinho não serve: ele fica gravado do boot anterior (visto no emulador) |
| A-H2 (`Settings` certo, hardware diferente) | em aberto, sobretudo para o grave pesado |
| A-H3, A-H6, A-H7 | sem evidência a favor |

## Limite conhecido da vc48

A restauração compara `Settings` com o perfil e só envia o que difere. A exceção são os três tons: se o perfil é personalizado e a central está em outro preset, eles são reenviados mesmo com `Settings` igual, o que cobre o reset descrito acima. Isso resolve H1 e H4. Não resolve H2: se a leitura já coincide, nada é enviado, nem pelo botão "Aplicar meu som". Para testar H2 no grave pesado, mude o valor em um ponto na tela da NWD, volte ao valor original e compare o som.

## Alternativa na origem (proposta, não executada)

Acrescentar `audio_param_memory=1` ao `UartConfig.ini` faria a própria NWD guardar preset, fader, balanço e loudness, sem reaplicação pelo app. Exige gravar em `/nwdappconfig`, o que está fora desta esteira. Precisa de backup do arquivo, ensaio e autorização próprios. É a candidata mais simples se a ROM 0.9 vier a tratar de áudio; não pede mudança de HAL nem de kernel.

## Roteiro em campo (carro parado)

1. Confirmar um único processo `br.os308.shell` (O-08).
2. Ajustar o som na NWD e rodar `coleta_audio_readonly.ps1 -Live` (só leitura): estado E1.
3. No 308 OS: Capturar o som atual, ouvir, "Ouvi e confirmei este perfil". Deixar a restauração **desligada**.
4. Reiniciar a central e coletar em +5, +15, +30, +60 e +90 s: E2 e E3. Esperado pela análise (com a restauração desligada): `mcu_eq=1`, `mcu_fader=7`, `mcu_balance=7`, `mcu_state_equal=0`.
5. Tocar "Aplicar meu som" e dizer se o som voltou.
6. Ligar a restauração e reiniciar: E4, mais E5 um minuto depois. Conferir `logcat -s 308os.audio.boot`: uma tentativa só.
7. Desligar a restauração, reiniciar e conferir que nada foi enviado.
8. Repetir com FM, Bluetooth e Android Auto, e com ACC desligado/ligado.

| Etapa | preset | graves | médios | agudos | grave pesado | fader | balanço | loudness | som (usuário) |
|---|---|---|---|---|---|---|---|---|---|
| E1 antes (2026-12-13) | 0 | 11 | 7 | 10 | 14 | 7 | 7 | 1 | |
| E2 `init audio` (logcat) | 1 | 7 | 7 | 7 | 14 | 7 | 7 | 0 | |
| E3 NWD pronta | | | | | | | | | |
| E4 após restaurar | | | | | | | | | |
| E5 ~5 min depois (`Settings`) | 0 | 11 | 7 | 10 (hardware: 7) | 14 | 7 | 7 | 1 | aguarda o usuário |

Resultado de 2026-12-13: H1 confirmada em campo. Houve também a corrida A-H5: o agudo foi enviado 0,45 s antes do `init audio` e sobrescrito no hardware, com `Settings` correto. Corrigir na vc49.

## Decisão sobre a ROM

Pela análise, o APK é suficiente para H1 e H4. A ROM 0.9 só entra se E4/E5 falharem ou se H2 se confirmar.
