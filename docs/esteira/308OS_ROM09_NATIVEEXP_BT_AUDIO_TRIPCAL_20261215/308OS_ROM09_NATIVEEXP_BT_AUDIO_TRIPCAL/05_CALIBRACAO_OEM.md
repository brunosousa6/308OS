# Calibracao do consumo pelo computador de bordo original (Raise)

## Objetivo

Usar dados reais PUBLICADOS pelo computador original do Peugeot como referencia para aproximar o Speed Density do 308OS, sem depender apenas de tanque-cheio. Prioridade: Trip A (consumo MEDIO e km) da mesma viagem; complemento: instantaneo (0x33, se valido); referencia independente de longo prazo: abastecimento real registrado em FuelLog.

## Evidencia que ja existe no Git

- `NwdTripFrame` decodifica FD len type 3*u16 checksum. 0x34 = Trip A e 0x35 = Trip B. 0x34/35: consumo medio OEM = bruto / 10 em L/100 km (confirmado em campo), distancia em km inteiros. 0x33 instantaneo nao teve amostra valida em 06/12 (0xffff enquanto parado). NAO declarar instantaneo validado ainda.
- `docs/research/RAISE_TRIP_AB_C07_20261210.md` prova 21 quadros reais (17 x 0x34, 2 x 0x33, 2 x 0x35). Consulta ativa via NWD ja tem mensagens tipadas mas `RealModeGate.BUILD_ALLOWS_REAL=false`, `VehicleFacts` sem implementacao ativa e maturidade do catalogo `SIMULATOR_VERIFIED`.
- `TripRaiseDelta` ja implementa delta dos acumulados e exige >=5 km e erro de arredondamento toleravel. Reutilizar, nao criar outro algoritmo paralelo de contabilizacao.
- `FuelMeter` integra litros ESTIMADOS na VE BASE 1.0 e km de cobertura, separado da calibracao aplicada. `CalibrationLedger` persiste versao e fator. `FuelLog` faz afericao cheio-a-cheio.
- Modelo de veiculo no repo: `assets/vehicle/peugeot_308_t71_ec5_flex_br_2015.json` (EC5 Flex 1.6, modelo 2015), evitar configurar ano errado.

## Estrategia por viagem

C-01. Iniciar a sessao OEM quando `MyTripService/MyTripRecorder` criar um ID de viagem real e a central estiver com ACC valido e carro parado. Guardar ID, time monotonic, odometro/speed, `FuelMeter.fuelBaseL` e `FuelMeter.km` cumulativos, coeficiente VE vigente e estado das fontes.
C-02. Antes de zerar Trip A, registrar quadro 0x34 e 0x35 (e etiqueta LIVE/STALE/RESTORED). Disparar consulta tipo 0x34 pela rota NWD se liberada. Se o reset CAN foi comprovado, chamar o comando tipado UMA vez; se nao, dar opcao de reset manual pela haste e observar. Se nenhum reset ocorrer, usar baseline/delta do acumulado anterior, com `TripRaiseDelta`.
C-03. Confirmar reset por quadro 0x34 NOVO, km proximo de 0 e eventual consumo medio invalido ate ter distancia. Conferir que Trip B nao sofreu reset. Gravar `reset_confidence` e `evidence_id`; nao marcar `RESET_OK` so pelo Binder.
C-04. Durante a viagem: registrar `NwdTripStore` 0x34, quando disponivel 0x33 (somente validos e frescos); carimbar tempo de publicacao e leitura. Integrar `FuelMeter` normalmente para litros modelo BASE. Nao redefinir contadores de vida em toda viagem.
C-05. Fim da viagem: com carro parado, consultar 0x34/0x35 novamente; determinar a mesma janela do inicio do reset ate o fim. Se o 0x34 estiver vencido/nao recebido, nao usar como referencia. Confirmar distancia compatível com a distancia do `MyTrip` e ausencia de reset inesperado.
C-06. Calcular referencia OEM (L/100 e km da Trip A). Exemplo DIDATICO apenas: se Trip A = 20 km e 8,0 L/100 km, entao L_OEM = 20 * 8/100 = 1,60 L. Isso NAO e dado de campo.
C-07. Estimar fator de VE por segmento: `fator_candidato = L_OEM / L_BASE_SPEED_DENSITY`, onde L_BASE e a integral nao calibrada de vazao valida na EXATA mesma janela (mesmo inicio/fim, cobertura adequada). Jamais dividir por zero, usar consumo km/L invertido por engano, ou usar trecho MAF medido como base calibravel por VE.
C-08. Agregar multiplas viagens: >=3 trechos qualificados, preferir >=10 km cada por resolucao de 1 km da Trip A; usar estimador robusto (mediana ponderada por litros/distancia, reportar desvio/IC e tamanho da amostra). Faixa 0.75..1.25 ja existente no perfil: fora da faixa = 'precisa revisao', nao aplicar silenciosamente. Salvar entrada versionada em `CalibrationLedger`; nao recalcular retroativamente historico fechado.
C-09. Reconciliar com abastecimentos `FuelLog` quando houver tanque cheio: OEM = calculo da ECU/painel, nao medicao fisica de litros; tanque cheio e referencia mais independente, com limitacoes de reabastecimento. Exibir divergencias de estimador, OEM e bomba.
C-10. Na UI, oferecer `Calibracao do consumo` com: fonte OEM Trip A, km validos, consumo OEM L/100, litros OEM, litros Speed Density base, fator atual/candidato, cobertura, numero de viagens, status 'ainda nao calibrado'/'amostra insuficiente'/'aplicado vN'. Nunca exibir 'medido' para referencia OEM se o painel nao fornece um sensor direto de fluxo.

