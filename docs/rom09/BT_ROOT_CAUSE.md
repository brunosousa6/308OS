# ROM09 – Causa raiz Bluetooth/SPP no binário NWD `gocsdk_xr829` (análise estática)

Tarefa R09-02/R09-03. Análise 100% offline do arquivo; nada foi executado na central (sem ADB/UART). Nenhum binário patcheado foi gerado.
Rótulos: **CONFIRMADO_EM_FONTE** = lido nas instruções desmontadas; **PROVAVEL** = inferido de instruções + logs; **NAO_VERIFICADO** = não provado.
Endereços = VA do ELF (no primeiro `PT_LOAD`, VA == offset no arquivo; no segundo `PT_LOAD` (.data/.bss) offset = VA − 0x1000). Código = Thumb-2 (ARM32 EABI5, PIE, stripped). MACs mascarados (`…3320` celular, `…8DC5` OBD).

## 1. Binário
- Arquivo: `firmware/extracted/S212101/system/bin/gocsdk_xr829` (fora do Git, não copiado).
- SHA-256 conferido: `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17` (igual ao esperado).
- Funções delimitadas por `.ARM.exidx` (prel31) e PLT resolvida por `.rel.plt/.dynsym`. Ferramentas: `tools/re/gocsdk/{common,disasm,xrefrange,litfind,gotuse,got,dump,strfind,elfinfo,patch_candidate_check}.py` (rodar com `python -I`, venv com capstone 5.0.7 + pyelftools).
- Nomes `sub_XXXX` são nossos (binário stripped). O nome de log "socket_on_spp_disconnected" está em `0xe2f1c` (`sub_104f0` o usa: `str 'on_zj_socket_connected'+0xc6` em 0x10520).

## 2. Mapa de funções

