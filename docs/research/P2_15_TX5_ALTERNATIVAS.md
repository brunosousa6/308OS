# P2-15 — Percurso do tx 5, alternativas ao logcat e PoC de lógica (offline, TX desabilitado)

Data: 2026-12-07. Agente A6a (`reverse-engineer`). Somente análise local de APK já extraído; **nada foi executado contra a central**, nenhum `transact(5)` foi escrito ou habilitado, `NwdTxGuard.isAllowed(5)` continua falso. Classes: **C** confirmado no código, **P** provável, **N** não verificado (execução/hardware). Complementa `NWD_TRIPINFO_RE.md` (**TI**), `NWD_CANSETTING_RE_2.md` (**CS2**) e a ADR-018 (corrigida nesta etapa, ainda PROPOSTA).

APK: `firmware/extracted/S212101/carconfig/app/.app/CanAllInOne.apk`, SHA-256 `351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3` (o instalado; `codePath=/nwdappconfig/app/.app/CanAllInOne.apk`, `dumpsys_com.nwd.can.setting.txt:211`). `J/` = `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting/sources/com/` (regenerável: `tools\bin\jadx.cmd -d <fora-do-git> --no-res <apk>`). SHA-256 (16 hex) dos fontes citados: `RaiseCanProtocalFD.java` `4ec4d593890b9399`; `AbsCanProtocalUtil.java` `d965e47371bf4d1f`; `AbsFeature.java` `3015c4dc53c38236`; `UartCommunication.java` `1c848e52d65f1458`; `UartWorker.java` `05f4ece70217676c`; `DataHandler.java` `20c3d0ba5f83c6a9`; `ICanRemote4OuterFeature.java` `8dd55f687e95e98b`.

## 1. Conclusão

1. **Formato de entrada do tx 5 (C):** o método `doCheckSumAndWriteData2Uart4CanBox(byte[])` espera o **quadro completo com um byte final reservado** (para o checksum): `FD 04 8F <q> <qualquer>` (5 bytes). Ele **sobrescreve** o último byte. Nenhum outro campo é validado. Os quadros finais `FD048F33C6/34C7/35C8` são consistentes com isso, **mas só o código prova** (§3).
2. **Escrita é enfileirada, sem retorno de sucesso (C):** o tx 5 devolve normalmente mesmo se a UART for nula, se houver atualização de CAN em curso ou se a thread escritora falhar; o log TX precede o enfileiramento (§4).
3. **ACK e quadros de terceiros dividem a mesma fila FIFO** (10 posições) com os quadros da própria NWD (C); não há espera de ACK entre os 3 quadros (C no código; ≤1 ms entre eles em campo).
4. **Callbacks permitidos hoje são `{11,12,17,18,27,28}`** (`vehicle/NwdTxGuard.java:19-36`); a ADR dizia "28+ proibidos": **errado**, corrigido (recusa = 1–10, 13–16, 19–26, 29+).
5. **0x34 na janela é ambíguo** (sem identificador de pedido; 3 ocorrências espontâneas já vistas, `CS2:35`). A ADR agora trata a associação como **temporal**, com **uma operação de trio** e **orçamento global ≤3 quadros/10 s**, sem periodicidade.
6. **Alternativas ao logcat (§6): resultado negativo útil.** Nenhuma cria fonte nova sem privilégio de plataforma, escrita ou o mesmo log; o logcat já em uso segue sendo o caminho de leitura.

## 2. Percurso completo do tx 5 (todas as linhas em `J/`, APK `351d63fc…`)

