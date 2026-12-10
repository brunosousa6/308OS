# CAN01 + CAN03: matriz de fontes públicas (CAN conforto/info, tanque, etanol)

- Data da pesquisa: 2026-12-10. Escopo: leitura de fontes públicas (offline). Nada foi enviado ao carro, à caixa Raise ou à central.
- Agente: research-assistant. Conclusões técnicas ficam para o firmware-engineer/arquiteto; este arquivo não autoriza nenhum comando.
- Carro (perfil do projeto): 308 Active T7/T71, 2014 AR, ano/modelo 2015, EC5 Flex 1587 cm3. ECU ME7.4.9 e BSI04EV2 são prováveis, **não confirmadas**.
  Campo: OBD ISO 14230-4 KWP fast (ATDPN=A5); bitmaps modo 01 `4100BE3EB811` / `412080000001` / `414002000400` (012F, 0152, 015E não anunciados).
- Ressalva global (vale para TODAS as linhas): a central NWD não está no CAN do carro; ela recebe quadros FD da caixa Raise. Não há tabela de tradução
  Raise <-> CAN PSA (não verificado). "Existe no CAN" não significa "a central consegue ler".
- Os bytes/IDs abaixo estão **"como publicado"**. Não são comandos. Não executar, não codificar em produção, não incluir em whitelist sem trace do mesmo carro.
- Escala de classificação: **confirmado** (observado neste carro) / **provável** (mesma plataforma/arquitetura nominal; não observado aqui) / **não verificado** (outro modelo/ano/arquitetura, ou sem leitura direta da fonte).
  Nenhum achado desta pesquisa é "confirmado para este carro".

## 1. Proveniência das fontes de dados (PSA-RE)

| Item | Valor |
|---|---|
| Repositório | https://github.com/prototux/PSA-RE, licença **Apache-2.0** (arquivo `LICENCE` lido) |
| Estado lido em 2026-12-10 | `master`, `currentOid` b4f092cdd1f8001bb20d1d11861ddaf6c6c76ef2 (cabeçalho da página de árvore) |
| Estado da pesquisa anterior | commit 67f7581e7622410efdbb29c7eda3b86982b9b450 (docs/research/PSA_AEE2004EV.md, 2026-12-04). Pode haver diferença entre os dois estados; os trechos abaixo foram relidos em `master` e conferidos contra a extração local `vehicle/psa/*.json` |
| Leitura de quadros | `raw.githubusercontent.com/prototux/PSA-RE/master/buses/...` (arquivos YAML) e extração local `C:\308OS\vehicle\psa\aee2004ev_signals.json` (heurística do extrator; ver PSA_AEE2004EV.md) |
| Notação de bits | `byte.bit-byte.bit`, bytes a partir de 1; físico = bruto x fator + offset |
| Barramentos T71 (PSA-RE `cars/T7.yml`) | HS.IS CAN 500 kbit/s, LS.CAR CAN 125 kbit/s, LS.CONF CAN 125 kbit/s |

## 2. Tabela principal

Legenda da coluna "aplica": P = provável, NV = não verificado. Sempre acompanhada da ressalva global (central só vê a Raise).

### 2.1 Combustível, consumo, odômetro, portas, luzes (CAN do carro, PSA-RE)

