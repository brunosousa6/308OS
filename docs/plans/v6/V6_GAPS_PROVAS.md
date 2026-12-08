# V6 — Gaps de prova (cobertura de testes existentes)

Data: 2026-12-08. Fontes: `308OS_V6_ESTEIRA_CLAUDE_2026-12-08/10_TESTES_GATES_RELEASE.md` (tabela "Escopos de prova por problema", domínios B/O/C/S/V/U), `05_OBD.md` ("Prova negativa mínima", 9 itens), `07_SOM_E_ANDROID_AUTO.md` ("Provas negativas", 8 itens), `08_VOLANTE.md` ("Casos de teste necessários", 10 itens).

Método: Grep dirigido por palavras-chave em `android/app/src/test`, `android/audiodsp/src/test`, `tests/` e `tools/`. `android/aaengine/src/test` não existe (Glob vazio). Caminhos relativos a `C:\308OS`. "Classe de produção" é indicação pelo nome do teste; quando não confirmada, marcada como provável.

Legenda: EXISTE = teste cobre a prova; PARCIAL = cobre só parte da prova; FALTA = nenhum teste encontrado. Tabela F1 (release) fica fora deste escopo. Abreviações: `Obd*Test.java` = `android/app/src/test/java/br/os308/shell/`.

## Domínio B (backup, snapshot, release)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| B1 positiva: snapshot íntegro + restore + inserir linha | PARCIAL | `tests/test_legacy_snapshot.py:test_good_snapshot_approved` (valida manifesto, não restore nem insert) | script de snapshot (alvo não verificado) |
| B1 negativa: WAL truncado/misturado | EXISTE | `tests/test_legacy_snapshot.py:test_truncated_wal_rejected`; `test_wal_truncated_at_frame_boundary_rejected_by_manifest`; `test_missing_wal_rejected` | script de snapshot |
| B1 negativa: segundo PID | PARCIAL | `tests/test_legacy_snapshot.py:test_a6_05_pid_starttime_changed_rejected` (troca de starttime, não concorrência) | script de snapshot |
| B1 negativa: corte ADB, SIGCONT | FALTA | — | — |
| B2 positiva: pacote/uid/path coerentes | PARCIAL | `tests/test_nwddeps.py:test_manifest_exports_and_uid` (cobre NWD, não o app) | ferramenta NWD |
| B2 negativa: `run-as` erro não autoriza apagar dados | FALTA | — (grep `run-as` sem hit em testes) | provável: scripts de backup/restore |
| B3 positiva: ABI/versão/certificado/hash | PARCIAL | `tests/test_fwlib_elf.py:test_apk_cert_from_zip_and_missing_signature` (linha 146, hash do certificado do APK; não é checagem de release) | ferramenta de APK |
| B3 negativa: signer CI diferente recusa update | FALTA | — (`tests/test_romprofiles.py` trata signer de ROM, não APK) | — |

