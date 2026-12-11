# 02 — Prioridades da ROM09

## Prioridade P0 — obrigatória

### P0.1 — Consolidar velocidade/estado do veículo via CAN + OBD fallback
Objetivo:
- usar CAN quando confiável;
- cair para OBD quando CAN indisponível;
- evitar regressão visual e lógica.

### P0.2 — Fazer o indicador ECO funcionar de verdade
Objetivo:
- card ECO na Home não pode ficar em “sem referência” quando houver histórico válido;
- a lógica deve ser explicável e auditável.

### P0.3 — Corrigir telas com corte/scroll indesejado
Objetivo:
- telas primárias precisam caber em 1024x600 landscape sem arrasto vertical;
- exceções só onde for realmente necessário e com affordance clara.

## Prioridade P1 — muito importante

### P1.1 — Home V2 mais madura
- reduzir ruído;
- melhorar hierarquia;
- tornar card ECO mais legível;
- organizar melhor métricas “desde a partida”.

### P1.2 — Viagens/Gráficos V2
- simplificar topo;
- melhorar leitura de barras;
- separar filtros de período, modo e métrica;
- deixar o resumo mais limpo.

### P1.3 — Instrumentação de debug
- logs claros para saber de onde veio cada valor;
- toggles de debug escondidos/opcionais.

## Prioridade P2 — desejável
- micro-otimização de performance;
- refinamento de textos e labels;
- pequenos polimentos de mídia/AA;
- limpeza de estados intermediários e mensagens técnicas demais.
