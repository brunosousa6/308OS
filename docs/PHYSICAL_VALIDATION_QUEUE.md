# Fila única de validação física (bloqueios Tipo C)

Política: `docs/DIRETRIZES_ESTEIRA.md`, Complemento 5. Cada item: o que validar, por quê, como (procedimento já preparado),
pré-requisito, risco. Nada aqui é executado na fase offline. Itens Tipo D ficam em seção própria e **não** são executáveis.

## Tipo C — aguardando sessão física
| # | Item | Hipóteses preservadas | Procedimento preparado | Risco |
|---|---|---|---|---|
| C-00 | **1ª pendência de segurança (2026-12-06):** rever `canapp_debug=1`; medir `files/nwdLog` de com.nwd.can.setting e `/sdcard/Logcat`; registrar se há upload (www.nwdcloud.com, CID do eMMC) — só leitura | upload independe de `canapp_debug` (código) | `docs/research/NWD_CANSETTING_RE_2.md` | privacidade |
| C-00b | 0.5.6/0.5.7: chamada curta com OBD aberto → "chamada detectada: socket SPP fechado de forma assincrona", sem tombstone novo do gocsdk_xr829, reabertura 10 s após o fim | 3/4/5 = chamada (código) | runbook | médio (GOC) |
| C-00c | Coletar `/cache/Carkit_Uninstall.ini` e `pm path` de Chrome/YouTube (só leitura) | lista efetiva ≠ cópia de /nwdappconfig | perfis ROM 7.1-0.4 | baixo |
| C-00d | **OBD (prioridade máxima, 2026-12-06):** instalar **0.6.2** (`backups/apk/23_launcher_482694394cbf.apk`; inclui 0.5.7/0.6.0/0.6.1); ligar o carro com o app rodando e medir ACC→1º DATA; ler `logcat -s obd2 308os.obd` (estados standby/waiting_goc/blocked) e o valor REAL de `settings get system mcu_state` com ACC e com motor ligado | só 0/1 observados; a 0.5.7 não bloqueia mais valor desconhecido. **2026-12-07: 0.6.2 instalada; `mcu_state=1` com motor ligado; start→1º DATA ≈17 s. Falta: ACC→1º DATA (ligar o carro com o app rodando) e `mcu_state` só com ACC** | runbook + este item | baixo (só leitura) |
| C-00e | ATDPN do ELM real após o 1º DATA (esperado "A"+dígito); 3 conexões seguidas confirmam o mesmo protocolo; só então avaliar ligar `obd_fixed_proto` e medir o ganho até o 1º DATA | protocolo NÃO presumido. **2026-12-07: 1ª conexão = A5 (1/3)** | Diagnóstico OBD | baixo |
| C-00f | AA 0.6.0 minimizado: autoconexão não toma a tela; áudio de mídia/navegação/voz; instrução de navegação no cartão; abrir projeção (tempo até a imagem); dividida 65% (toque e proporção); inverter/expandir; replug; ré sobre todos os modos; teclado do AA não cai (VideoFocusReleasePolicy) | sessão separada da Surface (não verificado no T3) | runbook (a preparar com a 0.6.0) | médio |
| C-00g | Minha viagem: viagem nasce com a ignição, não fecha em trânsito parado nem na perda do OBD, sobrevive a corte de energia; km/L comparado com a Trip A do painel (reset/arredondamento) | Raise acumulado > OBD | tela Minha viagem + painel | baixo |
| C-00h | ROM moderna, só bancada: brilho PB2×PB3; toque (ID, IRQ PH21/reset PA6); polaridade PA4 e LPO 32 kHz antes de mmc3; VBUS/ID PI18/PI15; PA16/PH10 e BROM com XR829 real; blob BT e BD_ADDR; hci0 após attach | DTS verificado só com dtc/checker | `docs/firmware/DRIVERS_GROUP1.md`, `XR829_BT_BLUEZ.md` | baixo (bancada/SD) |
| C-00i | ROM 7.1-0.4 (imagem conservador `firmware/builds/system_308os-7.1-0.4-conservador.img` sha `c9ab8118…2a2e`, com o APK 0.6.2): HOME com 2 candidatos; `dumpsys package br.os308.shell`; rádio, BT/GOC, CAN/MCU, ré e áudio após qualquer imagem; recuperação física comprovada | checklist automática passa nos 3 perfis | `docs/firmware/ROM71_CANDIDATE_0.4.md` | alto (só após recuperação comprovada) |
| C-01 | Tipo do chip DRAM (marcação no PCB ou log do boot0 pela UART0); antes, só leitura: nível/pull de PB17 e PH8, DCDC5 após boot a frio | DDR3 **preferida (provável)**: PH8=0 no boot0 × PH8 vivo `lo`, DCDC5 1,5 V × LPDDR3 (DTB `dram_type=7`, não lido pelo boot0) | ver `docs/firmware/DRAM_PMIC_REPORT.md` | nenhum (só leitura/visual) |
| C-02 | Canal do backlight | PWM0/PB2 × PWM1/PB3 | variantes de DT, backlight desligado por padrão | baixo (só em bancada) |
| C-03 | Ler `FEATURE_SWITCH` (settings DB) e estado dos pacotes NWD, só leitura pela guarda | candidatos a desativar do B2 (dvd, tv, preview360, hdback.catchpic, chrome, youtube) só com a lista do fabricante confirmada | `docs/firmware/NWD_DEPENDENCY_GRAPH.md` | nenhum (só leitura) |

## Tipo D — bloqueado (risco irreversível)
| # | Operação | Motivo |
|---|---|---|
| D-01 | Gravar qualquer SPL/U-Boot mainline (variantes LPDDR3/DDR3) | DRAM não verificada; SPL **desliga** ALDO1/DLDO1-3/ELDO1/ELDO3 ativos (axp_set_*(0) = disable, verificado no código 5508406) |
| D-02 | Alterar tensões do AXP221s | sem datasheet de placa nem medição |
| D-03 | Flash/escrita em partições, boot0, env, MCU | fase offline |
