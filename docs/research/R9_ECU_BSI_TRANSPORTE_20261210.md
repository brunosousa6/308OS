# R9 — ECU, transporte C0, BSI/tanque e rede física (2026-12-10)

Escopo: pesquisa offline da receita `docs/esteira/308OS_RECEITA_IMPLEMENTACAO_CAN_OBD2_20261210.md` (seção 10, R9). Nenhuma conexão com a central, nenhum comando novo, nenhum ADB, nenhum envio a serviço externo. Fontes apenas locais.

Escala: **confirmado** (observado neste carro em log de campo) · **provável** (mesma plataforma/arquitetura nominal, não observado aqui) · **não verificado** (sem evidência local ou fonte de outro modelo).

Fontes usadas:
- `docs/research/ECU_PIDS_REAIS_20261210.md` (legenda linhas 1–7; confirmação do protocolo linha 23; bitmap linha 29; pendências linhas 95–97)
- `docs/research/CAN_SOURCE_MATRIX.md` (início: ressalva global; linha 7 ME749_EC5 e C0; linha 11 tanque; linha 14 lacunas; linha 56 etanol; linha 62 faróis)
- `docs/research/PSA_AEE2004EV.md` (linha 17 variantes T7; linha 23 barramentos; linha 28 modelos CMM; linha 40 diretórios; linha 73 identificação `21 FE`; endereçamento CAN-TP e serviços na seção ME749_EC5, linha não capturada)
- `tests/fixtures/psa/clone/cars/T7.yml` (o `cars/T7.yml` citado na receita está nesta cópia de fixture; não existe `cars/T7.yml` na raiz do repositório)

Observação: `ECU_PIDS_REAIS_20261210.md` cita logs privados em `diagnostics/` (fora do Git). Os números de sessão (12-01, 12-04, 12-06) não são reproduzidos aqui.

## A. Identidade da ECU

- O `ATDPN=A5` identifica o protocolo do diagnóstico de emissões (ISO 14230-4 KWP rápido), não o modelo da ECU. **Confirmado** que o protocolo é esse neste carro; o modelo **não verificado**.
- Hipótese do projeto: `ME7.4.9 / ME749_EC5`. A fonte PSA-RE lista `ME749_EC5` para o T7 (`cars: [A5, A9, B7, E3, M69, T7]`) e 16 variantes de software T7 (`T7_V1..V16`, de 112 no total) — `PSA_AEE2004EV.md:17`. O CMM do T7 aceita 23 modelos, entre eles `ME749` e `ME749_EC5` — `PSA_AEE2004EV.md:28`. Isto é **provável** como família nominal; **não verificado** para este carro.
- `ME749_EC5` existe só no diretório `AEE2004.ev`; `AEE2004.full` traz `ME749` — `PSA_AEE2004EV.md:40`. Qual variante vale para este carro: **não verificado**.
- Identificação via `21 FE` (referência da ECU nos bytes 22–24, BCD, indicaria variante de software) — `PSA_AEE2004EV.md:73`. **Não verificado**: nenhuma resposta `21 FE` do carro está no material local.
- Modo 09 (`0904`/`090A`) existe parcialmente em `ExtendedDiag`, sob flag. Pode trazer identificação de calibração; **não garante** o modelo. Não registrar VIN bruto.
- Bitmap real do modo 01 (`0100`/`0120`/`0140`; `0140` = `02 00 04 00`) é **confirmado** para este carro e ECU, mas não identifica a peça — `ECU_PIDS_REAIS_20261210.md:29`. Faixa `0160` não anunciada.

### Tabela de identidade

| ecu_model | ecu_part | sw_variant | transport | evidence | field_confirmed |
|---|---|---|---|---|---|
| não verificado (hipótese do projeto: ME749_EC5; família nominal provável) | não verificado | não verificado (fonte lista T7_V1..V16; nenhuma identificada) | K-line KWP rápido, ISO 14230-4, `ATDPN=A5` (confirmado); CAN-TP 0x6A8/0x688 (fonte PSA-RE, não verificado) | `ECU_PIDS_REAIS_20261210.md:1–7, 23, 29`; `PSA_AEE2004EV.md:17, 28, 40, 73`; `CAN_SOURCE_MATRIX.md:7` | sim para K-line/`ATDPN`; não para modelo, peça, SW e CAN-TP |

Nota: nenhum número de peça ou variante de software foi inferido. Os campos ficam como "não verificado".

## B. Transporte do registro C0

- A fonte PSA-RE descreve `ecu.yml` com `can-tp`, requisição 0x6A8 e resposta 0x688 (tomada de diagnóstico "através da passerelle" e HS.IS), `tester_present` `3E` a 1000 ms — seção ME749_EC5 de `PSA_AEE2004EV.md`; `CAN_SOURCE_MATRIX.md:7`. Declarado como UDS/KWP-PSA2000. **Não verificado**.
- **Conflito de transporte** registrado na própria matriz: a fonte fala CAN-TP, o carro, na tomada OBD, responde K-line KWP rápido (`A5`) — `CAN_SOURCE_MATRIX.md:7`. Não há prova de que o endereço CAN seja acessível pelo caminho ELM atual, nem de que a ECU responda a `21 C0`.
- Protocolo real: **não verificado**. Os serviços declarados (`0x11 0x14 0x17 0x21 0x27 0x30 0x31 0x34 0x3E 0x81 0x82`) e os identificadores são KWP2000/KWP-PSA2000 (`21 <LID>`) — seção ME749_EC5 de `PSA_AEE2004EV.md`.
- LID C0 na fonte: `kind: live`, `access: read`, 32 bytes, `read_request: 21 C0`, 19 valores — extração PSA-RE local. Confirmado só como descrição de fonte; **não verificado** no carro.
- Etanol e injeção: a matriz indica que tempo de injeção e percentual de etanol não têm sinal CAN e aparecem no LID C0 (`INJECTION_TIME`, `BATTERY_VOLTAGE`, `PERCENTAGE_OF_ALCOHOL`) — `CAN_SOURCE_MATRIX.md:56`. **Não verificado** neste carro. Tensão só via BECB (HS.IS 0x592, LIN) — **provável**.
- Variantes (`variants`/`alternatives`) do LID C0 não foram conferidas exaustivamente — `CAN_SOURCE_MATRIX.md:14`.

