# V4-12 - Candidato rastreavel e assinatura

**Responsavel:** agente A7. **Esforco solicitado:** MEDIUM. **Depende de:** V4-10,V4-11.

## Objetivo

Congelar codigo e gerar APK se necessario, preservando vc30. Verificar certificado igual vc27 e `BuildConfig.GIT_SHA`; confirmar splash/launcher no AVD.

## Escopo e arquivos

**Escopo:** Versionamento, build local, hashes, identidade assinatura.

**Arquivos/limites de edicao:** android/version.properties; CHANGELOG.md; docs/RELEASE.md (revisao); backups/apk/ (fora Git).

## Verificacao obrigatoria

apksigner verify --print-certs; Get-FileHash; install Eval em emulador; CI commit; arquivo SHA256SUMS.

## Criterio de aceite

Manifesto completo, sem sobrescrever vc30; versionCode novo se mudar codigo apos vc30; CI APK nao se passa por instalavel.

## Evidencia a entregar

backups/apk/<vc>_v4_candidate/ e docs/plans/v4/V4-12_RELEASE.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
