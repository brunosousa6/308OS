# 308OS — Receita técnica de implementação CAN + OBD2 + PSA/ECU

**Revisão:** 1.0 · 10/12/2026  
**Repositório:** `https://github.com/brunosousa6/308OS`  
**Base Git auditada:** `028eeab548e25737bcb5ff691a912f79da38a029` (`main`, CI `success` na checagem).  
**Carro de referência:** Peugeot 308 T7/T71 Active, ano/modelo 2015, 1.6 EC5 Flex 1.587 cm³, central NWD Allwinner T3, Android 7.1.1/API 25, 1024×600. ECU ME749_EC5 é **hipótese de compatibilidade**, não peça identificada no carro.  
**Destinatário:** Claude Code Opus (arquiteto/gestor/integrador), agentes Claude Sonnet/Haiku (implementação e testes). **Sem Codex.**  
**Natureza:** instrução de modificação de código, não patch aplicado e não evidência de validação física.

> **Leia isto primeiro.** Este documento identifica classes e métodos existentes na base auditada, fornece receitas de alteração e exemplos de código Java/Python. Não substitua arquitetura funcional por protótipos paralelos. Não marque uma fonte como confirmada apenas porque a especificação PSA-RE a documenta. O G12 (recuperação sem Android) fica no backlog e **não bloqueia esta rodada**, conforme decisão do proprietário. Não gerar ROM nem instalar na central nesta tarefa de software.

---

## 0. Objetivo de produto e definição de pronto

Queremos aumentar a quantidade e **a confiabilidade** dos dados do 308OS, preservando o que já funciona:

1. **OBD2 estável e mensurável:** cada PID deve distinguir resposta válida, `NO DATA`, `TIMEOUT`, falha de adaptador e **erro de decodificação**. Comparar qualidade dos últimos 60 segundos com a sessão inteira. Testar `ATAT1` de maneira opt-in e reversível, não trocar o padrão sem teste.
2. **CAN/NWD melhor aproveitado:** reutilizar NWD CAN e Raise, investigar os FD desconhecidos offline, correlacionar Trip A/B, abrir rota para mais sinais sem confundir o protocolo serial da Raise com quadros brutos CAN da Peugeot.
3. **Tanque e etanol:** decodificadores PSA **puros**, prontos para replay, mas não integrados como leitura real até comprovar barramento/ECU e dados no mesmo veículo.
4. **Consumo e viagens:** origem e frescor por sinal; speed-density continua `ESTIMADO`, não se transforma em medição porque um campo CAN foi encontrado em documentação.
5. **Demonstração:** testes automatizados, comparação de logs, relatório de variáveis `confirmada / provável / não verificada`, commits pequenos e CI verde.

**Não fazer nesta rodada:** flash, gravação de firmware, mudança de MCU, ativar consultas Raise no carro, varredura de serviços proprietários às cegas, alterar segurança da BSI/ECU, enviar comandos de travas/atuadores, usar o VIN nos logs. É permitido **desenvolver e testar offline** decodificadores, infraestrutura e contratos para pilotos controlados posteriores.

### 0.1 Fatos efetivamente observados x hipóteses

| Item | Evidência | O que se pode afirmar |
|---|---|---|
| OBD protocolo `A5` | `docs/research/ECU_PIDS_REAIS_20261210.md` | ECU vista pelo ELM usa **ISO 14230-4 KWP fast**, não assumir `ATSP6`/CAN de emissões. `A5` inclui autodetecção do protocolo 5. |
| Bitmaps de PIDs | `4100BE3EB811`, `412080000001`, `414002000400` | `012F` (nível), `0152` (etanol), `015E` (fuel rate) e `0110` (MAF) não anunciados pela ECU observada. |
| Raise Trip A/B | `docs/research/RAISE_TRIP_AB_C07_20261210.md` | FD `0x33/0x34/0x35` real, 0x34 também espontâneo; unidade das médias A/B **L/100 km × 10** confirmada em duas leituras. Consumo instantâneo do 0x33 ainda não confirmado. |
| PSA-RE CAN `0x612`, `0x161`, `0x221` | YAML externo AEE2004 | Campos candidatos para tanque (litros/%), consumo instantâneo e autonomia; **não** prova que os quadros chegam ao app. |
| PSA-RE ECU `ME749_EC5` LID `C0` | YAML externo | Campo `PERCENTAGE_OF_ALCOHOL` no 20º byte de payload, fator 0,39%; **não** prova que a ECU instalada seja essa ou que o ELM consiga acessar o transporte. |
| NWD e OBD | código `VehicleApi.step()` | A leitura paralela NWD CAN + OBD **já existe**. Não reimplementar outro polling em UI. |
| Quadro Raise fora de 33/34/35 | capturas citadas em `RAISE_TRIP_AB_C07_20261210.md` | Há exemplos de `0x02`, `0x36`, `0x38`, `0x7D`; significado não identificado. |

### 0.2 Checagem de integridade da base antes de qualquer edição

No PowerShell na pasta do repositório:

```powershell
python .claude/skills/308os-session-recovery/state.py
git status --short
git rev-parse HEAD
git log -5 --oneline
git fetch origin
git rev-parse origin/main
```

**Política de base:** `028eeab...` é a referência de análise, **não** ordem para apagar commits posteriores. Se `origin/main` avançou, consultar o diff `028eeab..origin/main` somente nos módulos deste roteiro; continuar do `origin/main` quando compatível. Se a worktree tiver mudanças, não sobrescrever: identificar dono, preservar e integrar. Usar um branch de integração `feat/can-obd-r2` criado do `origin/main` efetivo, e anotar o SHA escolhido em `STATUS.md`.

Primeiro rode testes da base, usando a rotina instalada no projeto (evitar rodar todos a cada edição):

```powershell
cd android
.\gradlew.bat testEvalDebugUnitTest testLauncherDebugUnitTest
cd ..
python -m unittest discover -s tests
pwsh tests/test_scripts.ps1
```

Se Java não for o JDK 17, usar o `JAVA_HOME` já registrado no `CLAUDE.md`. Nunca atualizar Gradle/SDK por conveniência; Android 7.1/API 25 e ARMv7 seguem alvo obrigatório.

---

## 1. Mapa exato do código: o que tocar, o que preservar

| Frente | Arquivo existente | Localização/alteração exata | Não fazer |
|---|---|---|---|
| Qualidade do PID | `android/app/src/main/java/br/os308/shell/vehicle/Obd2VehicleProvider.java` | `snapshot(...)`, laço após `ElmSession.decodeReply(reply)`; `softRetest010C()` | Não contar `DATA` bruto que não decodificou como valor válido. |
| Métricas recentes | `.../vehicle/ObdPidMetrics.java` | enum `Outcome`, `Stat`, `record()`, nova `recent(cmd,now,windowMs)` | Não apagar métricas acumuladas nem mudar `Row` antigo sem compatibilidade. |
| Classificação | `.../vehicle/PidCapability.java` | `queryOf(ObdPidMetrics.Outcome)` já tem `Query.DECODER_ERROR` | Não confundir erro de decoder com falha do Bluetooth. |
| Scheduler | `.../vehicle/ObdScheduler.java` | `onNoData`, `onTimeout`, `nextPass`, `skipForSpeed` | **Já há** FAST/MEDIUM/SLOW e perfil LOW_LOAD. Não adicionar um segundo loop. |
| AT init | `.../vehicle/ObdGuard.java` | `INIT_SEQUENCE`, `check()` | Manter `ATAT0` padrão; `ATAT1` só em whitelist experimental. |
| Transporte | `.../vehicle/ElmTransport.java` | `sendLine`, `isExtendedDiag`, `isFixedProto` | Nunca usar `writeRaw()` fora da guarda. |
| Sessão ELM | `.../vehicle/ElmSession.java` | `send`, `initSequence` | Validar o mesmo comando na sessão **e** no transporte. |
| Preferência | `.../vehicle/Obd2VehicleProvider.java` | `fromPrefs()` e `chooseFixedProto()` | Protocolo fixo **já implementado** com três confirmações. |
| Tela OBD | `android/app/src/main/java/br/os308/shell/screens/ObdScreen.java` | bloco de adaptador, linha de taxa, aviso de DATA válido | Não exibir “ao vivo” sem dado fresco. |
| Viagens/consumo | `.../vehicle/TripEstimator.java`, `SpeedDensity.java`, `BoardFeed.java` | usar apenas percentual de álcool validado e com origem | Não trocar E30 assumido por valor documental não observado. |
| CAN da central | `.../vehicle/NwdCanProvider.java`, `NwdCanDecode.java`, `NwdCanBinderLink.java` | código read-only de CarInfo/broadcasts, já existente | Não inserir ID PSA bruto em `NwdCanDecode`. |
| Captura Raise | `.../vehicle/NwdTripLog.java`, `NwdTripFrame.java`, `bridge/VehicleBridge.java` | decoder 33/34/35 **já existe**; adicionar ferramenta auxiliar offline | `FrameTap` só vê quadros 33/34/35 aceitos: não alegar que entrega 0x38. |
| PSA offline | `tools/psa_re_extract.py` e `vehicle/psa/*.json` | extrator atual já resolve herança e prepara diagnóstico | Não executar scripts de terceiros clonados. |
| Testes | `android/app/src/test/java/br/os308/shell/` e `/vehicle/`; `tests/` | acrescentar testes curtos, por módulo | Não alterar testes apenas para “ficar verde”. |

