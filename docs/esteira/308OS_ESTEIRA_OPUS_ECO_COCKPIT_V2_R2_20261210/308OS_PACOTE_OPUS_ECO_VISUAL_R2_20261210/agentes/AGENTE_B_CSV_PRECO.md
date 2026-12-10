# AGENTE B — CSV schema 3 + preço honesto

- **Modelo:** Claude **Sonnet**, esforço **BAIXO** (subir a MÉDIO só se testes de schema legado realmente exigirem).
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029`; `BASE_EXECUCAO` da onda 1 fornecida por Opus.
- **Onda:** 1 em paralelo apenas com A.
- **Ownership:** `vehicle/TripCsv.java` e `screens/SettingsScreen.java` restrito à seção de preço, testes CSV/Settings. Sem outros arquivos de produção, sem commit/push.

## Tarefas

1. Auditoria do `SCHEMA=2` e ampliar **aditivamente** para `SCHEMA=3`; conservar colunas antigas e comportamento do overload original. Incluir metadados do motor CALC 4 disponíveis (motor, origem, custo parcial, confiança, calibração, cobertura); ECO histórico só com base reproduzível — se não houver, deixar vazio.
2. Consertar visual do preço: `tripPrice()` é `null` quando sem preço; não exibir `R$ 6,00 padrão` (de `pricePerL()`) como preço de viagens novas. Ações de +/- sem base informada devem abrir cadastro/solicitar valor, não iniciar de R$6.
3. Preservar registros históricos e interpretação da antiga etiqueta `padrao`. Nunca recalcular retroativamente.
4. Validar CSV vazio, pt-BR, `;`, escape, caracteres, dados antigos CALC 0–3, CALC 4.

## Aceite

- CSV novos campos apenas no fim, contagem coerente; 29 viagens antigas preservadas por teste de fixture/análise; custo parcial honesto; configuração sem preço mostra indisponível; tests em `android/.../test`.

## Retorno

Arquivos/testes/resultados, relato de limites encontrados; zero edição em `HomeScreen`, `TripCostModel`, `MyTripService`, `rom/`. **Não fazer commit.**
