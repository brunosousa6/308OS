# Frente UI-V2 — Cockpit V2 aprovado (sem redesenhar o briefing)

**A fonte normativa é a especificação ORIGINAL, preservada palavra por palavra em** `FONTES_ORIGINAIS/308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md` (**SHA-256:** `2aa3e560932b6635247d914a42cd13fa056c8954d946b1739194e137b59f4204`). Ler aquela especificação para todos os detalhes de tipografia, assets, screenshots e critérios de aceite. Este documento integra a UI com a nova ROM/CAN e define a ordem de implementação — **não substitui nem reduz o escopo original**.

## 1. O que é Cockpit V2, precisamente

- **NÃO é** a tela clara atual com letras/cores apenas alteradas. A rodada visual de 08/12 melhorou alinhamentos, mas não mudou substantivamente a hierarquia. O novo preset deve ter composição visivelmente diferente em screenshot do APP REAL.
- **Tema grafite-azulado noturno**: fundo `#08111B` / `#0A1522`, superfícies `#132638`/`#152639`, borda `#2B4055`, texto `#E9F1F8`, secundário `#90A8BA`, azul `#2B9EE8`/`#47B8FF`, sucesso `#2ED6A1`, alerta `#FFA21A`. Também modo dia de contraste ≥4,5:1 para texto comum.
- **Home com Peugeot real à esquerda** (~55–57%): nome/modelo, foto 3/4, velocidade e autonomia, três métricas no rodapé (consumo, arrefecimento, viagem) com fonte/idade explícitas; carro como protagonista.
- **Coluna direita** (~43–45%): Navegação (~33% altura); Mídia (~39%); Android Auto (~23–27%), todos usando sessões reais; sem fictícios.
- **Topo compacto**: leão Peugeot quando imagem local legítima existir, título 308 OS, hora real, temperatura quando válida, notificação e ajustes. **Dock** 5 destinos: **Início | Carro | Navegação | Mídia | Apps**. Manter lógica e personalizações existentes compatíveis; modo Clássico recuperável.
- **Java Android View programático, API25, 1024×600 mdpi landscape, 2 GB RAM**. Evitar Compose/WebView/React, blur, animação perpétua, novos frameworks pesados; mínimo 48dp toque, 56–64dp preferível. Header 56–62px, dock 66–72px, margem ~14px, gaps 10–14px, cantos 12–16px, ajustáveis por espaço real e font scale.

## 2. Inventário e reuso obrigatório

- `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java`
- `MainActivity.java`; `core/{Ui,UiTokens,Palette,ThemeSpec,ThemeStore,BrandPack}.java`
- `widget/{CarHero,PhotoCarView,MusicCard,AaHomeCard,Icon,SegmentBar,StateLine}.java`
- `docs/ui/offline-2026-12/{RESULTADOS,DECISOES_UI,REGRESSOES,SCREENSHOTS}.md`
- `vehicle/BoardModel`, `VehicleApi`, `MediaHub`, `ProjectionHub`, `Nwd*` apenas **consumo de API existente**, sem duplicar processos.

`BrandPack` já aceita `carro_home.png`, `carro_card.png`, `carro_3q.png`, `logo_leao.png`, `logo_claro.png`, `logo_escuro.png` de `assets_local/marca/` ou armazenamento externo. `PhotoCarView` tem coordenadas/lógica específica do carro em imagem 1027×666: **não alterar geometria para encaixar foto diferente**. Se falta asset, usar fallback honesto e registrar `ASSET_PENDENTE`, sem bloquear outros componentes. Sem versionar fotos/brands proprietárias.

Android Auto: usar **ícone verdadeiro de launcher** (quando permitido pela marca / app instalado), NÃO A genérico, triângulo improvisado nem wordmark como ícone. Oficial: https://partnermarketinghub.withgoogle.com/brands/android-auto/visual-identity/visual-identity/ . Sem asset legal/autenticado: registrar pendência, não inventar. Para ícones genéricos reusar `widget/Icon.java`; alternativa mínima Lucide ISC convertida para VectorDrawable com atribuição.

## 3. Sequência operacional UI-01 a UI-07

