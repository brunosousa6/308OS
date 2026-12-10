# Matriz única de estado — 308 OS

> **Fonte única** do estado das funcionalidades (diretriz §4, [DIRETRIZES_ESTEIRA.md](DIRETRIZES_ESTEIRA.md)). STATUS, TASKS, ROADMAP e
> SESSION_HANDOFF **apontam para cá** e não repetem estados. Atualizar a linha ao mudar o estado, com a evidência.
> Revisada em 2026-12-04 a partir do Diário do STATUS (2026-11-27 → 2026-12-04) e do SESSION_HANDOFF.

**Estados:** ⚪ Não iniciado · 🔵 Em desenvolvimento · 🟣 Implementado · 🟡 Testado em simulação · 🟢 Validado em hardware · 🔴 Bloqueado

**Versão na central:** launcher `0119636c…9a68` (2026-11-30) + OBD/rádio validados em 2026-12-01. **APK pronto, não instalado:** launcher 0.2.0 `10def7a411ae…02ba` (2026-12-04; mesmo código do `5A8626E8…F053`) — substitui todos os intermediários.

**Veículo de referência (2026-12-04, documento oficial):** Peugeot 308 Active 2015 · T7/T71 · PF2 · EC5 Flex 1587 cm³ · AEE2004.ev (alta confiança; T9 descartado). ECU ME7.4.9 (ME749_EC5) provável; BSI04EV2 candidata. Perfil: `peugeot_308_t71_ec5_flex_br_2015`. Roteiro físico: `docs/testing/VALIDACAO_FISICA_T71.md`.

## ROM 0.4 AUDITORIA (2026-12-09)
| Frente | Estado | Evidência |
|---|---|---|
| Imagem 0.4 conservador (vc23) | 🔴 REPROVADO_OFFLINE | [Auditoria](reviews/ROM_AUDIT_REAL_2026-12-09.md) |
| Injetor/verificador P0 + O-02/03/04 (conteúdo SHA-256, APK medido, props estritas) | 🟡 testado em ext4 de teste e no 2 GB real (content=OK; controle negativo exit 6) |
| OBD dono único fail-closed (O-08) / Raise em observação (O-07) | 🟡 PASSOU_OFFLINE (JVM 1484/0, AVD API 25 Enforcing); NÃO_TESTADO_CARRO |
| App vc34 0.8.4-alpha (pacote com rollback vc33) | ⚪ superado pela vc35 · [Pacote](field/PACOTE_APP_VC34.md) |
| App 0.10.0-alpha vc36 + ROM 0.6-integrado (`e45fd9c1…`) | 🟣 candidata gerada 2026-12-10, NÃO autorizada para flash (G11 reconexão pendente, G12 bloqueado, G13 sem autorização); consulta Raise inalcançável (BUILD_ALLOWS_REAL=false, nada chama requestTrio) | [Entrega](../ENTREGA_ROM_06/RESUMO_EXECUTIVO.md) |
| App 0.9.0-alpha vc35 + ROM 0.5-integrado (`95571a49…`) | 🟣 candidata gerada 2026-12-10, NÃO autorizada para flash (G13 pendente, G14 bloqueado) · [Entrega](../ENTREGA_ROM_05/RESUMO_EXECUTIVO.md) |
| Instalação de system.img por pacote assinado no recovery NWD | 🟢 PASSOU_CAMPO em 2026-12-09 (com Android funcionando) | [Procedimento](firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md) |
| Recuperação sem Android (bootloop) e pacote de restauração | 🔴 NÃO COMPROVADOS: bloqueiam novo flash sem decisão do proprietário | [Prontidão](recovery/RECOVERY_READINESS.md) |
| Imagem 0.4-minimo vc33 (`4d3c356a…`) | 🟢 **INSTALADA na central em 2026-12-09**; boot normal, HOME = 308 OS | [Auditoria](reviews/ROM_AUDIT_REAL_2026-12-09.md) |

