# PROMPT DE EXECUÇÃO — 308 OS COCKPIT V2 (OFFLINE)

Você é o **Claude Code, arquiteto e gestor técnico** do projeto `brunosousa6/308OS`.

## OBJETIVO E CORREÇÃO DE ROTA

Implementar no aplicativo Android nativo **uma reprodução visual o mais próxima possível do conceito Cockpit V2 aprovado pelo usuário**. A rodada anterior acertou na infraestrutura, acessibilidade e testes, mas **não produziu um redesign perceptível**. Nesta rodada, não basta renomear tokens, reduzir margens ou declarar PASS em um teste de geometria. A transformação deve ser evidente em capturas da aplicação real no AVD.

O conceito aprovado é um **cockpit automotivo Peugeot 308**, tema noturno grafite-azulado, veículo real em destaque à esquerda (55–57% da largura), coluna de navegação/mídia/Android Auto à direita (43–45%), barra superior compacta e dock inferior com cinco destinos: **Início | Carro | Navegação | Mídia | Apps**. Visual limpo, sofisticado, discreto, sem efeito neon excessivo. A aparência deve seguir essa referência, mas utilizando **a foto real do Peugeot 308 T7 2015**, o **emblema real do leão da Peugeot** e o **ícone real do Android Auto** (não um “A” genérico). O protótipo mostrado pelo usuário anteriormente tinha um carro vetorial em vista superior; a foto real 3/4 do veículo tem preferência sobre a silhueta, por solicitação expressa. Não há arquivo de screenshot desse protótipo neste repositório: esta especificação escrita é a referência funcional até que um PNG de referência seja fornecido.

## LEITURA DO CÓDIGO EXISTENTE — REUTILIZAR, NÃO RECRIAR

- `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java`
- `android/app/src/main/java/br/os308/shell/MainActivity.java`
- `android/app/src/main/java/br/os308/shell/core/{Ui,UiTokens,Palette,ThemeSpec,ThemeStore,BrandPack}.java`
- `android/app/src/main/java/br/os308/shell/widget/{CarHero,PhotoCarView,MusicCard,AaHomeCard,Icon,SegmentBar,StateLine}.java`
- `docs/ui/offline-2026-12/{RESULTADOS,DECISOES_UI,REGRESSOES,SCREENSHOTS}.md`
- `CLAUDE.md`, `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md`

**BrandPack JÁ EXISTE E DEVE SER REAPROVEITADO.** Aceita `carro_home.png`, `carro_card.png`, `carro_3q.png`, `logo_leao.png`, `logo_claro.png`, `logo_escuro.png` via `assets_local/marca/` (quando build autorizar) ou diretórios locais externos `getExternalFilesDir()/marca` e `/sdcard/308os/marca`. `assets_local/` está no `.gitignore` por conter marcas e fotografias. `PhotoCarView` aceita a foto real 3/4 e usa geometria específica de referência (1027×666) para portas e luzes; **não altere recorte, coordenadas, espelhamento, proporções ou a lógica de animação** para encaixar uma nova foto. Primeiro verifique quais imagens locais existem; reutilize-as. Se faltarem, crie a área visual para os recursos com fallback honesto e registre explicitamente `ASSET_PENDENTE`, sem falsificar o logo e sem impedir a implementação do restante. Não baixe fotos de anúncios/marketplaces sem licença para uso.

## REQUISITOS DE MARCA E ICONOGRAFIA

1. **Peugeot:** usar `BrandPack.get().lion()` no cabeçalho, ou `BrandPack.get().logo(night)` no local apropriado; foto real compatível com o Peugeot 308 T7/T71 2015, preferencialmente o arquivo local `carro_3q.png`. O texto `308 OS` é a identificação do projeto, mas **não substitui o leão real** quando disponível. Reusar o carregamento assíncrono e o cache de imagens; nada de carregamento pela internet em tempo de execução.
2. **Android Auto:** usar o ícone original de *Android Auto app launcher*, para contexto de UI; não usar letra “A”, triângulo inventado, cabeça do Android, logo Google ou wordmark antigo. Origem oficial para revisão de marca e download: https://partnermarketinghub.withgoogle.com/brands/android-auto/visual-identity/visual-identity/ . As diretrizes distinguem o ícone de launcher e o wordmark; **não usar wordmark como ícone nem o ícone em marketing**. Assets sujeitos à autorização/diretrizes de marca; manter o arquivo autenticado, origem/licença documentadas e fora do Git público se houver restrição. Se for viável obter o ícone do `PackageManager` de um aplicativo instalado que realmente forneça essa identidade, permitir esse caminho, com fallback seguro. O 308OS pode ter motor AA embutido sem app Android Auto local — não presumir que `PackageManager` retornará o ícone. Não fazer download automático de arquivos de origem duvidosa. A operação do botão deve continuar `host.show("auto")`/estratégia existente, sem alterar o motor.
3. **Ícones genéricos:** primeiro reusar `widget/Icon.java`. Se necessário, importar um conjunto MINÚSCULO (5–10) de SVG do Lucide (ISC): https://github.com/lucide-icons/lucide ; converter em VectorDrawable XML compatível com API25, sem runtime JS, CSS, React, fonte de ícones ou dependências pesadas. Lucide **não contém logotipos de marcas**. Registrar atribuição/aviso de licença.

