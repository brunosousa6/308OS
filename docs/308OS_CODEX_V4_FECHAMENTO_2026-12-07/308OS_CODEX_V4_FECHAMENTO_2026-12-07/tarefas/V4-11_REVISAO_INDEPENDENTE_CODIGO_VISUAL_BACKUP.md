# V4-11 - Revisao independente codigo+visual+backup

**Responsavel:** agente A6. **Esforco solicitado:** HIGH. **Depende de:** V4-05,V4-07,V4-10.

## Objetivo

Auditar concorrencia SQLite/WAL e backup, regressao AA/OBD, isolamento de fixtures, hierarquia UI e compatibilidade Android7.

## Escopo e arquivos

**Escopo:** Diff dos commits V4, PNG/manifestos e guardas.

**Arquivos/limites de edicao:** codigo somente leitura e docs/plans/v4/V4-11_REVIEW.md (modificacoes pelos donos apos apontamento).

## Verificacao obrigatoria

reproducoes dirigidas, falsificacao de fixture, casos negativos, teste reproducivel de cada achado critico.

## Criterio de aceite

Nenhum achado critico/importante aberto; declaracao separada: codigo validado, tela validada, central nao testada.

## Evidencia a entregar

docs/plans/v4/V4-11_REVIEW.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
