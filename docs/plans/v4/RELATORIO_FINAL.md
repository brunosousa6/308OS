# Coordenação V4

## CAMPO

- Duas tentativas iniciais encerraram no pré-teste TCP. Após a confirmação do usuário, conexão efetiva às 17h58 de 2026-12-07. Confirmados `t3-k2001-nwd`, Android 7.1.1/API 25, firmware `K2001N_LTDZ_S212101.20230220.092923` e, no log NWD retido, MCU `V3.7-FF01-20220914-A02-CAN0000-00-00-DVD00000000-00`.
- APK instalado identificado pelo Package Manager como `br.os308.shell` 0.6.6-alpha vc27, HOME padrão. Seu SHA-1 `2ce25aa66fc2145596700af3415ce7bdebcd8e40` coincide com o APK vc27 arquivado no PC. Variante Eval ausente. Processos NWD CAN, Bluetooth GOC e `:aa` presentes. `canapp_debug` já reportava `1` antes dos diagnósticos.
- Coleta privada no PC durante a sessão, com dumps periódicos permitidos pela guarda. Na vc27, o AA reportou tráfego de áudio e quatro xruns no contador amostrado, com vídeo a zero naquele intervalo. O OBD existente registrou `NO DATA`, perda de sincronização do prompt e `no_ecu`. O CAN registrou mudança de cinto, sem série comparável ao painel. Às 18:00:08, a `MainActivity` falhou durante relaunch em `ContextImpl.createActivityContext`. O gerenciador de recursos tentou anexar o APK de um caminho anterior (`br.os308.shell-2`, ausente na leitura de confirmação), enquanto o Package Manager indicava `br.os308.shell-1`. O gatilho do relaunch e a reprodução seguem em aberto. Esses logs dão evidência parcial de AA, CAN, áudio e OBD.
- Banco legado vivo: `mytrips.db` 32.768 B, WAL 416.152 B e SHM 32.768 B no inventário. Diretório externo de backup ausente e `sha256sum` indisponível. Uma amostra sequencial somente leitura foi rejeitada. O SHA-1 do banco permaneceu estável e igual ao da cópia. O SHA-1 do WAL mudou entre o pré e o pós, embora a cópia coincidisse com o pré. A amostra fica privada para diagnóstico. Usuário autorizou instalação, mas o gate segue fechado e nenhuma atualização foi executada.
- Pendências físicas com o carro parado: interface, histórico, Trip A/B e Minha viagem, dados comparados no painel, modos AA, rádio/BT/EQ, ré, câmera e comandos no volante.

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
| V4-13/14 Campo e handoff | Conexão e inventário confirmados, avaliação física parcial | Ver bloco CAMPO e as instruções vigentes no [runbook](../../RUNBOOK_CENTRAL.md). |

Primeira dupla A3/A4 configurada no Codex com `gpt-6.2-sol`, esforço Medium. Aplicados Superpowers, `308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency` e `308os-adb-diagnostics`. RTK executado com configuração de processo, Graphify consultado no grafo existente e os caminhos relevantes conferidos por `rg`. Caveman não estava exposto como skill. Logs e capturas ficam locais em `diagnostics/`.
