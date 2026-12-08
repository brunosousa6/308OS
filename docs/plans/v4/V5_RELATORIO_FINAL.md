# V5 — Relatório de conclusão OFFLINE

| | |
|---|---|
| Data | 2026-12-08 |
| HEAD inicial | `e5b49ae` |
| HEAD de código | `4ba07e4` |
| HEAD final | `62f6cc0` (push `e5b49ae..62f6cc0`; este registro vem num commit só de documentação depois dele) |
| Versão | 0.8.2-alpha / vc32 |
| CI final | [run 48072562600](https://github.com/brunosousa6/308OS/actions/runs/48072562600): python, powershell e android **success** em `62f6cc0` |

## Restrição de campo

Nenhuma operação na central: nenhuma conexão, nenhum IP/porta testado, nenhum ADB físico. O último estado físico conhecido é o launcher vc27 como HOME e a Eval vc31 coexistente. **Esta sessão não fez nenhuma validação adicional de hardware.** Todo uso de emulador foi feito com `emulator-5554` (AVD `os308_t3_71`, API25 x86_64, 1024×600@160), depois de `adb kill-server` e sem `adb connect`.

## Matriz de conclusão

| ID | Situação | Arquivos | Evidência | Testes | Observações |
|---|---|---|---|---|---|
| V5-00 | feito | — | HEAD `e5b49ae` = origin/main, worktree só com o pacote V5 | — | Pacote em `docs/308OS_CLAUDE_V5_OFFLINE_2026-12-08/` (pasta aninhada, não versionada) |
| V5-01 | feito | `docs/reviews/V5_A6_SNAPSHOT_REVIEW.md` | 21 achados: 2 críticos, 13 importantes, 6 menores | test_legacy_snapshot | A6 somente leitura |
| V5-02 | parcial | `vehicle/HeroProvenance.java`, `screens/HomeScreen.java` | `v32_eval_home_104dp.png`, `v32_eval_home_stale.png` | HeroProvenanceTest (inclui todas as combinações de comprimento) | Estado primeiro; Raise com a mesma rubrica do Painel (autonomia = PROVÁVEL, média A = confirmada por rubrica). Launcher sem mudança de layout. **Em aberto:** a coluna AA (`TripPresenter.board`) e o Dividido (`SplitScreen`) não nomeiam a fonte da leitura Raise ao vivo; exige vc33 |
| V5-03 | feito | `core/GlobalSettingsPort.java`, `QuickSettingsPanel`, `AudioPolicy/AudioEngine` | AVD: wifi_on, bluetooth_on, brilho e STREAM_MUSIC iguais antes e depois dos toques | GlobalSettingsPortTest | Rádio/A2DP NWD mantidos por decisão do arquiteto (V5A-01) |
| V5-04 | feito (críticos e importantes fechados; A6-25 menor aberto; A6-11/18/26 parciais, dependem do campo) | `tools/legacy_snapshot{.sh,_check.py,_lab.py}`, `tests/test_legacy_snapshot.py` | A6-01..32: críticos fechados | 69 testes Windows (2 skips Linux) / 69 WSL (0 skips) | Manifesto schema=2 |
| V5-05 | feito | `tools/legacy_snapshot_lab.py` | LabTests rodaram de fato no WSL Ubuntu (dash) | idem | — |
| V5-06 | feito (AVD) | `tools/avd_adb.py`, `tools/avd_snapshot_lab.py`, `android/labwriter/`, `V5_avd_snapshot_resultado.json` | 40/40 positivos (20 com max_freeze 2 s, 20 com 3 s); 25/25 threads em T; sem ANR até ~3 s (o controle de 8 s deu ANR); SIGHUP real retomou | test_avd_adb | x86 não prova o toybox nem o SELinux da NWD |
| V5-07 | feito | `docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md` | Processo órfão duplicado (pid 21877) após reinstalação; relaunch com o caminho `-2` | — | "corrupt installation" não está em nenhum log local |
| V5-08 | parcial | idem | Baseline vc27 confirmado no `obd_goals`; NO DATA e perda de prompt | — | A causa raiz (ECU/adaptador/BT) depende do campo; sem fixture nova |
| V5-09 | parcial | idem | AA com xruns=4 estáveis; 92,1 × 68 km sem série comparável | — | Protocolo sincronizado no roteiro |
| V5-10 | feito | `SettingsScreen`, `widget/ImmersiveMenu.java`, `BordoScreen`, `MainActivity`, `AaTripColumn` | `eval_ajustes_aparencia*.png`, `eval_opcoes_*`, `v32_launcher_*` | ImmersiveMenuTest | Menu AA e ré com o menu aberto: não testados no AVD |
| V5-11 | feito | `docs/plans/v4/V5_UI_CAPTURAS.md` | PNGs em `diagnostics/ui_v5/` (fora do Git). As capturas vêm de um build de laboratório da mesma fonte, sem `lib/` ARM e reassinado (o AVD é x86_64), não dos binários arquivados | — | Só os casos afetados; os 20/20 não foram refeitos |
| V5-12 | feito | `docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md`, V4-13 | LAB-APROVADO (PC/WSL); AVD aprovado após reexecução com o script final | — | **Campo NÃO AUTORIZADO** |
| V5-13 | feito | — | Gate único | ver Testes | — |
| V5-14 | feito | `docs/reviews/V5_A6_ANDROID_REVIEW.md` | Revisão final do HEAD de código | — | Ver a seção de revisão final |
| V5-15 | feito | `backups/apk/32_*` (fora do Git) | ver o APK abaixo | — | Sem instalação física |
| V5-16 | feito | STATUS, HANDOFF, STATE_MATRIX, CHANGELOG, `docs/testing/VISITA_0.8.2_V5.md` | — | — | Roteiro NÃO executado |
| V5-17 | feito | — | push sem force; CI 48072562600 verde em `62f6cc0` | — | — |

## Agentes usados

| Agente | Modelo real | Esforço real | Escopo | Saída |
|---|---|---|---|---|
| Sessão principal (coordenação) | **Opus 5.5** | padrão | Coordenação, decisões, gate, commits | Não foi possível rodar a coordenação em Sonnet, como o pacote pediu: o modelo da sessão principal não é trocável por dentro dela. |
| A6 code-reviewer | Sonnet | medium | Revisão do snapshot (3 rodadas), do Android e final | Relatórios em `docs/reviews/` |
| A3 android-developer | Sonnet | medium | P0 da Eval, P1 de UI, capturas AVD | Código e testes |
| A4 toolkit-developer | Sonnet | medium | Correções do snapshot, WSL, AVD | Ferramentas, testes, JSON |
| A5 log-analyzer | Sonnet | low | Logs locais | Relatório (gravado pela sessão principal: o agente não tinha Write) |

- No máximo 2 agentes simultâneos.
- Nenhum agente fez commit, push ou acessou a central.
- A7 (Haiku) não foi usado: o empacotamento foi feito pela sessão principal.

## Testes / CI

| Comando ou caso | Ambiente | SHA | Resultado |
|---|---|---|---|
| `python -m unittest discover -s tests` | Windows | árvore pré-commit = `4ba07e4` | 674 OK, 4 skips |
| `pwsh tests/test_scripts.ps1` | PowerShell 7 | idem | 193 passaram, 0 falharam |
| `gradlew testEvalDebugUnitTest testLauncherDebugUnitTest` | JVM | idem | 1381 + 1381, 0 falhas |
| `lintEvalDebug lintLauncherDebug assembleEvalDebug assembleLauncherDebug` | Gradle | idem | BUILD SUCCESSFUL |
| `tests.test_legacy_snapshot` + `tests.test_avd_adb` | WSL Ubuntu | idem | 69, 0 skips, 0 falhas |
| Ensaio de snapshot no AVD | API25 x86_64 | script sha256 `790e002c…f3ee` | `V5_avd_snapshot_resultado.json` |

## SNAPSHOT V4-13

- Estado: **LAB-APROVADO** (PC/WSL); AVD API25 aprovado depois da reexecução com o script final (A6-27/28 fechados).
- Guarda de campo: **NÃO LIBERADA.** `Adb308.psm1` intacta, e ela nega `sh/kill/chmod/pidof`.
- O que só o campo prova: toybox/mksh e SELinux da NWD, o tempo de pausa real na T3, o HOME real com Binder/MCU/AA, o caminho canônico real, o pull por Wi-Fi e a reversão.

## APK local de candidato

| | |
|---|---|
| Versão | 0.8.2-alpha / vc32 |
| Flavors | eval (`br.os308.shell.eval`) e launcher (`br.os308.shell`), debug |
| ABI | armeabi-v7a |
| Eval SHA-256 | `18979c93ed6952fc31b72770d4e141b0fb4bdad46849a02e627ed9f3a880346a` |
| Launcher SHA-256 | `fa445011388a82d0f10780d889a60fa9e26093f0fd92579931de15ab6a8377dc` |
| Assinante | `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681`, o mesmo da vc27/vc31 |
| Marca | `assets/marca/carro_{3q,card,home}.png`; lista de res/assets idêntica à da vc31 (175 entradas) |
| Git SHA | `4ba07e4` |
| Caminho privado | `backups/apk/32_*` |

Sem instalação física.

## Pendências para a próxima visita

Roteiro: `docs/testing/VISITA_0.8.2_V5.md` (NÃO EXECUTADO).

1. Leitura do `run-as` e do processo duplicado (um único PID após reinstalação).
2. O gate de backup segue bloqueado no campo até haver uma autorização específica.
3. vc33: rótulo de fonte Raise na coluna AA e no Dividido (V5-02 parcial); V5A-12/13/14 (menores).
4. AA, áudio e OBD com a Eval no carro ainda não foram testados; CAN × painel sincronizado.

## Conclusão executiva

**Pronto em laboratório:**
- Eval vc32 sem mistura enganosa de real e simulado, com os controles globais bloqueados;
- correções P1 de UI;
- snapshot SIGSTOP revisado, ensaiado em PC, WSL e AVD API25, e fail-closed;
- candidato ARM rastreável.

**Ainda bloqueado:**
- a troca de HOME e o snapshot no carro;
- qualquer validação física.

**Próxima ação:** com energia e o usuário presente, seguir o roteiro V5 a partir do passo 1, só leitura.
