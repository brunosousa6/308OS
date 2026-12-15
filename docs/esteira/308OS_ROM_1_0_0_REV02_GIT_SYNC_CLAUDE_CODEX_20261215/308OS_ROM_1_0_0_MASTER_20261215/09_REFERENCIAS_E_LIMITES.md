> **REV02 — leitura subordinada ao Git HEAD dc2b3e36:** Codigo 0.9 nativeexp (patch, inject, staging), 308 Audio (Undo/TX7), TripCalibrationMath/Sampler e tela Conexoes ja existem. NAO seguir instrucoes de reimplementacao dessas partes. Resolver so os deltas listados em `06_BACKLOG_EXECUTAVEL.csv`; o Claude pode usar Codex conforme `07_CLAUDE_CODEX_EXECUCAO.md`.

# Fontes, nivel de evidencia e pontos de pesquisa

## Fontes internas (as mais importantes para executar)
- Baseline GitHub commit: https://github.com/brunosousa6/308OS/commit/d27f55a9a6c869beb0a2c0d920f57d363f23fb20
- `docs/rom09/BT_ROOT_CAUSE.md`: funcao SPP `sub_104f0`, janela 30 bytes, provas Unicorn da funcao real.
- `docs/research/NWD_AUDIO_KEYS_CONTRACT.md`: KeyType=origem, codigos MCU, fallback NWD, 100ms debounce.
- `docs/plans/AUDIO01_MEDIA01_NOTAS.md`: MEDIA_BUTTON e duplicacoes, politica por fonte.
- `docs/rom09/AUDIO_SOURCE_CAPABILITIES.md`: matriz tx6 tipos 0/1/2/5/7/12/13/17, tx7 read-only, DSP por fonte.
- `docs/research/TRIP_AB_DELTA.md`: calibra OEM com janelas >=5km, formula e erros de arredondamento.
- `docs/field/CAMPO_20261210_ROM08_CAN.md`: quadros de Trip A/B realmente comparados com painel.
- `docs/research/P2_14_PAINEL_VOLANTE.md`: variante `no_keep` e comando relogio 0xA6, nao comprovado no `_keep`.
- `docs/reviews/REVIEW_20261215_ROM09.md`: P1 de Audio/ROM, CI e problemas restantes.
- `docs/recovery/RECOVERY_READINESS.md`: flash de /system passou em campo, recovery sem Android nao provado.

## Documentacao externa de plataforma
- Android KeyEvent downTime e repeat count: https://developer.android.com/reference/android/view/KeyEvent
- Android MediaButton e MediaSession: https://developer.android.com/media/legacy/media-buttons
- AudioEffect e efeito por sessao: https://developer.android.com/reference/android/media/audiofx/AudioEffect
- LoudnessEnhancer, referencia de API e ganho: https://developer.android.com/reference/android/media/audiofx/LoudnessEnhancer
- XR829 firmware de OUTRA placa (nao instalar na central): https://github.com/REG-Linux/xr829-firmware

## Limites interpretativos
- NWD descarta informacao de long press no caminho de broadcast atual; nao e `extra_key_type`.
- Substituir Bluetooth completo por BlueZ/Fluoride exigiria HCI bring-up, Audio routing, telefone e chamadas, fora de 1.0 final.
- O chip DSP dedicado nao foi comprovado; PT2313 com tonos/loudness nao e EQ 31-band completo.
- Waze nao fornece radar programatico garantido pelo canal AAP atual. Som do alerta pode continuar quando AA esta minimizado.
- Trip A reset via CAN nao demonstrado. TripA e OEM referencia de consumo, mas nao medicao precisa de tanque. Leitura instantanea 0x33 nao comprovada no carro.
- 0142 (tensao ECU) retornou NO DATA; releitura posterior pode mudar isso.
- O pacote contem implementacoes puras e ferramentas offline, mas NENHUMA ROM binaria gerada, NENHUM flash ou integracao real executados por esta entrega.
