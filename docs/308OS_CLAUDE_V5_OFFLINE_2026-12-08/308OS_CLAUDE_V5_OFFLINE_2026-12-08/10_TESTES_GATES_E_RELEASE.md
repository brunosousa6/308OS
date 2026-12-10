# V5-Q01/Q02/R01 — gates offline, revisão e candidato

## Estado de partida

O CI do HEAD auditado (`e5b49ae`) está **verde** nas três frentes. Ele verifica o workflow `.github/workflows/ci.yml`, não AVD V4-13 e não valida hardware. A sessão local antiga interrompeu um gate integral; ao integrar a V5, faça uma rodada completa sobre o **novo** HEAD.

## Execução dirigida durante mudanças

No root do projeto:

```powershell
# apenas PC e testes/fixtures; nenhum adb na central
python -m unittest discover -s tests -p 'test_legacy_snapshot.py' -v
python -m unittest discover -s tests -p 'test_prepare*.py' -v
python -m unittest discover -s tests -p 'test_backup_policy.py' -v
```

Android (PowerShell 7 ou shell equivalente, JDK17) — executar gradle na pasta `android`, sem shell script de campo:

```powershell
cd C:\308OS\android
.\gradlew.bat --no-daemon :app:testEvalDebugUnitTest --offline
.\gradlew.bat --no-daemon :app:assembleEvalDebugAndroidTest -Pemu --offline
```

O flag `-Pemu` **só** é permitido para APK/avaliação em AVD, nunca no APK da central. APK ARM de homologação é construído **sem** `-Pemu`. Se não houver dependências em cache, registrar a limitação e seguir política de dependências; não remover gates.

## Gate integral (somente no fim da integração)

1. `python -m unittest discover -s tests -v`.
2. `pwsh -NoProfile -File tests/test_scripts.ps1` (PowerShell **7**, não 5.1).
3. Na pasta `android`: `.\gradlew.bat --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest --offline`.
4. Lint equivalente: `.\gradlew.bat --no-daemon lintEvalDebug lintLauncherDebug :nwdsim:lintCanDebug :nwdsim:lintBtDebug :nwdsim:lintSettingDebug :nwdsim:lintRadioDebug :aaengine:lintDebug :audiodsp:lintDebug --offline`.
5. APKs de produção **local**: `.\gradlew.bat --no-daemon assembleEvalDebug assembleLauncherDebug --offline` — sem `-Pemu`.
6. AVD API25 real com `emulator-*` explícito e guardas, em laboratório descartável, apenas cenários afetados e snapshot se validado.
7. Revisão A6 do diff integral + evidências; correções -> retestes pertinentes.
8. Depois de commit e push, conferir CI do **SHA final** e seu `success` integral.

**Nunca rodar Gradle completo em vários agentes simultaneamente.** Armazenar log verboso fora do Git e retornar contagem + falha exata.

## Identidade e versão do APK

- Fonte versionada `android/version.properties`: vc31 na auditoria. Se nova alteração no aplicativo depois da vc31 for entregue, usar o próximo `versionCode` **livre** (tipicamente vc32), com `CHANGELOG.md`; não sobrescrever vc31.
- Verificar `packageId` Eval separado (`br.os308.shell.eval`) e Launcher (`br.os308.shell`), `minSdk 25`, ABI ARMv7 no candidato real e flags de simulação corretas.
- A marca e foto Peugeot são recursos de `assets_local/marca/derivados` fora do Git; verificá-los no APK real, sem criar substitutos genéricos por engano.
- Os APKs instalados foram assinados pela `debug.keystore` local. APK CI utiliza chave diferente: NÃO usar artefato CI para atualizar launcher. Verificar fingerprint da assinatura sem exibir senhas/chaves.
- Registrar SHA-256 de **cada** APK, git SHA, versão, assinatura/fingerprint, flavor e caminho privado. Não incluir APK/keystore no ZIP/repo.

## Gate de release

PRONTO PARA LAB = compilação + testes + revisão + evidências. PRONTO PARA INSTALAR NO CARRO = NÃO AVALIADO NESTA SESSÃO. A substituição vc27 -> vc31/vc32 continua BLOQUEADA sem snapshot verificado e autorização futura. Não escrever 'pronto para campo' sem qualificação.