Abreviação `.../vehicle/`: `android/app/src/main/java/br/os308/shell/vehicle/`.

---

## 2. Receita R1 — corrigir o `DECODER_ERROR` que hoje é ocultado

**Prioridade P0, esforço Sonnet BAIXO/MÉDIO, 3 arquivos centrais + testes.**

### Problema confirmado no código

Em `Obd2VehicleProvider.snapshot(...)`, perto da linha **1285 da base**, `ElmSession.decodeReply(reply)` pode retornar `null` mesmo quando `reply.status == "DATA"`. O fluxo cai em `failed.put(key, reply.status)` e em `metrics.record(key, outcomeOf(reply.status), ...)`. Atualmente `outcomeOf("DATA")` vira `Outcome.DATA`; logo, um dado que não passou pelo decoder **infla o contador de sucesso** e pode contaminar a classificação.

Há segundo caminho equivalente em `softRetest010C()`, perto da linha **1419**. Ambos precisam ser corrigidos.

### Passo 1 — `ObdPidMetrics.java`

Alterar enum de:

```java
public enum Outcome { DATA, NO_DATA, TIMEOUT, ERROR, UNABLE_TO_CONNECT }
```

para:

```java
public enum Outcome {
    DATA, NO_DATA, TIMEOUT, ERROR, UNABLE_TO_CONNECT, DECODER_ERROR
}
```

Em `record(...)`, o `default` já soma em `errors`; portanto `DECODER_ERROR` deve entrar em `errors` e **não** atualizar `lastDataAt`. Não reclassificar o `Outcome.DATA` de respostas realmente decodificadas.

### Passo 2 — `PidCapability.java`

Em `queryOf(...)`, acrescentar o caso **antes** do `default`:

```java
case DECODER_ERROR:
    return Query.DECODER_ERROR;
```

`Query.DECODER_ERROR` e `Availability.NO_DECODER` já existem; reutilizar. Se houve DATA válido anteriormente, `Availability` pode continuar `AVAILABLE`/`STALE` conforme a idade, mas o **último evento** mostra `DECODER_ERROR`.

### Passo 3 — `ObdScheduler.java`

O método `onNoData(...)` aumenta `misses` e pode silenciar um PID nunca lido. Um payload **malformado não significa PID não suportado**; criar método explícito sem penalizar a capacidade do PID:

```java
/** Erro de parser: não concluir que a ECU não suporta o PID. */
public synchronized void onDecoderError(int pid) {
    // Não modifica misses, streak, unsupportedUntil nem lastDataAt.
    // A tentativa já foi registrada em attempted(...).
}
```

Caso o linter proíba método vazio, substitua por comentário junto a uma decisão explícita no provedor; a regra funcional é **não chamar `onNoData()` nem `onData()`** nessa situação.

### Passo 4 — `Obd2VehicleProvider.java`, função `snapshot(...)`

Logo **depois** do bloco `if (v != null) { ... continue; }` e **antes** de `failed.put(key, reply.status)`, inserir:

```java
if ("DATA".equals(reply.status)) {
    // A ECU/ELM entregou bytes, mas nosso decoder não conseguiu validá-los.
    // NÃO tratar como DATA válida, nem como NO DATA/não suportado.
    failed.put(key, "DECODER_ERROR");
    metrics.record(key, ObdPidMetrics.Outcome.DECODER_ERROR,
            tr - c0, tr);
    if (sig != null) {
        bank.miss(sig, lv, tr, SignalBank.Q_ERROR, SignalBank.Origin.OBD);
    }
    scheduler.onDecoderError(pid);
    continue;
}
```

No `softRetest010C()`, após `if (v != null) { ... return true; }`, antes do fallback, inserir o equivalente com variáveis **locais existentes nessa função**:

```java
if ("DATA".equals(r.status)) {
    metrics.record(key, ObdPidMetrics.Outcome.DECODER_ERROR,
            tr - c0, tr);
    if (sig != null) {
        bank.miss(sig, lv, tr, SignalBank.Q_ERROR, SignalBank.Origin.OBD);
    }
    scheduler.onDecoderError(pid);
    return false;
}
```

**Cuidado:** `ElmSession.parseReply` já retorna `ERROR` para algumas respostas curtas. Este caso é para `Reply(DATA)` cujo decoder final rejeita. Não mudar a semântica de `NO DATA`, `TIMEOUT` ou `UNABLE TO CONNECT`.

### Testes obrigatórios R1

- Em `ObdPidMetricsTest`: gravar `DECODER_ERROR`; assert `data==0`, `errors==1`, `ageMs==-1`.
- Em `PidCapabilityTest`: `queryOf(DECODER_ERROR)==Query.DECODER_ERROR`; sem DATA anterior, o estado `NO_DECODER` é coerente; com DATA anterior, preservar `lastValidAt` e marcar última consulta com erro.
- Em teste do provedor com `ReplayTransport`: simular uma resposta classificada como DATA mas rejeitada pelo decoder, validar que `dataCount` e sucesso não aumentam; fabricar essa resposta **somente como fixture sintética**.
- Em `ObdSchedulerTest`: chamar `onDecoderError` repetidamente e garantir que `unsupported()` não passa a incluir o PID.

**Aceite:** nenhum DATA inválido conta como dado útil; PID não vira “não suportado” por erro local do parser; comportamento antigo de PID válido preservado.

---

## 3. Receita R2 — taxa de DATA real nos últimos 60 s e 5 min

**Prioridade P0, esforço Sonnet BAIXO. Arquivo principal `ObdPidMetrics.java`.**

### Por que precisa mudar

A classe `ObdPidMetrics` já guarda **256 latências recentes por PID**, e exporta p50/p90/p99. Porém `Row.attempts`, `Row.data` e `Row.successRate()` são **acumulados desde a criação do provedor**. Assim, uma hora de comunicação boa pode esconder cinco minutos de falha. Não reimplementar `ObdRequestLog`: ele já guarda o anel curto de requisições com contexto de conexão.

### Passo 1 — aproveitar o ring existente

Em `ObdPidMetrics.Stat`, acrescentar **duas estruturas** alinhadas com `lat[]`:

```java
final long[] at = new long[RING];
final Outcome[] outcomes = new Outcome[RING];
```

Em `record`, ANTES de incrementar `s.head`, usar o **mesmo índice** em todas as estruturas:

```java
s.lat[s.head] = Math.max(0L, latencyMs);
s.at[s.head] = now;          // clock monotônico do provedor
s.outcomes[s.head] = o;
s.head = (s.head + 1) % RING;
```

**Não** zerar a contagem antiga; `Row` deve continuar compatível com o código atual.

### Passo 2 — acrescentar DTO puro para a janela

Dentro de `ObdPidMetrics`, acrescentar a classe e o método:

```java
public static final class Recent {
    public final int attempts, data, noData, timeouts, decoderErrors, errors;

    Recent(int attempts, int data, int noData, int timeouts,
           int decoderErrors, int errors) {
        this.attempts = attempts;
        this.data = data;
        this.noData = noData;
        this.timeouts = timeouts;
        this.decoderErrors = decoderErrors;
        this.errors = errors;
    }

    /** Sem amostras, não existe taxa; a UI mostra um traço, não 0%. */
    public Double rate() {
        return attempts == 0 ? null : (double) data / attempts;
    }
}

public synchronized Recent recent(String cmd, long now, long windowMs) {
    Stat s = stats.get(cmd);
    if (s == null) return new Recent(0, 0, 0, 0, 0, 0);
    int a = 0, d = 0, nd = 0, to = 0, de = 0, er = 0;
    long span = Math.max(0L, windowMs);
    for (int i = 0; i < s.n; i++) {
        long age = now - s.at[i];
        if (age < 0 || age > span) continue;
        Outcome o = s.outcomes[i];
        if (o == null) continue;
        a++;
        switch (o) {
            case DATA: d++; break;
            case NO_DATA: nd++; break;
            case TIMEOUT: to++; break;
            case DECODER_ERROR: de++; break;
            default: er++; break;
        }
    }
    return new Recent(a, d, nd, to, de, er);
}
```

A janela efetiva é **“até 60 segundos, limitada às 256 tentativas guardadas para o PID”**. Documentar isso na UI/exportação. Para visão global de todos os PIDs, somar as janelas `recent(...)` dos PIDs do escalonador, não misturar tempos civis com monotônicos. Avaliar se `n=256` é suficiente nas taxas reais; se o ring truncar a janela, exibir `amostra truncada` em vez de alegar cobertura completa.

### Passo 3 — expor no provedor sem quebrar a UI

`Obd2VehicleProvider` já tem `metrics` e APIs de diagnóstico. Acrescentar:

```java
/** Qualidade do PID na janela recente; nenhuma consulta extra à ECU. */
public ObdPidMetrics.Recent pidRecent(String command, long windowMs) {
    return metrics.recent(command, clock.nowMs(), windowMs);
}
```

`clock` é o mesmo monotônico do registro de métricas. Não usar `System.currentTimeMillis()` aqui.

### Passo 4 — interface