## CAMPO SOM + BORDO (2026-12-08) · vc33 instalado
| Frente | Estado | Evidência |
|---|---|---|
| Instalação Eval/Launcher vc33 (HOME) | 🟢 PASSOU_CAMPO | [Campo](field/AUDIO_BORDO_2026-12-08.md) |
| Processo duplicado vc27 / viagens em dobro | 🔴 confirmado em campo; órfão encerrado; correção de código pendente | idem |
| Velocidade CAN × OBD em movimento | 🟢 PASSOU_CAMPO | idem |
| RPM/temperatura OBD | 🟡 PASSOU_COM_RESTRIÇÃO (cobertura baixa) | idem |
| Estabilidade ELM327 | 🔴 FALHOU (~38% DATA, intervalo de 79 s) | idem |
| Viagem retomada/gravando | 🟡 PASSOU_COM_RESTRIÇÃO | idem |
| AA áudio | 🟡 técnico OK, A/B NÃO_TESTADO | idem |
| FM / BT / player local / EQ NWD | ⚪ NÃO_TESTADO | idem |

## FRONTEND OFFLINE (2026-12-08) · sem versão nova
| Frente | Estado | Evidência |
|---|---|---|
| Geometria 1024×600 (32 casos) | 🟣 PASSOU_AVD: 0 alvos <48 dp, 0 cortes, 0 ícones sem rótulo | [Resultados](ui/offline-2026-12/RESULTADOS.md) |
| Rotas, Back e ré nos painéis | 🟣 PASSOU_AVD (25/25) | [Rotas](ui/offline-2026-12/ROTAS.md) |
| Contraste dia (`text_dim` 4,28:1) | 🟡 decisão do usuário | [Regressões](ui/offline-2026-12/REGRESSOES.md) |
| Campo | 🔴 NÃO TESTADO | — |

## V6 ESTEIRA OFFLINE (2026-12-08) · 0.8.3-alpha vc33

| Frente | Estado | Evidência |
|---|---|---|
| Candidato local vc33 | 🟣 CANDIDATO_APK_LOCAL, NÃO instalado | [V6_GATES.json](plans/v6/V6_GATES.json) |
| U1 proveniência AA/Dividido | 🟣 PASSOU_AVD; campo pendente | [Capturas V6](plans/v6/V6_UI_CAPTURAS.md) |
| C2 sentinela 0x1999 / teto FD | 🟣 PASSOU_OFFLINE (defeito de código corrigido) | [Provas JVM](plans/v6/V6_PROVAS_JVM.md) |
| B1 restauração DDL vc27 / B3 verificador | 🟣 PASSOU_AVD / PASSOU_OFFLINE; 🔴 campo bloqueado | [Backup V6](plans/v6/V6_BKP_RESULTADO.md) |
| C3 ajustes CAN | 🔴 BLOQUEADO_DECISAO | [Catálogo](plans/v6/V6_CAN_CATALOGO_AJUSTES.md) |
| OBD / som / volante | 🟣 provas negativas offline; 🔴 campo | [Relatório V6](plans/v6/V6_RELATORIO_FINAL.md) |

## V5 OFFLINE (2026-12-08) · 0.8.2-alpha vc32

| Frente | Estado | Evidência |
|---|---|---|
| Candidato local | 🟣 vc32 eval+launcher arquivados, mesmo assinante, NÃO instalado | [Relatório V5](plans/v4/V5_RELATORIO_FINAL.md) |
| Home Eval proveniência / Rápidas | 🟣 offline + AVD; pendente de campo. AA/Dividido sem fonte Raise ao vivo (vc33) | [Capturas V5](plans/v4/V5_UI_CAPTURAS.md) |
| Snapshot legado SIGSTOP | 🟡 LAB-APROVADO PC/WSL + AVD API25; 🔴 campo não autorizado | [Diagnóstico](plans/v4/V5_BACKUP_DIAGNOSTICO.md), [A6](reviews/V5_A6_SNAPSHOT_REVIEW.md) |
| run-as / relaunch | 🟡 causa provável: processo órfão duplicado após reinstalação | [A5](reviews/V5_A5_LOGS_DIAGNOSTICO.md) |
| OBD / AA / CAN×painel | 🟡 baseline vc27 só; sem teste com Eval | [Roteiro V5](testing/VISITA_0.8.2_V5.md) |

