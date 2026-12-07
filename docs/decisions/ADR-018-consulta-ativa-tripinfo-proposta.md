# ADR-018 — Consulta ativa restrita de TripInfo (0x33/0x34/0x35) pela caixa Raise

**Status: PROPOSTA — não aprovada; `NwdTxGuard` intacto.** Nada aqui está implementado nem habilitado. Esta ADR é material de decisão para o usuário (CAN-02, `308OS_INSTRUCOES_CLAUDE_ESTABILIZACAO.md:268-278`). Redigida em 2026-12-07 (offline: sem ADB, sem UART, sem rede).

**Revisão A6a (P2-15, 2026-12-07, offline):** corrigidos (a) o conjunto de callbacks permitidos é `{11,12,17,18,27,28}` — **28 é permitido** (`NwdTxGuard.java:19-36`); a recusa vale para 1–10, 13–16, 19–26 e **29+**; (b) 0x34 dentro da janela, sem identificador de pedido, é associação temporal **ambígua**, não resposta causalmente provada; (c) a operação é **um trio único** (`requestTrio()`), com orçamento global de **≤3 quadros por 10 s** e sem periodicidade; (d) o formato de entrada do tx 5 e o percurso de escrita foram **verificados no código do APK** (§1.5; `docs/research/P2_15_TX5_ALTERNATIVAS.md`). Status continua **PROPOSTA**; `NwdTxGuard` intacto; nenhum `transact(5)` implementado.

## 0. Proibição vigente (não revogada por esta proposta)

- **ADR-004** (Vehicle API somente leitura; escrita exigiria "interface separada e ADR própria", `ADR-004-veiculo-somente-leitura.md:7`).
- **ADR-006** (provider NWD por callbacks de leitura; o app nunca envia nada que gere escrita na UART/caixa CAN, `NwdTxGuard.java:9-11`).
- **Complemento 1 de `docs/DIRETRIZES_ESTEIRA.md`** (`:90`, linha `:100`): "0x33–0x35 seguem; o 308 OS **não envia 0x8F**".
- Uma consulta de informação também **escreve** na UART da caixa. A autorização ampla de desenvolvimento (ADR-013) **não** é lida aqui como revogação desta restrição específica. **Antes de qualquer habilitação, o usuário precisa autorizar explicitamente esta ADR.** Até lá: `NwdTxGuard` e `NwdTxGuardTest` ficam como estão (refusam tx 5 e qualquer outro código fora de 11/12/17/18/27/28), e DATA, TRIP, áudio, OBD e AA não dependem desta proposta.

## 1. Contexto e evidência

Classes: **C** confirmado, **P** provável, **N** não verificado.

