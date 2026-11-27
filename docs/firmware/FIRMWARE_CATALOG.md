# FIRMWARE_CATALOG — firmwares candidatos

Data: 2026-11-27. **Nenhum arquivo foi baixado** nesta fase: o disco tem pouco espaço livre e os binários
vêm de fontes não confiáveis. Uma entrada só passa a "candidato" com URL de origem verificada,
checksum, fingerprint e evidência de funcionamento em placa **K2001N NWD**.

Status: `REFERÊNCIA` (só documental) · `NÃO VERIFICADO` · `INCOMPATÍVEL` · `REJEITADO` · `CANDIDATO` · `VALIDADO`

| # | Firmware | URL original | Fabricante | Modelo | Data | Android anunciado | Android/API real | CPU | Placa | MCU | Resolução | Formato | Evidência de funcionamento | Riscos | Checksum | Confiança | Status |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| F0 | `K2001N_LTDZ_S212101.20230220.092923` (**instalado**) | — (na central) | NWD | t3-k2001-nwd | 2023-02-20 | 7.1.1 | ✅ 7.1.1 / API 25 / NMF27D | T3 | ✅ nossa | ✅ nossa | 1024×600 | desconhecido | ✅ em uso | perda se não houver backup | a coletar | Alta | **REFERÊNCIA** — base da estratégia A |
| F1 | `K2001N_NWD_S217953` | agregador (não confiável) | NWD (presumido) | K2001N | 2024-10 | ? | ⚪ | T3 (presumido) | ⚪ | ⚪ | ⚪ | ⚪ | nenhuma | brick, MCU errado | n/d | Baixa | **NÃO VERIFICADO** |
| F2 | Firmwares "K2001Q Android 10" | [XDA 4383535](https://forum.xda-developers.com/t/android-10-k2001q-t3-head-unit-update.4383535/) (403 ao fetch) | ? | K2001Q | ~2021 | 10 | ⚪ (provável 7.1/8.1 com build.prop alterado) | T3 | ❌ outra variante ("chips diferentes") | ⚪ | ⚪ | pendrive | relatos em fórum | placa diferente | n/d | Baixa | **INCOMPATÍVEL (presumido)** |
| F3 | Páginas "K2001n firmware update Android 10/11" | `edx.ipeindia.org/*` | — | — | — | 10/11 | — | — | — | — | — | — | nenhuma | spam/malware | — | Nula | **REJEITADO** |
| F4 | Banana Pi M2U Android 6.0.1 / 7.1.2 (R40) | [wiki BPI-M2U](https://wiki.banana-pi.org/Banana_Pi_BPI-M2U) | Sinovoip | BPI-M2U | 2017–2018 | 6.0.1 / 7.1.2 | 🟡 | R40 (= T3) | ❌ SBC | ❌ sem MCU | HDMI | PhoenixSuit `.img` | oficial p/ BPI | não boota na K2001 | site BPI | Média | **REFERÊNCIA** — fonte de BSP/kernel 3.10 R40 |
| F5 | GloDroid (AOSP + mainline) | [glodroid_manifest](https://github.com/glodroid/glodroid_manifest) | comunidade | — | 2020+ | 10+ | — | sunxi (A64/H3…); **R40 não listado** | ❌ | ❌ | — | SD | n/a p/ R40 | porte inteiro | — | Média | **REFERÊNCIA** — modelo p/ estratégia C |

## Regras de entrada
1. Mesmo SoC **não** implica compatibilidade (placa, PMIC, tela, MCU e áudio variam).
2. Versão "anunciada" só vale com `ro.build.version.sdk`, fingerprint e `uname -r` coerentes
   (ex.: um "Android 10" com kernel 3.10 e SDK 25 é 7.1 adulterado).
3. Checksum SHA-256 calculado localmente e registrado pelo Firmware Explorer do toolkit.
