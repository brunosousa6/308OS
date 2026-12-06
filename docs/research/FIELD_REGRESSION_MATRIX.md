# Matriz de regressão de campo (falha de campo -> teste)

Fonte das falhas: `docs/research/FIELD_ROOT_CAUSES.md` e `STATUS.md`. Frente A, rumo à 0.9.0. Linha de base antes desta etapa: 2049 testes,
0 falhas; depois: **2061 testes, 0 falhas** (`./gradlew testEvalDebugUnitTest`, todos os módulos). Tudo é SINTÉTICO/simulado: os testes
provam o comportamento do código do Shell sob a falha, não que o adaptador, o telefone ou a central físicos tenham ficado estáveis.
Cobertura de teste não é validação no carro (ver `docs/PHYSICAL_VALIDATION_QUEUE.md`).

Legenda de status: **coberto** (teste direto), **coberto + longa duração** (também no harness), **parcial** (lado do Shell coberto, causa
externa não reproduzível offline), **sem teste** (justificado).

## Matriz

| # | Falha de campo | Teste(s) de regressão | Status |
|---|---|---|---|
| 1 | GOC: vaga SPP presa ("all clients are connected") ao conectar antes da pilha subir (mcu_state 0->1) | `vehicle/GocSppGateTest` (8); `ObdLinkScenariosTest.vagaSppPresaPorTextoDaGocViraCausaTipadaEPrazoDe30s`, `accRapidoLigaDesligaNaoConectaAntesDaUltimaGraca`, `gracaPosAccSobreviveARecriacaoMesmoComUptimeAlto`, `novaGeracaoEncurtaAQuarentena...`; `BtLinkScenariosTest.vagaSppPresaAllClientsAreConnectedEClassificadaSemDependerDoTexto`; harness (ciclo de ignição 1->0->1 a cada 10 min) | coberto + longa duração |
| 2 | Connect pendente/preso (RFCOMM 76 s), escrita presa 23 s | `BtLinkScenariosTest.connectPresoPor76s...`, `escritaPresaPor23s...`, `resultadoDeGeracaoAntigaEDescartadoEFechado`; `ObdLinkScenariosTest.operacaoPendenteVaiParaBlocked...`, `abandonadaSaiDeBlocked...`, `quarentenaDobraACadaAbandono...` | coberto |
| 3 | Crash nativo `gocsdk_xr829` na ligação HFP com SPP aberto | `ObdLinkScenariosTest.chamadaHfpComFlagDesligadaNaoMudaNada`, `chamadaHfpComFlagLigadaPausaSemDerrubarSocket...` | parcial (pausa do OBD na chamada coberta; o crash nativo da GOC não é do Shell) |
| 4 | Broken pipe (GOC fechou o socket) e reconexão imediata que prende a vaga | `ObdLinkScenariosTest.gracaPosBrokenPipeSobreviveARecriacaoDoProvedor`, `semHerancaOProvedorNovoNaoSabeDaGraca`; `BtLinkScenariosTest.brokenPipeNoConnectSeguroNaoTentaOInseguro`, `escritaComSocketQueRecusaViraTransportComCausaPeerClosed`; harness (Broken pipe + `inheritReleased` a cada ciclo) | coberto + longa duração |
| 5 | EOF do adaptador | `BtLinkScenariosTest.eofDoAdaptadorViraCausaTipadaEFechaOEnlace`, `eofNoConnectSeguroNaoTentaOInseguro` | coberto |
| 6 | ELM: UNABLE TO CONNECT / STOPPED / NO DATA / lixo | `ElmSessionSyncTest.stoppedUnableToConnectNoDataELixoNuncaViramDado` e demais (15); `ObdLinkScenariosTest.adaptadorSincronizadoNaoImplicaEcuRespondendo`; harness (modo "lixo") | coberto + longa duração |
| 7 | ELM: timeout, resposta atrasada, fora de sincronia (sem prompt) | `ElmSessionSyncTest.semPromptNadaNovoEEnviadoERespostaTardiaNaoContaParaOProximo`, `retryAposTimeoutSoComPromptConfirmado`; `ObdDesyncProviderTest` (4: ATZ isolado após 5 s); `ObdLinkScenariosTest.deadlineGlobalDaPassada...`; harness (resposta atrasada além do prazo) | coberto + longa duração |
| 8 | ELM mudo / orçamento de recuperação / reinit sem laço apertado | `ObdLinkScenariosTest.reinitSemRespostaFechaOTransporte...`, `orcamentoDeRecuperacaoLimitaReinitsEmDezMinutos`; `ObdProfileReplayTest` (30 min, 8 h, janelas de silêncio, perfil 420/580 ms) | coberto + longa duração |
| 9 | CONNECTED sem adaptador verificado ("?" ou ATZ sem resposta) | `ObdLinkScenariosTest.conectadoSoComAdaptadorVerificado...`, `adaptadorQueSoDizPontoDeInterrogacaoNaoEVerificado`, `ecuRespondendoMarcaEcu...` | coberto |
| 10 | Reinstalação/recriação do provedor reconecta na hora (campo 2026-12-05) | `ObdLinkScenariosTest.graca...SobreviveARecriacao...`; harness (`inheritReleased` a cada 10 min: nenhuma abertura/escrita na graça de 15 s) | coberto + longa duração |
| 11 | Vazamento de thread de coleta (`obd2-poll`) | `FaultInjectionLongRunTest.obdPollThreadRealNaoVazaDepoisDeCloseERelease` (thread real, 5 ciclos) + comparação `getAllStackTraces` antes/depois em todas as execuções longas | coberto (novo) |
| 12 | AA: sessão antiga/lixo antes do VERSION_RESPONSE ("Invalid cleartext header", ~55 s) | `aaengine` `StaleUsbDrainTest` (7), `VersionResponseResyncTest` (13: lixo, limites, fluxo aleatório, leitura partida) | coberto (a medida de ~55 s em campo com 0.5.2 segue **não verificada**) |
| 13 | AA: reinstalação mata o processo sem ByeBye / preparação para atualização | `aaengine` `UpdatePrepareTest` (11: ordem retenção/espera, TTL, teardown, prazo); `EmbeddedAaUpdateHoldTest` (13); `AaImmersiveAndPrepareTest` (junção AA+OBD, receptor) | coberto |
| 14 | AA: morte do `:aa` volta à Home sem crash e religa sob demanda | `EmbeddedAaProjectionTest.mortoDoProcessoAaVoltaHome...`, `mortoDuranteIdleNaoViraDesconectado`; harness (morte a cada 2 min, morte repetida, troca de projeção) | coberto + longa duração |
| 15 | AA: callback tardio do motor depois da morte (RUNNING/CONNECTING/ERROR) deixaria CONNECTED sem engine | `AaStaleEngineCallbackTest` (3, **novo**); harness (callback tardio em cada ciclo, invariante "CONNECTED/CONNECTING implica Binder ligado") | coberto (ver "Bug" abaixo) |
| 16 | AA: botões do Android visíveis sobre a projeção (imersão) | `AaImmersiveAndPrepareTest` (flags, reaplicação sem laço) | parcial (flags testadas; efeito visual só no carro) |
| 17 | CAN: dado velho publicado como atual / sem quadro / vínculo caiu | `NwdCanProviderTest` (desatualizado, ausente, sem quadro, link perdido), `NwdCarMergerTest`, `NwdTripFrameTest`; harness (quadros 1 Hz, silêncio, vínculo cai, quadro tardio carimbado 90 s antes) | coberto + longa duração |
| 18 | CAN/Raise: quadros 0x33-0x35 (escala/endian) | `toolkit raise-correlate` + `NwdTripFrameTest` (fixtures sintéticas) | parcial (captura real não feita) |
| 19 | Áudio: rotas FM e Bluetooth da NWD | -- | sem teste (rotas não mapeadas; não verificado) |
| 20 | GPS NATIVE THREAD com CPU alto no `system_server` | -- | sem teste (processo do sistema, fora do código do Shell) |