| Tema | Fonte (URL exata) | Licença | Modelo/ano/arquitetura da fonte | ID / sinal como publicado | Aplica ao nosso carro? | O que falta (captura passiva) |
|---|---|---|---|---|---|---|
| Nível combustível, litros | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.ev/HS.IS/612.yml | Apache-2.0 | T7 (todas as versões, 2007-2021), AEE2004.ev, **HS.IS** (CAN 500k) | 0x612 `BSI_DATA_3`, DLC 6, 100 ms, emissor BSI. `FUEL_LEVEL` bits 4.7-4.0, uint, fator 0,5 L, max 127, inválido 0xFF. Quadro substitui o do AEE2004.full | **P** (arquitetura nominal igual; escala e presença no T71 BR não vistas) | Só visível no CAN do carro, não na tomada ELM. Captura passiva listen-only no HS.IS (hardware externo, decisão do arquiteto) ou achar equivalente nos quadros FD da Raise correlacionando com abastecimentos e painel |
| Nível combustível, % | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/LS.CONF/161.yml | Apache-2.0 | AEE2004.full (herdado pelo ev), **LS.CONF** (CAN 125k) | 0x161 `BSI_GAUGES`, DLC 7, 500 ms, emissor BSI. `FILTERED_FUEL_LEVEL` bits 4.7-4.0, uint, fator 1, 0-100 %, inválido 0xFF; `ENGINE_OIL_TEMPERATURE` 3.7-3.0, offset -40 °C; `ENGINE_OIL_LEVEL` 7.7-7.0 | **P** (idem) | Idem. Comparar % com marcador do painel em >=3 níveis e um abastecimento conhecido |
| Nível, bruto/filtrado (L) | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/LS.CAR/231.yml e .../LS.CAR/235.yml | Apache-2.0 | AEE2004.full, LS.CAR | 0x231 `ADDITIVE_SYSTEM_VEHICLE_INFO` (`FUEL_LEVEL_RAW` 1.7-1.0, `FUEL_LEVEL_FILTERED` 2.7-2.0, 0,5 L) e 0x235 (`FUEL_LEVEL_RAW_2`, `FUEL_LEVEL_FILTERED_DISPLAYED`, 0,5 L). Na extração local `senders: []`, `sender_in_t7: null` | **NV** (nenhum emissor do T7 declarado; provavelmente ausente neste carro). **Correção** à tabela de PSA_AEE2004EV.md §4 (linha "Odômetro / nível"), que os listava como candidatos | Nada a capturar antes de confirmar que o quadro existe no T71 |
| Volume abastecido | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.ev/HS.IS/ (quadro 0x432, lido via extração local `aee2004ev_signals.json:1224`) | Apache-2.0 | AEE2004.ev, HS.IS | 0x432 `BSI_CABIN_DATA_3`, 50 ms, emissor BSI. `ADDED_FUEL_VOLUME` 4.7-4.0, fator 0,5 L, max 126,5, inválido 0xFF. Sem relação com consumo | **P** (nominal). Não relido no YAML cru | Abastecer volume conhecido com captura ligada; verificar se o campo muda e se corresponde aos litros |
| Autonomia e consumo instantâneo | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/LS.CONF/221.yml (lido via extração local `:1277`) | Apache-2.0 | AEE2004.full, LS.CONF | 0x221 `TRIP_GENERAL_INFOS`, DLC 7, 1000 ms, emissores BSI/ICSV. `AUTONOMY` 4.7-5.0 16 bit, 1 km; `TRIP_INSTANT_FUEL_CONSUMPTION` 2.7-3.0 16 bit, 0,1 L/100 km; `TRIP_DIST_LEFT` 6.7-7.0 | **P**. O projeto já mede autonomia via Raise 0x33 slot 1 (CONFIRMADO_EM_CAMPO, `MATRIZ_FONTES_TANQUE_ETANOL.csv`); este quadro seria a origem provável do número | Correlacionar `AUTONOMY` CAN com o valor Raise já capturado; é a ponte mais barata para validar a tradução Raise |
| Odômetro, temp. externa | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.ev/ (quadro 0x0F6, extração local `:1256` LS.CONF e `:1311` LS.CAR) | Apache-2.0 | AEE2004.ev, LS.CONF e LS.CAR | 0x0F6 `BSI_SLOW_DATA`, 500 ms + gatilho, emissor BSI. `TOTAL_MILEAGE` 3.7-5.0 24 bit, 0,1 km; `EXTERNAL_TEMPERATURE` 6.7-6.0, 0,5 °C, offset -40 | **P** | Comparar com odômetro do painel |
| Portas, capô, mala, tampa do tanque | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.full/LS.CONF/220.yml (extração local `:1276`) | Apache-2.0 | AEE2004.full, LS.CONF | 0x220 `DOOR_STATUS`, DLC 2, 500 ms + gatilho, emissor BSI. Byte 1: bit 7 porta diant. esq., 6 diant. dir., 5 tras. esq., 4 tras. dir., 3 mala, 2 capô, 1 vidro traseiro, 0 `FUEL_CAP`; byte 2 bit 7 tipo (5/3 portas) | **P** | Abrir/fechar cada porta em sequência registrada e ver se algum campo da Raise muda. A Raise já tem campo de portas? (a cruzar com NWD_CANSETTING_RE_2.md) |
| Travas centralizadas | extração local, quadro 0x14C `CENTRAL_LOCKING_WINDOW_COMMAND` (LS.CONF e LS.CAR, 100 ms + gatilho, emissor BSI) | Apache-2.0 | AEE2004.ev/full | **Só o nome do quadro foi lido.** Sinais de estado das travas não foram lidos; o nome sugere **comando**, não estado | **NV** | Ler `buses/.../14C.yml` e procurar sinal de estado (não comando) |
| Luzes (cruzamento, farol alto, lanterna, neblina, setas) | https://raw.githubusercontent.com/prototux/PSA-RE/master/buses/AEE2004.ev/HS.IS/612.yml | Apache-2.0 | AEE2004.ev, HS.IS | 0x612, byte 2: bit 7 pisca esq., 6 pisca dir., 3 neblina diant., 2 farol alto, 1 cruzamento, 0 lanterna (`*_STATE`/`*_REQUEST`) | **P** | Ligar/desligar luzes com captura e conferir a Raise |
| Luz de cortesia / interna | extração local (filtro `COURTESY/INTERIOR_LIGHT/DOME/CEILING/CABIN_LIGHT/LAMP`) | n/a | AEE2004.ev | **Nenhum sinal encontrado** pelo extrator. O filtro é por nome; ausência não prova ausência | **NV** | Busca por nome PT/FR (`PLAFONNIER`, `COURTOISIE`) nos YAML de LS.CONF; testar abrir porta com captura |