## DESIGN SYSTEM VISUAL — OBJETIVO CONCRETO

**Tela-alvo:** Android 7.1.1 / API25; 1024×600 pixels em mdpi; orientação landscape. O aplicativo usa Android Views criadas em Java, sem Compose, sem WebView/React e com memória limitada (Allwinner T3 / 2GB).

**Dimensões de referência em 1024×600** (validar espaço real disponível sem status/navigation bars): margem externa 14px; header de aprox. 56–62px; dock de 66–72px; miolo flexível entre eles; gaps de 10–14px; radius de 12–16px; alvo de toque mínimo 48dp (preferencialmente 56–64dp). Ajustar tamanhos de acordo com ocupação real e com escala de fontes; manter os campos legíveis a 600px.

**Cores-base para o preset Cockpit V2, noturno**: background `#08111B` com gradiente discreto até `#0A1522`, topo/superfície `#132638` e cartões `#152639`, borda `#2B4055`, textos `#E9F1F8`, texto secundário `#90A8BA`, realce azul `#2B9EE8`/`#47B8FF`, sucesso `#2ED6A1`, alerta âmbar `#FFA21A`. Não trocar os esquemas existentes: criar preset separável dentro do modelo de temas, com uma versão dia igualmente legível. Testar contraste de texto pequeno >=4,5:1 sempre que possível.

**Tipografia:** usar os tipos Android já disponíveis; números-chave ~34–42sp com boa legibilidade, títulos de seções 17–22sp, etiquetas 11–14sp apenas quando legíveis, escala dinâmica por `ThemeSpec.fontScale`; sem downloads de fontes. Evitar excesso de UPPERCASE, texto espremido e tratamentos diferentes nos atalhos. Evitar animações contínuas, `invalidate()` em idle ou efeitos de blur pesados.

### COMPOSIÇÃO DA HOME — PRECISA SER VISIVELMENTE NOVA

```text
┌──────────────────────────────────────────────────────────────────────────────┐
│ [LEÃO REAL]  308 OS    MEU PEUGEOT         16:42     [temp real/—]  [⚙]       │
├─────────────────────────────────────┬────────────────────────────────────────┤
│ SEU VEÍCULO                         │ NAVEGAÇÃO                              │
│ Peugeot 308 • Active 2015            │ Para onde vamos?                       │
│                                     │ [Casa] [Trabalho] [Abrir mapas]        │
│ [velocidade]  [FOTO REAL CARRO 3/4] │────────────────────────────────────────│
│                 [autonomia]         │ REPRODUZINDO                          │
│                                     │ [arte/ícone] Música atual / Fonte      │
│ Consumo médio | Arrefec. | Viagem   │ [Anterior] [Play/Pause] [Próxima] FM │
│ Fonte/estado real de cada leitura   │────────────────────────────────────────│
│                                     │ [Ícone oficial AA] Android Auto       │
│                                     │ Conectar telefone           [Abrir]  │
├─────────────────────────────────────┴────────────────────────────────────────┤
│ [⌂ Início] [Carro] [Navegação] [Mídia] [Apps]                               │
└──────────────────────────────────────────────────────────────────────────────┘
```

**Esquerda ~55–57% do espaço:** painel principal unificado, com indicação real de veículo, grande foto 3/4 preservando proporções e a lógica já existente de `CarHero`/`PhotoCarView`. A foto fica centralizada e iluminada de forma discreta; colocar velocidade e autonomia como grandes indicadores laterais sobre o espaço livre do palco (nunca sobre elementos essenciais do carro). Na parte de baixo, no máximo três métricas claramente legíveis (consumo, arrefecimento, viagem) com rótulos, unidades e origem/estado sem sobreposição. Quando não há dado real, apresentar `—`/“Sem dado”; não declarar “Sistema ativo”, portas fechadas ou 26ºC sem fonte real. Proteger a provenance CAN / OBD / estimado / stale / simulated. Preservar caminhos para mais dados de bordo e para estado de portas/luzes.