Em `ObdScreen.java`, junto de `adRate`, acrescentar uma linha secundária de **últimos 60 s** e outra com alerta de falta de dados recentes: `010C RPM: 18/21 válidas · 86% · p90 ... ms`; `sem amostra` se `attempts=0`; `link sem DATA há 12 s` quando `layers().live==false`. Evitar atualizar gráficos mais rápido que o necessário.

### Testes obrigatórios R2

- 4 eventos em t=0/10/30/70 s; em t=70 s, janela 60 s deve excluir o evento t=0 (limite inclusivo definido no teste).
- `DECODER_ERROR` é falha, não DATA.
- Nenhum evento no período devolve `rate()==null`, não 0.
- `clear()` zera janela e acumulado como hoje.
- 1.000 eventos com anel 256: só os últimos 256 entram; sem alocação descontrolada.
- Dois PIDs ficam isolados; um falhando não reduz artificialmente a taxa de outro.

---

## 4. Receita R3 — experimento `ATAT1` com guarda dupla, opt-in e comparação A/B

**Prioridade P0/P1, esforço Sonnet MÉDIO.** Não substituir o baseline automaticamente.

### Estado real do código

`ObdGuard.INIT_SEQUENCE` na base auditada:

```java
{"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT0", "ATSTC8", "ATSP0"}
```

- `ATSTC8` = `0xC8 × 4 ms` = teto de aproximadamente **800 ms**.
- `ATAT0` desliga a adaptação de tempo.
- O datasheet da Elm Electronics documenta `ATAT1` como modo adaptativo padrão/recomendado; o `ATST` continua sendo o máximo, não uma garantia de resposta. Isso **não demonstra** vantagem no clone conectado ao 308.
- A base **já tem** `ObdProtocolMemory`, confirmação depois de `DATA`, `fixedCandidate()` após 3 conexões, `fallbackToAuto()` e perfis do `ObdScheduler`. **Não duplicar**.

### Passo 1 — uma chave clara, desligada por padrão

Nome proposto: `obd_adaptive_timing_trial`. Persistir pelo mesmo `KeyValueStore` usado por `ObdProtocolMemory`; adicionar no `SettingsScreen`, em diagnóstico avançado, com texto:

> Tempo adaptativo do ELM (experimental). OFF mantém ATAT0. ON usa ATAT1 ao iniciar uma nova conexão. Pode não funcionar com clones. Reiniciar conexão para aplicar.

Não reiniciar o Bluetooth por dentro do click; deixar o fluxo de `reloadObd`/reinício de sessão já existente efetivar a opção após consentimento.

### Passo 2 — `ElmTransport.java`: propriedade só para init experimental

Junto de `extendedDiag`/`fixedProto`:

```java
private volatile boolean adaptiveTimingTrial;
public final void setAdaptiveTimingTrial(boolean on) {
    adaptiveTimingTrial = on;
}
public final boolean isAdaptiveTimingTrial() {
    return adaptiveTimingTrial;
}
```

Trocar a validação **dentro** de `sendLine`:

```java
String norm = ObdGuard.check(cmd, extendedDiag,
        fixedProto, adaptiveTimingTrial);
```

Não criar chamada direta a `writeRaw` para contornar a guarda.

### Passo 3 — `ObdGuard.java`: sobrecarga 4 parâmetros

Manter as três assinaturas antigas, delegando à nova:

```java
public static String check(String cmd) {
    return check(cmd, false, false, false);
}
public static String check(String cmd, boolean ext) {
    return check(cmd, ext, false, false);
}
public static String check(String cmd, boolean ext, boolean fixed) {
    return check(cmd, ext, fixed, false);
}
public static String check(String cmd, boolean ext,
                           boolean fixed, boolean timingTrial) {
    // MOVER para cá o saneamento já existente:
    // null/empty, ASCII imprimível, normalização sem espaços.
    // NÃO fazer 'return' antes dessas verificações.
    // A linha final da guarda atual deve virar:
    // allowed = ALLOWED.contains(norm) || ... ||
    //           (timingTrial && "ATAT1".equals(norm));
    // Se !allowed => ObdException.Blocked.
    ...
}
```

`...` acima é **marcador de integração**, não Java compilável. O arquiteto deve conservar integralmente a implementação existente de sanitização e escrever a condição booleana final sem permitir outros comandos AT. `ATAT2`, `ATWS`, `ATPC` seguem fora da whitelist nesta etapa.

No `ElmSession.send(...)`, passar também `transport.isAdaptiveTimingTrial()` ao `ObdGuard.check`, pois a classe valida antes de `transport.sendLine()`; as **duas** validações devem concordar.

### Passo 4 — `ElmSession.initSequence(...)`

Substituir a linha que hoje só escolhe `ATSPn`:

```java
String cmd;
if ("ATAT0".equals(step) && transport.isAdaptiveTimingTrial()) {
    cmd = "ATAT1";
} else if ("ATSP0".equals(step) && fixedProto != null) {
    cmd = "ATSP" + fixedProto;
} else {
    cmd = step;
}
```

A ordem de inicialização permanece a mesma. Se o adaptador responder `?` a `ATAT1`, o init **não deve declarar o adaptador como mais estável**. Registrar falha, permitir selecionar novamente `ATAT0` na próxima sessão e, caso Opus aprove fallback na mesma conexão, este deve ser explícito e testado contra dessincronização — nunca escrever comando extra enquanto o prompt `>` estiver faltando.

### Passo 5 — `Obd2VehicleProvider.fromPrefs(...)`

Após construir o provedor `p` e somente se `p.transport != null`, configurar a flag:

```java
p.transport.setAdaptiveTimingTrial(
        prefs.getBool("obd_adaptive_timing_trial", false));
```

**Atenção:** `fromPrefs()` é fábrica; não realizar E/S nela. O comportamento é efetivado no próximo `session.init`. O modo replay deve permanecer isolado e rotulado. Só adicionar essa chave à UI, não mexer em outras preferências já validadas.

### Passo 6 — medir A/B sem inventar conclusão

Fazer **três sessões válidas com ATAT0** e **três sessões com ATAT1**, preferencialmente em condições comparáveis, com carro parado e equipamento sob supervisão. Para cada uma, registrar:

- protocolo realmente confirmado (`ATDPN`, esperado `A5` apenas se observado de novo);
- `DATA / tentativas` por `010C`, `010B`, `010D`, `010F`, `0105`;
- latências p50/p90/p99; tempo até primeiro `DATA`;
- maior lacuna entre DATA de RPM/MAP; reinit, `SEARCHING`, quedas de SPP;
- se telefone/Android Auto continuam operacionais.

**Aceite:** adotar ATAT1 como padrão futuro somente com melhora reproduzível e sem piora de estabilidade, não pelo valor da média isolada. Caso contrário manter `ATAT0` como baseline.

### Passo 7 — protocolo fixo, apenas completar o que já existe

`ObdProtocolMemory.KEY_FIXED_PROTO = "obd_fixed_proto"` já exige três confirmações por conexão e `Obd2VehicleProvider.chooseFixedProto()` já troca `ATSP0` por `ATSPn`. Validar com testes **o caminho `A5`→protocolo 5**, após novas confirmações do dispositivo atual. Se falhar, `fallbackToAuto()` já existe. Não adicionar `ATSP6`, `ATSPA6` ou um mecanismo concorrente.

### Testes obrigatórios R3

- `ObdGuard.check("ATAT1")` BLOQUEIA; `check("ATAT1",false,false,true)` PERMITE.
- `ATAT2` e `ATWS` bloqueados mesmo com a flag experimental.
- `ElmTransport.sendLine("ATAT1")` só grava quando flag true, sempre normaliza `\r` e só um comando por transação.
- `ElmSession.send` não é mais restritivo que `sendLine` quando flag true.
- Init OFF envia `ATAT0`; ON envia `ATAT1`, nunca ambos.
- Testes para `?`, timeout e prompt ausente; nenhum comando extra antes de `>`.
- Replay/offline não se confunde com evidência de melhora física.

---

## 5. Receita R4 — usar o CAN existente para aliviar o OBD sem perder informações

**Prioridade P1, esforço Sonnet BAIXO (auditoria + decisão), depois MÉDIO se houver bug.**

Este ponto **já está parcialmente resolvido**, portanto a tarefa inicial é configurar e provar, não reescrever:

- `VehicleApi.step()` lê `active` e mantém `lastObd` e `lastCan` quando há provedor real.
- `VehicleApi.speedSample()` entrega amostra da NWD ao `ObdSpeedSource`.
- `ObdScheduler.Profile.LOW_LOAD` permite pular **só `010D`** quando `SpeedSample` CAN está `VALID`, não simulado, idade ≤ `SPEED_MAX_AGE_MS=3000` e geração nova.
- `010C` RPM e `010B` MAP continuam FAST. Não remover.
- `0105` (arrefecimento) e `010F` (IAT) têm deadline por idade no LOW_LOAD.

### Modificação/investigação exata

