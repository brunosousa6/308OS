# Confiabilidade do app — etapa 2 (pacote V2 2026-12-07)

Pacote: `docs/308OS_PACOTE_CLAUDE_CONFIABILIDADE_V2_2026-12-07/` (SHA256SUMS conferido: todos OK). Etapa 1: `docs/plans/ESTABILIZACAO_APP_2026-12-07.md`.
Estados: não iniciada · em execução · corrigida e testada offline · pendente de campo · validada em campo · inconclusiva · bloqueada por motivo específico.

## P2-00 — pré-voo (2026-12-07)
| Item | Valor |
|---|---|
| HEAD / branch / remoto | `217f1d7` = base do pacote; `main` = `origin/main`; árvore limpa (exceto o pacote e worktrees antigos `.claude/worktrees/`) |
| Candidato anterior | 0.7.0-alpha vc 28 `6ba7db5`; `backups/apk/28_launcher_c95aa9420799.apk` SHA-256 `c95aa942…0371` (recalculado, confere); assinante `7b38b249…eb681` |
| Retorno | vc 27 `backups/apk/27_launcher_50171e1f71b2.apk` SHA-256 `50171e1f…c02b` (recalculado, confere), mesmo assinante |
| Instalada | 0.6.6 vc 27 (último registro; confirmar na visita) |
| JDK / SDK | JDK 17.0.20 (Adoptium) para Gradle; `java` do PATH é 1.8; SDK build-tools 36.0.0 |
| AVDs | `os308_t3_71` = **android-25** (usar no P2-10); `os308_t3`, `CALC_Expenses_Android` = android-36; nenhum dispositivo conectado no pré-voo |
| Claude Code | 2.1.337; `--model`/`--effort` existem na CLI; `CLAUDE_CODE_EFFORT_LEVEL` não definido (sem override); principal Opus 5.5 |
| Esforço dos subagentes | definido por invocação (`effort` do Agent tool). `tools/agent_models.py` prova modelo, **não** esforço → esforço = "solicitado/configurado, não observado" |
| Skills | 308os-* (recovery, orchestration, token-efficiency, android-legacy, nwd-re, adb-diagnostics, backup-validation), Superpowers; RTK e Context Mode por hook; Graphify local; Caveman não exposto (concisão própria) |

## Contratos fixados antes das edições
- **C1 idade/proveniência:** cada amostra = valor, origem (real/simulada/replay), geração da sessão/vínculo, publicação observável (quando houver), recepção (mono `elapsedRealtime`, conta suspensão) e qualidade temporal. Recepção ≠ aquisição. Idades só subtraem carimbos do mesmo relógio; civil→mono só com par de referência validado. Contrato de velocidade para o scheduler OBD: objeto imutável `SpeedSample{value, origin, ageMs, state VALID|RETAINED|ABSENT, generation}` produzido pelo principal no `BoardModel`/`VehicleApi` a partir do merger; o scheduler não conhece classes NWD.
- **C2 viagem:** como no §4 C2 das instruções mestras. `distKm` = distância com amostras válidas (principal); retenção à parte e sempre visível; média principal usa a mesma base; custo total indisponível em cobertura parcial/desconhecida; resumos = Σkm cobertos / Σlitros correspondentes, qualidade propagada.
- **C3 AA/áudio:** minimizado mantém áudio; ré e chamada são razões independentes (máscara), reafirmadas a cada sessão/vínculo, com geração; transporte USB/TLS continua durante suspensão sem PCM chegar ao sink; PREPARE_UPDATE é ciclo próprio (drena gravador, libera AA/OBD, bloqueia novas conexões). EQ nativo × DSP com donos únicos; solicitado ≠ enviado ≠ refletido ≠ ouvido.
- **C4 prova:** toda captura/relatório declara APK/commit, perfil, sessão, janela e proveniência (`campo|sintético|replay|desconhecida`, nunca `simulated=false` por padrão); veredito aprovado/reprovado/inconclusivo com cobertura e denominador; métricas e janelas fixadas antes de avaliar.

