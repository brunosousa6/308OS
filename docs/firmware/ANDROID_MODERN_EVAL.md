# Avaliação Android 10 × 12 × 13 para a central K2001N (ARMv7, 2 GB)

Graus: confirmado / provável / não verificado. Nada aqui foi construído nem consultado online nesta sessão: conclusões vêm de conhecimento prévio, sem fonte aberta agora (cada uma é, no máximo, **provável**). Verificar nas fontes antes de decidir.

| Item | A10 (Q) | A12 (S) | A13 (T) |
|---|---|---|---|
| Alvo 32 bits puro (`aosp_arm`) | suportado (provável) | ainda existe, mas pouco testado (provável) | idem; piora o suporte (não verificado) |
| Kernel exigido | 4.9/4.14/4.19; kernel mainline 6.12 funciona se atender aos requisitos de Treble/VINTF (não verificado) | GKI 5.4/5.10 arm64 (GKI só vale para arm64; em arm32 o kernel é próprio, provável) | GKI 5.10/5.15; mesmo comentário |
| Treble/VNDK | VNDK 29, HALs HIDL | HALs AIDL começam; VNDK 31 | AIDL predominante; VNDK 33 |
| Gráficos com Lima | drm_hwcomposer + minigbm/gbm_gralloc, GloDroid/Android-RPi têm receitas (provável) | GloDroid usa A12+ em arm64 (provável) | idem; Mesa/Lima em arm32 não verificado |
| Codec2 V4L2 para Cedrus | Cedrus é stateless; codec2 V4L2 do AOSP espera codecs stateful: precisa de camada própria em qualquer versão (provável) | idem | idem |
| RAM 2 GB | viável (Go-like) | apertado | mais apertado |

## Recomendação
**Android 10, alvo arm32 (grau: provável).** Menor exigência de RAM e de kernel, HIDL ainda bem documentado, e é a última versão com arm32 sem ressalvas; 12/13 exigem mais memória e dão menos suporte a 32 bits. Risco principal: o Android 10 já está fora de suporte de segurança (aceitável em fase offline, decisão do arquiteto). Aceleração de vídeo (Cedrus stateless) é o maior risco em qualquer versão: aceitar decodificação por software no início.

## Custo e caminho mínimo
- AOSP completo ~400 GB (checkout + build): bloqueado, pois C: tem ~77 GB livres (CLAUDE.md).
- Caminho mínimo (não verificado): usar `repo` com `--depth=1`/partial clone e ramo único, alvo só `system`+`vendor` arm32 (~100-150 GB, estimativa); ou construir em máquina/nuvem sem dados do usuário; ou usar um GSI arm32 "A-only" pronto (existência para A10 é provável, não verificada) e construir só o vendor (HALs + kernel). Um GSI é de terceiros: requer verificar checksum e aprovação do arquiteto.
- Nenhuma imagem é escrita sem ADR.

## Bloqueios
Disco; ausência de fontes consultadas; protocolo MCU desconhecido (vehicle HAL é stub); Wi-Fi XR829 depende de driver GPL fora da árvore.

Esqueleto: `rom/a10/android/device/nwd/k2001n/` (teste: `tests/test_android_devtree.py`).
