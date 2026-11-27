# PERFORMANCE

## Orçamento (Allwinner T3, 4× A7, Mali-400 MP2, 2 GB)
| Métrica | Meta | Medido (emulador API 36 x86_64, 1024×600 mdpi, 2 GB) |
|---|---|---|
| APK | < 200 KB | debug 82 KB · release 40 KB ✅ |
| PSS total do 308 Shell | < 60 MB | 53 MB ✅ |
| Java heap | < 24 MB | 13,7 MB ✅ |
| Atualização da UI | 1 Hz, sem animação contínua | ✅ |
| Arranque frio até a Home | < 1,5 s no T3 | ⚪ medir na central |
| Quadros perdidos ao navegar | < 5 % | ⚪ `dumpsys gfxinfo br.os308.shell` na central |

> Os números do emulador **não** representam o T3 (CPU x86 e GPU SwiftShader). Servem só como referência de memória.

## Decisões de desempenho
- Sem AndroidX, sem Compose, sem WebView: Views nativas criadas em código.
- Ícones desenhados em `Canvas` (nenhum bitmap carregado), gráficos redesenhados só quando o valor muda.
- Ícones do menu de apps carregados em thread separada.
- Telas construídas sob demanda e reaproveitadas; telas invisíveis não recebem dados.
- Pendência: o `MusicCard` recria o ícone play/pause a cada segundo. Trocar por cache quando houver profiling na central.

## Medições a fazer na central
`dumpsys meminfo`, `dumpsys gfxinfo`, `top -m 10`, temperatura (`/sys/class/thermal`), tempo de boot até HOME (`logcat -b events | grep boot_progress`).
