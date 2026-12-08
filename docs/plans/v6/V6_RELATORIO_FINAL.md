# V6 — Relatório técnico de fechamento (esteira offline)

| Item | Valor |
|---|---|
| Data | 2026-12-08 |
| Repo / HEAD inicial | `1b72f55` (CI 48074179648 verde) |
| HEAD de código | `05e3063` (`main`). push `1b72f55..58dfa96`; CI [48093590227](https://github.com/brunosousa6/308OS/actions/runs/48093590227): python, powershell e android **success** em `58dfa96` |
| Candidato | 0.8.3-alpha / vc33, eval e launcher, armeabi-v7a, minSdk 25 |
| Eval SHA-256 | `bd1b8c05…00ff` |
| Launcher SHA-256 | `1ab4e749…7fe6` |
| Assinante | `7b38b249…eb681`, o mesmo da vc27/31/32; manifestos em `V6_CANDIDATO_vc33_*.json` |
| Operação física na NWD | **NÃO** (nenhuma conexão, IP, ADB físico ou instalação) |

## Matriz por ID

| ID | Antes / causa | Patch | Teste positivo | Teste negativo | Status lab | Campo | Risco residual |
|---|---|---|---|---|---|---|---|
| B1 | WAL vc27 sem backup coerente | Ferramenta V5 mantida; restauração com DDL real (commit `1f1526e`) | `tests/test_restore_vc27_vc32.py` (16) | IDs trocados com mesma contagem, segmento órfão, `user_version` 2, viagem aberta | PASSOU_AVD | BLOQUEADO_CAMPO | A DDL vem do código, não de `.schema` lido na central. O teste é pulado em clone raso. |
| B2 | `run-as` "corrupt installation" / relaunch | Nenhum (só leitura) | — | regra "erro de run-as não autoriza apagar dados" | BLOQUEADO_CAMPO | BLOQUEADO_CAMPO | Hipótese B (processo órfão) provável pelos logs; A e C não verificáveis offline. `V6_BKP_RESULTADO.md` |
| B3 | O signer da CI não pode atualizar o HOME | `tools/apk_candidate_check.py` | vc33 eval/launcher rc=0 | signer CI, vc ≤ instalado, ABI x86, sem marca (13 testes); signer errado real: rc=1 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | — |
| O1 | A0/NO DATA/SEARCHING | Nenhum (já correto) | `ObdV6ProofsTest`: A0 → DATA → A5 por sessão | A0 antes de DATA não fixa protocolo; A5 isolado não liga ATSP5; prompt fragmentado (`ElmSessionSyncTest`) | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Metas `obd_goals` exigem 3 sessões reais |
| O2 | SPP trava / conecta cedo | Nenhum | Testes V2/V3 existentes | Falha do adaptador não alcança AA/NWD | PASSOU_OFFLINE | BLOQUEADO_CAMPO | `snapshot()` interno só absorvido pelo pollLoop |
| O3 | RPM/ECT velhos | Nenhum | Existentes | — | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Campo |
| C1 | Velocidade envelhece / cache | Nenhum novo; o tique V6 não renova evidência | `BoardProvenanceTest.idleTicksOnlyAgeThePresentationAndNeverTouchTheTrip` | 30 tiques sem snapshot: distância intacta | PASSOU_OFFLINE | BLOQUEADO_CAMPO | — |
| C2 | **0x1999 no consumo virava 655,3 L/100 km** | `NwdTripFrame` rejeita 0x1999; ramo FD com teto de 300 | `RaiseSentinelV6Test`, `NwdTripFrameCapTest` | Sentinelas em 3 tipos × 3 campos; 300,1 → null | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Que 0x1999 seja sentinela também no consumo é PROVÁVEL (inferido), não medido |
| C3 | Ajustes CAN não controláveis | Nenhum (proibido) | — | Teste estático: allowlist `{11,12,17,18,27,28}`, sem `transact(5)`, sem `transact` não literal fora das guardas, sem ttyS4/DEBUG_CMD | BLOQUEADO_DECISAO | BLOQUEADO_DECISAO | Catálogo `V6_CAN_CATALOGO_AJUSTES.md`; todo efeito real = não verificado |
| S1 | DSP sem prova ARMv7 | Nenhum | Existentes (audiodsp 30) | — | PASSOU_OFFLINE | BLOQUEADO_CAMPO | p99 na T3 |
| S2 | EQ NWD sem retorno | Nenhum | `EqReferenceAndActivityTest`, `NwdMediaGuardTest` | sem baseline gera 0 writes; `arm_ctrl_ic≠1` gera recusa | PASSOU_OFFLINE (PARCIAL: "Audio Studio sem toque = 0 envios" só por revisão estática) | BLOQUEADO_CAMPO | Extrair a fila do EqScreen numa próxima rodada |
| S3 | AA + ré + chamada | Nenhum | `AaSuspendReasonsTest`, `SuspendReasonsTest.kt`, `MediaDspTest.kt` | latches independentes; voz fora do DSP | PASSOU_OFFLINE | BLOQUEADO_CAMPO | — |
| S4 | FM/BT mudo | Nenhum | Existentes | — | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Campo |
| V1 | Volante sem mapa | Nenhum | `SteeringV6ProofsTest` | desconhecido / tipo diferente / replay não vira FIELD; receiver ausente não derruba a Home | PASSOU_OFFLINE | BLOQUEADO_CAMPO | 8-N6 (segundo NEXT) não implementável sem campo |
| V2 | Botões não acionam | `SteeringKeyMap.disabled()` mantido | — | Teste estático do mapa de produção | BLOQUEADO_CAMPO | BLOQUEADO_CAMPO | Captura física |
| U1 | **AA/Dividido sem fonte Raise** | `TripPresenter.sourceTag` comum; `BoardModel.readingAt/aged`; tique de apresentação de 1 s | `BoardProvenanceTest` (5/8 falhavam antes), `TripPresenterTest` | stale, retido, sem fonte, simulado, provável ao lado de confirmado | PASSOU_AVD (UI-21/UI-22) | BLOQUEADO_CAMPO | Leitura que já nasce STALE não envelhece no tique (conservador) |
| U2 | Popup/ré/1024×600 | Nenhum novo | V5 | — | PASSOU_AVD (V5) | BLOQUEADO_CAMPO | Menu + ré e menu do AA sem AVD |
| F1 | CI verde ≠ carro | Gates por fonte, manifesto, `V6_GATES.json` | — | Nenhum documento afirma PASSOU_CAMPO (revisão A6) | PASSOU_OFFLINE | — | — |

## Evidências de qualidade (gate único, árvore = `05e3063`)

| Suíte | Resultado |
|---|---|
| `python -m unittest discover -s tests` | 710 OK, 4 pulados |
| `pwsh tests/test_scripts.ps1` | 193 passaram, 0 falharam |
| JVM `testEvalDebugUnitTest` / `testLauncherDebugUnitTest` | 1412 / 1412, 0 falhas |
| `:aaengine:testDebugUnitTest` / `:audiodsp:testDebugUnitTest` | 80 / 30, 0 falhas |
| Lint (2 variantes) e `assemble` (2 variantes) | BUILD SUCCESSFUL |
| AVD API25 x86_64 1024×600@160 | UI-21 (AA: ao vivo, vencido, retido) e UI-22 (Dividido: ao vivo, vencido), build de laboratório `-Pemu`; PNGs em `diagnostics/ui_v6/` |
| Revisão independente | `docs/reviews/V6_A6_REVIEW_ONDA1.md`, `V6_A6_REVIEW_FINAL.md` (0 críticos; V6F-01/02/03/05 fechados; sem bloqueio) |
| Mutações no teste estático | 8/8 detectadas (cópia isolada) |

## Agentes e custo

| Agente | Modelo | Esforço | Escopo | Tokens (reportados) |
|---|---|---|---|---|
| Coordenador | Opus 5.5 | — | Integração, gate, commits | — |
| Codex CLI | (conta ChatGPT) | — | Teste estático. **Créditos esgotados** no meio da tarefa | 71.461 |
| android-developer | Sonnet | medium | U1 e correções V6R/V6F | ~162 mil |
| android-developer | Sonnet | medium | Provas JVM O/C/S/V | ~151 mil |
| toolkit-developer | Sonnet | medium | B1/B2/B3 | ~72 mil |
| code-reviewer | Sonnet | medium | Onda 1, final, re-revisão | ~58 mil + ~115 mil |
| research-assistant | Haiku | low | Auditoria de lacunas (com erros, corrigida); catálogo C3 | ~143 mil + ~49 mil |

## Bloqueios remanescentes
- **BLOQUEADO_CAMPO:** B1/B2 na central, metas OBD (3 sessões), CAN × painel, áudio e AA físicos, captura do volante (V2), menu + ré no hardware.
- **BLOQUEADO_DECISAO:** C3 (tx5, ADR-018, escrita CAN/BSI), ATSP5 fixo.

## O que NÃO foi alegado
Nenhuma homologação no carro. CI verde ≠ carro aprovado. As capturas AVD são sintéticas, com o selo "SIMULAÇÃO AVD". Que 0x1999 seja sentinela no consumo é inferência.

## Retomada
Roteiro: `docs/testing/VISITA_0.8.3_V6.md` (não executado). Comandos de PC seguros:
- `python tools/apk_candidate_check.py …`
- `python -m unittest tests.test_v6_static_security`
- `git log --oneline -8`
