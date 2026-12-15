# Baseline COMPROVADO EM FONTE — auditoria Git de 15/12/2026

- Repo: https://github.com/brunosousa6/308OS; `main` observada: `dc2b3e36f48e4afa0b97939746c1b5f7712897bc`.
- Pacote anterior: `d27f55a9a6c869beb0a2c0d920f57d363f23fb20`. **Esta versao substitui a base antiga**.
- `android/version.properties` no commit `d3d6169`: **0.16.0-alpha vc52**. Nao afirmar que vc52 ja foi instalada no veiculo; o ultimo registro de campo indica APK vc50 na ROM 0.8.
- Patch experimental dual-pass: codigo e guardas em `rom/nativeexp_approval.py`, `rom/inject.sh`, `tools/re/gocsdk/build_nativeexp_candidate.py`, `ADR-021`; `dc2b3e36` preserva/verifica flags do inode. Esperado gocsdk original `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17`, candidato `13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db`; validar contra arquivo REAL local.
- Base `system.img` original NWD `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` (valor documentado no Git, nao relido nesta auditoria).
- `rom/308os-7.1-0.9-nativeexp.json`, `rom/overlay09/nativeexp/308os_rom_features.json`: receita com APK 0.16.0-alpha vc52 e consulta Trip A piloto, mas `docs/firmware/ROM09_NATIVEEXP.md` declara **NAO CONSTRUIDO / NAO INSTALADO / NAO VALIDADO EM CAMPO** no seu estado documental.
- `TripCalibrationMath`/`TripCalibrationSampler`/`CalibrationPanel`: implementados; falta ligar base real e amostras no UX. `TripAResetCoordinator` nao possui comando CAN comprovado; `RESET_CAN_PENDENTE`.
- Audio NWD TX7 read-only e Undo transacional implementados em codigo; prova de hardware nao verificada; nao reabrir R09 do zero.
- `.github/workflows/ci.yml` ja inclui Python, PowerShell e Android/JVM/lint/APK. Esta auditoria **nao leu run verde no SHA HEAD**, portanto exigido conferir depois.

## Preflight ao entrar no PC do usuario
```powershell
$ErrorActionPreference = 'Stop'
git fetch origin
git status --short
git rev-parse HEAD
git rev-parse origin/main
git log --oneline -15 origin/main
git worktree list
codex --version
codex exec --help
```

Se HEAD/branch/PR divergir, reavaliar `06_BACKLOG_MASTER.csv`, nao aplicar uma instruction obsoleta sobre implementacao mais nova. A auditoria foi de leitura remota; nao observou arquivos ignorados no repo, estado do SSD, chaves, ADB nem execucao local.