## V4 (2026-12-07) · 0.8.1-alpha vc31

| Frente | Estado | Evidência |
|---|---|---|
| Candidata local | vc30 arquivada. Empacotamento vc31 pendente | [Inventário V4](plans/v4/V4-00_INVENTARIO.md) e [relatório V4](plans/v4/RELATORIO_FINAL.md) |
| Visual API25 | 🟡 20/20 casos concluídos com Eval sintético | [Documentação V4](plans/v4/V4-01_DOCS.md); sem validação em hardware |
| Backup legado da vc27 | 🔴 bloqueado. WAL físico mudou durante a coleta | [A4](plans/v4/V4-06_BACKUP_ENSAIO.md) e [gate por versão](plans/v4/V4-07_GATE_RUNBOOK.md) |
| Campo | Diagnóstico parcial no APK instalado vc27 | [Relatório V4](plans/v4/RELATORIO_FINAL.md) |
| Regressão geral | Testes dirigidos concluídos. Gates completos pendentes | [Gates V4](plans/v4/V4-10_GATES.md) |

## Confiabilidade V2 (pacote 2026-12-07) — candidato 0.7.1-alpha vc 29 (NÃO instalado; instalada: 0.6.6 vc 27)
Estado por tarefa P2-00…P2-17: `docs/plans/CONFIABILIDADE_APP_ETAPA2_2026-12-07.md`. Visita: `docs/testing/VISITA_CONFIABILIDADE_0.7.1.md`. A 0.7.0 (vc 28) fica superada e não deve ser instalada.

## Estabilização do app (pacote 2026-12-07) — candidato 0.7.0-alpha vc 28 (NÃO instalado; instalada: 0.6.6 vc 27)
Estados do pacote: corrigido e testado offline (🟣) · pendente de campo · validado em campo (🟢) · bloqueado por decisão (🔴). Acompanhamento: `docs/plans/ESTABILIZACAO_APP_2026-12-07.md`.
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| DATA-01 validade por sinal | 🟣 offline · pendente de campo | `NwdSignalAgeTest`, `TripRetainedSpeedTest` | V-02: medir cadência, calibrar `SPEED_LIMIT_MS` (3 s) |
| TRIP-01 cobertura de combustível/migração | 🟣 offline · pendente de campo | `TripFuelCoverageTest` (600×1 s parado = parcial) | instalar com backup; conferir migração no aparelho |
| UI-01 escopos de viagem | 🟣 offline · pendente de campo | `TripPresenterTest` (18) | V-05/trajeto passivo |
| NATIVE-01 painel original | 🟣 offline · pendente de campo | `NativeSettingsTest`, `docs/research/NATIVE01_PAINEL_ORIGINAL.md` | V-01: identificar "tela superior" |
| AUDIO-01 referência sonora | 🟣 offline · pendente de campo | `EqReferenceAndActivityTest` | V-01 A/B com bypass |
| MEDIA-01 roteador/chamada/volante | 🟣 offline · pendente de campo (mapa do volante vazio) | `MediaRouterTest`, `AaCallStateTest`, `KeyEventAdapterTest` | V-04 captura de teclas; chamada real |
| CAN-01 latência | 🟣 instrumentado; causa **indeterminada** | `CanLatencyProbeTest`, `docs/research/CAN01_MATRIZ_LATENCIA.md` | V-02 tela NWD fechada × aberta |
| CAN-02 consulta ativa | 🔴 bloqueado por decisão do usuário (0x8F proibido) | `docs/decisions/ADR-018-…-proposta.md` | decisão específica do usuário |
| OBD-01 por camada | 🟣 offline · medido, ainda experimental | `ObdLayersTest`; `tools/obd_goals.py` (baseline 07/12 reprovada) | V-03: 3 conexões contra metas |
| AA-01 modos/dados | 🟣 offline · pendente de campo | `TripPresenterTest` (gate/geometria) | V-05 mesma sessão USB |

