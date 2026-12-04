# Versionamento, assinatura, changelog e reversão do APK — 308 OS Shell

> Diretriz §4. Estado: [STATE_MATRIX.md](STATE_MATRIX.md) (frente G).

## 1. Versão
- Fonte única: `android/version.properties` (versionado). `versionCode` **só aumenta**; `versionName` = `MAJOR.MINOR.PATCH`.
- O commit vai no `BuildConfig.GIT_SHA` (aparece no Diagnóstico), não no `versionName`.
- Subir a versão: `gradlew bumpVersionCode` (`-Ppart=patch|minor|major`), registrar no `CHANGELOG.md` e commitar junto.
- Instalado na central até 2026-12-04: `versionCode 1` / `0.1.0` (todos os APKs anteriores). Primeira versão numerada: `0.2.0` (code 2).

## 2. Assinatura — ponto crítico
**Fato:** todos os APKs instalados na central foram assinados com a chave **debug local** deste PC (`%USERPROFILE%\.android\debug.keystore`).
O Android só atualiza um app (`adb install -r`) com a **mesma chave**. Consequências:

| Ação | Resultado |
|---|---|
| APK debug gerado **neste PC** | atualiza normalmente, mantém as configurações |
| APK do **CI** (GitHub Actions) | chave debug do runner (diferente): `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. **Não instalar na central**; serve só para verificação |
| APK release com chave nova | exige desinstalar o atual → **perde configurações** (fere a meta "perda de configurações: zero") |

- `debug.keystore` deste PC é, na prática, a chave de produção hoje: **guardar cópia** junto aos backups (fora do Git) — perder o arquivo = não conseguir mais atualizar sem desinstalar.
- Release: `signingConfigs.release` lê `OS308_KEYSTORE`, `OS308_KEYSTORE_PASSWORD`, `OS308_KEY_ALIAS`, `OS308_KEY_PASSWORD` (ambiente) ou `android/keystore.properties` (fora do Git). Sem eles, o release sai sem assinatura e o build não falha. **Nenhuma chave foi gerada** e nenhum segredo foi criado no GitHub.
- **Decisão pendente do usuário:** (a) continuar com a chave debug local (recomendado até haver exportação/importação das configurações) ou (b) migrar para chave de release própria, desinstalando uma vez depois de exportar as configurações.

## 3. Changelog
`CHANGELOG.md` no formato *Keep a Changelog*: seção `[Não lançado]` no topo; ao gerar um APK que vai para a central, fechar a seção com a versão, data e SHA-256 do APK.

## 4. Reversão (rollback)
1. **Antes de instalar** um APK novo, guardar o anterior: `backups/apk/<versionCode>_<sha256-curto>.apk` (fora do Git) e anotar o SHA-256 no STATUS.
2. Reverter = reinstalar o APK anterior **assinado com a mesma chave**: `adb install -r -d <apk anterior>`. O `-d` (downgrade) só funciona em APK `debuggable` (os debug atuais são); em release não-debuggable o downgrade é recusado → nesse caso gerar uma versão nova (code maior) com o código antigo.
3. Se o launcher não abrir: o `eval` (`br.os308.shell.eval`) coexiste como reserva; a HOME original da NWD volta pela opção "launcher padrão" da NWD.
4. Configurações ficam em `SharedPreferences` do pacote: sobrevivem a `install -r`; perdem-se em `uninstall` (evitar).
5. Liberar o OBD antes de reinstalar: broadcast do `ObdReleaseReceiver` (runbook passo 3).

## 5. Portão de lint
Provado em 2026-12-04: uma chamada nova de API 29 (`NewApi`, erro) num worktree descartável fez `lintLauncherDebug` falhar com "Lint found errors in the project; aborting build" (1 erro novo; 2 erros e 84 avisos filtrados pela baseline). **Avisos novos não falham** o build.

## 6. CI
`.github/workflows/ci.yml`: Python (Ubuntu), PowerShell (Windows: usa o `fake_adb.cmd`), JVM + lint com baseline + `assembleEvalDebug/assembleLauncherDebug` (Ubuntu, JDK 17), APKs e SHA-256 como artefatos (14 dias). Sem segredos.