1. **O painel nativo consulta; o TripInfo não é público.** O pedido à caixa é montado e escrito pela UI da NWD ao abrir a aba de viagem: `TripFragment.java:4750-4756` → `peugeot/CanSettingController.java:134-146,187` → `peugeot_3008/raise/CanManager.java:328-334` (`requestHostSetting(...,51/52/53)`) → `CanProtocalUtil.java:560-567` (`generateNullProtocal(4,(byte)-113)` = **0x8F**, dado 0x33/0x34/0x35). Caminhos relativos a `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.can.setting/sources/com/nwd/can/` (C; `NWD_CANSETTING_RE_2.md:12-26`). Nenhuma outra transação AIDL/receiver/serviço dispara o pedido (`grep` = 0, `CS2:26`); não há temporizador (C).
2. **Bytes observados no campo (C):** `diagnostics/session_20261206_101445/raise_logcat.txt:16339-16341` (2026-12-06 10:33:32.960–.961, tag `nwdapp_UartCommunication`, TX do `can.setting`): `FD048F33C6`, `FD048F34C7`, `FD048F35C8` (3 quadros em ≤1 ms). Respostas: `FD0E33FFFF008C199900000000007D` (+16 ms, `:16343`), `FD093400620032003D0E` (`:16347`), `FD093500A1001505F1EA` (+127 ms, `:16356`). Repetido em `logcat_full_2.txt:31753-31755,39386-39388` e `logcat_live.txt:29772-29774`. Quadro vizinho **fora do escopo desta ADR**: `FD048F38CB` (0x38, portas; `raise_logcat.txt:16705`).
3. **Formato (C, confere à mão):** `FD len tipo… ck`; `len` = bytes após o `FD` (inclui `len` e `ck`); `ck` = byte baixo da soma `len..payload` (`NwdTripFrame.java:91-98`). TX: `04+8F+33=C6`, `04+8F+34=C7`, `04+8F+35=C8`.
4. **Quem é dono da UART (C):** `com.nwd.can.setting` abre `/dev/ttyS4` @38400 (`DataHandler.java:445-452`; `UartConfig.ini:70-71`); um segundo leitor/escritor competiria por bytes (`TI:108`). **O 308 OS não abrirá `/dev/ttyS4`** nem tratará a porta como SocketCAN.
5. **Único ponto externo de escrita conhecido (C no código):** `ICanRemote4OuterFeature` tx 5 `doCheckSumAndWriteData2Uart4CanBox(byte[])` (`service/outer/aidl/AbsFeature.java:175-181`) → `AbsCanProtocalUtil.addCheckSumAndWriteData2Uart4CanBox` (`service/abs/AbsCanProtocalUtil.java:17-26`: `absCanProtocal.calCheckSumAndWrite(bArr)` e `writeDataToCanBox`). **Aceita bytes arbitrários** (`TI:49`): exatamente o canal genérico que esta ADR **proíbe expor**. **Verificado no APK `351d63fc…` (P2-15; C no código, execução N):** o stub (`ICanRemote4OuterFeature.java:651-652`) faz `createByteArray()` (cópia do Parcel) e entrega a `RaiseCanProtocalFD.calCheckSumAndWrite` (`:26-28`), que **sobrescreve o último byte** do array com a soma dos bytes `1..len-2` (`:17-23`), sem validar `FD`, `len`, tipo nem tamanho (array vazio ⇒ `ArrayIndexOutOfBounds`). Logo a **entrada é o quadro completo com um byte reservado ao final** (`FD 04 8F 33 <qualquer>`, 5 bytes), exatamente o que a UI da NWD monta (`generateNullProtocal(4,0x8F)` → `byte[5]`, `RaiseCanProtocalFD.java:61-71`; `CanProtocalUtil.requestHostSetting`, `:560-567`). Um array de 4 bytes (sem reserva) teria o dado `0x33` sobrescrito: sairia `FD 04 8F 93`. Os quadros finais `FD048F33C6/34C7/35C8` são **consistentes** com essa entrada, mas **não a provam sozinhos**; a prova é o código. A escrita é **enfileirada** (`UartCommunication.writeData` → `ArrayBlockingQueue(10)` + uma thread escritora; `UartCommunication.java:127-134,150-151,26-48`), junto com o ACK `0xFF` por quadro recebido (`DataHandler.java:287,303,315` → `AbsCanProtocalUtil.java:86-102`, mesma fila); o retorno do tx 5 **não indica escrita** (UART nula, `isUpdateCan` ou exceção engolida retornam sem erro) e o log TX `nwdapp_UartCommunication` é emitido **antes** do `put` (prova enfileiramento, não escrita física).
6. **Resposta só por log (C):** os quadros brutos não saem do `DataHandler` senão pelo logcat tag `CAN` com `canapp_debug=1` (ou `ACTION_DEBUG_DOOR`, volátil) (`CS2:56-66,107`). Sem isso o app não vê a resposta; `NwdTripLog.java:120` já a lê (somente leitura). Custo conhecido: log/ALog/upload da NWD (`CS2:81-101`).
7. **Atualização espontânea não provada:** 0x33/0x35 só após pedido; 0x34 aparece sem pedido às vezes (P, 3 ocorrências, `raise_logcat.txt:15287,15386,20406`) (`CS2:35`). **Consequência:** as respostas **não carregam identificador de pedido**; um 0x34 recebido na janela após o TX pode ser a resposta **ou** um 0x34 espontâneo — a associação é **somente temporal e ambígua**, e é assim que esta ADR a trata (§3.5). Não há evidência de periodicidade fora do painel (CAN-01, `docs/research/CAN01_MATRIZ_LATENCIA.md` §3).
8. **Rotas já descartadas:** `FragmentActivity`+`fragmentclass=TripFragment` (traz a UI da NWD ao primeiro plano, disputa foco com AA/Shell, e escreve 0x8F do mesmo jeito; `CS2:43,50-52`); Binder próprio de TripInfo (não existe, `TI:20`); `IKernelFeature.request(byte[])` (MCU, escrita genérica, e a Raise não passa pelo MCU; `TI:102,105`); `ACTION_DEBUG_CMD` (injeção/falsificação, `CS2:108`); abrir/fechar a tela nativa por automação (CAN-01 item 3).

