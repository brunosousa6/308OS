# Coordenação V4

## CAMPO

- Duas tentativas iniciais encerraram no pré-teste TCP. Após a confirmação do usuário, conexão efetiva às 17h58 de 2026-12-07. Confirmados `t3-k2001-nwd`, Android 7.1.1/API 25, firmware `K2001N_LTDZ_S212101.20230220.092923` e, no log NWD retido, MCU `V3.7-FF01-20220914-A02-CAN0000-00-00-DVD00000000-00`.
- APK instalado identificado pelo Package Manager como `br.os308.shell` 0.6.6-alpha vc27, HOME padrão. Seu SHA-1 `2ce25aa66fc2145596700af3415ce7bdebcd8e40` coincide com o APK vc27 arquivado no PC. Variante Eval ausente. Processos NWD CAN, Bluetooth GOC e `:aa` presentes. `canapp_debug` já reportava `1` antes dos diagnósticos.
- Coleta privada no PC durante a sessão, com 96 dumps periódicos permitidos pela guarda, de 18:00:07 a 18:08:04. Na vc27, o AA reportou tráfego de áudio e quatro xruns no contador amostrado, com vídeo a zero naquele intervalo. O CAN registrou mudança de cinto, sem série comparável ao painel. Às 18:00:08, a `MainActivity` falhou durante relaunch em `ContextImpl.createActivityContext`. O gerenciador de recursos tentou anexar o APK de um caminho anterior (`br.os308.shell-2`, ausente na leitura de confirmação), enquanto o Package Manager indicava `br.os308.shell-1`. O gatilho do relaunch e a reprodução seguem em aberto.
- OBD da vc27, perfil baseline, com logs deduplicados do processo estável. `tools/obd_goals.py --provenance campo` reprovou a conexão elegível de 432,3 s. Primeiro DATA em 23,2 s, maior intervalo de RPM de 79,2 s, cinco reinicializações e registros de `NO DATA`, perda de sincronização do prompt e `no_ecu`. Independência e repetibilidade ficaram inconclusivas, com uma conexão elegível das três exigidas.
- Banco legado vivo: `mytrips.db` 32.768 B, WAL 416.152 B e SHM 32.768 B no inventário. Diretório externo de backup ausente e `sha256sum` indisponível. Uma amostra sequencial somente leitura foi rejeitada. O SHA-1 do banco permaneceu estável e igual ao da cópia. O SHA-1 do WAL mudou entre o pré e o pós, embora a cópia coincidisse com o pré. A amostra fica privada para diagnóstico. Usuário autorizou instalação, mas o gate segue fechado e nenhuma atualização foi executada.
- Pendências físicas com o carro parado: interface, histórico, Trip A/B e Minha viagem, dados comparados no painel, modos AA, rádio/BT/EQ, ré, câmera e comandos no volante.

## DESENVOLVIMENTO

Base inicial `2cbad96`, igual à ponta publicada de `main` confirmada por `git ls-remote`. O [CI desse commit](https://github.com/brunosousa6/308OS/actions/runs/47912638208) concluiu com sucesso. A referência local de acompanhamento ainda apontava para `d942e7d` na abertura.

| Frente | Estado | Evidência e retomada |
|---|---|---|
| V4-00/01 Base e documentação | Inventário conferido | [V4-00](V4-00_INVENTARIO.md). STATUS, SESSION_HANDOFF, CHANGELOG e STATE_MATRIX sincronizados neste marco. |
| V4-02…05 Fixtures e visual | 20/20 verificadas no AVD | A3 preservou e integrou as fixtures A1/A2. Corrigiu painel vazio de Ajustes, cortes na Home e no AA dividido e mostrou a retenção em Viagem atual. 20 cenários, 3 variantes e 7 recapturas passaram. [Capturas](V4-04_CAPTURAS.md) e [revisão por cenário](V4-05_FIXES_UI.md). |
| V4-06/07 Primeira atualização | Ensaio offline concluído. Instalação bloqueada | A4 aprovou 25 verificações no AVD API25 e 53 testes dirigidos no PC. O PREPARE da vc27 Eval não contém `trip_*`. [Ensaio](V4-06_BACKUP_ENSAIO.md) e [gate por versão](V4-07_GATE_RUNBOOK.md). |
| V4-08…10 Regressão e testes | Segunda dupla em execução | A5 cobre CAN, combustível, AA/OBD/EQ e a falha de SQLite na primeira abertura reproduzida no API25. A0 acompanha os gates de integração. A base local tinha 594 testes Python, 2 skips e 193 verificações PowerShell sem falha. |
| V4-11 Revisão | Pendente | Enviar ao revisor independente após integrar e verificar as evidências. |
| V4-12 Release | vc30 preservada. vc31 reservada | As correções de produção passam a 0.8.1-alpha vc31. O APK dessa versão ainda depende de revisão, gates e empacotamento. |
| V4-13/14 Campo e handoff | Conexão e inventário confirmados, avaliação física parcial | Ver bloco CAMPO e as instruções vigentes no [runbook](../../RUNBOOK_CENTRAL.md). |

Duplas configuradas no Codex. A3, A4 e A5 com `gpt-6.2-sol`, esforço Medium. A0 com `gpt-6-luna`, esforço Low. Aplicados Superpowers, `308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency`, `308os-adb-diagnostics`, `308os-android-legacy` e `code-review-and-quality`. RTK executado com configuração de processo, Graphify consultado no grafo existente e os caminhos relevantes conferidos por `rg`. Caveman não estava exposto como skill. Logs e capturas ficam locais em `diagnostics/`.
