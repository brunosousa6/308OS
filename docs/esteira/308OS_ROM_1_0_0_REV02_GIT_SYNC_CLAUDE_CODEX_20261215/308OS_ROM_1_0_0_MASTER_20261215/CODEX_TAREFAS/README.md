# Fila de executores — Codex CLI com Claude integrador

Este diretorio contem **tarefas fechadas**, nao agentes soltos. Antes de executar qualquer TXX, Claude consulta `06_BACKLOG_EXECUTAVEL.csv`/`00_AUDITORIA_GITHUB_20261215.md` e compara `git rev-parse origin/main` com o HEAD auditado. Se o item ja passou em branch nova, **cancela o cartao**, registra `JA_EXISTE` com prova e nao usa token.

| Ordem | Cartao | Dono/paths principais | Modelo e esforço | Bloqueia / depende |
|---|---|---|---|---|
| 1 | T01 HEAD e preflight | leitura + docs/releases (Claude incorpora) | Luna low | Precondicao de todos |
| 2A | T03 Wheel Core | `android/app/.../keys/` | Sol medium | Contrato para T04 / T09 |
| 2B | T05 BlackBox Core | novo `android/app/.../diagnostics/` | Luna low → Sol low se preciso | Contrato para T06 |
| 3 | T02 ROM delta | `rom/`, `tests/test_rom100*` | Sol medium | Sem tocar patch 30B/base 0.9 |
| 4 | T04 Wheel AA bridge | `android/aaengine/`, AIDL, `projection/` | Sol medium | T03 + contrato revisto Claude |
| 5 | T06 BlackBox Hooks | `connections/`, leitores de `vehicle/` | Sol low | T05, sem conflito com T07/T08 |
| 6A | T07 SmartAudio | `audio/` e `media/` com fila | Sol low/medium | Undo/TX7 ja existem |
| 6B | T08 Trip integrada | `vehicle/` e CalibrationPanel | Sol medium | Sem `CAN TX`; não simultâneo com T06 em `vehicle/` |
| 7 | T09 UX delta | novas telas + navegacao | Sol low | Modelos Wheel/BlackBox/Trip estaveis |
| 8 | T10 QA delta | somente testes | Luna low → Sol low | Deps integradas |
| 9 | T11 Build/staging provas | doc/relatorios e execucao de suites offline | Luna low + Claude | SDK, APK, imagem orig/keys locais |
| 10 | T12 Campo/gates | roteiro, sem Codex offline no carro | Claude + usuario | hardware, consentimento, rollback |

**Paralelismo pratico:** T03 e T05 podem rodar lado a lado porque nao compartilham arquivos. T02 pode coexistir com T07 se `rom/` e `audio/` forem exclusivos. Nunca T04 com edicao simultanea do mesmo AIDL, T06 com T07 se mexer no mesmo audio/media, T08 com T06 no mesmo vehicle, nem T09 enquanto telas de origem mudam.

### Obrigacoes em TODOS os cartoes
1. **Nao recriar o que existe.** Consultar `rg --files`, `rg -n`, `git log -5 -- <caminho>` e auditoria. Se o escopo ja implementado, retornar provas sem escrever.
2. Modificar APENAS paths de ownership do cartao; parar e solicitar contrato se precisar alterar fora do escopo. Nunca sobrescrever worktree compartilhada.
3. Tests antes/depois, `git diff --check`; reportar arquivos, comandos, resultados de fato e pendencias. Nao commitar nem fazer push dentro do Codex; Claude revisa e integra.
4. NUNCA acessar `backups/`, `firmware/extracted`, keys/credenciais, dados do carro/cliente, firmware blob ou ADB em tarefas offline.
5. Manter all gates de campo = `NOT_RUN` enquanto nao houver veiculo; `CAN Trip A reset = RESET_CAN_PENDENTE`.

### Padrão de resposta Codex
`TXX | STATUS: implementado/parcial/ja_existe/bloqueado | ARQUIVOS: ... | TESTES: comando, rc, contagem | RISCOS: ... | PROXIMO: ...` (no maximo ~20 linhas, sem colar logs enormes).
