# Ondas sequenciais para conclusão V5 — offline

## Onda 0 — Recuperação e estado (M0, ajuda A0 quando necessário)

- Confira HEAD real/dirty worktree e últimos commits, sem `reset --hard`, force-pull nem merge cego.
- Confirme a versão do fonte, CI mais recente e a existência dos arquivos locais privados que possam servir de evidência. **Se o repositório estiver offline da Internet, continue com a árvore local e anote divergência, sem travar.**
- Atualize fila V5 apenas com deltas que sejam novos. Reporte resultados já certificados sem repetir AVD 20/20.

## Onda 1 — Dois agentes paralelos: A6 + A3

- **A6 (read-only):** revisão adversarial do WIP V4-13: `legacy_snapshot.sh`, verificador, testes e laboratório. Resultado é lista concreta de achados, não execução em carro.
- **A3 (escritor Android):** corrigir de forma mínima as duas falhas P0 da Eval (fonte por métrica; Rápidas globais). Criar testes dirigidos. Não alterar launcher's HOME por engano.
- M0 integra os resultados e prepara a fila; não compila suíte completa durante a revisão.

**Gate para a onda 2:** A6 entregou severidades e A3 provou as duas correções em testes locais ou documentou bloqueio específico.

## Onda 2 — Dois agentes paralelos: A4 + A5 (A5 inicialmente somente leitura)

- **A4:** corrigir riscos do snapshot com base em A6, ampliar Linux/WSL e negativos, instrumentar escritor sintético no AVD API25 e investigar ANR/watchdog de HOME. Avaliar compatibilidade real Android `/system/bin/sh` e guarda só com leitura de código. Nenhuma instalação/cópia no carro.
- **A5:** análise seletiva de logs da última visita, se existirem localmente; relatório de hipóteses OBD, relaunch/run-as e concorrência AA. TDD reproduzível no AVD se houver forma offline. Não alterar arquivo em uso por A3.

**Gate para a onda 3:** laboratórios A4 passaram sem falsos positivos, AVD foi tentado ou documentado com erro não contornável; A5 separou problemas comprovados das hipóteses.

## Onda 3 — Fechamento UI e revisão de integração

- A3 corrige borda vazia em Ajustes e barras de sistema no popup e captura **somente** cenários afetados. Verifica responsividade 1024×600 @160 dpi e modo noturno.
- A5 implementa **somente** correções confirmadas, em arquivos distintos, com testes de regressão. Questões de carro sem reprodução ficam na fila física, não contam como bug corrigido.
- A4 conclui o documento técnico de snapshot com bloqueios futuros; se houver limitação de guardas ou hardware, registrar e manter PENDENTE.

## Onda 4 — Gates completos, revisão independente e release (serial)

1. A0/test-runner executa gates Python e PowerShell com logs compactos.
2. Coordenador executa Gradle JVM + lint + dois APKs debug **uma vez** após integração final.
3. A6 revisa diff total, não só V4-13. Quaisquer correções voltam aos testes afetados.
4. A7 prepara release candidato offline, com versionCode coerente, SHA-256, assinatura, marca, ABI, package ID, git SHA e roteiro de futura visita.
5. M0 atualiza os documentos principais, confere Git e só então commit/push. CI no HEAD final após push; se falhar, corrigir e repetir.

## Onda 5 — Handoff concluído

- O candidato pode ficar **PRONTO PARA TESTE FUTURO** em PC/AVD.
- A instalação definitiva do launcher pode ficar **BLOQUEADA** até snapshot legado e autorização futura; isso não invalida os fechamentos offline.
- Concluir relatório final com matriz de provas e lacunas e instrução de reabertura quando o carro estiver disponível.

**Proibido:** tratar *construir um novo pacote de planejamento* como tarefa da onda. Este pacote já é o plano; execute.
