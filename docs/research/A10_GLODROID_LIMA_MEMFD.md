# A10 — GloDroid, Mesa Lima, gralloc/HWC, memfd/ashmem/ION e U-Boot sunxi (R40 / T3, ARMv7)

- Data da pesquisa: 2026-12-04. Escopo: somente leitura web e leitura de docs já existentes no projeto. Nada foi clonado, baixado ou executado. Nenhum contato com a central.
- Complementa (não repete): `docs/research/A10_MAINLINE_ANDROID.md` e `docs/research/A10_SOURCES_BSP.md`.
- Escopo de conclusão: esta pesquisa **não declara compatibilidade** de Android com a central. Toda decisão de versão, kernel ou port é escalada ao arquiteto.

Legenda: **confirmado** = lido na fonte ou em resultado de busca com trecho citado; **provável** = fonte secundária, agregador ou conhecimento de domínio não conferido na fonte; **não verificado** = sem fonte lida nesta pesquisa.

Nota de método: o ctx_index de `github.com/GloDroid/*` indexou apenas partes das páginas (README e lista de devices parciais). Os resultados de busca web (WebSearch) citados abaixo são agregadores; quando dizem algo que não foi lido na página-fonte, está marcado como provável.

---

## 1. Tabela de componentes reaproveitáveis

| Componente | Fonte | Licença | Compatível R40 / ARM32? | Esforço | Confiança | Link |
|---|---|---|---|---|---|---|
| GloDroid manifest (repo `glodroid_manifest`) | GitHub GloDroid | não verificado (LICENSE não lido) | Não para R40. README lista Orange Pi 3 (H6) e PinePhone/PineTab (A64), todos 64 bits; H3 armv7 (Orange Pi PC/Plus/2E) aparece como "temporary unsupported". R40 não listado. | Alto (port inteiro: device, kernel, HAL) | confirmado (lista); licença não verificada | https://github.com/GloDroid/glodroid_manifest |
| Base Android do GloDroid master | README do manifest (chunk 2) | — | "This version is based on Android 13.0.0 Release 11" (manifest usa android-13.0.0_r11) | — | confirmado | https://raw.githubusercontent.com/GloDroid/glodroid_manifest/master/README.md |
| GloDroid device (`glodroid_device`) | GitHub GloDroid | Apache-2.0 (agregador awesome.ecosyste.ms; não lido na página) | Não listado para R40; configs de devices 64 bits | Médio (usar como modelo de device tree/BoardConfig) | provável (licença); R40 não verificado | https://github.com/GloDroid/glodroid_device |
| Apresentação GloDroid H3 (Orange Pi PC/Plus 2E) | Slideshare (GlobalLogic) | — | Diz que H3 armv7 foi construído com Linaro GCC 7.4.1; `lunch opi_plus2e-userdebug` | Referência de build ARM32 | provável (resumo de busca, não aberto) | https://www.slideshare.net/slideshow/open-source-android-10-on-orange-pi-meth-or-reality/211064400 |
| Anúncio GloDroid Android 10 (2020) | CNX Software | — | Cita Android 10 em RPi4, Orange Pi, PinePhone, PineTab (sem R40) | Histórico | confirmado (texto de notícia; não lido por inteiro) | https://www.cnx-software.com/2020/07/15/glodroid-brings-android-10-os-to-raspberry-pi-4-orange-pi-sbcs-pinephone-and-pinetab/ |
| Mesa Lima (driver GLES, Mali-4xx) | docs.mesa3d.org | MIT (conhecimento de domínio; não lido no repo) | Mali-400 e Mali-450 "Supported"; Mali-470 "Unsupported". Só Utgard. | Baixo no userspace, se o kernel tiver `lima` | confirmado (suporte); licença provável | https://docs.mesa3d.org/drivers/lima.html |
| Driver DRM `lima` (kernel) | `drivers/gpu/drm/lima` (já lido em `docs/firmware/A10_BUILD.md:27` e `K2001N_HARDWARE_MATRIX.md:302`) | GPL-2.0 | Sim para `arm,mali-400`; Mesa doc diz "upstreamed in Linux kernel 5.2" | Baixo | confirmado (Mesa); presença em v6.12 confirmada no projeto, não reconferida aqui | https://docs.mesa3d.org/drivers/lima.html |
| Gralloc baseado em DRM/GEM (minigbm / gbm_gralloc) | não lido | não verificado | não verificado (ARM32 e Mali-400 sem prova) | Médio/alto | não verificado | — |
| drm_hwcomposer (HWC2 sobre DRM) | não lido | não verificado | não verificado | Médio | não verificado | — |
| Referência gralloc com DMA-BUF (Hikey960, `mali_gralloc_ion.cpp`) | source.android.com (dma-buf-heaps) | Apache-2.0 (provável) | Hikey960 é ARM64 e usa ION/libdmabufheap; não serve de prova para ARM32 | Médio | confirmado (existe como referência); ARM32 não verificado | https://source.android.com/docs/core/architecture/kernel/dma-buf-heaps |
| `libdmabufheap` (userspace) | source.android.com | Apache-2.0 (provável) | Tenta heap DMA-BUF e cai para ION se não existir | Baixo a médio | confirmado | https://source.android.com/docs/core/architecture/kernel/dma-buf-heaps |
| memfd em libcutils (`ashmem-dev.cpp`) | AOSP `platform/system/core` | Apache-2.0 (provável) | Caminho memfd existe, mas `sys.use_memfd` default `false` em android10 a android14 | Baixo (propriedade) mas exige ajuste de vendor/sepolicy | confirmado (código lido em A10_MAINLINE_ANDROID §5.2) | https://android.googlesource.com/platform/system/core/+/HEAD/libcutils/ashmem-dev.cpp |
| ashmem (driver) | `drivers/staging/android/ashmem.c` | GPL-2.0 | **Não** em v6.12 (confirmado em A10_MAINLINE §5.4) | Alto (port fora da árvore) | confirmado | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/staging/android/ashmem.c (404) |
| U-Boot sunxi (SPL + U-Boot, `u-boot-sunxi-with-spl.bin`) | docs.u-boot.org | GPL-2.0 (provável; não lido na página) | Página confirma boot por SD em setor 8 KB (`seek=8`, bs=1k) e 128 KB (`seek=128`), e FEL via USB. **R40 não aparece na página lida**; suporte R40 em defconfig (ex.: `bananapi_m2_ultra`) é provável, não verificado | Baixo | confirmado (SD/FEL); R40 não verificado | https://docs.u-boot.org/en/latest/board/allwinner/sunxi.html |
| sunxi-tools (`sunxi-fel`, `fel-sdboot`, `uart0-helloworld-sdboot`) | GitHub linux-sunxi | GPLv2+ (confirmado no README) | FEL independe de SoC específico na descrição; lista de SoCs R40 no README não verificada | Baixo | confirmado (licença e ferramentas); R40 não verificado | https://github.com/linux-sunxi/sunxi-tools |