**UI-01 — Baseline fotográfico e especificação:** AVD API25 1024×600 (`Eval`) e tema atual, criar `docs/ui/cockpit-v2/SPEC.md` resumindo apenas decisões de implementação, tokens e fluxo. Capturar **ANTES** do app compilado via `adb screencap`; registrar SHA, layout, textos, fontScale, estado SIMULADO e qual asset está disponível. Não usar HTML como prova.

**UI-02 — Preset Cockpit V2 (configurável):** adicionar tema `COCKPIT_V2` em `ThemeSpec`/`ThemeStore` sem apagar Clássico, sem perder preferências; day/night; persistência e retorno com um clique. Garantir que `ThemeSpec.tabs` e outros payloads existentes preservem round-trip.

**UI-03 — Home e Dock:** implementar a composição 55/45 real; Hero com Peugeot foto 3/4 sem deformação, campos nome/origem/idade; coluna de navegação/mídia/AA com controles funcionais; dock 5 destinos, foco e retorno consistentes. **Critério principal:** screenshot V2 deve ser obviamente diferente da tela atual da central, não uma mudança cosmética.

**UI-04 — CAMADA DE DADOS, sem ficção:** todos os cartões recebem `Reading`/fonte; `CAN/OEM`, `OBD`, `ESTIMADO`, `SEM DADO`, `STALE`, `SIMULADO`. Nível do tanque e etanol **só** aparecem como medidos com a evidência aprovada. Novo CTA `Atualizar Info Car` pode chamar `TripQuery` quando usuário habilitou o piloto; sem permissão/sem RX explica por que não funciona. Não mentir que Trip A/B é atualizado instantaneamente se 0x34 vem por mudança.

**UI-05 — Páginas auxiliares por ordem:** (a) Carro: cockpit técnico, Trip A/B, nível e mistura com origem; (b) Mídia/Rádio: componentes existentes e controle real, sem duplicar fontes; (c) Ajustes: perfil CAN leitura, flags de diagnóstico, segurança, tema Clássico; (d) Apps. Não redesenhar tudo simultaneamente; finalizar Home/Dock antes.

**UI-06 — Qualidade visual real:** Capturar ANTES/DEPOIS, modo noturno/diurno, AA conectado/desconectado, simulação explícita de dados/sem dados, fonte grande e longa, zoom 100%. Produzir `before.png`, `after-night.png`, `after-day.png`, `side-by-side.png` via ADB screenshot de app executável, não imagem tratada para fingir implementação. Verificar cortes, alvos <48dp, contraste, ritmo de redraw, FPS/CPU/RAM, foco e clique real.

**UI-07 — Regressões:** Home, Clássico, back, apps, tela telefone, mídia, Android Auto, overlays, câmera de ré (apenas em teste de campo), notificações, escala de fontes, múltiplos perfis, prefs, 1024×600, arquivo marca ausente; sem alterar motor `:aaengine`, DSP nativo, kernel, drives CAN/MCU como efeito colateral do redesign.

## 4. Gates exclusivos de UI

- **V01 Visual transformou de fato:** revisão humana de screenshots app real, composição 55/45, carro como protagonista, dock correto, paleta e estados reais. Teste de geometria sem evidência visual não aprova.
- **V02 Legibilidade:** textos comuns contraste >=4,5:1, alvos de toque >=48dp, sem texto truncado em 1024×600. Se um ajuste quebra clareza, reprova.
- **V03 Dados honestos:** dados falsos/simulados marcados, ausências como `—`, tanque e etanol não informados como medidos, AA sem status inventado.
- **V04 Clássico:** trocar V2→Clássico→V2 sem perda de configuração/viagens/atalhos.
- **V05 Branding:** arquivos reais identificados e com direito de uso, ou `ASSET_PENDENTE`; pendência explícita impede `BRANDING_100%` mas não compilar o resto.

**Entrega:** `docs/ui/cockpit-v2/{SPEC,RESULTADOS,REGRESSOES,SCREENSHOTS}.md`, screenshot pack com hashes/manifest, e código integrado ao APK vc36 da ROM 0.6.
