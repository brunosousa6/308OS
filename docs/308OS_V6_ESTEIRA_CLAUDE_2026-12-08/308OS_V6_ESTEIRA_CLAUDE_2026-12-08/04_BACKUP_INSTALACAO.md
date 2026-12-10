# B1–B3 | Backup legado SQLite, atualização, `run-as` e assinatura

## Estado apurado
- HOME vc27 ainda era a versão física no último relatório. Ela **não exporta `trip_*` pelo `PrepareUpdateReceiver`**. Uma atualização in-place sem backup íntegro pode perder dados de MyTrip.
- O banco `mytrips.db` usa WAL; cópia sequencial durante escrita foi rejeitada. `adb backup` não serve (`allowBackup=false`); `run-as br.os308.shell` retornou “package has corrupt installation” no campo. Central não tinha sqlite3.
- Ferramenta atual: `tools/legacy_snapshot.sh` com SIGSTOP/vigia SIGCONT + hash pré/cópia/pós + verificador host + testes em Linux/AVD. Estado V5: **LAB-APROVADO** (40/40 no AVD, 69 testes de ferramenta); **não autorizado/validado na central NWD**.
- V5 registrou um processo HOME antigo sobrevivendo a reinstalações, seguido de `Asset path /data/app/...-2/base.apk` ausente no relaunch. Hipótese forte: processo órfão; NÃO atribuir sem prova a mesma causa ao `run-as` (são mecanismos diferentes).

## Pesquisa externa aplicada
- SQLite: o WAL faz parte do estado persistente; separar banco e WAL perde transações. Backups online via SQLite Backup API dão cópia consistente; copiar arquivos enquanto há escrita é perigoso. `VACUUM INTO` não deve ser pressuposto em SQLite de Android 7.
- AOSP `run-as`: a mensagem “corrupt installation” é emitida quando falha a verificação de caminho/UID/owner/permissões do diretório de dados, não necessariamente porque o APK estava quebrado.
- Android: a assinatura da atualização deve corresponder ao certificado da instalação já existente.

## Solução proposta sem tocar no carro

### B1 — endurecer a ferramenta existente (não substituir por nova arquitetura)
1. Reabrir código V5 e `docs/reviews/V5_A6_SNAPSHOT_REVIEW.md`; usar o `manifest schema=2` e o verificador atual, não regressar para V4 pré-revisão.
2. Garantir que o script **não executa SIGSTOP** se houver dois PIDs, um segundo processo abrindo DB/WAL, path canônico diferente, `/proc/PID/fd` não legível, SELinux negando, watchdog indisponível ou assinatura do processo não corresponde.
3. Prova de freeze: PID+starttime, 1 única instância, threads em estado T, hash antes/depois e durante cópia, correspondência de tamanho/sha1 no dispositivo + sha256 no PC, orçamento de pausa <=2s inicialmente; se orçamento falhar, abortar SEM promover.
4. Vigia independente deve enviar SIGCONT em todos os casos de erro: HUP, canal ADB fecha, SIGKILL, falha de hash, falta de arquivo, versão divergente, timeout. `SIGSTOP`/`SIGCONT` só em **laboratório**; não remover o bloqueio real.
5. Testar WAL truncado em quadro inteiro, WAL truncado no meio do quadro, mistura de backups diferentes, DB com mesma contagem mas IDs trocados, segmentos sem viagem, `user_version` incompatível, viagem aberta e estado desconhecido. Verificar `integrity_check` e `foreign_key_check` na cópia isolada (se FK do schema aplicáveis).
6. Testar recuperação restaurando **uma cópia do banco de laboratório** e abrindo com schema vc32; preservar IDs, timestamps e intervalos. A simples ausência de falha do parser não é aprovação.
7. Registrar `PASSOU_AVD` e `BLOQUEADO_CAMPO` separadamente.

### B2 — diagnóstico `run-as` e relaunch somente LEITURA
Produzir roteiro de leitura, SEM alterar permissões: `dumpsys package br.os308.shell`, `pm path`, `packages.list`, dono e modo de `/data/data` e `/data/user/0/<pkg>` quando autorizadamente legíveis, cadeia de links, processos e `lastUpdateTime`. Comparar com verificações do AOSP `check_data_path()`. 
- Hipótese A: diretório com owner/mode/symlink incompatível -> explicar **sem executar chown/chmod**.
- Hipótese B: processo antigo sobreviveu a reinstall e manteve base.apk antigo -> comparar início do PID e último update; reproduzir só em AVD.
- Hipótese C: variação OEM Android 7 -> registrar e não aplicar correção AOSP no veículo.
Não desinstalar/reinstalar “do zero” para consertar `run-as`, pois apagaria MyTrip.

### B3 — instalar sem perder app nem cert
- O candidato de referência V5 foi criado localmente com signer `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681`; **verificar novamente no PC, não confiar só no documento**.
- Hash referência vc32 Eval `18979c93ed6952fc31b72770d4e141b0fb4bdad46849a02e627ed9f3a880346a`.
- Hash referência vc32 Launcher `fa445011388a82d0f10780d889a60fa9e26093f0fd92579931de15ab6a8377dc`.
- `backups/apk/32_*` e keystore são LOCAIS/FORA DO GIT; não supor presentes no clone novo.
- Para build novo: versionCode MAIOR que a instalada; certificado compatível; ABI armeabi-v7a; minSdk25; assets de marca; APKs Eval e Launcher separados.
- Nunca usar a chave debug do GitHub Actions para atualizar a central. Não converter o Eval em HOME. Não reinstalar HOME repetidamente enquanto há processo vivo sem protocolo de migração e rollback.

## Critérios de aceite offline
- Todos os positivos e negativos do snapshot passam; verificações do host detectam quaisquer misturas/alterações.
- Migração é exercitada usando **DDL real vc27 + cópia descartável**, com persistência de IDs e segmentos antes/depois.
- No AVD: restauração, reabertura, nova inserção, travamento simulado, fail-closed. No firmware NWD: **não aprovado**.
- Documentação da falha `run-as` declara hipótese e procedimento de leitura, não “corrigido” sem medição.
- Entregável: `V6_BKP_RESULTADO.md`, manifesto de candidata, plano de rollback com APK de origem e dados demonstravelmente restauráveis.

## Gate físico separado (NÃO EXECUTAR NESTA ESTEIRA sem autorização)
Antes de `SIGSTOP` real é obrigatório operador presente e consentimento explícito, estabilidade da energia/rede, um único escritor real, verificação do shell/toybox/SELinux da NWD, confirmação de retorno de SIGCONT, plano de emergência e possibilidade de recuperar a configuração anterior. Se não atender, manter HOME vc27 intacto. Não alterar `scripts/lib/Adb308.psm1` para contornar a guarda.

## Referências
- `docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md`, `docs/testing/VISITA_0.8.2_V5.md`.
- https://www.sqlite.org/wal.html
- https://www.sqlite.org/backup.html
- https://www.sqlite.org/howtocorrupt.html
- https://android.googlesource.com/platform/system/core/+/dfa1d5f/run-as/run-as.cpp
- https://developer.android.com/studio/publish/app-signing