## P0 (2026-12-05) — bordo/veículo e Audio DSP (🔵 = implementado e testado offline, NÃO validado no carro)
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Modelo por sinal (relógio monotônico, carimbo só pela resposta do próprio PID; LIVE/STALE/UNAVAILABLE) | 🔵 | `12e2c82`; simulação JVM 20 min (420 ms/PID, 25% NO DATA): rpm não-vivo 6,9%, 0 reinit | Runbook 3f.2 |
| Agendador OBD rápido/médio/lento + orçamento 2,2 s + PIDs não suportados com reteste 5 min + reinit com cooldown 60 s + reconexão BT em fundo | 🔵 | `12e2c82`; latências reais medidas nos logs de 2026-12-04 | Runbook 3f.2 |
| CAN + OBD juntos (escolher OBD liga o CAN; obd2 restaurado no boot); BoardFeed vivo durante o AA | 🔵 | `12e2c82`, `8d29a7f` (telas leem carroceria do CAN e motor do BoardModel) | Comparar com o painel |
| Carroceria em estado triplo (13 itens, origem/idade), ré e alertas pela VehicleApi (BodyBridge) + ré imediata (BodyKick) | 🔵 | `b1f4eec`, `8d29a7f`; portas sem leitura inicial (ficam "?" até o 1º evento) | Runbook 3e.4/3f.3 |
| Audio DSP `:audiodsp` (RBJ, EQ 10 bandas, paramétrico, pré-amp auto, bass, HPF/LPF, limitador, bypass bit-exato) | 🔵 | `a197cce`, 30 testes de sinal | Benchmark no T3 |
| DSP na mídia do AA (antes da soma; navegação/voz sem DSP; AIDL v3; bypass até configurar) | 🔵 | `ed1d1d6`, 11 testes | A/B + CPU do `:aa` (3f.6) |
| Player local MediaCodec→DSP→AudioTrack (sessão real; fallback MediaPlayer marcado) | 🔵 | `79b34d6`, 31 testes | A/B, underruns, codecs do R40 |
| Audio Studio (curva, 10 bandas, paramétrico, A/B, medidor, fonte atual honesta, hardware NWD) | 🔵 | `01767ad`, 37 testes | Legibilidade/toque 1024×600 |
| BT A2DP da NWD e rádio FM com DSP | ⚪ provável fora do mixer | `docs/research/AUDIO_DSP.md` | `dumpsys media.audio_flinger` (3f.5) |
| AA: mic na autoconexão, cartão da Home por estado, ByeBye + drain de sessão velha | 🔵 | `0f9519d` | Runbook 3f.7 |

## A · Estabilidade e desempenho
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| PSS do Shell em repouso ≤ 80 MB | 🟡 | AVD 1024×600: 54 MB (galeria v3) | Medir na central (`dumpsys meminfo`) |
| Fluidez/30 FPS na Mali-400 | 🔴 hardware | AVD por software não representa (68% quadros lentos) | `gfxinfo` na visita (runbook 3d) |
| Causa da lentidão geral | 🟣 diagnóstico | 2× `GPS NATIVE THREAD` ~200% CPU no `system_server` (HAL GPS NWD) | Lote de otimização (script 13) após aprovação |
| 1500 toques aleatórios sem crash/ANR | 🟡 | AVD, 2026-12-02 | Repetir na central (8 h, 50 ignições) |
| OBD: timeout/backoff/liberação do socket | 🟣 | `ObdReleaseReceiver`, TIMEOUT isolado (JVM) | Validar reinstalação sem travar SPP |
| Concorrência Wi-Fi × BT música × SPP OBD | ⚪ | — | Medição dirigida na visita |
| OBD-II por USB (transporte alternativo) | ⚫ | fora da esteira (2026-12-05) | Usuário só tem ELM327 BT; parcial guardado fora do Git |

