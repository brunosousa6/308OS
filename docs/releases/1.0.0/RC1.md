# ROM 1.0.0-rc1 — estado offline (2026-12-16)

Status: **RC1 do APK vc102 pronto; imagem ROM 1.0 vc102 gerada e no staging (não instalada); campo `FIELD_NOT_RUN`. Sem tag `v1.0.0`.**

## Artefatos
| Item | Valor | Estado |
|---|---|---|
| Commit de build | `19a1b6b` (`BuildConfig.GIT_SHA`) | PASSOU_TESTE |
| APK | `backups/apk/102_launcher_a037cf421536.apk` — 1.0.0-rc1, vc102, sha256 `a037cf421536d02ab1ef277dfac57aa2a56694cc2900a5909d4299bc96f4d159` (commit 98a5d71) | assinante `7b38b249…eb681` = mesmo do vc54 instalado |
| Receita | `rom/308os-7.1-1.0.0-rc1.json` (base original `ed8562d8…`, overlay `rom/overlay100/native`, APK vc102) | guarda 1.0 aceita |
| Imagem `system_308os-7.1-1.0.0-native.img` | `firmware/builds/308os-7.1-1.0.0-native/`, sha256 `ba0b023415e8844f23ef89d1714268e07e50681474680c9a99722ee12997c29e` (gocsdk `13d8414120ec`; APK vc103 `d74d5edf9e0c`) | APROVAVEL=SIM; e2fsck limpo; allowlist/content OK; staging `firmware/builds/usb_ROM_100/308OS_STAGING/ROM_100_NATIVE` e pendrive `D:\308OS_STAGING\ROM_100_NATIVE` (6 arquivos conferem), NÃO instalada (log `diagnostics/build100_vc103.log`). vc102 arquivada em `firmware/builds/*_vc102` |
| Pendrive | — | não preparado |

APK vc100 (`100_launcher_af8824736680.apk`) foi construído antes da correção do rótulo nativo (`RomFeatures`) e **não deve ser instalado**.

## Prova do pipeline 1.0 (build anterior, APK vc100, descartado)
Um build real com o mesmo pipeline e o overlay100 rodou antes da correção do app. Resultados: imagem `8b76ff81…a5ab6`; gocsdk interno `13d84141…` difere do original `3586625b…` apenas em 0x104f6..0x10513; `APROVAVEL=SIM`; e2fsck limpo; stage com 6 arquivos conferidos. Os negativos reprovaram: 1 byte mutado no `2_INSTALAR` e a assinatura dos 3 zips. Esse build vale como prova do pipeline, **não** como artefato do RC.

## Original
`backups/session_20261127_175531/system.img` = `ed8562d8…` (conferido 2026-12-16). É a base de todo build: **nunca enviar ao Drive nem apagar**.

## Para gerar a imagem (com memória livre; fechar AVD/IDE/navegador pesado)
```
wsl -d Ubuntu --cd /mnt/c/308OS -- bash rom/build_100.sh rom/308os-7.1-1.0.0-rc1.json
python rom/ota/stage_100.py build --build-dir firmware/builds/308os-7.1-1.0.0-native --out C:\308OS\firmware\builds\usb_ROM_100
python rom/ota/stage_09.py verify --dir C:\308OS\firmware\builds\usb_ROM_100\308OS_STAGING\ROM_100_NATIVE
```

