> **REV02 — leitura subordinada ao Git HEAD dc2b3e36:** Codigo 0.9 nativeexp (patch, inject, staging), 308 Audio (Undo/TX7), TripCalibrationMath/Sampler e tela Conexoes ja existem. NAO seguir instrucoes de reimplementacao dessas partes. Resolver so os deltas listados em `06_BACKLOG_EXECUTAVEL.csv`; o Claude pode usar Codex conforme `07_CLAUDE_CODEX_EXECUCAO.md`.

# Ambiente real, disco, compilacao e testabilidade

## Ambiente historico do projeto
PC Windows com WSL/Linux para `debugfs`, `e2fsck`, assembler/Unicorn; Android API 25 / ARMv7, launcher `br.os308.shell`, radio/BT/MCU NWD, Resolve 1024x600. O ELF GOC e as imagens nao estao no GitHub. `firmware/extracted/S212101/system/bin/gocsdk_xr829`, `backups/session_20261127_175531`, `firmware/builds/usb_ROM_08` sao caminhos historicos, nao garantia de presenca. Alguns backups foram arquivados para o Google Drive; validar onde estao.

## Primeiro bloco de comandos (read-only)
```powershell
git status -sb
git fetch origin
git rev-parse HEAD
git log -8 --oneline
Get-Content android/version.properties
Get-ChildItem firmware/builds, firmware/extracted, backups -ErrorAction SilentlyContinue
```
```bash
python3 -m unittest discover -s tests
cd android && ./gradlew --no-daemon testLauncherDebugUnitTest assembleLauncherDebug
cd ..
python3 rom/recipe_guard_09.py --help || true
sha256sum firmware/extracted/S212101/system/bin/gocsdk_xr829
```
A tarefa real `testLauncherDebugUnitTest` foi usada em builds anteriores; se as flavors mudaram, obter lista via `./gradlew tasks` ao inves de assumir. Patching e release sao feitos em copia, com espaco livre suficiente para 2 images de 2GiB, logs e zips. Guardar copias em disco e USB diferentes.

## Espaco e cache
NWD original ~2GiB; build de ROM, backup original e 3 pacotes OTA podem exigir dezenas de GB antes de zip/USB. Fazer `df -h`, `Get-PSDrive`, confirmar livre e nao excluir a pasta da ROM 0.8 ou o `system_original.img`. Limpar apenas artefatos regeneraveis depois de hash e com backup independente.

## Privacidade e acessos
ADB TCP root 5555 somente em rede de desenvolvimento controlada e durante coleta; desligar depois. Nao commitar chave privada, ROM NWD, ADB dumps com contatos, MAC de celular, trajeto GPS pessoal ou audio de microfone. Respeitar `.gitignore` e informar se os paths locais mudaram.
