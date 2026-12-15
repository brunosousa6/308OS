> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# ROM 1.0.0 NATIVE — recipe, build, rootfs, OTA

### Objetivo
Gerar `system_308os-7.1-1.0.0-native.img` a partir do original `ed8562d8...`, com launcher 1.0.0 e binario GOC patchado, sem reconstruir kernel/MCU. Nao reutilizar ROM 0.8/0.9 como base; diff logico controlado.

### Arquivos para adaptar
`rom/recipe_guard_09.py`, `rom/inject_plan.py`, `rom/inject.sh`, `rom/build_09.sh`, `rom/check_images.sh`, `rom/ota/stage_09.py`, `rom/ota/update-binary.sh`, `rom/make_recipe_09.py`; preferir criar wrappers `rom/build_100.sh`, `rom/recipe_guard_100.py`, `rom/make_recipe_100.py`, `rom/ota/stage_100.py` reutilizando componentes 0.9, sem quebrar regressao 0.9. `android/version.properties`; `rom/overlay100/native/308os_rom_features.json` [NOVO].

### Etapas implementaveis
1. Novo profile `1.0.0-native` em `ro.308os.rom`, label precisa aceitar `^7\.1-[0-9.]+-[a-z]+$`; HOME `persist.nwd.launcher.default=br.os308.shell`. Reservar `versionCode > instalado` e assinar com mesma chave atual.
2. Criar `replace_system_binary` **exatamente uma operacao** para `system/bin/gocsdk_xr829` com hash original, patch duplo, ELF32 ARM, DT_NEEDED/INTERP iguais, modo/uid/gid/SELinux iguais e manifesto de experimento com approval_id/sha. Recusar qualquer outra substituicao.
3. Ligar `inject_plan.py.validate_replace_binary` ao `rom/inject.sh` quando e SOMENTE quando a receita 1.0.0 e o manifesto sao consistentes. Atualmente existe `replace_binary.tsv`, mas `inject.sh` nao aplica. Adicionar `debugfs rm/write` na copia `OUT.part` com modelos de SELinux e leitura de volta. Se log debugfs, fsck, SHA ou mode falhar, deletar `.part`.
4. `rom/check_images.sh` deve conhecer allowlist: props+APK+flags+gocsdk. Para imagem final, obter manifesto de diffs de TODOS os demais paths — nenhuma mudanca inesperada de arquivo/inode/xattr. `e2fsck` com comparativo da base.
5. `stage_100.py`: diferenciar `native RC` de `final` e compor USB `ROM_100_NATIVE` com `1_TESTE_nao_grava_1.0.0.zip`, `2_INSTALAR_rom_1.0.0.zip`, `3_RESTAURAR_original.zip`; confirmar SHA e assinaturas, verificar ROM hash pos-copia USB e pos-reinsercao. Nao sobrescrever USB 0.8.
6. Metadata de release `manifest.json`, `SHA256SUMS.txt`, `provenance.json`, arquivo de `bootconfig`, versoes, signer, patch hash e `git SHA`. Guardas de stage **NAO** devem ser relaxadas globalmente nem permitir promover LAB por troca de nome.

### Cmds e verificacao
Antes de rodar, adaptar CLI de 0.9 no codigo real; criar comandos `--help` e tests. A CLI abaixo e **meta a implementar**, nao existe no baseline:
```bash
python3 rom/make_recipe_100.py --apk <apk_real> --variant native --evidence-manifest <manifesto> --out rom/308os-7.1-1.0.0-native.json
bash rom/build_100.sh rom/308os-7.1-1.0.0-native.json
python3 rom/ota/stage_100.py build --build-dir firmware/builds/308os-7.1-1.0.0-native --out firmware/builds/usb_ROM_100
python3 rom/ota/stage_100.py verify --dir firmware/builds/usb_ROM_100
```
O script do pacote `CODIGO_REFERENCIA/scripts/check_staged_goc.py` pode ser usado no system.img final em modo somente leitura. Testes negativos: outro original/hash, offset, byte diff extra, diretorio symlink, outra arquitetura, imagem parcial, relabel LAB como final, zip trocado e base errada.

### Resultado de aceite
`system.img` 2,147,483,648 bytes salvo se layout fisico demonstrar outra coisa; checksum no USB; `/bin/gocsdk_xr829` RELIDO do ext4 corresponde ao SHA do patch; arquivos de boot/recovery/MCU intactos; OTA de retorno para original; boot fisico e OBD+telefone testados.
