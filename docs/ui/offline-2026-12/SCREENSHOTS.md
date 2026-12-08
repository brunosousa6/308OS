# Capturas antes/depois (AVD, SIMULADO)

- **Origem:** AVD `os308_t3_71` (`emulator-5554`), API 25, 1024x600@160, com APK Eval `-Pemu` só de laboratório.
- **APK:** antes, sha `812f4087260385e5…` (`3ee5c86`); depois, sha `524876f7cd90ef31…` (`680a8ba`, árvore de UI = `a67eea4`).
- **Arquivos:** os PNGs e o JSON da sonda ficam fora do Git, em `diagnostics/ui_offline/{before,after}/<caso>.png`, com `manifest.json` em cada pasta.
- **Dados:** todos sintéticos, fixtures do Eval com selo SIMULADO. Nenhuma captura é do carro.
- **Sonda:** a coluna conta, nesta ordem, clicáveis <48dp / texto cortado / fora da tela / clicáveis sem rótulo.

| Caso | Sonda antes | Sonda depois | PNG antes (sha256) | PNG depois (sha256) |
|---|---|---|---|---|
| UI-01 | 0/1/0/6 | 0/0/0/0 | `7b71714020dbefb3` | `a1013fd1ca859822` |
| UI-02 | 0/1/0/6 | 0/0/0/0 | `84ae080219226def` | `6e04939e6f47a50d` |
| UI-03 | 0/0/1/3 | 0/0/1/0 | `5e655cf8a18a1052` | `ef64eb6d162bdfe4` |
| UI-04 | 0/0/1/3 | 0/0/1/0 | `e5186dd3c1d25f8f` | `00ea0290f4d8e96f` |
| UI-05 | 0/0/0/3 | 0/0/0/0 | `eef38e2249a37eba` | `78735154c1183f4e` |
| UI-06 | 0/0/0/3 | 0/0/0/0 | `5e1100e065a7997f` | `d5834afb25d34bf3` |
| UI-07 | 0/0/0/3 | 0/0/0/0 | `bc9dd7c5b85804e8` | `0ff5cc7199f73744` |
| UI-08 | 0/0/0/3 | 0/0/0/0 | `cc6770d4386e1e2b` | `13d12d47316f52fa` |
| UI-09 | 0/0/0/3 | 0/0/0/0 | `a4a8053be3a705d5` | `1dde9c36cee8b0f1` |
| UI-10 | 0/0/1/3 | 0/0/1/0 | `f62df386ffea0188` | `48cb365c401ebbe6` |
| UI-11 | 0/0/1/3 | 0/0/1/0 | `ae2955c6a2d8ca89` | `8ecc28d35cb04dd1` |
| UI-12 | 0/0/0/3 | 0/0/0/0 | `3e6ad409242378d7` | `ecafd7fa46cbdb7d` |
| UI-13 | 0/0/0/3 | 0/0/0/0 | `62ee64431f26601b` | `c5184d12d3832ba6` |
| UI-14 | 0/0/0/3 | 0/0/0/0 | `da94442d7035226a` | `fe4db2cf0a5b09b0` |
| UI-15 | 0/0/1/0 | 0/0/1/0 | `1bc1c3ce3c7d6bff` | `d6f5e9e7c85abafc` |
| UI-16 | 0/0/0/3 | 0/0/0/0 | `4436b3ade0cff4dd` | `1f797bddd085798b` |
| UI-17 | 0/0/0/3 | 0/0/0/0 | `3ecadd55cec2853f` | `03f7bcfdcea75ecb` |
| UI-18 | 0/0/0/3 | 0/0/0/0 | `885af971e1192faf` | `b1f68fbee60da488` |
| UI-19 | 0/0/0/3 | 0/0/0/0 | `bc3e418832625f91` | `c7f00b7767b17ee3` |
| UI-20 | 0/2/0/6 | 0/0/0/0 | `581e72e46dc2aa6d` | `a6f3a39eeaa27712` |
| UI-21 | 0/0/1/3 | 0/0/1/0 | `59d770b053d58767` | `de6cdb20d24b8baf` |
| UI-22 | 1/0/0/6 | 0/0/0/0 | `559856e1918f6086` | `d1f3315ae1c0c91a` |
| FE-HOME | 0/1/0/6 | 0/0/0/0 | `6b9770a69173ecc8` | `015d48b3ee9f76ec` |
| FE-HOME-DAY | 0/1/0/6 | 0/0/0/0 | `8901d3f8e29151af` | `518ecf0d5daf3a78` |
| FE-BORDO | 0/0/0/3 | 0/0/0/0 | `c55ccc11d4405bf9` | `bf03850776880057` |
| FE-AA-OFF | 0/0/0/3 | 0/0/0/0 | `1060710e3e2541b6` | `51d3d893c5a29701` |
| FE-MUSIC | 1/0/0/6 | 0/0/0/0 | `7db08c7fa3b5009d` | `c2477c765227c773` |
| FE-RADIO | 0/0/0/3 | 0/0/0/0 | `3a9995ea92715e7a` | `d75aebcccd52286d` |
| FE-RADIO-EDIT | novo | 0/0/0/0 | `—` | `9477f1d0f413122f` |
| FE-APPS | 0/0/0/3 | 0/0/0/0 | `5bca75144323948a` | `acf13408b8f664e3` |
| FE-SETTINGS | 0/0/0/3 | 0/0/0/0 | `1c9ddf86757db643` | `d7cac7863a00ec01` |
| FE-QS | 0/1/0/6 | 0/0/0/0 | `178dc41be29a2464` | `5327dd48fb763c15` |

- **Launcher:** `before/LAUNCHER-HOME.png` é a referência visual validada em campo; o Launcher não tem runner nem fixture.
- **AaSurfaceView:** o "fora da tela = 1" em UI-03/04/10/11/15/21 é a superfície do motor AA (1280×720), maior que a tela por desenho. Proibido mexer.
- **UI-15:** na passada completa a fixture lançou uma exceção transitória; o caso foi reexecutado isoladamente e passou (nota no manifesto).

## Launcher: Home antes e depois
- **Antes:** `before/LAUNCHER-HOME.png` (`3ee5c86`).
- **Depois:** `after2/LAUNCHER-HOME.png`, sha256 `92b09a5406dfed75…`, luma 48,7.
- **Diferenças observadas:**
  - "Minha viagem" sem viagem virou uma StateLine;
  - o subtítulo do AA passou para baixo do título;
  - "Estacionar" ficou com fonte de 13 sp (regra de rótulo com mais de 9 caracteres; menor, ver REGRESSOES).
- **Fora das diferenças:** a hora e a saudação dependem do momento da captura.
- **Sonda:** `after2` (32 casos) com contagens idênticas às de `after`, nenhuma piorou.