## Harness de injeção de falhas (novo)

`android/app/src/test/java/br/os308/shell/FaultInjectionHarness.java` + `FaultInjectionLongRunTest.java` (9 testes). Um único `FakeMono`
comanda tudo (agenda de eventos e "pollers" em tempo virtual, nenhum sleep real; 8 h virtuais em < 1 s reais).

- `ObdRig`: `Obd2VehicleProvider` sobre `FaultCar` (CarSim com modos lixo / resposta atrasada / Broken pipe) + `FakeMcu` (mcu_state e
  uptime no relógio virtual). Ciclo de 10 min: lixo 20 s, atraso 15 s, Broken pipe 12 s, ignição 0 por 60 s e volta a 1, recriação via
  `inheritReleased`. Invariantes por passada: nada abre/escreve com a central em espera nem na graça de 20 s (acordar) ou 15 s (recriação);
  LIVE só com idade <= limite; reinits <= orçamento; contadores provam que o gate foi realmente exercitado.
- `AaRig`: `ProjectionHub` + `EmbeddedAaProjection` + `FakeEngine` com `Timing` virtual. Ciclo de 2 min: conecta, RUNNING, morte do `:aa`,
  RUNNING/CONNECTING tardios, morte repetida, religa, troca de projeção. Invariante: CONNECTED/CONNECTING só com Binder ligado.
- `CanRig`: `NwdCanProvider` + `FakeLink`: nunca publica velocidade com quadro > 30 s, nem depois de queda do vínculo; quadro velho tardio ignorado.
- Vazamento: `getAllStackTraces` antes/depois (threads `obd*/aa*/nwd*/elm*/bt*/308*` ou não-daemon novas).

## Bug real encontrado (frente A, item 4)

`onEngineState(RUNNING)` entregue depois de `onEngineDied()` deixava a `EmbeddedAaProjection` em CONNECTED sem Binder (`engine.bound()`
falso): a tela mostraria "conectado", pediria Surface e enviaria toque a um motor inexistente. Teste que falhou antes
(`AaStaleEngineCallbackTest`, 2 de 3 falhas) e passa depois. Em produção o `AndroidAaEngine.post()` já descarta o callback se `live == null`
(garantido por `unbind()`), então o caminho só ocorria se o callback fosse processado com um novo Binder já ligado (religa rápida) ou por
outro `Engine`; o risco era latente. Correção mínima: `EmbeddedAaProjection.onEngineState` ignora notificações quando `!engine.bound()`
(defesa em profundidade na máquina de estados).

## Observação (não corrigida, sem impacto de segurança)

`Obd2VehicleProvider.lastInfo()` é `null` num provedor recém-criado enquanto espera a graça herdada (`holdBlocked` retorna antes de
publicar). O laço de coleta já trata null; a bancada de teste também. Quem consumir `lastInfo()` na UI deve tolerar null.

## Lacunas restantes

- Nenhum teste de instrumentação real (Binder/Handler do `AndroidAaEngine.post()`): só a máquina de estados na JVM.
- Harness do AA não compõe o `:aa` real nem o drain de USB (cobertos nos testes unitários do módulo `aaengine`, em outro processo).
- Áudio FM/BT e GPS: sem dados de campo para virar teste.
- Tempo real de handshake do AA (~55 s) e estabilidade do ELM físico: só se medem no carro.
