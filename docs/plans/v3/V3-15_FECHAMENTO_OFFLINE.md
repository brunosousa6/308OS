# V3-15 — fechamento offline e candidato vc30

Data: 2026-12-07. Versão: `0.8.0-alpha`, versionCode 30.

## Evidências

- Gate Gradle completo: `BUILD SUCCESSFUL`, 332 tarefas (60 executadas, 272 atualizadas). Incluiu os testes JVM de app e módulos, lint das variantes/módulos, assemble Eval/Launcher e compilação Java do AndroidTest.
- Lint: sem falha no gate. App reportou 127 avisos e 2 achados filtrados pela baseline; aaengine sem novos achados (itens legados filtrados).
- Testes dirigidos CAN/evidência de velocidade e atalhos passaram após correção. `git diff --check` limpo.
- Gate Python completo anterior: 594 testes, 2 skipped e 2 falhas ambientais: `llvm-readelf` fora do PATH e teste de timeout concorrendo com Gradle. O executável LLVM está instalado no NDK; precisa repetir isolado com o binário no PATH.
- Gate PowerShell não executado: shim `pwsh` inacessível nesta sessão; Windows PowerShell 5.1 não interpreta recursos/encoding do módulo. Detalhes em `V3-12_Q1.md`.

## Candidato local

Arquivos em `backups/apk/30_v3_candidate/` (não instalados):

- Eval: `308os-0.8.0-alpha-vc30-eval-debug.apk`, SHA-256 `4b785a1463fe96ca9407b8c6d2f5fa88bd223da96458b527042d552de5098d8d`.
- Launcher: `308os-0.8.0-alpha-vc30-launcher-debug.apk`, SHA-256 `0e1dcbc57149f4643eea1b6755a2ac2291b19b36da13bf6a8bfbf6aeaa93a368`.
- Soma de verificação: `backups/apk/30_v3_candidate/SHA256SUMS.txt`.

## Ainda necessário

- Capturas reais API25 e revisão visual V3-13: runner compila, mas fixtures de viagem/histórico/Raise/Android Auto/áudio não foram concluídas. Ver `V3-13_Q2.md`.
- Executar gate Python isolado com LLVM no PATH e os testes PowerShell em PS7.
- Roteiro e verificações na visita: instalação continua bloqueada até snapshot/backup V3-02; nenhum APK foi enviado à central. Validar Android Auto, CAN/viagem, áudio e estabilidade no carro.
- Push dos commits locais bloqueado por ausência de credencial Git de escrita; o remoto permanece sem estes commits. Reautenticar e publicar `main`.

## Git e integridade

Correção de fixture em `NwdSpeedEvidenceTest`: evidência e renovação de velocidade instantânea seguem mudança real da velocidade instantânea; alteração exclusiva da média não renova o sinal vencido. Commits V3 anteriores: `663cf88` e `dd1fc4c`; este fechamento registra o candidato e o resultado do gate. Nenhum dado da central ou tema foi alterado.
