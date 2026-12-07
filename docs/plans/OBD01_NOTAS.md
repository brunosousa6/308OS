# OBD-01 — notas (estabilidade por camada)

Base: main 1f1526e. Classificação: **confirmado** = lido no código/teste; **provável** = inferido; **não verificado** = depende de campo.

## Já existia (provado, nenhuma mudança)
- Item 3 (parser): `ElmSession.hexLineFor/parseReply` só aceitam linha `41<PID>` do PID pedido; `ElmSessionSyncTest.respostaDeOutroPidOuModoNuncaViraDadoDoPidPedido`, `respostaFragmentadaEPromptNoFimFechamATransacao`, `semPromptNadaNovoEEnviadoERespostaTardiaNaoContaParaOProximo`, `respostaAtrasadaAposTimeoutEDrenadaAntesDoProximoComandoSemNovoATZ`, `bufferExcedidoDescarta...`. Máquina IDLE/WAITING/DESYNC/RECOVERING com `strictPrompt`. Confirmado.
- Item 6 (timeouts): transporte = `TimedConnect`/`BluetoothTransport` (connect e abandono/quarentena em `ObdLink`); ELM = `ElmSession.timeoutMs/initTimeoutMs/searchTimeoutMs`; ECU = `ATSTC8` do init (800 ms) + `NO DATA`/`UNABLE TO CONNECT` classificados. Já separados; nenhum valor alterado (uma variável por experimento).
- Item 7 / P0 do REVIEW_20261206_CALLSTATE: cancelamento pegajoso antes do `sock.connect` já corrigido em main (`TimedConnect.armAbort/call`, `BluetoothTransport.armAbortForCall`; testes `CallAbortConnectTest`, `ObdCallAsyncTest`). Não retocado.
- Item 4 (ATDPN): `identifyProtocol` só após o 1º DATA, uma vez por conexão, memória `ObdProtocolMemory` com `obd_fixed_proto` desligado; `ObdProtocolTest`. Nada de ATSP6/fixação.
- Item 5 (perfil): `ObdScheduler` já tem FAST = 010C/010D/010B a cada passada; temp 0105 é lenta (a cada 10), protegida contra silenciamento; MEDIUM (010F/0104/0111) a cada 3; extras só se declarados. Não alterado: subir 0105 ao ciclo rápido aumentaria taxa (proibido) e 0105 varia devagar. **Pendência de arquitetura:** "velocidade OBD só como fallback de CAN válido" exige o provedor saber se o NWD/CAN está válido (acoplamento entre provedores, fora do meu escopo); hoje 010D roda sempre (custo ~1/3 da cadência rápida).

## Novo (esta entrega)
- `ObdRequestLog` (anel 64, só memória): cmd/PID, início/fim, resposta sanitizada (ASCII, 48 chars), classe (`DATA/NO DATA/TIMEOUT/...`), protocolo ATDPN da conexão (`-` até confirmar), motivo de recuperação na 1ª entrada seguinte (`reinit_adaptador`, `reinit_desync_atz`, `fecha_socket_timeouts`, `fallback_auto`). Alimentado pelo tracer da `ElmSession` (agora em todo transporte; o `Log.d` raw continua só no real). Getter: `Obd2VehicleProvider.requestLog()`.
- `ObdLayers` + `Obd2VehicleProvider.layers()`: transportOpen / elmResponding / protocolConfirmed(+protocolId) / validPids (PIDs com DATA na janela de 10 s) / live + lastValidAgeMs. `level()` devolve `sem_transporte | transporte_aberto | elm_sem_sinal | protocolo_sem_sinal | ao_vivo`.
- Allowlist (`ObdGuard`) intocada; nenhum comando novo enviado.

## Metas físicas propostas (baseline 2026-12-07, field062: DATA mediana 439 ms, p90 569, máx 1317, n=590; NO DATA n=184; 1º DATA ~17 s após o start do processo; ok/partial alternando 5-20 s; no_data→reinit→no_ecu→ok em ~22 s)
Provisórias; a validar contra a próxima baseline, sem limite universal para KWP:
- Tempo até 1º DATA (carro ligado, app já instalado): <= 20 s (baseline 17 s), nas 3 conexões.
- Maior lacuna sem DATA de 010C com motor girando: <= 30 s (baseline: ~22 s no episódio de 07:56) e no máximo 1 reinit por conexão.
- Taxa válida: 010C e 010D >= 0,5 DATA/s cada (baseline ~2,3 PIDs/s totais ÷ 3 rápidos ≈ 0,7/s); 010B >= 0,4/s; 0105 >= 1 a cada 15 s.
- ATDPN=A5 em 3 conexões independentes antes de qualquer discussão de fixação (hoje 1/3).
- Sem regressão: zero ATZ em laço; chamada/AA sem OBD escrevendo durante CALL_ACTIVE.

## Riscos
- `layers().validPids` usa `ObdPidMetrics.ageMs` (desde o último DATA); inclui PIDs não rápidos até a janela de 10 s (0105 lento pode sair da contagem entre leituras; `live` não depende disso).
- O registro guarda resposta bruta sanitizada (sem PII; pode conter VIN só se algum comando mode 09 existisse; a allowlist atual não o envia).
