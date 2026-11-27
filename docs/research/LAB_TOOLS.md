# LAB_TOOLS — laboratório de engenharia reversa (Windows)

Script: `tools/setup_environment.ps1` (relatório em `tools/env_report.{json,md}`, não versionado).

| Ferramenta | Estado (2026-11-27) | Origem / licença | Observação |
|---|---|---|---|
| Git 2.56, Python 3.14, Node | ✅ | oficiais | toolkit usa só stdlib |
| JDK 17 (Temurin) | ✅ | Adoptium, GPLv2+CE | `java` do PATH é 1.8 → wrappers usam o 17 |
| Android SDK: adb 1.0.41, fastboot, build-tools 35/36 (apksigner, zipalign, aapt2), NDK 27, emulador 37 | ✅ | Google | **fastboot não deve ser usado na central nesta fase** |
| apktool 3.0.3 | ✅ `tools/bin` | GitHub iBotPeaches/Apktool, Apache-2.0 — SHA-256 conferido com o digest da release | |
| jadx 1.5.7 | ✅ `tools/bin` | GitHub skylot/jadx, Apache-2.0 — SHA-256 conferido | |
| 7-Zip | ✅ sistema | 7-zip.org, LGPL | |
| OpenixCard (unpack AWIMAGE) | ❌ sem binário Windows na release 1.1.8 | GitHub YuzukiTsuru/OpenixCard, GPL-2.0 | usar via WSL ou `toolkit.fwlib.awimage` |
| simg2img / img2simg | ⚙️ reimplementado | `toolkit/fwlib/sparse.py` | formato sparse AOSP é público |
| unpackbootimg / mkbootimg | ⚙️ reimplementado (header v0–v2) | `toolkit/fwlib/bootimg.py` | |
| Ferramentas ext4 | ⚙️ leitura de superblock | `toolkit/fwlib/ext4.py`; extração completa: 7-Zip abre ext4 | |
| Android Image Kitchen | ❌ não instalado | fórum XDA (osm0sis) | substituído por `bootimg.py`; evitar binários de fórum |
| Ghidra | opt-in `-WithGhidra` | NSA GitHub, Apache-2.0 | ~2 GB; disco apertado |
| WSL2 Ubuntu (binwalk, dtc, sunxi-tools, OpenixCard, e2fsprogs) | opt-in `-WithWSL` | Canonical/Debian | **Recomendado** quando houver espaço; precisa elevação |
| sunxi-tools (`sunxi-fel`) | WSL | linux-sunxi, GPL-2.0 | só leitura/identificação (`sunxi-fel ver`) até recuperação aprovada |
| PhoenixSuit / PhoenixCard | ❌ não instalado | Allwinner (proprietário, distribuído em fóruns) | instalar **somente** de pacote do fabricante com hash; uso futuro na fase 3 |
| Assinatura de imagens (avbtool/verity) | n/a | AOSP | Android 7.1 NWD sem AVB; avaliar na fase 6 |

## Decisão WSL2
Útil (binwalk, dtc, OpenixCard, sunxi-tools, e2fsprogs nativos), mas pede elevação e de 2 a 5 GB.
Com 16,8 GB livres fica **adiado** e não bloqueia: o toolkit cobre sparse, bootimg e AWIMAGE em Python.