## Domínio O (OBD-II / SPP / ELM)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| O1 positiva: A5 após DATA decodificado | EXISTE | `ObdProtocolTest.java:atdpnSoDepoisDoPrimeiroDataENuncaDepoisDoReinit`; `atdpnAutomaticoComDigitoIdentificaEFixoTambem` | `vehicle/ObdProtocol`, `vehicle/ElmSession` |
| O1 negativa: A0 antes de DATA não fixa protocolo | EXISTE | `ObdProtocolTest.java:a0AntesDoPrimeiroDataNaoIdentificaEDesistePoucasVezesPorConexao`; `umaConfirmacaoPorConexaoNaoPorPassada`; `protocoloFixoSoDepoisDeTresConfirmacoes` | `vehicle/ObdProtocol` |
| O2 positiva: SPP single-flight | EXISTE | `TimedConnectSingleFlightTest.java:cemTentativasComUmaPresaIniciamExatamenteUmaOperacao` | `TimedConnect*` |
| O2 positiva: prompt limpo | EXISTE | `ElmSessionSyncTest.java:respostaFragmentadaEPromptNoFimFechamATransacao` | `vehicle/ElmSession` |
| O2 negativa: call abort | EXISTE | `CallAbortConnectTest.java:connectPresoCancelaMantemSingleFlight`; `ObdCallAsyncTest.java:chamadaLiberaSocketSemEscritaEReabreApos10sDoFim` | `vehicle/Obd*` |
| O2 negativa: no prompt | EXISTE | `ElmSessionSyncTest.java:semPromptNuncaHaReenvioNemCrVazio`; `retryAposTimeoutSoComPromptConfirmado` | `vehicle/ElmSession` |
| O2 negativa: NO DATA | EXISTE | `ObdExtendedDiagTest.java:noDataTimeoutEMalformada`; `ElmSessionSyncTest.java:stoppedUnableToConnectNoDataELixoNuncaViramDado` | `vehicle/ElmSession` |
| O2 negativa: GOC down | EXISTE | `ObdLinkScenariosTest.java:vagaSppPresaPorTextoDaGocViraCausaTipadaEPrazoDe30s`; `gracaPosAccSobreviveARecriacaoMesmoComUptimeAlto` | `vehicle/GocSppGate` |
| O3 positiva: scheduler mantém RPM/ECT e fallback | EXISTE | `ObdSchedulerTest.java:primeiraPassadaTemTudoComRapidosPrimeiroDepoisMedioDepoisLento`; `ObdP206Test.java:soCanValidoDispensa010DEOResto_reativaOFallback` | `vehicle/ObdScheduler` (provável) |
| O3 negativa: CAN stale, 010D indevidamente suspenso | EXISTE | `ObdP206Test.java:baselineContinuaLendo010DComFonteValida`; `comCanValido010DNaoVaiAoAdaptadorEFallbackVoltaNaProximaFronteira` | `vehicle/ObdScheduler` |
| 05-N1 clone NO DATA depois SEARCHING: sem leitura falsa | EXISTE | `ElmSessionSyncTest.java:stoppedUnableToConnectNoDataELixoNuncaViramDado`; `searchingMarcaABuscaDeProtocoloEOStatusFinalVale` | `vehicle/ElmSession` |
| 05-N2 fragmentação de `>`: zero comandos sobrepostos | EXISTE | `ElmSessionSyncTest.java:respostaFragmentadaEPromptNoFimFechamATransacao`; `semPromptNadaNovoEEnviadoERespostaTardiaNaoContaParaOProximo` | `vehicle/ElmSession` |
| 05-N3 socket preso após chamada: uma tentativa | EXISTE | `TimedConnectSingleFlightTest.java:cemTentativasComUmaPresaIniciamExatamenteUmaOperacao`; `CallAbortConnectTest.java:connectPresoCancelaMantemSingleFlight` | `TimedConnect*`, `vehicle/Bt*` |
| 05-N4 ACC desliga/volta: espera GOC | EXISTE | `ObdLinkScenariosTest.java:accRapidoLigaDesligaNaoConectaAntesDaUltimaGraca`; `gracaPosAccSobreviveARecriacaoMesmoComUptimeAlto` | `vehicle/GocSppGate` |
| 05-N5 PID envelhece enquanto outro responde | EXISTE | `ObdP206Test.java:agedPidNaoQuebraOBaseline`; `ObdSchedulerTest.java:quemJaRespondeuOuEProtegidoNuncaVira` | `vehicle/ObdScheduler` |
| 05-N6 A0 não promove protocolo fixo; A5 isolado não ativa ATSP5 | EXISTE | `ObdProtocolTest.java:protocoloFixoSoDepoisDeTresConfirmacoes`; `guardaSoAceitaATSP1a9ComAChaveExperimentalELimitaOResto` | `vehicle/ObdProtocol`, `vehicle/ObdGuard` |
| 05-N7 log sintético de 3 conexões não é campo | EXISTE | `tests/test_obd_goals.py:test_replay_sintetico_nunca_vira_campo`; `test_aprovado_sem_proveniencia_de_campo_nao_aprova` | `tools/obd_goals.py` |
| 05-N8 reinit não cria conexão artificial | EXISTE | `tests/test_obd_goals.py:test_reinit_nao_e_reabertura_rfcomm`; `test_atz_dentro_da_conexao_com_id_e_reinit_nao_conexao_nova` | `tools/obd_goals.py` |
| 05-N9 falha do adaptador não quebra AA nem rádio NWD | FALTA | — (nenhum teste de isolamento OBD x AA/NWD identificado) | `vehicle/Obd2VehicleProvider` |

