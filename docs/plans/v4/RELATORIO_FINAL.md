# Coordenação V4

## CAMPO

- Acesso somente leitura autorizado. Duas tentativas com `scripts/01_connect.ps1` encerraram no pré-teste TCP com a porta ADB inacessível. O PC só tinha rota padrão pela rede local, sem rota específica para a rede da central. Os registros permanecem nas sessões locais privadas.
- Último registro físico é 0.6.6-alpha vc27. Dispositivo, firmware, MCU, HOME, serviços, Android Auto, OBD, CAN, áudio, interface e viagens aguardam leitura direta. Não houve captura contínua nem intervenção no aparelho.
- Backup de viagens da vc27 ainda sem comprovação física. Instalação da vc30 bloqueada. O backup de partições anterior não substitui o snapshot de viagens.

## DESENVOLVIMENTO

Base inicial `2cbad96`, igual à ponta publicada de `main` confirmada por `git ls-remote`. O [CI desse commit](https://github.com/brunosousa6/308OS/actions/runs/47912638208) concluiu com sucesso. A referência local de acompanhamento ainda apontava para `d942e7d` na abertura.

| Frente | Estado | Evidência e retomada |
|---|---|---|
| V4-00/01 Base e documentação | Inventário conferido | [V4-00](V4-00_INVENTARIO.md). STATUS, SESSION_HANDOFF, CHANGELOG e STATE_MATRIX sincronizados neste marco. |
| V4-02…05 Fixtures e visual | Em integração | Fixtures A1/A2 preservadas em `2cbad96`. A3 integra e verifica no AVD API25. |
| V4-06/07 Primeira atualização | Bloqueada | PREPARE_UPDATE vc27 não disponibiliza trip_*. A4 ensaia SQLite/WAL concorrente e revisa validação por versão. |
| V4-08…10 Regressão e testes | Python baseline passou, 594 testes, 2 skips | LLVM do NDK no PATH só do processo. Android e PowerShell locais em execução; CI da base verde em três jobs. |
| V4-11 Revisão | Pendente | Enviar ao revisor independente após integrar e verificar as evidências. |
| V4-12 Release | vc30 preservada | Versão, hashes e certificado de arquivos locais conferidos; nenhum artefato novo. |
| V4-13/14 Campo e handoff | Campo bloqueado pela conexão | Ver bloco CAMPO e as instruções vigentes no [runbook](../../RUNBOOK_CENTRAL.md). |

Primeira dupla A3/A4 configurada no Codex com `gpt-6.2-sol`, esforço Medium. Aplicados Superpowers, `308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency` e `308os-adb-diagnostics`. RTK executado com configuração de processo, Graphify consultado no grafo existente e os caminhos relevantes conferidos por `rg`. Caveman não estava exposto como skill. Logs e capturas ficam locais em `diagnostics/`.
