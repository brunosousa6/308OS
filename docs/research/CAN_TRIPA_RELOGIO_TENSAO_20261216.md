# C18 — Trip A, relógio e tensão elétrica

Investigação local de 16/12/2026. A central de campo usava Raise(FD) a 38400. Em 15/12, foram atualizados juntos o CanAllInOne para `v.26.10.30A_3.0[2400]` e o perfil `…_all` para `…_all_m` (Mid). As conclusões de campo abaixo valem para essa combinação. [Registro da ROM 0.9 NATIVE-EXP](../field/CAMPO_20261215_ROM09_NATIVEEXP.md)

## A. Layout Trip A após a atualização

O log local `diagnostics/session_20261215_nativeexp_campo/logcat_part11.txt` registra `FD 09 34 d0 d1 d2 d3 d4 d5 ck` no RX do enlace serial da caixa Raise. `09` é o número de bytes após `FD`. O checksum é a soma de `09` até `d5`, módulo 256. O tipo `34` traz três u16 big-endian, nesta ordem.

| Offset no quadro, começando em zero | Campo | Escala |
| --- | --- | --- |
| 3–4 | Consumo médio Trip A | bruto ÷ 10 em L/100 km |
| 5–6 | Velocidade média Trip A | km/h inteiros |
| 7–8 | Distância Trip A | km inteiros |

| Hora e linha local | Quadro | Distância | Média L/100 km (km/L) | Velocidade média |
| --- | --- | ---: | ---: | ---: |
| 19:19:41.845 · 76997 | `FD093400A3000E0003F1` | 3 km | 16,3 (6,13) | 14 km/h |
| 19:26:07.645 · 91108 | `FD0934009600110005E9` | 5 km | 15,0 (6,67) | 17 km/h |
| 19:28:12.596 · 96542 | `FD0934008E00130006E4` | 6 km | 14,2 (7,04) | 19 km/h |

**Decodificação.** A verificação de comprimento e checksum passou nas 909 linhas RX de viagem desse arquivo (287 de Trip A, 23 de Trip B e 599 de instantâneo). Os exemplos da tabela correspondem aos offsets de `NwdTripFrame.parseFd`. `NwdTripLog` lê essa via passiva e aplica critérios próprios de sessão e idade. A falha anterior ao vc54 era em outra via, o Parcelable `CarInfo`. O parser ganhou o layout de 143 campos com `B:mEngineOil` entre `mCurrentMachineOil` e `mMileageUnit`, preservando o layout anterior. O registro de campo relata zero rejeições de CarInfo após o vc54. Isso confirma a compatibilidade estrutural observada. A correspondência simultânea com o visor continua pendente.

**“3, 6 e 14”.** O quadro das 19:19 encaixa nos três números se a leitura foi distância, consumo em km/L arredondado à unidade e velocidade média. O quadro das 19:26 é de outro instante e está expresso em L/100 km. Também é possível que o relato misture leituras de momentos ou páginas diferentes. Falta uma foto com horário, página e unidades para resolver a atribuição. Não há evidência para trocar offsets ou escalas. Para calibração, `CalibrationLedger` guarda o fator versionado. `OemFuelWindow308` usa a diferença entre litros acumulados estimados em duas pontas e rejeita reset, distância curta e incerteza excessiva de arredondamento. Os quadros desta tabela, isoladamente, deixam a validação da calibração em aberto.

## B. Consumo instantâneo e autonomia OEM

No caminho `peugeot_3008/raise/CanProtocalUtil.responseTripInfo` do decompilado em `diagnostics/re_tripbutton/`, o tipo `0x33` preenche `TripInfo.mInstantOilConsumption` (d0–d1, u16 BE ÷ 10), `mCanDriverMileage` (d2–d3, u16 BE, candidato a autonomia em km) e `mDistanceMileage` (d4–d5, u16 BE). `NwdTripFrame` preserva esse mapa. A via `TripInfo` alimenta a UI NWD. O `CarInfo` comum Raise tem campos brutos próprios, como `mCanDriverMileage`, exposto por `NwdCarMerger` sem unidade homologada. [Caminhos do TripInfo](NWD_TRIPINFO_RE.md)

O log de 15/12 da ROM 0.9 contém 599 linhas RX `distribution` com tipo `0x33`, todas com comprimento `0E`. Às 18:55:16.404 (linha 25109), `FD0E33FFFF008C199900000000007D` tem instantâneo indisponível. Às 18:55:31.445 (26446), `FD0E330030008C19990000000000AF` tem bruto 48, interpretado como 4,8 L/100 km, e autonomia 140. Às 19:29:14.230 (98474), `FD0E33003C008219990000000000B1` tem bruto 60 (6,0 L/100 km) e autonomia 130. A autonomia alterna entre brutos 140, 135 e 130, e o terceiro slot é sempre `1999` nessa seleção. O parser atual aceita a extensão e valida o checksum sobre todo o quadro. A recepção de valores de instantâneo e autonomia está demonstrada no novo perfil. A unidade no painel e a cadência sem consulta ainda exigem comparação sincronizada. A captura anterior da análise C07 tinha somente sentinelas no instantâneo. [Matriz de latência](CAN01_MATRIZ_LATENCIA.md), [análise C07](RAISE_TRIP_AB_C07_20261210.md)

## C. Reset Trip A

