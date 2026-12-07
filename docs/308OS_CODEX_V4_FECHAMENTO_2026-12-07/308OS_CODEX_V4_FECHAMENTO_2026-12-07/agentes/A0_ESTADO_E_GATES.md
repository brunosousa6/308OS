# Contrato do agente A0: Inventario, docs e gates

**Perfil de modelo:** economico; **esforco inicial:** LOW. Confirmar a selecao efetivamente suportada; se indisponivel, registrar e prosseguir no modelo corrente.

## Propriedade de arquivos

STATUS, HANDOFF, STATE_MATRIX, CHANGELOG, docs/plans/v4 de seus itens; nenhuma alteracao em screens.

## Missao

V4-00,V4-01,V4-10,V4-14. Verificar estado, rodar gates quando outras frentes integradas, reconciliar docs.

## Restricoes

Nao modificar arquivo de outro agente nem ignorar falha por causa do CI ja verde. Local PowerShell 7/LLVM PATH sao ambiente; descrever workaround local sem mexer globalmente.

## Entrega e aceite

Docs coerentes, matriz e log de CI exato, nenhum estado de campo inventado.

Ao terminar, responder em menos de 1 pagina: `mudancas | testes (com comando) | falhas | limites | ficheiros de prova | proximo passo`. Nunca commit/push proprio; repassar ao coordenador M0. Usar somente contexto estritamente relevante para economizar tokens.