### 2.2 Diagnóstico proprietário (ECU e BSI), como publicado (**não executar**)

| Tema | Fonte (URL exata) | Licença | Modelo/ano/arquitetura da fonte | Endereço/serviço como publicado | Aplica? | O que falta |
|---|---|---|---|---|---|---|
| Teor de etanol, ECU | https://raw.githubusercontent.com/prototux/PSA-RE/master/diag/AEE2004.ev/CMM/ME749_EC5/lids/C0.yml | Apache-2.0 | T7 (AEE2004.ev, nó CMM, modelo `ME749_EC5`), 32 bytes, `kind: live`, `access: read` | LID 0xC0, serviço 0x21 (leitura). `PERCENTAGE_OF_ALCOHOL` bits 20.7-20.0, fator 0,39, "%" (max 99,45). No mesmo LID: `ALCOHOL_METER` 21.7-22.0 16 bit (unidade "L", sem fator), `ESTIMATED_TEMPERATURE_FUEL` 27.7-27.0 offset -32 °C | **P para a família nominal** (o PSA-RE atribui ME749_EC5 ao T7; ver conflito abaixo). Para este carro: **NV** | Part number real da ECU (etiqueta) e confirmar se é ME749_EC5. Ver captura passiva e decisão no item 4 |
| Endereço da ECU | https://raw.githubusercontent.com/prototux/PSA-RE/master/diag/AEE2004.ev/CMM/ME749_EC5/ecu.yml | Apache-2.0 | idem | `can-tp`, `protocols: [UDS, KWP-PSA2000]`, req 0x6A8 / resp 0x688 (tomada de diagnóstico "através da passerelle" e HS.IS), tester present `3E` a 1000 ms; identificação `21 FE`, nº da ECU nos bytes 22-24 (BCD); serviços 0x11 0x14 0x17 0x21 0x27 0x30 0x31 0x34 0x3E 0x81 0x82 | **Conflito de transporte:** a fonte descreve CAN-TP; o carro, na tomada OBD, fala **K-line KWP fast (A5)**. Não há prova de que o endereço CAN seja acessível pela via ELM atual, nem que a ECU deste carro responda a `21 C0` | Ver captura passiva (identificação por etiqueta/modo 09, sem escrita) |
| BSI, endereço | https://raw.githubusercontent.com/prototux/PSA-RE/master/diag/AEE2004.full/BSI/BSI/ecu.yml | Apache-2.0 | AEE2004.full, modelo `BSI`, `cars` inclui T7 (variantes T7_V1_2..T7_V1_7, peças 9664058780, 9664059180, 9663798180, 9654425680, 9804381880) | req 0x752 / resp 0x652 (CAN-TP, KWP-PSA2000), também 29 bits 0x18DA40F1/0x18DAF140, 0x620/0x504, 0x7A0/0x7A1, 0x7B0/0x7C0. Identificação `21 80`, part number nos bytes 1-5 (BCD). Serviços 0x10 0x14 0x17 0x21 0x27 0x30 0x31 0x32 0x35 0x3B 0x3E 0x81 0x82. Nota do arquivo: alguns LIDs de config/medida não têm formato fixo, o ECU envia sua tabela (`35 <raiz B0/C0/D0> 00 00 <n> 11`) | **P** (BSI de T7 existe na lista; nenhuma peça confirmada neste carro) | Foto da etiqueta da BSI e cruzamento com as peças listadas (passivo, sem TX) |
| Nível via LID da BSI | https://github.com/prototux/PSA-RE/tree/master/diag/AEE2004.full/BSI/BSI/lids | Apache-2.0 | idem | Lista de LIDs: 80 81 82 84 87 8B 8C 8D B0-BA BD C0-C3 C5-CD D2 D3 FE. **Lidos por mim**: B0, B2, C0, C1, C2, C3, C5, C6. Sem sinal de combustível nesses | **Sem evidência** nos LIDs lidos. **Não lidos**: 80-8D, B1, B3-BA, BD, C7-CD, D2, D3, FE. Como há tabela mapeada, nível pode estar em LID mapeado | Ler os LIDs restantes em fase offline (não exige carro) |
| Nível via 0x6FA / `21 51` | https://github.com/fdittgen-png/tankstellen/issues/1401 | **não verificada** (licença da issue/repo não lida) | App Flutter de terceiros; texto diz "Supports 308/3008/508 (post-2008 PSA platform 2/EMP2). Older PSAs return no-data - fail gracefully back to 0x2F" | Cabeçalho `0x6FA` (chamado "BSI"), comando `21 51`, escala `byte x 0.5` -> litros; broadcast do painel em 0x0E6. Chamado "UDS" apesar de 0x21 ser KWP; 0x6FA não coincide com o 0x752/0x652 da BSI no PSA-RE para AEE2004 | **NV** (outra plataforma; o próprio texto exclui PSAs antigas). Não usar | Nada a capturar; descartar como comando. Útil só como ideia de parser |
| Zonas KWP PSA (genérico) | https://github.com/ludwig-v/arduino-psa-diag | GPL-3.0 | Sketch Arduino, CAN-BUS PSA (KWP2000 IS 500k e HAB 125k; AEE2004/AEE2010) | Comandos listados: `3E`, `81`, `82`, `17FF00`, `14FF00` (limpar falhas), `21XX` (ler zona), `27xx` (seed/key), `34XX..` (escrever zona). Pinos CAN 3/8 na tomada | **NV** para nível/etanol (README não lista zona de combustível). Contém comandos de escrita e desbloqueio: **não usar** | Nada. Apenas referência de formato de resposta (`61 XX ...`) |
| Teor de etanol, conceito (outro modelo) | https://omecanico.com.br/sistema-flex-da-peugeot/ | sem licença declarada (artigo de imprensa) | Peugeot 206/207 flex BR, injeção "Bosch ME 7.4.4" (não 7.4.9) | Texto: o módulo reconhece a mistura pela **sonda lambda** (curva de injeção/avanço), "a porcentagem de álcool é informada nos parâmetros do CCM e interpretado pelo PPS"; a boia do tanque informa a CSI (BSI) de abastecimento >5 L, que avisa o CCM | **NV** como prova. Indício conceitual: nesta família Peugeot flex **não há sensor físico de etanol**; há um valor interno do CCM | Confirmar o modelo exato da ECU (206/207 usavam 7.4.4) |