## Domínio C (sinais, trip, CAN, inventário)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| C1 positiva: origem/idade de cada sinal | EXISTE | `ObdSchedulerTest.java:falhaNaoTrocaARotuloDeOrigemDoUltimoValorValido`; `silencioFuncionaComRelogioMonotonicoNegativoEOrigemZero` | `vehicle/ObdScheduler` |
| C1 negativa: cache não renova outro sinal | EXISTE | `ObdP206Test.java:agedPidNaoQuebraOBaseline`; `ObdSchedulerTest.java:timeoutNaoContaParaNaoSuportado` | `vehicle/ObdScheduler` |
| C2 positiva: MyTrip/Trip A séries comparáveis | PARCIAL | `vehicle/MyTripModelTest.java:resumosAgrupamPorDiaSemanaEMesComRazaoDeSomas`; `vehicle/TripReliabilityV2Test.java:resumoSomaRetencaoSoDeViagensComRetencaoContabilizada` (sem teste de comparabilidade entre séries) | `vehicle/MyTripModel` |
| C2 negativa: 0xFFFF, 0x1999 | EXISTE | `vehicle/RaiseLifecycleTest.java:grauPorVariavelNaoPorQuadro` (346-347, `sentinelGrade`); `sentinelasForaDeFaixaEConsumoParado` (376-378); `vehicle/RaiseFdTest.java:realFramesDecode` (21, 23); `consumptionZeroAndSentinel` (53) | `vehicle/RaiseConfidence`, `NwdTripFrame` |
| C2 negativa: unidade errada, dados esparsos | PARCIAL | `vehicle/MyTripModelTest.java:coberturaIncompletaNaoViraCustoNemKmPorLitroTotal`; `semCombustivelNaoInventaConsumo` (esparsos de consumo, não de séries) | `vehicle/MyTripModel` |
| C3 positiva: inventário read-only | EXISTE | `NwdTxGuardTest.java:somenteInscricoesDeLeituraDeCarInfoEPortasPassam`; `tests/test_v6_static_security.py:test_allowlist_nwd_somente_leitura` | `NwdTxGuard` |
| C3 negativa: `tx5`, CAN raw, UART escrita negados | EXISTE | `NwdTxGuardTest.java:portasNaoAbremEscritaSendCanDataEUartContinuamRecusados`; `varreduraCompletaSoSeisCodigosPassam`; `tests/test_v6_static_security.py:test_transact_sem_codigo_5`; `test_sem_uart_debug_ou_escrita_da_chave_can` | `NwdTxGuard` |

## Domínio S (áudio, DSP, Android Auto)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| S1 positiva: player DSP/bypass/medidor | EXISTE | `screens/audio/SourceStatusTest.java:playerWithDspEngineIsActive`; `audiodsp/.../DspChainTest.java:bypassBitExato`; `caminhoDeAudioNaoAloca` | `audiodsp`, `player/` |
| S1 negativa: fallback e FM/BT sem selo DSP | EXISTE | `SourceStatusTest.java:bluetoothAndRadioNeverShowDspActive`; `playerBypassIsNotActive`; `bypassFlagAloneNeverProvesDsp` | `screens/audio/SourceStatus` |
| S2 positiva: EQ referência/restauração | EXISTE | `EqReferenceAndActivityTest.java:referenceIsPersistedBeforeFirstAdjust_andNotOverwrittenByLaterOnes`; `restoreVerified_clearsOnlyWhenReadbackMatches` | `media/NwdEqReference`, `NwdEqBaseline` |
| S2 negativa: sem baseline, `arm_ctrl_ic!=1`, sem faixa | EXISTE | `EqReferenceAndActivityTest.java:partialReference_blocksCommandsWithoutDemonstrableRecovery`; `NwdMediaGuardTest.java:eqExigeArmCtrlIcIgualA1`; `eqFaixaNaoLidaRecusa` | `media/NwdMedia*` |
| S3 positiva: AA chamada/ré, modo persiste | PARCIAL | `AaCallStateTest.java:reverseAndCall_endInEitherOrder`; `aaGetsCallState_evenWithObdOffAndPausePreferenceOff` (sem prova de guia nem de persistência de modo) | `aa/` (provável) |
| S3 negativa: liberação prematura, reconexão extra | EXISTE | `AaSuspendReasonsTest.java:bothReasonsSurviveSessionEndAndRebind_inAnyOrderOfRelease`; `AaAutoConnectTest.java:connectingOnlyRepeatedOnUsbEvent` | `aa/` (provável) |
| S3 negativa: voz com DSP | FALTA | — (nenhum teste de voz/guia com DSP) | `audiodsp`, `player/` |
| 07-N1 FM/BT sem selo DSP | EXISTE | `SourceStatusTest.java:bluetoothAndRadioNeverShowDspActive` | `SourceStatus` |
| 07-N2 fader sem baseline gera RECUSA | EXISTE | `EqReferenceAndActivityTest.java:saveFailure_blocksAdjust_notPersisted_thenRetryKeepsContentAndInstant`; `emptyReading_blocksAdjust_noReference` | `media/NwdEqReference` |
| 07-N3 `arm_ctrl_ic != 1` recusa EQ | EXISTE | `NwdMediaGuardTest.java:eqExigeArmCtrlIcIgualA1` | `media/NwdMedia*` |
| 07-N4 AudioPolicy sem sessão 0 na Eval | EXISTE | `tests/test_v6_static_security.py:test_audio_engine_passa_sessao_do_equalizer_por_audio_policy` | `audio/` |
| 07-N5 MediaDsp não toca guia/voz; bypass bit-exato | PARCIAL | `audiodsp/.../DspChainTest.java:bypassBitExato` (bit-exato sim; guia/voz não) | `audiodsp` |
| 07-N6 ré e chamada simultâneas | EXISTE | `AaCallStateTest.java:reverseAndCall_endInEitherOrder`; `AaSuspendReasonsTest.java:bothReasonsSurviveSessionEndAndRebind_inAnyOrderOfRelease` | `aa/` (provável) |
| 07-N7 abrir/fechar Audio Studio não envia ao hardware | PARCIAL | `EqReferenceAndActivityTest.java:restoreNeverRunsByItself_noAutoReapply` (restauração não roda sozinha; abertura de tela não é testada diretamente) | `media/NwdEqReference`, `screens/audio/` |
| 07-N8 BT NWD mudo não é problema do DSP | EXISTE | `SourceStatusTest.java:bluetoothAndRadioNeverShowDspActive` | `SourceStatus` |

