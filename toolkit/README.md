# 308 OS Toolkit

Ferramenta local em Python (somente stdlib) com interface web em `127.0.0.1:8308`.

```powershell
python -m toolkit --simulate              # interface web, dispositivo simulado (faixa SIMULADO)
python -m toolkit --serial 10.218.76.34:5555 serve   # ADB real (somente leitura)
python -m toolkit --simulate device | inspect [partitions|kernel|apps|libraries|security|full]
python -m toolkit apk caminho.apk         # manifest binário, componentes exportados, intents, pistas em DEX
python -m toolkit fw identify|extract|tree|android|apks|compare|compare-libs|compare-images <a> [b]
python -m toolkit backups [verify <nome>]
python -m toolkit recovery                # instruções (sem flash)
python -m toolkit rom validate|plan|apply receita.json
python -m toolkit vehicle --count 3
python -m toolkit --obd-replay simulation/obd/happy_path.txt vehicle   # ELM327 via transcrição SIMULADA
python -m toolkit --obd-host 192.168.0.10 vehicle   # ELM327 Wi-Fi REAL — NÃO TESTADO EM HARDWARE (flag explícita)
```

| Módulo | Arquivo | Estado |
|---|---|---|
| Device Manager | `device.py` | ✅ ADB real + simulado, IP manual, conectividade, modelo, root, props, hardware |
| Device Inspector | `inspector.py` | ✅ partições, kernel, bootloader/recovery, apps, libs, UARTs, segurança |
| Backup Manager | `backup.py` | ✅ arquivos autorizados, SHA-256, retomada, logs, verificação (partições: `scripts/07`) |
| Firmware Explorer | `firmware.py` + `fwlib/` | ✅ formatos, extração (zip, IMAGEWTY não cifrada, boot.img, sparse), build.prop, comparação |
| APK Inspector | `apkinspect.py` | ✅ AXML, intents, componentes exportados, strings DEX |
| ROM Builder | `rombuilder.py` | 🧪 receita, validação, plano, aplicação em cópia; reconstrução de imagem **bloqueada** |
| Recovery Manager | `recovery.py` | ✅ catálogo, validação, compatibilidade firmware×hardware, instruções; **sem flash** |
| Vehicle API | `vehicle.py` | ✅ simulado; OBD-II ELM327 (`obd_elm.py`: TCP/serial/replay, somente leitura modo 01; só testado com transcrições); NWD bloqueado |

Guarda de comandos: igual à de `scripts/lib/Adb308.psm1`. Qualquer comando de escrita é recusado (HTTP 403 na API).
