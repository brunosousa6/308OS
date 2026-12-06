# Fila única de validação física (bloqueios Tipo C)

Política: `docs/DIRETRIZES_ESTEIRA.md`, Complemento 5. Cada item: o que validar, por quê, como (procedimento já preparado),
pré-requisito, risco. Nada aqui é executado na fase offline. Itens Tipo D ficam em seção própria e **não** são executáveis.

## Tipo C — aguardando sessão física
| # | Item | Hipóteses preservadas | Procedimento preparado | Risco |
|---|---|---|---|---|
| C-00 | **1ª pendência de segurança (2026-12-06):** rever `canapp_debug=1`; medir `files/nwdLog` de com.nwd.can.setting e `/sdcard/Logcat`; registrar se há upload (www.nwdcloud.com, CID do eMMC) — só leitura | upload independe de `canapp_debug` (código) | `docs/research/NWD_CANSETTING_RE_2.md` | privacidade |
| C-00b | 0.5.6/0.5.7: chamada curta com OBD aberto → "chamada detectada: socket SPP fechado de forma assincrona", sem tombstone novo do gocsdk_xr829, reabertura 10 s após o fim | 3/4/5 = chamada (código) | runbook | médio (GOC) |
| C-00c | Coletar `/cache/Carkit_Uninstall.ini` e `pm path` de Chrome/YouTube (só leitura) | lista efetiva ≠ cópia de /nwdappconfig | perfis ROM 7.1-0.4 | baixo |
| C-01 | Tipo do chip DRAM (marcação no PCB ou log do boot0 pela UART0); antes, só leitura: nível/pull de PB17 e PH8, DCDC5 após boot a frio | DDR3 **preferida (provável)**: PH8=0 no boot0 × PH8 vivo `lo`, DCDC5 1,5 V × LPDDR3 (DTB `dram_type=7`, não lido pelo boot0) | ver `docs/firmware/DRAM_PMIC_REPORT.md` | nenhum (só leitura/visual) |
| C-02 | Canal do backlight | PWM0/PB2 × PWM1/PB3 | variantes de DT, backlight desligado por padrão | baixo (só em bancada) |
| C-03 | Ler `FEATURE_SWITCH` (settings DB) e estado dos pacotes NWD, só leitura pela guarda | candidatos a desativar do B2 (dvd, tv, preview360, hdback.catchpic, chrome, youtube) só com a lista do fabricante confirmada | `docs/firmware/NWD_DEPENDENCY_GRAPH.md` | nenhum (só leitura) |

## Tipo D — bloqueado (risco irreversível)
| # | Operação | Motivo |
|---|---|---|
| D-01 | Gravar qualquer SPL/U-Boot mainline (variantes LPDDR3/DDR3) | DRAM não verificada; SPL **desliga** ALDO1/DLDO1-3/ELDO1/ELDO3 ativos (axp_set_*(0) = disable, verificado no código 5508406) |
| D-02 | Alterar tensões do AXP221s | sem datasheet de placa nem medição |
| D-03 | Flash/escrita em partições, boot0, env, MCU | fase offline |