| Pista | Evidência e status |
| --- | --- |
| `FD 04 8F 33 C6`, `FD 04 8F 34 C7`, `FD 04 8F 35 C8` | Consultas documentadas em `RaiseTripQueryFrames` e no fluxo NWD `queryInfo`. Solicitam respectivamente instantâneo, Trip A e Trip B. |
| Haste original, pressão longa com Trip A selecionada | Caminho manual descrito no domínio 19. No log de 15/12 às 19:08:52.785 (linhas 49425–49427) saem as três consultas `0x8F`. Às 19:08:52.812, `FD0934FFFFFFFF000039` tem distância zero e dois campos indisponíveis. Dois ms depois, Trip B informa 137 km em `FD093500A60013008980`, mesmo estado registrado às 19:06:27.153. Às 19:10:56.241, Trip A informa média de 25,9 L/100 km, 6 km/h e 0 km. Sequência compatível com zeragem anterior à leitura, sem marca do gesto ou TX de reset comprovado. |
| Evento de tecla `FD 04 02 20 26` | RX observado em campo. O serviço abre a tela CAN nativa. Falta evidência de comando TX de reset ou de que esse evento identifica pressão longa. [Caminho do botão](RE_WHEEL_BC_VOLUME_PATHS_20261216.md) |
| Botões NWD de reset | `TripFragment.onClick` preenche `mSettingType` (página 1 = 1, página 2 = 2, página 3 = 3) e chama `sendTripCmd`. O controlador Peugeot delega a `requestTripSetting`. O método de `peugeot_3008.raise.CanManager` está vazio no decompilado. `peugeot.xinbas` tem implementação própria, com casos diferentes, sem prova de compatibilidade com Raise(FD) ou com Trip A no perfil ativo. |

Status do comando: `UNVERIFIED_DISABLE_TX` conforme o template de contrato. O catálogo atual tem `TRIP_A_RESET` em `IDEA`, com payload ausente. Para sair desse estado ainda faltam perfil/classe em execução, captura de direção e efeito, e confirmação de Trip A perto de zero com Trip B preservada. Até lá vale a observação passiva e o reset manual do painel.

## D. Relógio do visor superior

Na evidência estática anterior, o perfil `…_no_keep` usa `peugeot.raise`: `CanManager.onTimeChange` recebe a mudança da hora Android e gera via `CanProtocalUtil` um quadro UART Raise tipo `0xA6` com ano, mês, dia, hora e minuto. O perfil histórico `…_keep` usa `peugeot_3008.raise`, onde o emissor equivalente não foi localizado. [Engenharia reversa do painel](P2_14_PAINEL_VOLANTE.md)

Na configuração nova `…_all_m`, `logcat_part11.txt` confirma o envio NWD → caixa Raise. Após `android.intent.action.TIME_SET` às 19:28:20.012, sai `FD08A61A0C0F131C12` em `nwdapp_UartCommunication` (linha 96870), que codifica 15/12/2026 às 19:28. Às 19:29:00.077 aparece `FD08A61A0C0F131D13` (98024), junto do `TIME_TICK`. O comando está comprovado nesse enlace. A classe em execução, eventual intermediação do MCU, transmissão CAN PSA e efeito no visor superior ainda estão em aberto. Sincronização pelo 308OS segue desabilitada. Falta correlacionar a hora Android, o visor e a captura passiva no mesmo ajuste com o perfil ativo.

## E. Fonte de tensão elétrica

| Candidata | Evidência e uso no C18 |
| --- | --- |
| MCU da central | O caminho `McuStateSource` expõe estado usado na gestão de ACC/GOC, sem leitura de tensão publicada nesse contrato. Faltam sinal, unidade e ponto físico de medição. |
| Battery sysfs do Android | Sem nó `voltage_now` identificado e correlacionado com a alimentação de 12 V nesta central. Sem leitura habilitada. |
| Raise / CarInfo | Pesquisa estática e `NwdCarMerger`: parser comum Raise, sub 11, d1–d2 LE16 com divisão inteira por 1000, chegando a `mBatteryVoltage`. Faltam amostras físicas correlacionadas com multímetro e resolução adequada para classificar 11,8 V. [Mapa Raise](NWD_REVERSE_ENGINEERING.md) |
| OBD `0142` | `Obd2Decoder` define tensão no módulo de controle, (256 × A + B) / 1000 V. O campo de 10/12 e o log de 15/12 às 18:51:40.073 (linha 11577) registram `NO DATA`. A tela só aceita uma futura leitura real e fresca já entregue pela Vehicle API. |
| OBD `ATRV` | Candidato a tensão vista pelo adaptador. Está fora da allowlist de `ObdGuard` e há teste explícito de bloqueio em `PidCapabilityTest`. Sem resposta física ou correlação disponível. |

O baseline físico permanece `SEM_FONTE`. O coletor usa o ACC disponível no snapshot NWD real e só consome observações novas do PID 0142 real, dentro do ciclo. Registra estatística por ciclo, inclusive ciclos sem amostra, mantém os 30 ciclos encerrados em JSON e publica eventos de leitura abaixo de 11,8 V ou acima de 15,0 V no BlackBox. O ciclo aberto fica em memória até observar ACC OFF. Perda de processo antes do OFF pode perder o ciclo aberto, e transições ocorridas sem telemetria podem passar despercebidas. A validação física exige ponto de medição conhecido e comparação com multímetro em ACC, partida e motor ligado, sob cargas distintas.
