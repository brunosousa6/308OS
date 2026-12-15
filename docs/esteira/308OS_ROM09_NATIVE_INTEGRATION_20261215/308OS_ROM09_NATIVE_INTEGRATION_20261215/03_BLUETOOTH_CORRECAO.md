# Bluetooth: defeito SPP GOC, estrategia de correção e recuperacao

## Fato de campo em 15/12

Sessao e log descritos em `docs/research/OBD_SPP_CELULAR_20261215.md` (raw logs ficam fora do Git). OBD operou em SPP instancia 0; telefone voltou a HFP/A2DP e abriu SPP instancia 1; a GOC emitiu `ATST19` nessa conexao, houve `socket_on_spp_disconnected` do SPP 1 e o OBD ficou sem socket, embora o daemon reportasse `already connected : 0`. `OBD_RELEASE`/`RESUME`, force-stop e instalacao de APK nao recuperaram; reboot recuperou. O audio A2DP reabriu depois da queda, nao antes. A linha causal do fechamento do socket errado e forte, mas ainda HIPOTESE.

## Fase BT-0 — prova do mecanismo

1. Congelar e hashear `gocsdk_xr829` original exato da base 0.8, bibliotecas dinamicas e arquivos NWD de BT. Revalidar no firmware presente no carro.
2. Reexaminar os logs de 15/12 e de 01/12, sincronizando timestamps de todos os processos. Usar enderecos mascarados nos relatórios.
3. Fazer desassemblagem ARM32 read-only da rotina em torno das strings: `ATST19`, `spp disconnected %d So close socket`, `already connected`, `SPP_CONNECT_IND`. Mapear ponteiro da instancia SPP, mapa socket/fd, life cycle SPP 0 e SPP 1.
4. Identificar exatamente quando um evento de disconnect para a instancia 1 fecha o fd da instancia 0; nao deduzir isso so pela coincidencia temporal.
5. Identificar como `obdaddr` seleciona destinatario da sondagem e se `ATST19` e enviado a qualquer SPP ou somente a um campo stale.

Artefato: `docs/rom09/BT_ROOT_CAUSE.md` com enderecos de instrucao, bloco de fluxo, pseudocodigo e contraexemplos.

## Fase BT-1 — testes nao invasivos

- Com carro parado, diagnosticar ordem telefone -> OBD, OBD -> telefone, abrir SPP sem musica, A2DP sem SPP extra, release OBD limpo antes de novo SPP.
- Verificar se o app consegue encerrar somente seu socket sem deixar instancia presa, antes de qualquer alteracao no daemon.
- Repetir 3 ciclos de cada caso de laboratorio com logs etiquetados, nenhuma alteracao na central.
- Testar o mesmo protocolo no simulador e com adapters falsos: instancias simultaneas 0/1, fd independente, reconnect e timeout.

## Fase BT-2 — correcao por ordem de menor risco

**Opcao 1, prevencao no APK:** `ConnectionCoordinator` suspende OBD antes de evento de SPP do telefone se obtiver gatilho antecipado. Reabre apos estabilizacao, com limite e telemetria. So promover se ha prova de que fecha instancia 0 *antes* da colisao. Um evento tardio de HFP nao basta.

**Opcao 2, recuperacao supervisada:** se GOC preso, exibir `SPP travado na central`. Um `bt supervisor` pode oferecer recuperacao seletiva por instancia, mas SOMENTE depois de demonstrar indice correto. `BTFeature.SppDisConnect` tx 48 usa ultimo indice `SPC`, potencialmente do celular — nao utilizar cegamente. Reiniciar o daemon derruba chamadas e musica; so com carro parado, chamada inativa e consentimento, apos demonstrar reboot seguro da stack.

**Opcao 3, patch minimo de `gocsdk_xr829` (ROM 0.9):** condicionar sondagem ELM ao endereco/destino OBD e fechar somente socket/fd da instancia correspondente; limpar estado do enlace ao receber termino. SO aplicavel se o desassemblador confirmou a rotina, offsets e relocs, e existe reproducao em harness. Nao editar strings nem substituir o executavel por um binario de procedencia desconhecida.

**Opcao 4, stack independente Fluoride + XR829:** investigacao isolada, sem colocar na ROM 0.9 instalada. Requer hci0 real, `libbt-vendor`, FW/baud/GPIOs e HFP+SCO+A2DP+AVRCP/PBAP. O teste fakechip 194+79 provas nao comprova o XR829 real. A UART1 so pode ter uma stack proprietaria OU Fluoride.

## Gates da correcao BT

- Teste unitario reproduz falha original com socket sem destino errado, e patch falha teste negativo sem corromper outros fds.
- OBD le 010C/010D/0105 e telefone mantem HFP/A2DP em ambas as ordens.
- 20 reconexoes do telefone alternando desconectar/conectar e abrir SPP 1, com OBD persistente e sem reboot.
- 30 min de uso combinado com musica e chamada teste; nenhum `already connected : 0` preso.
- Se falhar: NO-GO para `BT_FIRMWARE_FIXED`. Imagem de laboratorio pode existir; nao recomendar flash.

## Contingencia

Enquanto patch nao for provado, exibir diagnostico honesto no 308OS e aplicar quarentena de reconexao. Adaptador OBD Wi-Fi continua alternativa externa (nao disponivel atualmente; nao e requisito). Nunca reiniciar o Bluetooth automaticamente com carro em movimento ou chamada ativa.
