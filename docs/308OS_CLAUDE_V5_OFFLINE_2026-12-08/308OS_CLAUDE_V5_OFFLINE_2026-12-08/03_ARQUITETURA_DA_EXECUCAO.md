# Arquitetura de execução, agentes, modelos e economia

## Coordenador principal

- **Sonnet / esforço Medium como padrão**; reduza para Low em conferências simples. Não deixar o coordenador consumir créditos reexecutando tarefas de agentes.
- Controla `git status`, a fila de tarefas, integra changesets, decide gates e é o **único a commitar/push** depois de passar nos critérios. Nunca opera central nesta sessão.
- **Máximo de 2 subagentes simultâneos**, apesar de o `CLAUDE.md` histórico permitir até 3. A restrição atual é mais conservadora e prevalece.
- Escalonar para **Opus** apenas por problema crítico reproduzido que Sonnet não resolveu; limitar escopo, justificar e retornar rapidamente a Sonnet. Não iniciar múltiplos agentes caros em paralelo.

## Matriz operacional Claude Code

| Papel lógico | Agente existente | Modelo | Esforço inicial | Escalar quando |
|---|---|---|---|---|
| M0 coordenação | sessão principal | Sonnet | Medium | Somente divergência crítica |
| A0 estado / CI / testes | `test-runner` / `research-assistant` | Haiku | Low | Falha complexa -> Sonnet |
| A3 Android UI/segurança Eval | `android-developer` | Sonnet | Low | Medium para dependências e instrumentação |
| A4 banco legado / toolchain | `toolkit-developer` | Sonnet | Medium | High isolado para corrida comprovada |
| A5 logs / OBD / AA / relaunch | `log-analyzer` / `android-developer` | Haiku leitura; Sonnet fix | Low / Medium | Causa complexa reproduzida |
| A6 revisão independente | `code-reviewer` | Sonnet | Medium | Opus somente crítico não resolvido |
| A7 release/docs | `test-runner` / `research-assistant` | Haiku | Low | Sonnet se build/assinatura exigirem |

A codificação `model: haiku|sonnet` já existe nos agentes atuais. **Confira** se a versão do Claude Code permite configurar `effort` por agente/frontmatter; se não, solicite na invocação ou execute com esforço efetivamente suportado. Não afirmar configuração sem confirmação. Não sobrescrever `.claude/agents` automaticamente.

## Contrato mínimo de delegação

Cada despacho deve conter **ID, objetivo, contexto mínimo, propriedade dos arquivos, testes mínimos, restrições, aceite e retorno esperado**. Evite 100k de STATUS. Cada agente devolve no máximo 150–300 palavras mais caminho dos logs. Não enviar logcat inteiro a todos; não entregar a cada agente toda esta pasta.

**Regra de propriedade de arquivo:** apenas um escritor por arquivo. A6/code-reviewer é sempre somente leitura. A4 só `tools/legacy_*`, `tests/test_legacy_*`, documentação V4-13. A3 só `android/app/...` de interface, fixtures e testes UI; A5 começa read-only até autorização de paths não conflitantes. O coordenador integra e executa gates completos.

## Skills / ferramentas

- Localizar `.claude/skills/308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency`, `308os-android-legacy`, `308os-backup-validation`.
- RTK para reduzir ruído; Graphify `query/affected` se disponível, nunca processar árvore inteira para questão simples; Superpowers para TDD e revisão; Caveman para concisão quando exposto (caso contrário concisão manual).
- Não instalar ferramentas por hábito. Se faltar recurso, registrar a ausência; usar fallback padrão.
- Evitar múltiplos Gradle simultâneos (CPU, disco, cache), sobretudo com AVD.

## Regra de custo

Low para documentação, lint de mensagens e leitura. Medium para correções, instrumentação e integração. High só em problema difícil com evidência. Retornar SHA, teste, resultado, risco e próximo passo. **Não estimar tokens ou economia sem métrica real.**
