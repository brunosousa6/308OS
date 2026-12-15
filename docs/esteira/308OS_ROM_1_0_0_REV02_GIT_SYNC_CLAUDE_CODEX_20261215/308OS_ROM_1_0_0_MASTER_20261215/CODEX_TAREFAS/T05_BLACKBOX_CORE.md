# T05_BLACKBOX_CORE — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6-luna`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** somente novo android/app/src/main/java/br/os308/shell/diagnostics/ e testes correspondentes. **Dependencias:** T01; sem callbacks do app no primeiro passe. **Tarefas do master:** BOX-01..05, BOX-11..14.

## Objetivo de CODIGO (nao plano)
Criar ring circular no max 4MiB e 5 minutos, objeto evento com wall/monotonic timestamps, recorder nao bloqueante, redactor e export ZIP JSONL+manifest SHA; timestamp e tamanho bounded, truncamento controlado, snapshot -5min/+60s; hooks de media/CAN/BT NAO entram aqui. Reaproveitar CODIGO_REFERENCIA/java/BlackBoxRing308.java apenas como ponto de partida se nao houver modulo mais novo.

## Aceite observavel
JVM 100k itens, limite memoria, ordenacao, sem PII no zip, replay de evento.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
