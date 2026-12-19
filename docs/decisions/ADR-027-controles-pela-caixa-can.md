# ADR-027 · Controles pela caixa CAN, só com comando aprendido

Estado: **proposta** (D6) · 2026-12-17

**Contexto.** O Bruno quer mais controle da caixa. A pesquisa anterior não achou o comando de zerar a Trip A, mas examinou a classe `peugeot_3008.raise`. O campo de 10/12 mostrou `peugeot.raise` ativa, e o de 15/12 mostrou a NWD enviando a hora, coisa que só `peugeot.raise` faz.

**Decisão.** Só vira botão o quadro que a própria NWD enviou neste carro, capturado 3 vezes, com efeito visto e desfeito. O envio passa pelo serviço da NWD, nunca por uma segunda porta serial.

**Regras.** Parado, confirmação, uma tentativa, resposta conferida, registro na Caixa-preta. Sem tela para digitar bytes.

**Fora:** travas, partida, imobilizador, airbag, freio, direção, configuração da BSI.

**Se a caixa não aceitar o comando**, ele não existe por este caminho. Zerar a Trip A continua na haste. No CAN do carro o pedido existe (quadro 0x167, bits 7 e 6 do primeiro byte), mas exigiria um transmissor nosso na rede, e isso fica fora da 1.1.