## B · Interface e UX
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Visual novo animado (1ª leva: Home, Carro, Música, Som) | 🟡 | AVD + simulador NWD (2026-12-02) | Conferir na central |
| Telas restantes no visual novo (Veículo, Apps, Ajustes, Rádio) | 🟣 parcial | Diário 6ª etapa | Revisão UI/UX Pro Max |
| Dia/noite, modo leve | 🟡 | AVD | Central |
| Mapa offline (Mapsforge, ADR-012) | 🟡 | AVD com `sul.map` | Central |
| Perfis de motorista | 🟣 | 2026-12-01 | Validar com 2 celulares |
| Modo condução / atalhos configuráveis / notificações | ⚪ | — | Backlog B |

## C · CAN, OBD-II e computador de bordo
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Velocidade, hodômetro, temp. externa, piscas (CAN NWD) | 🟢 | Campo 2026-11-30 | — |
| Portas/capô por callback (ADR-007) | 🟣 | código; bits por porta não conferidos | Abrir cada porta na visita |
| Freio de mão do CAN | 🔴 não confiável | despublicado (2026-12-01) | — |
| OBD-II BT (ELM327) real + mix CAN+OBD | 🟢 | Viagem 40 min, 2026-12-01 | — |
| Quadros Raise 0x33/0x34/0x35 (autonomia, instantâneo, Trip A/B) | 🟣 | `NwdTripFrame`, formato do código NWD; JVM sintético | **Runbook passo 7** (captura autorizada) |
| Viagem NWD pelo logcat (`NwdTripLog`) | 🟣 | desligado por padrão | Central com `canapp_debug` |
| Consumo estimado por MAP (`SpeedDensity`, VE 0,80) | 🟡 | sem calibração | Calibrar por abastecimentos |
| Viagem persistente / Trip A-B próprios | 🟡 | `TripEstimator.save/restore` | Central |
| Perfil do veículo, 1587 cm³, L/h parado, FuelLog/calibração, autonomia original × estimada | 🔵 | agente Sonnet (2026-12-04) | — |
| Inventário PSA-RE AEE2004.ev + ME749_EC5 (extrator, JSON, testes) | 🔵 | agente Sonnet (2026-12-04) | Decodificadores e matriz de correlação |
| Guarda OBD ampliada (ATDPN, 09 00/04/0A, 07, 0A) | ⚪ proposta | `VALIDACAO_FISICA_T71.md` §0 | Revisão + aprovação do usuário |
| Histórico de viagens, manutenção, gráficos de sensores, Motor/Veículo com origem e confiança | 🟣 | Onda 2a: telas History/Charts/Maintenance, `TripRecorder`/`TripHistory`, `SensorCharts`, `EngineInfo`/`BodyInfo`; 71 testes JVM; Raise só na tela Histórico (EXPERIMENTAL, quadros sintéticos) | Ver no emulador 1024×600; validar Raise na central (runbook passo 7); histórico de falhas (DTC) = onda 2b |
| Matriz de sinais PSA/Raise/OBD | 🟣 parcial | `docs/research/VEHICLE_SIGNAL_MATRIX.md`: 308 I = T7/AEE2004 **provável**; IDs CAN PSA não verificados (PSA-RE Apache-2.0) | Conferir etiqueta do carro; bitmap OBD 01 00/20/40 na visita |