## 2. Objetivo

Reduzir a defasagem do **Trip A/B e do instantâneo** exibidos no Shell quando o painel nativo não está sendo consultado, **sem** automatizar a tela da NWD, **sem** abrir a UART e **sem** canal genérico. Meta mensurável (CAN-01): idade do último 0x34/0x35 ≤ N s quando o usuário pedir atualização; ganho a medir antes de decidir. Se a medição de CAN-01 não mostrar benefício, esta ADR é **rejeitada**.

## 3. Decisão proposta (somente se aprovada)

### 3.1 Conjunto fechado de mensagens (3)
| Nome | Quadro TX (hex) | Origem do quadro |
|---|---|---|
| `TRIP_INSTANT` | `FD 04 8F 33 C6` | observado (`raise_logcat.txt:16339`) |
| `TRIP_A` | `FD 04 8F 34 C7` | observado (`:16340`) |
| `TRIP_B` | `FD 04 8F 35 C8` | observado (`:16341`) |

Nada além disso: **0x38 (portas), qualquer outro 0x8F-xx, 0x7D, tipos de configuração/escrita de ajuste (ex.: luzes, travas) e qualquer byte vindo de fora são recusados**, inclusive se "parecerem" consultas.

### 3.2 API restrita (nunca canal de bytes)
- Nova interface **separada** da Vehicle API de dados (que permanece somente leitura, ADR-004): `TripQuery` com **uma única operação sem argumento**, `requestTrio()`, que enfileira, em ordem fixa, o trio fechado `TRIP_INSTANT, TRIP_A, TRIP_B` (o `enum Query` é interno: **não existe** pedido de um quadro isolado nem uma chamada por quadro). **Sem** parâmetro `byte[]`/`int`/`String` livre; sem método genérico; não exposta a apps externos.
- Os bytes vêm de uma tabela estática `Query → byte[5]` com checksum **calculado e comparado a C6/C7/C8** no carregamento (falha = recusa total).
- **Guarda própria** `NwdQueryGuard` (classe pura, padrão = recusar) com allowlist de **um** código (tx 5) **somente com o payload exato** de uma das 3 consultas. **`NwdTxGuard` não é alterado**: `NwdTxGuard.isAllowed(5)` continua `false` e `NwdTxGuardTest` continua recusando 5. O caminho de TX é um serviço/`transact` separado, compilado atrás de flag de build **desligada por padrão**; antes da aprovação **nenhum `transact(5)` entra no código** (só codificador puro + testes).

### 3.3 Frequência máxima
- v1: **somente sob ação explícita do usuário** (botão "Atualizar viagem" de um menu avançado) e sob **orçamento global de no máximo 3 quadros em qualquer janela deslizante de 10 s** (um trio inteiro ocupa o orçamento; sem 3 vagas livres o trio é **recusado inteiro**, nunca parcial). O orçamento é único para o processo: várias chamadas de `requestTrio()` não multiplicam quadros (a 2ª chamada dentro da janela é recusada). **Sem polling periódico e sem agendador**. Justificativa: o painel nativo emite o trio uma vez por abertura de aba, sem repetição (`CS2:26`); o consumo médio e a distância mudam devagar (`TRIP_AB_DELTA.md`); a janela de resposta observada é ≤127 ms.
- Qualquer periodicidade futura (ex.: 1 trio/60 s) exige nova decisão com a cadência medida em CAN-01.

