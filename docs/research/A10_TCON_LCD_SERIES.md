# Série TCON-LCD do R40 / H616 (Ryan Walklin) — pesquisa de status

Data da pesquisa: 2026-11-30. Agente: research-assistant (Haiku). Fase offline: nenhum patch aplicado, nenhum arquivo de `rom/` tocado.
Classificação: confirmado = lido no texto da capa/diff ou no código-fonte; provável = inferência; não verificado = não checado.

## 1. Resultado

- A série v2 de Walklin (2025-07-20) é **uma série de H616** ("add LCD timing controller and display engine support", 12 patches). O suporte ao R40 é **um único patch dela** (07/12, "drm/sun4i: tcon: add support for R40", autoria de Jernej Skrabec, assinado por Walklin). Confirmado pela capa.
- **Não mesclada** em v6.17, v6.18, v6.19, v7.0 nem no master consultado em 2026-11-30 (busca por string). Confirmado para essas versões.
- **Não baixada**: sem shell nesta sessão; lore.kernel.org retornou HTTP 403; WebFetch negado pelo hook. Pasta preparada com README (sem arquivos): `C:\308OS\firmware\downloaded\patches\r40-tcon-lcd\README.txt`.
- v3 ou posterior: não encontrada nas buscas (não exaustivo).

## 2. Fontes

| # | URL | Data | Uso | Classificação |
|---|---|---|---|---|
| F1 | https://lists.infradead.org/pipermail/linux-arm-kernel/2025-July/1046491.html | 2025-07-20 | Capa da v2 (00/12): autores, lista de 12 patches, diffstat | confirmado |
| F2 | https://lists.infradead.org/pipermail/linux-arm-kernel/2025-July/1046498.html | 2025-07-20 | Patch 07/12 com o diff completo | confirmado |
| F3 | https://lists.infradead.org/pipermail/linux-arm-kernel/2025-February/1001400.html | 2025-02-16 | Capa da v1 (0/8) | confirmado (URL em busca) |
| F4 | https://lists.freedesktop.org/archives/dri-devel/2025-May/504793.html | 2025-05 | "[PATCH V9 19/24] drm/sun4i: tcon: Add support for R40 LCD" (Chris Morgan, série de 24, outra série) | confirmado (título) |
| F5 | https://raw.githubusercontent.com/torvalds/linux/v6.12/arch/arm/boot/dts/allwinner/sun8i-r40.dtsi | — | estado do dtsi no 6.12 | confirmado |
| F6 | https://raw.githubusercontent.com/torvalds/linux/v6.12/drivers/gpu/drm/sun4i/sun4i_tcon.c | — | estado do driver no 6.12 | confirmado |
| F7 | https://raw.githubusercontent.com/torvalds/linux/{v6.17,v6.18,v6.19,v7.0,master}/drivers/gpu/drm/sun4i/sun4i_tcon.c | — | ausência do quirk de LCD do R40 | confirmado (busca por string) |
| F8 | https://raw.githubusercontent.com/torvalds/linux/master/arch/arm/boot/dts/allwinner/sun8i-r40.dtsi | — | ausência de nó `tcon-lcd` no R40 | confirmado (busca por string) |

Descartados: espelhos e agregadores sem origem clara (mail-archive, lkml.iu.edu) não foram usados como fonte.

**Correção ao doc `A10_MAINLINE_ANDROID.md` (itens 1.4/1.5):** o patch do R40 na v2 é de **Jernej Skrabec** (capa e diff), não de Walklin. Walklin é autor dos demais 10 patches. A série de fev/2025 (v1, 8 patches) tinha o R40 como 4/8.

## 3. O que a v2 cobre (confirmado pela capa F1 e diffstat)

Diffstat: 10 arquivos, +319/-9. Arquivos tocados:
- `drivers/gpu/drm/sun4i/sun4i_tcon.c` (+9, patch 07/12) e `sun4i_drv.c` (+1, compatible do display engine H616).
- `include/dt-bindings/clock/sun8i-tcon-top.h` (+2, clock defines TCON_TOP_LCD; patch 01/12).
- Bindings: `allwinner,sun8i-r40-tcon-top.yaml` (+13/-…), `allwinner,sun4i-a10-tcon.yaml` (+10), `allwinner,sun50i-a64-de2.yaml`, `allwinner,sun4i-a10-display-engine.yaml`, `allwinner,sun4i-a10-system-control.yaml`.
- DTS: `arch/arm64/boot/dts/allwinner/sun50i-h616.dtsi` (+225) e `sun50i-h700-anbernic-rg35xx-2024.dts` (+56).

**Nenhum arquivo em `arch/arm/` é tocado.** Logo, a série **não traz** nó `tcon_lcd0` nem pinmux LVDS para o `sun8i-r40.dtsi` (confirmado pelo diffstat). A ausência de nó `tcon-lcd` no dtsi do master (F8) é consistente com isso.

Patch 07/12 (confirmado, F2), o quirk do R40:
```
static const struct sun4i_tcon_quirks sun8i_r40_lcd_quirks = {
	.supports_lvds		= true,
	.has_channel_0		= true,
	.set_mux		= sun8i_r40_tcon_tv_set_mux,
	.dclk_min_div		= 1,
	.setup_lvds_phy		= sun6i_tcon_setup_lvds_phy,
};
{ .compatible = "allwinner,sun8i-r40-tcon-lcd", .data = &sun8i_r40_lcd_quirks },
```
A mensagem do commit diz que o TCON é compatível com o do R40 e cobre H616/H618/H700/T507 (H700 e T507 expõem LVDS/RGB). Ou seja, a compatible `allwinner,sun8i-r40-tcon-lcd` é de fato adicionada pelo patch.

