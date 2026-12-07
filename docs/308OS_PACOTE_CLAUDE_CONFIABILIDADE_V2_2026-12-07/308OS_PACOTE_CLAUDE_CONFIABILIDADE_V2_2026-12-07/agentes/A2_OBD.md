# A2 — OBD, cancelamento e prova

**Onda 1:** A2a android-developer/sonnet/medium (P2-04), depois A2b toolkit-developer/sonnet/low (P2-05). **Onda 3:** A2c android-developer/sonnet/low (exportação P2-06), depois A2d android-developer/sonnet/medium (perfil P2-06). Invocações sequenciais, não quatro agentes simultâneos.

Leia C1/C3/C4, seção A2, E05–E08 e metas baseline. Skills: Android legacy para Java, depuração sistemática/regressão quando expostas, token-efficiency/orchestration. Consulte datasheet ELM para semântica específica, não para presumir qualidade do adaptador.

## Arquivos e integração

`vehicle/TimedConnect.java`, `SppConnector.java`, `BluetoothTransport.java`, `Obd2VehicleProvider.java`, `ObdScheduler.java`, `ObdRequestLog.java` e testes; A2b edita `tools/obd_goals.py`, parser compartilhado necessário, fixtures e testes Python. `CallGuard`/`CallMonitor` no seu escopo; `CallStateHub` é A5. `VehicleApi`/`DiagScreen`/Prefs ficam com o principal até cessão explícita.

## A2a — concorrência

O close falso bloqueante reproduz coletor preso apesar de `armAbort()` retornar. Separar devolução lógica e liberação física; auditar toda a cadeia e fechamentos duplicados. Não abrir outro connect antes da condição segura, não abandonar recursos invisivelmente, não multiplicar threads nem aumentar timeout para esconder o problema.

Casos: antes do preflight, operação registrada antes de entrar no worker, connect em curso, write, close que retorna/bloqueia, resultado tardio, troca da preferência e recriação do provedor. Latches devem representar o evento real; `isBlocked` não prova entrada em connect. Preserve cenário de cancelamento antes do início com zero connects. Se houver stacktrace do flake antigo, compare; não atribua sua causa sem ele.

## A2b — metas

Os três contraexemplos precisam deixar de aprovar: A5 em 1/3; dois DATA no começo seguidos de longa perda; primeiro 0105 apenas no final. Use janela explícita, início/fim, pausas e identidade de conexão. ATZ/reinit não é RFCOMM novo. Proveniência desconhecida não é campo. Métricas têm aprovado/reprovado/inconclusivo e JSON/exit codes documentados.

Fixe suficiência antes de observar resultados. Janela completa sem resposta de PID obrigatório reprova; log sem janela pode ser inconclusivo. Metas dependem do perfil: redução deliberada de 010D com CAN válido é avaliada por elegibilidade, disponibilidade da velocidade e fallback, preservando metas do baseline.

## A2c/A2d — diagnóstico e experimento

Ligar getters de anel/camadas ao exportador real, com limites, IDs, idade, descartes e perfil. Teste provedor sintético→exportação→analisador e mantenha origem sintética. Mascarar identificadores no ponto de saída. Anel 64 não é log completo de meia hora. Auditar reteste 010C pelo caminho comum de publicação de PID válido.

Depois de A1/C1 estável, preparar perfil mínimo **desligado**: preservar baseline, reduzir redundância antes de aumentar carga, fallback para 010D quando CAN deixa de ser real/válido/recente. Testar fonte boa→velha→boa, transação em curso, respostas lentas e ausência de starvation. Sem forçar protocolo nem permitir novos comandos. O experimento não deve atrasar entrega das correções comprovadas se depender de evidência física.

## Entrega

Regressões dirigidas, formato consumível, comparação de perfis e limites; testes executados/não executados, modelo/esforço por subetapa e relatório conforme `02`. Sem commit/push, sem central. A causa física da instabilidade continua aberta.
