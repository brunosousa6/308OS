# ADR-018 — Consulta ativa restrita de TripInfo (0x33/0x34/0x35) pela caixa Raise

**Status: PROPOSTA — não aprovada; `NwdTxGuard` intacto.** Nada aqui está implementado nem habilitado. Esta ADR é material de decisão para o usuário (CAN-02, `308OS_INSTRUCOES_CLAUDE_ESTABILIZACAO.md:268-278`). Redigida em 2026-12-07 (offline: sem ADB, sem UART, sem rede).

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
5. **Único ponto externo de escrita conhecido (C no código):** `ICanRemote4OuterFeature` tx 5 `doCheckSumAndWriteData2Uart4CanBox(byte[])` (`service/outer/aidl/AbsFeature.java:175-181`) → `AbsCanProtocalUtil.addCheckSumAndWriteData2Uart4CanBox` (`service/abs/AbsCanProtocalUtil.java:17-26`: `absCanProtocal.calCheckSumAndWrite(bArr)` e `writeDataToCanBox`). **Aceita bytes arbitrários** (`TI:49`): exatamente o canal genérico que esta ADR **proíbe expor**. P: o buffer entregue é o quadro `FD 04 8F <q> <ck>` com o `ck` recalculado pela NWD; a forma exata do buffer (com ou sem `ck`) e a serialização com o ACK `writeACK2CanBox` (`DataHandler.java:287`) **não foram verificadas (N)**.
6. **Resposta só por log (C):** os quadros brutos não saem do `DataHandler` senão pelo logcat tag `CAN` com `canapp_debug=1` (ou `ACTION_DEBUG_DOOR`, volátil) (`CS2:56-66,107`). Sem isso o app não vê a resposta; `NwdTripLog.java:120` já a lê (somente leitura). Custo conhecido: log/ALog/upload da NWD (`CS2:81-101`).
7. **Atualização espontânea não provada:** 0x33/0x35 só após pedido; 0x34 aparece sem pedido às vezes (P, 3 ocorrências, `raise_logcat.txt:15287,15386,20406`) (`CS2:35`). Não há evidência de periodicidade fora do painel (CAN-01, `docs/research/CAN01_MATRIZ_LATENCIA.md` §3).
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
- Nova interface **separada** da Vehicle API de dados (que permanece somente leitura, ADR-004): `TripQuery` com `enum Query { TRIP_INSTANT, TRIP_A, TRIP_B }` e `requestRefresh(Query)`. **Sem** parâmetro `byte[]`/`int`/`String` livre; sem método genérico; não exposta a apps externos.
- Os bytes vêm de uma tabela estática `Query → byte[5]` com checksum **calculado e comparado a C6/C7/C8** no carregamento (falha = recusa total).
- **Guarda própria** `NwdQueryGuard` (classe pura, padrão = recusar) com allowlist de **um** código (tx 5) **somente com o payload exato** de uma das 3 consultas. **`NwdTxGuard` não é alterado**: `NwdTxGuard.isAllowed(5)` continua `false` e `NwdTxGuardTest` continua recusando 5. O caminho de TX é um serviço/`transact` separado, compilado atrás de flag de build **desligada por padrão**; antes da aprovação **nenhum `transact(5)` entra no código** (só codificador puro + testes).

### 3.3 Frequência máxima
- v1: **somente sob ação explícita do usuário** (botão "Atualizar viagem" de um menu avançado) e no máximo **1 trio a cada 10 s**; **sem polling periódico**. Justificativa: o painel nativo emite o trio uma vez por abertura de aba, sem repetição (`CS2:26`); o consumo médio e a distância mudam devagar (`TRIP_AB_DELTA.md`); a janela de resposta observada é ≤127 ms.
- Qualquer periodicidade futura (ex.: 1 trio/60 s) exige nova decisão com a cadência medida em CAN-01.

