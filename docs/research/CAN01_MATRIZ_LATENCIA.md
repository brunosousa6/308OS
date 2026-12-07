# CAN-01 — matriz de sinais e pontos de latência (evidência estática + campo existente, offline)

Data: 2026-12-07. Sem ADB, sem UART, sem rede. Reaproveita `NWD_TRIPINFO_RE.md` (abrev. **TI**), `NWD_CANSETTING_RE_2.md` (**CS2**), `NWD_REVERSE_ENGINEERING.md` (**RE**), `VEHICLE_SIGNAL_MATRIX.md` (**VSM**), `TRIP_AB_DELTA.md`, `RAISE_CAPTURE_ANALYSIS.md` e `ADR-006/007`. Classes: **C** confirmado, **P** provável, **N** não verificado.
Caminho de dados (C): **rede PSA do carro → caixa Raise → UART `/dev/ttyS4` @38400 (dono: `com.nwd.can.setting`/`DataHandler`) → interface NWD → app** (`TI:105,108`; `UartConfig.ini:70-71`). A caixa **não** entrega CAN PSA bruto; IDs PSA-RE (ex.: `0x305`) não são IDs Raise (`VSM:38`, `DIRETRIZES_ESTEIRA.md:100`).

## 1. Interfaces NWD observadas (as únicas que o app usa)

| Interface | O que carrega | Direção/pedido | Evidência |
|---|---|---|---|
| **A. Binder `ICanRemote4OuterFeature` (CanService)**: callbacks `onDistributeCarInfo` (tx 2) e `onDistributeCanData` (tx 1: portas `6E 03 01 d FF`) | CarInfo (velocidade, hodômetro, temp. externa, setas, tensão, parâmetros do parser comum Raise 0x7D) e portas | Só inscrição (tx 11/17/27, `NwdTxGuard.java:20-36`); a NWD empurra | `NwdCanBinderLink.java:351-389`; `TI:35-46`; `RE:355-356` |
| **B. logcat tag `CAN`** (`canapp_debug=1`) | quadros **FD 0x33/0x34/0x35** (TripInfo) como hex | A NWD **escreve** o pedido `FD 04 8F <33/34/35> chk` quando a tela de viagem da NWD abre; a resposta é impressa | `NwdTripLog.java:120` (`logcat -v time -T 1 -s CAN:V`); `CS2:20-35` |
| **C. broadcasts do sistema** (`ACTION_BACKCAR_STATE_CHANGE`, `ILL_STATE_CHANGE`, `cardoor.*`, `ACTION_KEY_VALUE`/`F006…` volante) | ré, faróis, portas, volante | NWD emite | `ADR-006:6-10`; `NwdBroadcastLink.java` |
| **D. OBD-II (ELM, Bluetooth)** | RPM, ECT, etc. | Independente da NWD | fora do escopo (`ELM_*`) |

Não existe interface NWD estruturada para TripInfo (C): `TripInfo` não é `Parcelable`, só vai a callbacks in-process (`TI:23-31`); `addCallBack4Outerface` nunca difunde (`TI:44`); nenhum outro APK NWD republica viagem (`TI:95-164`). **Não inventar um Binder de TripInfo.**

## 2. Matriz de sinais

Legenda "PSA": existe como sinal no barramento do carro (PSA-RE, fonte externa; **não** prova exposição). "Raise/NWD": efetivamente exposto pela caixa/NWD por interface observada.
Frequência = o que se **sabe**; a cadência real do CarInfo (A) **não foi medida** (ver §5).

