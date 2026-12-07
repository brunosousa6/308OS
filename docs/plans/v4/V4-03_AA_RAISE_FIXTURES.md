# V4-03 — Fixtures de AA, Raise, chamada e som

As fixtures de `androidTest` do Eval foram recuperadas da base `2cbad96` e exercitadas pelo A3 no AVD API 25. O runner usa uma Surface identificada como simulada, um motor AA de teste, eventos locais de chamada e ré e quadros Raise sintéticos. A instrumentação não está presente no APK de produção.

| Cenários | Cobertura no AVD |
| --- | --- |
| UI-03, UI-04, UI-10, UI-11, UI-15 | Surface, divisão normal e invertida, tela cheia e encaminhamento de toque sintético |
| UI-09, UI-16 | Minimizado, motivo de chamada e motivo de ré em variantes independentes |
| UI-14 | FM e Bluetooth com fonte e caminho de áudio identificados |
| UI-18, UI-19 | Trip A vencido, Trip B ausente e Trip B com campos inválidos |

Os cenários e variantes passaram no replay, com inspeção dos PNGs. Permanecem para campo USB, vídeo, áudio, microfone e toque de um telefone real, além dos eventos físicos de ré e Raise. [Execução e limites](V4-04_CAPTURAS.md) e [resultado por cenário](V4-05_FIXES_UI.md).