1. Buscar a chave que liga `LOW_LOAD` no app (pesquisa direcionada `rg -n 'LOW_LOAD|can_010d_reduced' android/app/src/main`). Documentar onde ela é ativada e o default atual. Não ativar por alteração oculta.
2. Criar fixture com CAN de velocidade `VALID` e fresco: `nextPass()` pode conter 010D, mas `skipForSpeed(010D, now)` devolve true **na fronteira de comando**, sem contabilizar tentativa/falha.
3. Fixture `STALE`, `RETAINED`, `SIMULATED`, `ABSENT`, `generation_antiga`: `010D` é lido normalmente.
4. Verificar que o CAN não rejuvenesce `lastDataAt` dos PIDs OBD e que RPM/MAP/temperatura não recebem timestamps falsos.
5. Testar troca de fonte (OBD→CAN→simulado→OBD), queda do Binder e chamada telefônica: o app não pode mostrar fonte errada nem criar segunda sessão ELM.
6. Se isso já passar, **marcar R4 como reaproveitado**, com testes e sem refatoração. Economia significa não produzir código redundante.

**Métrica comparativa:** quantas transações `010D` deixaram de consumir tempo, qual o ganho real de disponibilidade de `010C`, `010B`, `010F`; não presumir uma melhora linear.

---

## 6. Receita R5 — ferramenta offline para investigar os quadros Raise desconhecidos

**Prioridade P1, esforço Sonnet BAIXO/MÉDIO. Primeiro a ferramenta; depois decidir interface ao vivo.**

### Erro de abordagem a evitar

`NwdTripFrame.parseFd()` aceita somente os tipos `0x33`, `0x34`, `0x35`. `NwdTripLog.Loop.Feed.onLine()` chama `NwdTripFrame.fromLog()` e retorna `NOT_FRAME` nos outros tipos. E `NwdTripLog.FrameTap` só recebe quadros **já aceitos por esse leitor**. Portanto **acrescentar um tap não fornece os desconhecidos**. Também não se deve relaxar `NwdTripFrame` para engolir qualquer tipo e contaminar a telemetria original de viagens.

### Passo 1 — criar `toolkit/raise_unknown_audit.py` (somente offline)

O código abaixo é referência operacional para a primeira versão. Ele identifica envelopes FD com comprimento/checksum **compatíveis com o que foi observado nos quadros Trip**, mas não declara que a mesma regra é universal para todos os tipos.

```python
from collections import Counter, defaultdict
import re

_HEX = re.compile(r"distribution--.*?------(FD[0-9A-Fa-f]+)")


def envelope(line: str):
    m = _HEX.search(line)
    if not m:
        return None
    h = m.group(1)
    if len(h) % 2:
        return {"status": "odd_hex"}
    try:
        b = bytes.fromhex(h)
    except ValueError:
        return {"status": "invalid_hex"}
    if len(b) < 4 or b[0] != 0xFD:
        return {"status": "invalid_envelope"}
    if b[1] != len(b) - 1:
        return {"status": "length_mismatch", "type": b[2]}
    return {
        "status": "envelope_ok",
        "type": b[2],
        "size": len(b),
        "trip_checksum_match": (sum(b[1:-1]) & 0xFF) == b[-1],
        # payload bruto permanece apenas em arquivo privado de diagnóstico
    }


def summarize(lines):
    counts = Counter()
    by_type = defaultdict(Counter)
    for line in lines:
        r = envelope(line)
        if r is None:
            continue
        counts[r["status"]] += 1
        if "type" in r:
            by_type[f"0x{r['type']:02X}"][r["status"]] += 1
            if "trip_checksum_match" in r:
                by_type[f"0x{r['type']:02X}"]["checksum_match_" +
                    str(r["trip_checksum_match"]).lower()] += 1
    return dict(counts), {k: dict(v) for k, v in sorted(by_type.items())}
```

### Passo 2 — inserir ferramenta no toolkit existente

- Criar testes `tests/test_raise_unknown_audit.py` com fixtures **sintéticas** válidas, inválidas, truncadas e de outros tipos.
- Registrar um subcomando, por exemplo `python -m toolkit raise-unknown <logcat.txt> --json`, conforme o padrão real de `toolkit/__main__.py`. Se o projeto não usar esse nome, adaptar no roteador existente, sem criar outro CLI que concorra.
- Entradas podem ser logs privados de `diagnostics/`, mas saída versionada deve conter **somente** contadores, tipos e qualidade; payload bruto permanece fora do Git.
- Campos/IDs observados na documentação interna para investigar: `0x02`, `0x36`, `0x38`, `0x7D`; **não atribuir semântica por adivinhação**.
- Reusar `toolkit/raisecorr.py` para Trip 33/34/35; não remover a correlação já validada.

### Passo 3 — cruzar com eventos conhecidos

Fazer matriz de correlação entre quadro, hora e evento anotado:

| Evento de referência | O que procurar | Prova mínima |
|---|---|---|
| Abrir/fechar cada porta separadamente | Mudança estável de bits em FD; comparar com `NwdDoorDecode` | Repetições e inversão quando porta volta ao estado inicial |
| Ligar/desligar faróis manualmente | Mudança de um campo | Reproduzida em mais de uma sessão |
| Abrir tela do computador original | Aparecimento de `0x33/34/35` | Timestamps do painel, capturas com/sem tela aberta |
| Abastecer um volume conhecido | Mudança de candidato de nível | Não inferir litro só pelo deslocamento da autonomia |

### Passo 4 — eventual captura online

Se a ferramenta offline revelar tipos de interesse, **não** trocar o `FrameTap` único sem desenho de concorrência. O caminho correto é um *multiplexador passivo* com observadores limitados, sem bloquear o `Loop`, sem persistir identificadores pessoais, preservando ordem/TTL/sessões. A captura de tipos desconhecidos exige intervenção no pipeline **antes** de `NwdTripFrame.fromLog()`, com parser separado e sem promoção dos desconhecidos a `VehicleSnapshot` até correlação comprovada.

**Aceite:** repetir resultados sobre as capturas antigas sem causar regressão de Trip A/B, sem colocar quadros proprietários PSA na parser de FD da Raise e sem abrir `/dev/ttyS4` diretamente.

---

## 7. Receita R6 — decodificadores CAN Peugeot AEE2004 prontos para replay

**Prioridade P1/P2, esforço Sonnet MÉDIO.** Esta é a parte que mais se aproxima de “código pronto para colar”.

### Origem exata das posições e escalas

Consultado o repositório público **PSA-RE**, `master` em 10/12/2026 (dados documentais, não confirmados neste carro):

| Rede PSA (não a UART da Raise) | ID | Campo YAML | Posição publicada (1-based) | Decodificação candidata |
|---|---|---|---|---|
| HS.IS 500k | `0x612` | `FUEL_LEVEL` | `4.7-4.0` | byte 4 × 0,5 litros; `0xFF` inválido |
| LS.CONF 125k | `0x161` | `FILTERED_FUEL_LEVEL` | `4.7-4.0` | byte 4 = 0–100%; `0xFF` inválido |
| LS.CONF 125k | `0x221` | `TRIP_INSTANT_FUEL_CONSUMPTION` | `2.7-3.0` | u16 bytes 2–3 × 0,1 L/100 km; `0xFFFF` inválido; máx. 30 |
| LS.CONF 125k | `0x221` | `AUTONOMY` | `4.7-5.0` | u16 bytes 4–5 × 1 km; `0xFFFF` inválido; máx. 2000 |

**Não adivinhar a ordem dos bytes de toda a rede.** O exemplo abaixo interpreta os dois u16 da maneira contígua BE correspondente à notação documental; o teste contra capturas reais deve confirmar isso. `0x221` tem campo auxiliar `CHECK_AUTONOMY` no byte 1 bit 6, que indica autonomia inválida; o parser respeita esse bit.

### Passo 1 — criar um pacote puro e uma classe sem Android

Caminho sugerido: `android/app/src/main/java/br/os308/shell/vehicle/psa/PsaAee2004Candidate.java`.

```java
package br.os308.shell.vehicle.psa;

/**
 * Decodificadores CANDIDATOS do PSA-RE AEE2004.
 * Somente replay/captura CAN bruta: NÃO recebe FD da Raise.
 * Sem transporte, sem escrita e sem promoção automática a VehicleSnapshot.
 */
public final class PsaAee2004Candidate {
    private PsaAee2004Candidate() { }

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }

    private static int u16be(byte[] b, int i) {
        return (u8(b, i) << 8) | u8(b, i + 1);
    }

    /** HS.IS 0x612, DLC 6: nível em litros. */
    public static Double tankLiters612(byte[] d) {
        if (d == null || d.length != 6) return null;
        int raw = u8(d, 3);   // YAML byte 4 = índice Java 3
        return raw == 0xFF ? null : Double.valueOf(raw * 0.5);
    }

    /** LS.CONF 0x161, DLC 7: nível filtrado em percentual. */
    public static Double tankPercent161(byte[] d) {
        if (d == null || d.length != 7) return null;
        int raw = u8(d, 3);
        return raw == 0xFF || raw > 100 ? null : Double.valueOf(raw);
    }

    /** LS.CONF 0x221, DLC 7: consumo instantâneo em L/100 km. */
    public static Double instantL100_221(byte[] d) {
        if (d == null || d.length != 7) return null;
        int raw = u16be(d, 1);  // YAML bytes 2-3
        return raw == 0xFFFF || raw > 300 ? null
                : Double.valueOf(raw * 0.1);
    }

    /** LS.CONF 0x221, DLC 7: autonomia, somente com flag válida. */
    public static Double autonomyKm221(byte[] d) {
        if (d == null || d.length != 7) return null;
        if ((u8(d, 0) & 0x40) != 0) return null;
        int raw = u16be(d, 3);  // YAML bytes 4-5
        return raw == 0xFFFF || raw > 2000 ? null
                : Double.valueOf(raw);
    }
}
```

