# Politica de entrega V4 / 0.8.x

## Quatro gates, sem misturar

1. **Codigo verificado:** testes JVM/Python/PowerShell/lint/CI verde no SHA exato.
2. **Frontend validado no laboratorio:** matriz UI-01 a UI-20 capturada e revisada (ou bloqueios documentados).
3. **Instalacao apta:** estado do carro confirmado, backup do banco legado consistente e verificavel, autenticidade/assinatura do APK local, autorizacoes de operacao e plano de retorno.
4. **Campo validado:** ensaio real no carro parado mais logs passivos em trajeto; resultados medidos. Nenhum gate anterior equivale a este.

## Versionamento

Candidato no ultimo commit auditado: `0.8.0-alpha vc30` com dois APKs descritos em `docs/plans/v3/V3-15_FECHAMENTO_OFFLINE.md`; preservar arquivos como historico. Se mudar codigo de producao/configuracao da app depois desse candidato, incrementar versionCode para **31 ou proximo livre** via Gradle, atualizar versionName e CHANGELOG e compilar/assinar de novo. Nao criar APK diferente sob o mesmo hash/nome.

## APK correto para a central

- Usar exclusivamente **launcher debug assinado pela MESMA chave local** da vc27 instalada; comparar certificado com APK vc27 usando `apksigner verify --print-certs` e hashes. O CI pode fornecer APK para teste, mas tem outra chave: nao instalar na central.
- `Get-FileHash` do APK local versus manifesto; commit SHA em `BuildConfig.GIT_SHA` quando aplicavel. Nao copiar chave para o Git.
- Backup da keystore em local protegido fora do Git; nao inventar caminho nem senha.
- `install -r` apenas se o gate de backup, permissao e parada estiverem demonstrados. Nao usar `uninstall` ou downgrade automaticamente para resolver assinatura.

## Material de entrega

Candidato novo (se gerado) => `backups/apk/<vc>_v4_candidate/` com 2 APKs (Eval/Launcher) e `SHA256SUMS.txt`, assinatura e manifestos. Criar roteiro de teste, `STATUS.md`, `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md`, `CHANGELOG.md` coerentes. Registrar em modulo separado o que fica PENDENTE por falta de carro. Publicar commits quando a conta e o remoto corretos estiverem autenticados; nunca logar token nem forcar push.
