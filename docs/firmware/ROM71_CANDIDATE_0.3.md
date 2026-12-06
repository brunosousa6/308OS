# ROM 7.1 candidata 0.3 — geração, revisão comparativa e pendências

**IMAGEM CANDIDATA OFFLINE — NÃO INSTALADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.**
Frente B1, 2026-12-06. Mesmo método da 0.2 (ADR-010, injeção mínima por `debugfs` numa cópia; ver `ROM71_CANDIDATE_0.2.md`), trocando só o APK (0.5.1 vc 14 → **0.5.3-alpha vc 16**). Artefatos (fora do Git): `firmware/builds/308os-7.1-0.3/` (imagem, `BUILD_INFO.txt`, `SHA256SUMS`, `manifest.json`, `ROLLBACK.md`, `recipe/`, `checks/`). A 0.2 e o `system.img` original **não foram tocados**.

## Hashes
| Item | SHA-256 |
|---|---|
| Insumo `backups/session_20261127_175531/system.img` (= manifesto do backup = receita) | `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` |
| APK `backups/apk/16_launcher_dad8ce6dfa85.apk` (= `16_SHA256SUMS.txt`) | `dad8ce6dfa85bd040340c653158197befb869d0f9815b1983bed0d4328e1da4b` |
| Candidata `system_308os-7.1-0.3.img` (2147483648 B) | `aebd5fe29773052e8fc42564939101aae35d47cce81e398ba7ff32b3a7221efa` |
| Candidata 0.2 (inalterada) | `a32cc78534dce5e02e00ad243cde810ce37e1817dce551cc80aff30902a48bfb` |

O hash da imagem **não é reprodutível byte a byte** (o `debugfs` grava a hora atual nos inodes novos e no superbloco). O que se reproduz é o diff lógico e o hash do APK/insumo.

## Procedimento (reprodutível)
1. Receita `rom/308os-7.1-0.3.json` (cópia da 0.2 com `name`, `build_dir`, `output`, APK e `ro.308os.rom=7.1-0.3` trocados; `priv: false`; `persist.nwd.launcher.default=br.os308.shell` igual à 0.2).
2. `rom/inject.sh` ganhou o **5º argumento opcional `[apk]`** (substitui o `src` da receita; o SHA-256 da receita continua obrigatório, então outro APK exige outra receita). Sem o argumento, o comportamento é o da 0.2.
3. WSL Ubuntu via `/mnt/c` (nenhuma imagem copiada para o .vhdx; no Git Bash use `MSYS_NO_PATHCONV=1`): `wsl bash rom/inject.sh rom/308os-7.1-0.3.json <backup>/system.img <saida>.img /mnt/c/308OS`, depois `rom/check_images.sh` duas vezes (original→0.3 em `checks/`, 0.2→0.3 em `checks/vs_0.2/`) e `checks/extra_checks.sh`.
4. `python -m toolkit recovery lab-check backups/session_20261127_175531 --candidate firmware/builds/308os-7.1-0.3` → "candidata íntegra" (manifest × SHA256SUMS × `.sha256` × imagem recalculada; ROLLBACK presente). Isso é integridade de arquivos, **não** recuperação.
5. Disco C: 27 GB livres antes, 24 GB depois (df: 449G→451G usados; piso de 15 GB respeitado) (a candidata ocupa 2 GiB; nenhum intermediário ficou). O `DEFAULT_CANDIDATE` do `recovery_lab` continua na 0.2.

## Nenhum pacote NWD desativado (confirmado)
A receita só tem `add_app` + 2 `set_prop`; `inject.sh` aborta com qualquer outra operação (`operação não suportada`) e o teste `TestRomRecipes.test_03_*` trava isso. O launcher NWD (`/app/com.launcher`) continua presente (`checks/extra_checks.txt`). Candidatos do B2 (desativar pacotes) exigem `FEATURE_SWITCH` lido na central = **Tipo C** e não entram aqui.