## C. BSI e tanque

- Nível de tanque **não** foi achado em LID de diagnóstico da BSI nos LIDs lidos: B0, B2, C0, C1, C2, C3, C5, C6 — `CAN_SOURCE_MATRIX.md:11`. Não se afirma que a BSI não tenha nível; afirma-se apenas que não há LID fixo de nível nos lidos.
- LIDs ainda não lidos: 80–8D, B1, B3–BA, BD, C7–CD, D2, D3, FE — `CAN_SOURCE_MATRIX.md:7`. Há tabela mapeada; nível pode estar num deles. **Não verificado.**
- Candidatos passivos no CAN publicados pela BSI: 0x612 (litros, HS.IS) e 0x161 (%, LS.CONF; `BSI_GAUGES`, 7 bytes, 500 ms) — `CAN_SOURCE_MATRIX.md:11`. **Provável** pela arquitetura nominal; **nunca observado** neste carro.
- **Ponto a resolver:** a mesma matriz lista 0x612 também na linha de faróis/lanternas/setas (HS.IS 0x412, 0x612) — `CAN_SOURCE_MATRIX.md:62`. Ou seja, 0x612 pode carregar mais de um sinal. Antes de correlacionar com tanque, decodificar byte a byte e confirmar qual sinal muda com o nível. **Não verificado.**
- ECU não anuncia PID 0x2F (combustível): **confirmado** pelo bitmap do carro (PID 2F recebeu só NO DATA) — `ECU_PIDS_REAIS_20261210.md`; e a fonte também registra ausência de 012F — `CAN_SOURCE_MATRIX.md:11`.
- `21 51` e header `0x6FA` (projeto `tankstellen#1401`): outra plataforma (PSA2/EMP2), a própria fonte exclui PSAs antigas. **Não verificado; não usar** — `CAN_SOURCE_MATRIX.md:11`.
- Não deduzir litros de `autonomia / consumo`. Isso não é medição da boia.
- Conclusão para nível: o caminho mais forte é correlação de CAN passivo (0x612/0x161) com abastecimentos conhecidos, ou eventos NWD/Raise equivalentes. Nada disso está confirmado.

## D. Rede física

- Barramentos do T71 (fonte): `HS.IS` CAN 500 kbit/s, `LS.CAR` CAN 125 kbit/s, `LS.CONF` CAN 125 kbit/s, `LIN.LIN2` — `PSA_AEE2004EV.md:23`; `CAN_SOURCE_MATRIX.md` (tabela de barramentos). **Provável** para o T71 nominal; **não verificado** neste carro.
- IDs diagnósticos declarados: BSI 0x752/0x652, ABS 0x6AD/0x68D, AAS 0x75D/0x65D, CMM 0x6A8/0x688 — `PSA_AEE2004EV.md`, no mesmo trecho dos barramentos (linha 23 e seguintes). Não verificados.
- Os nós declarados (43 distintos, opcionais marcados) não significam que estejam expostos no conector OBD nem que usem a mesma camada elétrica.
- A central NWD **não** está no CAN do carro; ela recebe quadros FD da caixa Raise. Não há tabela pública de tradução Raise ↔ CAN PSA — `CAN_SOURCE_MATRIX.md`, início (ressalva global). **Não verificado.**
- Escala e ordem de bytes reais dos quadros no T71 BR/AR: nada observado — lacunas em `CAN_SOURCE_MATRIX.md`.
- O app Android não recebe quadros CAN brutos hoje. Antes de qualquer transporte físico, o caminho previsto é interface de replay offline.

## O que falta antes de qualquer requisição proprietária

Nenhuma requisição proprietária (ex.: `21 C0`, `21 FE`, `21 51`, serviços 0x17/0x21/0x30/0x31/0x34) está pronta. Pré-requisitos:

1. Identificação específica da ECU por fonte confiável do próprio carro (peça/SW lidos por ferramenta de diagnóstico adequada, sem escrita), para escolher a variante correta de `ME749_EC5` ou `ME749`.
2. Confirmar se o endereço CAN-TP 0x6A8/0x688 é acessível pelo caminho disponível, ou se a ECU deste carro só responde KWP K-line. Hoje há conflito documentado.
3. Parser offline de transcrições reais de ferramenta de diagnóstico, validado contra respostas reais (não só contra a fonte).
4. Ler os LIDs restantes da BSI em modo offline (sem carro), para não gastar requisições em LIDs cujo conteúdo já está mapeado.
5. Resolver o uso duplo de 0x612 (tanque x faróis) por decodificação offline.
6. Interface CAN com barramento efetivo identificado, transceptor compatível e modo listen-only verificado. Não conectar CAN H/L por desenho genérico.
7. Contrato fechado para qualquer serviço futuro: request/response versionado, limites, razões de bloqueio e desligamento. Sem API genérica de bytes livres na `ObdGuard`.
8. Autorização explícita do proprietário para cada piloto de leitura, com carro parado e fora da fase offline.
9. Revisão do firmware-engineer e do arquiteto sobre estas conclusões antes de virarem requisito.