Observação de licença: nenhum item acima foi conferido por trecho de LICENSE do repositório respectivo. Antes de copiar código de qualquer um deles, o arquiteto deve validar a licença.

---

## 2. Mesa Lima e o nível de GLES no Android

Fatos lidos em https://docs.mesa3d.org/drivers/lima.html:

- Lima "mainly targets OpenGL ES 2.0", com OpenGL 2.1 parcial. OpenGL ES 1.1 também é suportado. **confirmado**.
- "No. The Mali-4xx was designed to implement OpenGL ES 2.0 and OpenGL ES 1.1." Sem GLES 3.x, sem Vulkan, sem OpenCL. **confirmado**.
- FP16 textures só em GLES (`GL_OES_texture_half_float`). Render para FP16 é limitado ao intervalo [0, 1]. **confirmado**.
- Performance: a própria doc diz que depende da aplicação e que Mali-4xx é limitado em banda de memória e CPU. **confirmado**.

Consequências (inferência, classificar como **provável**):

- Qualquer componente do Android que exija GLES 3.x na GPU (HWUI, SurfaceFlinger em caminhos ES3, apps) não é atendido por Lima. A exigência exata do CDD/VINTF para GLES por versão de Android **não verificada** nesta pesquisa.
- Android 10 a 13 com RenderEngine/HWUI em ES 2.0 é plausível, mas **não verificado** nesta pesquisa. Precisa de teste de bancada.
- Não há fonte lida que associe Lima a uma versão específica de Android. Não há como afirmar "Android X funciona com GLES 2.0 apenas".