## Revisão comparativa (original × 0.2 × 0.3)
| Aspecto | Resultado | Classe |
|---|---|---|
| APK: assinatura | vc 16 e vc 14: v2 apenas, cert `7b38b249…eb681` (CN=Android Debug) **idêntico**; sem `sharedUserId`; minSdk 25; `armeabi-v7a`; `zipalign -c -P 16 -v 4` OK (`checks/apk_validation.txt`) | confirmado |
| APK: permissões vc 14 × vc 16 | **idênticas** (diff vazio): nenhuma permissão nova signature/privileged; `READ_LOGS` (0x32) segue não concedida em `/system/app` (uso opcional) | confirmado |
| e2fsck -fn | candidata **limpa**; original só com "Padding at end of inode bitmap is not set" | confirmado |
| Diff lógico × original | 3172 → 3174 entradas: +`/app/Os308Shell` (dir 0755 0:0), +`…/Os308Shell.apk` (0644 0:0, 10711246 B), `/build.prop` 3729 → 3744 B; 0 removidas; 0 "inode novo com mesmo metadado" | confirmado |
| Diff lógico × 0.2 | 0 adicionadas/removidas; muda só o tamanho do APK (10662066 → 10711246 B); `build.prop` difere numa linha (`ro.308os.rom=7.1-0.2` → `7.1-0.3`) | confirmado |
| `build.prop` × original | 1 linha alterada (`persist.nwd.launcher.default` de `com.android.launcher` → `br.os308.shell`) + 1 linha nova (`ro.308os.rom`); identidade do aparelho intocada (a receita recusa `ro.product.*`, `ro.build.fingerprint`, `ro.hardware`, `ro.board.*`) | confirmado |
| UID/GID/modo | novos: 0:0, dir 0755, APK 0644 (iguais ao irmão `/app/Bluetooth`); `/bin/sh`, `/bin/toolbox`, `/bin/didisrv`, `framework-res.apk`, `gps.zkwAT6558R.so` sem mudança | confirmado |
| xattrs | `security.selinux=u:object_r:system_file:s0` (26 B) nos 2 inodes novos e no `build.prop` regravado; **0** caminhos com xattr diferente do original; 0 sem xattr | confirmado |
| file_contexts | `/file_contexts` e `/etc/selinux` **não existem** no `system` (o rótulo vem do que o original já tem em todos os inodes); kernel 3.10 sem SELinux compilado (ADR-010) ⇒ rótulo praticamente inerte | confirmado (ausência) / provável (inércia) |
| Symlinks | 156 no original e 156 na candidata (modo 120777 em `tree_*.tsv`), nenhum alterado | confirmado |
| Superbloco | UUID, features, 524288 blocos, 131072 inodes iguais; blocos livres 175682 (orig) → 173080 (0.2) → **173071** (0.3) = ≈676 MiB livres em `/system`; inodes livres −2 | confirmado |
| Blocos de 4 KiB diferentes | 2625/524288 × original; 1938/524288 × 0.2 | confirmado |
| Compatibilidade | mesma base `S212101`, ABI armeabi-v7a, minSdk 25 ≤ API 25 do aparelho; receita aceita por `inject.sh` (valida sha256, orig, props) | confirmado (offline); boot **não verificado** |
| Diferenças aceitas (iguais à 0.2) | inodes novos sem flag `noatime` (0x80) e com `extra_isize`; o `e2fsck` não acusa mais o padding do bitmap (o `debugfs` regravou) | confirmado |