## Gates (RELEASE/02_GATES_DE_ACEITE.md) — nível RC
| Gate | Estado | Evidência |
|---|---|---|
| G0 Repo/versão | PASSOU_TESTE | em `dfcd570`: Python `tests/` 1110 OK (10 skipped); PowerShell 264 OK; JVM app 2462 + aaengine 112 OK; lint OK; frozen BASE `ab90ff1` |
| G1 Patch GOC | PASSOU_TESTE (pipeline) | janela de 30 bytes, guarda 0.9/1.0, 56 negativos; imagem do RC pendente |
| G2 OTA | PASSOU_TESTE (pipeline) | stage/verify/assinatura feitos com vc102 (6 arquivos conferem; zips 1_TESTE 0f546488…, 2_INSTALAR cd16486b…, 3_RESTAURAR ee28bc60…); vc100 ficou só como prova do pipeline |
| G3 Áudio | PASSOU_TESTE | Smart Audio OFF por padrão, sink "não suportado" até provar o dono do volume |
| G4 Volante | PARCIAL | contrato `WHEEL_EVENT_CONTRACT.md`; 2 toques = 1 ação (padrão); ponte tipada OFF. Janelas divergentes: Shell 350 ms × engine AA 600 ms (mantidas como estão) — falta resolver 100/350/600 ms |
| G5 BlackBox | PARCIAL | ring/bus/recorder/export testados; MAC de 6 octetos mascarado (bug corrigido). Lacuna do contrato (item 9): grava desde o início sem opt-in e incidentes ficam só em memória (sem persistência/limite em disco) |
| G6 Conexões | PASSOU_TESTE | SPP_STALE na borda (mock) |
| G7 Trips | PASSOU_TESTE | regressões existentes verdes; consulta real só com prop == arquivo nativo |
| G8 Reset CAN | EXPERIMENTAL_DESLIGADO | `RESET_CAN_PENDENTE` |
| G9 Relógio | EXPERIMENTAL_DESLIGADO | sem prova |
| G10 Elétrica | PASSOU_TESTE | tela mostra "sem fonte de tensão confirmada" sem valor real |
| G11 UX | SIMULADO pendente | telas novas sem captura AVD 1024×600 |
| G12 Saúde | NOT_RUN | — |
| G13 Privacidade | PASSOU_TESTE | redator; export bloqueado em ré/condução |
| G14 Críticos | NOT_RUN | campo |

## Backlog (06_BACKLOG_EXECUTAVEL.csv)
Fechamento item a item em `BACKLOG_FECHAMENTO.csv` (101 itens): CONFIRMADO_CODIGO 24 · PASSOU_TESTE 31 (teste existe e a suíte está verde) · EXPERIMENTAL_DESLIGADO 13 · BLOQUEADO 3 · FIELD_NOT_RUN 2 · **NAO_FEITO 28**: BASE-06/07/08, WH-02/04/05/08/16/17/18/20/21, BOX-04/05/13/16, AU-08/11, CAN-19, UX-05/09/12, QA-01/06/10/11/12/13.

## Campo (T12)
`FIELD_NOT_RUN` em toda a `TESTES/MATRIZ_CAMPO.csv`. Fazer com o carro parado, backup e rollback (`3_RESTAURAR_original`) prontos, seguindo `RELEASE/06_HOMOLOGACAO_CAMPO.md`. Pendências que só o campo resolve: 2 toques = 2 ações (captura), dono do volume (Smart Audio), 20 ciclos BT/OBD, 5 boots de áudio.

## Disco / Drive
Lote 1 (ROM 0.9 compat) confirmado na API do Drive (tamanhos) e por hash. Lote 2 (91 APKs antigos): hash conferido no `G:`; na API, só parte dos arquivos foi vista (paginação). O cache do Drive guarda os arquivos até o envio terminar.

## Continuidade pós-RC1 (2026-12-16)
- **Executores:** o prompt de continuidade pede para retomar o Codex, salvo determinação posterior. Existe uma: em 2026-12-16 o proprietário revogou o Codex ("use agentes do claude mesmo, só faça uma paridade de esforço e modelos"). Valem só agentes Claude: luna → Haiku com esforço baixo; sol → Sonnet com esforço baixo ou médio; crítico → Opus, na sessão principal.
- **Causa da falta de memória no build vc101:** o inject terminou (exit=0) e o processo morreu no `check_images`. No WSL, `/tmp` é tmpfs, ou seja RAM: 3,8 GB de um VM de 7,9 GB com 2 GB de swap. O `rdump` da árvore e o cache de páginas inflaram o VM com o host em 2,6 GB livres. Não há `.wslconfig`, e portanto nenhum teto de memória. Os hashes são lidos em blocos de 1 MiB e não carregam a imagem na RAM.
- **Correções da causa:** `build_09.sh` exporta `TMPDIR=/var/tmp` (disco). O build roda sozinho, sem Gradle nem AVD ao mesmo tempo.
- **`.wslconfig` criado com autorização do usuário** (memory=8GB, swap=4GB, autoMemoryReclaim=gradual). Reversão: apagar o arquivo e `wsl --shutdown`. Com ele, o build vc102 rodou sem OOM.
- **Próxima candidata:** vc102 **pronta** (commit `98a5d71`, `backups/apk/102_launcher_a037cf421536.apk`, sha256 `a037cf421536d02ab1ef277dfac57aa2a56694cc2900a5909d4299bc96f4d159`, NÃO instalada). A imagem ROM 1.0 com a vc102 já foi gerada (ver tabela de Artefatos). A vc100 e a vc101 não serão reaproveitadas.
