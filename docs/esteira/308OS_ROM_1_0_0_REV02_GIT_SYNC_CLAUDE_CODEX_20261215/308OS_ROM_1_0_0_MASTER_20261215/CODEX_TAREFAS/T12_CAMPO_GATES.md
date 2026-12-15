# T12_CAMPO_GATES — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `CLAUDE_COM_USUARIO`; **esforco:** `N/A` (se disponivel na conta). **Owner exclusivo:** somente roteiro fisico e docs de evidencia; NAO Codex offline no carro. **Dependencias:** T11 RC verificavel e central disponivel. **Tarefas do master:** BT-08..10, BOX-17, QA-14..20.

## Objetivo de CODIGO (nao plano)
Com carro parado, energia estável e instalacao autorizada, executar gates de BT/OBD 20x, HFP/A2DP, wheel 40 duplos, 5 boots audio, AA/OBD/rollback, Trip A real e BlackBox, registrando hashes/logs. Recuperacao sem Android e rollback original nao sao PASS se nunca executados. `RESET_CAN_PENDENTE` e relogio TX pendentes nao bloqueiam release se off e aceitos como limitacao.

## Aceite observavel
Fotos/logs reais + matriz TESTES atualizada somente apos execucao, com resultado verificavel.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
