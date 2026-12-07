# V4-10 - Gates completos e ambiente local

**Responsavel:** agente A0. **Esforco solicitado:** LOW. **Depende de:** V4-04,V4-07,V4-08,V4-09.

## Objetivo

Executar suites integrais no HEAD depois da integracao; resolver LLVM/PATH e PS7 sem mudanca global; comparar com CI verde SHA exato.

## Escopo e arquivos

**Escopo:** Gradle JDK17, CI, Python, PS7, diff.

**Arquivos/limites de edicao:** .github/workflows/ci.yml (leitura); tests/; docs/plans/v4/; arquivos de bug se falhar.

## Verificacao obrigatoria

python unittest discover; pwsh tests/test_scripts.ps1; gradle JVM lint assemble; git diff --check; CI para HEAD.

## Criterio de aceite

Todos os gates fechados ou marcados bloqueados com logs; nao usar rerun arbitrario para esconder flake; report por job e commit.

## Evidencia a entregar

docs/plans/v4/V4-10_GATES.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
