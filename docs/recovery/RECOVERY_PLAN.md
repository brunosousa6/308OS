# RECOVERY_PLAN — plano de recuperação

> Regra: **nenhum firmware ou modificação de partição é considerado pronto sem um procedimento de recuperação TESTADO.**
> O acesso root **não** garante recuperação: se o bootloader ou o boot falharem, o ADB some.

## Cenários e respostas
| Falha | Exemplo | Recuperação | Status |
|---|---|---|---|
| R0 — app | 308 OS trava como HOME | `adb uninstall br.os308.shell` ou escolher outro HOME; modo seguro | ✅ disponível |
| R1 — /system com boot ok | arquivo de sistema alterado | restaurar arquivo do backup B1 via ADB root | ⛔ proibido nesta fase (exige remount rw) |
| R2 — boot quebrado, recovery ok | boot.img inválido | recovery NWD (`ro.recovery.mode=mcu`?) + pacote oficial | ⚪ não verificado |
| R3 — sem boot | bootloader/boot corrompidos | **FEL** (BootROM, USB `1f3a:efe8`) + PhoenixSuit/sunxi-fel com imagem compatível ou backup | ⚪ não verificado (acesso ao FEL desconhecido) |
| R4 — MCU | atualização de MCU falhou | sem procedimento conhecido | ⛔ por isso a atualização do MCU é proibida |

## O que precisa existir antes da fase 6 (ROM)
1. Backup B0–B3 verificado em duas cópias (BACKUP_PLAN.md).
2. Caminho físico para o FEL identificado: botão, ponto de teste ou boot por SD, com `sunxi-fel ver` respondendo.
3. Ensaio de restauração **em bancada**, de preferência numa segunda unidade K2001 idêntica ou em placa de mesmo SoC (BPI-M2U), antes de tocar na central do carro.
4. Imagem IMAGEWTY de recuperação montada a partir do backup próprio e validada pelo toolkit (`fw identify`, `recovery`).
5. Este documento atualizado com o procedimento passo a passo **testado**.

## Ferramentas
- `python -m toolkit recovery`: catálogo de backups, verificação e tabela de procedimentos.
- `recovery.check_compat()`: compara build.prop de um firmware com o hardware (device/hardware/plataforma/ABI/coerência da versão).
- **Sem** função de flash no toolkit nem nos scripts (decisão de projeto desta fase).
