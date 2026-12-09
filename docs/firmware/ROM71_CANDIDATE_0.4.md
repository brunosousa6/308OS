# ROM 7.1 candidata 0.4 — fechamento (2026-12-06)

> **HISTÓRICO (2026-12-09).** Estado atual: a imagem `0.4-minimo` vc33 (`4d3c356a…`) está PASSOU_OFFLINE / NÃO_TESTADO_CARRO / BLOQUEADO_FLASH, e a `conservador` vc23 (`c9ab8118…`) foi REPROVADA. Fonte única: [APPROVAL_OFFLINE](../reviews/APPROVAL_OFFLINE_0.4-minimo.md) e [auditoria](../reviews/ROM_AUDIT_REAL_2026-12-09.md). Os valores abaixo (vc19/vc23, "imagem não gerada") estão desatualizados.


**CANDIDATA OFFLINE — IMAGEM NÃO GERADA (dry-run), NÃO INSTALADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.** Detalhes dos perfis: `ROM71_CANDIDATE_0.4_PLAN.md`.

## O que tem
- Perfis `minimo` (só Shell), `conservador` (+ remove Chrome com `mode: disable` + hosts de privacidade opcional) e `experimental` (+ youtube, dvd, preview360, hdback.catchpic): `rom/308os-7.1-0.4-*.json`; regra dura de dependência (`romprofiles.check_hard_rule`) sem violações; `rombuilder.validate` OK nos três.
- Shell `br.os308.shell` em **/system/app** (decisão do arquiteto 2026-12-06; ADR-010 emenda, menor privilégio; `priv:false`), HOME padrão por `persist.nwd.launcher.default` (APK vc19 declara `category.HOME`, confirmado), launcher NWD mantido como contingência; bloco `system_integration` nas receitas. `READ_LOGS` por `pm grant` (Tipo B).
- **priv-app = opção documentada, desligada:** copiar a receita, `add_app.priv=true`, injetar com `INJECT_OPTIONAL=privapp:whitelist`; whitelist `rom/overlay/privapp-permissions-br.os308.shell.xml` (só `READ_LOGS`) é **inerte no 7.1.1** (formato Android 8+, sem parser no `services.odex`; provável). Reversão: `priv:false`.
- `rom/inject.sh` estendido (ADR-017): `remove_app` (disable por `ln`+`unlink` do .apk para `/.308os-removed`, nada apagado) e `add_file` (só `system/etc/`), `DRY_RUN=1`, só em cópia da imagem; validação em `rom/inject_plan.py`. Os 3 perfis são construíveis. Opcionais (`privacy:hosts`, `privapp:whitelist`) só com `INJECT_OPTIONAL`.
- Checklist automática: `rombuilder.essential_checklist` + `python rom/check_essentials.py` (falha se tirar BT/GOC, rádio, CAN/MCU, ré, áudio, update; tocar recovery/boot/framework; `remove_app` sem reversão ou `delete`; Shell sem HOME/reversão) + `tests/test_rom04_checklist.py`.
- `com.nwd.update` já em `rombuilder.PROTECTED` (item 6 de "O que falta" do plano: fechado).

## Como reverter
- Shell: `priv:false` e regenerar (volta a `/system/app`, como a 0.3); `remove_app` é `disable` (APK preservado em `/system/.308os-removed`), hosts: restaurar o original.
- Imagem: regravar o `system.img` original (sha `ed8562d8…bda49`) ou a 0.3 pelo recovery; `recovery.img`/`boot.img` originais não são tocados por nenhuma operação (`BLOCKED_OPS`; checklist cobre `install-recovery.sh`, `recovery-from-boot.p`, `recovery-resource.dat`).

## Comando exato (NÃO executar até o APK 0.5.7 consolidado; WSL/Linux com e2fsprogs; gera só uma cópia fora do eMMC)
```
# 1. regenerar receitas com o APK novo (atualiza sha/versionCode/signer; remedir o assinante):
python -m toolkit rom-profiles --write --shell-apk backups/apk/<N>_launcher_<sha12>.apk
# 2. dry-run (não cria imagem), por perfil:
DRY_RUN=1 bash rom/inject.sh rom/308os-7.1-0.4-conservador.json backups/session_20261127_175531/system.img firmware/builds/system_308os-7.1-0.4-conservador.img
# 3. imagem candidata (opcionais só se decidido: INJECT_OPTIONAL=privacy:hosts):
bash rom/inject.sh rom/308os-7.1-0.4-conservador.json backups/session_20261127_175531/system.img firmware/builds/system_308os-7.1-0.4-conservador.img
bash rom/check_images.sh   # diff lógico; depois registrar o .sha256 gerado ao lado da imagem (fora do Git)
```
(a flag `--shell-apk` já existe em `rom-profiles`; conferir com `python -m toolkit rom-profiles --help`.)

## Geração
- Entradas existem (system.img sha `ed8562d8…`, APK vc19 sha `23aa1e25…`); **não gerada**: o plano exige APK 0.5.7 consolidado antes de qualquer imagem. Manifesto de hashes das entradas em `firmware/builds/308os-7.1-0.4-dryrun/manifest.json` (fora do Git).

## Exige validação física
- HOME padrão com dois candidatos (Shell × launcher NWD): provável, não verificado.
- Shell em priv-app: `dumpsys package br.os308.shell` (flags, READ_LOGS concedida) e que o app não muda de versão no 1º boot (vc igual ao de `/data`: não verificado).
- Remoção/disable de Chrome e demais itens: testar com `pm disable-user` antes (R0), e conferir cópia em `/data`.
- Rádio, BT/GOC, CAN/MCU, ré e áudio funcionando após qualquer imagem; recuperação física (recovery) **não comprovada** (`RECOVERY_CHECKLIST.md`).
- Hosts de privacidade: efeito (provável, AOSP) e perda das funções online NWD.

## Decisões para o arquiteto
- Resolvidas em 2026-12-06: `/system/app` mantido; ADR-017 aceito. Pendente: APK 0.5.7 e autorização para gerar a imagem.
