# ROM 0.9 nativeexp: patch de 30 bytes do `gocsdk_xr829` como EXPERIMENTO autorizado

Status: **implementado offline, NAO construido, NAO instalado, NAO provado em campo.** A autorizacao do proprietario (2026-12-15) cobre
construir/instalar um EXPERIMENTO; nao e prova de eficacia. Classe de evidencia: `ARM_EMULATED` (funcao `sub_104f0` isolada, Unicorn ARM Thumb),
`hardware_field_proven=false`. O campo `BT_PATCH_PROVEN` nunca e escrito; se aparecer com valor diferente de 0 num manifesto, a aprovacao e recusada.
Escrita de imagem so ocorre na COPIA da `system.img`, so com selecao explicita (`--nativeexp-approved`). O build completo exige decisao do arquiteto/ADR
antes de ser executado (a sessao principal o faz).

## Fatos (classificacao)

| Item | Valor | Status |
|---|---|---|
| Original `system/bin/gocsdk_xr829` | sha256 `3586625b...9b17`, 1 010 096 B, mode 0755, uid 0, gid 2000, Links 1, so xattr `security.selinux` = `u:object_r:system_file:s0` (lido de `backups/session_20261127_175531/system.img` por debugfs) | confirmado |
| Janela do patch | VA = offset de arquivo `0x104f6..0x10513`, 30 B; 29 dos 30 bytes diferem; nada fora da janela; tamanho igual | confirmado |
| Antes | `1a78012a0ad093f82440012c07d093f84830012b08bf022423d100e00024` | confirmado |
| Depois | `00241a7812b11a7a824208d024330134032cf6d16c3bff2823d0ff20f0e7` | confirmado |
| Candidato `firmware/modified/rom09-nativeexp/gocsdk_xr829` | sha256 `13d84141...20db` (igual ao artefato de lab: mesmos bytes; nenhum byte cosmetico) | confirmado |
| Reversao candidato -> original | reaplicar os 30 bytes "antes" devolve o sha `3586625b...`; reaplicar o patch e idempotente | confirmado |
| Semantica do patch (C1..C7, stress a..h) | emulada sobre o codigo real | provavel (ARM_EMULATED) |
| Comportamento no daemon, threads, dm-verity, boot, celular/OBD reais | nao emulado | nao verificado |

Limites da emulacao: sem corrida entre threads (`sub_fb48`, `sub_69efc` nao emulados), (e) do stress e so intercalacao ordenada de chamadas,
(f) EOF nao chama `sub_104f0` (BT_ROOT_CAUSE 9.x), `r0` aparece como 255 no log do passe 2 (cosmetico).

## BT01-BT03: como reproduzir

```
python -I tools/re/gocsdk/build_nativeexp_candidate.py        # venv com unicorn + pyelftools + capstone
python -m unittest tests.test_rom09_bt_emulation tests.test_rom09_bt_spp_model tests.test_rom09_bt_nativeexp_stress
```
`build_nativeexp_candidate.py` reexecuta C1..C7 sobre original e candidato, grava o candidato (via `emulate_104f0.patched`, o construtor existente) e
`BT_REPORT.json` (BEFORE/AFTER, offsets, sha, tamanho, reversao, ELF interp/DT_NEEDED, relocs) ao lado dele, em `firmware/modified/` (fora do Git).
`tests/test_rom09_bt_nativeexp_stress.py` cobre (a)-(h) e compara o candidato com um modelo de referencia em 6^3 tabelas x 10 chaves (inclui indices
fora da faixa 3, 0x7f, 0xfe, 0x100, 0x1ff, 0xffffffff). Sem unicorn/firmware os testes de BT pulam (CI); localmente devem rodar SEM skip.

## ROM01-ROM03: pipeline `nativeexp`

Um unico validador (`rom/nativeexp_approval.py`, so stdlib) e a autoridade: constantes do codigo (base, novo sha, janela, bytes, imagem original, caminho do
candidato) + manifesto versionado `rom/rom09_nativeexp_approval.json` (`approval_id`, `EXPERIMENTAL_APPROVED=1`, `evidence_class=ARM_EMULATED`,
`hardware_field_proven=false`, `install_experimental=true`, diff exato, evidencias, `rollback_image_sha256`) + releitura dos bytes reais.
Usado por `make_recipe_09.py`, `recipe_guard_09.py`, `inject_plan.py`, `check_images.sh`, `inject.sh` e `stage_09.py`.