| Sinal | PSA (existe?) | Origem candidata → interface NWD | Unidade / conversão | Exemplo real (diagnostics) | Frequência / condição | Confiança | Consumidor no app (rg) |
|---|---|---|---|---|---|---|---|
| Consumo médio Trip A | N (não verificado) | Raise tipo 0x34 → **B** (log) | u16 bruto/10 = **L/100 km** (km/L=1000/bruto), res. 0,1 | `FD093400620032003D0E` → 0x0062=98 → 9,8 L/100 (`CS2:32`); painel em km/L confirmado pelo usuário (`diagnostics/session_20261206_101445/painel.csv:3`) | Após pedido 0x8F do painel NWD (resposta +127 ms) e 0x34 espontâneo às vezes (P; 3 ocorr., `CS2:35`) | **C** (97 e 98 vs painel, `RaiseConfidence.java:36`) | `NwdTripFrame.java:100` → `NwdTripStore.put` (`:69`) → `BoardModel.java:400` (origem RAISE, `:88-89`) e `TripRaiseDelta`/`MyTripRecorder` |
| Trip A vel. média | N | 0x34 d2-3 → B | u16 = km/h inteiro (limite 250) | mesmo quadro: 0x0032 = 50 km/h | idem | **P** (N=1, `RaiseConfidence.java:39`) | `NwdTripFrame.java:102` / `BoardModel` |
| Trip A distância | N | 0x34 d4-5 → B | u16 = km inteiro (limite 9999; 0x1999 sentinela) | 0x003D = 61 km | idem | **P** (N=1) | idem; delta de viagem (`TRIP_AB_DELTA.md:22-28`) |
| Trip B (consumo, vel., dist.) | N | 0x35 → B | idem | `FD093500A1001505F1EA`: 0x00A1=16,1 L/100; 21 km/h; 1521 km (`CS2:32`) | Só após pedido (1 ocorr., `CS2:35`) | consumo **P** (1 valor), demais **P** | idem |
| Consumo instantâneo | N | 0x33 d0-1 → B | u16/10 L/100 km; `0xFFFF` = parado/sem dado | `FD0E33FFFF008C…7D`: 0xFFFF (sentinela) (`CS2:32`) | Só após pedido (+16 ms) | **N** valor (só sentinela vista, `RaiseConfidence.java:37`) | `NwdTripFrame.java:100` |
| Autonomia | N | 0x33 d2-3 → B | u16 = km (limite 2000) | 0x008C = 140 km | Só após pedido | **P** (N=1) | `NwdTripFrame.java:102` → `BoardModel` Metric.RANGE |
| Distância viagem (instantâneo) | N | 0x33 d4-5 → B | u16 km (limite 6000) | 0x1999 = sentinela (`NwdTripFrame.java:80`) | Só após pedido | **N** (só sentinela, `RaiseConfidence.java:38`) | idem |
| Velocidade | P (PSA-RE; id não identificado) | CarInfo `mInstantanSpeed` (parser comum Raise 0x7D sub 3) → **A** | LE16/100 → km/h (P); **pode ser GPS** (`AbsSender.java:546-552`) | `VSM:46` (confirmado em campo "= GPS") | Evento do carro; cadência N | **C** (valor), origem **P** | `NwdCanProvider.java:271` (`freshFloatAt(SPEED)`), `NwdCarMerger.java:49` |
| Odômetro | N | CarInfo `mDrivingMile` (sub 4 d1-3 LE24) → A | km bruto | `painel.csv:5`: painel 127400 km; `VSM:47` confirmado | idem | **C** | `NwdCarMerger.java:62`; `NwdCanProvider.java:346-352` |
| Temp. externa | N | Raise 0x36/sub 9 d2 raw−40 → A (+ broadcast `ACTION_STATUSBAR_STRING`, `TI:53`) | °C (raw−40); −40 = inválido | `VSM:48` confirmado | evento; N | **C** | `NwdCanProvider.java:274`; `MainActivity.java:547` |
| Setas | N | CarInfo sub 1 d1 bit4/3 → A | bool; **lado físico N** | `VSM:49` | evento | **P/C** (existência C, lado N) | `NwdCanProvider.java:279` |
| Portas | N | quadro `6E 03 01 <bits> FF` → A (tx 1) | bits FL/FR/BL/BR/porta-malas | `ADR-007`; `VSM:50` | evento | **P** (validação física pendente) | `NwdDoorState`, `NwdCanProvider.java:395-415` |
| Ré / faróis / ACC | N | broadcast (C) / CarInfo sub 6 (ACC) | bool | `ADR-006:6-10` (físico 2026-11-27) | evento | **C** (ré, ILL); ACC **P** | `NwdCanProvider.java:141-149,281`; `BodyKick` |
| Volante (SWC) | P (`0x305` ângulo, `VSM:67`) | broadcast `F006…`/`ACTION_KEY_VALUE` | tecla | `ADR-006:10` | evento | **C** (tecla); ângulo **N** | `NwdBroadcastDecode` |
| RPM | N | CarInfo sub 10 LE16/4 → A | rpm | −1 com motor ligado (`VSM:53`) | — | **N** (provável ausente) | `NwdCanProvider.java:272`; usar OBD 0x0C |
| Temp. líquido | N | CarInfo sub 9 d3−40 → A | °C; raw 0 → −40 = "sem dado" (`TI:65`) | −40 observado (`TI:64-65`) | — | **N** | `NwdCanProvider.java:273`; usar OBD 0x05 |
| Tensão bateria | N | CarInfo sub 11 LE16/1000 (inteiro) → A | V (volts inteiros) | — | — | **N** | `NwdCanProvider.java:275` |
| Freio de mão | N | CarInfo sub 6 d1 bit0 → A | bool | 0 com freio puxado (`NwdCarMerger.java:55`) | — | **N / não confiável** | `NwdCarMerger.java:55` |
| Nível de combustível | N | nenhum analisador Peugeot grava `mOilSurplus` (`NwdCarMerger.java:68`) | — | — | — | **N** (sem fonte; OBD 0x2F não suportado) | `NwdCarMerger.java:68` |