## Donos de arquivo
| Dono | Arquivos |
|---|---|
| Principal | `VehicleApi`, `BoardFeed`, `BoardModel`, `MainActivity`, `core/Prefs`, `MonoClock`, `NwdCanBinderLink`, AIDL, `DiagScreen`, `PrepareUpdateReceiver`, docs de estado |
| A1 (Sonnet médio) P2-01/02/03 | `NwdCarMerger`, `NwdCanProvider`, `NwdTripLog`, `NwdTripStore`, `CanLatencyProbe`, `tools/canlat_report.py` + testes (inclui `RaiseLifecycleTest`) |
| A2 (Sonnet médio; P2-05 baixo) P2-04/05, depois P2-06 | `TimedConnect`, `SppConnector`, `BluetoothTransport`, `Obd2VehicleProvider`, `Obd*`, `Elm*`, `CallGuard`, `CallMonitor`, `tools/obd_goals.py`, `tools/field_timeline.py` + testes |
| A3 (Sonnet médio) P2-07/08/09 | `MyTrip`, `MyTripRecorder`, `MyTripService`, `TripEstimator`, `TripRaiseDelta`, `TripCsv`, `TripSummaries`, `widget/TripPresenter`, `screens/HistoryScreen` + testes |
| A4 (Sonnet médio) P2-10 | `TripDbSchema`, `SqliteTripRepository`, testes instrumentados/AVD, procedimento de backup (runbook: proposta ao principal) |
| A5 (Sonnet médio) P2-11/12/13 | `projection/`, `media/CallStateHub`, `media/NwdEq*`, `screens/EqScreen`, `:aaengine`, `:audiodsp` (se necessário) |
| A6 (RE Sonnet médio → android Sonnet médio) P2-14/15 | `keys/`, `core/NativeSettings`, ADR-018, PoC de consulta (transporte falso, pacote novo) |

## Estado por tarefa
| ID | Estado | Nota |
|---|---|---|
| P2-00 | corrigida e testada offline | este documento |
| P2-01 | corrigida e testada offline; campo pendente | replay após silêncio e 2–4 replays após rebind não renovam (NwdSpeedEvidenceTest); cadência real do serviço NV |
| P2-02 | corrigida e testada offline; campo pendente | TripInfo lido 30 s depois mantém 30 s; backlog/hora ausente/futura/fora de ordem; fuso do logcat NV |
| P2-03 | instrumentada | sonda v2 + canlat_report sem "sem lentidão" por cadência; layout/pixel sem gancho = "não medidos" |
| P2-04 | corrigida e testada offline | cancelar ≠ liberar; close pendente bloqueia; Error no close não trava |
| P2-05 | corrigida e testada offline | obd_goals: proveniência, janela 180 s, 3 conexões, exit 0/1/2/3 |
| P2-06 | instrumentada + perfil experimental DESLIGADO (sem pref) | exportação no Diagnóstico; reteste 010C comum; LOW_LOAD só com SpeedSample VALID |
| P2-07/08 | corrigidas e testadas offline | parcial/legado; média pela distância registrada; retenção visível; CSV esquema 2 |
| P2-09 | corrigida e testada offline (E11 confirmado) | cauda parada fora do combustível; reinício planejado por época de boot |
| P2-10 | corrigida e ensaiada no AVD API 25 (SQLite 3.9.2); campo pendente | 122 PASS; vc27↔novo; backup por campos + `tools/prepare_check.py`; caminho físico NV |
| P2-11/12/13 | corrigidas e testadas offline (JVM); campo pendente | SuspendablePcmIngress; máscara+geração; EQ recuperável; efeito no T3 NV |
| P2-14 | evidência estática + rótulos; campo pendente | `docs/research/P2_14_PAINEL_VOLANTE.md`; hora = central Android; tela superior = hipótese (`_keep`) |
| P2-15 | hipótese documentada; ADR-018 corrigida, PROPOSTA | `P2_15_TX5_ALTERNATIVAS.md`; PoC só em src/test; NwdTxGuard intacto |
| P2-16 | revisão independente feita | 0 bloqueantes; 3 importantes corrigidos em `3e8b163` |
| P2-17 | candidato 0.7.1-alpha vc 29 | `8df4afd`; launcher `bfab7557…49d3`, eval `a220e8b5…68c7`; assinante `7b38b249…eb681`; 6 ativos de marca |
