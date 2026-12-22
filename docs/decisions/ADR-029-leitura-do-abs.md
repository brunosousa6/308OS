# ADR-029 · Ler os códigos de falha do ABS

Estado: **experimental, só no APK TESTE** · 2026-12-22

**Contexto.** A luz do ABS acendeu e o Bruno pediu para descobrir a roda. O PSA-RE (67f7581) documenta o ABS em 0x6AD/0x68D. Este ELM lê o motor por KWP (A5); não está confirmado que os pinos 6/14 levem à rede do ABS.

**Decisão.** Lista fechada própria (`AbsProbe`): `2180` (identificação) e `17FF00` (ler códigos); `2180` na BSI só como controle. A `ObdGuard` não muda. Só a pedido, com o carro parado, e só depois de ouvir quadros CAN (500 e 250 kbps). Ao fim o socket é reaberto e o adaptador refaz o init.

**Recusado:** apagar (14), sessão (10/81), segurança (27), atuadores e escrita.

**Códigos por roda:** C1320/21 dianteira esquerda, C1325/26 traseira esquerda, C1330/31 dianteira direita, C1335/36 traseira direita. Catálogo dos MK70/MK60/MK100; modelo deste carro não verificado.
