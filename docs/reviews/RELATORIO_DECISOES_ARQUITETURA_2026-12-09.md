# Relatório único: decisões de arquitetura 1 a 7 (2026-12-09)

Legenda (estados que não se misturam):
- **PASSOU_OFFLINE**: provado no PC (JVM, testes de script, AVD API 25 ou imagem real lida só para leitura).
- **NÃO_TESTADO_CARRO**: nunca rodou na K2001N.
- **BLOQUEADO**: não pode avançar sem uma pré-condição física ou uma decisão.

| # | Decisão | Estado | Evidência |
|---|---|---|---|
| 1 | OBD Ownership **fail-closed** | **PASSOU_OFFLINE** · NÃO_TESTADO_CARRO | `ObdOwnership` (falha de trava ou processo legado bloqueia OBD e escrita de viagem; os demais serviços seguem). Recuo de 2 a 30 s com recuperação automática. Diagnóstico em Diag › "Trava OBD". Testes `ObdOwnershipFailClosedTest` (14) e `OwnershipConsumersTest` (5). Commit `dcd3215` |
| 2 | Vehicle Bridge em **modo observação** | **PASSOU_OFFLINE** · NÃO_TESTADO_CARRO | Usa o tap no leitor existente (`NwdTripLog` → `RaiseObservation`), sem segundo leitor, sem UART e sem TX. Diag › "Raise (observação) · EXPERIMENTAL". Um teste garante que o cockpit/BoardModel não referencia a bridge. Replay só no eval |
| 3 | Validação O-07/O-08 no **AVD API 25** | **PASSOU_OFFLINE** (AVD) · NÃO_TESTADO_CARRO | Detalhes abaixo |
| 4 | **vc34** + pacote com rollback | **PASSOU_OFFLINE** · NÃO_TESTADO_CARRO (não instalado) | `docs/field/PACOTE_APP_VC34.md`; assinatura = vc33 (`7b38b249…`); DryRun do deploy OK |
| 5 | Reconciliar recuperação e `head_64MiB`; cópia independente | Docs: **PASSOU_OFFLINE**. Cópia: **BLOQUEADO** (falta decidir a mídia) | 9 divergências corrigidas (`RECOVERY_READINESS.md` §6). `recovery_lab` reconhece `boot_regions` (22 testes OK). `scripts/16_backup_copy.ps1` (40/40 em PS) e `docs/recovery/COPIA_INDEPENDENTE.md`. Dry-run real: 105 arquivos, 3,18 GB |
| 6 | ROM 0.4-minimo vc33 imutável; sem 0.5, OTA ou instalador | **BLOQUEADO** para flash (por decisão) | Imagem `4d3c356a…` somente leitura no C: e no F:; `APPROVAL_OFFLINE_0.4-minimo.md` |
| 7 | Fila curta de ensaios de campo | **PASSOU_OFFLINE** (documento pronto) · NÃO_TESTADO_CARRO | `docs/field/FILA_ENSAIOS_CAMPO.md` (≤90 min; OBD → Raise → áudio → recuperação) |

## Item 3: AVD `os308_t3_71` (API 25 x86_64, SELinux **Enforcing**)

Foram usados APKs `-Pemu`, sem `.so` ARM e só para emulador. O roteiro está em `diagnostics/avd_o07_o08/run.ps1`; a evidência fica fora do Git, em `diagnostics/avd_o07_o08/result.txt`.

| Cenário | Resultado |
|---|---|
| Eval sobe antes do launcher | Launcher OWNER e eval OTHER_INSTANCE |
| PREPARE no launcher | `owner=released`; o eval assume nesse intervalo |
| CANCEL | `owner=busy`; o eval cede em ~1 s e o launcher volta a OWNER em ~1,5 s |
| OBD_RELEASE / RESUME | O eval assume durante o RELEASE; no RESUME o launcher volta a OWNER em ~2 s |
| `kill -9` do dono | O novo processo do launcher (HOME) assume em ~2 s, sem lock órfão |
| `install -r` com o app rodando | O eval assume; o launcher novo pede a trava, o eval cede e o launcher fica OWNER |
| Dois donos ao mesmo tempo | **Nunca** ocorreu nos logs `308os.owner` |
| Negação SELinux (`avc: denied`) ou crash | **Nenhum** |
| Replay da bridge no eval | basic 3/3 · sentinel 3/3 · mixed 1 aceito e 3 recusados (SIMULADO) |
| Replay no launcher | Sem receiver declarado; não é entregue |

Não verificado no AVD:
- **Falha de comunicação OBD** (TCP sem listener) e **timeout de adaptador**: exigem configurar o transporte pela UI. Coberto só por JVM.
- **Processo legado sem trava**: não reproduzível; coberto só por JVM.
- **Rollback vc34 → vc33**: só DryRun; o `install -r -d` real não foi executado.
- **Conferência visual das seções novas do Diag**: sem captura de tela nesta rodada.

## BLOQUEADO (pré-condições)

- **Flash ou instalação de system.img, ROM 0.5, OTA ou instalador:** falta R2 demonstrado na placa, método de instalação e chave validados (`RECOVERY_READINESS.md`).
- **Cópia independente dos backups:** falta escolher 2 mídias. O F: é o pendrive de staging, FAT32.
- **O-01:** reinserir o F: e reconferir o SHA-256 da ROM.

## Riscos para o primeiro ensaio de campo do vc34

- O SELinux da K2001N pode negar o bind abstrato. Com fail-closed, isso significa **sem OBD e sem gravação de viagem**. Olhar `logcat -s 308os.owner` primeiro.
- Um órfão vc33 ou vc27 sem trava continua invisível fora do mesmo UID. Conferir `pidof br.os308.shell` antes e depois.

Testes deste marco:
- JVM: eval 1484/0 e launcher 1484/0.
- Python: `discover` 798 OK (4 pulados). A única falha era o teste de caminhos congelados, cuja BASE foi movida para o commit do vc34.
- PowerShell: suíte principal 254/0 (sem mudança relevante desde então) e `test_backup_copy.ps1` 40/40.