Observações de integridade: (i) o checksum dos quadros FD fecha à mão: TX `04+8F+33=C6`, `…+34=C7`, `…+35=C8`; RX 0x34 `09+34+00+62+00+32+00+3D=0x10E → 0E`, 0x35 → `EA`, 0x33 → `7D` (soma len..payload, byte baixo; `NwdTripFrame.java:91-98`). (ii) `ACTION_DEBUG_CMD` pode injetar quadros falsos no log (`CS2:108`): validar checksum e faixa (já feito em `NwdTripFrame.parseFd`).

## 3. TripInfo só atualiza quando o painel nativo consulta?

- **Código (C):** o pedido 51/52/53 (`requestHostSetting`, `generateNullProtocal(4,0x8F)`) só é emitido por `queryInfo` da **UI** da NWD (`TripFragment.onResume`, `TripFragment.java:4750-4756`; `peugeot_3008/raise/CanManager.java:328-334`; `CanProtocalUtil.java:560-567`). `grep requestHostSetting|queryInfo(` fora da UI = 0; sem temporizador (`CS2:26`).
- **Campo (C, amostra pequena):** `FD048F33C6/…34C7/…35C8` em ≤1 ms e respostas +16 ms (0x33), ~+28 ms (0x34), +127 ms (0x35) (`diagnostics/session_20261206_101445/raise_logcat.txt:16339-16356`; também `logcat_full_2.txt:31753-31755`, `logcat_live.txt:29772-29774`).
- **Exceção (P):** 0x34 apareceu sem pedido em `raise_logcat.txt:15287,15386,20406`; 0x33/0x35 nunca sem pedido. Padrão do 0x34 espontâneo **não caracterizado** (N). `logcat_campo_0_5_5.txt:4411` (0x33) e 10×0x34 sem TX na janela (a tela pode ter sido aberta antes da captura; N).
- **Conclusão:** 0x33/0x35 só chegam por consulta do painel NWD (C código, C campo n≈4 trios); 0x34 pode vir espontâneo às vezes (P). **Não há evidência de atualização periódica fora do painel.** Logo, valores de Trip "vencem" (idade) quando ninguém consulta; o app deve mostrar a idade e nunca tratar como atual (já há `STALE`/idade em `RaiseTrip`).
- O CarInfo (interface A), ao contrário, é empurrado pela NWD a cada quadro do parser comum (P), independente da tela de viagem.

## 4. Pontos de instrumentação de latência (chegada → adaptador → modelo → tela)

Domínios de relógio **não misturar**: `logcat -v time` = hora civil (ms, sem ano); `System.nanoTime()`/`MonoClock.ELAPSED` = monotônico; `System.currentTimeMillis()` = civil do app. `NwdTripLog` já compara os dois (`CLOCK_JUMP_MS`, `NwdTripLog.java:276,291`).

