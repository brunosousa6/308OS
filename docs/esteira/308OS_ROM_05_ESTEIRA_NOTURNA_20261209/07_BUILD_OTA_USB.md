# 07 — Construção real da ROM 0.5, assinatura NWD e pendrive

**Este é um procedimento OFFLINE.** Os comandos de dispositivo foram usados na instalação 0.4 e estão documentados no projeto, mas **não são para executar durante a noite**. Esta etapa apenas prepara arquivos e verifica a nova candidata.

## 0. Guardrails e pré-checagem

1. Rodar `python scripts/verificar_repositorio.py --root C:\308OS` do pacote, `git status --short`, `python -m toolkit recovery lab-check ...` (consultar sintaxe no HEAD), `scripts/16_backup_copy.ps1 -Verify` para cópias existentes.
2. Nunca reconstruir sobre `firmware/builds/308os-7.1-0.4-minimo`; a 0.4 é backup/controle imutável.
3. Localizar original `backups/session_20261127_175531/system.img` e medir SHA-256 **completo**. Esperado conforme receita antiga: `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`. O arquivo de 2 GiB precisa existir e ser ext4 válido. Se divergente, ABORTAR build.
4. Garantir pelo menos espaço livre suficiente para originais, imagem 0.5, verificações e temporários do injetor (o valor depende da implementação real e da unidade). Não presumir que 5 GiB bastam. Recusar builds simultâneos se pouco espaço.
5. Preservar cópia independente do backup `mmcblk0_head_64MiB.img`, imagens OEM e `debug.keystore` em mídia externa verificada quando disponível. Se indisponível, marcar bloqueio físico, sem impedir programação offline segura.

## 1. Gerar integração 308 OS verdadeira

- Implementar melhorias verificadas por N03..N09; testar e auditar.
- Não incrementar versão para cada tentativa. Depois de congelar features, executar `cd android && .\gradlew.bat bumpVersionCode -Ppart=patch` **uma vez** e conferir que o `VERSION_CODE` final é superior à versão da ROM/HEAD (vc35 se HEAD vc34). Revisar se a tarefa `bumpVersionCode` altera também `versionName` de modo apropriado.
- Build `assembleLauncherDebug` ARMv7 real e `assembleEvalDebug` (para AVD/rollback de desenvolvimento). Não usar `-Pemu` como fonte da imagem. Nenhum APK da nova versão será instalado na central durante esta fase.
- Medir `apksigner verify --print-certs` e `aapt dump badging`. Deve manter certificado da vc33/34 `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681`, package `br.os308.shell`, API25, ARMv7. Armazenar saída de verificação e hash do APK fora do Git. No caso de signer diferente: bloquear receita e nunca desinstalar aplicativo do carro.

## 2. Criar receita 0.5 separada

Criar `rom/308os-7.1-0.5-integrado.json` partindo da estrutura de `rom/308os-7.1-0.4-minimo.json`. Ajustes exigidos:

- `base`: original NWD `firmware/extracted/S212101` validado.
- `image.orig_sha256` igual ao hash original verificado.
- `image.build_dir`: pasta NOVA `firmware/builds/308os-7.1-0.5-integrado`.
- `image.output`: `system_308os-7.1-0.5-integrado.img` (ou nome controlado em manifesto).
- Operação `add_app`: `backups/apk/<novo_launcher>.apk` com SHA-256, versionCode, signer e package medidos. Usar `system/app/Os308Shell/Os308Shell.apk` compatível com a 0.4, não `priv-app` por padrão.
- Operação `add_file`: `system/etc/308os/rom_features.json` **apenas se a interface `add_file` estiver implementada, validada e a allowlist permitir**. Garantir referência local ao arquivo de origem/overlay e controlar permissões, path e hash.
- Operações `set_prop`: as duas propriedades já existentes (`persist.nwd.launcher.default`, `ro.308os.rom`). Nova regra de allowlist deve permitir o valor `7.1-0.5-integrado` sem liberar outras chaves genéricas.
- **Nenhum** `remove_app`, não tocar `boot`, `recovery`, `carconfig`, `MCU`, `/data`, `/misc`, partição fora de `/system`.

