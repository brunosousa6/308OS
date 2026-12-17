# ADR-025 · Radares offline com a base Pardal

Estado: **proposta** (D3) · 2026-12-17

**Contexto.** O Android Auto não informa radar à central. O projeto Pardal junta DNIT, ANTT, Inmetro, prefeituras e OpenStreetMap em CSV, sob licença ODbL.

**Medido na base de 13/12/2026, Paraná.** 1.533 radares ativos, 604 a até 30 km do centro de Curitiba. Desses 604, 43 não têm limite e 583 não têm direção. Carga de teste no PC: 36 ms.

**Decisão.** Base preparada no PC e copiada para o cartão. A central não baixa nada. Sem direção na base, o aviso depende do cone à frente do carro e pode errar em vias paralelas: por isso nasce desligado.

**Obrigações.** Mostrar a atribuição e a licença na tela. Uma base modificada que for distribuída segue a ODbL.