| # | Passo | Evidência | Classe |
|---|---|---|---|
| 1 | Bind a `CanService` (exportado, sem `android:permission`); `onBind` devolve a feature | `nwd/can/service/CanService.java:185-189`; manifest `:36-41` (TI:35) | C |
| 2 | Stub AIDL: `case 5: doCheckSumAndWriteData2Uart4CanBox(parcel.createByteArray()); parcel2.writeNoException();` | `nwd/can/sdk/outer/adil/ICanRemote4OuterFeature.java:651-654` | C |
| 3 | Sem checagem de chamador: `getCallingUid/checkCallingPermission/enforceCallingPermission/getCallingPid` = **0** ocorrências em `J/nwd/can` | grep em `J/nwd/can` | C |
| 4 | Implementação: se `mUart4CanBox != null` → `AbsCanProtocalUtil.addCheckSumAndWriteData2Uart4CanBox(uart, absCanProtocal, bArr)`; senão **retorna sem erro** | `nwd/can/service/outer/aidl/AbsFeature.java:175-181` | C |
| 5 | `mUart4CanBox`/`absCanProtocal` vêm de `AbsFeatureFactory.setUartAndProtocal(mUartCommunication, mCanProtocal)` | `nwd/can/service/DataHandler.java:522` | C |
| 6 | `addCheckSum…`: `if (isUpdateCan \|\| absCanProtocal == null) return;` (silencioso); `uart == null` → só loga; `absCanProtocal.calCheckSumAndWrite(bArr)`; opcionalmente `LogView.addList`; `writeDataToCanBox(uart, bArr)` | `nwd/can/service/abs/AbsCanProtocalUtil.java:17-30` | C |
| 7 | `calCheckSumAndWrite` do protocolo **Raise FD** (`canprovider_raise_fd` → `new RaiseCanProtocalFD()`, `AbsCanFactory.java:375`): `bArr[bArr.length-1] = calCheckSum(bArr,0,bArr.length)` | `nwd/can/service/protocal/raise/RaiseCanProtocalFD.java:26-28` | C |
| 8 | `writeDataToCanBox` → `uartCommunication.writeData(bArr)`; exceção engolida (`printStackTrace`) | `AbsCanProtocalUtil.java:103-109` | C |
| 9 | `UartCommunication.writeData`: `LOG.print(bArr)` (log TX `nwdapp_UartCommunication`) e **depois** `mWriteBlock.put(bArr)` (o `UartTransfer` é nulo neste construtor) | `android/utils/uart/UartCommunication.java:127-134` | C |
| 10 | Thread escritora única: `take()` → `mOutputStream.write(bArr,0,len)`; exceção capturada, laço continua | `UartCommunication.java:26-48`; fila `ArrayBlockingQueue(10, true)` em `:150`, thread em `:151` | C |
| 11 | A porta da caixa usa esse escritor: `new UartWorker(canUartCode, bitrate, 0, canProtocal)`; `mUartCommunication = uartWorker.getWriter()` | `DataHandler.java:445,448`; `android/utils/uart/UartWorker.java:135-137,183-185` | C |

(`UartTransfer.sendUartProtocal` → `IKernelFeature.request` é o caminho do **MCU/pneu** (`DataHandler.java:545-556`), não o da caixa CAN neste construtor: C.)

## 3. Buffer de entrada versus quadro final, checksum, mutação/cópia

- **Montagem nativa (C):** `RaiseCanProtocalFD.generateNullProtocal(i, tipo)` (`:61-71`): `n = i & 0xFF` (promovido a `getProtocalStartOffset()=3` se menor, `:94-96`); `new byte[n+1]`; `[0]=0xFD`, `[1]=n`, `[2]=tipo`. A NWD preenche o dado em `[3]` e chama o mesmo método do tx 5: `requestHostSetting` (`peugeot_3008/raise/CanProtocalUtil.java:560-567`): `generateNullProtocal(4, 0x8F)` → `byte[5]`, `[3]=0x33|0x34|0x35`. O trio sai em `peugeot_3008/raise/CanManager.java:328-331` (`b == 5`).
- **Checksum (C):** `calCheckSum(b, 0, len)` soma `b[1..len-2]` (exclui `FD` e o byte final) em `byte` (`:17-23`). `04+8F+33=C6`, `04+8F+34=C7`, `04+8F+35=C8` — **bate com os 3 quadros observados** (`raise_logcat.txt:16339-16341`, SHA-256 16 hex `2d41556cccab5829`).
- **Entrada ≠ "quadro sem checksum" (C):** o método **grava** o checksum no último byte, então a entrada **precisa** ter 5 bytes com o último reservado. Contraprova numérica: um array de 4 bytes `FD 04 8F 33` teria o `0x33` sobrescrito por `04+8F=93` e sairia `FD 04 8F 93` (tamanho errado, dado perdido). Quem monta a entrada deve usar o **quadro final já correto** (`FD 04 8F 33 C6`): o byte final é sobrescrito pelo mesmo valor, e a entrada fica idêntica ao quadro final.
- **Sem validação (C):** nenhum teste de `FD`, `len`, tipo, tamanho ou allowlist; array vazio ⇒ `bArr[-1]` ⇒ `ArrayIndexOutOfBoundsException` no processo `can.setting` (**N** se o Binder devolve a exceção ao chamador ou derruba o processo). Reforça a regra: **nunca** expor bytes livres.
- **Mutação/cópia (C):** o stub usa `createByteArray()` (cópia própria do servidor); a mutação do checksum **não volta** ao chamador (o parâmetro é `in`). Dentro do processo da NWD o mesmo array é entregue por **referência** à fila (`put` sem cópia, `UartCommunication.java:127-134`): quem reutilizar o array depois do `put` alteraria o que será escrito (relevante só para código em processo; o Shell cruza Binder e não reutiliza).