### 2.3 Ferramentas e fontes genéricas

| Tema | Fonte (URL exata) | Licença | Modelo/ano/arquitetura da fonte | O que oferece | Aplica? |
|---|---|---|---|---|---|
| PIDs SAE (012F, 0152, 015E) | https://github.com/brendan-w/python-OBD (+ `docs/Command Tables.md`) | GPL-2.0 | genérico | Nomes/decoders de PIDs. Não prova resposta no carro | NV: o carro não anuncia 012F/0152/015E (CONFIRMADO_EM_CAMPO, `ECU_PIDS_REAIS_20261210.md`) |
| Decodificar DBC/CAN offline | https://github.com/cantools/cantools | MIT | genérico | Parser DBC/KCD e decode | Ferramenta; ligar ao export DBC do PSA-RE (`tools/export_dbc.py`, **não executado**) |
| Análise de logs CAN | https://github.com/collin80/SavvyCAN | MIT | genérico | GUI de análise de logs CAN | Ferramenta; formatos a conferir antes do uso |
| Explorer web | https://explorer.openleo.org | não verificada | carrega o repositório PSA-RE no navegador (segundo o README do PSA-RE) | **Não acessado**: `ECONNREFUSED` na leitura por `ctx_index`. Dados idênticos aos do repositório | n/a |