| Peca | Regra |
|---|---|
| Rotulo `ro.308os.rom` | `7.1-0.9-nativeexp`; overlay `rom/overlay09/nativeexp/308os_rom_features.json` (so o rotulo muda em relacao a compat) |
| Guarda | decisao pelo ROTULO (nunca substring do nome); `build`/`stage` recusam nativeexp; so `build_nativeexp`/`stage_nativeexp` com o manifesto idem ao declarado na op. Excecao ao veto do sha de lab = caminho `firmware/modified/rom09-nativeexp/gocsdk_xr829` + manifesto validado + rotulo; lab puro e `native` padrao seguem recusados |
| Receita | `python rom/make_recipe_09.py --apk <apk> --variant nativeexp --approval-manifest rom/rom09_nativeexp_approval.json` -> `rom/308os-7.1-0.9-nativeexp.json` (op `replace_system_binary` com `variant=nativeexp`, `experimental=true`; sem `lab_only`/`install=false`) |
| Plano | `inject_plan.py ... --nativeexp-approved <m>`; sem a opcao a op e recusada (variavel de ambiente nunca habilita); `replace_binary.tsv` com colunas `kind new_sha src_sha approval_id approval_sha` |
| Escrita | `inject.sh --nativeexp-approved <m>`: confere sha do binario DENTRO do original, os 30 bytes, mode/uid/gid, xattr unico `security.selinux`, `Links: 1`; `rm`+`write`+`set_inode_field`+`ea_set` na COPIA; reler: sha == candidato, diff so na janela, metadados e rotulo iguais; falha => `.part` apagado, exit 3/4 |
| Imagem | `check_images.sh` admite so a troca de `/bin/gocsdk_xr829` (mesmo tamanho/modo/uid/gid/xattr, sha = candidato, 30 bytes), alem de add_app/build.prop/flags |
| Provenance | `provenance.json` com `gocsdk_original_sha256`, `gocsdk_new_sha256`, `gocsdk_sha256` (lido por debugfs na imagem), `approval_*`, `evidence_class`, `hardware_field_proven=false`, `rollback_image_sha256` |
| Staging | `stage_09.py build --nativeexp-approved <m>` -> `308OS_STAGING/ROM_09_NATIVEEXP`; USB `/usbhost/308OS_STAGING/ROM_09_NATIVEEXP`; zips `1_TESTE_nao_grava_0.9_nativeexp.zip`, `2_INSTALAR_rom_0.9_nativeexp.zip`, `3_RESTAURAR_original.zip` (config relido: write + sha original `ed8562d8...`); `verify`/`copy` inalterados |

## CLI final

```
python rom/make_recipe_09.py --apk backups/apk/<apk> --variant nativeexp --approval-manifest rom/rom09_nativeexp_approval.json
python rom/recipe_guard_09.py check rom/308os-7.1-0.9-nativeexp.json build_nativeexp rom/rom09_nativeexp_approval.json
wsl ... bash rom/build_09.sh --nativeexp-approved rom/rom09_nativeexp_approval.json rom/308os-7.1-0.9-nativeexp.json
python rom/ota/stage_09.py build --build-dir firmware/builds/308os-7.1-0.9-nativeexp --out <pasta> --nativeexp-approved rom/rom09_nativeexp_approval.json
python rom/ota/stage_09.py verify --dir <pasta>/308OS_STAGING/ROM_09_NATIVEEXP
python rom/ota/stage_09.py copy --dir <pasta>/308OS_STAGING/ROM_09_NATIVEEXP --dest F:\\308OS_STAGING\\ROM_09_NATIVEEXP   # outro destino e recusado (os zips apontam para /usbhost/308OS_STAGING/ROM_09_NATIVEEXP)
```
A receita versionada foi gerada com o APK vc51 existente; ao trocar o APK, regerar (o sha do APK entra na receita).

## Testes

`tests/test_rom09_nativeexp.py` (aprovacao, bytes, guarda, plano, provenance, staging; negativos: lab renomeado, JSON trocado, outro sha/offset, base
errada, `BT_PATCH_PROVEN` falsificado, variavel de ambiente sem manifesto), `tests/test_rom09_nativeexp_e2e_wsl.py` (inject.sh/check_images.sh reais em
ext4 de 16 MiB no WSL com o binario real), `rom/negative_cases_09.py` (controle de plano) e `rom/negative_control_09.sh`.

## Retorno e proximos passos

Retorno: pacote `3_RESTAURAR_original.zip` (system.img original `ed8562d8...`) ou ROM 0.8. Se o daemon nao iniciar ou o BT/OBD/HFP degradar: marcar FALHOU e
voltar; nao afrouxar guardas. Pendente: build completo da imagem (WSL), `check_images` na imagem real, e2fsck, staging/verify no USB, criterios de campo do
02_PATCH_BLUETOOTH.md (20 ciclos BT/OBD, chamada, FM, Android Auto).
