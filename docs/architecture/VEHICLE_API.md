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
| `obd2` | 🧩 esqueleto + decodificador testado | ELM327 BT/Wi-Fi, PIDs SAE J1979 modo 01 | independe da central; Torque/TouchScan já usam um adaptador |
| `nwd` | ⛔ bloqueado | dados que o MCU/caixa CAN já fornecem aos apps NWD | protocolo desconhecido (NWD_REVERSE_ENGINEERING.md) |

## Sinais
Veja `vehicle_api.json`: velocidade, rpm, temperaturas, carga, acelerador, combustível, bateria, MAF, consumo
(instantâneo/médio, estimado), autonomia, viagem, hodômetro, marcha, ré, portas, luzes, freio de mão, DTC e alertas.
Eventos previstos: `steering_key`, `reverse_changed`, `illumination_changed`.

## Evolução
1. Provider OBD-II real (SPP Bluetooth), opcional e independente da NWD.
2. Provider NWD de leitura a partir das evidências (broadcasts/Binder).
3. Na ROM: serviço de sistema `os308-vehicle` expondo a API por Binder a outros apps (AIDL próprio).