### 3.4 Timeout, recuo e desligamento
- Janela de resposta: 1 s após o TX (observado ≤127 ms). Sem resposta válida: recuo 10 s → 30 s → 60 s; **3 falhas seguidas desligam a consulta até o usuário religar**.
- Desliga imediatamente em: `unbind`/morte do `CanService`; ACC desligado ou carro sem CarInfo fresco; `canapp_debug`/leitor de log inativo (sem como ler a resposta, não consulta); chamada telefônica/ré (`BodyBridge`); Android Auto em foco quando configurado; chave do usuário; `simulated=true` (modo simulado **nunca** emite); versão/hash do `can.setting` diferente do verificado (`351d63fc…`, `CS2:8`).
- Sem fila: pedido em andamento bloqueia o seguinte (nunca 2 trios simultâneos). Sem retentativa automática dentro da mesma janela.

### 3.5 Correlação da resposta e checksum
- Resposta válida = quadro FD com `type == consulta`, `len` coerente, `ck` correto e **recebido após o TX** dentro da janela; tipos fora do pedido não fecham o pedido (0x34 espontâneo entra como dado, mas não conta como resposta). Reutiliza `NwdTripFrame.parseFd` (rejeita soma errada) e `RaiseConfidence`.
- Valores continuam classificados por `RaiseConfidence` (sentinelas `0xFFFF`/`0x1999` não são valor). Dado de consulta ativa recebe origem própria no `NwdTripStore` para não ser confundido com o espontâneo.

### 3.6 Dependências e riscos aceitos pelo usuário (se aprovar)
- Precisa de `canapp_debug=1` (log/ALog/upload da NWD, `CS2:81-101`) para ver a resposta.
- Escrita inicia no app da NWD por pedido do Shell; um erro no buffer (forma exata, N) poderia gerar quadro inesperado na caixa. Mitigação: ensaio com **um** quadro, conferir o TX gravado no logcat (`nwdapp_UartCommunication`) byte a byte contra a tabela.
- Serialização de `UartWorker` com o ACK por quadro (N).

## 4. Testes

**Negativos (offline, JVM; obrigatórios antes de qualquer habilitação):**
1. `NwdTxGuard.isAllowed(5) == false` e códigos 1–10,13–16,19–26,28+ continuam recusados (teste existente `NwdTxGuardTest`, inalterado).
2. `NwdQueryGuard` recusa: payload `FD048F38CB` (portas), `FD048F00..`, `FD048F36..`, `FD048F32..`, `FD04 8E 33 ..`, comprimento ≠ 5, `ck` errado, buffer vazio/nulo, qualquer código ≠ 5, 2 quadros concatenados, bytes recebidos de fora.
3. Tabela estática: C6/C7/C8 recalculados batem; qualquer divergência falha o carregamento.
4. API: não existe método que aceite bytes; teste de reflexão garante que `TripQuery` só expõe o `enum`.
5. Taxa: 2º pedido < 10 s é recusado; 3 falhas desligam; `simulated=true` nunca chama TX; flag de build desligada ⇒ nenhum `transact` alcançável.
6. Resposta: tipo errado, checksum errado, fora da janela, 0x34 espontâneo sem pedido ⇒ não fecha o pedido; sentinelas não viram valor.
7. Regressão: nenhuma mudança em `NwdTxGuard.java`, `NwdCanBinderLink` (inscrições) nem na Vehicle API de dados.

**Ensaio físico (só com autorização escrita nesta ADR; carro parado, central ligada, ACC):**
1. Pré: `canapp_debug` ligado conforme `docs/RUNBOOK_CENTRAL.md`; baseline (tela NWD fechada, sem consulta) registra idade dos quadros.
2. 1 pedido por vez, por ação do usuário; confirmar no logcat que o TX gravado é **exatamente** um dos 3 quadros da tabela e que a resposta fecha dentro da janela.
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
2. Forma exata do buffer de tx 5 e serialização do `UartWorker` (precisa ser verificada em `AbsCanProtocalUtil.writeDataToCanBox`/`UartCommunication` antes do ensaio).
3. Cadência medida em CAN-01 (CarInfo e 0x34 espontâneo) para provar que há ganho.
4. Aceitar `canapp_debug` permanente (log/ALog/upload NWD)?

**Responsáveis:** principal (decisão e integração), `reverse-engineer` (itens 2–3), revisor independente (guarda e testes). **Revisitar quando:** CAN-01 medir a lentidão ou o usuário decidir sobre a exceção.
