# Matriz de agentes, responsabilidades e esforco

**Maximo 3 agentes simultaneos**; o principal integra. Perfis abaixo sao perfis logicos, nao nomes garantidos do runtime. Cada despacho deve verificar se o Codex aceita subagentes e configuracao de modelo/esforco. Falta de suporte -> tarefas sequenciais, mesma rastreabilidade.

| Papel | Contrato | Tarefas | Tipo de modelo | Esforco inicial | Escalacao |
|---|---|---|---|---|---|
| M0 - principal | `agentes/M0_COORDENADOR.md` | todas/integracao | melhor modelo disponivel para coordenar | MEDIUM | HIGH somente em divergencia de arquitetura/seguranca |
| A0 - inventario e gates | `agentes/A0_ESTADO_E_GATES.md` | V4-00, V4-01, V4-10, V4-14 | economico | LOW | MEDIUM so para falha nao trivial |
| A1 - dados visuais | `agentes/A1_FIXTURES_VIAGEM.md` | V4-02 | intermediario | MEDIUM | HIGH se integridade de BD exigir |
| A2 - estados/surface simulados | `agentes/A2_FIXTURES_AA_RAISE_SOM.md` | V4-03 | intermediario | MEDIUM | HIGH somente por bug engine |
| A3 - instrumentacao e design QA | `agentes/A3_QA_VISUAL.md` | V4-04, V4-05 | intermediario | MEDIUM | HIGH se bug sistemico visual |
| A4 - backup legacy | `agentes/A4_BACKUP_LEGADO.md` | V4-06, V4-07 | intermediario ou melhor para concorrencia SQLite | HIGH (delimitado) | escalar somente com reproducoes |
| A5 - regressao funcional | `agentes/A5_REGRESSAO_FUNCIONAL.md` | V4-08, V4-09 | intermediario | MEDIUM | HIGH se falha de concorrencia |
| A6 - revisao independente | `agentes/A6_REVISAO_INDEPENDENTE.md` | V4-11 | modelo de revisao mais forte disponivel | HIGH (delimitado) | nenhum sem justificativa |
| A7 - release e visita | `agentes/A7_RELEASE_E_VISITA.md` | V4-12, V4-13 | intermediario | LOW/MEDIUM | MEDIUM se assinatura inconclusiva |

**Limite de tokens:** usar `rg` seletivo, `git diff --` por arquivo, classe de teste relacionada, e resumos `feito/alterado/testado/risco`. Nao pedir que todos agentes leiam STATUS inteiro. Evitar invocar modelo HIGH apenas para executar comandos, formatar docs ou criar CSV.

**Auditoria:** registrar por agente ID, delegacao, modelo solicitado, modelo efetivamente disponivel, esforco solicitado/observado, arquivos alterados, testes, limitacoes. Nao afirmar que a ferramenta trocou modelo quando o sistema nao oferece selecao.
