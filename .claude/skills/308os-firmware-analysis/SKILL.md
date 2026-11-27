---
name: 308os-firmware-analysis
description: Identificação, extração e comparação de imagens de firmware Allwinner/Android para o 308 OS. Use ao receber qualquer .img, .zip, boot.img ou backup.
---

# Análise de firmware — 308 OS

1. `python -m toolkit fw identify <arquivo>` → formato, SHA-256, cabeçalho (IMAGEWTY / boot.img / sparse / ext4 / update.zip).
2. Extrair somente para `firmware/extracted/` (fora do Git): `python -m toolkit fw extract <arquivo> [destino]`.
3. Identidade Android: `python -m toolkit fw android <dir>` — verifique `consistent` (versão anunciada x SDK). "Android 10" com SDK 25 = adulterado.
4. Compatibilidade: `toolkit.recovery.check_compat(props)` — mesmo SoC ≠ compatível (placa, MCU, tela, áudio).
5. Registrar em docs/firmware/FIRMWARE_CATALOG.md com URL, checksum, confiança e status.

IMAGEWTY criptografada → reportar; não tentar quebrar. Reconstrução de imagem: BLOQUEADA (docs/firmware/ROM_BUILD_PLAN.md).