## 4. Fila, lock, ACK e escrita parcial

- **Fila (C):** FIFO justa de 10 posições (`UartCommunication.java:150`); `put` **bloqueia** a thread chamadora quando cheia (thread Binder do `can.setting` no caso do tx 5; `InterruptedException` engolida, `:127-134`).
- **Lock (C):** o único `synchronized` está **no `Runnable` escritor** (`UartCommunication.java:33` na numeração do jadx lido; `synchronized(this)` sobre o próprio Runnable) e **não** é lock compartilhado entre threads produtoras: a serialização vem do FIFO + escritor único. Não há lock que impeça intercalar quadros de origens diferentes **entre** itens da fila (cada item é escrito inteiro).
- **ACK (C):** a Raise FD tem ACK de 1 byte: `generateAckProtocal` → `{0xFF}` (`RaiseCanProtocalFD.java:56-58`), `getIsWriteACK()=true` (`:84-86`). Para **cada** quadro recebido válido a NWD chama `writeACK2CanBox` (`DataHandler.java:287,303,315` → `AbsCanManager.java:277-283` → `AbsCanProtocalUtil.java:86-101` → `writeDataToCanBox`) = **mesma fila**. Logo ACKs por quadros recebidos e quadros de terceiros (tx 5) se intercalam em ordem de chegada ao `put`. Entrada da caixa: bytes únicos `0xFF/0xF0/0xF3/0xFC` são tratados como "ack <-" no log (`:34-36`). **Não há espera de ACK entre quadros TX** (nenhum `wait/await/poll` no caminho 6–10): campo mostra 3 TX em ≤1 ms (`raise_logcat.txt:16339-16341`).
- **Escrita parcial/erro (C no código; frequência N):** erro de E/S no escritor é engolido; o chamador do tx 5 nunca sabe. O log TX **não prova escrita física** (é anterior ao `put`). A prova de efeito é a resposta da caixa.
- **Atualização de CAN em andamento:** `isUpdateCan` (estático) faz o tx 5 **descartar em silêncio** (`AbsCanProtocalUtil.java:18`).
- **Outros apps NWD:** `com.android.launcher` e `com.nwd.carad.service` contêm uma classe `com.nwd.can.outerfaces.AbsOuterface` que **implementa** (lado servidor) um `doCheckSumAndWriteData2Uart4CanBox` próprio (`…/AbsOuterface.java:49`, recebe `UartCommunication` no construtor); nenhum **chama** o tx 5 do `can.setting` (grep em todo o jadx: só as definições). O papel real dessas cópias não foi analisado (N).

## 5. Correções registradas na ADR-018 (`docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md`, ainda PROPOSTA)

| Antes | Depois | Por quê |
|---|---|---|
| teste: "códigos … 28+ continuam recusados" | recusa = 1–10, 13–16, 19–26, **29+**; permitidos `{11,12,17,18,27,28}` | `NwdTxGuard.java:19-36` inclui 28 |
| §1.5 / §3.6 / §7.2: forma do buffer e fila "N" | **C no código** (§3–§4 aqui) | este relatório |
| 0x34 espontâneo "não conta como resposta" | 0x34 na janela é **ambíguo** (sem ID de pedido) | `CS2:35` |
| `requestRefresh(Query)` com `enum` | **uma operação** `requestTrio()`; enum interno | evita 3 chamadas × 3 quadros |
| "1 trio a cada 10 s" | **orçamento global ≤3 quadros por janela deslizante de 10 s**; trio sem 3 vagas é recusado inteiro; sem polling/agendador | contrato A6/§11 |
| estados desconhecidos | ACC/chamada/ré **desconhecido ⇒ recusa**; leitor ausente ⇒ recusa | idem |
| ensaio: "TX gravado prova o quadro" | prova enfileiramento, não escrita | §4 |