| VA | Papel | Evidência | Rótulo |
|---|---|---|---|
| `sub_10640` (0x10640) | init da tabela de sockets: 3 slots, `fd=-1`, `spp=0xff`, `flag=0`, bdaddr=0; instala SIGPIPE (0xd → 0xfb29); `pthread_create(sub_fb48)` | 0x1065a..0x10690 | CONFIRMADO_EM_FONTE |
| `sub_fad0` (0xfad0) | aceita fd: grava no **primeiro slot com `fd==-1`** (0, 1 ou 2); senão "spp_socket error:all clients are connected" | 0xfad4..0xfafc, 0xfb08..0xfb10 | CONFIRMADO_EM_FONTE |
| `sub_fb48` (0xfb48) | thread de sockets locais (`select` sobre os 3 fds; prctl/gettid) | 0xfb6c..0xfc56 | CONFIRMADO_EM_FONTE |
| ↳ handshake 0xfcc8..0xfdfc | o cliente local escreve o endereço do alvo (string de ≥12 chars em +0x14); `sub_cc5c` converte p/ bdaddr em +0xc; procura outro slot ativo com mesmo bdaddr (transferência) ou cria pendente (`flag=1`, G_MODE=0) e chama `sub_6a498` | 0xfcc8..0xfdf8 | CONFIRMADO_EM_FONTE |
| ↳ leitura de dados 0xfdfe..0xfe3a | `read`; se `spp==0xff && flag==1` → `sleep(1)` em laço; senão `sub_6a138(spp,len,buf)` | 0xfe1e..0xfe3a | CONFIRMADO_EM_FONTE |
| ↳ erro de fd 0xfbd0..0xfc0e | fecha o fd; se `spp!=0xff` chama **`sub_6a628(spp)`** ("Disconnecting SPP instance") | 0xfbe8..0xfc06 | CONFIRMADO_EM_FONTE |
| `sub_10598` (0x10598) | `on_spp_connected(spp_num, bdaddr)`: percorre slots com `flag!=0` e bdaddr igual → grava `slot.spp=spp_num`; senão "spp connected with no socket" | 0x105b6..0x105d2, 0x10606 | CONFIRMADO_EM_FONTE |
| **`sub_104f0` (0x104f0)** | **`socket_on_spp_disconnected(spp_num)`** | ver §3 | CONFIRMADO_EM_FONTE |
| `sub_104c0` (0x104c0) | dados BT→socket: procura slot com `flag!=0 && +8==spp_num` e faz tail-call (`bx pc` em 0xca050; PROVAVEL = `write`) com o fd | 0x104ca..0x104e0 | CONFIRMADO_EM_FONTE (busca); PROVAVEL (write) |
| `sub_6a498` (0x6a498) | `connect_spp` pelo handshake do socket (chamado de 0xfdf8): se algum `inst[i].bd == bdaddr` → "already connected : i", retorna 0; senão só usa **a instância 0** se `state==1` (→ 0xa) | 0x6a4f0..0x6a5ba | CONFIRMADO_EM_FONTE |
| `sub_6a2c4` (0x6a2c4) | `connect_spp` por outros chamadores (43d0c, 50f4c, 52a18): mesmo teste "already connected : i" (0x6a36a) | 0x6a33a..0x6a37e | CONFIRMADO_EM_FONTE |
| `sub_6a628` (0x6a628) | desconecta instância `n`: exige `inst[n].state==2` ("Disconnecting SPP instance %d") | 0x6a658..0x6a680 | CONFIRMADO_EM_FONTE |
| `sub_6aa44` (0x6aa44) | handler de eventos SPP (`tbh` 0x8000+k): SPP_CONNECT_IND (0x6ab2c..0x6ac48), disconnect/falha → `sub_69efc` (0x6ac6c, 0x6ad04) | ver §4 | CONFIRMADO_EM_FONTE |
| `sub_69efc` (0x69efc) | `on_spp_disconnected(evento)`: `spp=sub_69eda(handle)` (0xff se não achar), loga, `sub_3f578`, **`sub_104f0(spp)`** incondicional (0x69f60); se `[0xf6f00]==spp` → `G_MODE=2`, `[0xf6f00]=0xff` | 0x69f26..0x69f78 | CONFIRMADO_EM_FONTE |
| `sub_69eda` (0x69eda) | handle → índice da instância; **0xff** se ausente | 0x69edc..0x69ef6 | CONFIRMADO_EM_FONTE |
| `sub_6a138` (0x6a138) | envia dados a `spp` (exige `inst.state>1`); se `spp==0xff`/não conectada e G_MODE==0 → guarda no buffer "lost" `0xf6f00+4` | 0x6a150..0x6a232 | CONFIRMADO_EM_FONTE |
| `sub_6a274` (0x6a274) | callback do timer: limpa handle (GOT 0xf5a7c), loga "lost sppdata [%d] %s" e chama `sub_6a138(buf[0], len, buf+4)`; **não zera `len`** | 0x6a282..0x6a2aa | CONFIRMADO_EM_FONTE |
| `sub_3e7ec/3e8e4/3e958/3ea24…` | caminhos "zj 5.0" ("skip send", "Disconnect current Devices is OBDII" 0x3e86e) | strings | NAO_VERIFICADO (lógica) |
| `sub_d2d0`, `sub_d30c` | leitura/escrita de `obdaddr` (config). Callers diretos: 0x4e88c (sub_4e79c "Find OBD, set key"), 0x9aa24 (sub_9a9b0), 0x4ef02, 0x9a7b2 | 0xd2f0, 0xd316 | CONFIRMADO_EM_FONTE (refs); PROVAVEL (sem caminho até 6aa44/6a274) |

### 2.1 Tabela de sockets (`.bss` 0xfbb14, 3 slots × 0x24)
| Campo | Offset | Evidência |
|---|---|---|
| ativo (`flag`) | +0 (byte) | 0x104f6, 0xfde8, 0x10676 |
| fd local | +4 (int, −1 = livre) | 0xfad4, 0x10536, 0x1066a |
| `spp_num` vinculado | +8 (byte, 0xff = nenhum) | 0x105d0, 0x1054c, 0x10670 |
| bdaddr (8 B: word, byte, half; `sub_a1258` ignora o byte 5) | +0xc | 0x105ae, 0xfd06 |
| string do endereço recebido do cliente | +0x14 | 0xfcc6..0xfcfe |

Outras globais: `G_MODE` = byte VA **0xf6257** (valor inicial **2** no arquivo, offset 0xf5257), lido via GOT 0xf54a4; escrito `0` em `sub_fb48` 0xfdc4/0xfdf4, `2` em `sub_69efc` 0x69f74, `1/2` em `sub_418a8` 0x41b3e. Buffer "lost sppdata" VA **0xf6f00** (`ff 00 07 00 "ATST19\r"` = `spp, pad, len=7, dados`; offset 0xf5f00). Timer: handle GOT 0xf5a7c; `g_spp_CurIndex` GOT 0xf5a78. `sppAppInst` = ponteiro em GOT 0xf5a74 → array de 3 × 0x24 (estado em +4; bdaddr em +0x20).

