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
Pasta `getExternalFilesDir(null)/marca/` (e `/sdcard/308os/marca/` se legível). Arquivos: `logo.png`, `carro_fechado.png`,
`carro_porta_aberta_{motorista,passageiro,traseira_esq,traseira_dir,porta_malas,capo}.png` e a sequência opcional `porta_motorista_00..NN.png` (até 24 quadros).
Sem arquivos: desenho vetorial neutro (`CarView`) e nenhum logo. Para testar no emulador:
`adb -s emulator-NNNN push carro_fechado.png /sdcard/Android/data/br.os308.shell/files/marca/` (crie a pasta antes) e reabra o app.
Memória: decodificação única, em segundo plano, `inSampleSize` para 640x360, fotos em RGB_565, bitmaps compartilhados entre telas e após `recreate()`.
Medido com 2 fotos + logo: 2,2 MB (`BrandPack.bytes()`, mostrado no editor). Na API 25 esses bitmaps ficam no heap Java; no emulador API 36 ficam no heap nativo.
Nada disso vai para o Git nem para o APK (`assets_local/` é ignorado).

## Animação de porta
Sinal de porta → `CarHero`: crossfade ~400 ms fechado/aberto (ou a sequência de quadros, se existir), soleira laranja pulsando (intensidade = `glow`),
callout com fade e linha até o ponto do tema. Sem foto da porta aberta, só callout e soleira. **Porta desconhecida (null) nunca vira "fechada":** o hero mostra
"Portas: sem dados". Respeita "Escala de duração de animação = 0" do sistema (sem animar). Os animadores param em `onHide`/`onDetachedFromWindow`.
O twin (`short_trip`) abre a porta do motorista entre 1 s e 7 s, com o carro parado, para exercitar isso.

## Bootanimation (ROM, futuro)
`python tools/gen_bootanimation.py --logo logo.png` gera `bootanimation.zip` local (PNG 8 bits sem entrelaçamento; só stdlib). Instalar na central
exige escrever em `/system`/`/oem`: só pela ROM futura. Não baixe nem versione o logo.

## Mapa honesto
O mapa do Início é decoração. A aba Mapa mostra "Sem rota ativa" e abre o app de navegação por intent pública; **não há** cartão de manobra porque não há fonte real.
