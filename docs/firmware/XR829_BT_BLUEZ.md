# XR829 Bluetooth próprio — caminho até BlueZ / Fluoride (independente da pilha GOC da NWD)

Estado em 2026-12-06. **Fase OFFLINE.** Prioridade do usuário: a pilha BT proprietária da NWD (`gocsdk_xr829` + ponte PTY
`/dev/goc_serial`, ver `docs/research/XR829_BT_INIT.md` §3) limita o uso diário; o objetivo é um BT do próprio projeto. **Nada aqui foi
executado contra um XR829**: tudo o que existe roda contra um chip **SIMULADO** (`xr829_fakechip`, um modelo escrito a partir do
mesmo entendimento do protocolo). Classes: confirmado / provável / não verificado.

## 1. O que existe (código, `rom/a10/drivers/xr829/bt/`)

| Peça | Arquivo | Função | Estado |
|---|---|---|---|
| Inicializador BROM + HCI | `xr829_btinit.c/.h` | sync `0x55`→"OK/KO", SETUART, 2º sync, SEQWR em blocos de 1 KiB, SETPC, HCI_Reset, vendor `0xFC18` (baud), `0xFC0A` (BD_ADDR opcional) | 194 verificações simuladas; x86, ASan/UBSan e ARMv7 sob `qemu-arm` |
| Orquestrador de bring-up (**novo**) | `xr829_bringup.c/.h` | energia/reset (PA16 `bt_ldo_en`, PH10 `ap_wakeup_bt`) → `xr_btinit_run` → `attach_h4`; política de repetição e de desligamento | **79 verificações simuladas** (x86, ASan/UBSan, ARMv7 sob `qemu-arm`) |
| Modelo de energia no chip simulado (**novo**) | `xr829_fakechip.c` `fc_power()` | perde o estado ao desligar; `min_power_ups` simula BROM que só sincroniza após N ciclos | só teste |
| CLI de bancada | `xr829_btinit_main.c` | `--selftest` (PTY + modelo) e `--pty /dev/pts/N`; **SIGINT/SIGTERM agora ligados a `cfg->cancel`** (verificado: cancela em <10 ms, `E_CANCELLED`, nada mais é escrito) | recusa qualquer caminho fora de `/dev/pts/` |

Política do orquestrador (mais conservadora que o `hciattach_xradio.c`, que repete para sempre):

- Sequência de energia = a de `xradio_init()` (rfkill desliga, 20 ms, liga, 20 ms, `btwake`, 5 ms) — **confirmado no fonte**; que o
  hardware da K2001N aceite esses tempos e a polaridade ativa-alta de PA16/PH10 — **provável / não verificado** (ao vivo ambos estão
  "out hi" com o BT ativo, o que sugere ativo-alto, mas a função de PH10 é suposição).
- Só `XR_E_NO_SYNC` na fase SYNC1 repete o ciclo de energia (até `max_power_cycles`, padrão 3; equivalente ao
  `brom_no_sync_workaround` a cada 15 falhas do original). **Qualquer outro erro para** (HCI_Reset com status ≠ 0, erro BROM no meio do
  firmware, firmware inválido): firmware parcial nunca fica ligado.
- Toda falha, cancelamento ou argumento inválido termina com o **LDO desligado**; `attach_h4` só é chamado depois de `XR_S_DONE`, com
  o baud final e o fluxo configurados.
- Cancelamento é consultado antes de cada ciclo de energia e dentro do inicializador.
- **Nenhuma implementação real** de `xr_gpio_ops_t` nem de `xr_attach_ops_t` existe: só mocks de teste. Escrever uma (sysfs/gpiod,
  ioctl) é decisão de ADR + bancada.

## 2. Caminho até o BlueZ (Linux mainline 6.12) — "ROM moderna"

**Confirmado no fonte 6.12.120** (WSL, 2026-12-06): não há driver de vendor Xradio em `drivers/bluetooth/` (só `btrtl`, `hci_bcm`,
`hci_qca`, …); existem a disciplina de linha `N_HCI = 15` (`include/uapi/linux/tty.h`), `hci_h4.c`/`hci_ldisc.c` e, em
`drivers/bluetooth/hci_uart.h`, `HCIUARTSETPROTO = _IOW('U', 200, int)`, `HCIUARTSETFLAGS = _IOW('U', 203, int)`, `HCI_UART_H4 = 0`.
Logo o XR829 **não** pode ser ligado por serdev/DT sozinho: o firmware precisa ser carregado em userspace antes.

