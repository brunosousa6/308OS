# ROM 7.1 candidata 0.2 — geração, escolhas e achados

**IMAGEM CANDIDATA OFFLINE — NÃO INSTALADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.**
Frente B1, 2026-12-05. Segue o ADR-010 (injeção mínima por `debugfs` numa cópia). Artefatos (fora do Git): `firmware/builds/308os-7.1-0.2/` (imagem, `BUILD_INFO.txt`, `SHA256SUMS`, `manifest.json`, `ROLLBACK.md`, `checks/`, `recipe/`).

## Resultado
| Item | Valor |
|---|---|
| Insumo | `backups/session_20261127_175531/system.img`, SHA-256 `ed8562d8…bda49` (= manifesto do backup e receita) |
| Candidata | `system_308os-7.1-0.2.img`, SHA-256 `a32cc78534dce5e02e00ad243cde810ce37e1817dce551cc80aff30902a48bfb` |
| APK | `14_launcher_b7139b4f0dd7.apk`, br.os308.shell 0.5.1-alpha, vc 14 |
| Receita / scripts | `rom/308os-7.1-0.2.json`, `rom/inject.sh`, `rom/check_images.sh` (o `inject_alpha.sh` ficou intacto) |
| e2fsck -fn | limpo (confirmado) |
| Diff lógico | +2 entradas (`/app/Os308Shell`, `.apk`), `/build.prop` 3729→3744 B; 0 removidas; 0 xattrs diferentes (confirmado) |
| Superbloco | blocos 524288, inodes 131072, features e UUID iguais; livres −2602 blocos / −2 inodes |

## Escolha do APK: 0.5.1 (vc 14), não 0.5.2 (vc 15)
- Mesma assinatura nos três APKs (CN=Android Debug, cert `7b38b249…`), minSdk 25, ABI armeabi-v7a, aapt/apksigner OK (confirmado; `checks/apk_validation.txt`). Assinatura só v2, aceita no 7.1.
- A 0.5.1 **já rodou no carro**; a 0.5.2 nunca foi instalada. Com versionCode maior na cópia de `/system`, o PackageManager tende a preferi-la sobre a de `/data` (comportamento do AOSP N, **provável**, não verificado no aparelho): gravar a 0.5.2 misturaria o ensaio gravar→voltar com uma troca de app não testada. Com vc 14 igual ao de `/data`, a cópia de `/system` fica de reserva (reset de dados / "desinstalar atualizações").
- A receita é parametrizada: trocar `src`, `sha256`, `versionCode` e rodar `rom/inject.sh` de novo gera outra candidata (inclusive 0.5.2 depois de validada).

## Efeito colateral: vc 14 vira piso de versão do app
Com o APK vc 14 em `/system/app`, o scan do PackageManager no boot tende a **descartar cópias em `/data` com versionCode menor** e voltar à do system (AOSP N, **provável**, não verificado). Então: subir para 0.5.2 (vc 15) por `adb install -r` continua valendo; **downgrade para 0.4.7/0.1.0 via `adb install -r -d` não sobrevive a um reboot**. A única volta real do app para antes da 0.5.1 é regravar o `system` original. Isso muda o plano de reversão do app no `docs/RUNBOOK_CENTRAL.md` (hoje cita `install -r -d` de 0.4.7/0.1.0) se esta imagem for gravada. Além disso, após apagar `/data` o padrão `persist.nwd.launcher.default` passa a ser o Shell (não o `com.android.launcher`), que continua instalado como alternativa de HOME.

