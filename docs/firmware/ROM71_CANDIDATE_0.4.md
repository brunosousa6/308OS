# ROM 7.1 candidata 0.4 — fechamento (2026-12-06)

**CANDIDATA OFFLINE — IMAGEM NÃO GERADA (dry-run), NÃO INSTALADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.** Detalhes dos perfis: `ROM71_CANDIDATE_0.4_PLAN.md`.

## O que tem
- Perfis `minimo` (só Shell), `conservador` (+ remove Chrome com `mode: disable` + hosts de privacidade opcional) e `experimental` (+ youtube, dvd, preview360, hdback.catchpic): `rom/308os-7.1-0.4-*.json`; regra dura de dependência (`romprofiles.check_hard_rule`) sem violações; `rombuilder.validate` OK nos três.
- Shell `br.os308.shell` como **priv-app** (`system/priv-app/Os308Shell`), HOME padrão por `persist.nwd.launcher.default` (APK vc19 declara `category.HOME`, confirmado) e launcher NWD mantido como contingência; bloco `system_integration` nas receitas.
- Whitelist `rom/overlay/privapp-permissions-br.os308.shell.xml` (só `READ_LOGS`): **inerte no 7.1.1** (formato do Android 8+; sem parser no `services.odex`) — provável; só em conservador/experimental para o `minimo` seguir compatível com `rom/inject.sh`.
- Checklist automática: `rombuilder.essential_checklist` + `python rom/check_essentials.py` (falha se tirar BT/GOC, rádio, CAN/MCU, ré, áudio, update; tocar recovery/boot/framework; `remove_app` sem reversão ou `delete`; Shell sem HOME/reversão) + `tests/test_rom04_checklist.py`.
- `com.nwd.update` já em `rombuilder.PROTECTED` (item 6 de "O que falta" do plano: fechado).

## Como reverter
- Shell: `priv:false` e regenerar (volta a `/system/app`, como a 0.3); `remove_app` é `disable` (APK preservado em `/system/.308os-removed`), hosts: restaurar o original.
- Imagem: regravar o `system.img` original (sha `ed8562d8…bda49`) ou a 0.3 pelo recovery; `recovery.img`/`boot.img` originais não são tocados por nenhuma operação (`BLOCKED_OPS`; checklist cobre `install-recovery.sh`, `recovery-from-boot.p`, `recovery-resource.dat`).

## Geração
- Entradas existem (system.img sha `ed8562d8…`, APK vc19 sha `23aa1e25…`); **não gerada**: priv-app contraria a emenda do ADR-010 (`/system/app`, menor privilégio) e o plano exige APK 0.5.7 consolidado antes de qualquer imagem. Manifesto de hashes das entradas em `firmware/builds/308os-7.1-0.4-dryrun/manifest.json` (fora do Git).

## Exige validação física
- HOME padrão com dois candidatos (Shell × launcher NWD): provável, não verificado.
- Shell em priv-app: `dumpsys package br.os308.shell` (flags, READ_LOGS concedida) e que o app não muda de versão no 1º boot (vc igual ao de `/data`: não verificado).
- Remoção/disable de Chrome e demais itens: testar com `pm disable-user` antes (R0), e conferir cópia em `/data`.
- Rádio, BT/GOC, CAN/MCU, ré e áudio funcionando após qualquer imagem; recuperação física (recovery) **não comprovada** (`RECOVERY_CHECKLIST.md`).
- Hosts de privacidade: efeito (provável, AOSP) e perda das funções online NWD.

## Decisões para o arquiteto
- priv-app (ganho real: só `READ_LOGS`; superfície: todas as `signature|privileged` do manifesto) × manter `/system/app`.
- ADR para estender `rom/inject.sh` a `remove_app`/`add_file` (conservador/experimental não são construíveis hoje).