Rodar tests de plano `rom/inject_plan.py` e de conteúdos antes do build. O conjunto de mudanças deve ser mínimo, documentado e reversível.

## 3. Injetar e medir imagem ext4

O projeto possui `rom/inject.sh`, `rom/inject_plan.py`, `rom/check_images.sh`, `rom/fsck_gate.sh`. **Ler a ajuda/código no HEAD** para os argumentos exatos; não inventar flags de um script que pode ter mudado.

Procedimento:

1. Em diretório temporário NOVO, validar a cópia read-only da base.
2. Gerar a imagem 0.5 com a receita, capturando stdout/stderr e exit code completo.
3. Verificar: tamanho da partição 2 GiB (ou tamanho exato derivado do original); filesystem ext4; e2fsck; ownership e permissões; SELinux metadata; APK da versão certa; configuração read-only; `build.prop`; nenhum arquivo ausente.
4. Comparar **hash por arquivo** entre original e 0.5. Alterações **somente** nas entradas explicitamente listadas; rejeitar alteração de conteúdo mesmo quando tamanho/mtime forem idênticos.
5. Conferir que o `system.img` final tem SHA-256 **diferente** da 0.4 e da NWD original, salvo se o build não incorporou mudança alguma (nesse caso REPROVAR como 0.5).
6. Rodar controle negativo: alterar 1 byte de fixture/artefato descartável e confirmar que `check_images.sh` reprova. Nunca mutar arquivo de produção/original para testar.
7. Preservar/registrar apenas candidatos com gate OK; `.part` incompleto não vira `system.img` aprovado.

## 4. Montar os três pacotes NWD

Os scripts **já usados na 0.4** são:

- `rom/ota/build_ota.py` — pacote ZIP com assinatura whole-file PKCS#7 SHA-1, checada com `res/keys` do recovery NWD.
- `rom/ota/update-binary.sh` — confere imagem externa ao ZIP em `/usbhost`, tamanho, SHA e partição `by-name/system`; modo `verify` nunca grava; modo `write` usa `dd`, relê e compara SHA.

**Importante:** o formato de assinatura SHA-1/testkey é legado e inseguro para distribuição pública, mas foi o formato que a ROM NWD atual aceitou na instalação de 09/12. Conservar chaves privadas somente em armazenamento local protegido. Os ZIPs não devem ir ao Git.

Esquema de invocação (argumentos reais do script, placeholders a preencher a partir do manifesto do PC):

```powershell
# Exemplo esquemático: usar os caminhos REAIS conferidos do computador e não publicar chave privada
python rom/ota/build_ota.py `
  --name 1_TESTE_nao_grava_0.5.zip --mode verify `
  --img-usb /usbhost/308OS_STAGING/ROM_05/CANDIDATE/system_308os-7.1-0.5-integrado.img `
  --sha256 <SHA256_COMPLETO_ROM05> --size <TAMANHO_EXATO_BYTES> `
  --build-prop <CAMINHO_DO_BUILD_PROP_DA_ROM05> `
  --key <TESTKEY_PRIVADO_LOCAL> --cert <TESTKEY_CERT_LOCAL> `
  --res-keys <RES_KEYS_EXTRAIDO_RECOVERY> --out-dir <DIR_SAIDA_NOVO>
```

Repetir com `--mode write --name 2_INSTALAR_rom_0.5.zip` para imagem 0.5. Terceiro com `--mode write --name 3_RESTAURAR_original.zip`, apontando para `.../ORIGINAL/system_original.img`, SHA e tamanho do **original NWD**; usar `build.prop` que passe a checagem do recovery sem falsificar compatibilidade. Manter o uso de `MSYS_NO_PATHCONV=1` em Git Bash quando necessário: o commit `033ebcb` corrigiu a recusa de caminhos convertidos erroneamente a `C:/Program Files/Git/usbhost`.

