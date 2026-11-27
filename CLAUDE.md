# CLAUDE.md — instruções para sessões do Claude Code no 308 OS

## Contexto
- Central Android de reposição de um Peugeot 308 2015: Allwinner T3 (`sun8iw11p1`), ARMv7 32 bits,
  2 GB RAM, 1024×600 @160 dpi, Android 7.1.1 (API 25), firmware NWD `K2001N_LTDZ_S212101.20230220.092923`.
- Fonte de verdade do hardware: `docs/diagnostico_inicial.md` e `docs/hardware/HARDWARE.md`.
- Instrução mestre da fase: `docs/Insst_inicial.md`. Progresso e backlog: `TASKS.md` (sempre atualizar).

## Regras invioláveis
1. **Não conectar à central** enquanto a fase offline estiver ativa (ver TASKS.md).
2. Nunca: flash, erase, format, `dd` de escrita, atualização de MCU, desbloqueio de bootloader,
   `setenforce 0`, remount rw do /system na central.
3. Nunca tratar dado simulado como real. Todo dado simulado carrega `"simulated": true` e
   aparece com a faixa **SIMULADO** na UI.
4. Nunca inventar protocolos NWD/MCU/CAN. Itens não verificados ficam marcados
   **não verificado**. Classificação obrigatória: confirmado / provável / não verificado.
5. Não versionar backups, firmwares, APKs proprietários, credenciais nem dados pessoais (ver `.gitignore`).
6. Não presumir nomes de partição ou endereços: descobrir em tempo de execução.
7. Commits locais apenas; não publicar em remoto sem autorização.

## Ambiente local (verificado em 2026-11-27)
- Windows 11, PowerShell 7, Python 3.14 (toolkit usa só stdlib), Node presente.
- `java` no PATH é **1.8** — para Gradle use `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`.
- Android SDK em `%LOCALAPPDATA%\Android\Sdk` (platforms 36/37, build-tools 35/36, NDK 27, imagem emulador só API 36 x86_64).
- Gradle 9.3.1 em cache; AGP em cache: 8.12.0 (pinado no projeto Android).
- **Disco C: com ~17 GB livres** — evitar downloads grandes (WSL, imagens de emulador, firmwares).

## Comandos
- Testes: `python -m unittest discover -s tests -v` e `pwsh scripts/run_diagnostics.ps1 -Simulate`
- Toolkit: `python -m toolkit --simulate` → http://127.0.0.1:8308
- APK: `cd android && gradlew.bat assembleDebug` (com JAVA_HOME 17)