## Uso do instantaneo OEM 0x33

- O manual do 308 informa que o instantaneo e a media dos ultimos segundos e em algumas versoes so aparece acima de 30 km/h. Nao substituir integral de litros da viagem por uma soma ingenua dos instantaneos.
- Em fase de pesquisa, comparar em trechos de velocidade estavel: `L100_oem` x `L100_308OS`, corrigindo tempo de captura; usar como validacao de tendencia/parametros e detectar divergencia por regime MAP/RPM.
- Na marcha lenta o instantaneo OEM pode vir nulo/sentinela; manter L/h do 308OS como estimado, e calibrar o resultado global da viagem com Trip A.

## Captura NWD sem falsos dados

- Dados de Trip via `com.nwd.can.setting` nao saem por um callback externo de TripInfo. Via observavel atual e log CAN/`NwdTripLog` com `canapp_debug=1` e `READ_LOGS`. A NWD le canapp_debug ao iniciar processo; confirmar se o log realmente publica, nao apenas o valor da chave.
- Consultas conhecidas para obter trip: pedidos UART `FD 04 8F 33 C6`, `FD 04 8F 34 C7`, `FD 04 8F 35 C8` (RETORNOS de trip, NAO reset). Com `Binder tx 5` o ultimo byte do payload e recalculado pelo NWD.
- O 0x34 pode chegar espontaneamente. Um RX dentro de 1s nao prova resposta causal a TX. `NwdTripStore` lida com idade e sessao; registrar ambiguidade.
- Ativar modo REAL somente na variante experimental, via permissao local e identidade NWD confirmada, com precondicoes de observacao e taxa max. Nao transformar a tela em terminal livre.

## Casos negativos/testes

- Instante 0x33 com `FFFF` parado; `0x34` stale/restored; 0x34 sem km; zero depois de reset; painel muda de unidade; distancia de Trip A maior que do 308 OS; queda de OBD; reboot do Android durante viagem; reset duplicado; tempo monotonic volta para tras; fim da viagem antes do primeiro RX; distancias <5km; calibra maior que limite; troca de mistura flex desconhecida; dados simulados; estimativa MAF que independe de VE; filtro contra divisoes por zero; custo calculado com cobertura parcial.

## Aceite

A primeira release deve conter calibrador FUNCIONAL por Trip A e relatorio de amostras, mesmo se `RESET_CAN` ainda estiver pendente. O registro de primeiro fator aplicado exige no minimo as amostras coerentes e cobertura explicita. Fonte 'OEM' nao e igual a abastecimento medido. Falar claramente quando a ECU/painel nao fornecer um instantaneo util.
