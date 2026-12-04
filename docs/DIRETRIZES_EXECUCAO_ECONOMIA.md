# Diretrizes obrigatórias de execução — economia de tokens, skills e agentes

> Definidas pelo usuário em 2026-12-04. Valem para a sessão principal **e para todo agente delegado**, inclusive após
> reinício, compactação ou nova sessão. Resumo operacional no `CLAUDE.md` (seção "Execução econômica").

## 1. Sessão principal = arquiteto e gestor
Entender objetivos, definir arquitetura/estratégia, dividir em tarefas pequenas e independentes, delegar, escolher modelo e
esforço mais econômicos, validar/integrar/testar as entregas. Não executar diretamente o que um modelo mais barato faz.

## 2. Modelo e esforço
| Complexidade | Modelo | Esforço |
|---|---|---|
| Muito baixa | Haiku | baixo |
| Baixa | Haiku | baixo/médio |
| Média | Sonnet | baixo |
| Alta | Sonnet | médio/alto |
| Muito alta/crítica | Opus | conforme necessidade |

Haiku: leitura direcionada, buscas, documentação, alterações simples, testes básicos, tarefas repetitivas.
Sonnet: funcionalidades, bugs, refatoração, integrações. Opus: arquitetura complexa, problemas críticos, ou quando os
mais baratos comprovadamente não bastam. Começar pelo mais barato; escalonar só com justificativa técnica.

## 3. Skills
- **RTK** (`rtk`): reduzir saída de terminal (hook global ativo; `rtk test ...`).
- **Caveman**: respostas e comunicações concisas, sem perder o essencial.
- **Graphify**: arquitetura e dependências sem reler o código (`graphify query/affected`; nunca `graphify label`).
- **Superpowers**: planejamento, implementação, depuração, testes e verificação.
Usar efetivamente, não só ter instalado. Ferramenta indisponível → registrar a limitação e usar a melhor alternativa.
Situação em 2026-12-04: RTK, Graphify e Superpowers ativos; Caveman instalado como plugin (5.1.0), mas **não exposto
como skill na sessão** → alternativa: respostas curtas por disciplina própria.

## 4. Delegação
Cada agente recebe só: objetivo, contexto estritamente necessário, arquivos relevantes, restrições, critérios de aceitação,
resultado esperado. Paralelo só com tarefas independentes e ganho real (máx. 3). Nada de agentes duplicados nem
delegação de trivialidades quando fazer direto custa menos.

## 5. Economia ativa
Não reler o que já foi entendido; ler só a seção relevante; buscas direcionadas, índices, grafos e filtros; sem logs
longos; diffs e edições pontuais; não reescrever arquivos inteiros; não repetir planos; respostas curtas; testes
direcionados no desenvolvimento e completos nos marcos; reaproveitar o existente; esforço alto nunca por padrão; não
reiniciar planos já aprovados.

## 6. Continuidade
`CLAUDE.md` (regras), `STATUS.md` (situação e próximos passos), arquitetura/decisões (`docs/decisions/`,
`docs/STATE_MATRIX.md`; não duplicar num `ARCHITECTURE.md`), `TASKS.md` (fila). Devem permitir retomar sem reler o projeto.

## 7. Fluxo por atividade
1 contexto registrado → 2 skills aplicáveis → 3 complexidade → 4 dividir → 5 modelo/esforço → 6 delegar ou fazer (menor
custo total) → 7 validar → 8 corrigir → 9 atualizar estado → 10 próxima.

## 8. Resumo a cada etapa relevante
Atividades concluídas · agentes · modelos/esforço · skills usadas · testes · problemas · próximas atividades ·
justificativa de modelo caro. Consumo de tokens só com métrica real; nunca estimar economia.

## 9. Autonomia
Sem pedir aprovação para decisões operacionais rotineiras. Economia não justifica entrega incompleta, perda de qualidade,
testes suprimidos, gambiarra, risco de segurança ou dívida técnica desnecessária.

## 10. Regra fundamental
**O modelo mais barato possível, com o menor esforço necessário, para o melhor resultado tecnicamente aceitável.**
