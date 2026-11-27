# VEHICLE_API — 308 Vehicle API

Contrato único em `vehicle-api/vehicle_api.json` (v0.1.0), com duas implementações: Java (`android/.../vehicle`) e Python (`toolkit/vehicle.py`).
A paridade é testada nos dois lados (`VehicleTest.simulatedMatchesPythonModelAtFixedTimes`, `test_parity_with_java_model`).

## Regras
- **Somente leitura.** Não existe nenhum método de escrita.
- Todo snapshot traz `timestamp_ms`, `source` e `simulated`. Sinal indisponível vale `null`, nunca um valor inventado.
- Os alertas são derivados localmente (motor ≥ 110 °C, bateria < 11,8 V, combustível < 10 %, porta aberta, DTC).

## Provedores
| id | Estado | Fonte | Observações |
|---|---|---|---|
| `simulated` | ✅ implementado | ciclo sintético de 240 s | determinístico; demonstra porta-malas aberto parado |
| `obd2` | 🧩 Python: provider ELM327 (TCP/serial/replay) testado só com transcrições SIMULADAS · Java: esqueleto + decodificador | ELM327 BT/Wi-Fi, PIDs SAE J1979 modo 01 | independe da central; Torque/TouchScan já usam um adaptador |
| `twin_replay` | ✅ implementado (Java + Python) | cenários JSON SIMULADOS (`simulation/twin/scenarios`) | Digital Twin: replay determinístico, sempre `simulated: true` (ver seção abaixo) |
| `nwd` | ⛔ bloqueado | dados que o MCU/caixa CAN já fornecem aos apps NWD | protocolo desconhecido (NWD_REVERSE_ENGINEERING.md) |
| `none` | ✅ implementado | nenhuma | "Nenhuma fonte (indisponível)": `read` devolve null e a API publica o snapshot "sem dados". **Padrão do flavor launcher** (sem fonte real validada) |
| `manual_sim` | ✅ somente flavor `eval` (`BuildConfig.SIM_PANEL`) | painel SIMULADO (Ajustes/Diagnóstico) | `ManualSimSource`: portas, tampa/capô, faróis/setas, velocidade, RPM, ré, 8 setores de estacionamento, perda de comunicação, stale, reset. Sempre `simulated: true`; nunca registrado no launcher |

## Sinais
Veja `vehicle_api.json`: velocidade, rpm, temperaturas, carga, acelerador, combustível, bateria, MAF, consumo
(instantâneo/médio, estimado), autonomia, viagem, hodômetro, marcha, ré, portas, luzes, freio de mão, DTC e alertas.
Eventos previstos: `steering_key`, `reverse_changed`, `illumination_changed`. Replay de cenários: seção *Digital Twin*.

## OBD-II (ELM327) — Python (`toolkit/obd_elm.py`)
- **Somente leitura (ADR-004):** lista fechada de comandos, aplicada em `ElmTransport.send_line` (nenhum caminho ao fio a contorna):
  AT de init `ATZ ATE0 ATL0 ATS0 ATH0 ATSP0` e modo 01 com os PIDs do decodificador (`04 05 0C 0D 0F 10 11 2F 42 46`).
  Qualquer outro (04 apagar DTC, 08, 2F, 3B, 22, 0100, ATRV…) levanta `BlockedObdCommand` antes de qualquer E/S. Sem PIDs proprietários PSA.
- **Transportes:** `TcpTransport` (ELM327 Wi-Fi; padrão típico 192.168.0.10:35000), `SerialTransport` (só com `pyserial`, opcional), `ReplayTransport` (transcrições `simulation/obd/*.txt`, cabeçalho `# SIMULADO` obrigatório).
- **Tolerância:** eco, prompt `>`, `SEARCHING...`, `NO DATA`, `?`, `STOPPED` (retry), `UNABLE TO CONNECT`, respostas sem espaços (ATS0), várias linhas/ECUs, fragmentação; timeout (2 s) e 2 retries.
- **Snapshot:** mesmos campos/unidades do contrato (sinais não lidos = `null`, `gear` = `"?"`, `dtc_count` não lido) + campo extra `obd` (status, PIDs ok/falhos, adaptador). `simulated: false` somente com transporte real; replay => `simulated: true`, `source: "obd2_elm327_replay"`.
- **CLI:** `python -m toolkit --obd-replay simulation/obd/happy_path.txt vehicle|serve`. Conexão real exige flag explícita `--obd-host HOST [--obd-port 35000]` e **NÃO FOI TESTADA EM HARDWARE** (nenhuma conexão real nesta fase).
- **Não verificado:** comportamento com adaptadores reais/clones, tempos de resposta, suporte real de PIDs (0x2F, 0x42, 0x46) no 308, valor de `01 05`/`01 0F` etc. na ECU Peugeot.

