# Descoberta e implementacao do comando CAN/NWD para ZERAR somente a Trip A

## Permissao e alvo

A pedido do proprietario, comandos de consulta NWD/Raise e investigacao de reset CAN para Trip A estao autorizados. Nao se trata de um ajuste hipotetico: o objetivo do backlog e tentar zerar Trip A a cada viagem real para obter referencia de consumo recem-iniciada. Trip B fica intocada. Nao executar comando de freio, motor, acelerador, ABS, airbag, imobilizador, direcao ou ECU.

## Evidencia do manual e do Git

- Manual Peugeot 308 (geracao anterior/T7, Servicebox 2012, pp. 57-60): com a Trip 1 ou 2 selecionada, pressionar o botao da ponta da haste de limpador por MAIS DE 2 SEGUNDOS faz o reset. As trips sao independentes. Fonte: https://public.servicebox.peugeot.com/APddb/modeles/308/308_308blsw/ed01-12/en_us/308_308_308blsw_ed01-12_en_us.pdf (confirmar equipamento real do Peugeot T71).
- A origem do comando do botao nao esta demonstrada nos quadros Raise documentados; pode ficar dentro da BSI/painel, nao atravessar a caixa CAN da central.
- `FD 04 8F 34 C7` e SOMENTE consulta do Trip A, nao reset.
- `docs/research/RAISE_TRIP_AB_C07_20261210.md` declara que nao ha captura real de reset; fixture de reset era SINTETICA.
- `VehicleCommandCatalog` so possui os 3 pedidos de leitura e ideias de conforto sem payload; criar contrato exclusivo para reset real depois da captura.

## Fase de descoberta (executar sem inventar ID)

R-01. Localizar controle FISICO que efetivamente zera Trip A nesta versao; confirmar seletor A/B e reset independente. No carro parado, fotografar painel antes (Trip A km/medio/velocidade; Trip B os mesmos), com hora visivel.
R-02. Instrumentar as fontes observaveis: logcat NWD CanAllInOne/CanService, eventos da haste/volante/MCU, callback existente da Raise; se o evento nao surgir, investigar captura PASSIVA no CAN confort/BSI pelo meio de observacao apropriado, sem injetar no barramento nessa etapa. Anotar hardware, versao MCU/caixa Raise e meio de coleta.
R-03. Capturar A/B: controle sem apertar, clique curto (muda pagina), botao longo >2s com Trip A selecionada, botao longo com Trip B selecionada (teste de controle somente com autorizacao separada se for zerar B; preferir apenas prova passiva/controle conhecido sem zerar B). Correlacionar logs e os numeros do painel ANTES/DEPOIS.
R-04. Separar evento do botao (`key event` de Android/NWD), frame transmitido no enlace NWD->Raise, frame no CAN do veiculo, acao interna de cluster/BSI. Nao assumir que reproduzir evento Android equivale a CAN. No relatorio, incluir byte exato e checksum APENAS se observado. Sem evidencia, `payload=null` e comando permanece indisponivel.
R-05. Se reset estiver disponivel via NWD/Binder com mensagem exata e efeito conhecido: criar `CommandId.TRIP_A_RESET`, `VehicleCommandCatalog` e novo transporte TIPADO sem parametro `byte[]` da UI. Permitir SOMENTE o frame verificado com o firmware/box verificados; negar qualquer outro. Registrar checksum, destino, limitador de taxa, versao, teste negativo e caminho de reversao.
R-06. Adotar politica de envio: ACC ligado e fresco; velocidade = 0 km/h confirmada (ou sem ignicao de motor conforme hardware); nao estar em re/chamada; app REAL; NWD identidade validada; nova viagem persistida; permissao local; Trip A selecionada; Trip B observado e salvo antes; somente UMA tentativa por `trip_id`. Se nao for seguro comprovar o seletor A, nao disparar.
R-07. O comando real tem estados `PREPARED -> SENT -> AWAITING_READBACK -> CONFIRMED` ou `FAILED/AMBIGUOUS`. Retorno Binder nunca equivale a reset; o sucesso exige RX `0x34` atual com distancia zerada (tolerancia da resolucao) e Trip B sem queda. Registrar evento com sha do contrato e timestamp. Nao enviar segunda vez automaticamente em timeout.
R-08. Se uma nova viagem iniciar com o carro ja rodando, se a Trip A estiver sem estado conhecido ou o reset falhar: PULAR reset automatico e usar `TripRaiseDelta` com baseline anterior. Nunca zerar viagem local `MyTrip` como efeito colateral.
R-09. Se a haste puder ser lida e a replicacao eletrica do clique (sem CAN arbitario) for a unica rota: documentar e testar em bancada, com isolacao e sem tocar sinais de seguranca. O pacote desta fase nao exige solda, nem que se modifique BSI sem evidencia. Entregar em separado quando factivel.

## Arquitetura e anti-duplo-reset

- `TripAResetCoordinator` com historico persistido por ID: `(trip_id,attempt_uuid,requested_at,send_at,rx_at,result,frame_before_sha,frame_after_sha,tripB_before,tripB_after,hardware_identity)`.
- Deduplicar ao trocar Activity, perda de Wi-Fi, boot, reset da central e retentativas de callback; executar so com `TripStart` REAL, nao simulado.
- O reset OEM nao deve apagar Trip B, `TripRepository`, Trip A/B internos do 308OS, historico ou fator VE.
- Registrar uso da funcionalidade em Ajustes > Diagnostico > Controle de viagem: `Autozerar Trip A [ON/OFF]` com explicacao que a Trip A original sera zerada a cada nova viagem quando o carro estiver parado. Padrão OFF no primeiro boot, usuario pode ligar uma vez na configuracao piloto. Log de ultima execucao.
- Fallback permanente sem TX para quem nao autorizar autozeragem: ler acumulados e calcular diferenca entre duas observacoes da mesma viagem (ja existe `TripRaiseDelta`).

## Cenarios de teste

1. Viagem iniciada, veiculo parado, Trip A=123 km Trip B=1521 km, comando confirmado: Trip A=0, Trip B=1521, evento auditado; registros abaixo sao FIXTURES SIMULADAS, nao valores atuais do usuario.
2. Viagem iniciada, veiculo andando: nao envia, ativa fallback por delta.
3. Reinicio da central entre preparo e envio: nao repetir sem idempotencia/estado persistido.
4. Quadro 0x34 velho/restaurado: nao confirmar.
5. Queda de Trip B: ERRO/abortar funcao e registrar.
6. Comando acidental duas vezes no mesmo trip_id: segundo NEGADO.
7. Resposta de outro carro/caixa, firmware diferente: NEGADO.
8. Chamada/re, velocidade desconhecida, ACC vencido: NEGADO.

## Entrega concreta esperada

Um de dois resultados honestos:
- `RESET_CAN_OK_CAMPO`: frame/comando identificado, implementado, teste no Peugeot fisico com Trip A zerada e B preservada; ou
- `RESET_CAN_PENDENTE`: investigacao com evidencias, tela de reset manual assistido + calibracao por delta funcional, sem frame inventado.

A entrega da ROM experimental Bluetooth NAO depende do primeiro resultado. Os outros modulos devem ficar prontos em paralelo.
