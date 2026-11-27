# RECOVERY_PLAN — plano de recuperação

> Regra: **nenhum firmware ou modificação de partição é considerado pronto sem um procedimento de recuperação TESTADO.**
> O acesso root **não** garante recuperação: se o bootloader ou o boot falharem, o ADB some.

## Cenários e respostas
| Falha | Exemplo | Recuperação | Status |
|---|---|---|---|
| R0 — app | 308 OS trava como HOME | `adb uninstall br.os308.shell` ou escolher outro HOME; modo seguro | ✅ disponível |
| R1 — /system com boot ok | arquivo de sistema alterado | restaurar arquivo do backup B1 via ADB root | ⛔ proibido nesta fase (exige remount rw) |
| R2 — boot quebrado, recovery ok | boot.img inválido | recovery NWD (`ro.recovery.mode=mcu`?) + pacote oficial | ⚪ não verificado |
| R3 — sem boot | bootloader/boot corrompidos | **FEL** (BootROM Allwinner, USB `1f3a:efe8` — recurso da família, provável) + PhoenixSuit/sunxi-fel com imagem compatível ou backup | ⚪ não verificado: FEL depende de acesso a **USB OTG e da placa**; porta OTG **ainda não identificada** nesta central (cabo A–A falhou) |
| R4 — MCU | atualização de MCU falhou | sem procedimento conhecido | ⛔ por isso a atualização do MCU é proibida |

## O que precisa existir antes da fase 6 (ROM)
1. Backup B0–B3 verificado em duas cópias (BACKUP_PLAN.md).
2. Caminho físico para o FEL identificado: botão, ponto de teste ou boot por SD, com `sunxi-fel ver` respondendo.
3. Ensaio de restauração **em bancada**, de preferência numa segunda unidade K2001 idêntica ou em placa de mesmo SoC (BPI-M2U), antes de tocar na central do carro.
4. Imagem IMAGEWTY de recuperação montada a partir do backup próprio e validada pelo toolkit (`fw identify`, `recovery`).
5. Este documento atualizado com o procedimento passo a passo **testado**.

## Fatos de armazenamento que afetam a recuperação (coleta real session_20261127_121524_full)
| Fato | Status | Fonte |
|---|---|---|
| eMMC com `mmcblk0boot0` e `mmcblk0boot1` (4 MiB cada) e `mmcblk0p3` (1 KiB; provável contêiner estendido) | confirmado | `partitions/proc_partitions.txt:6,21-22` |
| by-name com 16 partições; `boot` p6 (16 MiB), `recovery` p14 (32 MiB), `bootloader` p2, `env` p5, `misc` p13 | confirmado | `partitions/byname.txt`, `kernel/cmdline.txt` |
| `carconfig` (p8) montada **rw** em `/nwdappconfig`; configuração do veículo exposta a escrita acidental | confirmado | `partitions/mounts.txt:15` |
| Kernel 3.10.65 sem SELinux compilado (`# CONFIG_SECURITY is not set`) e SELinux `Disabled` | confirmado | `kernel/config.gz:3368`, `kernel/selinux.txt:1`, `hardware/getprop.txt:177` |
| FEL: recurso da família Allwinner, dependente de USB OTG e da placa; porta OTG não identificada | provável (família) / não verificado (placa) | `docs/hardware/HARDWARE.md:42,55` |

Consequências: (1) boot0/boot1 do eMMC **não** são cobertos por backup by-name: incluir (leitura) no próximo ciclo de coleta, papel **não verificado**;
(2) `carconfig` merece backup próprio verificado antes de qualquer experimento (conteúdo provável: configuração do veículo, pelo nome; não inspecionado); (3) R3/R4 permanecem **não verificados** até o OTG ser localizado e
`sunxi-fel ver` responder em bancada; (4) `recovery` (p14) é a primeira linha de R2: tamanho de 32 MiB e conteúdo ainda não inspecionados.

## Laboratório de recuperação (offline, fixtures artificiais)
`toolkit.rombuilder.run_lab()` reproduz o ciclo inventariar → extrair → modificar → reconstruir → comparar para boot/recovery Android v0–v2 e sparse (reconstrói **fixtures**),
e apenas inspeção/comparação para ext4 e IMAGEWTY. Serve para validar o **toolkit**, não para provar recuperação: nenhuma imagem real, nenhum boot validado,
nenhuma chave substituída. Uma imagem de recuperação real continua exigindo ADR, backup verificado e ensaio em bancada (lista acima). Detalhes e tabela por formato: `docs/firmware/ROM_BUILD_PLAN.md`.

## Ferramentas
- `python -m toolkit recovery`: catálogo de backups, verificação e tabela de procedimentos.
- `recovery.check_compat()`: compara build.prop de um firmware com o hardware (device/hardware/plataforma/ABI/coerência da versão).
- **Sem** função de flash no toolkit nem nos scripts (decisão de projeto desta fase).
