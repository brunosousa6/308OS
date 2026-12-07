# Estabilidade do ELM327 — análise da sessão de campo 2026-12-06

> **Correção 2026-12-07 (STAB-00):** a expectativa de `A6` (CAN 11 bit) e a sugestão de fixar `ATSP6`/`ATSPA6` em H1 estão **superadas**. Em campo (07/12, 0.6.2, `diagnostics/session_20261207_field062/RESULTADOS.md`, C-00e) o `ATDPN` após o 1º DATA retornou **`A5`** = seleção automática do protocolo 5 (ISO 14230-4 KWP fast init), não CAN. É 1 de 3 conexões planejadas: não fixar protocolo; `obd_fixed_proto` segue desligado. O texto abaixo é mantido como histórico.

Dados: `docs/research/ELM_TIMELINE_20261206.md` (agregados gerados por `tools/field_timeline.py`; o CSV por transação fica em `diagnostics/session_20261206_101445/elm_timeline.csv`, fora do Git).

## Fatos (confirmados nos logs)
- 3415 transações, 3118 de PID. DATA 1366 (44%), NO DATA 1626, SEARCHING 65, TIMEOUT 18.
- 30 blocos de perda (≥3 PIDs seguidos sem DATA); duração mediana 32 s, máx 267 s.
- **Não periódico** (CV dos intervalos 1,54). Não há número fixo de consultas antes da queda.
- O PID que abre o bloco varia; 010B (MAP) abre 9/30, mas é também o PID mais consultado. Não há evidência forte de "PID venenoso".
- **Quase todo bloco longo contém `SEARCHING...`** (65 ocorrências): o ELM está em protocolo automático e refaz a busca de protocolo depois de NO DATA em sequência.
- **`ATDPN` após reinit devolve sempre `A0`** (21/21): automático e *protocolo ainda não determinado*. O código lê o ATDPN logo depois do reinit, antes da primeira resposta da ECU, então nunca descobre o protocolo real nem o fixa.
- NO DATA chega em ~400 ms (mediana), abaixo do ATSTC8 (~800 ms) configurado: o clone pode estar ignorando/limitando o ATST ou respondendo NO DATA por outro motivo (provável, não verificado).
- O eco `ATST19` aparece antes do `ATE0` em 14 inits: resto de comando anterior no buffer do clone → dessincronização de prompt após ATZ (confirmado no log; a causa exata é provável).
- 8 linhas de crash do `gocsdk_xr829` no conjunto (inclui 12-05 e 12-06), 147 mudanças de `key_bt_state`.

## Hipóteses (prováveis, não verificadas)
1. **H1 — busca automática de protocolo (mais forte).** Com `ATSP0`, um surto de NO DATA faz o ELM voltar a `SEARCHING`, que leva segundos e às vezes falha (UNABLE TO CONNECT) até o reinit. Variante offline: ler `ATDPN` **depois do primeiro DATA** (esperado `A6`, ISO 15765-4 CAN 11 bit 500 kbit/s, *não verificado*) e fixar com `ATSP6`/`ATSPA6`. Isso é **comando novo para a guarda** → fica atrás de chave desligada por padrão; só liga após decisão/medição em campo.
2. **H2 — dessincronização de prompt após ATZ** (eco `ATST19`): drenar até `>` com prazo antes de enviar o próximo comando já é feito no reinit; confirmar que o init completo também drena.
3. **H3 — ECU sonolenta/gateway**: blocos com NO DATA rápidos e sem SEARCHING (ex. 10:39:40, 129 s, 40 NO DATA, 0 reinit) sugerem ECU/gateway parando de responder sem perda do Bluetooth. Sem ação offline além do modelo no Digital Twin.

## Próximos passos offline
- Digital Twin: modelos de clone (perde comunicação após N consultas; Bluetooth vivo mas ECU muda; NO DATA rápido; resposta fragmentada; prompt atrasado; ECU temporariamente indisponível; recuperação só após reinit; protocolo auto que entra em SEARCHING).
- Variante H1 atrás de chave (padrão desligado), com testes no Twin.
- Reexecutar `tools/field_timeline.py` em cada nova sessão de campo e comparar.
