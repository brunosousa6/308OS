# INVESTIGACAO PSA T7, ECU/BSI E CAIXA RAISE

## Hipotese decisiva
A ausencia dos PIDs SAE 012F/0152/015E na ECU **nao** prova ausencia dessas grandezas nos diagnosticos OEM, BSI, quadro de instrumentos ou protocolo serial da Raise. A meta e investigar as vias alternativas sem pressupor que a Raise retransmite a rede CAN completa.

## Fontes reais para baixar, versionar referencias e verificar
1. https://github.com/prototux/PSA-RE — `cars/T7*`, variante AEE2004 (provavelmente EV dependendo do veiculo), heranca das redes, `buses`, `nodes`, `diag`, DIDs/LIDs e ioctls. Verificar compatibilidade por variante e VIN; documentar proveniencia e licenca. Nao tratar dados de T9/308 II como T7.
2. https://explorer.openleo.org — visualizar carros, ECUs, redes, quadros, sinais, decodificar traces e exportar DBC, sem pressupor cobertura integral do ano/mercado Brasil.
3. https://github.com/brendan-w/python-OBD — nomes e decoders de PIDs genericos; nao prova resposta neste carro.
4. https://github.com/collin80/SavvyCAN e https://github.com/cantools/cantools — analise offline de logs e DBC; conferir formatos e licencas.
5. Codigos locais `docs/research/NWD_TRIPINFO_RE.md`, `NWD_CANSETTING_RE_2.md`, `RAISE_TRIP_AB_C07_20261210.md`, `ECU_PIDS_REAIS_20261210.md`, `CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`; firmware NWD extraido ja existente e logs privados de sessoes reais.
6. Pesquisar especificacoes, comunidade de radio Android NWD/Raise e logs de perfil do adaptador, filtro de evidencias por versao de firmware. Nao presumir que toda caixa RZC/Raise usa o mesmo quadro.

## Trilhas paralelas (resultados reproduziveis)
**CAN PSA nativo**: encontrar o T7 correto, redes fisicas, bitrate, enderecamento ECU/BSI, IDs de frame, semantica de sinais, DLC e periodos. Extrair somente sinais documentados com teste de decodificacao offline. O protocolo do adaptador ELM no veiculo tem evidencia de KWP2000 fast; determinar se a comunicacao com ECU e via K-line em vez de afirmar CAN direto pela porta OBD.

**Raise/NWD**: catalogar TX/RX da UART /dev/ttyS4 dentro do servico NWD (sem abrir segundo dono); mapear os tipos FD alem de 0x33-35 (0x02/0x36/0x38/0x7D) por captura e decompilacao e cruzar com eventos fisicos. Catalogar as solicitacoes do host, separando consultar estado, alterar configuracao do CAN box e encaminhar acao de veiculo. O uso de Binder tx5 exige payload e checksum validados por versao NWD; manter ponte dedicada e lista estrita de chamadas homologadas, nao interface de bytes arbitrarios.

**ECU/BSI proprietarios**: identificar primeiro numero OEM, hardware, familia, protocolo e software por informacoes oficiais/diag. Separar leitura de identificadores da BSI e ECU de sessoes de programacao. Catalogar candidatos somente com origem, versao e prova. Etanol: procurar parametro de adaptacao da ECU; nivel tanque: procurar boia/BSI/quadro/autoalcance; nao inferir o valor de LTFT como percentual de etanol. Se dado direto nao existir, manter estimativa de abastecimento com erro explicito.

## Matriz obrigatoria por sinal
`signal_key | ECU/modulo | carro/variante | barramento | transporte (ELM_KWP, PSA_CAN, RAISE_FD, ANDROID_NWD) | ID/PID/DID/LID | escala/unidade | fonte/link/arquivo | firmware | evidência (web/trace/painel) | classe (real/estimado/hipotese) | risco TX | proximo teste`

## Investigacao pragmatica
- Criar `tools/canlab` que importe logs NWD, ELM, candump/CSV e DBC/YAML PSA; normalizar timestamp/protocolo/canal/direcao, fazer correlacao temporal com snapshots (ACC, luz, porta, nivel, tela original), analisar delta/entropia/periodicidade e sugerir hipoteses.
- Simular e replay primeiro; validar escala contra painel real e abastecimento; rejeitar frames inconsistentes. Reportar o que realmente obteve e onde o barramento/caixa impede acesso.
- Nada de afirmar que existe `mapa completo Raise` sem link, SHA e validacao. Entregar um **mapa pratico incremental**.
