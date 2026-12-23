# ADR-029 · Ler os códigos de falha do ABS

Estado: **experimental, só no APK TESTE** · 2026-12-22

**Contexto.** A luz do ABS acendeu e o Bruno pediu para descobrir a roda. O PSA-RE (67f7581) documenta o ABS em 0x6AD/0x68D. Este ELM lê o motor por KWP (A5); não está confirmado que os pinos 6/14 levem à rede do ABS.

**Decisão.** Lista fechada própria (`AbsProbe`): `2180` (identificação) e `17FF00` (ler códigos); `2180` na BSI só como controle. A `ObdGuard` não muda. Só a pedido, com o carro parado, e só depois de ouvir quadros CAN (500 e 250 kbps). Ao fim o socket é reaberto e o adaptador refaz o init.

**Recusado:** apagar (14), sessão (10/81), segurança (27), atuadores e escrita.

**Códigos por roda:** C1320/21 dianteira esquerda, C1325/26 traseira esquerda, C1330/31 dianteira direita, C1335/36 traseira direita. Catálogo dos MK70/MK60/MK100; modelo deste carro não verificado.

**Revisão 2026-12-23 (vc117).**
- A trava antiga exigia velocidade CAN = 0 e recente por 3 s, mas a caixa se cala cerca de 3 s depois de o carro parar, e o último valor publicado costuma ser 4, 5 ou 8. A leitura não abria nunca.
- Trava nova: `010D` = 0 por 3 s, sem CAN acima de zero nesse intervalo, e CAN que já tenha acusado movimento nos últimos 10 min. Durante a leitura, qualquer CAN acima de zero interrompe. Em 53 de 53 arrancadas gravadas de 21 a 23/12 a caixa acusou movimento antes do OBD.
- Controle novo, antes da escuta: `0100` com `ATSP6` (pedido OBD padrão, já liberado na `ObdGuard`). Mostra se algum módulo confirma quadros nos pinos 6/14.
- Com o cabo 3/8 do C37, exigir quadros na escuta pode dar falso negativo: um barramento de diagnóstico atrás da BSI pode ficar mudo até receber um pedido. Rever esta regra antes de usar o cabo.
- **Resultado de campo (23/12, 08:02 e 08:03):** `CAN ERROR` no controle e escuta vazia nas duas paradas. Provável: a rede do ABS não está em 6/14. Não descartado: CAN defeituoso no clone do ELM.