Fluxo proposto (tudo **provável** até haver bancada):

1. Kernel com `rom/a10/kernel/k2001n_bt.config` (fragmento opcional, **não** aplicado por `build_kernel.sh`; símbolos conferidos por
   `olddefconfig` no WSL: `RFKILL`, `BT`, `BT_BREDR`, `BT_LE`, `BT_HCIUART`, `BT_HCIUART_H4`, `BT_RFCOMM`, `BT_HIDP`, `BT_BNEP`;
   `BT_HCIUART_SERDEV` é descartado por depender de `SERIAL_DEV_BUS` e não é necessário). UART1 já está no DT (PA10–PA13, RTS/CTS).
2. Um serviço (processo único e longevo) executa `xr_bringup_run` com implementações reais de GPIO e de attach:
   energia PA16/PH10 → `xr_btinit_run` em `/dev/ttyS1` (115 200 → firmware → 1 500 000, HCI sobre H4) → `TIOCSETD(N_HCI)` +
   `HCIUARTSETPROTO(HCI_UART_H4)` (+ `HCIUARTSETFLAGS` se preciso). O processo **deve manter o fd aberto**: fechar a tty derruba o
   `hci0` (comportamento do `btattach` — provável; confirmar em bancada).
3. `bluetoothd` (BlueZ) enxerga `hci0`. Alternativa para teste: `xr829_btinit` + `btattach -B /dev/ttyS1 -S 1500000` (opção de fluxo do
   `btattach`: **não verificada**).
4. Perfis do carro: A2DP/HFP/AVRCP/PBAP via BlueZ + oFono/PipeWire (HFP) — **não verificado**; áudio SCO exige o blob
   `fw_xr829_bt_sco_hci_uart.bin` e roteamento PCM/I2S que **não** está descrito no DT (I2S/codec fora do Grupo 1).

## 3. Caminho até o Android (Fluoride) — ROM 7.1 e Android 10/12/13

- A pilha Fluoride (bluedroid) fala com o controlador por uma `libbt-vendor` que implementa a interface `bt_vendor_interface_t`
  (`system/bt/hci/include/bt_vendor_lib.h`: operações de energia, abrir/fechar a userial, configuração de firmware, baud). O mapeamento
  natural é: **POWER_CTRL → `xr_power_cycle`/`xr_power_off`; FW_CFG → `xr_btinit_run`; USERIAL_OPEN/CLOSE → `xr_io_t`**. Esta
  correspondência é **provável**: o cabeçalho AOSP **não foi lido nesta sessão** (nenhuma fonte AOSP local); confirmar contra a árvore
  do Android 7.1.1 antes de escrever a vendor lib.
- Na ROM 7.1 atual a NWD usa `gocsdk_xr829 /dev/ttyS1 1500000` (serviço `disabled` no `init.sun8iw11p1.rc`, **confirmado**) e uma ponte PTY;
  substituir isso mexe no rc, no `system/` e em `com.nwd.*` (rombuilder; **decisão do arquiteto**; ver regras do perfil e a proteção do
  `com.nwd.update`). Não foi alterado nada nesta rodada.
- Android 10/12/13: o desafio não é o Fluoride (HAL `android.hardware.bluetooth@1.x` com a mesma ideia de vendor lib/`btattach`
  próprio — **provável**), e sim o kernel (BSP 3.10 do T3 vs. mainline) — fora do escopo desta etapa.

## 4. O que depende de bancada (e por quê)

1. Sync `0x55`/"OK|KO", ACKs BROM e formato dos blocos contra um XR829 real: todo o protocolo vem do fonte do `hciattach_xradio.c` e do
   modelo; **não verificado**.
2. Baud inicial 115 200 e se o BROM responde nele; segundo sync em 1,5 Mbaud: **não verificado**.
3. Polaridade/tempo de PA16 e PH10 (e PH2 como host-wake candidato); RTS/CTS por hardware: **não verificado**.
4. Qual blob (`fw_xr829_bt.bin` × `…_sco_hci_uart.bin`) o chip da placa aceita; endereço BD_ADDR de fábrica (de onde a NWD o lê): **não verificado**.
5. Comportamento do `hci0` após `attach_h4` e a retenção do fd: **não verificado**.
6. Qualquer execução em UART real exige compilar com `-DXR829_ALLOW_REAL_UART` (nenhum alvo faz isso) **e ADR + autorização do
   usuário** (fase offline até lá).
