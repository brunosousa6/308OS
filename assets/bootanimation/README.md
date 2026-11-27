# bootanimation 308 OS (fonte)

Gera `desc.txt` + frames PNG 1024x600 + `bootanimation.zip` (STORE) com `tools/gen_bootanimation.py`:

    python tools/gen_bootanimation.py        # saida em assets/bootanimation/build/ (ignorada pelo Git)

- `desc.txt` (referencia versionada): `1024 600 24`, `p 1 0 part0` (intro, 1x) e `p 0 0 part1` (loop).
- Cada parte tem 24 frames (limite 30), 24 fps. Logo "308 OS" em fonte bitmap, fade-in + pulso.
- O zip usa STORE (sem compressao): o Android exige isso para a bootanimation.

## PROIBIDO nesta fase

Instalar a animacao exige gravar em `/system/media/bootanimation.zip` ou `/oem/media/` (remount rw / flash).
Isso e vetado na fase OFFLINE (CLAUDE.md, regra 2). Nada aqui e instalado em lugar nenhum.
Estado: **nao verificado** na central (local real do arquivo e se a ROM NWD usa a bootanimation padrao do Android).
