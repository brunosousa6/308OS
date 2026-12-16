# Contrato do evento de volante — ROM 1.0.0 (datado 2026-12-16)

Estado: **ACEITO para encanamento (T04)**, semântica de duplo toque **PENDENTE de campo**.
Fonte do esquema: `docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CONTRATOS/wheel_event.schema.json`.

## Campos
Obrigatórios: `schema`, `eventId`, `monoMs`, `source`, `keyCode`, `keyType`, `provenance`, `role`.
Opcionais: `downTimeMs`, `phase`, `physicalPressId`, `reason`, `routeDecision`.

- `source`: `NWD_BROADCAST` | `ANDROID_KEYEVENT` | `MCU_FRAME` | `SIMULATED`.
- `role`: `AA` | `FM` | `BT_NATIVE` | `LOCAL` | `CALL` | `UNKNOWN`.
- `phase`: `UNKNOWN` | `DOWN` | `UP` | `LONG`.
- `provenance`: `FIELD` | `SYNTHETIC` | `REPLAY` | `UNKNOWN`.

## Regras fixadas
1. **`phase = UNKNOWN` para eventos `NWD_BROADCAST`.** O log de campo de 2026-12-15 mostra eventos de volume idênticos a cada 164–241 ms, sem campo de fase. Segurar a tecla e dar dois toques rápidos têm o mesmo tempo. Nenhum código pode deduzir `DOWN`/`UP`/`LONG` desse fluxo.
2. **Semântica atual preservada:** 2 toques em menos de 350 ms resultam em 1 ação (`KeyEventAdapterReplayTest`, T03a). A regra "2 toques = 2 ações" (WH-22) espera uma captura com o carro parado. Até lá ela fica atrás de uma chave **desligada**.
3. **AIDL só por acréscimo:** os métodos existentes de `IAaEngine`/`IAaEngineCallback` mantêm ordem e assinatura. Os novos métodos vão no fim. Clientes antigos seguem funcionando.
4. **Um único dono de rota.** `MediaKeyRoutingPolicy`/`KeyDebouncePolicy` da engine continuam sendo a única decisão no lado AA. O Shell não reenvia NEXT/PREV com A2DP conectado (vc53).
5. **Volume OEM nunca é trocado pelo AA** sem prova de quem é o dono.
6. Eventos `SYNTHETIC`/`REPLAY` nunca são gravados como `FIELD`.