---

## 3. memfd, ashmem, ION e DMA-BUF heaps

| Ponto | Fato | Fonte | Confiança |
|---|---|---|---|
| ashmem no 6.12 | Ausente. Existe em v5.17, 404 em v6.12 | ver A10_MAINLINE §5.4 | confirmado |
| memfd no libcutils (A10 a A14) | Gate por `sys.use_memfd` (default `false`) | ver A10_MAINLINE §5.2 | confirmado |
| memfd em código atual | Resultado de busca indica que o código mais recente usa memfd para vendor API level 202604+ e checa `/sys/fs/selinux/policy_capabilities/memfd_class` (capacidade SELinux do kernel). Não foi aberto o arquivo. | https://android.googlesource.com/platform/system/core/+/HEAD/libcutils/ashmem-dev.cpp (resumo de busca) | provável |
| Apresentação LPC 2025 sobre ashmem → memfd | Indica que vendor não sobe junto com o Android (Treble) e que memfd pode exigir sepolicy e seccomp atualizadas. Não lido por inteiro. | https://lpc.events/event/19/contributions/2117/attachments/1727/3782/LPC%202025_%20Transitioning%20Android%20from%20ashmem%20to%20memfd.pdf | provável |
| ION no kernel | Ausente em v6.12 (confirmado no projeto: `A10_BUILD.md:29`) | docs/firmware/A10_BUILD.md | confirmado (projeto) |
| ION → DMA-BUF heaps | "In Android 12, GKI 2.0 replaces the ION allocator with DMA-BUF heaps." Página marcada como deprecada, remoção prevista para maio/2026 | https://source.android.com/docs/core/architecture/kernel/dma-buf-heaps | confirmado |
| DMA-BUF heaps no kernel | `drivers/dma-buf/heaps/system_heap.c` existe em v6.12 | A10_MAINLINE §5.5 | confirmado |
| GKI | "aarch64 only" (kernel types). Não há GKI para ARMv7 | A10_MAINLINE §6.1 | confirmado |

Consequência para kernel 6.12 (**provável**):

- Android 12+ usa DMA-BUF heaps, que existem no 6.12. Falta o ajuste de HAL/gralloc para o heap do R40 e o `libdmabufheap` precisa de heap com nome compatível.
- Android 10 depende de ashmem e de ION no caminho padrão. Sem port, o kernel 6.12 não atende esse caminho. O port do ashmem para fora da árvore ou o uso de `sys.use_memfd=true` exige testar vendor/sepolicy, o que não foi feito.

---

## 4. U-Boot e sunxi-tools (boot por SD e FEL)

- U-Boot sunxi: SoCs Allwinner são procurados em setor 16 (8 KB) do SD. H3 e posteriores também olham setor 256 (128 KB). Comando documentado: `dd ... bs=1k seek=8` ou `seek=128`. **confirmado**.
- FEL: se a BROM não encontra boot válido, entra em modo FEL via USB-OTG. Ferramentas: `sunxi-fel`, `fel-sdboot` (binário mágico em SD que força FEL). **confirmado**.
- sunxi-tools: GPLv2+ (README), com `sunxi-fel`, `fel-sdboot` e `uart0-helloworld-sdboot`. **confirmado**.
- R40 no U-Boot sunxi: não encontrado nas páginas lidas. Não afirmar suporte sem `grep` no código-fonte (ex.: `configs/` com `MACH_SUN8I_R40`). **não verificado**.
- Relevância de segurança: FEL e escrita por SD são **ações de bancada** para a fase online, não para a fase offline atual. Qualquer uso contra a central exige autorização do usuário e está fora desta pesquisa.

---

## 5. Android 10 × 11 × 12 × 13 para Mali-400, ARM32, 2 GB

