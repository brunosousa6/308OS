# Contrato do agente A4: SQLite WAL/primeira atualizacao

**Perfil de modelo:** forte somente para escopo delimitado; **esforco inicial:** HIGH. Confirmar a selecao efetivamente suportada; se indisponivel, registrar e prosseguir no modelo corrente.

## Propriedade de arquivos

tools/prepare_check.py, tests/test_prepare_gate.py, androidTest backup e docs de V4-06/07.

## Missao

V4-06,V4-07. Reproduzir legado vc27 e ensaiar snapshot WAL concorrente; estratificar PREPARE transporte e backup real.

## Restricoes

Nenhuma acao na central. Nao autorizar force-stop, bypass guards, install bridge. Reconhecer prova parcial e bloquear se nao existir metodo consistente.

## Entrega e aceite

Casos negativos e resultados: metodo de backup provado ou bloqueio explicito por falta de capacidade.

Ao terminar, responder em menos de 1 pagina: `mudancas | testes (com comando) | falhas | limites | ficheiros de prova | proximo passo`. Nunca commit/push proprio; repassar ao coordenador M0. Usar somente contexto estritamente relevante para economizar tokens.
