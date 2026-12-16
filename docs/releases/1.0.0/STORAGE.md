# Armazenamento de artefatos da release 1.0.0

Estado registrado em `RC1.md` (2026-12-16). Tamanhos locais observados: APK 102 com 11.334.908 bytes (10,8 MiB); imagem, staging e base medidos com du em 2026-12-16; Drive não medido localmente.

| Local | Conteúdo / estado | Tamanho | SHA-256 registrado |
|---|---|---:|---|
| `firmware/builds/308os-7.1-1.0.0-native/` | Imagem system ROM 1.0.0 vc102 gerada; não instalada | 2,1 GiB (du 2026-12-16) | `9ac702fc0d449f2ee26c26a7fe85aa0c840a2c11561b4c26b92ad7666926ad5f` |
| `firmware/builds/usb_ROM_100/` | Staging de pacotes ROM 1.0.0; não instalado | 4,1 GiB (du 2026-12-16) | — |
| `backups/apk/102_launcher_a037cf421536.apk` | APK RC1 vc102; não instalado | 11.334.908 bytes | `a037cf421536d02ab1ef277dfac57aa2a56694cc2900a5909d4299bc96f4d159` |
| `backups/session_20261127_175531/system.img` | Imagem original de base; não enviar ao Drive nem apagar | 2,0 GiB (du 2026-12-16) | `ed8562d8…` (RC1 registra hash abreviado) |
| `G:\Meu Drive\308OS_arquivo_PC` | Destino dos offloads documentados nos lotes 1 e 2 | Drive; tamanho total não confirmado localmente | hashes por item nos TSVs |

O lote 1 registra seis artefatos de staging da ROM 0.9, incluindo imagens de 2 GiB; lote 2 registra APKs antigos. Os TSVs contêm tamanhos e SHA-256 individuais. `RC1.md` informa que o lote 1 foi confirmado na API do Drive e que a conferência do lote 2 no Drive foi parcial por paginação. Nenhum hash foi calculado para este documento.