## Digital Twin — replay de cenários (SIMULADO)
Código: `toolkit/twin.py` (Python) e `br.os308.shell.vehicle.TwinScenario` / `TwinReplayProvider` (Java). Fixtures compartilhadas: `simulation/twin/scenarios/*.json` + `simulation/twin/expected.json`, geradas por `simulation/twin/gen_scenarios.py` (`--check` nos testes). Os valores esperados vêm do **plano** do gerador, não do motor. Ids, unidades e faixas vêm do contrato (`vehicle_api.json`; seção `twin` para os sinais extras e o canal adjacente).

**Formato `308os.twin-scenario/1` (JSON, UTF-8).** Cabeçalho: `schema`, `id`, `description`, `simulated` (se presente tem de ser `true`: cenário com `false` é recusado), `origin` padrão, `stale_timeout_ms` (padrão 3000 = `rules.staleness_ms`), `duration_ms`, `signals` (declaração por sinal: `type` float|bool|enum, `unit`, `min`/`max` ou `values`, `stale_ms` opcional que sobrepõe o timeout), `events` e `adjacent_events`.
Evento de telemetria: `{"t_ms": int>=0, "signal": id, "value": v | "state": "unavailable", ["unit"], ["origin": simulated|replay|obd|nwd], ["quality": good|estimated|suspect]}`. `t_ms` é relógio **relativo** em ms (nunca absoluto). Sinais: `speed_kmh rpm coolant_temp_c intake_temp_c outside_temp_c fuel_level_pct instant_consumption_l100 odometer_km acc_on reverse doors.* lights.*` e `steering_key` (evento enum; não tem stale). `origin: "nwd"` é só um **rótulo sintético**: nenhum protocolo NWD é presumido e o provedor NWD físico segue BLOQUEADO.

**Semântica (estado em `state(t_ms)`, função pura de `t_ms`).**
| status | significado | `value` |
|---|---|---|
| `valid` | último evento tem `age_ms <= stale_ms` (inclusive **zero**: 0 km/h, 0 rpm são dados válidos) | o valor |
| `stale` | `age_ms > stale_ms`: a fonte parou de atualizar (perda de comunicação) | último valor conhecido, **marcado** desatualizado |
| `unavailable` | a fonte declarou explicitamente que não tem o sinal (`"state":"unavailable"`); não envelhece | `null` |
| `no_data` | nenhum evento recebido até `t_ms` | `null` |
O estado traz `simulated: true` **sempre** (também para eventos `obd`/`nwd`/`replay`: replay nunca é dado ao vivo), `source: "twin_replay"`, `origin`, `quality`, `unit` e `age_ms` por sinal. No snapshot da Vehicle API (provider Java/Python) só `valid` vira valor; o resto vira `null` e entra em `stale`/`unavailable`/`no_data` (Java: `VehicleSnapshot.stale/unavailable/noData`; Python: `twin.*`), e `stale` gera o alerta `STALE`. A UI não mostra dado velho como atual.

**Validação e rejeição.** Eventos ruins **não** viram estado: são ignorados e registrados em `rejects` (`list`, `index`, `reason`). Ordem de checagem (a primeira violação vence): `bad_event` (não é objeto / sem `t_ms`/`signal`), `bad_t` (não inteiro ou negativo; `1.0` e `true` não valem), `unknown_signal`, `bad_state`, `bad_origin`, `bad_quality`, `bad_unit`, `bad_type` (bool não é número; `null`, NaN/Infinity), `out_of_range`, `out_of_order` (`t_ms` menor que o último evento **aceito**; rejeitado não avança a marca; igual é aceito e vale a última do arquivo). Erros de cabeçalho/JSON levantam `ScenarioError` (Python) / `TwinException` (Java). JSON estrito: sem NaN/Infinity, chave duplicada = a última vence; arquivos lidos em UTF-8.