**Se a ferramenta do PSA-RE indicar comprimento, endianness ou bit-layout diferente para o ID efetivamente capturado, NÃO “corrigir para dar certo” sem registrar a fonte e alterar o teste.** Esta classe é um candidato claro e pequeno, não uma promessa de compatibilidade.

### Passo 2 — criar testes JUnit para a interpretação documental

Caminho: `android/app/src/test/java/br/os308/shell/vehicle/psa/PsaAee2004CandidateTest.java`.

```java
package br.os308.shell.vehicle.psa;

import static org.junit.Assert.*;
import org.junit.Test;

public class PsaAee2004CandidateTest {
    @Test public void tanqueEmLitrosESentinela() {
        byte[] f = {0, 0, 0, 100, 0, 0};
        assertEquals(50.0, PsaAee2004Candidate.tankLiters612(f), 0.0001);
        f[3] = (byte) 0xFF;
        assertNull(PsaAee2004Candidate.tankLiters612(f));
    }

    @Test public void tanquePercentualESentinela() {
        byte[] f = {0, 0, 0, 66, 0, 0, 0};
        assertEquals(66.0, PsaAee2004Candidate.tankPercent161(f), 0.0001);
        f[3] = (byte) 125;
        assertNull(PsaAee2004Candidate.tankPercent161(f));
    }

    @Test public void consumoEAutonomiaDocumentais() {
        // Fixture SINTÉTICA: 0x007B = 12,3 L/100km;
        // 0x012C = 300 km, bit de invalidez desligado.
        byte[] f = {0, 0, 123, 1, 44, 0, 0};
        assertEquals(12.3, PsaAee2004Candidate.instantL100_221(f), 0.0001);
        assertEquals(300.0, PsaAee2004Candidate.autonomyKm221(f), 0.0001);
        f[0] = 0x40;
        assertNull(PsaAee2004Candidate.autonomyKm221(f));
    }

    @Test public void payloadTruncadoNuncaViraDado() {
        assertNull(PsaAee2004Candidate.tankLiters612(new byte[3]));
        assertNull(PsaAee2004Candidate.tankPercent161(null));
        assertNull(PsaAee2004Candidate.instantL100_221(new byte[6]));
    }
}
```

### Passo 3 — criar o `PsaCanEvidence` antes de integrar

Novo DTO puro sugerido: `vehicle/psa/PsaCanEvidence.java`, contendo:

```java
public final int canId;
public final String bus;       // HS.IS ou LS.CONF
public final String signal;
public final Double value;
public final String unit;
public final long receivedAtMonoMs;
public final String source = "PSA_CAN_PASSIVE_CANDIDATE";
public final boolean simulated;
public final boolean validatedOnVehicle;
```

Criar construtor com validação e campos finais. Por default `validatedOnVehicle=false`. **Nunca** aceitar uma flag `validatedOnVehicle=true` de arquivo de fixture sintética ou de YAML externo. O pacote `vehicle/psa/` não deve importar `android.os` ou classes de envio CAN.

### Passo 4 — usar o extrator já existente

A base possui `tools/psa_re_extract.py` e `tests/test_psa_re_extract.py`, que resolvem herança AEE2004.ev→AEE2004.full e geram JSON locais. Reexecutar contra clone local de revisão fixada:

```powershell
python -I tools/psa_re_extract.py C:\308OS_ext\PSA-RE --out vehicle/psa/ --date 2026-12-10 --commit 67f7581e7622410efdbb29c7eda3b86982b9b450
python -m unittest tests.test_psa_re_extract
```

Se o clone estiver em revisão diferente, registrar o SHA real em vez de forçar `--commit` fictício. A versão original do README do extrator documenta `--commit`; **confirmar com `--help`**. Não executar scripts dentro do clone de terceiros. Dar atribuição Apache-2.0 como já faz o projeto.

### Passo 5 — não cometer o erro de misturar camadas

**ERRADO:** receber `FD...` da Raise e passar o payload a `tankLiters612`.  
**CORRETO:** só invocar `PsaAee2004Candidate` sobre uma captura de **CAN bruto** com ID real, barramento e DLC conhecidos, vinda de interface externa adequada, ou de um replay desse barramento. Só depois de confirmado no mesmo carro um adaptador de evidência pode encaminhar esse sinal a `BoardFeed`/`VehicleSnapshot`.

### Como confirmar depois no carro

- CAN 0x612: comparar litros com abastecimento conhecido e evolução do marcador; se não existir no barramento acessado, classificar ausente, não inventar.
- CAN 0x161: medir em pelo menos três estados de tanque; pode ter histerese/filtragem, não exigir resposta instantânea.
- CAN 0x221: comparar autonomia e consumo com painel e Trip A/B, com unidade e hora anotadas; validar os bits auxiliares e endianness.
- Anotar modelo da BSI/ECU e rede exata: o PSA-RE cobre variantes e pode ter `alternatives`.

**Aceite R6:** parser e testes passam offline; zero mudanças em `NwdCanDecode`, `NwdTripFrame` e nas fontes de combustível reais até evidência de rede/carro.

---

## 8. Receita R7 — parser da mistura flex no registro proprietário `ME749_EC5 / C0`

**Prioridade P1 para pesquisa, P2 para ligação real. Esforço Sonnet MÉDIO.**

### Referência documental e desafio real

`PSA-RE/diag/AEE2004.ev/CMM/ME749_EC5/lids/C0.yml` descreve um registro de **32 bytes de dados**; dentre eles:

| Campo | Posição YAML | Regra documental |
|---|---|---|
| Percentual de álcool | `20.7-20.0` | byte 20 × `0,39` = percentual |
| Tempo de injeção | `5.7-5.0` | byte 5 × `0,85333335` ms |
| Corte de injeção em desaceleração | `6.7-6.0` | `0=NO`, `1=YES` |
| Temperatura do combustível estimada | `27.7-27.0` | byte 27 − 32 °C |

O endereço descrito para o módulo é **CAN-TP** com requisição `0x6A8` e resposta `0x688`; o veículo observou OBD de emissões por **K-Line A5**. **São camadas/transporte diferentes.** Não enviar cegamente `21C0` ao ELM atual, não confundir serviço KWP `0x21` com PID SAE `0152`, não assumir que há acesso via CAN pelo mesmo conector sem gateway compatível. Antes do piloto: identificação exata de módulo/versão de software e transporte por equipamento de diagnóstico apropriado.

### Passo 1 — implementar parser **sem nenhum transporte**

Caminho: `android/app/src/main/java/br/os308/shell/vehicle/psa/Me749C0Candidate.java`.

```java
package br.os308.shell.vehicle.psa;

/** Parser puro de 32 bytes de DADOS do LID C0 (não inclui header 61 C0). */
public final class Me749C0Candidate {
    private Me749C0Candidate() { }

    public static final class Values {
        public final double alcoholPct;
        public final double injectionMs;
        public final Boolean decelCutoff;
        public final double estimatedFuelTempC;

        Values(double alcoholPct, double injectionMs,
               Boolean decelCutoff, double estimatedFuelTempC) {
            this.alcoholPct = alcoholPct;
            this.injectionMs = injectionMs;
            this.decelCutoff = decelCutoff;
            this.estimatedFuelTempC = estimatedFuelTempC;
        }
    }

    public static Values decode(byte[] payload32) {
        if (payload32 == null || payload32.length != 32) return null;
        int rawAlcohol = payload32[19] & 0xFF;  // posição 20 no YAML
        int rawInjection = payload32[4] & 0xFF; // posição 5
        int rawCutoff = payload32[5] & 0xFF;    // posição 6
        int rawFuelTemp = payload32[26] & 0xFF;// posição 27
        Boolean cutoff = rawCutoff == 0 ? Boolean.FALSE
                : rawCutoff == 1 ? Boolean.TRUE : null;
        return new Values(rawAlcohol * 0.39,
                rawInjection * 0.85333335,
                cutoff,
                rawFuelTemp - 32.0);
    }
}
```

Esta classe implementa **a interpretação publicada**, não mede combustível de verdade. Não inventar sentinela para o percentual: o YAML consultado não declarou uma; se o módulo real reservar `0xFF`, isso deve vir de evidência de campo.

### Passo 2 — testes sintéticos JUnit

```java
package br.os308.shell.vehicle.psa;

import org.junit.Test;
import static org.junit.Assert.*;

public class Me749C0CandidateTest {
    @Test public void interpretaPosicoesDaEspecificacao() {
        byte[] payload = new byte[32]; // SINTÉTICO, não ECU real
        payload[19] = (byte) 128;
        payload[4] = 10;
        payload[5] = 1;
        payload[26] = 72;
        Me749C0Candidate.Values v = Me749C0Candidate.decode(payload);
        assertNotNull(v);
        assertEquals(49.92, v.alcoholPct, 0.00001);
        assertEquals(8.5333335, v.injectionMs, 0.00001);
        assertEquals(Boolean.TRUE, v.decelCutoff);
        assertEquals(40.0, v.estimatedFuelTempC, 0.00001);
    }

    @Test public void tamanhoInvalidoOuCutoffDesconhecido() {
        assertNull(Me749C0Candidate.decode(new byte[31]));
        byte[] p = new byte[32];
        p[5] = 2;
        assertNull(Me749C0Candidate.decode(p).decelCutoff);
    }
}
```