### 3.4 Timeout, recuo e desligamento
- Janela de resposta: 1 s após o TX (observado ≤127 ms). Sem resposta válida: recuo 10 s → 30 s → 60 s; **3 falhas seguidas desligam a consulta até o usuário religar**.
- Desliga imediatamente em: `unbind`/morte do `CanService`; ACC desligado ou carro sem CarInfo fresco; `canapp_debug`/leitor de log inativo (sem como ler a resposta, não consulta); chamada telefônica/ré (`BodyBridge`); Android Auto em foco quando configurado; chave do usuário; `simulated=true` (modo simulado **nunca** emite); versão/hash do `can.setting` diferente do verificado (`351d63fc…`, `CS2:8`).
- Sem fila: pedido em andamento bloqueia o seguinte (nunca 2 trios simultâneos). Sem retentativa automática dentro da mesma janela.
- **Estado desconhecido recusa:** ACC, chamada ou marcha à ré sem leitura válida/recente (desconhecido) ⇒ a consulta é **recusada**, não presumida segura. Leitor de log ausente/inativo ⇒ recusa (sem como fechar o pedido).

### 3.5 Correlação da resposta e checksum
- Resposta **associada no tempo** (não causal: sem identificador de pedido) = quadro FD com `type == consulta`, `len` coerente, `ck` correto e **recebido após o TX** dentro da janela; tipos fora do pedido não fecham o pedido. **0x34 dentro da janela é AMBÍGUO** (pode ser espontâneo, `§1.7`): entra como dado com a origem `AMBIGUO`, e não conta como confirmação causal de que o pedido `TRIP_A` foi atendido; só 0x33 e 0x35 (não vistos espontâneos, amostra pequena, N) são tratados como "associados ao pedido", ainda sem prova causal. Reutiliza `NwdTripFrame.parseFd` (rejeita soma errada) e `RaiseConfidence`.
- Valores continuam classificados por `RaiseConfidence` (sentinelas `0xFFFF`/`0x1999` não são valor). Dado de consulta ativa recebe origem própria no `NwdTripStore` para não ser confundido com o espontâneo.

### 3.6 Dependências e riscos aceitos pelo usuário (se aprovar)
- Precisa de `canapp_debug=1` (log/ALog/upload da NWD, `CS2:81-101`) para ver a resposta.
- Escrita inicia no app da NWD por pedido do Shell; um erro no buffer (forma exata: C no código, §1.5; execução N) poderia gerar quadro inesperado na caixa. Mitigação: ensaio com **um** quadro, conferir o TX gravado no logcat (`nwdapp_UartCommunication`) byte a byte contra a tabela.
- Serialização com o ACK: **C no código** (§1.5): TX da NWD, TX de terceiros e o ACK `0xFF` por quadro recebido entram na **mesma fila FIFO** de 10 posições e podem se intercalar quadro a quadro; um trio do Shell pode ficar entre quadros da própria NWD. Não há espera de ACK entre os 3 quadros (campo: ≤1 ms entre eles, `raise_logcat.txt:16339-16341`). Escrita parcial/erro de E/S: engolidos (`printStackTrace`), sem retorno ao chamador (N quanto à frequência).

## 4. Testes