## 3. `socket_on_spp_disconnected` (`sub_104f0`) – pseudocódigo

```
void socket_on_spp_disconnected(r0 = spp_num):          // 0x104f0
    T = 0xfbb14
    if   T[0].flag      == 1: i = 0                      // 0x104f6..0x10512
    elif T[1].flag      == 1: i = 1                      // 0x104fc..0x10514
    elif T[2].flag      == 1: i = 2                      // 0x10504..0x1050c
    else: LOG("error: uninited spp disconnected %d", spp_num); return   // 0x10558..0x1056a
    LOG("spp disconnected %d So close socket", spp_num)  // 0x10520  (spp_num SO entra no log)
    if T[i].fd != -1: close(T[i].fd)                     // 0x10536..0x1053c
    T[i].fd = -1; T[i].flag = 0; T[i].spp = 0xff; T[i].+0x14 = 0   // 0x1054e..0x10554
```
O índice vem de `T[i].flag==1` (`ldrb`, 0x104f6/0x104fc/0x10504 com `cmp #1`). `r0` não é comparado a `T[i].+8` em lugar nenhum da função.

### Respostas
**(a) O fd fechado é indexado pela instância que caiu ou por variável global?**
Nem uma coisa nem outra: é o **primeiro slot da tabela com `flag==1`**, independente de `spp_num`. **CONFIRMADO_EM_FONTE** (0x104f6..0x10554). Contraste: `sub_104c0` (dados BT→socket, 0x104d4..0x104d8) e `sub_10598` (0x105d0) usam o `spp_num`; só o caminho de disconnect não usa. No caso do incidente o slot 0 (OBD, `flag=1`, `spp=0`) é o primeiro ativo; o celular (instância 1) nunca teve slot (`sub_10598` logou "no socket", log 0x10606) → o `sub_104f0(1)` fecha o do OBD.
- Que o slot 0 seja o do OBD no campo: **PROVAVEL** (um único socket local aberto; o app abre um só; o OBD morre no mesmo ms: `logcat_0748.txt:8477`).

**(b) Por que a instância 0 fica "connected" sem socket?**
`sub_104f0` só limpa a tabela de sockets (`fd=-1`, `spp=0xff`, `flag=0`, 0x1054e..0x10554). **Não** chama `sub_6a628` (disconnect da instância) nem altera `sppAppInst[0]`. O caminho de erro de fd (`sub_fb48` 0xfc02) chama `sub_6a628`; o de disconnect-do-celular não. **CONFIRMADO_EM_FONTE**. Depois: o app reconecta o socket local → novo slot pendente (`flag=1`, `spp=0xff`, 0xfde8) → `sub_6a498` encontra `inst[0].bd == bdaddr` (0x6a502..0x6a508, **sem olhar `state`**) → "already connected : 0" e retorna 0 sem vincular (0x6a51a..0x6a52c); `sub_10598` só vincula num novo `SPP_CONNECT_IND`, que não ocorre porque o enlace RFCOMM com o OBD continua de pé. **CONFIRMADO_EM_FONTE** (instruções) / **PROVAVEL** (que o estado da instância 0 seja `2`; a escrita desse estado em SPP_CONNECT_IND não foi seguida; é coerente com `sub_6a138` exigir `>1` para enviar e com o log "already connected : 0").
- Reforço (**CONFIRMADO_EM_FONTE** nas instruções, **NAO_VERIFICADO** em campo): nesse estado (`flag==1`, `spp==0xff`) o primeiro `read` do socket do app cai no laço `sleep(1)` sem saída (`sub_fb48` 0xfe1e..0xfe32, `ldrb [r4,#-0xc]==0xff` e `[r4,#-0x14]==1`). A thread é única para os 3 slots, então bloqueia todos. Isso explica por que app/restart não recuperam e só reboot recupera. Só sai se um `SPP_CONNECT_IND` vincular o slot ou um disconnect zerá-lo.

