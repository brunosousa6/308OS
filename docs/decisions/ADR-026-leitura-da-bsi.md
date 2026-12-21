# ADR-026 · Ler medidas da BSI pela tomada de diagnóstico

Estado: **proposta** (D5) · 2026-12-17

**Contexto.** O motor não informa o nível do tanque e a caixa Raise também não. A descrição pública da BSI do 308 T7 (PSA-RE) traz, no bloco de medidas C9, nível medido, médio e exibido em centésimos de litro, além da resistência da boia. O bloco estava na lista de "não lidos" da pesquisa R9.

**Por que ainda não foi lido.** O projeto nunca perguntou à BSI. E com o adaptador atual provavelmente não adiantaria: as fontes põem o diagnóstico PSA nos pinos 3 e 8 da tomada, e um ELM327 comum usa o CAN nos pinos 6 e 14. Falta confirmar a pinagem neste carro.

**Decisão.** Aceitar leitura, com lista fechada de pedidos, carro parado, duas vezes por viagem no máximo. Antes do app, provar por oficina ou notebook (C37).

| Pedido | O que é | Situação |
|---|---|---|
| `21 80` | Identificação da BSI | Documentado |
| `35 C0 00 00 n 11` | Tabela que diz a posição de cada valor. n = contador de 01 até o byte 3 da resposta ser FF (PSA-RE 67f7581); formato do bloco NÃO VERIFICADO | Documentado; serviço novo no projeto |
| `21 C9` | Medidas: tanque, óleo, água, revisão | Documentado |
| `21 C0` | Estado elétrico, com tensão da bateria | Documentado |

Endereço publicado: pedido 0x752, resposta 0x652. **Nada disso foi visto neste carro.**

**Recusado para sempre neste projeto:** 10, 14, 27, 2E, 30, 31, 32, 34 e 3B. Se `21` só responder depois de abrir sessão (10), parar e decidir de novo.

**Risco.** Pedido de diagnóstico com o carro andando pode atrapalhar a rede. Por isso só parado. O cabo deve manter o pino 7, que o OBD do motor usa.