**Canal adjacente (fora do contrato de telemetria).** `adjacent_events` com `{"t_ms", "channel": "media_volume" (int 0..100) | "projection" (disconnected|connecting|connected), "value"}`; consulta separada `adjacent(t_ms)`; nunca aparece em `state()`/snapshot. Mesmas regras de ordem/rejeição.

**Paridade.** `tests/test_twin.py` e `TwinParityTest` leem o mesmo `expected.json` (>= 30 checkpoints, mais as rejeições exatas do `invalid_data`, incluindo eventos com duas violações que fixam a precedência) e falham se o arquivo estiver vazio/ausente. Cenários: `short_trip` (partida → movimento → parada → perda de comunicação de 13 s → retomada), `highway`, `reverse`, `shutdown` (ACC off, zero válido → indisponível), `invalid_data`.

**Gravação (Python `twin.Recorder`).** Aceita eventos fornecidos **localmente** (`ts_ms` absoluto, `signal`, `value|state`, ...), converte para tempo relativo, e redige: só sinais do catálogo passam (sem VIN/identificadores), campos extras são descartados (contados em `recorded.dropped_fields`), valores/descrição/id com padrão de VIN/MAC/IMEI/e-mail/caminho são recusados, o resultado é revalidado pelo motor. Nada é lido do carro nem enviado a rede.

**Ingestão futura (NWD/OBD real) — contrato, ainda NÃO implementado.** Um provedor real deve (1) emitir, por sinal, valor + unidade + `origin` + `quality` + relógio monotônico local convertido em `t_ms`; (2) emitir `unavailable` somente quando a fonte disser que não há valor, e **nada** (silêncio) em perda de comunicação, deixando o timeout produzir `stale`; (3) nunca preencher zero para "não sei"; (4) passar pelo mesmo `Scenario`/validação para os logs gravados (o formato é o de replay) e continuar `simulated: true` enquanto for reprodução; `simulated: false` só vale em tempo real e exige o provedor físico verificado (NWD: depende de evidências do nwd-re e de ADR própria; OBD: do transporte real já previsto em `obd_elm.py`). **Não verificado:** frequência real, timeouts adequados por sinal e disponibilidade de cada sinal no 308.

**Shell.** Em Configurações → Fonte de dados do veículo, "Replay SIMULADO — …" seleciona o provedor; a tela *Computador de bordo* mostra o cenário com a faixa SIMULADO da barra de status, "DESATUALIZADO / INDISPONÍVEL / SEM DADOS: …" e uma linha com tempo do cenário, volante, volume e projeção (canal adjacente). O cenário reinicia ao selecionar o provedor e repete em laço. Sem permissão nova.

## Evolução
1. Provider OBD-II real: Python implementado (ver seção OBD-II); falta Java (SPP Bluetooth), opcional e independente da NWD.
2. Provider NWD de leitura a partir das evidências (broadcasts/Binder).
3. Na ROM: serviço de sistema `os308-vehicle` expondo a API por Binder a outros apps (AIDL próprio).

## Fonte padrão e popup (decisão da integração)
- **launcher** (produção): fonte padrão `none` (indisponível), nunca simulado escondido. **eval** (laboratório): padrão `simulated`, sempre com a faixa SIMULADO. Trocar é um toque em Ajustes; o painel SIMULADO só existe no eval.
- `VehicleApi.refreshNow()` força uma leitura imediata mantendo UM único laço de 1 s (usado pelo painel e na retomada do Shell).
- `VehicleBodyState.fromSnapshot` lê portas, faróis, setas (`lights.turn_*`) e estacionamento (`parking.*`, níveis 0..4); null/stale/indisponível = UNKNOWN. Freio e luz de ré ficam UNKNOWN.
- Relógio: `VehicleAlertController` recebe `nowMs` no mesmo domínio de `VehicleSnapshot.timestampMs` (`System.currentTimeMillis()`); o agendamento usa `postDelayed(nextWakeMs - now)`.
- `AlertHistory` (memória do processo, máx. 50): uma entrada por borda (abertura confirmada ou dados indisponíveis), com origem, instante e marca SIMULADO; exibida em Notificações e na aba Alertas do Carro.
- Sem detecção de câmera de ré nem de app externo dentro do Shell: `cameraActive=false` (ré desconhecida já posterga o modal); app externo = Activity fora de primeiro plano (o overlay só existe no Shell).