### Checks obrigatórios dos ZIPs

- `build_ota.py` confirma assinatura vs `res/keys` (módulo RSA), metadados de data e `K2001N_LTDZ_S212101`, `zip.testzip()`, caminho `/usbhost` validado.
- Cada ZIP deve ter SHA-256 registrado; editar ZIP depois de assinado o invalida.
- O ZIP não carrega a imagem de 2 GiB: `IMG` aponta para o caminho do pendrive e o instalador faz hash da imagem externa. **Verificar coincidência entre configuração de ZIP, destino e manifesto**.
- Teste `MODE=verify` inspecionado para impossibilidade de invocar `dd of=`, mesmo com mudança de ambiente.
- Mutação de ZIP/config/IMG deve reprovar localmente.

## 5. Estrutura de staging USB (somente arquivos, sem instalar)

```text
F:\308OS_STAGING\ROM_05\
  LEIA_ANTES.txt
  1_TESTE_nao_grava_0.5.zip
  2_INSTALAR_rom_0.5.zip
  3_RESTAURAR_original.zip
  CANDIDATE\system_308os-7.1-0.5-integrado.img
  ORIGINAL\system_original.img
  MANIFEST_RELEASE.json
  SHA256SUMS.txt
  GATES_E_RISCOS.md
  PLANO_VISITA.md
```

Observações:

- **Não** apagar ou sobrescrever `F:\308OS_STAGING\` da 0.4; usar subpasta ROM_05 nova. Evitar staging automático se o pendrive F: não estiver disponível ou não tiver espaço. Reusar a pasta de arquivo de firmware original no USB apenas mediante SHA validado; se existir com hash diferente, REPROVAR em vez de sobrescrever.
- `F:` no Windows pode mapear `/usbhost` no recovery NWD **somente se o USB for montado e a pasta real for `/usbhost/308OS_STAGING/ROM_05`**. Não supor que a letra do Windows tenha relação com o caminho Android. Confirmar `rom/ota/update-binary.sh` e a organização antes de assinar ZIP.
- FAT32 suporta arquivo individual de 2 GiB, mas verifique espaço para 2× imagem + ZIPs + staging antigo. Não formatar nenhuma unidade por script.
- Recalcular SHA256 **após copiar** e, no dia da visita, após ejetar/reconectar. A primeira leitura do F: em 09/12 divergiu, mesmo que depois tenha conferido: tratar a mídia como objeto de verificação, nunca de confiança implícita.

## 6. Manifestos de laboratório e carimbo de estado

Gerar via `scripts/manifest_release.py` do pacote um manifesto de hashes da pasta de release; ele **não valida ext4, assinatura nem compatibilidade de hardware**. Esses são gates separados.

```powershell
python .\docs\esteira\308OS_ROM_05_ESTEIRA_NOTURNA_20261209\scripts\manifest_release.py `
  --source <DIR_RELEASE_PRONTO> --output-dir <DIR_MANIFESTOS_SEPARADO>
```

Arquivar `SHA256SUMS.txt` e `MANIFEST_RELEASE.json` ao lado do release depois de conferir que seus hashes são os mesmos, evitando hash recursivo da própria pasta. O script se recusa a escrever sobre arquivos preexistentes sem `--replace` (não usar `--replace` em mídia de instalação). Se o script não suportar algum comportamento necessário, adaptar com testes antes de usá-lo.

## 7. Quando NÃO gerar pacote de instalação

Se G14 não passou, **não gerar** `2_INSTALAR_rom_0.5.zip`; se a assinatura não confere, **não copiar** OTA para USB; se não há rollback original confiável, o resumo deve exibir `ROM_05_CANDIDATA_COM_BLOQUEIO`. Em qualquer cenário, conservar todos os arquivos válidos da 0.4.