**(c) `ATST19` é condicionado ao endereço OBD?**
**Não.** `ATST19\r` não é código: é o conteúdo inicial do buffer "lost sppdata" em `.data` (VA 0xf6f04, arquivo 0xf5f04: `41 54 53 54 31 39 0d`). Fluxo (**CONFIRMADO_EM_FONTE**), `sub_6aa44`, `SPP_CONNECT_IND` com `result==0`:
```
0x6abf4  if G_MODE(0xf6257) == 0:                    // gate
0x6ac02      [0xf6f00] = spp_num                     // alvo do replay = a instância recém-conectada
0x6ac04      sub_10598(spp_num, bdaddr)              // vincula slot ou "no socket"
0x6ac28      timer(0x7a120, cb=0x6a275 = sub_6a274)  // 0x7a120 = 500000
// (500 ms depois) sub_6a274 -> sub_6a138([0xf6f00], 7, "ATST19\r")
```
Não há comparação com `obdaddr`/bdaddr nessa cadeia. A única condição é `G_MODE==0`, que o handshake do socket local (`sub_fb48` 0xfdc4/0xfdf4) põe em 0 e `sub_69efc` (0x69f74) volta a 2 quando cai a instância guardada em `[0xf6f00]`. `0x7a120` como µs (500 ms): **PROVAVEL** (bate com os logs: +0,5 s).
Evidências de log (qualquer instância, não só o celular):
- celular: `logcat_0748.txt:8462` `lost sppdata [1] ATST19` (0,5 s depois de 8445 `…with no socket`);
- OBD: `logcat_boot.txt:10027` e `logcat_drive.txt:13555` `lost sppdata [0] ATST19` (grep nas sessões 20261201/20261215: 26 linhas `[0] ATST19` e 5 `[1] ATST19`, com logs duplicados entre arquivos);
- `ATZ`: o buffer é sobrescrito por escritas do app que falham (`sub_6a138` 0x6a15c..0x6a170, só se G_MODE==0): ocorrências `lost sppdata [0|1] ATZ` (`diagnostics/session_20261201_181554/logcat_live.txt`).
`obdaddr`: só aparece em `sub_d2d0/sub_d30c` (config) e em `sub_9a9b0` (log "cur addr != already addr && != OBD_addr", 0x9aa62; função de decisão de aceitação, não rastreada: **NAO_VERIFICADO**).

## 4. Fluxo completo reproduzido (07:39:57)
| t | Evento nos logs (`logcat_0748.txt`) | Código |
|---|---|---|
| .226 | `spp connected with no socket` (8445) | `sub_6aa44` 0x6ab4a → `G_MODE==0` → 0x6ac04 `sub_10598` não acha slot com bdaddr do celular → 0x10606 |
| .726 | `lost sppdata [1] ATST19` (8462) | timer 0x7a120 → `sub_6a274` 0x6a298 → `sub_6a138(1,7,…)` |
| .956 | `socket_on_spp_disconnected spp disconnected 1 So close socket` (8477) | `sub_6aa44` 0x6ad04 → `sub_69efc` 0x69f60 → `sub_104f0(1)` fecha o 1º slot ativo (OBD) |
| 07:40:28 | `connect_spp already connected : 0` (9093) | handshake `sub_fb48` 0xfdf8 → `sub_6a498` 0x6a51a |
Contraexemplo de campo (mesmo código, recuperável): 2026-12-01 16:03 (`diagnostics/session_20261201_160628/nwd/logcat_160634_inicio_filtrado.txt:8866..9246`): socket do OBD só **pendente** (`15:55 … connect succeed`, instância 0 livre, SPP do celular `serverOrClient 0x0`); o disconnect do celular fecha o pendente (8994), o app reconecta (9203) e o OBD sobe (9246, `serverOrClient 0x1`) sem "already connected". Isso é coerente com o mecanismo (a instância 0 não estava conectada) e mostra que a quebra exige OBD **já conectado** na instância 0.

