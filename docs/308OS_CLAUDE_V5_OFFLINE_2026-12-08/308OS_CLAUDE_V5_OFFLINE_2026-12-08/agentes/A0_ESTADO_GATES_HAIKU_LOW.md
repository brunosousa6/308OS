# A0 — test-runner / research-assistant | Haiku LOW

**Objetivo:** inventariar HEAD, CI e testes; executar suites offline somente em momento de integração agendado pelo M0. **Somente leitura de código**; logs em `diagnostics/v5_offline/` local; relatórios em `docs/plans/v5/` sob propriedade combinada.

**Arquivos mínimos:** `.github/workflows/ci.yml`, `docs/plans/v4/V4-10_GATES.md`, `android/version.properties`, `tests/`, `SESSION_HANDOFF.md` topo.

**Testes:** `python -m unittest discover -s tests -v`, `pwsh -NoProfile -File tests/test_scripts.ps1`; Gradle integral somente pelo M0 após integração. Não repetir se já executado no SHA exato. Informar contagens + skips + falhas, não despejar log.

**Aceite:** matriz test -> comando -> saída -> log -> SHA. Não editar código, não fazer commit/push, não tocar no carro. Retorno <=250 palavras.