## Domínio V (volante)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| V1 positiva: observador/JSONL fiel | PARCIAL | `keys/KeyEventExportTest.java:malformedInputsNeverThrowAndExportAsAusenteOrQuestion` (export, sem JSONL fiel completo) | `keys/KeyEventExport` |
| V1 negativa: unknown/duplicado/replay sem ação | EXISTE | `KeyEventExportTest.java:duplicateWithin20msIsMarkedAndNotForwarded`; `KeyEventAdapterTest.java:productionMapIsDisabled_noEventIsForwarded_butAllAreLogged` | `KeyEventAdapter` |
| 08-N1 dois toques >20ms não perdidos | EXISTE | `KeyEventExportTest.java:twoLegitimateTapsBothExportedAndForwarded`; `KeyEventAdapterTest.java:doubleDelivery_isDuplicate_butTwoRealTapsBothPass` | `KeyEventAdapter` |
| 08-N2 duplicata em 20ms suprimida | EXISTE | `KeyEventExportTest.java:duplicateWithin20msIsMarkedAndNotForwarded` | `KeyEventExport` |
| 08-N3 long press no máximo uma ação | EXISTE | `KeyEventAdapterTest.java:repeatSuppressed_forwardsOnlyTheFirst_andLongPressFiresOnce`; `KeyEventExportTest.java:suppressRepeatsDoesNotFireSecondTap` | `KeyEventAdapter` |
| 08-N4 fonte muda no meio da pressão | EXISTE | `KeyEventAdapterTest.java:pressMidSourceSwitch_isRoutedByCurrentActiveSource` | `KeyEventAdapter` |
| 08-N5 mesmo código em tipos diferentes só aceita par validado | PARCIAL | `KeyEventAdapterTest.java:validatedClick_forwardsOneIntentAsSteeringToActiveSource`; `missingOrWrongTypedExtras_areLoggedAsReceived` (sem caso de código igual em tipo diferente) | `KeyEventAdapter` |
| 08-N6 rádio já mudou estação: sem segundo NEXT | FALTA | — | provável: roteador de volante |
| 08-N7 chamada: atender/desligar sem inferência | PARCIAL | `NwdMediaGuardTest.java:btDiscarSoNumeroValidoEAtenderDesligarSoEmChamada` (BT NWD, não volante) | `NwdMediaGuard` |
| 08-N8 sem captura: `SteeringKeyMap.disabled()` sem roteamento | EXISTE | `KeyEventAdapterTest.java:productionMapIsDisabled_noEventIsForwarded_butAllAreLogged`; `KeyEventExportTest.java:productionMapForwardsNothing` | `SteeringKeyMap` |
| 08-N9 replay/fake não vira origem FIELD | EXISTE | `KeyEventExportTest.java:provenanceDefaultsToSimulatedAndOnlyFieldClearsIt` | `KeyEventExport` |
| 08-N10 receiver ausente/revogado não falha Home | FALTA | — | provável: receiver de teclas |

