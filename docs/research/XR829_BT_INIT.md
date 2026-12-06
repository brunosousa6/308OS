# XR829 Bluetooth — sequência de inicialização (C6)

Estado em 2026-12-05. **Fase OFFLINE: nada aqui foi executado contra um XR829.** O que existe é leitura de código-fonte,
strings da firmware NWD (somente leitura) e um inicializador de bancada testado apenas contra um **chip simulado**
(`rom/a10/drivers/xr829/bt/`). Classificação: **confirmado** = lido no fonte/arquivo local citado; **provável** = inferência
coerente com mais de uma evidência; **não verificado** = depende de hardware ou de dado que não temos.

## 1. Fontes

| Fonte | Versão | Licença | Uso |
|---|---|---|---|
| `github.com/Sakura-Pi/Xradio-XR829-Bluetooth`, branch `bluez-5.54-xradio`, `tools/hciattach_xradio.c` (1585 linhas) | commit `d7a793ae529de0c27ebd91867636485877c22ef8` | GPL-2.0+ no cabeçalho do arquivo ("Copyright (C) 2018 Xradio Technology Co.") e `COPYING` do BlueZ na branch; **a API do GitHub não declara licença para o repositório** | referência do protocolo; **só lida**, nada copiado para o repositório |
| NWD `gocsdk_xr829` + `boot/rd/init.sun8iw11p1.rc` da firmware `S212101` (cópia local fora do Git) | `gocsdk_xr829` sha256 `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17` | proprietária (NWD/GoodCom) | só `strings` e `grep`; nenhum trecho reproduzido |

O README do Sakura-Pi diz que foi testado em H3 (Armbian, kernel 5.15.93). **Os GPIOs/rfkill do exemplo H3 não valem para a K2001N.**

## 2. Sequência do `hciattach_xradio.c` (`xradio_init`, linhas 1510–1568) — **confirmado no fonte**

1. Energia: rfkill desliga, espera 20 ms, liga, espera 20 ms; `btwake` e modo LPM (`/proc/bluetooth/sleep/*`), espera 5 ms.
   → O **inicializador de bancada não faz isto**: GPIO/energia (PA16 `bt_ldo_en`, PH10 `ap_wakeup_bt`) ficam com quem o chama.
2. **Sync BROM** (`userial_sync`, 560–608): escreve `0x55`, `usleep(20000)`, lê 2 bytes; sucesso se `"OK"` ou `"KO"`. **Sem limite de
   tentativas**; a cada 15 falhas (`NO_SYNC_MAX_CNT = 0xF`) desliga/liga a energia com 500 ms de espera (`brom_no_sync_workaround`).
   → A bancada limita a 150 tentativas (~3 s) e retorna `E_NO_SYNC` (não faz power-cycle).
3. **SETUART** (`com_sync_baudrate`, 1182): pacote BROM pedindo `speed | (3 << 24)` (1 500 000 com o valor 3 no byte alto). No ACK
   válido (magic, flag ACK, `payload_len == 0`, checksum) o host muda a velocidade da UART e `com_sync_baudrate` termina com
   `return userial_sync(fd)` (linha 1237): **segundo sync `0x55`/`OK|KO` já na velocidade nova** (estado `SYNC2` da bancada).
4. **Carga do firmware** (`load_btfirmware`, 1456): lê `/lib/firmware/fw_xr829_bt.bin`; para XR829 `addr_load = 0x0`, `addr_run = 0x0`
   (tabela `detection_cfg`, linha 74); envia em blocos de **1 KiB** com **SEQWR** (`com_stream_write`, 1245); depois **SETPC** com
   `addr_run` (`com_set_pc`, 1398). Não valida arquivo, não confere `fread`.
