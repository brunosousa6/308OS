# ROM 0.9 NATIVE-EXP: construcao, verificacao e pacotes de instalacao

## Pipeline que existe hoje e suas barreiras reais

- `rom/make_recipe_09.py --variant native --evidence-manifest ...` so emite substituicao com `BT_PATCH_PROVEN=1`.
- `rom/inject_plan.py` valida `replace_system_binary` (allowlist `system/bin/gocsdk_xr829`, SHA base, ELF ARM32, interprete e libs, manifesto), mas esta desligado por padrao.
- `rom/inject.sh:96` RECUSA toda `replace_binary.tsv` mesmo quando valida.
- `rom/build_09.sh` remove `INJECT_ENABLE_REPLACE_BINARY` do ambiente, por design.
- `rom/recipe_guard_09.py` proibe SHA de LAB e arquivo `firmware/lab/*` na variante native e `stage_09.py` recusa qualquer op `replace_system_binary`.
- `rom/check_images.sh` compara a candidata com original pelo manifesto; precisa admitir a substituicao esperada na variante experimental, sem derrubar a allowlist restante.

## Mudancas pontuais necessarias

ROM-01. Criar variante distinta `nativeexp` com rotulo de propriedade `7.1-0.9-nativeexp` e assets `rom/overlay09/nativeexp/308os_rom_features.json`; manter `compat`, `native`, `lab` anteriores e testes delas inalterados. Se preferir nomear diferente, usar sufixo final de letras para casar com `PROP_ROM_RE` em `inject_plan.py`.
ROM-02. Criar `EXPERIMENTAL_PATCH_APPROVAL` versionado em modelo e registro de autorizacao no relatorio (NUNCA se apresentar como prova de hardware). O manifesto real tera `approval_id`, assinatura/hash da receita, SHA original e candidato, tamanho, diff exato de 30B, evidencias de emulacao, versao NWD e campo `install_experimental=true`.
ROM-03. Modificar `rom/make_recipe_09.py` para montar receita `nativeexp` SOMENTE com manifesto aprovado conforme contrato de experimento. A op permanece `replace_system_binary` para `system/bin/gocsdk_xr829` e UM arquivo com origem em `firmware/modified/rom09-nativeexp` (nao LAB). O hash e as diferencas serao os do patch ja comprovado em simulacao.
ROM-04. Em `rom/recipe_guard_09.py`: a restricao que identifica LAB por SHA nao pode rejeitar o mesmo codigo quando ele for explicitamente admitido como `nativeexp`. Criar excecao MUITO estreita que exige manifesto experimental validado, byte diff exclusivo, imagem/versao corretas; o LAB puro continua recusado no build/stage e a variante `native` padrao segue fechada ate prova de campo. Testes negativos por renomear LAB, trocar JSON, outro SHA/offset, divergencia de base, e por `BT_PATCH_PROVEN` falsificado.
ROM-05. Em `rom/inject.sh` implementar aplicacao REAL da unica operacao no candidato, reutilizando `inject_plan.py` e saida `replace_binary.tsv`; nada de `cp` em `/system` do host, nada de `adb remount`. Operar somente a COPIA da `system.img` via `debugfs -w`: antes verificar os 30 bytes e SHA original, preservar mode/uid/gid/SELinux de `/bin/gocsdk_xr829`, escrever novo arquivo e conferir hash/metadados DENTRO da imagem, nao apenas o manifesto. Se falha, remover `.part` e abortar.
ROM-06. `rom/build_09.sh` deve aceitar modo experimental explicitamente selecionado (ex.: `--nativeexp-approved <manifest>`); ao construir `compat` continuar `unset INJECT_ENABLE_REPLACE_BINARY`. Nunca deixar variavel livre no shell habilitar escrita arbitraria. Reprovar destino fora `firmware/builds/308os-7.1-0.9-*` e symlink. Incluir no `provenance.json` hash de binario original e novo, variante, sha recipe e imagem.
ROM-07. `rom/check_images.sh`: permitir APENAS diferenca esperada de `/bin/gocsdk_xr829` alem de add_app, build.prop e flags. Comparar TODOS os demais arquivos/hashes/xattr/inodes/essenciais; checks negativos de mutacao indevida.
ROM-08. `rom/ota/stage_09.py`: adicionar staging `nativeexp` que exige `provenance` real, imagem validada, SHA do gocsdk lido por `debugfs`, manifestacao experimental, identidade do hardware e prova de que o pacote 3 restaura o ORIGINAL. O fluxo `compat` permanece igual. O instalador OTA so grava `/system`.
ROM-09. `stage verify` valida hashes e pacotes assinados. Copiar em F: ou outra unidade confirmada, ejetar/reinserir e executar `verify` novamente. Artefatos em pasta distinta `ROM_09_NATIVEEXP` sem sobrescrever ROM_08/ROM_09_COMPAT.
ROM-10. Verificar CI verde e validar hashes offline dos tres zips, do APK e do system.img (incluindo original, candidato e restauracao). Gerar `MANIFEST_RELEASE.json` e `README_INSTALAR.md` com ro.308os.rom / versionCode exatos.

## Criterios verificaveis da imagem

- `system_original.img` SHA256: `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`.
- ROM base original NWD, nunca empilhar injetores sobre a ROM 0.8.
- `system/bin/gocsdk_xr829` no ORIGINAL: `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17`.
- `system/bin/gocsdk_xr829` na CANDIDATA NATIVEEXP: hash calculado do arquivo com passe duplo (previsto `13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db` SE os bytes sao os documentados). Nao preencher no release sem reler a imagem.
- Imagem `system.img` tamanho 2,147,483,648 bytes; e2fsck/allowlist/content pass; arquivo binario com mode/uid/gid/selinux identicos aos originais.
- `boot.img`, `recovery.img`, `carconfig`, `nwdconfig`, MCU inalterados.
- APK ARMv7, signer igual ao do instalado, minSdk 25, versionCode novo e >51, com testes.
- Conjunto `1_TESTE` nao escreve, `2_INSTALAR` escreve somente /system, `3_RESTAURAR_original` com SHA do ORIGINAL.

## Comandos orientativos (ajustar CLI apos implementar)

```
# raiz C:\308OS (PowerShell ou WSL conforme o comando)
git status -sb
python -m unittest discover -s tests -v
cd android && ./gradlew --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest assembleLauncherDebug
cd ..
# usar --help atualizado para make_recipe_09 / build_09 / stage_09
python rom/make_recipe_09.py --help
bash rom/build_09.sh --help
python rom/ota/stage_09.py --help
```

As CLI de `nativeexp` ainda NAO existem no baseline; codifica-las antes de tentar esses comandos. Nao maquiar docs como se ja estivessem implementadas.
