# Variante EXPERIMENTAL do TCON-LCD do R40 — série de 2026-11-26

NÃO substitui a linha de base (`../../patches/0001` + `0002`). Selecionada só com `TCON_VARIANT=2026-11` no `build_kernel.sh`
(saída em `/root/k2001n/out-tcon-2026-11`). Nunca foi bootada.

| Aqui | Série (Jernej Skrabec, 2026-11-26, base linux-next) | Em v6.12.120 | Relação com a linha de base |
|---|---|---|---|
| `0001` | 01/11 `dt-bindings: display: sun4i-tcon: Add R40 TCON LCD` | aplica limpo | substitui o `0002` da baseline (mesmo assunto) |
| `0002` | 04/11 `drm/sun4i: tcon: Request LVDS reset as shared` | aplica limpo | novo: só importa se dois TCON LCD (LCD0/LCD1) pedirem o mesmo reset LVDS; irrelevante para a K2001N (só LCD0) |
| `0003` | 05/11 `drm/sun4i: tcon-top: Route LCD TCONs to the LCD pins` | **não** aplica (contexto de linux-next); hunk reposicionado à mão (1 linha) | novo: `writel(0, TCON_TOP_TCON_TV_SETUP_REG)` antes do `PORT_SEL`; valor 0 = padrão de reset [inferido], efeito no R40 **não verificado** |
| `0004` | 06/11 `drm/sun4i: tcon: Add support for R40 LCD` | aplica limpo (e sobre o 0002) | substitui o `0001` da baseline: mesmas quirks (`sun8i_r40_lcd_quirks`), mais o callback de PHY LVDS por índice do TCON (LCD1 usa `LVDS_ANA1_REG`); para o LCD0 é equivalente à baseline |

Conclusão (inferida pela leitura dos diffs, sem teste em hardware): para o **TCON LCD0 + LVDS0** da K2001N a variante não muda o
comportamento esperado; o ganho é só de alinhamento com a série em revisão. Recomenda-se manter a baseline até a série entrar no
mainline (a série ainda está em revisão; não foi verificado se foi aceita).

Download: `https://lists.openwall.net/linux-kernel/2026/11/26/{3087,3091,3092,3093,3096}` em 2026-12-05 (HTTP 200), tratados como dado:
só extraídos os diffs e checados com `git apply --check`.
