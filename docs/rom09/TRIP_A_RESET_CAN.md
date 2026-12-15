# Trip A: reset CAN pendente

**Status: `RESET_CAN_PENDENTE`**  
Escopo: investigação passiva de reset da Trip A original do painel. Não autoriza
transmissão CAN nem altera as viagens do 308OS.

## O que está comprovado

- As capturas reais confirmam `0x34` e `0x35` como valores de viagem: distância
  em km inteiros e consumo médio em L/100 km (valor bruto dividido por 10).
- `FD 04 8F 34 C7` é uma consulta do Trip A. Não é comando de reset.
- Não há captura real do reset. O vetor de reset citado nos testes é sintético;
  o comportamento do painel/caixa após zerar continua não verificado.
- O reset da Trip A do painel é independente de Trip B e das viagens locais do
  308OS. Nenhuma equivalência entre esses dados deve ser presumida.

## O que não está verificado

- Se a ação física de reset gera evento NWD, tráfego para a caixa Raise ou
  qualquer quadro CAN observável.
- ID, bytes, checksum, destino e transporte de um eventual comando eletrônico.
- Se o comando pode ser reproduzido com segurança no T71 e se Trip B permanece
  preservada.

Não inventar nem transmitir ID, payload ou checksum. Retorno de Binder ou uma
consulta `0x34` isolada não comprova reset.

## Reset físico conhecido

O manual Peugeot 308/308 SW, Servicebox 2012, pp. 57–60, descreve selecionar a
viagem e manter pressionada por mais de 2 segundos a ponta da haste do
limpador. É um procedimento físico, não evidência de comando CAN. O manual é
da geração anterior (T7); confirmar o controle e o procedimento no veículo T71
específico antes de qualquer uso.

## Roteiro passivo R01–R03

Executar somente com o carro parado; não injetar mensagens no barramento.

1. **R01 — identificar controle:** confirmar no veículo qual controle físico
   seleciona/reset a Trip A e como distinguir A de B. Fotografar painel antes,
   com hora visível, incluindo valores disponíveis de A e B.
2. **R02 — observar:** registrar logcat NWD relevante (CanAllInOne/CanService,
   eventos da haste/volante/MCU e callback Raise existente). Se não houver
   evento, usar apenas método de captura passiva apropriado; não transmitir.
   Anotar hardware, versões da MCU/caixa Raise e meio de coleta.
3. **R03 — correlacionar:** capturar estado sem pressionar, clique curto e
   pressão longa (>2 s) com Trip A selecionada. Fotografar painel depois e
   comparar A e B com as fotos anteriores. Registrar horários e logs. Não
   zerar Trip B; qualquer teste que possa afetá-la requer autorização separada.

Separar evidência de evento local, enlace NWD–Raise, barramento do veículo e
ação interna do painel/BSI. Guardar somente bytes efetivamente observados; sem
captura, payload permanece desconhecido. Proteger logs e remover PII.

## Critério de conclusão

Só mudar para **`RESET_CAN_OK_CAMPO`** após identificar comando/frame real,
registrar bytes e checksum observados, hardware/firmware compatíveis e validar
no T71 parado que Trip A zerou e Trip B não caiu. A confirmação exige leitura
atual da Trip A zerada e Trip B preservada; resposta de transporte não basta.
Até cumprir todos os pontos, manter `RESET_CAN_PENDENTE` e não habilitar TX.

## Fallback

Sem reset CAN comprovado, manter reset manual assistido e calcular a viagem
pela diferença de leituras acumuladas com `TripRaiseDelta`, usando baseline
anterior. Se o baseline ou estado da Trip A for desconhecido, pular reset
automático e não apagar nem recalcular `MyTrip`, histórico ou Trip B.

## Fontes

- `docs/esteira/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL_20261215/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL/06_RESET_TRIP_A_CAN.md`
- `docs/esteira/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL_20261215/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL/09_FONTES_E_DECISOES.md`
- `docs/research/RAISE_TRIP_AB_C07_20261210.md`
- Manual Peugeot 308/308 SW, Servicebox 2012, pp. 57–60 (geração anterior): https://public.servicebox.peugeot.com/APddb/modeles/308/308_308blsw/ed01-12/en_us/308_308_308blsw_ed01-12_en_us.pdf
