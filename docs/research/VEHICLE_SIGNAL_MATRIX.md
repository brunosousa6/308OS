# Matriz de sinais do veículo — 308 BR (pesquisa offline)

- Data da pesquisa: 2026-12-04 (fontes externas acessadas nesta data).
- Responsável: agente `research-assistant`.
- Escopo: somente leitura. Nenhum quadro ou comando é proposto ao veículo, à caixa Raise ou à central.
- Fontes externas acessadas via `ctx_index`/`ctx_search` (WebFetch bloqueado pelo hook). Onde houve 403/404/ECONNREFUSED, está registrado.

## 1. Resumo

- **Arquitetura PSA-RE (confirmado na fonte):** T7 = 308 I, arquitetura `AEE2004.ev`; T9 = 308 II, arquitetura `AEE2010` (`AEE2010.ev` a partir de 2017).
- **308 do carro do usuário:** T7 é **provável**. T9 não foi descartado com evidência de campo. Não verificado.
- **Origem do carro:** o usuário informou *308 2015 vendido no Brasil, 1.6 aspirado*. A premissa "fabricado no Brasil" veio do pedido do arquiteto, não do usuário, e tem indícios contrários (seção 2). Conferir a etiqueta/VIN para T7 × T9.
- **Sinais confirmados em campo:** 9 (4 via NWD/Raise e 5 via OBD-II). Os demais estão em "provável" ou "não verificado".
- **Compatibilidade com 308 BR:** nenhuma declarada. Os "confirmados" valem para o carro em que foram medidos.

## 2. Identificação do 308 e arquitetura

