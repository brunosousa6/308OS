# BACKUP_PLAN — plano de backup

## Princípios
1. **Ler, nunca escrever.** Toda coleta passa pela guarda `Adb308.psm1` / `toolkit.device` (bloqueia `of=`, mount, setprop etc.).
2. **Sem nomes presumidos.** O mapa vem de `/proc/partitions` e do diretório `by-name` descoberto em tempo de execução (`03_map_partitions.ps1`).
3. **Autorização explícita.** O dump de partições exige `-Authorize` e o `-MapHash` do mapa revisado. Um mapa simulado nunca autoriza backup real.
4. **Integridade.** Os bytes vão por `adb exec-out dd` com cópia binária direta do stdout (testada com 0x00/0x0D/0x0A/0x1A), depois verificação de tamanho e de hash remoto (sha256sum → sha1sum → md5sum). Se não houver hash remoto, o estado fica `ok-unverified`: ler duas vezes e comparar.
5. **Retomada.** O `manifest.json` é atualizado a cada partição. O que já está íntegro é pulado; arquivos `.part` são descartados e refeitos.
6. **Privacidade.** Partições montadas em `/data`/`/sdcard` ficam excluídas por padrão. Identificadores são redigidos nos textos coletados. Backups **nunca** entram no Git (`.gitignore`).

## Níveis
| Nível | Conteúdo | Ferramenta | Tamanho estimado |
|---|---|---|---|
| B0 | props, mapa, kernel, listagens | `run_diagnostics.ps1` (01–06) | < 50 MB |
| B1 | APKs de sistema relevantes + vendor/HAL/libs/rc | 04, 05 | 200–600 MB |
| B2 | partições pequenas (boot0/uboot/env/boot/recovery/misc/private/frp/boot-resource…) | 07 `-Partitions` | < 200 MB |
| B3 | `system` (e `vendor`, se existir) | 07 | ~2 GB |
| B4 | `UDISK`/`data` | 07 `-IncludePersonalData` | 25 GB — **não recomendado** |

## Armazenamento
- Diretório: `backups/<sessão>/` com `manifest.json`, `verify.json` e `*.img`.
- Duas cópias offline (disco externo e outro meio). Catálogo e verificação: `python -m toolkit backups [verify <nome>]` ou a aba **Backups** do toolkit.

## Limitação conhecida
Os setores fora das partições (boot0/boot1 em áreas ocultas da NAND/eMMC, partições de boot eMMC `mmcblk0boot*`) podem não aparecer em `by-name`.
O `03` lista os blocos inteiros (`whole_disks`), e a decisão de copiá-los fica registrada como pendência na primeira sessão real.