## D · Áudio, Bluetooth e Android Auto
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Rádio FM próprio (ADR-008/009) | 🟢 | Campo 2026-12-01 18:05 (`2008dd7`) | — |
| Exibição BT e comandos BT/EQ (ADR-007/008) | 🟢 | Validado de ouvido 2026-11-29 | — |
| Botão Música → Bluetooth (ADR-014) | 🟣 | código | Validar na visita |
| Console de som (Bass Boost, loudness, cenas) | 🟡 | tx 6 no simulador NWD | Ouvir na central; sentido balanço/fader |
| Telefone próprio | 🟣 | 2026-12-01 | Celular real |
| Player local USB | ⚪ | — | Backlog D |
| Volume por fonte, ducking GPS, retomada | ⚪ | — | Depende de AudioProvider |
| Android Auto via HUR (atalho + estado USB) | 🟣 | código; HUR abre pelo filtro USB [confirmado 2026-11-29] | Central com celular |
| Android Auto embutido (motor :aa, tela cheia, autoconexão) | 🟢 | **confirmado no T3 em 2026-12-04** (0.4.7): vídeo HW ~30 fps, áudio, toque, Waze | Maps, voz, dia/noite, ré, replug |
| OBD-II BT (ELM327 v2.1) | 🟢 | confirmado 2026-12-04 com ATAT0+ATST7D; fusão com CAN na 0.4.8 (não validada) | validar 0.4.8 |
| Open Headunit no ProjectionHub (Etapa A) | 🔵 agente Sonnet (2026-12-04) | `docs/research/ANDROID_AUTO_OPEN_SOURCE.md` (AGPL-3.0; app separado, só intent) | Ler código (ABI, MediaCodec, AOA) |
| Modo aprender do volante | ⚪ | códigos observados (TASKS) | Backlog D |

## E · Android 7.1 otimizado (ROM enxuta, opção A)
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Backup completo | 🟢 | ÍNTEGRO em 3 lugares (2026-11-30) | — |
| Plano ROM enxuta | 🟣 | `docs/superpowers/plans/2026-12-02-rom-enxuta-7.1.md` (tarefas 1–7) | — |
| Imagem candidata `system_308os-7.1-alpha.img` | 🟡 | SHA-256 `7293c38a…`, AVD `os308_t3_71` | Portão 2 |
| Lotes de otimização reversíveis (script 13) | 🟣 | modo real recusado por desenho | Aprovação da lista pelo usuário |
| Ensaio de recovery (sem gravar) | 🔴 hardware | `/cache/update.zip` analisado; runbook passo 8 | Visita |
| Gravação da ROM | 🔴 decisão | exige recovery comprovado + aprovação específica | — |

## F · Android 10+
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| M1 U-Boot/boot externo (SD) em bancada | ⚪ | — | Imagem de bancada por SD |
| M2 Kernel 6.12 R40 | 🟣 compila, nunca bootado | `rom/a10/kernel/`, `A10_BUILD.md` | M1 |
| M3 LCD/touch (DTS LVDS 1024×600, GT9xx) | 🔵 | DTB lido 2026-11-30; série TCON-LCD | Escrever DTS da placa |
| Pesquisa GloDroid/Lima/memfd | 🟣 pesquisa | `docs/research/A10_GLODROID_LIMA_MEMFD.md`: sem base pronta ARMv7+R40 (H3 "temporary unsupported"); Lima só GLES 2.0; ashmem/ION ausentes no 6.12 (memfd por `sys.use_memfd`, DMA-BUF heaps) | Ler LICENSE/branches GloDroid; R40 no U-Boot |
| M4–M11 (Mali/Lima, USB/Wi-Fi/BT, áudio/vídeo, AOSP, MCU/CAN, energia, Shell) | 🔴 | XR829, PR2000 sem driver; AOSP ≈ 400 GB de disco | SSD externo / pesquisa GloDroid |

## G · Testes, documentação e recuperação
| Item | Estado | Evidência | Próximo passo |
|---|---|---|---|
| Testes Python / PowerShell / JVM | 🟡 | 207 (Linux e Windows) · 184 · 444 | CI |
| GitHub Actions (Python, pwsh, JVM, lint, APK) | 🟣 | `.github/workflows/ci.yml` (2026-12-04) | Primeiro run verde no GitHub |
| Lint como portão (baseline) | 🟡 | Provado em 2026-12-04: `NewApi` novo derrubou `lintLauncherDebug` (worktree descartável). Só **erros** derrubam; avisos novos passam | Avaliar `warningsAsErrors` por categoria |
| Versionamento, assinatura, changelog, reversão | 🟣 | `docs/RELEASE.md` | Decisão sobre chave de release |
| Procedimento de recuperação real | 🔴 hardware | RECOVERY_PLAN, FEL_RESEARCH | Ensaio na visita |
