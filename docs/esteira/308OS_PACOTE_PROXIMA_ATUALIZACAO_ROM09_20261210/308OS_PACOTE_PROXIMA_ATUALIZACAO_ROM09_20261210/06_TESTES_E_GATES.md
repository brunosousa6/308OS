# 06 — Testes, gates e evidências

## Gate 1 — integração de dados do veículo
### Critério
O sistema precisa mostrar, em debug/evidência:
- fonte selecionada por sinal;
- velocidade com troca coerente entre CAN/OBD/GPS;
- rpm e temperatura estáveis.

### Evidência esperada
- log curto com `selectedSource`;
- prints da UI;
- tabela simples comparando CAN/OBD/GPS por alguns segundos.

## Gate 2 — ECO funcionando
### Critério
Com histórico válido, o card ECO não pode continuar em `sem referência`.

### Evidência esperada
- print da Home com ECO funcional;
- print da tela de viagens mostrando a mesma referência usada;
- mini relatório explicando a regra.

## Gate 3 — no-scroll nas telas primárias
### Critério
As telas principais (Home, Painel, Gráficos principais) devem caber em 1024x600 landscape sem corte vertical de informação crítica.

### Evidência esperada
- screenshots em 1024x600;
- checklist de telas auditadas.

## Gate 4 — consistência visual
### Critério
As telas devem parecer parte do mesmo produto.

### Evidência esperada
- prints lado a lado de Home, Painel, Gráficos e Mais;
- observação breve sobre padronização de cards/tipografia/spacing.

## Gate 5 — regressão mínima
### Critério
Não quebrar:
- mídia;
- navegação básica;
- OBD já funcional;
- export CSV (se existente);
- telas secundárias.

### Evidência esperada
- smoke test documentado.

## Gate 6 — performance aceitável
### Critério
Não piorar jank e, se possível, melhorar.

### Evidência esperada
- amostra comparativa antes/depois ou pelo menos novas amostras após refatoração.