## 3. Fontes lidas sem utilidade ou descartadas

| Fonte | Motivo |
|---|---|
| https://github.com/morcibacsi/psa_van_bus_packet_descriptions | Barramento **VAN** (geração anterior ao CAN AEE2004). Sem licença visível. Não aplicável |
| https://www.autoscaners.ru/data/launch/launch_coverage_tables/launch-peugeot-v42.61-coverage.pdf | PDF binário; a indexação devolveu bytes ilegíveis. O único dado utilizável veio de snippet de busca: ECU ME749 com função "Writing of the alcohol content" (**escrita**, não leitura). Fonte de revendedor, sem licença. Usar só para o nome da função. **Não verificado diretamente** |
| https://www.e-iscan.com/public/i3esp/spec/PEUGEOT.html | Erro de leitura preservado: `CERT_HAS_EXPIRED`. Não lida. Lista comercial; não provaria parâmetro |
| https://autowp.github.io/ | Não encontrado pelas buscas; não lido |
| Planilha Google com "0x430 fuel level, 0,25 L" (resultado de busca, `docs.google.com/spreadsheets/d/1SKfXAyo6fbAfMUENw1KR3w4Fvx_Ihj6sTPSVXBdOXKk`) | Só snippet; arquitetura do veículo não declarada. **Não verificado**; não usar |
| Fórum forum-peugeot.com (matriz CAN2010 sobre BSI CAN2004; menciona 0xE6 como ABS) | Só snippet de busca; assunto diferente. Não verificado |
| Listagens eBay/manuals.plus da Raise (PSA-RZ-15, PSA-RZ-67) | Comerciais; **nenhum** documenta o protocolo FD ou os quadros. Não há fonte pública do protocolo Raise para o 308 |
| Resultados de busca de spam/irrelevantes (papers, normas DIN, boletins de bomba de combustível) | Descartados (nenhum relacionado) |

## 4. Tanque e etanol: conclusão

**Tanque (resultado honesto: sem evidência para ESTE carro).**
- Fontes públicas mostram que a BSI do T7/AEE2004 **publica** nível no CAN: 0x612 (litros, HS.IS) e 0x161 (%, LS.CONF). Isso é **provável** pela arquitetura nominal, nunca visto neste carro.
- O nível **não** foi achado em LID de diagnóstico da BSI (LIDs lidos: B0, B2, C0, C1, C2, C3, C5, C6). Os demais LIDs não foram lidos e existe tabela mapeada. Não dá para afirmar "a BSI não tem nível por diagnóstico", só "sem LID fixo de nível nos LIDs lidos".
- A ECU não anuncia 012F (campo). O projeto `tankstellen#1401` (0x6FA / `21 51`) é de outra plataforma (PSA2/EMP2) e o próprio texto exclui PSAs antigas: **não verificado, não usar**.
- Caminho que a central realmente tem: quadros FD da Raise. A autonomia (0x33 slot 1) existe; nível do tanque na Raise não foi observado. Manter `Tanque: não disponível` e o modelo de abastecimento estimado até haver prova.

