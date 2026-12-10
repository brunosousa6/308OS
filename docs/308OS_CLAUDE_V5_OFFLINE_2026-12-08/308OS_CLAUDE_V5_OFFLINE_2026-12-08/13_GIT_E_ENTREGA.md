# Política de Git, versionamento e evidências

## Recuperação segura

No `C:\308OS`, consultar `git status --short`, `git branch --show-current`, `git rev-parse HEAD`, `git remote -v`, `git log -5 --oneline`. Não usar `git clean -fd`, `reset --hard`, rebase ou checkout destrutivo por conveniência. Se houver arquivos sujos, não misturar trabalho de agentes sem inventário. Se remoto estiver disponível, usar `git fetch origin` e comparar com a referência; não forçar atualização de `main` sobre código local.

## Publicação

Somente M0 deve preparar commits **selecionando arquivos nomeados**, após revisão/gates, e conferir que o remoto corresponde a `brunosousa6/308OS`. `git push origin main` só quando a autenticação estiver correta e houver permissão. Uma credencial antiga `calcautomation17-cmyk` pode causar 403; se ocorrer, verificar com `gh auth status`, `gh auth switch -h github.com -u brunosousa6` e `gh auth setup-git` quando disponível. Não imprimir tokens ou inseri-los em URL/comando com histórico. Se não houver acesso, deixar commits locais seguros e registrar o motivo; não alterar configurações globais sem aprovação.

## Limites do Git

Não incluir `diagnostics/`, `backups/`, APK debug, `*.db`, `-wal`, `-shm`, chaves, fotos ou dados do veículo. Conferir `git diff --cached --name-status` antes do commit. Nem mesmo evidência de laboratório deve conter dados pessoais.

## Documentos a sincronizar

- `SESSION_HANDOFF.md`: nova entrada no topo, compacta, com HEAD, pendências V5 e indicação OFFLINE.
- `STATUS.md`: última atualização e Diário, sem apagar entradas antigas.
- `docs/STATE_MATRIX.md`: mover apenas estados cujo critério foi cumprido; uma aprovação em AVD não é hardware.
- `docs/plans/v4/RELATORIO_FINAL.md`: seção de retomada V5 offline, com links para provas.
- `CHANGELOG.md` e `android/version.properties`: somente quando houver novo candidato real.
- `docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md`: resultado de AVD/revisão e bloqueios.

## Release rastreável

Para cada candidato final: código git SHA, data, flavor, ABI, minSdk, versionName/versionCode, SHA-256, fingerprint do certificado, presença de assets/marca, testes e CI. Nunca chamar APK de CI de atualização compatível com a chave local.