Itens da capa (lista de 12, confirmado pela capa e pelos links de "próxima/anterior"):
- 01/12 dt-bindings: allwinner: Add TCON_TOP_LCD clock defines (Walklin)
- 04/12 dt-bindings: display: sun4i: Add compatible strings for H616 TCON TOP (Walklin)
- 06/12 dt-bindings: sram: sunxi-sram: Add H616 SRAM C compatible (Walklin)
- 07/12 drm/sun4i: tcon: add support for R40 (Skrabec)
- 08/12 drm: sun4i: add compatible for h616 display engine (Walklin)
- 10/12 arm64: dts: allwinner: h616: Add LCD timing controller nodes (Walklin)
- demais (Chris Morgan: bus DE33 binding; Walklin: compat DE, compat R40/H616 tcon, nós DE/bus/mixer H616, pinos RGB/LVDS H616, RG35XX): listados na capa.

**Backlight:** a capa diz que o backlight por GPIO foi removido "em favor de esperar PWM adequado". A série **não tem PWM do R40**.

## 4. Estado no mainline (verificado)

- v6.12 (F5, F6): `tcon_top` com `tcon_tv0`/`tcon_tv1` (`allwinner,sun8i-r40-tcon-tv`). Endpoints `tcon_top_mixer{0,1}_out_tcon_lcd{0,1}` existem no TCON-TOP (linhas ~112-120). **Não há nó `tcon-lcd` no R40.**
- v6.12: `sun6i_tcon_setup_lvds_phy`, `sun8i_r40_tcon_tv_set_mux`, `supports_lvds`, `dclk_min_div` e `has_channel_0` **existem** (confirmado). Todos os campos do quirk do 07/12 já existem no 6.12.
- v6.17, v6.18, v6.19, v7.0 e master (F7): tabela de compatibles sem `sun8i-r40-tcon-lcd` nem `sun8i_r40_lcd_quirks`. Só há `sun20i-d1-tcon-lcd` (`sun20i_d1_lcd_quirks`, sem `supports_lvds`).
- **Conclusão: não mesclada até o master consultado em 2026-11-30.** Não há versão mainline com a série. Data exata do cache do master não conferida.

## 5. Dependências

Confirmado pela capa/diff:
1. A própria série H616 (12 patches): o 07/12 depende dos bindings de compatible do 04/12 e do header de clock do 01/12 para o caso H616 — **provável** para o caso R40 (o quirk é adicionado sem depender do H616, mas o mesmo patch toca `sun4i_drv.c`).
2. Série DE33 (Walklin, `20250216085432.6373-2-ryan@testtoast.com`), citada na capa. Conteúdo não lido.
3. Patch de reset do Chris Morgan citado como WIP na v2 (resumo de busca; não verificado no texto).

Provável/não verificado:
4. PWM do R40 para backlight: **não** está na série; depende de trabalho separado.
5. Refactor do DE33 (out/2025, citado em resumo de busca): não verificado.

## 6. Estimativa para v6.12 (não aplicado)

- **Provável:** o 07/12 aplica sobre v6.12 com pequeno offset em `sun4i_tcon.c`, pois a tabela de quirks do R40 e os campos usados existem no 6.12 (confirmado). O contexto do patch é a tabela de compatibles, que no 6.12 tem o mesmo formato.
- **Provável:** o `sun4i_drv.c` (+1) e o header `sun8i-tcon-top.h` (+2) podem ter conflito de contexto; o header é incluído pelo `sun8i-r40.dtsi` do 6.12 (linha 1), então os defines novos não quebram nada.
- **Trabalho próprio (confirmado pela ausência no diffstat):** nó `tcon_lcd0` no `sun8i-r40.dtsi`, painel LVDS/RGB da K2001N, pinmux LVDS do R40 e PWM do R40.
- **Não verificado:** se o R40 precisa de reset `lvds` (a capa v2 cita correção de nome de reset após revisão do Skrabec); o driver já faz reset opcional.

## 7. Pendências

- Mbox: obter `t.mbox.gz` ou usar `b4 am` pelo Message-ID. O Message-ID provável da capa é `20250720085047.5340-1-ryan@testtoast.com` (derivado do link de resposta da página F1, não do cabeçalho; confirmar no lore). Download bloqueado nesta sessão.
- Confirmar se existe v3+ no lore ou patchwork.
- Decisão para o arquiteto: o suporte ao R40 é um patch de 9 linhas dentro de uma série H616; o port para a K2001N é trabalho próprio (ADR). Compatibilidade de hardware (LVDS vs RGB na K2001N) depende de `K2001N_HARDWARE_MATRIX.md` e do firmware-engineer; não declarar compatibilidade.

## Adendo 2026-12-05 (Frente C3.2): série de 2026-11-26 baixada e avaliada

A série mais nova do Jernej Skrabec ("[PATCH 00/11] drm/sun4i: Add H616 display pipeline support", 2026-11-26) foi baixada de `lists.openwall.net/linux-kernel/2026/11/26/{3087,3091,3092,3093,3096}` e comparada com `rom/a10/kernel/patches/0001`/`0002`. Os patches 01, 04 e 06 aplicam limpos em v6.12.120; o 05 exige reposicionar 1 linha. Para o TCON LCD0 da K2001N a série é equivalente à baseline [inferido]; ficou como **variante experimental separada** (`rom/a10/kernel/patches-experimental/tcon-2026-11/`), compilada, nunca bootada. Detalhes em `docs/firmware/A10_BUILD.md` §11.
