# ROM 0.8 — resumo executivo (2026-12-10)

**Estado: INSTALADA NA CENTRAL em 2026-12-10 17:52–18:00, por decisão do proprietário ("central disponível, já pode instalar").**

- Pacote 1 (teste): assinatura ok (result 0), partição ok, SHA-256 ok, TESTE OK, `last_install`=1, 130 s.
- Pacote 2: imagem conferida, gravada e **relida idêntica `96a64a1b…`**, `last_install`=1, 430 s. Boot normal: `ro.308os.rom=7.1-0.8-integrado`, app 0.12.0-alpha vc38 em `/system/app/Os308Shell`, HOME = `br.os308.shell.MainActivity`, buffer de crash vazio.
- Volta disponível no pendrive: `3_RESTAURAR_original.zip` (com ADB). O pacote da 0.4-minimo está em `D:\BKP F`, não no pendrive.
- NÃO_TESTADO_CARRO: uso prolongado, reboot a frio, OBD/ATAT1, Mali-400 com o V2.

| Item | Valor |
|---|---|
| App | 0.12.0-alpha vc38, `backups/apk/38_launcher_2d1d677a88b0.apk` (fora do Git), signer `7b38b249…eb681` = vc33/vc35/vc36/vc37 |
| Imagem | `system_308os-7.1-0.8-integrado.img` `96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796` |
| Base | imagem original NWD `ed8562d8…` (não a 0.6/0.7) |
| Receitas | `rom/308os-7.1-0.8-integrado.json`, `rom/308os-7.1-0.8-dryrun.json` |
| Pacotes | `SHA256SUMS_ROM_08.txt`, `manifest_release.json`; USB em `F:\308OS_STAGING\ROM_08` (cópia de trabalho em `firmware/builds/usb_ROM_08`) |
| Build | APROVAVEL=SIM, allowlist=OK, content=OK, e2fsck limpo; controle negativo reprovou a mutação (exit 6); 3 ZIP conferidos contra as chaves do recovery da central (`res/keys`) |

## Conteúdo (receita CAN/OBD2 de 2026-12-10 + rodada ECO R2)
| Receita | Estado | Commit |
|---|---|---|
| R1 DATA rejeitado pelo decoder vira `DECODER_ERROR` (não conta como sucesso nem silencia PID) | IMPLEMENTADO | `4ebc65c` |
| R2 taxas de DATA 60 s / 5 min na tela OBD | IMPLEMENTADO | `ba5c431` |
| R3 `ATAT1` opt-in (`obd_adaptive_timing_trial`, DESLIGADO por padrão; ATAT0 segue padrão) | IMPLEMENTADO | `ba5c431` |
| R4 LOW_LOAD e retorno do 010D com CAN velho | provas por teste; LOW_LOAD sem UI (ANÁLISE) | `ba5c431` |
| R5 `python -m toolkit raise-unknown` (quadros Raise desconhecidos, sem significado atribuído) | IMPLEMENTADO (ferramenta offline) | `f24cb70` |
| R6/R7 decoders PSA AEE2004 e ME749 C0 | IMPLEMENTADO como CANDIDATO, não ligado a fonte real | `5d05eeb` |
| R8 evidência/precedência por sinal; "Tanque: sem leitura válida", "Mistura: estimada (premissa E30)"; viagens gravam `etanol_src=lido|premissa` | IMPLEMENTADO (puro; precedência não ligada ao BoardModel) | `50634a1` |
| R9 relatório ECU/BSI/transporte · R10 plano de ensaios E01–E08 | ANÁLISE | `d99b4a7` |
| ECO R2: barras 7 dias, folha ECO, Cockpit V2 (padrão sem tema salvo), CSV schema 3, CMD02 simulado | já no main | `75ad448` |

Testes no marco: JVM eval + launcher verdes; Python 908 OK (4 pulados); PowerShell 254/254.

## Ordem no carro
1. `1_TESTE_nao_grava_0.8.zip` primeiro (só confere a imagem no pendrive, não grava).
2. `2_INSTALAR_rom_0.8.zip` só se o teste passar e o proprietário decidir gravar.
3. Volta: `3_RESTAURAR_original.zip` (imagem original NWD; nunca ensaiado) ou o pacote da 0.4-minimo já usado em campo.

## Riscos / não verificado
- **G12 continua BLOQUEADO:** recuperação sem boot não comprovada. Se a gravação falhar a ponto de não chegar ao recovery, não há caminho testado de volta.
- Pendrive: `stage_08.py verify` depois de ejetar e reconectar F: → OK, 6 arquivos conferem (2026-12-10 noite).
- `softRetest010C()` tem o ramo DECODER_ERROR sem teste direto (privado). ATAT1 sem A/B de campo. Mali-400/toque/AA com o V2 não medidos.
- ROM 0.7 (`92f87f69…`) foi gerada e descartada sem ir para USB; o conteúdo antigo do F: está em `D:\BKP F\308OS_STAGING` (28 arquivos, SHA-256 conferido).