5. `usleep(5000)`; host volta a `def_speed` (115 200), 10 ms, liga **RTS/CTS** (`flowctrl = 1`), 10 ms.
6. **HCI sobre H4** (as tabelas de flags do XR829 são todas 1): `HCI_Reset` (`01 03 0C 00`, linha 389) →
   vendor **`0xFC18`** `01 18 FC 04 60 E3 16 00` (baud = LE32 `0x0016E360` = 1 500 000, linha 390) e o host troca a UART para a velocidade
   rápida → vendor **`0xFC0A`** BD_ADDR `01 0A FC 09 02 00 06 <6 bytes>` (linha 391) seguido de novo `HCI_Reset`.
7. `read_event` (726): lê 3 bytes + `len`; **sem timeout** e sem validar o tipo/opcode. O endereço é validado só contra o LAP reservado
   `9E8B00–9E8B3F` (`check_bdaddr_valid`, 775); `xradio_generate_bdaddr` (790) gera um se faltar.

### 2.1 Formato do pacote BROM — **confirmado no fonte** (macros 141–300), vetores gerados com a aritmética do original

- Cabeçalho: magic `"BROM"`, `flags` (bits: `ERROR 0x1`, `ACK 0x2`, `CHECK 0x4`, `RETRY 0x8`, `EXE 0x10`), `payload_len`, `checksum`.
- Campos de endereço/tamanho/velocidade no **fio** em **big-endian**; o checksum é `check_sum16` (soma de palavras de 16 bits em
  ordem de host/little-endian, complementada) calculado sobre a imagem **de host** — por isso o builder faz a soma em LE e grava BE.
- Comandos usados: `SETUART` (`CMD_ID(SYSCTL,0)`), `SEQWR` (`CMD_ID(SEQRQ,1)`), `SETPC` (`CMD_ID(SYSCTL,3)`); códigos de erro do ACK
  `MB_ERR_*` 1–5 (297–301).
- Vetores dourados em `rom/a10/drivers/xr829/bt/tests/golden_vectors.h` (SETUART 1 500 000; SETPC 0x0/0x201101/0x12345678;
  SEQWR em 0/0x400/0x1000). **Não provam que o XR829 aceita estes bytes**, só que o builder reproduz o original.

## 3. Comparação com a firmware NWD (somente strings/rc)

| Item | `hciattach_xradio` (Sakura-Pi) | NWD (K2001N S212101) | Classe |
|---|---|---|---|
| Daemon | `hciattach` + rfkill | `service gocsdk_xr829 /system/bin/gocsdk_xr829 /dev/ttyS1 1500000` (`init.sun8iw11p1.rc`, serviço `disabled`) | **confirmado** (rc) |
| Porta / baud final | UART do usuário / 1 500 000 | `/dev/ttyS1` (= UART1, PA10–PA13) / **1 500 000** | **confirmado**; UART1 PA10–PA13 mux 4 confirmado em `K2001N_HARDWARE_MATRIX.md` §0.2 |
| Baud inicial | 115 200 (`def_speed`) | não visível nas strings | **não verificado** |
| Firmware de BT | `fw_xr829_bt.bin` | `/etc/firmware/fw_xr829_bt_sco_hci_uart.bin` (string); ambos os blobs existem na cópia local | **confirmado** (nomes); qual o chip aceita **não verificado** |
| Sync/BROM | `userial_sync`, `com_sync_baudrate` | strings `uart sync count:%d`, `Receive "%s" … uart sync done`, `com_sync_baudrate`, `cmd_sync_baud`, `cmd_sync_uart` | **provável**: mesma família de código (nomes e mensagens batem) |
| Reset | rfkill power cycle | strings `Send_HCI_RESET`, `ON_NWDBT_RESET_BLUE`, rfkill `state`/`type` | **provável** |
| Ponte | — | `/dev/ptmx`, `/dev/goc_serial`, `/dev/rf_serial`, `/dev/zj_bt_serial` (ponte PTY para a pilha BT/SPP do NWD) | **confirmado** (strings); detalhes da ponte fora de escopo |
| Versão | — | strings `XR829_V2.0/…`, `XR829_V3.0/…` | **confirmado** (strings); significado não verificado |

