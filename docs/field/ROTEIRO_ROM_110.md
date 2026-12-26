# Roteiro da próxima visita: vc121 e, se o Bruno autorizar, ROM 1.1.0

Preparado em 25/12/2026. Na central: ROM 1.0.0 e vc119 TESTE. Tudo com o carro **parado**, freio puxado e bateria boa.

## Parte A: app na ROM atual (não depende da ROM nova)
1. Conectar e conferir a versão: `dumpsys package br.os308.shell`.
2. Fazer o backup dos dados do app em `backups/app_<data>_pre_vc121/`, conferindo tamanho e SHA-256.
3. Instalar `backups/apk/121_launcher_TESTE_d873d84e4af7.apk` com `adb install -r`. Conferir um processo só e nenhum `FATAL` no logcat.
4. Rodar `adb shell cmd package compile -m speed -f br.os308.shell`, esperar `Success` e reabrir o app.
5. Abrir Viagens pelo cartão do Início; ler as telas novas a 70 cm; conferir "Portas e mala: ok" e os botões de Ajustes › Viagens.
6. **Botão da Trip (TripInfo):** motor ligado, parado, OBD conectado, sem ré e sem chamada. O botão só funciona com `canapp_debug=1` e com o CanAllInOne 26.10.30A ou 26.01.27. Fazer um trio só. No logcat, conferir `FD048F33C6`, `FD048F34C7` e `FD048F35C8` em `nwdapp_UartCommunication` e as respostas 0x33 a 0x35. Parar na primeira anomalia. Ao terminar, `settings delete system canapp_debug`.
7. **Chamadas, com o logcat gravando:** receber uma e fazer outra, 1 min cada, com OBD conectado e sem Android Auto; repetir com Android Auto por USB. Procurar `chamada ativa: OBD liberado` e nenhum `Fatal signal 11` em `spp_socket_thre`.

**Parar aqui e pedir a decisão do Bruno.** Compilar a ROM não autoriza gravar.

## Parte B: gravar a ROM 1.1.0 (só com autorização específica do Bruno)

**Risco a dizer antes:** gravar pelo recovery já funcionou na 0.4 e na 1.0, com a central ligando normalmente. Entrar no recovery com a central reiniciando e sem ADB **não está provado**, e nesse caso a volta pode não funcionar.

1. O vc121 TESTE precisa estar instalado (parte A). Sem isso, o Android troca o vc119 pelo vc121 NORMAL embutido e as funções do TESTE ficam desligadas (provável).
2. Levar no pendrive o pacote da 1.1.0 **e** o da 1.0.0. O zip 3 volta ao sistema original da NWD, não à 1.0.
3. Usar o zip 1 (testa e não grava). Só seguir se ele passar.
4. Usar o zip 2 (grava). Reler a partição e comparar com o SHA-256 da imagem.
5. Fazer três partidas a frio. Conferir `getprop ro.308os.rom` = `7.1-1.1.0-conectada`.
6. Conferir o CanAllInOne depois do segundo boot: `dumpsys package com.nwd.can.setting`.
7. Conferir o daemon: `sha256sum /system/bin/gocsdk_xr829` = `7bed8b38302b29c4125fa767f36c4d34f8b2b23f85a683f714ae7f4a870a8bdf`.
8. Repetir as chamadas do passo 7 da parte A. A correção está certa se aparecer `because cur talking(` no log e o daemon continuar vivo.

## Voltar
- App ruim: `adb install -r -d` do APK anterior e intent HOME.
- ROM com defeito, mas ligando: gravar a 1.0.0 pelo mesmo caminho.
- ROM que não liga: recovery e zip 3. **Não ensaiado.**
