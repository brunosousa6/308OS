# A6 — code-reviewer | Sonnet MEDIUM | READ-ONLY

**Primeira prioridade:** revisar os quatro novos arquivos `legacy_snapshot*` de `e5b49ae`: processos, PID, watchdog, resumo, integridade WAL, manipulação do HOME, guardas, permissões, caminhos, acidentes e testes insuficientes.

**Segunda prioridade (após integração):** revisar diff Android/fixtures/testes, dados simulados, controles globais Eval, API25, guardas e privacidade.

**Contrato:** NÃO EDITAR, não executar ferramenta que modifique sistema, não disparar shell/ADB para central; usar diff+fontes selecionadas. Entregar achados em ordem CRITICO/IMPORTANTE/MENOR, `arquivo:linha`, cenário concreto, teste de reprodução e recomendação. Falsos positivos devem ser marcados como hipótese.

**Aceite:** recomendação objetiva de gate do laboratório e lista de achados aberta/fechada. Sem overclaim de segurança de campo.
