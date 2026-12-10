# NEXT_TASK — ROM 0.5 (atualizado 2026-12-10)

Estado: **GERADA_NAO_AUTORIZADA_PARA_FLASH**. Candidata `firmware/builds/308os-7.1-0.5-integrado/system_308os-7.1-0.5-integrado.img` = `95571a49…bae1c`. **Não reconstruir com o mesmo nome** (o script recusa); qualquer nova candidata usa nome novo e novo APK (vc36+).

## Próximo passo exato (offline, PC)

1. G13: pendrive — `stage_05.py copy` → ejetar/reconectar → `stage_05.py verify` (ver `ROTEIRO_CAMPO_CURTO.md` §B). Registrar em `gates.json`.
2. Copiar original + ROM 0.4 + pasta ROM_05 para uma segunda mídia física e conferir hashes.

## Na central (só com o proprietário, roteiro `ROTEIRO_CAMPO_CURTO.md`)

3. Observação com a 0.4 (OBD, ACC/viagem, Raise, áudio).
4. G14 continua bloqueado: definir e ensaiar restauração quando o Android não inicia. Sem isso, nenhuma gravação.

## Pendências de código registradas (não bloqueiam a candidata)

- `TripRecorder.finish(now)` recebe hora civil de `BoardFeed:174` e converte pelo último offset (ok), mas vale migrar a chamada para `(now, mono)` numa próxima versão.
- Reancoragem do início da viagem num salto da hora civil assume que o relógio NOVO está certo: confirmar o RTC da central em campo.
- `PidCapability`: um DATA rejeitado pelo decoder é contado como DATA nas métricas do provider (~1272–1287); `DECODER_ERROR` só aparece pela entrada pura do DTO. Corrigir exige mexer nas métricas.
- Taxa "N/M" é acumulada da sessão do app (sem janela deslizante).
- `docs/research/NWD_REVERSE_ENGINEERING.md` (linhas ~606/618) ainda diz "chaves não coletadas"; o dump de 29/11 (`can_config_app_cartype_json`) resolve a ambiguidade peugeot/raise × peugeot_3008/raise — atualizar o texto.
- Paleta diurna mudou (âmbar → marrom #7D4800, acento #084DBF) por contraste; reverter = 5 hex em `ThemeSpec.defaults()` se o proprietário preferir.
- Comentários antigos em `TripEstimator` falam em "gasolina pura"; o padrão efetivo é E30.
- Dump sanitizado de viagens sintéticas e diagnóstico pós-retomada (spec C06) não foram feitos.

## Regras que continuam valendo

Sem flash, sem `adb install`, sem 0x8F/CAN TX/UART/I²C/teclas por broadcast, sem limpar DTC, sem apagar viagens. Chaves e imagens fora do Git.