### Passo 3 — parser de envelope de resposta **somente depois de captura real**

**Não** assumir que a resposta chega como exatamente `61 C0` + 32 bytes; encapsulamento KWP/CAN-TP, comprimento, endereço e possíveis campos extras dependem do transporte. Construir a rotina `extractC0Payload(...)` somente quando uma captura identificada da ECU comprovar os limites; fixture e teste devem conter o frame completo, com dados pessoais removidos. Só o **payload de 32 bytes** passa para `Me749C0Candidate.decode`.

### Passo 4 — antes de ligar ao cálculo de consumo

- Criar uma `FuelCompositionEvidence` (DTO) com `source=ECU_PROPRIETARY_C0`, `measuredByEcu=true` **somente se comprovado que é valor calculado/fornecido pela ECU**, não sensor físico direto; `validatedOnVehicle` começa false.
- Não gravar “etanol real” apenas porque um parser retornou 49,92% de um teste sintético.
- Depois da validação real: atualizar o ponto em `BoardFeed` que hoje usa `VehicleProfile`/percentual de álcool presumido. Para cada amostra, registrar fonte, idade e condição de validação. Viagens antigas e calibrações antigas **não** devem ser recalculadas silenciosamente.
- O indicador ECO não deve comparar viagens com premissas de combustível incompatíveis sem aviso.

**Aceite R7:** parser e fixtures ficam prontos offline; o app não emite serviço proprietário; a ECU efetiva e seu transporte permanecem explícitos como **não verificados** até ensaio.

---

## 9. Receita R8 — fonte única por sinal, sem dados fabricados e sem “voltar a zero”

**Prioridade P1/P2, esforço Sonnet MÉDIO após evidências.** Não criar outro `VehicleApi`.

### Estado atual aproveitável

`VehicleApi.step()` já publica a fonte ativa e mantém NWD CAN/OBD em paralelo; `BoardFeed` integra informações auxiliares; `SignalBank` guarda instante monotônico e estado da amostra; o `ObdScheduler` utiliza `ObdSpeedSource`. Reaproveitar esses contratos.

### Passos exatos

1. Localizar com `rg -n 'setEthanolPct|ethanol_pct|fuel_level_pct|lastObd|lastCan|add.*Signal|SignalBank' android/app/src/main/java/br/os308/shell/vehicle` todos os pontos onde o veículo recebe dados de combustível.
2. Criar **um DTO puro de evidência por variável**, sem novo loop de E/S. Campos mínimos: `signalId`, `value`, `unit`, `source`, `originClass` (`OEM_CAN`, `OEM_RAISE`, `OBD_MODE01`, `ECU_PROPRIETARY`, `ESTIMATED`, `MANUAL`), `receivedMonoMs`, `ageMs`, `confidence`, `calibrationVersion`, `simulated`, `vehicleConfirmed`.
3. A fonte **CAN PSA candidata** continua apenas no replay até `vehicleConfirmed=true` ser concedido por relatório de captura. A fonte Raise já confirmada entra só nos sinais e unidades comprovados; não assumir que todos os frames de 0x33 tenham a mesma qualidade dos de Trip A/B.
4. Precedência por sinal, e não por transporte: para **velocidade**, CAN NWD validado e fresco pode complementar OBD; para **RPM/MAP/IAT**, priorizar valores atuais do OBD; para **tanque**, o CAN 0x612/161 só se houver barramento bruto realmente capturado e validado; para **etanol**, parâmetros proprietários da ECU só se houver identificação e leitura reais. Se nenhuma fonte é válida, usar `null`/`—`, nunca 0 inventado.
5. Não reutilizar dado vencido como “ao vivo”. Em perda de sinal, mostrar último valor com idade apenas quando a política do sinal permitir, em estado `DESATUALIZADO`.
6. Em `TripEstimator`/`MyTripRecorder` manter contabilidade por trechos e método. Se fonte de álcool ou calibração mudar, gravar versão/origem no período seguinte; não recalcular retrospectivamente histórico.
7. Na Home/OBD mostrar `Tanque: sem leitura válida` e `Mistura: estimada (premissa E30)` quando for a realidade. Nada de `Tanque 50 L` de fixture e nada de rotular consumo speed-density como medido.

### Uma armadilha real do projeto

`NwdCanProvider.NOT_DECODED` inclui `fuel_level_pct`: existe campo em `CarInfo`, mas **não há posição/escala verificada**. Não resolver isso simplesmente retornando o byte `0x161` numa propriedade `CarInfo`: o pacote NWD é outro protocolo. É necessário correlação/ponte real.

### Sanidade de consumo

A fórmula atual `SpeedDensity.airGs` usa `MAP × cilindrada × VE × RPM / (120 × temperatura absoluta)`; VE base `0,80` e mistura E30 são premissas, não fatos medidos. Se o LID proprietário trouxer `INJECTION_CUT_OFF_DECELERATION`, isso é evidência mais forte para o **estado de corte**, mas o tempo de injeção **não** permite converter diretamente em litros sem dados de injetor/pressão/comando e validação por abastecimento. Não acrescentar falsa precisão.

### Testes R8

- Fontes simultâneas: CAN velocidade válido + OBD RPM vivo => ambos disponíveis com origem correta.
- CAN/OBD desatualizado => ausência/idade, sem zero.
- `simulated=true` nunca promove fonte `vehicleConfirmed` nem grava viagem real.
- Se percentagem de álcool mudar, viagens antigas mantêm base e versão de cálculo.
- Queda de OBD não reinicia viagem se a lógica de viagem já preserva os dados de motor/velocidade conforme contratos existentes; verificar `TRIP01–03` antes de editar.
- Sem `android.*` nos decodificadores puros nem TX em `vehicle/psa`.

---

## 10. Receita R9 — o que ainda falta de pesquisa proprietária antes de conectar ECU/BSI

**Prioridade P2; pesquisa Haiku BAIXO, revisão Opus MÉDIO.**

### A. Identidade da ECU

- O carro tem `ATDPN=A5` no diagnóstico de emissões. **Isso não identifica o modelo da ECU.**
- Há hipótese `ME7.4.9 / ME749_EC5` no projeto. Comparar número de peça/software obtido por ferramenta de diagnóstico Peugeot/identificação visual com as variantes T7 da fonte `PSA-RE/diag/AEE2004.ev/CMM/ME749_EC5/ecu.yml`.
- O modo 09 do OBD já existe parcialmente em `ExtendedDiag` (`0904`/`090A`, sob flag): pode fornecer identificação de calibração, mas **não garante** modelo exato da ECU. Não registrar VIN bruto.
- Resultado exigido: `ecu_model`, `ecu_part`, `sw_variant`, `transport`, `evidence`, `field_confirmed`; valores desconhecidos = `não verificado`.

### B. Transporte do registro C0

- PSA-RE descreve `0x6A8/0x688` no CAN-TP e protocolos anotados `UDS/KWP-PSA2000`; o LID C0 é `kind: live`, `access: read`.
- O ELM pela tomada OBD já respondeu a K-Line de emissões. **Não** extrapolar CAN-TP a partir disso.
- Fazer primeiro parser offline para transcritos reais de ferramenta diagnóstica; somente após identificação específica planejar um piloto **de leitura** do LID, com cabeçalho/endereçamento confirmado e teste em carro parado autorizado separadamente.
- Não criar API genérica de bytes livres na `ObdGuard`; qualquer futuro serviço proprietário deve ter contrato fechado, request/response versionado, limites, razões de bloqueio e desligamento.

### C. BSI e tanque

- Antes de tentar zonas proprietárias da BSI, completar a leitura **offline** dos YAML restantes em `PSA-RE/diag/AEE2004.full/BSI/BSI/lids/`. O documento `CAN_SOURCE_MATRIX.md` lista quais LIDs já foram examinados.
- O parâmetro `21 51` e o header `0x6FA` citados por fontes de outras plataformas **não** estão demonstrados neste T7; não colocá-los na whitelist.
- Para nível, priorizar correlação de CAN passivo `0x612`/`0x161` e abastecimentos, ou procurar equivalente nos eventos NWD/Raise. Não deduzir litros a partir de `autonomia / consumo` como se fosse medição da boia.

### D. Rede física

- Conforme `cars/T7.yml` e `docs/research/PSA_AEE2004EV.md`, candidatos estão em `HS.IS` (500 kbit/s), `LS.CONF` (125 kbit/s) e `LS.CAR` (125 kbit/s); **não** significa que todos estejam expostos no conector OBD ou que usem a mesma camada elétrica.
- Qualquer interface externa deve identificar o barramento efetivo, usar transceptor compatível e trabalhar em modo listen-only realmente verificado. Não conectar CAN H/L ou pinagem a partir de um desenho genérico.
- O app Android não recebe essas tramas brutas hoje; acrescentar ao app uma interface de replay offline primeiro, e só depois um transporte físico com contrato explícito.

