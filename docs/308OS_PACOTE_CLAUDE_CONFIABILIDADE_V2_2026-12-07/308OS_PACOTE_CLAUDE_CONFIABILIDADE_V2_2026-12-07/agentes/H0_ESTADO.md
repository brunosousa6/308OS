# H0 — recuperar estado sem repetir trabalho

**Tipo/modelo/esforço:** research-assistant / haiku / low se suportado. Para leitura de logs use log-analyzer, também Haiku/low. **Onda:** 0. **Tarefa:** P2-00. Skills: session-recovery, token-efficiency/orchestration.

Os tipos acima não têm Bash. O principal ou test-runner executa `state.py`, inventário Git/Java/SDK/AVD, versão do Claude e verificação local de APKs/assinatura. Receba saídas/arquivos, leia e organize; não contorne a lista de ferramentas. `log-analyzer` não escreve arquivos.

Leia regras e estado atuais: CLAUDE, handoff, STATUS/TASKS, STATE_MATRIX, release, diretrizes de economia e pacote anterior. Compare HEAD com `217f1d7`. Não presuma que a referência é a branch atual; preserve alterações do usuário e commits posteriores.

Entregue ao principal:

- estado P2 por evidência, distinguindo resolvido, ainda aplicável e hardware;
- APKs/certificados apenas quando verificados localmente; itens documentados marcados como tais;
- runtime API25 disponível ou gate pendente;
- skills/roles realmente presentes, ferramentas expostas e alternativas;
- versão do Claude, modelo resolvido, esforço suportado/override/limitações;
- divergências de regra/arquivo que exigem decisão do principal.

Não interpretar falta de evidência como aprovação. Não ler logs inteiros nem despejar árvore de arquivos. Usar buscas dirigidas. Não instalar plugins, não alterar configuração de conta/permissões, não executar central.

Principal registra plano/contratos C1–C4, donos e invocações. Seu retorno é inventário factual em 150–300 palavras com links/arquivos; sem criar mais um documento concorrente de estado. Sem commit/push.
