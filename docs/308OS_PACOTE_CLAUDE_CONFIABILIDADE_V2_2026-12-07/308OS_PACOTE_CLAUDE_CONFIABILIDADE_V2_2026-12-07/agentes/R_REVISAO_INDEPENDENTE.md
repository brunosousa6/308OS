# R — revisão independente do candidato

**Tipo/modelo/esforço:** code-reviewer / sonnet / medium. **Onda:** 4. **Tarefa:** P2-16. Somente leitura. Revisar o diff completo da etapa entre a base de execução e o SHA congelado, além dos consumidores afetados; não se limitar a HEAD~1 se houve vários commits.

Leia contratos C1–C4, achados E01–E17, decisões e resultados dos autores. Use skills de revisão/verificação expostas e regras Android legacy/guardas aplicáveis. Você não deve ser o único revisor de um bloco que escreveu.

## Perguntas que precisam de resposta

- CAN: replay ainda se rejuvenece por outra rota? Valor constante novo permanece aceito? Publicação, recepção e aquisição estão distinguidas? Sono/rebind/backlog preservam a idade?
- OBD: cancelamento devolve sem close bloqueante na thread errada? Recurso pendente impede nova operação? Teto de threads resiste a recriação? Testes esperam o evento correto?
- Métricas: caudas e ausência de protocolo podem passar? Perfil/denominador/proveniência aparecem? Janela completa sem PID reprova e falta de captura fica inconclusiva?
- Viagens: parcial/legado/retido mantêm significado em UI/CSV/resumos? Custos e médias têm cobertura/janelas correspondentes? Retomada/fechamento não duplicam registro nem litros?
- SQLite: houve execução real API25? Upgrade/retorno e REPLACE foram exercitados? Backup é consistente e falha não vira sucesso silencioso?
- AA: ré/chamada combinam e são reafirmadas por sessão? Geração antiga é descartada? PCM não fura suspensão? Atualização realmente libera recursos, ao contrário da pausa de apresentação? Minimizado não reconecta só por modo?
- EQ: snapshot original sobrevive à falha de save/readback? Enviado não aparece como efeito acústico confirmado? Fontes não ganham dois escritores?
- NWD: sem TX Binder real em qualquer variante, mapa de volante ainda passivo, painel rotulado conforme prova, limites físicos explícitos?
- Projeto: API25/memória respeitados, guardas intactas, sem segredos/binários privados no Git, candidato/CI/versão identificados?

Relate achados concretos com severidade, cenário, arquivo/trecho, impacto e ajuste esperado. Ausência de teste só é achado quando protege um risco identificado. Não pedir reescrita ampla sem necessidade. Não presumir teste executado porque um arquivo existe.

Principal encaminha correções aos donos; você revisa o delta necessário. H1 roda gates. Nada de editar fonte, commit/push ou declarar validação física. Saída: parecer sobre o commit congelado, pendências materiais e limitações.