---

## 11. Receita R10 — matriz de ensaios práticos sem refazer trabalho

O 308OS tem dados de sessões anteriores, mas o adaptador novo estável mencionado pelo proprietário deve ser medido **novamente**. Não extrapolar do clone antigo, que em 06/12 teve 44% de respostas `DATA` e longas lacunas. Ferramentas atuais incluem `tools/field_timeline.py`, `tools/obd_goals.py`, `toolkit/raisecorr.py`, `ObdExport`, `CanLatencyProbe` e `ObdRequestLog`.

| Ensaio | Pré-condição | Ação | Medir | Classificação do resultado |
|---|---|---|---|---|
| E01 — baseline ELM | Adaptador atual, usuário no carro parado | Coletar sessão ATAT0 sem mexer no protocolo | DATA%, p90, reinit, SEARCHING, gaps RPM/MAP | CAMPO se log identificado |
| E02 — timing | R3 compilado e flag ligada deliberadamente | Repetir com ATAT1 | Mesmas métricas, conexão e telefone | CAMPO, sem declarar vencedor por 1 execução |
| E03 — LOW_LOAD | NWD CAN emitindo velocidade fresca | Testar ON/OFF sem simulado | nº 010D poupadas, RPM/MAP válidos | CAMPO; reverter se regressão |
| E04 — Raise sem emissão ativa | NWD com log habilitado pelo proprietário, processo iniciado corretamente | Capturar 10 min com/sem abrir Info Car original | 0x33/34/35, desconhecidos, janela de chegada | CAMPO passivo |
| E05 — nível tanque | Interface CAN bruta compatível em listen-only, instalada por pessoa competente | Comparar captura com painel e abastecimento conhecido | 0x612, 0x161, outros candidatos | CAMPO após correlação repetida |
| E06 — identidade ECU | Ferramenta de diagnóstico adequada | Ler identificação do módulo e versão, sem modificar configuração | código da ECU, SW, transporte | CAMPO informativo |
| E07 — etanol | ECU e transporte validados, piloto de leitura autorizado | Observar parâmetro proprietário após abastecimentos conhecidos | resposta, escala, estabilidade, origem ECU | CAMPO após validação |
| E08 — regressão | Central disponível, sem novo flash | Navegar Home/Motor/Viagens e usar chamadas/AA | fps, toque, fontes, áudio, SPP, energia | CAMPO |

**Nenhum teste de bancada/emulador equivale a `CAMPO`.** Se usuário não estiver com o carro, concluir tudo que for offline e deixar apenas uma fila de ensaios objetivos, sem travar as outras tarefas.

### Indicadores mínimos do relatório comparativo

- `DATA válido / tentativas` por PID e agregado (últimos 60 s, janela 5 min, sessão total).
- `NO DATA`, `TIMEOUT`, `DECODER_ERROR`, `ADAPTER_ERROR`, `UNABLE TO CONNECT` separadamente.
- P50/P90/P99 de latência por PID; tempo até primeiro DATA; maior gap sem RPM, MAP e IAT.
- Percentual de tempo com velocidade **CAN VALID** e quanto 010D foi realmente poupado.
- OBD e Raise com fontes e unidades explicadas, inclusive sentinelas e tempo de atualização.
- `ATDPN` por conexão e se `ATSPn` teve fallback.
- CPU/memória quando capturar os dois transportes; evitar novo polling pesado ou log de produção incessante.
- Validação humana de tanque e mistura somente com referências reais, sem deduzir de valores da UI.

**Critérios de evolução:** estabelecer baseline do novo adaptador **antes** de escolher um limiar de aprovação. Na ausência de baseline confiável, não inventar meta de “95%” nem afirmar ganho de `ATAT1`.

---

## 12. Testes de regressão e guardas a manter

### 12.1 Testes Android direcionados por frente

Execução na pasta `android` (PowerShell):

```powershell
.\gradlew.bat testEvalDebugUnitTest --tests 'br.os308.shell.ObdPidMetricsTest'
.\gradlew.bat testEvalDebugUnitTest --tests 'br.os308.shell.vehicle.PidCapabilityTest'
.\gradlew.bat testEvalDebugUnitTest --tests 'br.os308.shell.ObdSchedulerTest'
.\gradlew.bat testEvalDebugUnitTest --tests 'br.os308.shell.vehicle.psa.PsaAee2004CandidateTest'
.\gradlew.bat testEvalDebugUnitTest --tests 'br.os308.shell.vehicle.psa.Me749C0CandidateTest'
```

**Observação:** confirmar o pacote exato dos testes existentes com `package` no início dos arquivos; não presumir que todos os nomes acima coincidem em todas as revisões. Os dois testes do pacote `.psa` são **novos** e dependem de criar as classes do passo R6/R7.

### 12.2 Testes Python direcionados

```powershell
python -m unittest tests.test_psa_re_extract
python -m unittest tests.test_raisecorr
python -m unittest tests.test_raise_unknown_audit
python -m unittest tests.test_obd_goals
```

`tests.test_raise_unknown_audit` é **novo**, somente após criá-lo. Validar também o formato alternativo de log `SourceFile--distribution`, que já causou divergências no correlacionador antigo. Nunca confundir fixtures sintéticas com capturas de carro.

### 12.3 Marco antes do push

```powershell
cd android
.\gradlew.bat testEvalDebugUnitTest testLauncherDebugUnitTest
cd ..
python -m unittest discover -s tests
pwsh tests/test_scripts.ps1
git diff --check
git status --short
```

Executar os guardas do projeto conforme `CLAUDE.md` e a versão real dos scripts de `tests/` (inclusive testes estáticos da ROM 0.6, do catálogo de comandos e dos arquivos congelados). **Não editar `tests/test_v6_static_security.py` para abrir brecha.**

### 12.4 Portas de aceite

- **GA-01:** nenhuma regressão em testes baseline, sem alterar firmware/ROM.
- **GA-02:** `DATA` rejeitado por decoder conta erro e não vira PID sem suporte.
- **GA-03:** janela 60 s diferencia falha atual de histórico acumulado.
- **GA-04:** `ATAT1` bloqueado com flag OFF e habilitado apenas com decisão local explícita; ATAT0 default preservado.
- **GA-05:** `ObdScheduler.LOW_LOAD` não suprime `010C/010B`; 010D retorna quando CAN não cobre.
- **GA-06:** novos parsers PSA não aceitam quadro Raise FD como CAN bruto.
- **GA-07:** etanol do C0 decodificado somente de payload de 32 bytes da ECU compatível; sem acesso real pressuposto.
- **GA-08:** nenhum sinal documental/sintético é promovido a campo confirmado.
- **GA-09:** logs sanitizados; sem VIN, MAC, telefone ou dados pessoais em Git.
- **GA-10:** testes completos verdes e os dois flavors compilando e compatíveis com Android 7.1/API 25.
- **GA-11:** estado, decisão e próxima etapa documentados; ações físicas futuras não ocultas.
- **GA-12:** candidata ROM 0.6, baselines e APKs existentes preservados. G12 de recuperação (nome do projeto) segue **pendência aceita**, não impeditivo desta rodada.

---

## 13. Orquestração já decidida: Opus principal, agentes econômicos (SEM CODEX)

**O Claude Code principal é o executor do projeto no sentido de conduzir, integrar, testar e publicar.** Dentro da sessão, o **modelo Opus** decide arquitetura e conflitos; os **agentes Claude Sonnet/Haiku** executam as alterações repetitivas sob contratos curtos. O Opus não precisa reescrever o código dos agentes quando houver resultado verificável.

### Regra de Git

- **SHA de referência auditada:** `028eeab548e25737bcb5ff691a912f79da38a029`.
- **SHA efetivo de partida:** aquele de `origin/main` no momento de iniciar, desde que a árvore não tenha divergências incompatíveis; se houver, Opus compara e registra antes de avançar.
- Branch de integração sugerida `feat/can-obd-r2`; commits por **marco de teste**, com `git add` de arquivos nomeados. Respeitar a regra já existente: **agentes não fazem commit/push**; só a sessão principal integra e publica.
- Não fazer `git reset --hard` nem trocar branch com mudanças não rastreadas. Em caso de poucos GB no disco C:, evitar worktrees completas e compilações paralelas pesadas; trabalhar em arquivos exclusivos na mesma worktree sob agenda controlada.
- Máximo **2 agentes executores simultâneos** nesta rodada, embora a skill permita 3; objetivo: reduzir colisão, memoria e custo de tokens.

