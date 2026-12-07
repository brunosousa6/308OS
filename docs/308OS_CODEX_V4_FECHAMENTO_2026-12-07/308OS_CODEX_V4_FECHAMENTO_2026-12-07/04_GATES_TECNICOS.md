# Gates tecnicos: executar por estado, sem mascarar falhas

## Pre-voo Windows / repositorio

```powershell
Set-Location 'C:\308OS'
git status --short
git remote -v
git log -5 --oneline
git diff --check
Get-Content android\version.properties
```

Executar comandos Git de consulta como usuario, sem modificar remote, token ou credenciais. Confirmar `brunosousa6/308OS` no `origin` antes de push. `git switch main` nao deve descartar cambios locais.

## Python

```powershell
python -m unittest discover -s tests -v
python -m unittest tests.test_prepare_gate tests.test_prepare_check -v
```

A CI do 6817078 passou em Ubuntu/Python 3.14. No PC local, o registro V3 mencionou `llvm-readelf` fora do PATH e conflito de timeout com Gradle. Corrigir ambiente de maneira local/temporaria sem mudar PATH global, rodar o gate sozinho e registrar Python/executavel/saida. Nao usar `skip` ou excecoes silenciosas para ficar verde.

## PowerShell

```powershell
pwsh -NoProfile -File tests/test_scripts.ps1
```

Requer PowerShell **7**. Windows PowerShell 5.1 nao substitui PS7 para os testes. A CI no commit 6817078 passou Windows/PS7, mas o runner de captura local nao foi executado; a exigencia de evidencia real permanece.

## Android - Windows (JDK 17)

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
Set-Location 'C:\308OS\android'
.\gradlew.bat --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest ':nwdsim:testCanDebugUnitTest' ':nwdsim:testBtDebugUnitTest' ':nwdsim:testSettingDebugUnitTest' ':nwdsim:testRadioDebugUnitTest' ':aaengine:testDebugUnitTest' ':audiodsp:testDebugUnitTest'
.\gradlew.bat --no-daemon lintEvalDebug lintLauncherDebug ':nwdsim:lintCanDebug' ':nwdsim:lintBtDebug' ':nwdsim:lintSettingDebug' ':nwdsim:lintRadioDebug' ':aaengine:lintDebug' ':audiodsp:lintDebug'
.\gradlew.bat --no-daemon assembleEvalDebug assembleLauncherDebug :app:assembleEvalDebugAndroidTest
```

Adaptar tarefas pelos nomes validos do wrapper e modulos atuais (ver `.github/workflows/ci.yml`). Nao executar builds completos paralelos e nao disputar cache/lock do Gradle. Se o codigo/versao mudar apos o APK arquivado, congelar novo candidato antes dos testes finais. Em CI, verificar o status para o SHA exato, nao de outro commit.

## Emulador API25 e screenshots

- AVD `os308_t3_71`: dispositivo de laboratorio; serial `emulator-<porta>`, `ro.kernel.qemu=1`, SDK 25, resolucao 1024x600, densidade 160.
- Usar `Visual25Instrumentation` apenas no pacote `br.os308.shell.eval`. A captura deve usar wrapper `scripts/avd_rom_sim.ps1 -Capture` apos validacao de serial/API/resolucao, nao ADB arbitrario nem central.
- Capturar PNG valido, manifesto com hash, fixture e data, e executar limpeza com reinicio do processo Eval apos testes.
- Caso sem fixture apropriada = INCONCLUSIVO/NÃO EXECUTADO, nunca aprovado. Veja `05_MATRIZ_VISUAL_E_CRITERIOS.md`.

## Regra de QA

`BUILD SUCCESSFUL` e CI verde = **compilacao/testes aprovados**; nao equivalem a `captura visual aprovada`, `instalacao apta` ou `campo aprovado`. Registrar quatro estados separados.