## 5. Veredito
**BT: MECANISMO_CONFIRMADO em instruções (estático).** Não provado em hardware. Não provado/NAO_VERIFICADO: (1) estado exato de `inst[0]` (`==2`) após o fechamento; (2) se o `sleep(1)` do 0xfe2e é de fato alcançado (depende do app escrever antes do reboot); (3) o que o celular faz com o SPP; (4) comportamento de `sub_41790`/`sub_3f4a8`/caminho "zj 5.0" (`f6258==2`); (5) `0xca050` = `write` (veneer ARM não desmontado); (6) quem escreve `inst.state=2` no CONNECT_IND; (7) execução de qualquer patch (nenhum emulado/testado).
Contraexemplos/limites encontrados: (i) `sub_104f0` também é chamada em **falha** de SPP_CONNECT_IND (0x6ac6c) com `spp` possivelmente 0xff; hoje isso fecha o socket pendente (é assim que o app descobre a falha) e um patch ingênuo quebraria isso; (ii) quando `G_MODE!=0` (celular conecta antes do OBD, G_MODE inicial 2), `sub_10598` e o timer não são acionados (0x6abf4 `cbnz` → 0x6ac30): 07:29 de 2026-12-15.

## 6. Patch mínimo candidato (SÓ DOCUMENTO; nenhum binário gerado)

**Veredito: viável no tamanho (cabe in-place), NÃO seguro para aplicar sem teste em bancada/emulação e sem ADR.** Mexer em `/system/bin` exige ROM09 assinada/instalada pelo fluxo do usuário; não foi verificado se a partição/boot validam o arquivo (dm-verity/assinatura: NAO_VERIFICADO).

### 6.1 Variante A – `sub_104f0` fecha só o slot da instância que caiu (in-place, 30 bytes)
- Região: VA = offset de arquivo **0x104f6..0x10513** (30 bytes). O prólogo (0x104f0 `ldr r3,[pc,#0x80]`, 0x104f2 `push`, 0x104f4 `add r3,pc`) e o rabo (0x10514..) ficam intactos; `r4` sai como índice do slot e `r0`/`sp` não mudam.
- Original: `1a 78 01 2a 0a d0 93 f8 24 40 01 2c 07 d0 93 f8 48 30 01 2b 08 bf 02 24 23 d1 00 e0 00 24`
- Proposto: `00 24 19 78 01 29 04 d1 1a 7a 82 42 07 d0 ff 2a 05 d0 24 33 01 34 03 2c f3 d1 22 e0 00 bf`
- Verificado por round-trip no capstone (`tools/re/gocsdk/patch_candidate_check.py`, em memória):
```
104f6 movs r4,#0 ; 104f8 ldrb r1,[r3] ; 104fa cmp r1,#1 ; 104fc bne 0x10508
104fe ldrb r2,[r3,#8] ; 10500 cmp r2,r0 ; 10502 beq 0x10514 ; 10504 cmp r2,#0xff ; 10506 beq 0x10514
10508 adds r3,#0x24 ; 1050a adds r4,#1 ; 1050c cmp r4,#3 ; 1050e bne 0x104f8 ; 10510 b 0x10558 ; 10512 nop
```
- Semântica: primeiro slot com `flag==1` **e** (`spp==spp_num` **ou** `spp==0xff`/pendente); nenhum → ramo de erro 0x10558 (só log "uninited spp disconnected", sem `close`). Caso do incidente: slot 0 (`flag=1`, `spp=0`) ≠ 1 e ≠ 0xff → pula; slots 1/2 livres → não fecha o OBD. Falha de conexão (`spp=0xff`) continua fechando o slot pendente.
- Relocs afetados: **nenhum** (varredura de `.rel.dyn`: só 0xf6efc na vizinhança do `.data`, fora de 0x104f0..0x10598). O binário tem `DT_TEXTREL` (relocs em `.text` existem em outros pontos, não neste); literais PC-relativos (0x10574…) e `.ARM.exidx` (mesmo frame) inalterados.
- Riscos (documentados, não resolvidos): (1) um slot **pendente** (`spp=0xff`) é fechado por qualquer queda alheia (app vê erro e refaz; modelado em `test_known_limitation_pending_slot_is_closed_by_unrelated_drop`); (2) a instância 0 continua sem ser desconectada pelo código quando o OBD some de verdade (já era assim); (3) a ordem de varredura prefere o primeiro slot elegível, não o exato; uma versão exata exige caverna de código (não identificada) e a `sub_69efc` passar o bdaddr; (4) o replay `ATST19` para o celular continua (só deixa de matar o OBD); (5) ABI/Thumb: branch T1 verificado, mas nada foi executado.
- Critério negativo (aborta o patch): qualquer um destes em teste de bancada/emulador → reverter: (N1) o fd do OBD (slot vinculado `spp=n`) não fecha quando a instância `n` cai; (N2) falha de `SPP_CONNECT_IND` (result≠0) deixa o socket pendente do app aberto/travado; (N3) `spp_num==0xff` com slot vinculado fecha o slot vinculado; (N4) `test_failed_connect_still_closes_pending_slot` / `test_phone_disconnect_does_not_close_obd` em `tests/test_rom09_bt_spp_model.py` divergem do comportamento medido; (N5) `gocsdk_xr829` não sobe (crash no boot do BT) – exige recuperação sem ADB (UART/ROM de volta) que **não está pronta**.

