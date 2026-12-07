# Contrato do agente M0: Coordenador integrador

**Perfil de modelo:** intermediario; **esforco inicial:** MEDIUM. Confirmar a selecao efetivamente suportada; se indisponivel, registrar e prosseguir no modelo corrente.

## Propriedade de arquivos

Nenhum arquivo concorrente; reserva integracao, commits, versao e codigo compartilhado.

## Missao

V4-00 a V4-14; liberar ondas e validar cada gate. Garantir no max 3 agentes simultaneos, registrar modelo/esforco real.

## Restricoes

Ao alterar arquivos compartilhados MainActivity, Prefs, VehicleApi, gradle/version, definir dono temporario unico. Nao tomar tarefa de outro agente sem acordo.

## Entrega e aceite

Concluir em relatorio com CI, 20 capturas, backup, assinatura e bloqueios. Nao instalar no carro.

Ao terminar, responder em menos de 1 pagina: `mudancas | testes (com comando) | falhas | limites | ficheiros de prova | proximo passo`. Nunca commit/push proprio; repassar ao coordenador M0. Usar somente contexto estritamente relevante para economizar tokens.
