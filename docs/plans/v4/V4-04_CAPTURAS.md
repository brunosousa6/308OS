# V4-04 — Matriz visual no AVD API 25

O roteiro executa o APK Eval `br.os308.shell.eval`, 0.8.0-alpha vc30, em `emulator-5676`. O alvo confirmou `qemu=1`, API 25, `generic_x86_64`, `ranchu` e 1024×600 a 160 dpi em paisagem. A captura é do Android e usa dados `SIMULADO`.

O Eval ARM de compilação retornou `INSTALL_FAILED_NO_MATCHING_ABIS`. Foi gerada uma cópia exclusiva de laboratório, removendo `lib/` e os metadados da assinatura anterior, alinhando e assinando novamente com a chave debug. DEX e recursos foram preservados. As evidências descrevem o Shell, a Surface sintética, os controles e as mensagens. Hardware Raise, CAN, áudio acústico, câmera de ré, telefone, codec e microfone do AA permanecem fora deste ensaio.

Provas privadas em `diagnostics/ui_v4/2cbad96/`. `baseline-v4/` guarda as imagens antes das correções. `after/` guarda a repetição completa, com 20 casos e as variantes FM/Bluetooth, chamada/ré e Trip B ausente/incompleto. `final/` documenta a repetição pontual após os ajustes de altura na Home e da exibição da retenção em Viagem atual. O arquivo `manifesto.json` registra ambiente, fixture, tema, escala, caminhos e hashes dos PNGs e APKs. Cada imagem de caso tem JSON e log da instrumentação. Os resultados visuais estão em [V4-05](V4-05_FIXES_UI.md).

## Repetição

- `android/gradlew.bat --offline :app:assembleEvalDebug :app:assembleEvalDebugAndroidTest` passou. O APK instalado no AVD foi a cópia de laboratório assinada e o APK `androidTest` correspondente.
- Um caso por processo com `scripts/avd_rom_sim.ps1 -Capture -Serial emulator-5676 -VisualCase UI-01 -Output diagnostics/ui_v4/<sha>/UI-01.png`. As variantes usam `-Variant bt`, `-Variant reverse` e `-Variant incomplete`. A guarda exige serial explícito, qemu, API 25 e display compatível antes da captura.
- `am instrument -w -e case trip-selftest br.os308.shell.eval.test/br.os308.shell.visual.Visual25Instrumentation` passou para viagem completa, parcial, histórico, legado, vazio, erro SQLite e cleanup idempotente. O runner restaura os valores anteriores das preferências no contexto Eval. Após UI-20, a leitura filtrada confirmou a ausência das chaves temporárias e o PNG do reinício registrou a tela de abertura. Um diálogo de permissão do Android invalidou o primeiro PNG de UI-17 em `initial/`. A permissão de microfone foi concedida somente ao Eval do AVD e restaurada ao estado anterior após o ensaio.
- `pwsh -NoProfile -File tests/test_scripts.ps1` passou com 193 resultados e zero falhas. Os negativos confirmaram recusa de serial fora da faixa ou porta, API divergente, assinatura PNG inválida, extensão inválida e caminho fora dos diretórios autorizados.
- `:app:testEvalDebugUnitTest` passou em 60 testes dirigidos de `ThemeSpecTest`, `TripPresenterTest`, `AaPresentationModeTest` e `VisualLogicTest`.

O primeiro autoteste, registrado em `initial/trip-selftest.log`, reproduziu `duplicate column name: calc_ver` no caminho de abertura de um banco novo pelo `SqliteTripRepository` em API 25. Os ensaios visuais subsequentes usam um SQLite de laboratório previamente criado com o esquema de produção e ainda abrem o banco pelo repositório real. A compatibilidade da primeira abertura de armazenamento requer validação independente da fixture visual.
