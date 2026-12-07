# V4-04 - Instrumentacao e 20 capturas no AVD

**Responsavel:** agente A3. **Esforco solicitado:** MEDIUM. **Depende de:** V4-02,V4-03.

## Objetivo

Executar cada UI-01...UI-20 em AVD API25 1024x600 160; PNG/hash/manifesto, valido e sem corte; limpar prefs e runtime entre casos.

## Escopo e arquivos

**Escopo:** Visual25Instrumentation e captura PowerShell.

**Arquivos/limites de edicao:** android/app/src/androidTest/; scripts/avd_rom_sim.ps1; diagnostics/ui_v4/ (fora Git); docs/plans/v4/.

## Verificacao obrigatoria

pwsh tests/test_scripts.ps1; androidTest API25; UI capture e validacao PNG/IHDR/densidade/serial.

## Criterio de aceite

20 manifestos e PNGs reais, revisados um por um; nao executado ou inconclusivo com razao especifica; roteiros automatizados sem ADB central.

## Evidencia a entregar

diagnostics/ui_v4/<commit>/manifesto.json e docs/plans/v4/V4-04_CAPTURAS.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