## Domínio U (UI honesta, layout)

| Prova | Status | Teste existente (arquivo:método) | Classe de produção |
|---|---|---|---|
| U1 positiva: estado+fonte+grau no AA/Dividido | EXISTE | `vehicle/BoardProvenanceTest.java:liveRaiseNamesSourceAndOwnGradeNotTheNeighbours`; `splitAndAaShareTheSameSourceText` | `vehicle/Board*` |
| U1 negativa: stale/sem fonte/simulado honestos | EXISTE | `BoardProvenanceTest.java:staleRaiseKeepsStateFirstThenSourceAndGrade`; `simulatedNeverBecomesRaise`; `missingIsNoDataAndSplitSaysSo`; `splitMarksStaleSourceAndOtherOrigins` | `vehicle/Board*` |
| U2 positiva: menus, fonte 1.2, 1024x600 | PARCIAL | `BoardProvenanceTest.java:tagsFitThreeLinesInEveryCombination` (só tags); `AaViewportTest.java:recorteDoMioloCentrado` (viewport, não menus) | `vehicle/`, `widget/` |
| U2 negativa: ré/call/menu/Voltar sem sobreposição | FALTA | — (só AVD/androidTest) | `screens/` |

## FALTA viável offline (priorizada)

1. **B3 signer CI diferente recusa update** — `tests/test_release_signer.py` (novo). Comparar assinante/SHA-256 do APK candidato com referência do repo, sem expor chave. Python puro.
2. **B1 corte ADB, SIGCONT, segundo PID** — `tests/test_legacy_snapshot.py` (estender). Fixtures de WAL interrompido e PID concorrente.
3. **B2 `run-as` erro não autoriza apagar dados** — `tests/test_backup_policy.py` (estender). Simular erro de `run-as` e exigir recusa.
4. **05-N9 falha do adaptador não quebra AA/NWD** — `android/app/src/test/java/br/os308/shell/ObdIsolationTest.java` (novo). Falha de `Obd2VehicleProvider` com fakes de AA/NWD.
5. **S3 voz/guia com DSP** — `android/app/src/test/java/br/os308/shell/player/MediaDspVoiceTest.java` (novo) ou extensão de `android/audiodsp/src/test/java/br/os308/audiodsp/DspChainTest.java`.
6. **08-N10 receiver ausente/revogado não falha Home** — `android/app/src/test/java/br/os308/shell/keys/KeyEventReceiverTest.java` (novo).
7. **08-N6 rádio já mudou estação: sem segundo NEXT** — `android/app/src/test/java/br/os308/shell/keys/SteeringRouterTest.java` (novo; confirmar classe roteadora antes).

Fora da lista (bloqueio AVD, não teste JVM): **U2 negativa** (menus/overlap em 1024x600, fonte 1.2), que exige emulador API 25 via `androidTest`.

Reforço PARCIAL sugerido: C2 unidade errada e séries comparáveis (`MyTripModelTest`); 08-N5 par de código validado; 07-N5 voz no DSP.

## Totais

| Status | Contagem |
|---|---|
| EXISTE | 44 |
| PARCIAL | 13 |
| FALTA | 8 |
| Total | 65 |

Observação: `android/aaengine/src/test` inexistente; provas de AA rodam só em `android/app/src/test`. Classes marcadas "provável" não foram confirmadas no código-fonte.


> **Nota do coordenador (2026-12-08):** esta auditoria (Haiku, baixo esforço) tem erros verificados:
> - B1 "corte ADB/SIGCONT/segundo PID" já tem testes em `tests/test_legacy_snapshot.py` (`test_cont_not_executed_rejected`, `test_a6_05_*`) e no ensaio AVD da V5;
> - `android/aaengine/src/test` existe.
>
> Cada FALTA é tratada como hipótese, e o executor confirma por teste que falha antes do patch.
