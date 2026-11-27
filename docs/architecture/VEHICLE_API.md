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
| `nwd` | ⛔ bloqueado | dados que o MCU/caixa CAN já fornecem aos apps NWD | protocolo desconhecido (NWD_REVERSE_ENGINEERING.md) |

## Sinais
Veja `vehicle_api.json`: velocidade, rpm, temperaturas, carga, acelerador, combustível, bateria, MAF, consumo
(instantâneo/médio, estimado), autonomia, viagem, hodômetro, marcha, ré, portas, luzes, freio de mão, DTC e alertas.
Eventos previstos: `steering_key`, `reverse_changed`, `illumination_changed`.

## OBD-II (ELM327) — Python (`toolkit/obd_elm.py`)
- **Somente leitura (ADR-004):** lista fechada de comandos, aplicada em `ElmTransport.send_line` (nenhum caminho ao fio a contorna):
  AT de init `ATZ ATE0 ATL0 ATS0 ATH0 ATSP0` e modo 01 com os PIDs do decodificador (`04 05 0C 0D 0F 10 11 2F 42 46`).
  Qualquer outro (04 apagar DTC, 08, 2F, 3B, 22, 0100, ATRV…) levanta `BlockedObdCommand` antes de qualquer E/S. Sem PIDs proprietários PSA.
- **Transportes:** `TcpTransport` (ELM327 Wi-Fi; padrão típico 192.168.0.10:35000), `SerialTransport` (só com `pyserial`, opcional), `ReplayTransport` (transcrições `simulation/obd/*.txt`, cabeçalho `# SIMULADO` obrigatório).
- **Tolerância:** eco, prompt `>`, `SEARCHING...`, `NO DATA`, `?`, `STOPPED` (retry), `UNABLE TO CONNECT`, respostas sem espaços (ATS0), várias linhas/ECUs, fragmentação; timeout (2 s) e 2 retries.
- **Snapshot:** mesmos campos/unidades do contrato (sinais não lidos = `null`, `gear` = `"?"`, `dtc_count` não lido) + campo extra `obd` (status, PIDs ok/falhos, adaptador). `simulated: false` somente com transporte real; replay => `simulated: true`, `source: "obd2_elm327_replay"`.
- **CLI:** `python -m toolkit --obd-replay simulation/obd/happy_path.txt vehicle|serve`. Conexão real exige flag explícita `--obd-host HOST [--obd-port 35000]` e **NÃO FOI TESTADA EM HARDWARE** (nenhuma conexão real nesta fase).
- **Não verificado:** comportamento com adaptadores reais/clones, tempos de resposta, suporte real de PIDs (0x2F, 0x42, 0x46) no 308, valor de `01 05`/`01 0F` etc. na ECU Peugeot.

## Evolução
1. Provider OBD-II real: Python implementado (ver seção OBD-II); falta Java (SPP Bluetooth), opcional e independente da NWD.
2. Provider NWD de leitura a partir das evidências (broadcasts/Binder).
3. Na ROM: serviço de sistema `os308-vehicle` expondo a API por Binder a outros apps (AIDL próprio).