## versionCode: piso e rollback (efeito central da 0.3)
Situação atual na central (STATUS.md): app em `/data` = **0.5.1 vc 14**; a 0.5.3 vc 16 **nunca foi instalada**. Regras abaixo = comportamento do PackageManager do AOSP N: **provável, não verificado no aparelho**.
- **Primeiro boot após gravar a 0.3:** vc 16 (system) > vc 14 (data) ⇒ o scan tende a adotar a cópia do system (0.5.3). Na 0.2 (vc 14 = vc 14) o app não mudava; **na 0.3 a gravação mistura "gravar → voltar" com a troca 0.5.1 → 0.5.3**. Decisão do arquiteto abaixo.
- **versionCode mínimo para atualizações após instalar no system: 16.** `adb install -r` com vc ≥ 16 vale (igual: mantém; maior: vence e fica em `/data` por cima do system). Cada APK novo **precisa** de `VERSION_CODE` ≥ 17 (já é a regra do projeto: só sobe) e **mesma chave** de assinatura (`7b38b249…`); trocar a chave debug deste PC derruba a atualização (assinatura diferente da cópia do system é recusada).
- **`install -r -d` com vc < 16 (0.5.2=15, 0.5.1=14, 0.4.7=11, 0.1.0=1) não sobrevive a um reboot**: o `docs/RUNBOOK_CENTRAL.md` (reversão por `install -r -d`) deixa de valer se esta imagem for gravada. Registrar na revisão do runbook (arquivo fora do escopo deste agente; não alterado).
- **"Desinstalar atualização"** (`adb uninstall br.os308.shell` numa app de system sem `--user`; ou Configurações → Apps → Desinstalar atualizações): remove só a cópia de `/data` e volta à **0.5.3 do system**, nunca ao launcher NWD nem a versão anterior. Apaga os dados do app. Para sair do 308 OS como HOME: escolher `com.android.launcher` (preservado) ou apagar o valor de `persist.nwd.launcher.default` em `/data` (runbook).
- **Única volta real para antes da 0.5.3:** regravar o `system.img` original (ou a 0.2, vc 14) pelo recovery — nível **R2**, não comprovado (`docs/recovery/RECOVERY_CHECKLIST.md`). Integridade de imagem ≠ recuperação física.
- Se o app for **corrompido/travar como HOME**: R1 (ADB) continua valendo (`adb uninstall` = volta à cópia do system, que é a mesma 0.5.3; por isso uma 0.5.3 com defeito só se corrige por APK vc ≥ 17 ou por regravar o system).

## Tipo C/D e não verificado
Classes: A = resolvido offline · B = leitura viva somente-leitura ("central ligada") · C = acesso físico · D = decisão do arquiteto/usuário ou risco irreversível (convenção de `PHYSICAL_VALIDATION_QUEUE.md` e `DRAM_PMIC_REPORT.md`).
| Item | Classe |
|---|---|
| Geração da imagem, revisão lógica, assinatura/permissões do APK, `lab-check` da candidata | **A** (feito) |
| Desativar/remover pacote NWD (candidatos do B2): exige `FEATURE_SWITCH` lido na central | **C** (não incluído) |
| Extração das `.so` do APK em `/system/app` (extractNativeLibs=false); PackageManager com system vc 16 + data vc 14 | **C** (só no aparelho) |
| Boot da imagem, `fastboot/recovery flash system`, acesso ao recovery (tecla/ADB), ensaio gravar → voltar | **C** (bancada/central) e, para gravar, **D** (regra 2; portões 1–4 do ADR-010 e decisão do usuário) |
| FEL/OTG (R3), unidade sem boot (R4), MCU | **C** (OTG não identificado) / **D** (MCU proibido) |
| `/system/app` × `priv-app`; `READ_LOGS` no manifesto; manter `persist.nwd.launcher.default`; aceitar a troca de app no primeiro boot (vc 16 > 14) | **D** (arquiteto) |

## Decisões para o arquiteto
1. Aceitar que gravar a 0.3 troca 0.5.1 → 0.5.3 junto com o ensaio gravar → voltar; alternativa: ensaiar primeiro com a 0.2 (vc 14, mesmo vc do carro) e subir a 0.5.3 depois por `install -r`.
2. Atualizar `docs/RUNBOOK_CENTRAL.md`/`RELEASE.md` §4 (reversão por `-d` não vale com APK no system) antes de qualquer gravação.
3. Manter `/system/app` (menor privilégio) e `persist.nwd.launcher.default=br.os308.shell` (herdado da 0.2).
