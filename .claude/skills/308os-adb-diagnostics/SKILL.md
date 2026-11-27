---
name: 308os-adb-diagnostics
description: Diagnóstico somente leitura da central via scripts PowerShell com modos Simulate/DryRun. Use para preparar, testar ou executar a coleta.
---

# Diagnóstico ADB — 308 OS

- Fase offline: **apenas** `-Simulate` ou `-DryRun`. Não executar contra a central.
- Sequência: `pwsh scripts/run_diagnostics.ps1 -Simulate` (01→06, 09). Roteiro real: NEXT_CONNECTION.md.
- Toda chamada passa por `scripts/lib/Adb308.psm1` (guarda destrutiva, timeout, retry, redação). Nunca chamar `adb` direto em scripts novos.
- Partições: descobertas por `/proc/partitions` + `by-name`; nunca nomes fixos.
- Novo comando de shell em simulação → adicionar fixture em `simulation/build_fixtures.py` e regenerar.
- Testes: `pwsh tests/test_scripts.ps1`.
