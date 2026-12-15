# Roteiro de instalacao experimental e verificacao no Peugeot

## Artefatos a exigir no computador antes da visita

- ROM candidata completa com system.img SHA256 + GOC SHA256 (DENTRO da imagem) + APK versionCode novo.
- USB `ROM_09_NATIVEEXP` com `1_TESTE_nao_grava_0.9.zip`, `2_INSTALAR_rom_0.9.zip`, `3_RESTAURAR_original.zip`, duas imagens com hashes e `SHA256SUMS` verificadas APOS recolocar o pendrive.
- Backup do banco `mytrips` (db, wal, shm), perfis audio, app instalado; ROM 0.8 anterior e o original acessiveis independentemente do Git; hash e localizacao anotados. Backup de hardware do 308 original permanece fora do repo.
- `docs/RUNBOOK_CENTRAL.md` e `docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md` revisados, com paths corretos para ROM nativeexp. Nao formatar pendrive; nao alterar arquivos de outras releases.

## Roteiro

F-01. Carro estacionado, alimentacao estavel, celular e OBD separados, registro do baseline vc50/ROM0.8 em campo. Anotar IP ADB visto no dispositivo, nao assumir endereco antigo. Ler temperaturas, espaco e estado da central.
F-02. Verificar pre-backup com procedimentos `PREPARE_UPDATE`; copiar `mytrips`, prefs/Audio, home/atalhos e mapas de firmware. Registrar observacao de som, BT e leituras 0x34/0x35 ANTES da instalacao.
F-03. Conferir pacote `1_TESTE` no recovery real (sem gravar). Confirmar assinatura, checksum, modelo/particao e hash. Registrar resultado do log do recovery.
F-04. Executar `2_INSTALAR` conforme `ROM_INSTALL_PROCEDIMENTO` ajustado, somente system; nao incluir wipe. Confirmar particao relida identica e boot da ROM nativeexp. Usuario autorizou a instalacao EXPERIMENTAL; nao deixar o agente entrar em ciclo de perguntas repetidas, mas os controles tecnicos de campo precisam estar preenchidos.
F-05. Com a central iniciada: `ro.308os.rom`, versionCode APK, pacote HOME, GOC PID e hash de `/system/bin/gocsdk_xr829`; verificar `com.nwd.can.setting`, `com.nwd.setting.service`, `com.nwd.audioset` preservados.
F-06. Testes BT no carro parado: conectar celular HFP/A2DP, OBD SPP, obter RPM/velocidade/temperatura; desconectar/reconectar celular enquanto OBD atualiza; intercalar com chamada e encerramento; confirmar OBD sem reboot.
F-07. Testes audio: comparar antes/depois, preset, loudness, Desfazer, Salvar Meu Som, 5 boots, sono, FM, BT, player, AA; nao deixar perfil diferente sem backup.
F-08. Testes TripA: snapshot 0x34/0x35; usar reset fisico para capturar protocolo. Se `RESET_CAN` ja tiver comprovacao, executar 1 reset autonomo supervisionado com Trip B preservada. Nao rodar CAN reset com carro se movimentando.
F-09. Prova de consumo: no trajeto normal, deixar coleta passiva; validar `L100` da Trip A com `SpeedDensity` para a mesma janela, sem alegar precisao antes de acumular viagens. Testar AVD e possivel re/crash; preservar log local.
F-10. Ensaio de retorno quando necessario: `3_RESTAURAR_original` se esse for o plano desejado, ou voltar para a ROM0.8 ja instalada antes; confirmar hash e boot. Entrar no recovery sem Android ainda nao foi comprovado, anotar o risco aceito sem ocultar.

## Condicoes de interromper ensaio e usar retorno

- `gocsdk_xr829` crash/restart continuo; queda de radio/BT/HFP ou perda recorrente do OBD que nao ocorria antes.
- Falha da camera de re, HOME inacessivel, firmware nao bate com hash, assinatura diferente, e2fsck alterado ou servico de CAN da NWD morto.
- Audio com volume anormal/clipping mesmo em volume controlado, fader/balanco invertidos sem restauracao.
- CAN reset afeta Trip B/outro modulo, auto-reset duplo, comportamento nao previsto no painel.

## Relatorio de campo (modelo)

Data, commit, SHA system, SHA original, SHA gocsdk na imagem e no carro, pacote OTA, numero de boots, numero de ciclos BT/OBD, falhas, media CPU/memoria, resultado audio por fonte, 0x34/35 antes/depois, fator calibracao (se houver amostra), status rollback. Logs brutos fora do Git e sem dados pessoais identificaveis.
