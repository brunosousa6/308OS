# ROM 0.6 — resumo executivo (2026-12-10)

**Estado: GERADA_NAO_AUTORIZADA_PARA_FLASH.** Nada foi instalado na central nem transmitido ao carro. A ROM 0.4 (instalada) e a candidata 0.5 seguem intactas (`baseline.json`, rom05_intacta=true).

| Item | Valor |
|---|---|
| App | 0.10.0-alpha vc36, `backups/apk/36_launcher_8911e3385e64.apk` (fora do Git), signer `7b38b249…eb681` = vc33/vc35 |
| Imagem | `system_308os-7.1-0.6-integrado.img` `e45fd9c1cc381da544473dbc0c762e43f5abebe8ae34b873d5191294ea3ccc86` |
| Base | imagem original NWD `ed8562d8…` (não a 0.5) |
| Receitas | `rom/308os-7.1-0.6-integrado.json`, `rom/308os-7.1-0.6-dryrun.json` |
| Pacotes | `SHA256SUMS_ROM_06.txt`, `manifest_release.json` |
| Gates | `gates.json` (checker: estrutura OK; offline só falta G11; flash bloqueado por G11/G12/G13) |

## PRONTO_OFFLINE
- TRIP01–03: viagem por partida do motor, marcha lenta, custo sem preço padrão, calibração versionada, `TripStats`.
- UI01–03: Cockpit V2 selecionável (padrão Clássico), cartão DESDE A PARTIDA, tela Viagens e Custos com CSV.
- CMD01/R02/R03: catálogo fechado, consultas TripInfo 0x8F 33/34/35 só no simulador. `BUILD_ALLOWS_REAL=false`. Flag `raise_trip_query=off` na ROM. Nenhum ponto do app chama `requestTrio()`: **na 0.6 a transmissão é impossível mesmo com a flag em `pilot`**.
- CAN01: matriz de fontes (`docs/research/CAN_SOURCE_MATRIX.md`). Tanque e etanol: SEM FONTE confirmada.
- Build: APROVAVEL=SIM, e2fsck limpo, controle negativo reprovou mutação (exit 6), 3 ZIP assinados, staging conferido em C: e F:.

## TESTADO_CARRO
- Nada desta versão. Premissas não verificadas: 400 rpm/2 s/90 s da partida, Mali-400 com o V2, Parcel real da tx5, BSI 0x612/0x161, etanol LID 0xC0.

## NAO_LIBERADO_FLASH
- G11: ejetar F:, reconectar e rodar `python rom/ota/stage_06.py verify --dir F:\308OS_STAGING\ROM_06`. A 1ª cópia da imagem para F: não conferiu e foi descartada; a 2ª conferiu. Pendrive merece desconfiança: segunda mídia recomendada.
- G12 BLOQUEADO (recuperação sem boot não comprovada). G13 sem autorização presencial.

## Decisões do proprietário
1. Regra 4 do `CLAUDE.md` (Vehicle API só leitura, ADR-004) × emenda ADR-018 aceita para código offline. Só o proprietário muda o CLAUDE.md.
2. G13 da 0.5 e G11 da 0.6: reconectar F: e verificar; segunda mídia física.
3. D1 captura CAN externa listen-only? D2 algum TX diagnóstico? D3 corrigir `PSA_AEE2004EV.md` §4.
4. Colunas v4 no `TripCsv` (confiança, custo parcial, calibração).
5. Padrão da Home na ROM: hoje Clássico (V2 vem no APK, ativa em Aparência).
6. Apagar o dryrun antigo da 0.5 (2 GiB). Disco C: 18 GB livres (97%).

Código no commit `34f8c46` e seguintes.
