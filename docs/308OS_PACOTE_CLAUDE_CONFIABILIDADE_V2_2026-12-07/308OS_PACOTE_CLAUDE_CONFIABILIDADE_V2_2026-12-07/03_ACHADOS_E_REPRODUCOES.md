# Achados que justificam a etapa 2

Base fixa: `217f1d7076547bdbd39627090b6eeed24275be79`. Data: 07/12/2026. Nenhum código do projeto foi alterado nesta revisão. Não houve acesso à central, novo build Android completo, ensaio acústico ou reinspeção de APKs proprietários ausentes no checkout.

## 1. Como ler a evidência

**Executado em ambiente sintético:** classes de produção compiladas em JVM com dados falsos/injeções, ou ferramenta Python do projeto executada com fixtures. Demonstra o comportamento desse código sob o cenário controlado; não prova ocorrência no carro.

**Confirmado por leitura:** caminho do código e, quando indicado, teste existente estabelecem o resultado. Ainda deve virar regressão executável no ambiente de desenvolvimento.

**Hipótese/caso a reproduzir:** risco identificado que precisa de teste antes de afirmar defeito. Não é motivo para declarar uma causa física já descoberta.

Os experimentos Java usaram o módulo compilador já presente no runtime Java 21 do ambiente de revisão. Compilação das classes puras não é um gate de compatibilidade Android/API25. No harness de viagens foi usado `-source 8 -target 8`; não havia imagem `--release 8` nesse runtime. O build oficial continua com JDK17 e o Android SDK do projeto.

## 2. Matriz dos achados

| ID | Achado | Grau da evidência nesta revisão | Tarefa |
|---|---|---|---|
| E01 | Segunda repetição de snapshot após silêncio renova velocidade | Fluxo de código confirmado; regressão JVM nova pendente | P2-01 |
| E02 | TripInfo atrasado é carimbado como recebido agora/novo | Código e teste existente confirmam a premissa | P2-02 |
| E03 | Sonda/relatório não cobre caminho TripInfo e pode emitir conclusão tranquilizadora sem medir | Dois contraexemplos Python executados | P2-03 |
| E04 | Idade CAN em `nanoTime` pode ignorar sono | Código e semântica Android confirmados; ocorrência no T3 não medida | P2-01 |
| E05 | Cancelamento lógico devolve, mas coletor pode bloquear fechando socket | Harness JVM com classes reais e close bloqueante executado | P2-04 |
| E06 | Teste espera operação registrada como se connect já tivesse começado | Corrida confirmada por leitura; causa do flake histórico ainda não provada | P2-04 |
| E07 | Avaliador OBD aprova amostras insuficientes e exclui perdas das bordas | Três contraexemplos Python executados | P2-05 |
| E08 | Anel/camadas OBD não têm consumidores de produção | Busca de referências no snapshot | P2-06 |
| E09 | 95% de cobertura temporal sai completa; legado pode compor custo sem marca de incompletude | Harness JVM com classes reais executado | P2-07 |
| E10 | CSV tem 10 km/1 h, média de velocidade 12 km/h e não exporta os 2 km retidos | Harness JVM executado; omissão de UI confirmada por leitura | P2-08 |
| E11 | Fechamento por inatividade pode usar janelas diferentes para duração e combustível | Caso a reproduzir, a partir de `checkEnd`/contadores | P2-09 |
| E12 | Máscara de ré desaparece do motor após reconexão no mesmo Binder | Harness Java com motor falso reproduzindo reset real do serviço | P2-12 |
| E13 | Nova evidência ACTIVE não notifica se enum igual; UNKNOWN usa janela curta | Harness Java com classes de produção, relógio controlado e callbacks/motor injetados | P2-12 |
| E14 | Pausa de áudio é pontual, sem garantia de bloqueio de novos pacotes | Leitura do caminho completo; regressão PCM pendente | P2-11 |
| E15 | Referência EQ não repersiste após falha e é apagada antes do readback de restauração | Dois casos JVM executados | P2-13 |
| E16 | “Hora e data” comprovado é Android; relógio do carro/tela superior não identificado | Código atual e pesquisa anterior documentada | P2-14 |
| E17 | ADR018 confunde callback28, causalidade da resposta e buffer final versus entrada | Leitura cruzada da proposta/guarda; RE do binário ainda necessária | P2-15 |

## 3. Reproduções de maior prioridade

### E01 — velocidade antiga volta a nova

Fonte: [NwdCarMerger.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/NwdCarMerger.java), trecho 238–271; teste [NwdSignalAgeTest.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/test/java/br/os308/shell/NwdSignalAgeTest.java).

