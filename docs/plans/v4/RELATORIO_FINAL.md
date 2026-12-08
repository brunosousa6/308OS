# Coordenação V4

Encerramento seguro solicitado pelo usuário em 2026-12-07. A coleta e o transporte ADB foram encerrados no PC. O AVD local foi desligado após os testes. O candidato vc31 permanece pendente de revisão, gates completos e empacotamento para homologação.

## V5 OFFLINE · 2026-12-08 (sem central)

Sessão sem acesso ao carro. Relatório completo em [V5_RELATORIO_FINAL.md](V5_RELATORIO_FINAL.md).

- **Candidato:** Eval e Launcher 0.8.2-alpha vc32 (`4ba07e4`), arquivados fora do Git e NÃO instalados.
- **Correções:**
  - Home Eval com rótulo por métrica e Rápidas globais bloqueadas na Eval;
  - moldura vazia corrigida;
  - popup sem barras do sistema;
  - snapshot SIGSTOP revisado pelo A6 e corrigido.
- **Ensaios do snapshot:** PC/WSL e AVD API25 com escritor sintético. **No campo continua NÃO AUTORIZADO.**
- **Achado offline:** depois de uma reinstalação ficou um processo órfão duplicado, que explica o relaunch com caminho antigo ([A5](../../reviews/V5_A5_LOGS_DIAGNOSTICO.md)).
- **Roteiro:** [VISITA_0.8.2_V5](../../testing/VISITA_0.8.2_V5.md), não executado.

## CAMPO 2 · vc31 Eval instalada em paralelo (2026-12-07 18:30–18:45, sessão Claude Code)

- Conexão `10.170.112.34:5555` por `scripts/01_connect.ps1`: `t3-k2001-nwd`, API 25, root. Estado prévio: `br.os308.shell` 0.6.6-alpha vc27 HOME (pid 7526), Eval ausente, /data 17 GB livres, 1,1 GB RAM livre. CI de `c552005` verde (run 47922358892).
- **Instalado com autorização do usuário:** `backups/apk/31_eval_bfcb16763b7c.apk` = `br.os308.shell.eval` 0.8.1-alpha vc31 (build `assembleEvalDebug` ARM de `c552005`, sem `-Pemu`), SHA-256 `bfcb16763b7cbab5e58fdd7ca3ef8d97a3aacf38ac8032d739cb31d1c3ae6a13`, só `armeabi-v7a`, 0 categorias HOME, sem `sharedUserId`, assinante `7b38b249…b681` (o mesmo da vc27). Comando: `adb install` (sem `-r/-d/-g`). Retorno: `adb uninstall br.os308.shell.eval` (só o Eval).
- **Pós-instalação (confirmado):** HOME continua `br.os308.shell/.MainActivity`; pid da vc27 inalterado (7526) durante todo o teste; nenhum crash no buffer `crash`; Eval com PSS de 20 a 32 MB; abertura a frio em 1219 ms. Sem celular no USB durante o teste (apenas o `VehiConn` interno), já que o motor AA do Eval tem autoconexão própria.
- **Separação de dados (confirmado):** o Histórico do Eval está vazio, porque usa banco próprio. Sem `WRITE_EXTERNAL_STORAGE`, o Eval não grava em `/sdcard/308os`. Banco, tema e preferências da vc27 não foram acessados.

| Funcionalidade (vc31 Eval) | Resultado | Fonte do dado |
|---|---|---|
| Splash, Home 1024×600 | OK, legível | — |
| Faixa de simulação | OK, "SIMULAÇÃO" no topo e por cartão em Carro | — |
| Carro › Painel | OK, cada cartão rotulado | velocidade, rpm e temperaturas SIMULADAS; consumo médio, autonomia (40 km) e percurso (90 km) **lidos do carro original** (Raise/NWD, "provável") |
| Viagens › Atual / Histórico | OK; não inicia viagem a partir do simulador; histórico vazio | — |
| Bloqueio em condução | OK: Ajustes recusado enquanto o simulador "anda" acima de 8 km/h; Rápidas acessível | simulado |
| Ajustes › Aparência, Dia/Noite | OK, tema Dia legível | — |
| Editor de tema, preset Âmbar → Aplicar → Restaurar | OK, sem falha | — |
| Mídia na Home | Mostra faixa real em reprodução no sistema | **real** (sessão de mídia do sistema) |
| AA / OBD / áudio / rádio | **Não testados** no Eval: OBD em uso pela vc27 (RFCOMM), AA com autoconexão concorrente; Rápidas e Som mexem em estado global | — |

**Achados para correção (A3/A5):**
1. A Home do Eval mistura valores reais (autonomia 40 km, mídia) e simulados (velocidade) sem rótulo por valor. Só existe o selo geral "Simulação". Em Carro, cada cartão é rotulado.
2. Ajustes › Aparência mostra um cartão vazio e fino à direita, em 518–1010 × 147–175 px.
3. O popup Opções faz a barra do sistema (navegação e status) aparecer por cima da barra superior do app.
4. Rápidas expõe Wi-Fi, Bluetooth, volume e brilho, que são estado global, também no Eval. Desligar o Wi-Fi ali derruba o ADB da central.
5. `run-as br.os308.shell` falha com "corrupt installation", mesmo com a vc27 DEBUGGABLE. Possível ligação com o crash de relaunch por caminho antigo do APK. Também impede a cópia de dados via `run-as`.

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
| V4-08…10 Regressão e testes | Dirigidos aprovados. Gate integral incompleto | 540 testes JVM e 54 Python passaram. No AVD API25, o mesmo runner reproduziu a falha SQLite na vc30 e comprovou criação, migração do esquema vc27 e reabertura com a vc31 corrigida. O gate PowerShell da integração foi interrompido antes do resumo. [CAN e viagens](V4-08_CAN_VIAGEM.md), [AA/OBD/EQ](V4-09_AA_OBD_EQ.md) e [gates](V4-10_GATES.md). |
| V4-11 Revisão | Pendente | A6 não foi iniciado antes da parada solicitada. |
| V4-12 Release | vc30 preservada. Código vc31 integrado | O Eval vc31 usado no AVD é um APK de laboratório. A7 não foi iniciado. Restam revisão, gates completos, build rastreável, assinatura e hashes do candidato de homologação. |
| V4-13/14 Campo e handoff | Conexão e inventário confirmados, avaliação física parcial | Ver bloco CAMPO e as instruções vigentes no [runbook](../../RUNBOOK_CENTRAL.md). |

Duplas configuradas no Codex. A3, A4 e A5 com `gpt-6.2-sol`, esforço Medium. A0 com `gpt-6-luna`, esforço Low. Aplicados Superpowers, `308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency`, `308os-adb-diagnostics`, `308os-android-legacy` e `code-review-and-quality`. RTK executado com configuração de processo, Graphify consultado no grafo existente e os caminhos relevantes conferidos por `rg`. Caveman não estava exposto como skill. Logs e capturas ficam locais em `diagnostics/`.

O [CI de `c7e0179`](https://github.com/brunosousa6/308OS/actions/runs/47918882695) concluiu com sucesso. O [CI de `3a4e78a`](https://github.com/brunosousa6/308OS/actions/runs/47921464907) ainda estava em execução na última consulta antes do commit de encerramento.