## Menor privilégio: `/system/app`, não `priv-app` (desvio do ADR-010, decisão do arquiteto pendente)
- O ADR-010 dizia que o alfa não usava permissões `privileged`. **Isso mudou:** o manifesto atual declara `READ_LOGS`, cujo `protectionLevel` no `framework-res.apk` do S212101 é `0x32` (signature|privileged|development, confirmado com aapt). Em `priv-app` ela seria concedida automaticamente; em `/app`, não.
- O código só usa `READ_LOGS` em `NwdTripLog` (opcional, "desligado por padrão; exige READ_LOGS concedida à mão"). Logo priv-app **não é necessário** e ampliaria o privilégio sem uso (confirmado por leitura do código).
- `WRITE_SETTINGS` é `0x4c2` (inclui `preinstalled` 0x400): concedida a qualquer app de `/system`, inclusive `/system/app` (confirmado). `ACCESS_FINE_LOCATION`/`RECORD_AUDIO` (0x1) são runtime e iguais nos dois casos. Efeito real de `/data` herdando o flag privileged da cópia de `/system`: provável, não verificado.
- Voltar a priv-app é uma linha na receita: `"priv": true` (o script usa `/priv-app/Settings` como modelo de metadados).

## Defeitos achados na receita alfa (a candidata alfa antiga NÃO deve ser usada)
1. **Rótulo SELinux perdido:** o original tem `security.selinux=u:object_r:system_file:s0` em todos os inodes; `rm`+`write` do `build.prop` recriava o inode sem ele, e os arquivos novos nasciam sem rótulo (verificado com `ea_list` em `system_308os-7.1-alpha.img`). O kernel tem SELinux desativado (ADR-010), então o impacto prático é provavelmente nulo, mas a imagem não era fiel. `rom/inject.sh` reaplica o rótulo com `ea_set` e `check_images.sh` compara os xattrs de todas as entradas.
2. **Modo do inode:** `mode 0100$PMODE` com `PMODE=0644` gerava `01000644` (fora de 16 bits). No alfa o resultado observado (`stat`) foi tipo/modo corretos, mas o motivo (valor truncado ou rejeitado e mantido o da criação) **não foi verificado**; o `inject.sh` calcula `S_IFREG|perm` e `S_IFDIR|perm` corretos e a checagem de erros do `debugfs` inclui "exceed/too big".
3. Diferenças menores aceitas e documentadas: inodes novos não têm o flag `noatime` (0x80) do original e têm `extra_isize` (xattr no próprio inode); `e2fsck` da candidata não acusa mais o "Padding at end of inode bitmap" (o `debugfs` regravou os bitmaps). Free blocks −2602 está **explicado (confirmado)**: o APK tem 10662066 B (2603 blocos), mas o `debugfs write` gravou só 2601 (`Blockcount` 20808 setores): 2 blocos de zeros viraram buracos; +1 bloco do diretório novo = −2602. `build.prop` fica com 1 bloco (net 0; `File ACL` 0 também no original). `cmp` do APK na imagem = APK da receita; e2fsck limpo. Alinhamento das `.so` no APK: `zipalign -c -P 16 -v 4` OK (libs a offsets múltiplos de 4096), o que torna plausível (não verificado) carregá-las direto do APK em `/system/app`.

## Operação (reprodutível)
Tudo em WSL Ubuntu via `/mnt/c` (nenhuma imagem copiada para dentro do .vhdx), uma única cópia do insumo (2 GiB):
`wsl bash rom/inject.sh rom/308os-7.1-0.2.json <backup>/system.img <saida>.img /mnt/c/308OS` e depois `wsl bash rom/check_images.sh <orig> <cand> <pasta checks>`. A receita roda com `python -m toolkit rom validate|plan` apenas com caminhos absolutos fora do checkout principal (`base` e `src` relativos assumem a raiz do projeto).

## Decisões para o arquiteto
1. Aceitar `/system/app` (menor privilégio) em vez de `priv-app` do ADR-010 para a ROM 0.2, ou voltar a priv-app (ADR a atualizar: o item 4 do ADR cita "o manifesto não declara permissões privileged", hoje falso por causa de `READ_LOGS`).
2. Remover `READ_LOGS` do manifesto (ou documentar o uso) antes de qualquer priv-app.
3. Manter ou não `persist.nwd.launcher.default=br.os308.shell` no `build.prop` (efeito prático: só após reset de dados; sem efeito se `/data` já tem o valor).

## Não verificado
Boot; extração das `.so` guardadas no APK (extractNativeLibs=false) quando o APK está em `/system/app` (em `/data` a 0.5.1 funciona); PackageManager com cópia em `/system` + atualização em `/data`; rollback por recovery/fastboot.