## 6. Alternativas ao logcat para ler TripInfo (e demais quadros da caixa)

Pergunta: existe fonte melhor que o logcat do `can.setting` (tag `CAN`, `canapp_debug`/`ACTION_DEBUG_DOOR`, mais `nwdapp_UartCommunication` só para TX)? **Resposta: não demonstrada. Resultado negativo delimitado ao APK em uso e à evidência de campo disponível.**

| Alternativa | Fonte nova? | Depende de log? | Privilégio | Escreve? | Evidência | Veredito |
|---|---|---|---|---|---|---|
| **API instalada no firmware** (AIDL `ICanRemote4OuterFeature` 1–28, callbacks, broadcasts, `Settings.System`, provider) | **Não** para viagem: nenhum método/broadcast/chave carrega 0x33–0x35; `TripInfo` nem é `Parcelable` | Não | bind sem permissão | tx 1/5 escrevem; leitura só CarInfo/portas (já usadas) | TI:20-58; `J/nwd/can/service/data/TripInfo.java:4` | **Negativo (C)** |
| **Arquivo ALog** (`/sdcard/Android/data/com.nwd.can.setting/files/nwdLog/ALog`) | Não: mesma chamada `Logger.d` do `CanLog.print` | Sim (mesmo conteúdo; `Logger.*` talvez sempre grave: P) | leitura de dado de outro app em 7.1.1 sem root: N | Não | CS2:56-61,83-90 | **Pior que o logcat:** atraso até ~60 s, retenção, risco de upload (CS2:92-101) |
| **Debug volátil** (`ACTION_DEBUG_DOOR` liga `CanLog.print` sem reiniciar) | Não: liga o **mesmo** filtro do log | Sim | broadcast sem permissão a componente da NWD | muda estado do `can.setting` (não a UART) | CS2:107 | **Opção de ativação**, não fonte; padrão desligado, decisão do usuário |
| **`ACTION_DEBUG_CMD`** | Não (injeta quadros falsos e aciona ACK/UART) | Sim | broadcast sem permissão | **Sim (UART/ACK)** | CS2:108 | **Proibido** |
| **Provider próprio sobre o log** | Não: reembala o log que o Shell já lê | Sim | `READ_LOGS` (dev/priv) | Não | CS2:124-136 | Só para ROM; sem ganho de latência |
| **Hook/patch no `can.setting` / publicar `mTripInfo`** | **Sim** (única que cria fonte nova) | Não | reassinar com chave de plataforma (não temos) ou root/framework hook (N, não avaliado) | altera `/nwdappconfig` (partição da NWD) | TI:12; CS2:135 | **Fora do escopo/ADR**; nada testado |
| **Leitor próprio de `/dev/ttyS4`** | Sim | Não | acesso à serial | compete com a NWD (dono: `DataHandler.java:445`) | CS2:135 | **Proibido** (ADR-018 §1.4) |
| **Log RX da UART (`JLog`)** | Não | Sim | — | Não | `UartWorker.java:66-68`: RX só imprime se `i4 > 874` bytes; TX sim | Inútil para quadros curtos |
| **`IKernelFeature.request`** | n/a (MCU, não a caixa Raise) | Não | — | Sim (MCU) | TI:102,105 | Descartado |
| **PSA-RE / material público** | Não | — | — | — | — | Só contexto; **não** comprova serial Raise nem Binder NWD |

## 7. Especificação da PoC de lógica para A6b (sem Binder, sem `transact`, sem UART, sem `ACTION_DEBUG_CMD`)

Local sugerido: classes puras (sem `android.*`) em `android/app/src/main/java/br/os308/shell/vehicle/lab/` **sem nenhuma referência de produção**, ou inteiramente em `src/test`; o transporte falso fica só em `src/test`. Decisão de pacote com o arquiteto. **Proibido:** qualquer classe que chame `IBinder.transact`, `bindService` do `CanService` ou `NwdTxGuard` alterado; `NwdTxGuard.isAllowed(5)` permanece falso e `allowedCodes()` permanece exatamente `{11,12,17,18,27,28}` (teste de regressão).