**Etanol (resultado honesto: parâmetro documentado em fonte de mesma família nominal, não acessível/não verificado neste carro).**
- O PSA-RE publica `PERCENTAGE_OF_ALCOHOL` (LID 0xC0, byte 20, fator 0,39 %) e `ALCOHOL_METER` no diagnóstico do modelo `ME749_EC5`, atribuído ao T7. Não existe sinal de etanol em nenhum quadro CAN (só diagnóstico). Um artigo brasileiro de outra ECU (7.4.4, 206/207) corrobora o conceito: valor interno do CCM por inferência lambda, sem sensor físico.
- Por que **não** vale como "dado disponível": (1) o endereço publicado é CAN-TP 0x6A8/0x688 e o carro usa K-line KWP fast na tomada; (2) não se sabe se a ECU brasileira EC5 Flex é a ME749_EC5 (a fonte brasileira cita ME 7.4.4 em carros flex mais antigos); (3) a leitura exigiria TX (serviço 0x21) em ECU, o que está fora da fase offline; (4) a Raise não repassa isso (não verificado).
- Nunca converter LTFT/STFT em percentual (o trim não é teor de etanol). Função "Writing of alcohol content" (Launch) é escrita e fica proibida.
- Decisão a registrar: continuar com `ESTIMADO_ABASTECIMENTOS` / `CONFIGURADO_USUARIO` / `SEM_FONTE`, como já definido na frente FLEX-BLEND.

## 5. Capturas passivas para a próxima visita (sem TX)

1. **Fotografar etiquetas** da BSI e da ECU (part numbers, 9xxxxxxxx80 etc.). Cruzar com as variantes T7 do `ecu.yml` da BSI (lista acima) e com as variantes da ME749_EC5 no PSA-RE. É o teste mais discriminante e não transmite nada.
2. **Registrar quadros FD da Raise** (serviço NWD já existente, RX apenas) durante: abastecimentos (anotar litros e % do painel antes/depois), abrir/fechar cada porta, luzes (cruzamento, alto, neblina, setas), luz de cortesia, odômetro do painel, autonomia do painel. Com print/foto do painel para escala. Procurar campos que correspondam a 0x612/0x161/0x221/0x220/0x0F6 (valores escalados iguais aos do PSA-RE).
3. Comparar `AUTONOMY` (0x221) com o campo de autonomia da Raise 0x33 já observado, para estimar fidelidade da tradução.

## 6. Decisões para o arquiteto

- **D1:** autorizar ou não **hardware externo listen-only** no LS.CONF/HS.IS (CAN direto, sem TX) para validar 0x612/0x161/0x220/0x0F6. Alternativa: só capturas Raise (item 5.2).
- **D2:** autorizar ou não **qualquer TX de diagnóstico** (`21 FE`, `21 80`, modo 09, `21 C0`), mesmo somente leitura e com whitelist nominal. Hoje fora da fase offline. Os bytes publicados ficam apenas como referência.
- **D3:** corrigir a tabela §4 de `PSA_AEE2004EV.md` (0x231/0x235 não têm emissor T7; 0x612 `FUEL_LEVEL` faltava na lista).

## 7. Lacunas

- Part numbers reais da BSI e da ECU: **desconhecidos** (apenas "provável").
- LIDs da BSI não lidos (80-8D, B1, B3-BA, BD, C7-CD, D2, D3, FE) e quadro 0x14C (estado vs comando de travas): ainda a ler no PSA-RE (offline, não exige carro).
- Luz de cortesia: nenhum sinal CAN localizado.
- Variante `variants`/`alternatives` do LID C0 da ME749_EC5: fragmento indexado não mostrou restrição por variante; **não exaustivamente conferido**.
- Tradução Raise <-> CAN PSA: nenhuma fonte pública; também sem documentação pública do protocolo serial FD da Raise para o 308.
- Escala/ordem de bytes reais dos quadros no T71 BR (Argentina/Brasil): nada observado.
- Se a EC5 Flex deste carro usa a mesma calibração da BioFlex europeia (que o PSA-RE modela como ME749_EC5): não verificado.
- Fontes não lidas com erro preservado: `CERT_HAS_EXPIRED` (e-iscan), `ECONNREFUSED` (openleo), PDF Launch ilegível.