| Etapa | Modelo/esforço | Arquivos exclusivos principais | Saída obrigatória | Dependência |
|---|---|---|---|---|
| **A — Correção de decodificação** | Sonnet / MÉDIO | `Obd2VehicleProvider.java`, `ObdPidMetrics.java`, `PidCapability.java`, `ObdScheduler.java` e testes relacionados | R1+R2 implementados, testes JVM e diff | Primeiro |
| **B — Tempo adaptativo** | Sonnet / MÉDIO | `ObdGuard.java`, `ElmTransport.java`, `ElmSession.java`, configuração no `SettingsScreen.java` + testes | R3 sob flag OFF padrão e testes de guarda | Paralelo com A se não editar `Obd2VehicleProvider`; integração de `fromPrefs()` pelo Opus após A |
| **C — Raise offline** | Sonnet / BAIXO | `toolkit/raise_unknown_audit.py`, `tests/test_raise_unknown_audit.py`, docs de correlação | R5 sem mudar NWD real | Paralelo com A/B quando couber |
| **D — Parsers PSA** | Sonnet / MÉDIO | novos arquivos em `vehicle/psa/` + testes novos; `tools/psa_re_extract.py` só se houver defeito comprovado | R6/R7 com classes Java e replay JUnit | Independente de A/B |
| **E — Auditoria da ECU/BSI** | Haiku / BAIXO | documentação de pesquisa, matriz de evidência, links e licença | inventário do que é aplicável/ambíguo, sem TX | Independente |
| **F — QA e logs** | Haiku / BAIXO | scripts de auditoria, relatórios, matriz de testes; **não** editar classe de produção concorrente | pass/fail, caminhos de logs sanitizados, regressões | Por marco |
| **G — Integração/fusão** | **Opus principal** / MÉDIO, ALTO apenas com conflito provado | `Obd2VehicleProvider.fromPrefs()`, `VehicleApi`, `BoardFeed` se necessário; docs de estado e Git | revisão crítica, testes completos, commits e push | Depois de A–F |

### Sequência exata de ondas

1. **Onda 0 (Opus, sem agente):** `state.py`, status Git, mapa das classes afetadas via `graphify query`, aplicar `RTK`, identificar mudanças posteriores à base, criar branch de integração.
2. **Onda 1 (paralelo 2):** A (R1/R2) + C (Raise offline). O teste Python de C não precisa compilar o Android.
3. **Onda 2 (paralelo 2):** B (R3) + D (R6/R7). Conservar `Obd2VehicleProvider.fromPrefs` para Opus durante integração; não conflitar com A.
4. **Onda 3 (barata):** E + F (Haiku), fazendo conferências e documentação, sem tocar nos arquivos dos Sonnet.
5. **Onda 4 (Opus):** integrar `fromPrefs()`, auditar R4/R8/R9, fechar gates, build completo, CI, commit e push autorizados pelas regras existentes. **Não** build de nova ROM.

### Skills a usar de verdade, não só mencionar

- `.claude/skills/308os-session-recovery` no início e fim;
- `.claude/skills/308os-agent-orchestration` para contratos curtos e modelos;
- `.claude/skills/308os-token-efficiency` para leitura parcial, RTK, Graphify;
- `.claude/skills/308os-android-legacy` para API 25/ARMv7;
- `.claude/skills/308os-nwd-reverse-engineering` para o levantamento Raise;
- Superpowers para testes e verificação. Caveman somente se disponível; se indisponível, concisão disciplinada.

**Economia:** Haiku para busca, inventário, links, QA e documentação; Sonnet para alterações Java/Python; Opus para definir pontos de integração e resolver incompatibilidades, não para reescrever o que o Sonnet terminou. Não invocar novo Opus como subagente. Cada subagente recebe só objetivos, arquivos exclusivos, critérios, amostras mínimas e retorno com diff/teste.

### Contrato curto de retorno de cada agente

```yaml
id: R1-R2
modelo: claude-sonnet
esforco: medio
base_git: 028eeab... ou origin/main registrado pelo Opus
arquivos_alterados: []
testes_rodados: []
resultados: []
incertezas: []
risco_regressao: []
recomendacao: integrar | corrigir | bloquear
```

---

## 14. Lista final, na ordem em que o Opus deve executar

- [ ] Validar Git/CI e comparar `origin/main` com `028eeab`.
- [ ] Rodar testes da base antes de editar.
- [ ] R1: corrigir `DATA` não decodificável e integração com `PidCapability`.
- [ ] R2: criar `ObdPidMetrics.recent()` de 60s/300s; exibir taxas honestas na tela.
- [ ] R3: flag `obd_adaptive_timing_trial` OFF default, guarda dupla `ElmSession`/`ElmTransport`, `ATAT1` opt-in.
- [ ] R4: provar `LOW_LOAD` e retorno automático de `010D` quando CAN fica velho.
- [ ] R5: implementar auditoria offline dos Raise FD desconhecidos; não tocar parser validado Trip A/B.
- [ ] R6: criar `PsaAee2004Candidate.java` + testes documentais.
- [ ] R7: criar `Me749C0Candidate.java` + testes documentais.
- [ ] R8: mapear precedência/frescor de sinais sem ligar fonte não verificada ao app.
- [ ] R9: relatório ECU/BSI/transporte; nenhuma requisição proprietária não validada.
- [ ] Preparar R10: plano curto para o próximo ensaio com o adaptador atual.
- [ ] Rodar suites completas, testes estáticos e `git diff --check`.
- [ ] Atualizar `STATUS.md`, `TASKS.md`, `docs/STATE_MATRIX.md`, `SESSION_HANDOFF.md` e matriz de evidência.
- [ ] Fazer commit/push de software e documentação; reportar SHA e resultado do CI.
- [ ] Deixar ROM 0.6 intacta; próximos testes em campo têm decisão específica do proprietário.

**Não aceitar o “feito” genérico:** o relatório final deve incluir **arquivo alterado, método, teste, resultado, SHA e evidência** para cada R1–R9. O que foi só analisado deve constar como **ANÁLISE**, não como **IMPLEMENTADO**.

---

## 15. Referências verificáveis e proveniência

### Código do próprio 308OS — base fixa

- [`Obd2VehicleProvider.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/Obd2VehicleProvider.java) — `snapshot`, `softRetest010C`, `fromPrefs`, protocolo fixo.
- [`ObdPidMetrics.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/ObdPidMetrics.java) — ring 256, acumulados e p50/p90/p99.
- [`ObdScheduler.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/ObdScheduler.java) — FAST/MEDIUM/SLOW, LOW_LOAD.
- [`ObdGuard.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/ObdGuard.java) e [`ElmSession.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/ElmSession.java) — comandos permitidos e sessão ELM.
- [`NwdTripLog.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/NwdTripLog.java) e [`NwdTripFrame.java`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/android/app/src/main/java/br/os308/shell/vehicle/NwdTripFrame.java) — framing e filtros Raise.
- [`docs/research/ECU_PIDS_REAIS_20261210.md`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/docs/research/ECU_PIDS_REAIS_20261210.md) — bitmaps observados.
- [`docs/research/CAN_SOURCE_MATRIX.md`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/docs/research/CAN_SOURCE_MATRIX.md) — fontes e incertezas PSA.
- [`docs/research/RAISE_TRIP_AB_C07_20261210.md`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/docs/research/RAISE_TRIP_AB_C07_20261210.md) — evidências reais Raise.
- [`docs/research/ELM_STABILITY_ANALYSIS.md`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/docs/research/ELM_STABILITY_ANALYSIS.md) — histórico do clone, A5 e hipóteses superadas.
- [`tools/psa_re_extract.py`](https://github.com/brunosousa6/308OS/blob/028eeab548e25737bcb5ff691a912f79da38a029/tools/psa_re_extract.py) — extrator de YAML PSA já implementado.

### Fontes externas — não equivalem a confirmação física

- [PSA-RE](https://github.com/prototux/PSA-RE): documentação de arquitetura T7 e herança AEE2004.ev.
- [PSA-RE CAN 0x612 — nível em litros](https://github.com/prototux/PSA-RE/blob/master/buses/AEE2004.ev/HS.IS/612.yml).
- [PSA-RE CAN 0x161 — nível em %](https://github.com/prototux/PSA-RE/blob/master/buses/AEE2004.full/LS.CONF/161.yml).
- [PSA-RE CAN 0x221 — consumo instantâneo/autonomia](https://github.com/prototux/PSA-RE/blob/master/buses/AEE2004.full/LS.CONF/221.yml).
- [PSA-RE ECU ME749_EC5 — registro C0](https://github.com/prototux/PSA-RE/blob/master/diag/AEE2004.ev/CMM/ME749_EC5/lids/C0.yml).
- [PSA-RE ECU ME749_EC5 — endereçamento](https://github.com/prototux/PSA-RE/blob/master/diag/AEE2004.ev/CMM/ME749_EC5/ecu.yml).
- [Elm Electronics: temporização e comandos ELM327](https://www.scandoc.org/en/develop/elm327.html) — descrição reproduzida de comandos AT e do teto `ATST`. A preferência documentada por `ATAT1` **não garante** comportamento bom em clones.
- [arduino-psa-diag](https://github.com/ludwig-v/arduino-psa-diag) — referência de estrutura de diagnóstico KWP PSA; não importar seus serviços de reset/escrita para o 308OS.
- [cantools](https://github.com/cantools/cantools) — parser para traces/DBC externos, se futuramente houver captura física do barramento.

### A ressalva principal

**Este documento foi construído a partir do código e das notas auditados no GitHub e da documentação pública citada. Não houve conexão física à central nem teste no carro nesta elaboração.** Código de referência é para integração pelo Claude, que deve compilar, testar e ajustar detalhes locais; a validação “offline” não transforma um candidato PSA em sinal confirmado do Peugeot.
