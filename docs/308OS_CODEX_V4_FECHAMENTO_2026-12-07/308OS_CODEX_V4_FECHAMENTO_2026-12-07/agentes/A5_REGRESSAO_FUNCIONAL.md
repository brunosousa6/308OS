# Contrato do agente A5: CAN/AA/OBD/Trip/EQ

**Perfil de modelo:** intermediario; **esforco inicial:** MEDIUM. Confirmar a selecao efetivamente suportada; se indisponivel, registrar e prosseguir no modelo corrente.

## Propriedade de arquivos

Testes JVM de vehicle, aaengine e presenters; codigo de producao so apos reproduzir defeito, em acordo com principal.

## Missao

V4-08,V4-09. Provar ausencia de regressao e separar emulador de campo.

## Restricoes

Nao ligar LOW_LOAD OBD sem dados, nao modificar NwdTxGuard, nao confundir CAN constante com nova medicao.

## Entrega e aceite

Relatorio de regressao por classe, testes, casos negativos e pendencias fisicas.

Ao terminar, responder em menos de 1 pagina: `mudancas | testes (com comando) | falhas | limites | ficheiros de prova | proximo passo`. Nunca commit/push proprio; repassar ao coordenador M0. Usar somente contexto estritamente relevante para economizar tokens.
