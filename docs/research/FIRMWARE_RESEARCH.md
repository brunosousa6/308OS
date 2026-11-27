# FIRMWARE_RESEARCH — pesquisa de firmware da central T3 K2001 NWD

Data: 2026-11-27 · Estado: **rodada 1 (time-boxed)** · Classificação: ✅ confirmado · 🟡 provável · ⚪ não verificado

## 1. Identidade da plataforma

| Fato | Classe | Evidência |
|---|---|---|
| T3 é o mesmo die do R40 (`sun8iw11p1`, "sun8i-r40" no mainline); V40 também | ✅ | Patch do DTS T3 no kernel: "the T3/R40/V40 using the same sdk and config file in allwinner" ([mail-archive](https://www.mail-archive.com/linux-doc@vger.kernel.org/msg26888.html)); Armbian: "R40 is sun8iw11p1 … also known as T3" ([armbian](https://forum.armbian.com/topic/2169-allwinner-r40-some-already-available-information)) |
| A40i é variante industrial do R40 | 🟡 | Banana Pi BPI-M2U é vendido com "A40i/R40/V40" ([wiki](https://wiki.banana-pi.org/Banana_Pi_BPI-M2U)); não há declaração direta da Allwinner |
| GPU Mali-400 MP2, 4× Cortex-A7 | ✅ | Datasheet T3 V1.6 ([linux-sunxi PDF](https://linux-sunxi.org/images/a/ab/Allwinner_T3_Datasheet_V1.6_cleaned.pdf)) |
| Há DTS de placa T3 no mainline (`sun8i-t3-cqa3t-bv3.dts`) | ✅ | [lxr](https://tomoyo.sourceforge.net/cgi-bin/lxr/source/arch/arm/boot/dts/allwinner/sun8i-t3-cqa3t-bv3.dts); sincronizado no U-Boot em 2022 ([denx](https://lists.denx.de/pipermail/u-boot/2022-April/482685.html)) |
| Decodificador de vídeo R40 suportado pelo Cedrus (V4L2 mainline) | ✅ | Série de J. Skrabec, ago/2020, aplicada por M. Ripard ([infradead](https://lists.infradead.org/pipermail/linux-arm-kernel/2020-August/595944.html)) |

**Consequência:** toda documentação, BSP e kernel do **R40** (Banana Pi M2 Ultra / M2 Berry) é material
de referência válido para o SoC — **mas não para a placa** (PMIC, tela LVDS/RGB, MCU, áudio, rádio, BT
e GPIOs da placa K2001 são específicos e desconhecidos).

## 2. Família K2001

| Fato | Classe | Evidência |
|---|---|---|
| "K2001" é uma placa com variantes de fábrica por sufixo (N, O, Q…) e integrador (NWD, YZG, TL…) | 🟡 | Resultados de busca agregados; thread XDA K2001Q (inacessível ao fetch — HTTP 403) |
| K2001Q usa firmware diferente/"chips diferentes" dos outros T3 P1 | 🟡 | Trecho do post XDA [86286823](https://forum.xda-developers.com/t/android-10-k2001q-t3-head-unit-update.4383535/post-86286823) visto via buscador |
| Existe build NWD mais recente que a nossa: `K2001N_NWD_S217953` (out/2024) | ⚪ | Só um nome de arquivo em agregador; sem download verificado |
| Atualização típica por pendrive FAT32 via "Car settings → System Update", com reset de fábrica | 🟡 | Post XDA K2001Q (via buscador) |
| Firmwares "Android 10/11" anunciados para K2001/T3 são Android real | ⚪ **duvidoso** | Nenhuma evidência de fingerprint/API. A Allwinner nunca publicou SDK Android ≥ 8 para T3 que tenhamos encontrado; build.prop é trivialmente adulterável ([Team-BHP](https://www.team-bhp.com/news/how-identify-fake-android-head-unit-tips-after-purchase)) |

**Sites descartados como fonte:** `edx.ipeindia.org/*` (texto gerado/spam, nomes de arquivo inconsistentes) —
aparecem em quase toda busca por "K2001N firmware". **Nunca baixar de lá.**

## 3. Nossa build (referência)

`K2001N_LTDZ_S212101.20230220.092923` · fingerprint `Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys`
(✅, coletado da central). `NMF27D` é uma tag AOSP 7.1.1 real; patch de segurança 2017-03-05 indica que
o BSP Allwinner congelado de 2017 foi reaproveitado em 2022/2023.

Interpretação de `LTDZ` / `S212101`: ⚪ (hipótese: código do cliente/integrador + número de build/projeto).

## 4. Formato de firmware esperado

| Formato | Classe | Notas |
|---|---|---|
| Imagem **AWIMAGE / IMAGEWTY** (`*.img` PhoenixSuit/PhoenixCard) com partições `.fex` | 🟡 | Padrão Allwinner; ferramenta livre OpenixCard faz unpack/repack ([GitHub](https://github.com/YuzukiTsuru/OpenixCard)); formato documentado ([análise](https://uictorius.github.io/posts/imagewty-firmware-format-structure-and-analysis)) |
| Pacote de atualização por pendrive (update.zip assinado test-keys ou formato NWD) | ⚪ | `ro.recovery.mode=mcu` sugere caminho via MCU — **não verificado** |
| Atualização separada de MCU | 🟡 | Comum em centrais chinesas; **proibido atualizar MCU** nesta fase |

## 5. Recuperação (o que se sabe)

- Allwinner possui **modo FEL** no BootROM (USB `1f3a:efe8`), acessível com `sunxi-fel` / PhoenixSuit ✅
  ([manpage sunxi-fel](https://manpages.ubuntu.com/manpages/plucky/man1/sunxi-fel.1.html)).
- Na central K2001: botão/ponto de teste para FEL, porta USB OTG utilizável e ordem de boot por cartão SD — ⚪ **desconhecidos**.
- Flash bem-sucedido não garante boot (DT/boot0 de outra placa → tela preta) 🟡 ([relato](https://groups.google.com/g/linux-sunxi/c/mDqbf5mjtUg/m/O7WUP85sBgAJ)).
- Conclusão: **o único firmware de recuperação confiável será o backup da própria central** (ver BACKUP_PLAN.md).

## 6. CAN / MCU (pista relevante para o 308)

- Caixas CAN **Raise (RZC)** para PSA listam o 308 2012–2018 (PSA-RZ-15) e 308 2010+ (PSA-RZ-65) 🟡 ([manuals.plus](https://manuals.plus/ae/1005009383986495)).
- Protocolo serial Raise-PSA reverso documentado para unidades MTK: 19200 8N1, quadro `0xFD len data… checksum` (GPL-3.0) 🟡 ([JunsunPSARemote](https://github.com/morcibacsi/JunsunPSARemote)).
  **Não é evidência do que a NWD usa** — na NWD a caixa CAN fala com o **MCU**, e o MCU com o Android por um protocolo próprio ⚪.
  Ver `docs/research/NWD_REVERSE_ENGINEERING.md`.

## 7. Pendências
1. Fotografar a etiqueta da placa/caixa CAN e a tela "Sobre" (versões MCU/MP5) — **físico**.
2. Ler threads XDA/4PDA manualmente em navegador (bloqueiam fetch automatizado).
3. Obter firmware NWD K2001N **do vendedor/NWD** com checksum; comparar fingerprint com a nossa.
4. Extrair `boot`/`env`/`sys_config` da central (NEXT_CONNECTION.md) — o `sys_config.fex` define a placa.