Sequência: objeto completo de velocidade 80 em t=1 e 2 s; mesmo objeto em t=20 e 21 s. Em t=20 a renovação é recusada, mas `lastAt` recebe 20. Em t=21, `repeatLive` compara com esse callback recente e volta a aceitar a velocidade. O teste atual troca a velocidade no segundo evento e não cobre esse replay.

**Resultado esperado após correção:** repetição de cache sem prova de aquisição não recupera status de observação nova. A sequência não comprova que esse foi o motivo dos 92,1 km contra 68 km.

### E02 — backlog de TripInfo

Fonte: [NwdTripLog.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/NwdTripLog.java), `preSessao` e `Feed.onLine`; [RaiseLifecycleTest.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/test/java/br/os308/shell/vehicle/RaiseLifecycleTest.java), caso de fluxo após aquecimento.

Sessão 10:40:00; linha produzida 10:40:05; leitura 10:40:35. Civil e monotônico avançam normalmente, portanto o detector de salto não dispara. Após warmup, a hora da linha deixa de impedir a entrada e o store recebe os horários da leitura atual. O novo teste deve preservar os 30 segundos de atraso observável, sem atribuí-los todos ao barramento.

### E03 — falsa conclusão de latência

Fonte: [canlat_report.py](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/tools/canlat_report.py) e `vehicle/CanLatencyProbe.java`/`BoardFeed.java`.

| Entrada sintética | Saída atual observada |
|---|---|
| Apenas intervalos `cb_gap=1000 ms` e `read_gap_t2b=1000 ms` | “nenhum trecho com mediana > 250 ms” |
| `t0_t1=1 ms`, `t0_t2_slow=800 ms`, `t0_t3_slow=900 ms` | Mesma conclusão, sem incluir o canal lento |

**Aceite novo:** primeira entrada inconclusiva para latência ponta a ponta; segunda reconhece atraso no caminho lento. Medir cadência não é medir latência. O atual gancho no BoardFeed ocorre antes do fim de `model.update`, então não representa modelo concluído nem pixel exibido.

### E05/E06 — cancelamento OBD e flake

Fontes: [TimedConnect.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/TimedConnect.java), trecho 256–311, e [CallAbortConnectTest.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/test/java/br/os308/shell/CallAbortConnectTest.java).

O experimento chama `armAbort` com operação em curso e um `Closeable.close()` controlado por latch. Saída:

```text
returned_socket=true
close_thread=collector
waiter_finished_while_close_blocked=false
flight_still_single=true
final=Failure
```

O close continua na thread do coletor. É necessário preservar exclusão mútua enquanto se devolve o cancelamento de forma limitada. O teste instável também precisa esperar um latch dentro do connect falso, pois `pending` é definido antes de iniciar o worker. Não remover a verificação de single-flight nem usar repetição de teste até passar.

### E07 — metas OBD

Fonte: [obd_goals.py](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/tools/obd_goals.py), `segment`, `_rate`, `evaluate_conn` e agregação.

| Cenário sintético executado | Resultado atual | Resultado exigido |
|---|---|---|
| A5 só em 1 de 3 conexões; outras sem ATDPN | Resumo A5 aprovado | Não aprovar três confirmações; insuficiente |
| 010D somente em t=1 e 2; perda até t=59/60 | 1 DATA/s, aprovado | Usar janela elegível, registrar perda terminal |
| Primeira amostra 0105 em t=60, fim da sessão | Lacuna zero, aprovada | Incluir espera inicial ou declarar insuficiência |

Também foi observado `simulated=false` na avaliação de fixture. O início da métrica é ATZ concluído, não ignição. O corrigido precisa dizer qual intervalo mediu. Uma sessão com dados não transforma conexões sem evidência em aprovadas.

### E09/E10 — honestidade da viagem

Fontes: [MyTrip.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/MyTrip.java), `incomplete`, `cost`, `avgSpeedKmh`; [TripCsv.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/TripCsv.java); [TripSummaries.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/TripSummaries.java).

Foram compiladas sem modificação as classes `KeyValueStore`, `Consumption`, `TripHistory`, `MyTrip`, `TripCsv` e `TripSummaries`. Dados são sintéticos, a viagem não foi inserida no app real. Trechos da saída:

```text
5% fuel time unknown; partialKnown=true; incomplete=false; cost=6.0; CSVquality=completa
legacy=true; tripCost=6.0; summaryIncomplete=false; summaryCost=6.0
distKm=10.0; retainedKm=2.0; totalKm=12.0; durationHours=1.0; avgSpeedKmh=12.0
```

