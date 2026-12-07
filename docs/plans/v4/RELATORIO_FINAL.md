# Coordenação V4 | Checkpoint parcial

| Frente | Estado | Evidência e retomada |
|---|---|---|
| V4-00/01 Base e documentação | Inventário conferido | [V4-00](V4-00_INVENTARIO.md). STATUS, SESSION_HANDOFF, CHANGELOG e STATE_MATRIX sincronizados neste marco. |
| V4-02…05 Fixtures e visual | Em implementação; 0/20 capturas aceitas | A1 e A2 entregam fixtures no androidTest de Eval. M0 integra o runner e coleta PNGs no AVD API25. |
| V4-06/07 Primeira atualização | Bloqueada | PREPARE_UPDATE vc27 não disponibiliza trip_*. A4 ensaia SQLite/WAL concorrente e revisa validação por versão. |
| V4-08…10 Regressão e testes | Python baseline passou, 594 testes, 2 skips | LLVM do NDK no PATH só do processo. Android e PowerShell locais em execução; CI da base verde em três jobs. |
| V4-11 Revisão | Pendente | Enviar ao revisor independente após integrar e verificar as evidências. |
| V4-12 Release | vc30 preservada | Versão, hashes e certificado de arquivos locais conferidos; nenhum artefato novo. |
| V4-13/14 Campo e handoff | Central fora da rodada; atualização bloqueada | Próximas medições físicas dependem de autorização e backup consistente; registrar roteiro antes da visita. |

Delegação configurada no Codex: A1 e A2 gpt-6.2-sol/medium; A4 gpt-6.2-astra/high para SQLite concorrente. Logs locais em `diagnostics/v4/`. Este checkpoint atende ao pedido de publicar o andamento ainda durante a execução.
