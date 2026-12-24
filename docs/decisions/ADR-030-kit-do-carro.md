# ADR-030 · Receber os dados do leitor próprio (kit do carro)

Estado: **proposta, vira aceita com o K09 em campo** · 2026-12-23

**Contexto.** O ELM não alcança a rede do ABS e a caixa CAN da NWD entrega poucos sinais, com a velocidade calando na parada. O Bruno montou um leitor ESP32-C6 que escuta a rede de conforto, a do conector OBD e a linha K. Vêm depois tampinhas de pneu, radares e sensores de ar.

**Decisão.**
1. Um contrato só (v4, UDP, JSON curto) para todos os módulos. A central chama e o módulo responde.
2. Todo sinal nasce em sombra: comparado, sem efeito. Passa a valer um por vez, por toque do Bruno, com prova. Divergiu por 10 s, volta para a sombra.
3. O kit entra em um ponto único, por cima do snapshot do CAN (`KitOverlay` em `VehicleApi.readCan`). `BoardModel` não muda.
4. O motor continua pelo caminho do OBD: o leitor se comporta como ELM em TCP 35000. A `ObdGuard` vale igual.
5. Módulo só entra autorizado pelo id. Simulado só no eval.
6. Nada de comando ao carro.

**Alternativas recusadas.**
- Fonte nova dentro do `BoardModel`: mexe em 20 regras já provadas em campo.
- Trocar tudo de uma vez pelo kit: sem comparação, um significado errado viraria número errado na Home.
- Módulo mandando sem ser chamado: pede permissão nova no Android e não funciona no emulador.
- Cabo USB para os dados: não há prova de que a central aceite; fica como energia.

**Consequências.** Mais uma thread e um soquete, só com a chave ligada. `VehicleApi`, `BoardFeed` e `Prefs` mudam de propósito: a `BASE` do teste de congelamento anda.

**Revisitar quando** o G06 mostrar quais sinais conferem, ou se a rede B ficar muda para sempre (aí o segundo módulo CAN pode sair).

## O que a execução definiu (2026-12-24, código e testes; nada provado no carro)
- `VehicleApi.readCan` é a única leitura do CAN. A comparação roda uma vez por segundo, antes da sobreposição, em `KitHub.merge`.
- Referência de velocidade e rotação: OBD com menos de 2 s; na falta, CAN com observação nova. O relógio do OBD é outro, então a idade é recalculada na hora.
- Porta e ré chegam da NWD só na mudança e ficam mantidas. Para sim/não, o valor mantido vale como referência; sem isso, as três trocas nunca seriam contadas.
- Limite conhecido: se a NWD não mandar uma abertura (como em 23/12), a porta do kit fica sempre em "comparando" e não pode ser ligada. O critério não foi afrouxado.
- Ligar exige o carro parado, com velocidade conhecida. Desligar é aceito sempre.
- Tanque: mediana de 60 s, no máximo uma vez por minuto. Com os litros ligados, o percentual nunca entra.
- Aviso traseiro (K15): desligado de fábrica nas duas versões. Som só com o pisca do lado, uma vez por episódio, e calado em ligação.
- Radar da frente (K16): só conta. O total é gravado entre sessões, e o simulado não entra nele.
