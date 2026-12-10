# AGENTE G — Triagem / QA econômico

- **Modelo:** Claude **Haiku**, esforço **BAIXO**. Não Codex.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029` + SHA integrado da onda 3 (recebido de Opus).
- **Onda:** 3 com D (sem colisão de arquivos).
- **Ownership:** relatórios de testes/evidências próprios, leitura e scripts determinísticos; não editar código produção, `STATUS.md` ou configs globais.

## Execução

1. Inventariar testes existentes por nome, evitando rodar suites completas repetidas durante cada micro mudança.
2. Rodar testes focados e comparar resultado antes/depois, com RTK para reduzir saída.
3. Analisar snapshots AVD/arquivos entregues por D e relatar, de forma independente, cortes, duplicações, legibilidade, overlay do chip de faróis e difusão do V2 em relação ao Clássico.
4. Checar teste estático de que nenhum novo fluxo chama TX/flash nem altera submódulos protegidos. Em caso de falta de evidência, marcar PENDENTE.
5. Produzir `evidencias/QA_HAIKU.md`: o que foi verificado, falhas objetivas, testes, próximas ações, sem estimar tokens.

Não criar agentes adicionais. Não promover as conclusões de AVD a `PASSOU_CAMPO`.
