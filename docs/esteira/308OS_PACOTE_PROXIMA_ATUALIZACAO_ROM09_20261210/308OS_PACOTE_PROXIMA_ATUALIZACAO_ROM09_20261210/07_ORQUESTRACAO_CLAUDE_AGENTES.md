# 07 — Orquestração do Claude e agentes

## Papel do Claude
O Claude Code é o executor principal e responsável por:
- planejar os commits;
- revisar o trabalho dos agentes;
- integrar tudo sem deixar incoerência;
- produzir o relatório final.

## Regras
- usar modelos/agentes baratos para inspeção e tarefas mecânicas;
- usar modelo melhor apenas nas decisões de arquitetura e integração delicada;
- sempre economizar esforço quando isso não prejudicar o resultado.

## Sugestão de divisão

### Agente A — Inventário e mapeamento do código
Objetivo:
- localizar arquivos da Home, Trips, Gráficos, integração NWD, OBD e repositórios.

Entregável:
- markdown de inventário.

### Agente B — Integração CAN/OBD
Objetivo:
- implementar instrumentação;
- criar política de prioridade;
- avaliar decoder experimental `0x7D`.

Entregável:
- código + logs de validação.

### Agente C — ECO / engine analítica
Objetivo:
- unificar Home ECO com base analítica da tela de viagens.

Entregável:
- card ECO funcional + teste de coerência.

### Agente D — Layout 1024x600
Objetivo:
- eliminar corte/scroll indevido;
- revisar spacing, altura e safe areas.

Entregável:
- capturas de telas auditadas.

### Agente E — Home V2 e Gráficos V2
Objetivo:
- refinar visual, reduzir ruído e padronizar cards.

Entregável:
- telas atualizadas com melhor hierarquia.

### Agente F — QA / smoke / evidências
Objetivo:
- validar gates;
- montar evidências e relatório final.

Entregável:
- relatório de teste e checklist.

## Sequência recomendada
1. Agente A
2. Agente B e Agente C em paralelo
3. Agente D
4. Agente E
5. Agente F
6. Claude integra tudo e entrega
