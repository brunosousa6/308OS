# ADR-021 — ROM 0.9 NATIVE-EXP: troca experimental de `/system/bin/gocsdk_xr829`

Data: 2026-12-15 · Estado: ACEITA (autorização do proprietário no pacote `docs/esteira/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL_20261215/`) · Relacionadas: ADR-010, ADR-017, ADR-019

## Contexto

A queda do SPP do celular fecha o socket SPP do OBD por defeito em `sub_104f0` do daemon NWD `gocsdk_xr829`
(`docs/rom09/BT_ROOT_CAUSE.md` §3–10). O app não consegue contornar (o daemon ignora o EOF do app). O patch de passe duplo
(30 bytes, janela 0x104f6..0x10513) passou na emulação ARM da função (C1–C7) e no stress sequencial (a)–(h).
Não há prova em hardware.

## Decisão

1. Existe UMA variante que grava binário de sistema: `nativeexp` (`ro.308os.rom=7.1-0.9-nativeexp`). `compat`, `native` e `lab`
   seguem como estavam (native continua exigindo `BT_PATCH_PROVEN`, que não existe; lab nunca constrói nem entra em staging).
2. A escrita só ocorre com `--nativeexp-approved rom/rom09_nativeexp_approval.json` passado a `build_09.sh`/`inject.sh`/`stage_09.py`;
   nenhuma variável de ambiente habilita. O manifesto declara `EXPERIMENTAL_APPROVED=1`, `evidence_class=ARM_EMULATED`,
   `hardware_field_proven=false`; `BT_PATCH_PROVEN≠0` é recusado.
3. A troca é feita só na CÓPIA da `system.img` (debugfs -w): confere sha `3586625b…` e bytes dentro do original, preserva
   mode/uid/gid/`security.selinux`, recusa xattr extra/hardlink, relê o binário da candidata (sha `13d84141…`) e confere que a
   diferença está só na janela. `check_images.sh` admite apenas essa diferença além de add_app/build.prop/flags.
4. Pacote `ROM_09_NATIVEEXP` com `1_TESTE`, `2_INSTALAR` (só `/system`) e `3_RESTAURAR_original` (`ed8562d8…`).

## Consequências

- Autorização de EXPERIMENTO, não prova: status BT segue `BT_PENDENTE` até o roteiro de campo (20 ciclos BT/OBD, chamada, AA, FM).
- Falha no carro (daemon não sobe, BT/HFP/OBD pior que antes) ⇒ `3_RESTAURAR_original` ou retorno à ROM 0.8; sem consertos no calor.
- Risco aceito pelo proprietário: entrar no recovery sem Android ainda não foi comprovado.
- Reversão do código: remover a variante nativeexp; as guardas globais nunca foram afrouxadas.