Há um segundo serviço `gocsdk /dev/ttyS1 500000` (outro BT, não XR829); `gocsdk` não contém "xr829"/"xradio".

## 4. O que o inicializador de bancada implementa

`rom/a10/drivers/xr829/bt/` (C, `-Wall -Wextra -Werror`; ARMv7 estático com `arm-linux-gnueabihf-gcc`):

- Máquina de estados: `SYNC1 → SETUART → SYNC2 → FW_LOAD → SETPC → HCI_RESET1 → HCI_BAUD → [HCI_BDADDR → HCI_RESET2] → DONE|FAILED`.
- Limites de tempo explícitos (padrões: sync 150×20 ms, ACK 1000 ms, HCI 4000 ms, orçamento total 60 s) e relógio injetável.
- Parser incremental de eventos HCI (Command Complete `0x0E`, Command Status `0x0F`, vendor `0xFF`; tolera até 4 eventos vendor antes
  do esperado; evento de outro opcode = `E_HCI_UNEXP`; status ≠ 0 = `E_HCI_STATUS`).
- Validação do firmware **antes** de transmitir qualquer byte: tamanho 4 KiB–1 MiB, recusa ELF/texto/zeros, heurística de tabela de
  vetores (`48 00` nos 4 primeiros vetores — **observação nos blobs locais, não especificação**) e SHA-256 opcional fixado (`--fw-sha256`).
- E/S injetada (`xr_io_t`): UART real, PTY ou mock. **Guarda:** `xr_fdio_open` só aceita `/dev/pts/N` (resolve links e `..` antes de comparar).
  Abrir a UART real exige compilar com `-DXR829_ALLOW_REAL_UART`, que nenhum alvo do Makefile usa, **e um ADR** (fase offline).
- BD_ADDR é **opcional** (o original sempre grava): sem `--bdaddr` nada de `0xFC0A` é enviado (menor superfície). Endereço zero ou em LAP reservado é recusado.

## 5. Testes (host, x86-64; **tudo simulado**)

`make -C rom/a10/drivers/xr829/bt test` → **194** verificações, 0 falhas (eram 136; +58 em 2026-12-06: fragmentação, checksum por fase, baud, cancelamento); idem com ASan+UBSan (`test-asan`) e **compilado para ARMv7 estático e executado sob `qemu-arm` (`test-arm`, WSL)**, tudo contra o chip SIMULADO. Cobrem: vetores dourados;
ACK bom / magic errado / checksum / flag de erro; SHA-256 (`abc`, vazio, 2 blocos); parser HCI; validação de firmware (ELF, texto, zeros,
tamanho); sequência feliz (5 blocos de 1 KiB, firmware chega intacto ao modelo, baud do chip = baud do host); BD_ADDR (válido e reservado);
**arquivo errado rejeitado sem transmitir**; hash divergente; **evento fora de sequência**; ruído vendor tolerado/excedido;
**timeouts** (sem sync, ACK truncado, `HCI_Reset` mudo, orçamento total); **falha de reset** (`status=0x03`, sem insistir); falhas de ACK
(checksum, magic, erro do chip); baud alternativo; **fragmentação** (ACK BROM e eventos HCI em pedaços de 1, 2, 3 e 7 bytes, com eventos vendor e BD_ADDR), **checksum de ACK por fase** (comando de bloco, dados do último bloco, SETPC; firmware parcial nunca é executado), **falhas de baud** (`set_baud` falhando na 1ª e na 2ª chamada = `E_IO`; host com baud diferente do chip = bytes descartados e falha; baud rápido > 24 bits recusado antes de enviar), **cancelamento** (novo `cfg->cancel`/`XR_E_CANCELLED`: antes do primeiro byte, no meio do sync, no meio do firmware, esperando evento HCI; callback que nunca cancela não altera o resultado) e um teste de integração por **PTY real** ligado ao chip simulado, incluindo a recusa de
`/dev/ttyS1`, `/dev/null`, `/dev/pts/../ttyS1`. Mutação manual: corromper o checksum do builder faz 47 verificações falharem; ignorar o
opcode do CC faz 3 falharem (os testes detectam essas regressões).
`xr829_btinit --selftest --fw ARQ` envia um firmware real **somente ao modelo**: os dois blobs NWD (`fw_xr829_bt.bin` 295 744 B e
`fw_xr829_bt_sco_hci_uart.bin` 294 544 B) passam na validação e são "carregados" pelo chip simulado; `boot_xr829.bin` e `fw_xr829.bin`
(Wi-Fi) são rejeitados (`E_FW_INVALID`). Isto prova o código do host, **não** o chip.

