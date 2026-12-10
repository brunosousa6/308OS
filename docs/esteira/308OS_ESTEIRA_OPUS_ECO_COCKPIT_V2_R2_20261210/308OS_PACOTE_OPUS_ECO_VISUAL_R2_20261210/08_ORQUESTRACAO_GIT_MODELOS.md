# 08 — Orquestração Opus / agentes econômicos, bases Git, esforços e dependências

## Regra final do proprietário

**Claude Opus = sessão principal obrigatória**, arquitetando, gerenciando, resolvendo conflitos e integrando; **os agentes executores são somente Claude Sonnet ou Haiku**. **Nenhum Codex**. O uso do Opus principal é intencional, mesmo que Sonnet execute a maior parte dos diffs.

### Perfil de modelos

| Papel | Modelo | Esforço inicial | Responsabilidade |
|---|---|---|---|
| Principal | **Claude Opus** | Médio (alto apenas decisão de arquitetura complexa) | Desenho da API entre agentes, delegação, integração, revisão crítica, compatibilidade, commit/push, decisão de produto |
| Agente A | **Sonnet** | Médio | `DailyEconomy`, `EcoScore`, elegibilidade/cobertura, testes matemáticos |
| Agente B | **Sonnet** | Baixo | CSV schema 3 e correção do preço em Configurações |
| Agente C | **Sonnet** | Médio | Novo gráfico diário e View leve, modelo de apresentação |
| Agente D | **Sonnet** | Alto **justificado por UX/Android 1024×600**; reduzir para médio se entrega objetiva | Home realmente redesenhada, tema/dock, bloco ECO, screenshot inicial |
| Agente E | **Sonnet** | Médio | Viagens e Custos / Carro / Motor / Mídia / Ajustes com estilo integrado |
| Agente F | **Sonnet** | Baixo→Médio | CMD02 simulado, adapter VehicleFacts read-only, sem Binder TX |
| Agente G | **Haiku** | Baixo | QA reprodutível, coleta de resultados, atualização de matriz/relatório propostos, sem modificar código partilhado |
| Agente H | **Sonnet** | Baixo | Harness de fixtures AndroidTest, screenshots preenchidos, automação visual (apenas teste) |

Não há obrigatoriedade de consumir todos os agentes se uma tarefa já estiver concluída em commits novos. Se um agente falhar duas vezes no mesmo problema, Opus analisa e escalona um módulo concreto — sem subir esforço de toda a esteira.

## Git base por agente

- **BASE_GIT_COMUM:** `028eeab548e25737bcb5ff691a912f79da38a029` (fixa e auditada, salvo reconciliação documentada de HEAD antes da criação de branches).
- **Branch de integração, criada por Opus:** `work/308os-eco-cockpit-r2` sobre `BASE_EXECUCAO`. Não trocar para `main` no meio dos agentes.
- Cada agente parte de uma tarefa derivada da mesma base e recebe `BASE_EXECUCAO` e o SHA de integração **do começo daquela onda** (o Opus escreve os dois). Dependências entre ondas vêm dos commits integrados de A/C etc., nunca de um SHA inventado.
- **Agentes não fazem commit/push/merge/rebase**: entregam arquivos/diff + testes focados; o Opus faz `git add <caminhos explícitos>`, revisão, commit, merge/rebase se necessário e push após QA.
- Preferir compartilhamento da branch de integração com propriedade de arquivo exclusiva e 2 agentes em paralelo; em caso de interferência, Opus cria worktrees individuais desde SHA de onda e importa os patches, sem executar `git clean -fd`, `reset --hard` ou `force push`.

## Ondas e dependências — no máximo DOIS subagentes em paralelo

| Onda | Execução | Dependência | Saída mínima |
|---|---|---|---|
| 0 | **Opus somente** | `028eeab`, reconciliação origem | `BASE_EXECUCAO`, contratos DTO Daily/Eco, ownership e testes baseline |
| 1 | **A + B** | Onda 0 | modelo semanal/score + export CSV/preço (arquivos disjuntos) |
| 2 | **C + F** | integração de A; B já integrável | visualização de barras e CMD02/VehicleFacts, sem Home/MainActivity |
| 3 | **D + G** | core/visual model disponíveis | Home V2, tema; Haiku QA inicial e regressões dirigidas |
| 4 | **E + H** | Home V2 + gráfico definidos, B e F integrados | Viagens/Carro/Motor/Mídia/Ajustes, fixtures instrumentadas e screenshots |
| 5 | **Opus** | todas as ondas | glue de MainActivity/rotas/Settings se necessário, CI, ajustes de integração, evidências finais e push |

Se um agente terminar cedo, o Opus pode antecipar outra tarefa **sem arquivos partilhados**. Não usar 5 agentes em paralelo porque parece rápido. No máximo dois simultâneos, ao menos um script/tester determinístico antes de delegação trivial.

