# UI_THEME — tema editável do 308 Shell

Código: `core/ThemeSpec` (formato, validação, padrão, presets), `core/ThemeStore` (persistência + exportar/importar), `core/Palette` (cores derivadas, dia/noite),
`core/BgDrawable` (fundo), `core/BrandPack` (marca local), `widget/CarHero`, `screens/ThemeEditorScreen`. Testes JVM: `ThemeSpecTest`, `ThemeSupportTest`.
O tema padrão é o visual das referências (`assets_local/referencia/`) e está embutido no código; nenhum arquivo externo é necessário.

## Formato `308os.theme/1` (JSON, UTF-8)
```json
{"schema":"308os.theme/1","name":"Padrão",
 "colors":{"bg_top":"#0B1220","bg_bottom":"#04070C","card":"#9E182231","border":"#33FFFFFF","text":"#F2F5FA","text_dim":"#9AA7B8",
           "accent":"#2EA8FF","accent_text":"#FFFFFF","warn":"#FFA21A","ok":"#37D39A","bad":"#FF5A5F","glow":"#2EA8FF","bar":"#CC0A1018"},
 "colors_day":{ "...mesmas 13 chaves..." },
 "shape":{"radius_dp":18,"border_dp":1.0,"glow":0.6,"font_scale":1.0},
 "texts":{"brand":"308 OS","home_title":"Meu 308","car_title":"Computador de bordo","split_title":"Tela dividida","sim_label":"Simulação"},
 "tabs":["home","trip","nav","music","apps"],
 "cards":{"home":["nav","media","auto"],"split":["map","media","car"]},
 "hero_metrics":["speed","range","fuel","coolant"],
 "car":{"closed_box":[0.02,0.02,0.98,0.97],"open_box":[0.02,0.03,0.98,0.98],
        "points":{"driver":[0.68,0.45],"passenger":[0.8,0.45],"rear_left":[0.8,0.5],"rear_right":[0.88,0.4],"trunk":[0.93,0.35],"hood":[0.3,0.4]},
        "sill":{"driver":[0.6,0.8,0.78,0.79]}},
 "logo":{"topbar":true,"boot":true,"about":true,"home":false}}
```
- **Cores:** `#RRGGBB` ou `#AARRGGBB` (ordem ARGB do Android). `colors` = noite, `colors_day` = dia (o modo segue Ajustes → Dia/Noite/Auto).
- **Abas** (ordem = lista; visibilidade = presença): `home trip nav music apps auto eq diag settings`, 1 a 6 itens. `nav` é a tela dividida (aba Mapa).
  **Ajustes é sempre acessível** pela engrenagem fixa da barra superior, mesmo que o tema oculte a aba.
- **Cartões:** Início `nav media auto`; tela dividida `map media car` (ao menos 1 cada). **Métricas do hero:** exatamente 4 de
  `speed range fuel coolant consumption_avg trip battery odometer rpm outside_temp`.
- **Carro:** `points` = ponto do callout por porta, `sill` = linha da soleira, `*_box` = caixa do carro em cada foto; tudo normalizado (0..1) e
  relativo à caixa do carro. Servem para alinhar fotos com enquadramentos diferentes.

### Regras de validação (o parse nunca lança)
Campo ausente ou inválido → padrão **daquele campo** (não do tema inteiro); JSON quebrado, raiz que não é objeto ou `schema` diferente → tema padrão.
Números são limitados (`radius_dp` 6..32, `border_dp` 0..3, `glow` 0..1, `font_scale` 0,85..1,2); listas perdem ids desconhecidos/duplicados;
texto vazio volta ao padrão e é cortado em 40 caracteres. **O tema não consegue:** esvaziar o rótulo de simulação (o chip "Simulação" na barra superior e
o subtítulo continuam), remover os "—" de dado ausente, nem os avisos DESATUALIZADO/SEM DADOS. Um tema salvo corrompido cai no padrão na abertura.