O binário ARMv7 estático compila (os hashes antigos em `SHA256SUMS` — arquivo não versionado/não localizado em 2026-12-06 — **não correspondem mais ao fonte atual**, que ganhou a API de cancelamento; recompilado em 2026-12-06 com `make arm`: `build/arm/xr829_btinit` SHA-256 `77e50366689602c01fec88a2688fb3bb41041ba2c2b88ab5122abd875456b553`, `.stripped` `64c018fee47cad017a40f718c6776f58e124a77fc4b10d5fb1f5456611adda17`; `build/` fora do Git). **Executado em 2026-12-06 sob `qemu-arm` (qemu-user, WSL Ubuntu): `test-arm` = 194 verificações, 0 falhas (inclui o teste de PTY) e `xr829_btinit --selftest` = `OK (estado final DONE)`** — tudo contra o modelo, nunca contra UART real. Executar sob qemu-user prova o código do host em ARMv7, não o chip nem a placa.

**API de cancelamento (novo, 2026-12-06):** `xr_config_t.cancel(void *user)`/`cancel_user` opcional (NULL = desligado), consultado a cada mudança de estado, tentativa de sync, bloco de firmware e espera de byte; `!= 0` ⇒ `XR_E_CANCELLED` sem escrever mais nada. A CLI ainda não liga SIGINT a esse callback (não verificado/pendente). Mutação manual: desligar o callback faz 13 verificações falharem.

## 6. Pendências e itens NÃO VERIFICADOS

1. Todo o protocolo contra um XR829 real (os tempos de 20 ms/5 ms/10 ms, o `0x55`, "OK"/"KO", ACKs): **não verificado**.
2. Segundo sync após `SETUART`: **confirmado no fonte** (linha 1237); se o XR829 real o responde na velocidade rápida: **não verificado**.
   (`second_junp` = 0 para XR829 é outro mecanismo: um segundo sync *depois* do `SEQWR`, não usado aqui.)
3. Baud inicial 115 200 na K2001N e se o BROM do chip realmente responde nessa velocidade: **não verificado** (strings do NWD não mostram).
4. Polaridade e temporização de PA16 (`bt_ldo_en`), PH10 (`ap_wakeup_bt`), PH2 (host-wake, candidato): **não verificado**; a bancada não os toca.
5. Qual blob de BT (`fw_xr829_bt.bin` × `…_sco_hci_uart.bin`) a placa espera, e se a heurística `48 00` vale para outras revisões: **não verificado**.
6. `addr_load = addr_run = 0x0` vem da tabela do upstream para XR829; coincide com o formato dos blobs locais só por observação.
7. RTS/CTS: o upstream liga após o boot (`flowctrl = 1`); as linhas RTS/CTS de UART1 (PA12/PA13) estão **confirmadas como pinos**, o uso de fluxo
   por hardware na K2001N é **provável**.
8. Uso na central real exige ADR (e autorização do usuário para a fase de campo); até lá o alvo `arm` serve só para compilar.