CSV exporta `distancia_km=10,00`, `duracao_s=3600` e `velocidade_media_kmh=12,0`, sem coluna de retenção. O problema é a afirmação de qualidade/base incompleta, não a operação matemática de somar 10+2.

Fonte adicional: [TripPresenter.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/widget/TripPresenter.java), trechos 100–138. Sem combustível, `coverage()` retorna antes da nota de retenção. `retainedStoppedMs` não entra nessa nota. São correções pequenas de significado com impacto em todas as telas.

### E12/E13 — AA, ré e chamada

Fontes: [EmbeddedAaProjection.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java), `onBound`, `onEngineState`, `onReverse`, `onCallState`; [CallStateHub.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/media/CallStateHub.java); `AaEngineService.kt:onEnded`.

- Ré ativa → fim de sessão zera máscara → CONNECTING/RUNNING no mesmo Binder: motor falso fica com máscara zero enquanto Shell continua suspenso. O falso implementa o reset que o serviço real faz; o teste não executa Binder/MCU real.
- ACTIVE velho reentregue ao novo ouvinte → ACTIVE recente do mesmo enum → UNKNOWN: consumidor recebe `[ACTIVE fresh=false, UNKNOWN fresh=true]`, e a tarefa agendada usa 5.000 ms, não os 600.000 ms da política atual de chamada confirmada.

**Aceite:** todas as razões desejadas são reaplicadas na nova sessão; renovação relevante chega ao consumidor; releases de razões se combinam; eventos de vínculos antigos não atravessam para o vínculo novo.

### E14 — PCM durante suspensão

Fonte: `AaEngineService.kt:setSuspend` → `AapTransport.kt:pauseForSleep` → `AapAudio.kt:pauseAllAudio` → `AudioTrackWrapper.kt:pauseForIdle`. O caminho de novas escritas não consulta o motivo persistente de suspensão. Ainda não foi executada uma reprodução PCM com sink falso; é uma tarefa explícita do pacote. Não foi ouvido áudio no carro nesta revisão.

Android API25 exige cooperação do app na política de foco; não pressupor imposição automática de silêncio pelo sistema. [Documentação Android, audio focus](https://developer.android.com/media/optimize/audio-focus).

### E15 — referência do EQ

Fontes: [NwdEqReference.java](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/media/NwdEqReference.java), `captureIfAbsent`/`onRestore`; `NwdMediaControl.java`, envio e verificação posterior.

Caso 1: save falha, armazenamento volta, segunda chamada de captura. Resultado `has=true`, `persisted=false`, `saves=1`. Caso 2: todos os envios aceitos, ainda sem leitura de volta. `onRestore` já deixa `has=false` e `persisted=false`. O código da NWD pode rejeitar/não refletir o ajuste depois; portanto a referência não deve desaparecer apenas com confirmação de envio.

## 4. Riscos que precisam de teste, sem antecipar conclusão

- Janela de combustível versus duração ao cortar cauda de inatividade em `MyTripRecorder.checkEnd`.
- Marker de atualização baseado somente em elapsed versus identidade de boot; verificar cenários de reboot com tempos numericamente compatíveis.
- Callback do vínculo AA A enfileirado e consumido depois do vínculo B estar vivo; o teste deve provar isolamento de geração.
- SQLite no Android real/API25: upgrade, REPLACE pela versão anterior, checkpoint/WAL e retorno. Testes de mapeamento em memória não executam SQLiteOpenHelper.
- Domínio de relógio CAN durante sono: [SystemClock](https://developer.android.com/reference/android/os/SystemClock) distingue uptime/nanoTime de elapsed. A política deve testar suspensão, não presumir que houve esse modo de sono na central.

## 5. Limites que continuam físicos

A causa exata da instabilidade OBD no carro, a origem completa dos 92,1 km versus 68 km, a cadência real de aquisição NWD, a qualidade sonora, todos os modos do AA na mesma sessão USB, os códigos/efeitos nativos do volante e o menu da tela superior continuam sem fechamento físico.

Esses limites não impedem corrigir os casos acima. Também não são prova de que ROM seja necessária. O próximo passo é executar o pacote, produzir um candidato novo e colher evidência comparável na central.

## 6. Uso dos pequenos harnesses

As saídas foram preservadas em `evidencias/`. O pacote inclui fontes auxiliares de reprodução quando disponíveis, sem APKs nem código proprietário. Os harnesses servem para investigar os casos e devem ser transformados em regressões do projeto. Um exit code zero nesses experimentos significa que a execução acabou; não significa que os comportamentos observados foram aprovados.