| # | Instante | Onde medir (arquivo:linha) | Relógio / precisão | Observação |
|---|---|---|---|---|
| T0-A | Chegada do callback Binder do CarInfo na thread do binder | `NwdCanBinderLink.java:374-375` (`now`/`mono` capturados no início de `onTransact`, `:361`), `:386-388` (parse, `receivedWallMs`, log DEBUG) | mono ms + civil ms | Não há carimbo da **origem** (a NWD não manda hora): T0-A = limite inferior da latência |
| T1-A | Entrada no adaptador/merger | `NwdCarMerger.java:187` (`onCarInfo`, grava `at[i]` monotônico) | mono ms | idade usa `STALE_MS=30 s` (`NwdCanProvider.java:34`): janela de validade alta |
| T2-A | Publicação no `VehicleSnapshot` (provider) | `NwdCanProvider.java:231` (`read`), `:271-290` e `applyBoard :346-352` | mono ms (parâmetro `monoMs`) | **modelo puxado**: só lê quando `VehicleApi.step()` chama |
| T2b | Cadência do passo | `VehicleApi.java:38-58` (`MIN_STEP_MS=250`, tick `postDelayed(1000)`), `:76-90` (`read`→`BoardFeed.onVehicle`) | mono ms | **suspeito estrutural**: tick de 1 s + teto de 4 Hz pode somar até ~1 s antes do modelo |
| T3 | Publicação no `BoardModel` | `BoardFeed.java:23-30` (`onVehicle`, `model.update`) → `BoardModel.java:277` (`update`); Raise: `:400` | civil (`currentTimeMillis`) | misturar mono (idade do merger) e civil (`now`) aqui: registrar ambos |
| T4 | Apresentação | `BoardScreen.java:103,169` (`onVehicle`→`refresh`), `MainActivity.java:545-561` (dispatch a `current.onVehicle`/`panel`) | civil | T4−T3 é local (UI); medir com `Choreographer`/pós-layout só se T0→T3 for pequeno |
| T0-B | Linha do logcat pelo app (TripInfo) | `NwdTripLog.java:289` (`onLine`) | mono + civil | a hora **de origem** vem do próprio texto do logcat (`parseWall`, `:173`, ms civil): `nowWall − parseWall(l)` = atraso de leitura/processo logcat |
| T1-B | Decodificação e store | `NwdTripLog.java:295-305` → `NwdTripStore.java:69` (`put(f, atMono, wallMs, sid, simulated)`) | mono + civil | |
| T2-B | Validação e promoção | `BoardModel.java:400` (`RaiseTrip.compute`) | civil | |
| T-pedido | (opcional, só medição) TX do pedido pela NWD | linha `nwdapp_UartCommunication` `FD048F3x..` já no logcat do carro (`UartCommunication.java:127-128`, `CS2:30`) | civil, ms | permite medir pedido→resposta **sem** o app emitir nada |

Plano de medição (somente leitura, depois de DATA-01): registrar T0-A..T4 por sinal em CSV com `simulated` e domínio de relógio; comparar **tela NWD fechada × aberta**, carro parado (não automatizar abrir/fechar a tela NWD: disputa foco com o AA). Atribuir a lentidão ao primeiro trecho com mediana > 250 ms; enquanto não medido, **"indeterminada"**.

## 5. Lacunas exatas

1. **Cadência real do CarInfo (interface A)**: o log de resumo está atrás de `Log.isLoggable(DEBUG)` (`NwdCanBinderLink.java:388`) e não há linhas `carinfo ` nos logs de campo (grep em `diagnostics/session_20261206_101445/*.txt` = 0). Falta uma captura com T0-A habilitado.
2. **Atraso entre o evento no carro e o 1º byte na UART/NWD**: sem fonte (a NWD não carimba). Só se mede a partir de T0-A.
3. **0x34 espontâneo**: periodicidade e condição (falta captura longa com a tela NWD fechada).
4. **0x33/0x35 sem pedido**: arquivo ausente = captura longa só com Shell (sem abrir a tela de viagem); hoje n pequeno.
5. **`system/app/CanAllInOne.apk`** (hash `a7f72eb8…`) não analisado; `TI` já conclui que o em uso é o do `carconfig` (`CS2:8`).
6. Unidades fora de 0x34: `Trip B` consumo (1 valor), `autonomia` e velocidades médias: N=1 (`RaiseConfidence.java:39`).
7. Quem é dono da escrita na UART quando o Shell pedir (CAN-02): serialização de `UartWorker` e o ACK `writeACK2CanBox` por quadro (`DataHandler.java:287`).