**Negativos (offline, JVM; obrigatórios antes de qualquer habilitação):**
1. `NwdTxGuard.isAllowed(5) == false` e códigos 1–10,13–16,19–26 e 29+ continuam recusados (**11,12,17,18,27,28 são os permitidos, inclusive 28**; um teste novo deve fixar exatamente este conjunto) (teste existente `NwdTxGuardTest`, inalterado).
2. `NwdQueryGuard` recusa: payload `FD048F38CB` (portas), `FD048F00..`, `FD048F36..`, `FD048F32..`, `FD04 8E 33 ..`, comprimento ≠ 5, `ck` errado, buffer vazio/nulo, qualquer código ≠ 5, 2 quadros concatenados, bytes recebidos de fora.
3. Tabela estática: C6/C7/C8 recalculados batem; qualquer divergência falha o carregamento.
4. API: não existe método que aceite bytes; teste de reflexão garante que `TripQuery` só expõe o `enum`.
5. Taxa: orçamento global ≤3 quadros por janela deslizante de 10 s; trio sem 3 vagas é recusado inteiro; três chamadas seguidas de `requestTrio()` liberam **no máximo um trio**; 3 falhas desligam; ACC/chamada/ré desconhecido e leitor ausente recusam; `simulated=true` nunca chama TX; flag de build desligada ⇒ nenhum `transact` alcançável.
6. Resposta: tipo errado, checksum errado, fora da janela, 0x34 dentro da janela ⇒ AMBÍGUO (não é confirmação causal); 0x34 sem pedido pendente ⇒ não fecha pedido; sentinelas não viram valor.
7. Regressão: nenhuma mudança em `NwdTxGuard.java`, `NwdCanBinderLink` (inscrições) nem na Vehicle API de dados.

**Ensaio físico (só com autorização escrita nesta ADR; carro parado, central ligada, ACC):**
1. Pré: `canapp_debug` ligado conforme `docs/RUNBOOK_CENTRAL.md`; baseline (tela NWD fechada, sem consulta) registra idade dos quadros.
2. 1 pedido por vez, por ação do usuário; confirmar no logcat que o TX gravado é **exatamente** um dos 3 quadros da tabela (o log TX precede o `put` na fila: prova enfileiramento, não escrita física; a prova de efeito é a resposta da caixa, ainda ambígua para 0x34) e que a resposta fecha dentro da janela.
3. Confirmar que o painel nativo, o AA, o OBD e o áudio **não** foram afetados (sem perda de foco, sem erro no `can.setting`, sem novo log de exceção em `eLog`).
4. Registrar latências (T-pedido→T0-B→T3) com a instrumentação de CAN-01 e comparar com a coleta sem consulta; se não houver ganho ⇒ rejeitar.
5. Parar na primeira anomalia.

## 5. Reversão

- Opção **desligada por padrão**; religar exige ação do usuário. Desligar = chave da UI ou flag de build; retorno imediato ao caminho atual (leitura do log + dado velho sinalizado).
- Reverter o commit remove o codificador/guarda; `NwdTxGuard` nunca foi alterado. Sem estado persistente que impeça o retorno. Nenhum efeito em `can.setting` (não é modificado) além do pedido original do painel.
- Se o ensaio físico mostrar qualquer comportamento inesperado na caixa/painel: desligar, registrar `FIELD_ROOT_CAUSES`, e esta ADR passa a "rejeitada".

## 6. Alternativas
- **A (padrão recomendado até decisão):** manter somente leitura (log + `canapp_debug`), mostrar idade e "indisponível/antigo"; opção do usuário de abrir a tela de viagem da NWD manualmente (NATIVE-01). Sem risco.
- **B:** esta proposta (3 consultas nomeadas).
- **C:** ROM própria com proxy da serial / provider (`CS2:124-136`): pesquisa; exige ADR separado e dono único da UART.

## 7. Pendências para decidir
1. O usuário autoriza explicitamente uma exceção estreita a ADR-004/006 e ao Complemento 1 (somente as 3 consultas)?
2. ~~Forma exata do buffer de tx 5 e serialização~~ **Resolvida no código (P2-15):** entrada = quadro completo de 5 bytes com byte final reservado (sobrescrito pelo `ck`); escrita por fila FIFO compartilhada com o ACK (§1.5). Resta **N**: comportamento em execução, escrita parcial e exceção não capturada (array vazio) no processo `can.setting`.
3. Cadência medida em CAN-01 (CarInfo e 0x34 espontâneo) para provar que há ganho.
4. Aceitar `canapp_debug` permanente (log/ALog/upload NWD)?

**Responsáveis:** principal (decisão e integração), `reverse-engineer` (itens 2–3), revisor independente (guarda e testes). **Revisitar quando:** CAN-01 medir a lentidão ou o usuário decidir sobre a exceção.