| Item | Android 10 | Android 11 | Android 12 | Android 13 |
|---|---|---|---|---|
| GloDroid com base de release | GloDroid 2020 baseado em Android 10 (notícia 2020; branch exato não verificado) | não verificado | não verificado | master do GloDroid = Android 13 r11 (confirmado) |
| SoC ARMv7 em GloDroid oficial | H3 "temporary unsupported" (confirmado) | não verificado | não verificado | H3 "temporary unsupported" (confirmado); R40 ausente |
| Dependência de ashmem | Alta (caminho padrão) | Alta até checar `sys.use_memfd` (provável) | memfd ainda off por padrão no libcutils (confirmado até android14) | idem |
| Dependência de ION | Alta | Alta (provável) | Substituída por DMA-BUF heaps em GKI 2.0 (confirmado); `libdmabufheap` faz fallback | idem |
| Kernel 6.12 sem port | Não atende (ashmem/ION) | Não atende (provável) | Parcial: DMA-BUF presente; ashmem/memfd exige ajuste | Parcial (mesma base do 12) |
| Kernel GKI oficial para ARM32 | Não | Não | Não (GKI aarch64) | Não (GKI aarch64) |
| Peso de build | AOSP ≈ 400 GB segundo o projeto (memória do projeto, não verificado externamente) | não verificado | não verificado | não verificado |
| Viável para 2 GB | não verificado | não verificado | não verificado | não verificado |
| Confiança geral | baixa | baixa | média-baixa | média-baixa |

Leitura (provável): Android 12 ou 13 reduz a dependência de ION, mas mantém o problema do ashmem/memfd. Android 10 tem as duas dependências. Nenhuma versão tem suporte oficial de Google para ARMv7 + R40. O caminho é port próprio.

Atenção ao disco: o projeto registra que C: tem ~77 GB livres (CLAUDE.md, medição de 2026-11-27). Build AOSP inteiro com ~400 GB não cabe localmente sem disco externo ou build remoto. Isso é restrição do ambiente, não da compatibilidade.

---

## 6. Riscos

1. **Sem baseline de fornecedor para ARMv7 + R40 em Android moderno.** O GloDroid atual é 64 bits em devices ativos. Confiança: confirmado.
2. **Lima sem GLES 3.x.** Pode bloquear apps e HWUI que exigem ES 3.x. Confiança: confirmado (Lima); impacto Android não verificado.
3. **ashmem/ION ausentes no 6.12.** Exige port ou mudança de propriedade e sepolicy. Confiança: confirmado.
4. **Gralloc/HWC ARM32 não verificados.** O caminho minigbm/gbm_gralloc + drm_hwcomposer não foi lido. Confiança: não verificado.
5. **TCON LCD no 6.12.** Já registrado em A10_MAINLINE §1: o caminho LVDS/RGB do R40 só existe na série de 2025 (não mesclada na cópia lida). Impacto direto no painel 1024×600.
6. **Licenças.** GPL (kernel, sunxi-tools, U-Boot) e Apache (AOSP, device) misturadas. Qualquer cópia de código exige validação do arquiteto.
7. **Disco local.** ~77 GB livres contra ~400 GB de AOSP (memória do projeto). Não cabe build local completo.
8. **Confiança geral da pesquisa**: baixa para tudo que depende de Mesa/HWC/gralloc em ARM32 e para o comportamento do Android sobre Lima. Alta apenas para os fatos lidos nas páginas citadas.

---

## 7. Pendências para fechar a pesquisa (sem contato com a central)

1. Ler LICENSE de `GloDroid/glodroid_manifest` e `glodroid_device` e listar branches (android-10, android-11, android-12).
2. Ler a lista completa de devices do README do GloDroid e confirmar que R40 não aparece.
3. Ler `minigbm`/`gbm_gralloc` e `drm_hwcomposer` para ARM32 e Mali-400.
4. Ler a matriz VINTF do Android 10/12/13 (dependência de kernel e de GLES).
5. `grep` de `R40` em `u-boot/configs` (fonte oficial de U-Boot, sem clone completo se possível).
6. Decidir com o arquiteto se a trilha A10 continua em kernel 6.12 ou volta a kernel 4.9/4.19 com ashmem/ION.

---

## 8. Decisões para o arquiteto

- Escolher a versão de Android da trilha A10: Android 13 (base GloDroid atual) ou Android 10 (exige ashmem/ION). Não há evidência para escolher sem teste de bancada.
- Aprovar ou recusar o uso de `sys.use_memfd=true` como estratégia, dado o impacto em vendor sepolicy.
- Definir se a imagem de bancada (U-Boot + kernel 6.12 + initramfs, via SD) será usada para validar tela e toque antes de qualquer Android completo.
- Confirmar que nenhum código deste conjunto será copiado antes de validação de licença.
