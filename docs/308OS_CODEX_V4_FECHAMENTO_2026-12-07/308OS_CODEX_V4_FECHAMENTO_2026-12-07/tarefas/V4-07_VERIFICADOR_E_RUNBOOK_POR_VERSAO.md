# V4-07 - Verificador e runbook por versao

**Responsavel:** agente A4. **Esforco solicitado:** MEDIUM. **Depende de:** V4-06.

## Objetivo

Separar PREPARE transporte legado de backup nativo; aperfeicoar verificacao local apenas se metodo valido; construir runbook sem comandos nao permitidos na central.

## Escopo e arquivos

**Escopo:** CLI gate legacy/nativo, roteiros de visita.

**Arquivos/limites de edicao:** tools/prepare_check.py; tests/test_prepare_gate.py; docs/testing/VISITA_0.8.X_V4.md; docs/RUNBOOK_CENTRAL.md por revisao do principal.

## Verificacao obrigatoria

19 testes existentes mais negativos; metodo legada por AVD; parser de 30s vs pull timeout separado.

## Criterio de aceite

Instalacao legada so liberada sob criterios provados e autorizados; sem provas = bloqueada; retorno documentado sem prometer integridade absoluta.

## Evidencia a entregar

docs/plans/v4/V4-07_GATE_RUNBOOK.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
