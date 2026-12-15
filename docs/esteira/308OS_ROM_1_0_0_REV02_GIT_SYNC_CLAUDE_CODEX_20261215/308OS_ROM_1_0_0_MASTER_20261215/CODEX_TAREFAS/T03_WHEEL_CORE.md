# T03_WHEEL_CORE — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `medium` (se disponivel na conta). **Owner exclusivo:** somente android/app/src/main/java/br/os308/shell/keys/ e respectivos testes diretos. **Dependencias:** T01; separar contrato de evento com Claude antes de AIDL. **Tarefas do master:** WH-02..05, WH-08, WH-16, WH-20..22.

## Objetivo de CODIGO (nao plano)
Reaproveitar `KeyEventReceiver`, `KeyEventAdapter`, `SteeringKeyMap`, `KeyEventLog/Export`; implementar tipo/normalizador, debouncing POR IDENTIDADE REAL, 2 toques proximos = 2 acoes, roteador single owner, bloqueio ré/HFP e source. Nao supor que dois eventos identicos do CAN sao retransmissoes. Propor interfaces append-only, mas NAO tocar AIDL neste cartao. Testar 100,150,180,200,300,500 ms e 40 duplos replay.

## Aceite observavel
JVM/replay de cliques, nenhuma perda ou duplicidade; volume/mute preservado.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
