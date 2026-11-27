---
name: 308os-agent-orchestration
description: Roteamento de tarefas do 308 OS entre scripts, Haiku, Sonnet e Opus, com contratos de delegação e retorno. Use ao planejar ou delegar qualquer tarefa do backlog.
---

# Orquestração de agentes — 308 OS

1. **Nível 0 primeiro:** se um script resolve (checksum, inventário, parsing, testes), rode o script. Ver tabela abaixo.
2. Classifique a tarefa no menor nível capaz:
   - Haiku → `research-assistant`, `log-analyzer`, `test-runner` (procedimentos conhecidos, triagem, docs)
   - Sonnet → `firmware-engineer`, `android-developer`, `reverse-engineer`, `toolkit-developer`, `code-reviewer`
   - Opus (sessão principal) → arquitetura, compatibilidade de firmware, segurança, conflitos. Não criar outro Opus para repetir.
3. Delegue com o contrato abaixo; no máximo 3 subagentes simultâneos, em módulos/arquivos distintos.
4. Não delegue comando trivial; agrupe tarefas pequenas. Após 2 falhas, reavalie e escale.
5. Registre no TASKS.md (coluna Executor) e decisões em docs/decisions/.

| Tarefa determinística | Script |
|---|---|
| testes | `rtk test python -m unittest discover -s tests`, `pwsh tests/test_scripts.ps1`, `gradlew testEvalDebugUnitTest` |
| ambiente | `pwsh tools/setup_environment.ps1` |
| diagnóstico simulado | `pwsh scripts/run_diagnostics.ps1 -Simulate` |
| verificação de backup | `pwsh scripts/08_verify_backups.ps1 -BackupDir <d>` |
| APK / NWD | `python -m toolkit apk <apk>` · `python -m toolkit nwd-re <dir> --jadx` |
| firmware | `python -m toolkit fw identify/extract/compare ...` |
| impacto de mudança | `graphify affected "<símbolo>"` (após `graphify update . --no-cluster`) |
| estado da sessão | `python .claude/skills/308os-session-recovery/state.py` |

## Contrato de delegação
```yaml
id: TASK-000
objetivo: resultado verificável
modelo: haiku | sonnet | opus
contexto_minimo: fatos estritamente necessários
arquivos: []
restricoes: [fase offline, sem ADB na central, somente leitura no veículo]
criterios_aceitacao: []
entregaveis: []
```
O retorno segue o bloco YAML definido em cada agente (`.claude/agents/*.md`).
