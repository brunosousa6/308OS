# V4-10 | Gates de regressão

Os gates de desenvolvimento desta rodada são offline. Não conectar ADB, não acessar `10.170.112.34`, não instalar na central e não publicar em staging. A sessão física documentada no [relatório final](RELATORIO_FINAL.md) foi somente diagnóstico da vc27; não houve validação física da vc30 nem da vc31/0.8.1-alpha. O gate de instalação permanece fechado enquanto a vc27 não fornecer backup legado consistente com `trip_*` confirmado.

## Comandos equivalentes ao CI

Executar sequencialmente para evitar contenção de CPU e falsos timeouts:

1. Python: `python -m unittest discover -s tests -v`
2. PowerShell: `./tests/test_scripts.ps1`
3. JVM Android, no diretório `android`: `./gradlew.bat --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest --offline`
4. Lint Android: `./gradlew.bat --no-daemon lintEvalDebug lintLauncherDebug :nwdsim:lintCanDebug :nwdsim:lintBtDebug :nwdsim:lintSettingDebug :nwdsim:lintRadioDebug :aaengine:lintDebug :audiodsp:lintDebug --offline`
5. APKs debug: `./gradlew.bat --no-daemon assembleEvalDebug assembleLauncherDebug --offline`

O CI usa Java 17, Python 3.14, runner Ubuntu para Android/Python e Windows para PowerShell. O workflow também calcula SHA-256 dos APKs e os publica como artefato do job; não fazer upload local.

## Evidência específica V4

- A3: 20/20 verificações visuais aceitas no AVD API 25, usando Eval sintético. Isso não valida comportamento em hardware.
- A4: 25 verificações instrumentadas no AVD API 25, 30 testes de preparação e 23 testes de política no PC. O retorno sem `trip_*` resulta em falha fechada e não libera instalação.
- Logs completos são privados em `diagnostics/`; não copiar dumps de autenticação ou dados pessoais para o Git.

## Execução local

- PowerShell: a execução inicial foi bloqueada pela ExecutionPolicy; Windows PowerShell com bypass apresentou erro de codificação. A execução recuperada em PowerShell 7 elevado iniciou corretamente e avançou por capturas, redação, guardas, coleta, transferência, verificação e política de backup, com os casos exibidos passando. Foi interrompida por solicitação de parada segura antes do resumo final; portanto o gate completo é **incompleto** e não recebe contagem final.
- Python e gates Android: não iniciados nesta janela. A5 havia liberado Gradle, mas a solicitação posterior de parada segura encerrou a rodada antes desses gates.

Na retomada, executar os gates integrais no código publicado e conferir o CI do mesmo commit. As regressões dirigidas A5 estão registradas em [V4-08](V4-08_CAN_VIAGEM.md) e [V4-09](V4-09_AA_OBD_EQ.md).
