# ADR-028 · CanAllInOne original na receita 1.1

Estado: **aceita (código offline)** · decisão do Bruno em 19/12/2026 (C44 b) · implementada em 19/12/2026, nada construído nem gravado.

**Contexto.** Depois de gravar uma ROM por recovery, o `update_config.sh:50-55` apaga `/nwdappconfig/app` e recopia `/system/config/app` (que não tem `.app/`); o CanAllInOne volta para v.22.12.29A. Detalhe: `docs/field/CANALLINONE_26_10_30A_20261218.md` (Parte 2, a e b).

**Decisão.** A receita 1.1 (perfil `1.1`, e só ele) ganha UM `add_file`: `system/config/app/.app/CanAllInOne.apk`, origem `backups/canallinone_26.10.30A/CanAllInOne.apk` (fora do Git), SHA-256 fixo `5d5eb076a125f1b5d172e458a1929074b26870635fb74ba1c296fc809e7087a1` (fonte única: `rom/recipe_guard_09.py`, `CAI_*`). Imagem: `root:root 0644`, pasta `config/app/.app` nova com modo/dono/rótulo SELinux de `config/app`; rótulo do arquivo copiado de um irmão em `config/app`. No boot o `update_config.sh` copia para `/nwdappconfig/app/.app` e aplica `chmod 777` e `chown system:system` (dono diferente do atual `u0_a30`: declarado).

**Travas.** Guarda, `inject_plan.py`, `inject.sh` e `check_images.sh` liberam só esse caminho, com só esse hash, só no perfil 1.1; qualquer outro `add_file` fora de `system/etc/` continua recusado; perfis 0.9 e 1.0 inalterados. Arquivo ausente ou hash diferente = o build para. Não escreve em `carconfig`.

**Verificado offline (19/12/2026).** Ensaio no WSL em imagem ext4 SINTÉTICA de 100 MB (não é o firmware; apagada ao fim) com o APK real lido de `backups/`: `inject.sh` criou `/config/app/.app` (0755, root, rótulo de `config/app`) e o arquivo (0644, root, 28156896 B), e2fsck limpo, `check_images.sh` APROVAVEL=SIM; receita com rótulo 1.0 + a entrada: recusada pelo plano (exit 1) e pelo `check_images.sh` (exit 6). Na referência `firmware/builds/308os-7.1-0.5-dryrun`, `/config/app` é 0755 root:root e há ~700 MB livres (175682 blocos de 4 KiB) no `system.img` original.

**Não verificado.** Contexto SELinux real e se o PackageManager aceita o arquivo no mesmo boot (ensaio de campo: 2 boots + `dumpsys package com.nwd.can.setting`). Nada foi construído ou gravado.

**Como desfazer.** Apagar a op `_add_canallinone` de `rom/make_recipe_110.py` e as constantes `CAI_*` com seus usos (`recipe_guard_09.py`, `inject_plan.py`, `inject.sh` bloco `mkdirs.tsv`, `check_images.sh`); ou simplesmente regravar a 1.0.0, a 0.9 ou o original, que não levam o arquivo.