## Ownership EXCLUSIVO — jamais colocar dois agentes no mesmo arquivo simultaneamente

| Responsável | Pode editar | NÃO editar |
|---|---|---|
| A | NOVOS `vehicle/DailyEconomy.java`, `vehicle/EcoScore.java`, `vehicle/EcoPolicy.java`; testes puros dessas classes | `MyTrip`, `TripDbSchema`, `TripStats` (pedir aprovação Opus se inevitável) |
| B | `vehicle/TripCsv.java`, `screens/SettingsScreen.java` **apenas no bloco de preço**, testes CSV/preço | classes UI compartilhadas, `MyTripService` persistência |
| C | NOVOS `screens/DailyConsumptionModel.java`, `screens/DailyConsumptionChart.java`, testes; `TripCostModel.java` se necessário | `TripCostScreen.java`, `HomeScreen.java`, `TripCostChart.java` sem aceite Opus |
| D | `screens/HomeScreen.java`, `core/ThemeSpec.java`, `screens/ThemeEditorScreen.java`, `widget/SinceStartCard.java`, `widget/SinceStartPresenter.java`, **NOVO** `widget/EcoLeafView.java`, testes V2 | `TripCostScreen`, `MainActivity`, `TripCsv`, CAN/OBD |
| E | `screens/TripCostScreen.java`, `screens/TripScreen.java`, `screens/ObdScreen.java`, `screens/MusicScreen.java`; tela de Ajustes **somente após o B encerrar**, via aprovação Opus | `HomeScreen`, `ThemeSpec`, `TripCostModel` |
| F | NOVOS adaptadores `vehicle/command/VehicleFactsReadOnlyAdapter.java` (se houver contrato suficiente) e `screens/CommandStatusScreen.java`, testes; documentação técnica | `NwdTxGuard`, `RealModeGate`, `NwdTripQueryTransport`, `MainActivity`, `rom/` |
| G | `evidencias/` de testes e revisão; relatórios/propostas em pasta própria | arquivos de produção, `STATUS.md` e Git |
| H | arquivos em `android/app/src/androidTest/`/fixtures **novos**, ferramenta de captura *test-only* | `MyTripService` produção, DB real, `MainActivity` produção |
| Opus | `MainActivity.java`, navegação/rota, arquivos compartilhados quando agentes concluíram, `STATUS.md`, `SESSION_HANDOFF.md`, `TASKS.md`, docs/gates, Git | não delega alterações em arquivo crítico sem ownership |

Os arquivos listados são caminhos relativos a `android/app/src/main/java/br/os308/shell/` salvo testes/docs. Se arquivo já existir ou foi movido, verificar com `git ls-files` antes de criar duplicata.

## Modelo de delegação curto

Para cada agente passar EXATAMENTE: ID/arquivo `agentes/AGENTE_*.md`, `BASE_EXECUCAO` (SHA), SHA integração da onda, arquivos permitidos, entrada/saída da API, testes que deve rodar, esforço escolhido, critério de aceite e restrições. Nunca enviar o histórico inteiro da conversa a todos os agentes.

## Skills — usar de verdade, não apenas citar

1. `308os-session-recovery` (início e fim), `308os-agent-orchestration`, `308os-token-efficiency`, `308os-android-legacy` quando UI/API25; `308os-backup-validation` só para inventário não destrutivo se necessário.
2. RTK (`rtk test ...`) para outputs de testes; Graphify (`graphify query/affected`) para impacto; Superpowers para `writing-plans`, `test-driven-development`, `verification-before-completion` conforme disponível; Caveman/concisão onde exposto.
3. Sem RTK ou skills disponíveis: executar alternativa e registrar indisponibilidade. **Não instalar componentes globais ou serviços pagos automaticamente**.
4. `graphify label` não permitido: custo de LLM não justificado.

## Economia

- Inicialmente Haiku só para QA triagem; Sonnet baixo para B/F/H, médio para A/C/E, alto apenas D. Opus decide e integra, não implementa todos os módulos.
- Não copiar arquivos gigantes para contexto; usar `graphify`, `git diff`, `grep -n`, leitura parcial, testes focados. Relatórios de 150–300 palavras por marco, sem repetir 10k linhas de Gradle.
- Zero tasks redundantes; aproveita `TripStats`, `TripCostModel`, `TripCostChart`, `ThemeSpec`, `MyTrip` e harness já existente antes de duplicar.
- Registrar custo/tokens apenas quando métricas de fato disponíveis, nunca inventar percentuais.

## Decisão de integração

As alterações em `CLAUDE.md` para reflitir Opus/sem Codex **não são necessárias** se o roteamento atual já é Opus + Sonnet/Haiku, como constatado. Não substituir instruções persistentes aprovadas por outra que autorize comandos ao carro. Se quiser refletir a regra de G12 não bloqueador, criar uma ADR/nota de priorização sem apagar o histórico de risco.
