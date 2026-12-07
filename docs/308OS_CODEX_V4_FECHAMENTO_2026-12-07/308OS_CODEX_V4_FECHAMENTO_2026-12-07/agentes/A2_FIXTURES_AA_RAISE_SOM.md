# Contrato do agente A2: Fixtures AA/Raise/som/chamada

**Perfil de modelo:** intermediario; **esforco inicial:** MEDIUM. Confirmar a selecao efetivamente suportada; se indisponivel, registrar e prosseguir no modelo corrente.

## Propriedade de arquivos

androidTest subpacote AA/Raise/audio; nao tocar MyTrip nem tema.

## Missao

V4-03. Mock de Surface marcado, AA split/invert/full, chamada e re, Raise antigo/ausente, FM/BT DSP.

## Restricoes

Nao alegar codec USB real, nao emitir CAN TX, nao abrir audio fisico. NwdTxGuard intocado. Evitar compartilhar arquivo de runner com A1.

## Entrega e aceite

Fixture reproduzivel, estado com rotulo SIMULADO e testes de limpeza.

Ao terminar, responder em menos de 1 pagina: `mudancas | testes (com comando) | falhas | limites | ficheiros de prova | proximo passo`. Nunca commit/push proprio; repassar ao coordenador M0. Usar somente contexto estritamente relevante para economizar tokens.
