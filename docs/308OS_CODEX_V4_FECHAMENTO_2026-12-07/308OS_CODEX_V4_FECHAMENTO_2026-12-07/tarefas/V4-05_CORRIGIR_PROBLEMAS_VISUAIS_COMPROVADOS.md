# V4-05 - Corrigir problemas visuais comprovados

**Responsavel:** agente A3. **Esforco solicitado:** MEDIUM. **Depende de:** V4-04.

## Objetivo

Reparar cortes, sobreposicoes, alvos de toque, cor/contraste e hierarquia observados; nao refazer menu ou alterar definicoes salvas.

## Escopo e arquivos

**Escopo:** Frontend V3 apenas se houver defeitos de layout real.

**Arquivos/limites de edicao:** android/app/src/main/java/br/os308/shell/screens/; widget/; core/ThemeSpec se necessario.

## Verificacao obrigatoria

antes/depois por PNG; tests UI/ThemeSpec/TripPresenter/AaPresentationMode; reexecutar cenarios afetados.

## Criterio de aceite

Nenhum defeito impeditivo visual em 1024x600 dia/noite fonte 1.2; temas salvos intactos; rotas e modo AA mantidos.

## Evidencia a entregar

docs/plans/v4/V4-05_FIXES_UI.md + capturas comparativas.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