**Direita ~43–45%:** três painéis de alturas proporcionais, evitando cortes: (1) Navegação (~33%): CTA “Para onde vamos?”, Casa, Trabalho, Abrir mapas; shortcuts devem respeitar configurações atuais. (2) Mídia (~39%): capa/ícone em destaque, faixa/artist real, controles prev/play/next grandes, fonte de áudio e acesso ao Rádio sem duplicação enganosa. (3) Android Auto (~23–27%): **ícone verdadeiro**, título, estado real USB/sessão e ação contextual (“Conectar”, “Abrir” ou “Dividir” conforme já suportado). Se desconectado, não sugerir conectado. Estado de erro deve explicar razão. Os pesos são aproximados; teste no AVD, sem texto cortado.

**Topo:** leão real + 308 OS, hora real ao centro, temperatura externa só se dado válido e com estado, notificação/configuração de forma acessível. Não adicionar sol/tempo fictícios. Preserve acesso a notificações e ajustes rápidos, mesmo que agrupados visualmente para economizar espaço.

**Dock:** cinco destinos da referência com labels e ícones padronizados, destaque azul suave para aba ativa, altura e contraste adequados. Preservar a personalização antiga de `ThemeSpec.tabs` e as abas auxiliares Carro/Mídia; novas preferências devem ser compatíveis com arquivos existentes, sem migração destrutiva. Ação `Carro` permanece coerente com rota de bordo existente. No modo clássico, conservar a navegação antiga.

**Páginas adicionais, depois da Home:** aplicar a identidade visual aos painéis de bordo, tela de mídia/rádio e Ajustes, priorizando consistência e sem iniciar redesign secundário até que o **Cockpit V2 Home e Dock estejam visualmente aprovados por capturas comparativas**. A interface Clássica deve ser restaurável sem perda de dados.

## PLANO EXECUTÁVEL — NÃO FICAR SÓ EM DOCUMENTAÇÃO

**FASE 0: recuperar sessão e inventariar recursos (rápida).** Executar procedimentos de `CLAUDE.md` e verificar o SHA atual; `git status` limpo; localizar arquivos BrandPack locais e verificar dimensões/transparência/licenças. Conferir skills já presentes antes de instalar duplicatas. Obter captura *ANTES* da Home no Eval e, se houver procedimento seguro, do Launcher no AVD. Não acessar a central física nem instalar APK nela.

**FASE 1: design e arquitetura (curta).** Escrever um único `docs/ui/cockpit-v2/SPEC.md` com layout acima, tabela de tokens, fluxo de dados e decisão de tema Clássico/V2. Usar skills de design para revisão, não para propor um site novo. Não gastar uma rodada inteira apenas redesenhando mocks.

**FASE 2: implementação real da Home e Dock.** Criar um preset/opção Cockpit V2, preservar o Classic. Reutilizar `BrandPack`, `CarHero` e `MusicCard`/`AaHomeCard` ou adaptar estes componentes, sem duplicar integração. Implementar no Java do app e usar dados de `BoardModel`/`VehicleApi`, `ProjectionHub`, `MediaHub`. Toda mudança relevante deve aparecer na captura do APK Eval (não só em HTML de demonstração). Evitar nova dependência Maven salvo evidência objetiva de necessidade.

**FASE 3: integração de marcas e fotos.** Testar com o pacote real LOCAL disponível. Se ausente, demonstrar fallback com etiqueta explícita `imagem da marca não instalada`, sem fingir que o ícone real foi integrado. Não incluir arquivo de marca/foto proprietário em commit público sem autorização. Fazer checklist por arquivo: fonte, direitos e teste visual. Garantir que o ícone oficial AA não seja o placeholder "A" do protótipo conceitual.

**FASE 4: AVD e comparação obrigatória.** Compilar `Eval` para AVD API25/1024×600. Capturar modo noite e dia e estados AA conectado/desconectado conforme fixtures simuladas. Salvar `before.png`, `after.png`, `side_by_side.png` e manifesto com SHA do commit/APK, dimensões, cenário e origem SIMULADA. Evidência deve vir de `adb screencap` no app compilado ou runner existente, não de HTML isolado ou imagem editada para parecer app. Calcular/registrar métricas de corte, alvos <48dp, contraste, screenshot diff e custo de render. **Se antes/depois forem praticamente iguais, REDESIGN REPROVADO — reabrir a FASE 2.** Declarar explicitamente se faltaram imagem ou logotipo, para evitar falsa conclusão.

**FASE 5: regressões.** Navegação, Back, atualização de hora, troca de tema, retorno ao Clássico, fontes reais vs SIMULADO, atalhos, apps indisponíveis, ajuste de fontes, MediaHub, AA overlay, ré/câmera, DriveMode e persistência. Rodar os testes/lint/assemble existentes; testes verdes não substituem revisão de visual. Não alterar `:aaengine`, `:audiodsp`, CAN, OBD, NWD Tx, `AaSurfaceView`, JNI/ROM, banco, assinatura/version.properties ou update do Launcher; não fazer alterações de hardware. Preservar restrições de segurança ao dirigir.

