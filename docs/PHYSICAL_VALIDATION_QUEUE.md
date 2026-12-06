# Fila única de validação física (bloqueios Tipo C)

Política: `docs/DIRETRIZES_ESTEIRA.md`, Complemento 5. Cada item: o que validar, por quê, como (procedimento já preparado),
pré-requisito, risco. Nada aqui é executado na fase offline. Itens Tipo D ficam em seção própria e **não** são executáveis.

## Tipo C — aguardando sessão física
| # | Item | Hipóteses preservadas | Procedimento preparado | Risco |
|---|---|---|---|---|
| C-01 | Tipo do chip DRAM (marcação no PCB ou log do boot0 pela UART0); antes, só leitura: nível/pull de PB17 e PH8, DCDC5 após boot a frio | DDR3 **preferida (provável)**: PH8=0 no boot0 × PH8 vivo `lo`, DCDC5 1,5 V × LPDDR3 (DTB `dram_type=7`, não lido pelo boot0) | ver `docs/firmware/DRAM_PMIC_REPORT.md` | nenhum (só leitura/visual) |
| C-02 | Canal do backlight | PWM0/PB2 × PWM1/PB3 | variantes de DT, backlight desligado por padrão | baixo (só em bancada) |
| C-03 | Ler `FEATURE_SWITCH` (settings DB) e estado dos pacotes NWD, só leitura pela guarda | candidatos a desativar do B2 (dvd, tv, preview360, hdback.catchpic, chrome, youtube) só com a lista do fabricante confirmada | `docs/firmware/NWD_DEPENDENCY_GRAPH.md` | nenhum (só leitura) |

## Tipo D — bloqueado (risco irreversível)
| # | Operação | Motivo |
|---|---|---|
| D-01 | Gravar qualquer SPL/U-Boot mainline (variantes LPDDR3/DDR3) | DRAM não verificada; SPL **desliga** ALDO1/DLDO1-3/ELDO1/ELDO3 ativos (axp_set_*(0) = disable, verificado no código 5508406) |
| D-02 | Alterar tensões do AXP221s | sem datasheet de placa nem medição |
| D-03 | Flash/escrita em partições, boot0, env, MCU | fase offline |
