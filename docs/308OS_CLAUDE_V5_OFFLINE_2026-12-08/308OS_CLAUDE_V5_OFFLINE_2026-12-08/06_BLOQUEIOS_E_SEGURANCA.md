# Segurança offline, integridade e gates de liberação

## Âmbito autorizado

A sessão é offline em relação ao veículo. O carro está sem bateria; não há acesso autorizado nem necessidade de testar conectividade. **Não utilizar o IP histórico do veículo, não realizar `adb connect`, não disparar scripts de coleta de campo, não instalar APK, não executar reboot/force-stop, não tocar em `10.170.112.34:5555`.**

O único ADB permitido é o de um **emulador local descartável** com serial explícito `emulator-*`, identidade QEMU comprovada e Android API25. Alguns scripts já exigem tais guardas. Não relaxar o verificador de serial, nem permitir fallback para dispositivo físico.

## Proibições permanentes

Flash, gravação em partições/MCU, desbloqueio, transmissão CAN, UART direta, ECU ativa, mudanças de configuração da NWD e alteração de dados reais sem autorização específica. Não desativar/contornar `scripts/lib/Adb308.psm1`, `toolkit/device.py` ou checagens de `SIM_PANEL`. Nunca alterar chaves, `~/.android/debug.keystore`, credenciais globais, serviços de rede ou permissões do Windows por conveniência.

## Atualização do launcher e backup

- `br.os308.shell` vc27 = HOME com histórico real. `br.os308.shell.eval` vc31 = aplicativo independente já testado parcialmente. **Não confundir banco Eval com o da vc27.**
- `allowBackup=false` e `run-as` do launcher falhou com `corrupt installation`; não pressupor recuperação via ADB backup nem que restaurar APK restaura dados.
- SQLite WAL físico mudou durante cópia: não aceitar cópia sequencial com hashes estáveis ocasionais ou `PRAGMA integrity_check=ok` como prova de snapshot consistente.
- SIGSTOP é **hipótese WIP**. Testes de PC não permitem aplicá-lo em HOME real. Precisa de revisão, AVD, guarda vigente, autorização específica de operação e procedimento de recuperação antes de qualquer teste físico.
- Mesmo um futuro snapshot aprovado não autoriza instalação automaticamente; cada operação tem gate e autorização.

## Dados e privacidade

`diagnostics/` pode conter GPS, VIN, músicas, logs de conexão, perfis, e `backups/` pode conter histórico pessoal. Arquivos privados NÃO entram no ZIP atual e NÃO devem ser commitados. Não imprimir segredos em prompts ou comandos, não enviar APKs ou keystore para GitHub. Para documentação, resumir contagens sem conteúdo pessoal.

## Conflitos de documentação

O antigo `CLAUDE.md` e o `docs/RUNBOOK_CENTRAL.md` podem falar em executar ações quando a central estiver ligada. **A instrução mais recente do usuário é: não há bateria, só offline.** O `docs/plans/v4/V4-10_GATES.md` já proíbe ADB físico na rodada offline; aplicar também à nova V5.

## Portões obrigatórios antes de uma PRÓXIMA visita (não executar nesta sessão)

1. Revisão A6 sem críticos ou pendências explicitamente bloqueantes.
2. Prova laboratorial da solução de backup com escritor, leitores e falhas, inclusive Android API25.
3. Revisão de guardas e das operações de escrita/pausa; nenhum bypass implícito.
4. Candidato rastreável (marca, versionCode, assinatura, SHA-256, compatibilidade ABI) e teste de reversão em simulação.
5. Usuário autoriza separadamente cada intervenção física; veículo parado, energia suficiente e plano de recuperação.

**Sem esses itens, o estado honesto de instalação do launcher é BLOQUEADA.**
