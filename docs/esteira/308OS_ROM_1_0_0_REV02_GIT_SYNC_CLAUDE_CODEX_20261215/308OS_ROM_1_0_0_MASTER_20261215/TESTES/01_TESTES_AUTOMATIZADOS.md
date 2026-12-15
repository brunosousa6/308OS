# Roteiro automatizado para Claude no repo (comandos conferidos quando possivel)

Windows `git status -sb`, `git fetch`; Linux/WSL `python -m unittest discover -s tests`, `cd android && ./gradlew --no-daemon testLauncherDebugUnitTest assembleLauncherDebug`; ajustar variante se `./gradlew tasks` disser diferente. Executar suites de `android/aaengine/src/test`, UI, NWD sim, ROM negative controls e testes de pacote. Antes do build de firmware, rodar `python3 CODIGO_REFERENCIA/scripts/apply_gocsdk_dualpass.py --help`, testes standalone e verifier de manifest de prova.

**As CLI de rom100 sao METAS A IMPLEMENTAR** como especificado no dominio, nao comandos do baseline. Fazer tests para a CLI implementada, HELP, ID de versão, recipe guard, image xattr/sha, OTA assinaturas, USB verify, release-manifest.

CI matrix: `python Linux`, `PowerShell Windows`, `Android JVM/API25`, `Kotlin AA`, `ROM WSL`, `AVD interactivo`, `Firmware e2fsck/hash`, `FIELD BT/Audio/Key/CAN`. Se `firmware` ausente no GitHub, testes podem ser SKIP_EM_LOCAL; no PC do Claude devem rodar e marcar. Fix `_wsl_path` test Linux/Windows/WSL. Armazenar logs `.txt` e resumo JSON com contadores PASS/FAIL/SKIP. Nao declarar job passado enquanto in_progress.

Usar `CODIGO_REFERENCIA/scripts/verify_reference.py` para rodar bibliotecas puras Java/patcher autodiagnostico nesta entrega. Para integracao app, comparar resultados das implementacoes dos agentes com as fixtures da pasta CONTRATOS.