## Editor (Ajustes → Personalizar aparência)
Presets (Padrão, Âmbar, Verde, Grafite), cores com seletor HSV + opacidade (da cor do modo atual), raio/borda/brilho/fonte, textos, ordem e visibilidade das
abas e cartões, métricas do hero, logo por local. A pré-visualização é ao vivo (miniatura); **Aplicar** grava e reconstrói o Shell; **Restaurar padrão** apaga o tema
salvo. **Exportar/Importar** usam `theme.json`:
1. `getExternalFilesDir(null)/theme.json` (`/sdcard/Android/data/br.os308.shell/files/`), que **não exige permissão** desde a API 19 (verificado no emulador).
2. `/sdcard/308os/theme.json` só como cópia extra: sem READ/WRITE_EXTERNAL_STORAGE a escrita falha em silêncio (não declaramos permissão nova; permissões do APK inalteradas).
Importar lê o primeiro arquivo válido (o do app tem prioridade) e só vale após **Aplicar**.

## Pacote de marca local (NÃO versionado: marca registrada)
Derivados gerados localmente em `assets_local/marca/derivados/` (pasta ignorada pelo Git; originais intactos): `carro_home.png` (640x352, Home),
`carro_card.png` (cartões), `logo_leao.png` (leão do topo), `logo_claro.png` (tema noite), `logo_escuro.png` (tema dia), `manifest.json`.
Empacotamento reproduzível e offline: o `app/build.gradle` registra, por variante, uma tarefa que copia `*.png` dessa pasta para `assets/marca/` do APK
**se ela existir** (`-Pnobrand` a ignora, para medir o APK sem assets). Leitura por `AssetManager` (`marca/<arquivo>`), sem caminho Windows em runtime.
Ordem de busca: assets do APK, depois `getExternalFilesDir(null)/marca/` (e `/sdcard/308os/marca/` se legível), depois desenho neutro vetorial (`CarView`) e sem logo.
Decodificação única, em segundo plano, **ARGB_8888** (os PNG têm alfa real; RGB_565 o perderia) com `inSampleSize` (alvo 640x360 foto, 256 logo); bitmaps compartilhados entre telas e após `recreate()`.
Uso com moderação: abertura (`BootOverlay`) e Sobre/Ajustes; no topo só o leão pequeno, **opcional e desligado por padrão** (`logo.topbar=false`);
logo claro no tema noite e escuro no dia. Não distribuir APK com material de marca sem aprovação.
Tamanho do APK debug eval: 955.889 B com assets e 251.639 B sem (`-Pnobrand`); delta 704.250 B.

## Home: foto decorativa e alertas
A foto da Home (`CarHero`) é **só estética**: sem animação de porta, soleira, callout, luz ou sensor. As aberturas aparecem no widget de aberturas da Home
(mini veículo 2D + texto honesto: "Aberturas fechadas" só com dado válido; "sem dados" caso contrário) e no popup global.

## Veículo 2D e popup de aberturas
`VehicleInteractiveView` (vista superior, Canvas/Path, sem 3D/WebView): mesmo renderer em popup/banner (compacto), Carro, Diagnóstico, Estacionamento e Tela dividida.
Porta com pivô na dobradiça e abertura indicativa 45-55 graus (não medida); capô/tampa com animação 2D de escala. Aberturas, luzes e sensores desconhecidos são
tracejados/esmaecidos, nunca "fechado/apagado/livre". `VehicleAlertController` (puro) decide HIDDEN/EXPANDED/COMPACT/DEFERRED; `AlertOverlay` o traduz em Views
dentro do root do Shell (sem SYSTEM_ALERT_WINDOW, sem Activity forçada, sem som). Entrada 230 ms, porta ~360 ms, saída 200 ms. Recolher vira banner persistente (área superior).
Animação de sistema com escala 0 é respeitada pelos animadores nativos.

## Bootanimation (ROM, futuro)
`python tools/gen_bootanimation.py --logo logo.png` gera `bootanimation.zip` local (PNG 8 bits sem entrelaçamento; só stdlib). Instalar na central
exige escrever em `/system`/`/oem`: só pela ROM futura. Não baixe nem versione o logo.

## Mapa honesto
O mapa do Início é decoração. A aba Mapa mostra "Sem rota ativa" e abre o app de navegação por intent pública; **não há** cartão de manobra porque não há fonte real.