**FASE 6: fechamento.** Gerar `docs/ui/cockpit-v2/RESULTADOS.md` com itens concluídos e não concluídos, imagens, links locais para screenshots, estatística de testes, before/after, performance e limitações. Atualizar SESSION_HANDOFF/STATE_MATRIX só com evidência real. Commits pequenos no ramo `feat/cockpit-v2` (ou outro ramo não destrutivo). Nunca commitar foto/brandpack local, backup, firmware, credencial ou APK. Não instalar nem alterar a central. O código deve estar pronto para revisão/merge, sem `force-push` ou mudanças de assinatura.

## ECONOMIA DE TOKENS, SKILLS E COMPONENTES

A. **Já existentes**: as skills RTK/Graphify/Superpowers/Caveman e ferramentas do repo têm prioridade, observando disponibilidade real. Use ferramentas de leitura filtrada/seleção de arquivo, não carregue o projeto inteiro em contexto. Claude Code atua como arquiteto/revisor; até 2 agentes simultâneos, tarefas independentes: (1) layout/BrandPack; (2) tests/capturas. Executor mais econômico disponível que consiga cumprir a tarefa; modelo caro somente para bloqueio arquitetural ou revisão final. Não executar diversos builds paralelos da mesma árvore. Sem agent loops ou relatórios redundantes.

B. **Skill candidata UI UX Pro Max**: https://github.com/nextlevelbuilder/ui-ux-pro-max-skill (MIT). Instalar **somente se ainda ausente**, após examinar os scripts e dependências. Ela fornece catálogo pesquisável de UI/UX e recomendações de design, mas orientações de stack Android são centradas em **Jetpack Compose**, que NÃO é o stack deste projeto. Usar **apenas** para design system, legibilidade, contrastes e densidade. `uipro init --ai claude` é uma opção documentada, mas não instalar a CLI global se for possível usar arquivos da skill localmente; limitar saídas de busca para economizar tokens.

C. **Skill candidata Frontend Design da Anthropic**: https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md . Usar como checklist de design distinto, hierarquia e revisão da direção, **não gerar HTML, CSS, React, Tailwind ou Jetpack Compose como implementação**. Se houver sobreposição com UI UX Pro Max, escolher uma como apoio principal e evitar dupla carga de contexto.

D. **Ícones**: reusar `widget/Icon.java` antes de buscar `https://github.com/lucide-icons/lucide` (ISC). Baixar apenas arquivos necessários de ícones genéricos, registrar licença e converter para Android VectorDrawable. **Não usar Lucide para marca Android Auto/Peugeot.** Como alternativa, Material Design Icons do Google: https://github.com/google/material-design-icons (Apache-2.0), somente se houver ícone ausente no projeto.

E. **Android Auto original**: https://partnermarketinghub.withgoogle.com/brands/android-auto/visual-identity/visual-identity/ ; ver também https://partnermarketinghub.withgoogle.com/brands/android-auto/legal-and-trademarks/legal-requirements/ . Não assumir que download público significa autorização de marketing/distribuição. Deixar assets de terceiros em pacote local até verificar direitos.

**ESTE PROJETO É ANDROID NATIVO JAVA, NÃO WEB.** Não instalar shadcn/ui, Tailwind, React, Flutter, bibliotecas Compose ou loaders de SVG em runtime desnecessários. A skill ajuda o raciocínio; o código final usa os componentes atuais e recursos nativos leves.

## ACEITE SEM AMBIGUIDADE

- Home e dock claramente redesenhados em screenshots da aplicação real, com aspecto próximo da referência escrita.
- Imagem real do carro e emblema real Peugeot visíveis se os assets locais estiverem disponíveis; caso contrário, marcar pendência e não declarar concluída a integração de marca.
- Android Auto com ícone real, autêntico e autorizado para o contexto de UI, ou pendência documentada, **nunca um ícone inventado**.
- Modo Clássico preservado, sem perda de preferências nem funções.
- Nenhuma alteração em integração automotiva nem instalação física.
- Capturas e critérios objetivos de comparação, registros de compilação, testes, performance e pendências.
- Entrega visual substantiva, não apenas tokens ou ajustes de alinhamento.

**Autonomia:** executar as fases até a entrega completa, corrigir falhas mensuráveis sem aguardar confirmação em cada passo, e informar com precisão qualquer bloqueio de direitos de marca/asset ausente. Quando surgir conflito entre fidelidade ao desenho e legibilidade/segurança ao dirigir, priorizar segurança e registrar a decisão.