| Item | Fato | Fonte | Confiança |
|---|---|---|---|
| T7 = 308 I | README: "T7 the 308 I", "T9 the 308 II" | https://raw.githubusercontent.com/prototux/PSA-RE/master/README.md (linha 12 do arquivo) | confirmado (fonte PSA-RE) |
| Códigos do T7 | T70 = 308 3 portas; T71 = 308 5 portas; T72 = 308 SW; T73 = 408 (China/Mercosul); T75 = RCZ; T76 = CC | https://raw.githubusercontent.com/prototux/PSA-RE/master/cars/T7.yml (bloco `codes`) | confirmado (fonte PSA-RE) |
| Arquitetura do T7 | `AEE2004.ev`, anos 2007–2021, plataforma PF2 | cars/T7.yml (bloco T70–T73) | confirmado (fonte PSA-RE) |
| Arquitetura AEE2004 | "first full CAN cars, 2004 to 2018 (207, 308 I...)", redes HS e LS, LIN | README, tabela de arquiteturas | confirmado (fonte PSA-RE) |
| Redes do bloco 308 | HS.IS, LS.CAR, LS.CONF, LIN.LIN2 | cars/T7.yml, bloco imediatamente antes de `rcz:` | provável (atribuição ao 308 hatch pelo posicionamento no arquivo) |
| Significado das redes | HS = 500 kbit/s; LS = 125 kbit/s; IS = powertrain/chassis; CONF = conforto; CAR = carroçaria | README | confirmado (fonte PSA-RE) |
| Nós principais | BSI = computador de carroçaria e gateway; CMM = motor; BVA = câmbio; CMB = painel | README (bloco de nós) | confirmado (fonte PSA-RE) |
| T9 = 308 II | `T9: peugeot 308 II (2013 on)`; blocos AEE2010.ev a partir de 2017 | cars/T9.yml | confirmado (fonte PSA-RE) |
| Anos 2007–2021 do T7 x 2004–2018 da AEE2004 | Intervalos diferentes para o mesmo código. Não resolvido. | cars/T7.yml; README | não verificado (conflito de fonte) |
| 308 2015 BR = T7 ou T9 | Indícios para T7: 308 1.6 flex anterior ao restyling; perfil Raise é `peugeot_3008`; caixa RZC lista "308 2012–2018" (fonte de baixa confiança, ver FIRMWARE_RESEARCH.md:58). Indício adicional: o próprio T7.yml lista T73 como "408 (China/Mercosur)" e diz que a 408 foi produzida até 2021 "in China/South America". Isso sugere produção de linha T7 na América do Sul, mas não prova produção do 308 no Brasil. | docs/research/FIRMWARE_RESEARCH.md:58; cars/T7.yml | provável (T7) — não confirmado |
| "Fabricado no Brasil" | Não encontrei fonte que confirme. Um anúncio de 2015 aparece como "Origem: Importado" (https://www.fichacompleta.com.br/es/carros/peugeot/308-roland-garros-1-6-turbo-at-2015). Atenção: esse anúncio é de um **1.6 Turbo AT**, outra versão, e não do 1.6 aspirado do usuário. Busca indica 308 restyled de 2016 produzido em El Palomar (Argentina). Porto Real não aparece para o 308. | busca web, 2026-12-04 | não verificado (indícios contrários) |
| Código real do carro | Confirmável pelo usuário (etiqueta/documento do carro ou código do projeto). Não consultei serviço externo de VIN. | — | não verificado |

## 3. Legenda de confiança

- **Confirmado:** validado em campo no carro (STATUS.md, SESSION_HANDOFF.md) ou fonte primária/fonte PSA-RE para o fato de arquitetura.
- **Provável:** decodificado no código do APK NWD, fórmula de fonte pública ou validação de campo ainda pendente, sem validação no carro.
- **Não verificado:** sem fonte acessível, sem suporte observado no carro ou com contradição documentada.
- Regra aplicada: um ID do PSA-RE nunca entra como confirmado. A caixa Raise não expõe o CAN bruto.

## 4. Matriz de sinais

Colunas: Sinal | Descrição | Unidade | Origem (CAN PSA id / Raise 0x.. / OBD PID) | Validade/faixa | Prioridade | Confiança | Evidência | Compatibilidade com o 308 BR

| Sinal | Descrição | Unidade | Origem | Validade/faixa | Prioridade | Confiança | Evidência | Compatibilidade 308 BR |
|---|---|---|---|---|---|---|---|---|
| velocidade | Velocidade do veículo | km/h | NWD CarInfo (via Raise); ID de quadro não identificado. CAN PSA: não verificado | faixa não documentada | Alta | confirmado | SESSION_HANDOFF.md:19 ("= GPS") | Campo neste carro; não generalizar |
| hodometro | Odômetro total | km | NWD CarInfo (via Raise); CAN PSA não verificado | crescente | Média | confirmado | SESSION_HANDOFF.md:19 ("= painel") | Campo neste carro |
| temp_externa | Temperatura ambiente | °C | Raise 0x36 → `mstrOuttemp` (código); CarInfo em campo | −40 tratado como inválido (provável) | Média | confirmado | SESSION_HANDOFF.md:19; NWD_TRIPINFO_RE.md:7, 9 | Campo neste carro |
| piscas | Setas esquerda/direita | bool | NWD CarInfo (via Raise) | on/off | Média | confirmado | SESSION_HANDOFF.md:19 | Campo neste carro |
| portas | Estado de portas (abertura, bits FL/FR/BL/BR/porta-malas) | bool por porta | Raise 0x38 e quadro `6E 03 01` via callback DoorInfo (código, NWD_TRIPINFO_RE.md:7; ADR-007:8) | aberta/fechada; capô UNKNOWN | Média | provável | docs/decisions/ADR-007-portas-e-midia-nwd-leitura.md:3 ("validação física fica para a próxima ida à central"), :26 | Não validado no carro; confirmar na central |
| marcha_re | Marcha engatada / ré | — | NWD CarInfo `mGear`; "ré por MCU" (código). CAN PSA não verificado | R/N/D | Alta | provável | NWD_REVERSE_ENGINEERING.md:749 (campo "não verificado") | Não verificado no carro |
| freio_mao | Freio de estacionamento | bool | NWD CarInfo `mHandbrake` (código, `comum sub 6 d1 bit0`) | — | Média | não verificado | NWD_REVERSE_ENGINEERING.md:747; STATUS.md:158 (CAN não confiável; 0 com freio puxado) | Não usar sem validação |
| rpm_can | Rotação do motor via CAN | rpm | NWD CarInfo `mEngineSpeed`, provavelmente ausente (−1 com motor ligado). Raise: não mapeado | — | Alta | não verificado (provável ausente) | NWD_REVERSE_ENGINEERING.md:730 | Usar OBD 0x0C |
| temp_motor_can | Temperatura do líquido via CAN | °C | Parser Raise não trata (NWD_TRIPINFO_RE.md:7); CarInfo −40/0 = sem dado (STATUS.md:158) | — | Alta | não verificado | STATUS.md:158 | Usar OBD 0x05 |
| combustivel_can | Nível do tanque via CAN | % | Nenhum campo identificado no código; OBD 0x2F não suportado observado | — | Alta | não verificado | ObdPollPlan.java:18; STATUS.md:156 | Sem fonte no CAN |
| consumo_inst | Consumo instantâneo | unidade não confirmada (L/100 km ou km/L) | Raise 0x33 bytes instantâneo/10 (código) | /10 aplicado | Média | provável | NWD_TRIPINFO_RE.md:9; NwdTripFrame.java:7 | Exige fluxo 0x8F (seção 5) |
| autonomia | Autonomia estimada | km | Raise 0x33 (código) | faixa não documentada | Média | provável | NWD_TRIPINFO_RE.md:9; NwdTripFrame.java:21 | Exige fluxo 0x8F |
| dist_viagem_inst | Distância da viagem atual (instantâneo) | km | Raise 0x33 d4–5 BE16 (código; "UI-só") | — | Média | provável | NWD_REVERSE_ENGINEERING.md:736 | Exige fluxo 0x8F |
| trip_a_consumo | Trip A — consumo médio | unidade não confirmada, /10 | Raise 0x34 (código) | /10 aplicado | Média | provável | NWD_TRIPINFO_RE.md:9; NwdTripFrame.java:21 | Exige fluxo 0x8F |
| trip_a_vel_media | Trip A — velocidade média | km/h | Raise 0x34 (código) | faixa não documentada | Média | provável | NwdTripFrame.java:21 | Exige fluxo 0x8F |
| trip_a_dist | Trip A — distância | km | Raise 0x34 (código) | faixa não documentada | Média | provável | NWD_TRIPINFO_RE.md:9 | Exige fluxo 0x8F |
| trip_b_consumo | Trip B — consumo médio | unidade não confirmada, /10 | Raise 0x35 (`TRIP_B = 0x35`, código) | /10 aplicado | Média | provável | NwdTripFrame.java:14; NWD_TRIPINFO_RE.md:9 | Exige fluxo 0x8F |
| trip_b_vel_media | Trip B — velocidade média | km/h | Raise 0x35 (código) | faixa não documentada | Média | provável | NwdTripFrame.java:21 | Exige fluxo 0x8F |
| trip_b_dist | Trip B — distância | km | Raise 0x35 (código) | faixa não documentada | Média | provável | NWD_TRIPINFO_RE.md:9 | Exige fluxo 0x8F |
| tensao_can | Tensão da bateria via CAN | V | CAN PSA não verificado. OBD 0x42 nunca respondeu no carro | — | Média | não verificado | ObdPollPlan.java:18 | Sem fonte |
| luzes_can | Luzes (faróis, lanternas) | — | CAN PSA não verificado. Raise não listado no despacho de tipos (NWD_TRIPINFO_RE.md:7) | — | Baixa | não verificado | NWD_TRIPINFO_RE.md:7 | Sem fonte |
| steer_angle_psa | Ângulo do volante (referência CAN PSA) | ° | PSA CAN `0x305` `STEERING_WHEEL_ANGLE`, HS.IS, 7 bytes, 10 ms | Exemplo decodificado na fonte: −10,0 | Baixa | provável | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/HS.IS/305.yml; README (exemplo) | Não acessível pela Raise; sem campo |
| OBD 01 05 | Temperatura do líquido de arrefecimento | °C | OBD-II Modo 01 PID 0x05; A−40 | −40 a 215 | Alta | confirmado | STATUS.md:184 ("líquido 80 °C") | Campo neste carro (ELM327 via SPP) |
| OBD 01 0C | Rotação do motor | rpm | OBD 0x0C; (A×256+B)/4 | 0 a 16383,75 | Alta | confirmado (com inconsistência, seção 8) | STATUS.md:184 ("410C0C1F"); fórmula em fonte secundária (busca) | Campo neste carro |
| OBD 01 0D | Velocidade OBD | km/h | OBD 0x0D; A | 0 a 255 | Alta | confirmado | STATUS.md:184 ("0 km/h", parado) | Campo neste carro |
| OBD 01 0F | Temperatura do ar de admissão | °C | OBD 0x0F; A−40 | −40 a 215 | Média | confirmado | STATUS.md:184 ("admissão 50 °C") | Campo neste carro |
| OBD 01 11 | Posição da borboleta | % | OBD 0x11; A×100/255 | 0 a 100 | Média | confirmado | STATUS.md:184 ("borboleta 12%") | Campo neste carro |
| OBD 01 04 | Carga calculada do motor | % | OBD 0x04; A×100/255 (`Obd2Decoder.java:61`) | 0 a 100 | Média | provável | Obd2Decoder.java:61; SAE J1979 (via busca, fonte secundária) | Sem campo; é PID do conjunto básico (ObdPollPlan.java:27) |
| OBD 01 0B | Pressão do coletor (MAP) | kPa | OBD 0x0B; A (`Obd2Decoder.java:65`) | 0 a 255 | Média | provável | Obd2Decoder.java:65 | Sem campo; suporte no 1.6 não observado |
| OBD 01 0E | Avanço de ignição | ° | OBD 0x0E; A/2−64 (`Obd2Decoder.java:68`) | −64 a 63,5 | Baixa | provável | Obd2Decoder.java:68 | Sem campo |
| OBD 01 10 | Fluxo de ar (MAF) | g/s | OBD 0x10; (A×256+B)/100 (`Obd2Decoder.java:70`) | 0 a 655,35 | Média | não verificado (suporte) | ObdPollPlan.java:18 ("0110 nunca respondeu") | Não respondeu no carro |
| OBD 01 2F | Nível de combustível | % | OBD 0x2F; A×100/255 (`Obd2Decoder.java:74`) | 0 a 100 | Alta | não verificado (suporte) | ObdPollPlan.java:18 ("012F nunca respondeu"); STATUS.md:156 | Não respondeu no carro |
| OBD 01 42 | Tensão do módulo de controle | V | OBD 0x42; (A×256+B)/1000 (`Obd2Decoder.java:77`) | 0 a 65,535 | Média | não verificado (suporte) | ObdPollPlan.java:18 ("0142 nunca respondeu") | Não respondeu no carro |
| OBD 01 46 | Temperatura ambiente (OBD) | °C | OBD 0x46; A−40 (`Obd2Decoder.java:78`) | −40 a 215 | Baixa | não verificado (suporte) | ObdPollPlan.java:18 ("0146 nunca respondeu") | Não respondeu; Raise 0x36 já cobre |
| OBD 01 5E | Vazão de combustível do motor | L/h | OBD 0x5E; (A×256+B)/20 (formula não verificada em fonte primária) | 0 a 3276,75 (fonte Scribd); outra fonte diz 3212,75 | Média | não verificado | busca web (Scribd: https://www.scribd.com/document/399698761/OBD-II-PIDs-pdf); não está no código | Sem suporte observado |
| OBD 01 52 | Porcentagem de etanol | % | OBD 0x52; A×100/255 (`Obd2Decoder.java:79`) | 0 a 100 | Alta (flex) | provável | Obd2Decoder.java:79; commit f1505e1 (etanol na estimativa) | Suporte no carro não observado |
| OBD 01 5C | Temperatura do óleo | °C | OBD 0x5C; A−40 (`Obd2Decoder.java:80`) | −40 a 215 | Baixa | provável | Obd2Decoder.java:80 | Sem campo |
| OBD 01 1F | Tempo com motor ligado | s | OBD 0x1F; 256A+B (`Obd2Decoder.java:72`) | 0 a 65535 | Baixa | provável | Obd2Decoder.java:72 | Sem campo |
| OBD 01 21 | Distância com MIL acesa | km | OBD 0x21; 256A+B (`Obd2Decoder.java:73`) | 0 a 65535 | Baixa | provável | Obd2Decoder.java:73 | Sem campo |
| OBD 01 31 | Distância desde limpeza de DTC | km | OBD 0x31; 256A+B (`Obd2Decoder.java:75`) | 0 a 65535 | Baixa | provável | Obd2Decoder.java:75 | Sem campo |
| OBD 01 33 | Pressão barométrica | kPa | OBD 0x33; A (`Obd2Decoder.java:76`) | 0 a 255 | Baixa | provável | Obd2Decoder.java:76 | Sem campo |

Contagem: confirmado 9; provável 21; não verificado 11. Total 41.

## 5. Relação com o protocolo Raise

Relação entre fontes. Não é um formato novo.

- **Quadro de viagem (código, C):** `2E tipo 06 d0..d5 chk`, big-endian, `chk = soma(tipo..dados) ^ FF` (`RaiseCanProtocal2E`). Origem: docs/research/NWD_TRIPINFO_RE.md:9.
- **Tipos decodificados pelo parser da NWD (C):** 0x02 (tecla SWC), 0x08 (radar), 0x21 (A/C), 0x27 (idioma), 0x29 (ângulo), 0x38 (portas), 0x33/0x34/0x35 (viagem), 0x36 (temperatura externa). Origem: NWD_TRIPINFO_RE.md:7.
- **Pedido da NWD (C):** para abrir a aba de viagem, a NWD envia à caixa `requestHostSetting` (0x8F) com dado 51/52/53 (`CanProtocalUtil.java:560-567`). Os quadros 0x33–0x35 chegam depois. Origem: NWD_TRIPINFO_RE.md:8.
- **Recepção passiva (N):** não está provado que a caixa envie 0x33–0x35 sem pedido.
- **Caminho pelo log (revisão de 2026-12-02, NWD_TRIPINFO_RE.md:1–3):** `DataHandler.distribution` chama `CanLog.print(bArr)` para todo quadro, mas só emite com `canapp_debug=1`, lido no `init` do processo. A captura de 2026-11-29 ligou a chave com o processo já iniciado e não tem os quadros. **[correção do arquiteto, 2026-12-04]** `canapp_debug` é uma chave de `settings` (`settings put system canapp_debug 1`), não setprop; ligá-la + reiniciar está **autorizado pelo usuário para a próxima visita** (runbook passo 7, desfazer no fim).
- **Decisão do arquiteto (2026-12-04):** o 308 OS **nunca** envia 0x8F (escrita; ADR-004). Quem envia é o app da própria NWD, no uso normal da tela de viagem dela; o 308 OS só observa passivamente (log com `canapp_debug`, runbook passo 7). Recepção sem pedido segue não comprovada.
- **Relação CAN PSA → Raise:** nenhum ID PSA foi relacionado a um quadro Raise. Não verificado. A caixa traduz o CAN, mas o mapeamento publicado não foi encontrado.
- **Formato 0xFD (JunsunPSARemote):** variante de protocolo diferente do cabeçalho 2E (docs/research/FIRMWARE_RESEARCH.md:59). Não relacionar com esta caixa sem nova evidência.

## 6. OBD-II

- Fórmulas de 0x0C (rpm) e demais PIDs: consistentes entre fontes secundárias (busca web: Wikipedia "OBD-II PIDs", x-engineer). A norma SAE J1979 original não foi acessada. Os sites csselectronics e sparkfun retornaram 403.
- O conjunto básico do código é `{0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x2F, 0x42, 0x46}` (ObdPollPlan.java:27). Na prática, 0x10, 0x2F, 0x42 e 0x46 não responderam no carro em 2026-12-01 (ObdPollPlan.java:18; STATUS.md:156).
- Os PIDs 0x2F, 0x42 e 0x46 estão marcados como "não verificado (suporte)". Para checar o bitmap de suporte, usar `01 00`, `01 20` e `01 40`, que o código já lê (Obd2Decoder.java:26).

## 7. Licença

- **PSA-RE (prototux/PSA-RE): Apache License 2.0.** Verificado no arquivo LICENCE (https://raw.githubusercontent.com/prototux/PSA-RE/master/LICENCE) e no README (seção "Licence"). Permite uso e redistribuição com atribuição. Recomendação: citar a fonte e não copiar os YAMLs inteiros.
- **JunsunPSARemote (morcibacsi): GPL-3.0.** Verificado no arquivo LICENSE (https://raw.githubusercontent.com/morcibacsi/JunsunPSARemote/master/LICENSE). É copyleft. Usar só como referência de protocolo. Não copiar código sem decisão de licenciamento do arquiteto.
- **explorer.openleo.org:** não indexável (ECONNREFUSED). Licença desconhecida. Não usar seus dados até verificar.
- **SAE J1979 (norma OBD):** norma paga. Os fatos foram usados só via fontes secundárias citadas.
- **Repositórios de headunit (openauto, open-headunit, openhu):** não usados nesta matriz.

## 8. Incertezas e bloqueios

1. **IDs CAN PSA:** a listagem HTML de `buses/AEE2004.full/HS.IS` está paginada e incompleta. `0B6.yml` retornou 404 (arquivo não existe). Apenas `305.yml` foi lido.
   - **DBC não versionado:** o README (linha 45–46) diz que os DBC são gerados com `python3 tools/export_dbc.py --arch AEE2004.full -o dbc/`. Não há arquivo `.dbc` no repositório para indexar. Não executei o gerador (fora do escopo offline e sem clonar). O explorer.openleo.org, que também exporta DBC, retornou ECONNREFUSED.
   - Por isso os IDs de velocidade, rpm, temperatura, combustível, consumo, autonomia, trip, tensão, portas, luzes, ré e freio de mão continuam **não verificados** nesta matriz.
   - Caminho para fechar o bloqueio: clonar o repositório localmente (não baixar binários) e rodar o exportador em `AEE2004.ev` em ambiente offline, ou pedir ao arquiteto a autorização para isso.
2. **T7 x T9 do carro:** provável T7 (seção 2). Não confirmado. Confirmar com o código do projeto na etiqueta/documento do carro.
3. **Fabricação no Brasil:** não verificada. Indícios contrários (importado, El Palomar). Não usar a premissa como fato.
4. **Quadros 0x33–0x35:** decodificados no código, sem validação. O pedido 0x8F da NWD é necessário e não se sabe se a caixa envia sem pedido (N). Decisão para o arquiteto (seção 5).
5. **Freio de mão via CAN:** não confiável (STATUS.md:158).
6. **Inconsistência de rpm:** STATUS.md:184 diz "783 rpm" para `410C0C1F`. Pela fórmula (0x0C×256 + 0x1F)/4 = **775,75 rpm**. Não foi resolvido. Registrar e revisar o dado de campo.
7. **Suporte OBD no 1.6 flex:** 0x10, 0x2F, 0x42 e 0x46 não responderam. Confirmar o bitmap de suporte antes de usar.
8. **Anos do T7:** T7.yml diz 2007–2021; README diz AEE2004 de 2004 a 2018. Não resolvido.
9. **Portas:** o ADR-007 registra que a validação física fica para a próxima ida à central. Por isso está como provável, e não confirmado.
10. **Acesso externo limitado:** API do GitHub e árvore de arquivos deram 403; csselectronics e sparkfun deram 403; explorer.openleo.org deu ECONNREFUSED. Foram usados raw.githubusercontent.com e buscas web.
11. **Perfil Raise `peugeot_3008`:** indício, não prova, de compatibilidade do protocolo com o 308. Não declarar compatibilidade.
12. **Escalonamento:** qualquer uso destes sinais em código ou decisão técnica deve passar pelo firmware-engineer e pelo arquiteto.

## 9. Fontes

- https://raw.githubusercontent.com/prototux/PSA-RE/master/README.md
- https://raw.githubusercontent.com/prototux/PSA-RE/master/architectures.yml
- https://raw.githubusercontent.com/prototux/PSA-RE/master/cars/T7.yml
- https://raw.githubusercontent.com/prototux/PSA-RE/master/cars/T9.yml
- https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/HS.IS/305.yml
- https://github.com/prototux/PSA-RE/tree/master/buses/AEE2004.full/HS.IS (listagem paginada)
- https://raw.githubusercontent.com/prototux/PSA-RE/master/LICENCE
- https://raw.githubusercontent.com/morcibacsi/JunsunPSARemote/master/LICENSE
- https://www.fichacompleta.com.br/es/carros/peugeot/308-roland-garros-1-6-turbo-at-2015 (busca; origem "Importado")
- https://en.wikipedia.org/wiki/OBD-II_PIDs (busca; fórmulas de 0x0C)
- Código: `android/app/src/main/java/br/os308/shell/vehicle/NwdTripFrame.java:7,14,21`; `Obd2Decoder.java:26,61–80`; `ObdPollPlan.java:18,27`
- Docs: `docs/research/NWD_TRIPINFO_RE.md:1–3,7,8,9`; `docs/research/NWD_REVERSE_ENGINEERING.md:730,736,747,749`; `docs/research/FIRMWARE_RESEARCH.md:58,59`; `docs/decisions/ADR-007-portas-e-midia-nwd-leitura.md:3,8,26`; `SESSION_HANDOFF.md:19`; `STATUS.md:156,158,184`
