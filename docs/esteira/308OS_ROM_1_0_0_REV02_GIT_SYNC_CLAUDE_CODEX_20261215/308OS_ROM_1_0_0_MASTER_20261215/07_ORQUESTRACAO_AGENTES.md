# Orquestracao corrigida: Claude arquiteto + Codex CLI executores economicos

**Claude principal:** e o unico arquiteto/integrador/revisor. Usa Sonnet low/medium como padrao; Opus apenas em decisao de alto risco, analise de firmware/concorrencia ou bloqueio sem solucao barata. Pode invocar Codex CLI pelo terminal do VSCode/PowerShell e receber as alteracoes em worktrees separadas. **Autorizacao de uso do Codex concedida pelo proprietario.**

## Modelos recomendados (sujeitos ao CLI/autorizacoes locais)

| Trabalho | Executor | Modelo | Raciocinio |
|---|---|---|---|
| grep, auditoria, CSV, docs, snapshots de testes, pequenas correcões | Codex | `gpt-6-luna` | `low` |
| classe pequena previsivel com testes | Codex | `gpt-6-luna` se passar; fallback `gpt-6.2-sol` | `low` |
| feature em Java/Kotlin existente, wire de callbacks | Codex | `gpt-6.2-sol` | `low` |
| AIDL/AA, envolvimento de ROM builder, disputa de multiplos owners | Codex sob revisao Claude | `gpt-6.2-sol` | `medium` |
| incidente de boot/patch novo ou conflito arquitetural nao resolvido | Claude (Opus se justificavel) | Codex forte so excepcionalmente | `medium/high` apenas com justificativa |
| QA/relatorio isolado | Claude Haiku ou Codex Luna | mais barato disponivel | `low` |

**Regra de escalada:** so elevar depois de tentativa delimitada com falha reproduzivel, e comunicar objetivo/raciocinio/impacto. Nao usar Astra por padrao; nao mandar um agente reler o repo inteiro ou duplicar auditoria.

## Separacao de sete frentes existentes
- A Firmware: `rom/`, `tools/re/gocsdk/` SOMENTE via delta 0.9→1.0, nao segundo patcher.
- B Wheel: `android/app/.../keys/`, AIDL e AA sob janela exclusiva.
- C Audio: audio/ + `screens/audio/` e boot native, reuso da TX7 e Undo.
- D Trip/CAN: `vehicle/`/`screens/TripXrayScreen` (nao inventar TX reset).
- E BlackBox: `diagnostics/` e eventos tipados sem interferir em produtores ate integracao.
- F UX: `screens/`, `widget/`, testes AVD apos as APIs.
- G QA: `tests/`, `android/**/src/test`, `docs/releases/1.0.0/`.

**Nunca 2 executores editando a mesma classe** mesmo com worktrees; isolamento por path e por contrato. Codex pode compilar/testar na propria worktree. Codex NAO comita nem faz push/merge, salvo instrucao especifica de integrador; Claude aplica/revisa commits atomicos no repo.

### Handoff
Uma linha no `docs/releases/1.0.0/EXECUTION_LOG.csv` por rodada: tarefa, modelo, effort, branch, SHA inicial, arquivos, testes, commits e status. Sem dizer custo em reais ou tokens se nao houver medicao. Atualizar `SESSION_HANDOFF.md` e `STATUS.md` ao final de cada fase; preservar o historico.
