"""Bibliotecas de formatos de firmware (Python puro, sem dependências externas).

- detect:  identificação de formato por assinatura (magic)
- sparse:  Android sparse image  <-> raw   (equivalente a simg2img / img2simg)
- bootimg: Android boot.img header v0-v2 (unpack / repack, equivalente a unpackbootimg / mkbootimg)
- awimage: Allwinner IMAGEWTY (PhoenixSuit/PhoenixCard) — leitura de cabeçalho e extração
- ext4:    leitura de superblock ext4
- props:   parser de build.prop
"""
