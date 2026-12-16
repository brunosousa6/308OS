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
2. **Toques consecutivos (UD-08s, decisão do proprietário em 2026-12-16; substitui a regra T03a de "2 toques < 350 ms = 1 ação").** Um toque dá uma ação. Dois toques intencionais dão duas ações. A decisão é tomada num lugar só, `WheelGesturePolicy` no Shell:
   - **Duplicata:** o mesmo `eventId`, ou o mesmo código chegando por outra entrega em até `DUP_MS` (40 ms). É descartada.
   - **Teclas de faixa e chamada** (NEXT, PREV, PLAY/PAUSE, CALL, ENDCALL): todo toque separado por mais de `DUP_MS` gera uma ação.
   - **Tecla segurada (heurística):** a partir do 3º evento seguido do mesmo código com cadência menor que 260 ms, os eventos de faixa e chamada são descartados como repetição. Segurar a tecla pula no máximo 2 faixas.
   - **Volume:** nunca é suprimido. Cada evento é um passo do OEM.

   O Shell manda ao AA uma identidade única por gesto. Com isso o `KeyDebouncePolicy` decide pela identidade, e a janela de 600 ms vale só para entregas sem identidade. A captura com o carro parado (WH-22) confirma se NEXT e PREV repetem quando a tecla é segurada. As chaves `wheelDoubleTapAsTwo` (motor AA) e `wheel_typed_bridge` (Shell) passam a vir ligadas e continuam servindo para reverter.
3. **AIDL só por acréscimo:** os métodos existentes de `IAaEngine`/`IAaEngineCallback` mantêm ordem e assinatura. Os novos métodos vão no fim. Clientes antigos seguem funcionando.
4. **Um único dono de rota.** `MediaKeyRoutingPolicy`/`KeyDebouncePolicy` da engine continuam sendo a única decisão no lado AA. O Shell não reenvia NEXT/PREV com A2DP conectado (vc53).
5. **Volume OEM nunca é trocado pelo AA** sem prova de quem é o dono.
6. Eventos `SYNTHETIC`/`REPLAY` nunca são gravados como `FIELD`.
