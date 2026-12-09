# COPIA_INDEPENDENTE — cópia verificada do backup para outra mídia (R0)

> Offline e somente leitura na origem. Fecha a pendência #4 de `RECOVERY_READINESS.md` §6: hoje **não há cópia independente** (`lab-check` → `copies: []`; `C:\308OS_BACKUP_COPIA1` e `D:\308OS_BACKUP` não existem neste PC; a cópia no mesmo SSD não conta).
> Esta etapa **não foi executada**: só o dry-run abaixo (nada escrito). Quem decide a mídia e roda `-Execute` é o usuário.
> Classes: **[C]** confirmado (medido) · **[P]** provável · **[N]** não verificado.

## 1. O que copiar (e por quê)

| Pasta de `backups/` | Tamanho | Por que é crítica |
|---|---|---|
| `session_20261127_175531` | 2,4 GiB (12 imagens + `manifest.json` + `verify.json`) | `system.img` (2 GiB) e demais partições by-name: base de R2/R3 |
| `boot_regions_20261130_175057` | 73 MiB | `mmcblk0_head_64MiB.img` = **única cópia** de boot0 (`eGON.BT0`) e TOC1/U-Boot (ficam fora de qualquer by-name); boot0/boot1 do eMMC (zeros) e DTBs |
| `apk` | 567 MiB | APKs arquivados com SHA-256 (R1: reverter para vc33 etc.) |

Fora da cópia: `session_20261127_113435_simulate` (dado simulado nunca entra em backup; o script o ignora por padrão). Medido em 2026-12-09 [C]: as três pastas somam **105 arquivos, 3 178 706 761 B (~2,96 GiB)**; maior arquivo `system.img` = 2 GiB (cabe em FAT32).

## 2. Regras da cópia (implementadas em `scripts/16_backup_copy.ps1`, PowerShell 7)

- Origem aberta só com `FileAccess.Read`/`FileShare.Read`; nada na origem é criado, alterado ou apagado (teste compara tamanho, mtime e SHA-256 antes/depois).
- Cada arquivo vai para `<arquivo>.part`; o SHA-256 da origem é calculado durante a leitura; o `.part` é fechado, **relido do disco** e comparado; só então é renomeado. Divergência apaga o `.part` e para com rc 3.
- Recusas (rc 2, nada escrito): Dest igual/dentro/ancestral de Source; Dest dentro de `C:\308OS`; Dest com arquivo já presente e **divergente** (o lote inteiro é recusado antes de copiar qualquer arquivo; nunca sobrescreve); espaço livre < soma dos arquivos a copiar + 5 %; Dest FAT/FAT32 com arquivo ≥ 4 GiB; `.part` na origem.
- Arquivo já presente e idêntico (SHA-256) é mantido; `.part` órfão no destino é removido e o arquivo recopiado.
- Ao fim grava `MANIFEST_COPIA.json` (origem, destino, data, por arquivo: caminho, tamanho, sha256, verificado) e `SHA256SUMS` (`hash␠␠caminho/relativo`, compatível com `sha256sum -c`), **relê o destino inteiro** e só marca `verificado: true` se tudo conferir. Execuções seguintes com outras pastas **mesclam** o manifesto.

## 3. Uso

```powershell
# 1) Dry-run (padrão): nada é escrito, Dest não é criado, nenhum hash é calculado
pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA -Folders session_20261127_175531,boot_regions_20261130_175057,apk

# 2) Cópia verificada (só depois de ler o dry-run)
pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA -Folders session_20261127_175531,boot_regions_20261130_175057,apk -Execute

# 3) Verificação periódica do destino (somente leitura; rc 0 = confere, rc 3 = divergência/ausência)
pwsh scripts/16_backup_copy.ps1 -Dest E:\308OS_BACKUP_COPIA -Verify
```
Códigos: 0 ok · 2 recusa/uso · 3 divergência de hash · 4 erro inesperado. Sem `-Folders`: todas as subpastas de `backups/` exceto `*_simulate`.

**Conferência cruzada pelo toolkit (somente leitura):** `python -m toolkit recovery lab-check backups/session_20261127_175531 --copy E:\308OS_BACKUP_COPIA\session_20261127_175531`. O `lab-check` confere só os itens B3 (`system` e afins) da cópia contra o manifesto do original; o `head_64MiB` e os APKs são conferidos **apenas** pelo `-Verify`/`MANIFEST_COPIA.json` da cópia (e, para o head, por `toolkit/recovery_lab.py::check_boot_regions` no original). Independência física da mídia continua **[N]**: nenhum comando a verifica.

**Relação com `tools/copy_backup.py`:** o `copy_backup.py` (RECOVERY_CHECKLIST R0) copia **uma sessão** e confere pelo manifesto (`COPY_VERIFY.json`). O procedimento vigente para as três pastas acima é `16_backup_copy.ps1` (relê o destino, `-Verify`, `.part`, recusa de sobrescrita, mescla). Não misture os dois no mesmo destino: o `SHA256SUMS` de um sobrescreveria o do outro.

## 4. Duas mídias diferentes, e verificação periódica

1. **Duas cópias em dois dispositivos físicos distintos** (por exemplo, pendrive/SSD externo A e HD/SSD externo B), **nenhum** deles o SSD do PC e **nenhum** dentro de `C:\308OS`. Rodar os passos 1–3 para cada destino. Guardar uma delas fora do carro e do local de trabalho.
2. Disponibilidade medida em 2026-12-09 [C]: só existe `F:` (`308OS_STAGING`, **FAT32**, ~14,6 GB livres, 14 612 848 640 B), onde está a staging da ROM 0.4. O **dry-run real** contra `F:\308OS_BACKUP_COPIA` (rc 0, nada escrito) aprovou espaço (precisa de 3 337 642 100 B com os 5 %) e sistema de arquivos. **Cautela:** F: é a mídia da ROM em preparação, e uma mídia FAT32 sem journaling é pouco robusta; preferir NTFS/exFAT se houver escolha, e só usar F: se o usuário decidir.
3. Verificação periódica: rodar `-Verify` em cada mídia (a) logo após copiar e depois de ejetar/reconectar, (b) **antes de qualquer visita com possível gravação** e (c) a cada 3 meses. Qualquer rc ≠ 0: não usar aquela cópia; refazer a partir da outra mídia (cópia → cópia também é válida: `-Source <mídia boa>`; o script não distingue) e registrar em STATUS.md.
4. O R0 só passa de PARCIAL para comprovado quando: 2 cópias com `-Verify` rc 0 **e** decisão D1 (política de hash `sha1-origin+sha256`, do arquiteto) **e** `lab-check --copy` com as duas.

## 5. Limites e riscos conhecidos

- O script não resolve links simbólicos dentro de Source; não há links em `backups/` hoje [P: não varrido].
- Caminhos > 260 caracteres dependem de `LongPathsEnabled` do Windows; os atuais são curtos.
- `-TestFileSystem`/`-TestFreeBytes` existem só para teste e só tornam as checagens mais restritivas.
- Teste: `pwsh tests/test_backup_copy.ps1` (40 asserções, arquivos pequenos em pasta temporária; não toca `backups/`).

## Execução 2026-12-09
- A decisão do usuário foi **uma cópia, neste PC**. Destino: `C:\308OS_BACKUP_COPIA1` (fora de `C:\308OS`).
- Resultado: 108 arquivos com SHA-256 reverificado; o destino tem `MANIFEST_COPIA.json` e `SHA256SUMS`.
- Limite: mesmo disco físico (NVMe interno). Protege contra apagamento ou corrupção lógica, não contra falha do SSD.
