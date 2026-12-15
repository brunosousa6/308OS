# T11_BUILD_STAGE_OFFLINE — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6-luna`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** apenas relatorios/docs/releases/1.0.0/ e execucao read-only das suites existentes. **Dependencias:** T02 + QA; hardware original local em posse do usuario. **Tarefas do master:** QA-11..13, FW-01/04, BASE-04/08.

## Objetivo de CODIGO (nao plano)
Executar Python, PowerShell, JVM/lint, teste de ROM e readback real no PC, quando origens/chaves existirem. Registrar SHA dos resultados, 1_TESTE/2_INSTALAR/3_RESTAURAR conforme pipeline 1.0. Se faltar deps, sinalizar claramente. Revalidar USB apos reintroduzir; nenhum `adb`/flash. Nao assinar pacote com chave nova sem compatibilidade.

## Aceite observavel
`APPROVABLE` offline so com hashes originais e integridade comprovadas; sem campo, status RC apenas.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