### 6.2 Variante B (opcional) – neutralizar o replay `ATST19` inicial
- Offset de arquivo **0xf5f02** (VA 0xf6f02, campo `len` do buffer "lost"): original `07 00` → proposto `00 00`. `sub_6a274` faz `ldrh [r5,#2]; cbz` (0x6a284..0x6a286) e sai sem enviar.
- Relocs: nenhum em 0xf5f02 (só 0xf6efc na vizinhança). Riscos: remove a sondagem de fábrica para o OBD real (efeito no OBD NAO_VERIFICADO; o app já envia seu próprio init); o buffer volta a ter dados quando uma escrita do app falha com G_MODE==0 (0x6a15c..0x6a170) — o replay "ATZ" reaparece. **Não resolve** a causa raiz sozinho (o disconnect do celular continuaria a matar o OBD).
- Critério negativo: o OBD deixa de responder após a conexão em bancada.

### 6.3 Alternativas sem tocar o binário (não são patch)
Não deixar o celular abrir SPP quando o OBD está ligado; reiniciar a central; OBD Wi‑Fi. Escrever na pilha BT da NWD (AT#VH etc.) exige ADR (ADR-004: Vehicle API é somente leitura).

## 7. Reprodução do modelo
`cd C:\308OS && python -m unittest tests.test_rom09_bt_spp_model` (18 testes; o arquivo é SIMULADO e só lê o binário nos testes `BinaryAnchorTests`, que são pulados se o firmware não estiver no repo).

## 8. Verificação independente (sessão principal, 2026-12-15)

Re-desmontado com capstone 5.0.7 direto do binário `3586625b…9b17`, sem os scripts do agente:

| Afirmação | Faixa relida | Resultado |
|---|---|---|
| (a) `sub_104f0` fecha o 1º slot com `flag==1`; `spp_num` (r0) só vai ao log | 0x104f0..0x1056e | **confere**: testes em `[r3]`, `[r3,#0x24]`, `[r3,#0x48]`; `r0` só em `str r0,[sp]` (0x1051c) antes do log; `close` em 0x1053c e limpeza do slot em 0x1054e..0x10554 |
| (b) busca por bdaddr em `inst+0x20` e retorno sem revincular | 0x6a4f8..0x6a52e | **confere**: `bl 0xa1258` (comparação) → log → `movs r0,#0` → saída, sem teste de estado nessa faixa |
| (c) `ATST19` = buffer inicial; replay só se `G_MODE==0` | 0x6abf4..0x6ac28, 0xf6f00, 0xf6257 | **confere**: `ldrb r5,[r8]; cbnz` → grava `spp_num` no buffer e arma timer (`bl 0x3d154`); buffer `ff 00 07 00 "ATST19\r"`; `G_MODE` inicial `02`. Nenhum teste de `obdaddr` na faixa |
| Laço `sleep` com slot pendente | 0xfe1e..0xfe32 | **confere o laço** (`spp==0xff && flag==1` → `blx 0xbb74` → volta). Ser infinito depende de nenhuma outra thread mudar o slot: **PROVAVEL** |
| Patch 6.1 (30 bytes) | desmontagem dos bytes propostos | cabe em 0x104f6..0x10513; ramos só para 0x10514 (slot achado) e 0x10558 (nenhum); a cauda recarrega r1–r3 (0x10514..0x10518); `r0` preservado |

Limitação do patch 6.1 que bloqueia R09-10: é **passe único**. Um slot pendente (`spp==0xff`) anterior ganha de um slot
com `spp==spp_num` exato, e a queda do SPP do celular ainda fecha o socket pendente do OBD. Ainda falta varrer
desvios externos para dentro de 0x104f6..0x10513. Conclusão: mecanismo **CONFIRMADO_EM_FONTE** (estático), modelo
**SIMULADO**, campo **não reproduzido**, patch **não validado** → `BT_PENDENTE`.