1. **Enum fechado:** `TripQueryKind { TRIP_INSTANT(0x33, 0xC6), TRIP_A(0x34, 0xC7), TRIP_B(0x35, 0xC8) }`; sem fábrica a partir de `int/byte[]/String`.
2. **Codificador `TripFrameCodec`:** `byte[] entry(kind)` retorna **5 bytes `FD 04 8F q ck`** com `ck` já correto (entrada = quadro final); `int checksum(byte[] frame)` = soma de `[1..len-2]` em byte; **auto-verificação no carregamento** (C6/C7/C8; divergência ⇒ recusa total); `byte[] nativeOverwrite(byte[] in)` modela `RaiseCanProtocalFD.calCheckSumAndWrite` (sobrescreve o último byte) para testar equivalência entrada↔final; teste do **contraexemplo** de 4 bytes ⇒ `FD 04 8F 93`.
3. **Estado `TripQueryController`:** estados `IDLE`, `AWAITING(window 1 s)`, `BACKOFF(10 s → 30 s → 60 s)`, `DISABLED` (após **3 falhas seguidas**; religa só por `userReenable()`). Relógio injetado (`LongSupplier monoMs`, monotônico). Única operação mutável pública: `Result requestTrio(Context ctx)`; `ctx` = instantâneo `{acc, call, reverse: TRUE|FALSE|UNKNOWN, readerActive, simulated, buildFlagOn}`. Resultados: `ACCEPTED`, `REFUSED_BUDGET`, `REFUSED_BUSY`, `REFUSED_BACKOFF`, `REFUSED_DISABLED`, `REFUSED_UNKNOWN_CONTEXT`, `REFUSED_CALL_OR_REVERSE`, `REFUSED_NO_READER`, `REFUSED_SIMULATED`, `REFUSED_FLAG_OFF`.
4. **Orçamento global `TripQueryBudget`:** janela deslizante de 10 s, **3 quadros**; `requestTrio` reserva **3 vagas de uma vez** (trio inteiro ou nada); reserva **não é devolvida** em falha; várias chamadas seguidas liberam **no máximo um trio**. Sem `Handler`/agendador/periodicidade.
5. **Resposta (`onFrame(type, checksumOk, elapsed)`):** só dentro da janela e com `ck` correto; **0x33 e 0x35** ⇒ "associado no tempo"; **0x34 ⇒ `AMBIGUOUS`** (registrado como dado, nunca confirma). Sucesso = 0x33 **e** 0x35 válidos na janela (0x34 não conta). Tipo/`ck` errado, fora da janela, sentinelas ⇒ não fecha. Falha ⇒ backoff; 3 seguidas ⇒ `DISABLED`; sucesso zera contadores.
6. **Transporte falso (`FakeTripTransport`, só teste):** `boolean enqueue(byte[] frame)` grava os frames **na ordem**, pode simular falha/recusa; verificar exatamente `[33,34,35]` e bytes `FD048F33C6, FD048F34C7, FD048F35C8`. Jamais Binder.
7. **Testes obrigatórios (JVM):** limite global (4º quadro em <10 s recusado; trio sem 3 vagas recusado inteiro); três `requestTrio()` seguidos ⇒ 1 trio; timeout 1 s ⇒ falha; backoff 10/30/60; três falhas ⇒ `DISABLED` até `userReenable`; ACC/chamada/ré `UNKNOWN` ⇒ recusa; chamada ou ré `TRUE` ⇒ recusa; leitor ausente ⇒ recusa; `simulated` ⇒ nunca chama o transporte; flag desligada (padrão) ⇒ nenhum `enqueue`; ordem e checksum dos 3 quadros; equivalência `nativeOverwrite(entry(k)) == entry(k)`; 0x34 na janela ⇒ `AMBIGUOUS`; reflexão: nenhuma API pública aceita `byte[]`/`int`/`String` livre além do contexto e do `onFrame` interno; regressão `NwdTxGuard`/`NwdTxGuardTest` inalterados.

## 8. Lacunas exatas (só execução/hardware as fecham)

1. Se uma `ArrayIndexOutOfBounds` no stub é devolvida ao chamador ou derruba o `can.setting` (N).
2. Frequência real de falha de escrita (E/S engolida) e se a fila de 10 enche sob carga (N).
3. Cadência real do 0x34 espontâneo e se 0x33/0x35 existem sem pedido (CAN-01, N).
4. Que o `can.setting` em execução coincide com este APK/hash (`351d63fc…`): conferir o hash no aparelho antes de qualquer ensaio (N).
5. Papel das classes `AbsOuterface` em `launcher`/`carad.service` (N).
