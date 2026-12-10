# 03 — Nova identidade visual: realmente diferente do Clássico

## Diagnóstico

O V2 atual alterna `HomeScreen.buildClassic()/buildV2()` mas mantém carro no palco esquerdo, cartões de navegação/mídia/AA empilhados à direita, `CarHero`, `MusicCard` e `AaHomeCard`. Mudou medidas/paleta e um cartão de viagem, **não uma linguagem visual completa**. O usuário disse que a simulação parece igual. Isso é critério de reprovação da etapa atual, não uma objeção estética abstrata.

## Direção visual escolhida para a próxima iteração: **Cockpit V2 Eco / Instrumentação Automotiva**

Projeto para **1024×600@160dpi, Android 7.1, 2GB, GPU Mali-400**. Sem WebView pesado, blur em tempo real, gradientes animados ou dependências de dashboard web. `Canvas`/Views leves, caches, mudanças incrementais. Usar ativos locais existentes e direitos de uso compatíveis.

### Home (paisagem)

1. **Barra superior fina** (até 54 dp): marca Peugeot/308OS, conectividade OBD e CAN, temperatura se válida, hora, acesso ajustes; sem 4 linhas de debug.
2. **Centro instrumental prioritário**: velocidade dominante, consumo médio **DESDE A PARTIDA** imediatamente legível, selo ECO, autonomia com origem. Peugeot 308 continua protagonista visual, porém a foto vira um hero secundário ao lado de métricas em vez de ocupar uma metade vazia com cartões parecidos.
3. **Faixa inferior de viagem**: distância, litros, duração, custo com confiança/estimado; clicar abre Viagens e Custos. Não repetir a mesma média em 3 locais. Quando km/L não calculável por marcha lenta, mostrar L/h de maneira explícita.
4. **Área de serviços compacta**: navegação, mídia, Android Auto em cartões funcionais de tamanhos adequados; quando AA estiver ao vivo, preservar prioridade de vídeo/reverse e não adicionar elementos por cima do AA.
5. **Dock consistente**: destinos evidentes, especialmente `Viagens` ou `Eco`; no máximo 5 alvos legíveis + ajustes acessível. Navegação em 1–2 toques a Viagens e Custos.

### Novo arranjo proposital

- Reduzir o cenário antigo “carro 56% esquerda + três caixas 44% direita” como eixo dominante. Usar blocos instrumentais atravessando a largura ou grande velocímetro central com foto lateral, com limites de leitura.
- Não remover a foto: o Peugeot deve continuar claramente reconhecível, mas a foto **não** pode esconder dados nem sobrepor chip de faróis.
- O selo ECO deve parecer telemetria automotiva discreta: folha simples, valor percentual, fonte e caráter relativo. Sem gamificação exagerada.
- Paleta coerente dia/noite com WCAG >=4,5:1 em textos comuns; tamanho mínimo 12sp para notas e preferência por >=14sp em controles de condução; alvos >=48dp.
- Clássico permanece como opção recuperável, mas o **V2 deve ser o padrão para primeira instalação sem escolha explícita**. Na migração, respeitar escolhas explícitas já gravadas; documentar regra e teste com `theme_json` antigo e opção V2/Clássico.

### Telas associadas

- **Viagens e Custos**: título + filtros + **barras diárias com média semanal** como destaque inicial; cards legíveis; detalhe/CSV e tendências em páginas/abas, não todos os gráficos apertados simultaneamente.
- **Carro/Motor**: agrupamento por fonte (CAN/OBD/Raise), estado LIVE/STALE/sem dado, informações essenciais no topo; informações técnicas em detalhes secundários, sem esconder erro.
- **Mídia/Android Auto**: identidade unificada, preservando callbacks e estados originais. Controles nativos (FM, BT, AA) não são reescritos.
- **Ajustes**: corrigir “preço padrão” de R$6 na UI; grupo Aparência com alternância e explicação clara; função técnica CMD02 só em diagnóstico/simulador.

## Regras para aprovação visual

- Quadro Clássico × quadro V2 **lado a lado** no mesmo AVD 1024×600 e no mesmo conjunto de dados. A diferença deve ser óbvia por hierarquia, geometria e composição, não só cor.
- Capturas necessárias: Home V2 com viagem em andamento real **do fixture do emulador**, Clássico preenchido comparável, V2 vazio, V2 dia/noite, V2 ECO+/NORMAL/ALTO/sem referência, barras 7 dias com dia sem viagem, Viagens detalhe, Carro/Motor/Mídia/Ajustes, tela com AA vivo e ré simulada (sem quebrar prioridade).
- Todas as imagens de teste rotuladas `SIMULADO` sem possibilidade de confundir com telemetria do Peugeot.
- Conferir manualmente recorte, textos, legendas, toque 48dp, sobreposição (faróis), elementos acima do nav do sistema, estabilidade de scroll, economia de CPU, rotação/orientação e retorno do AA/ré.
- Aprovado somente com **capturas feitas do APK Android no emulador**, não wireframe HTML, mockup estático nem imagem gerada que não corresponda ao código.
- Contraste automático é necessário mas insuficiente: QA visual independente deve conseguir distinguir a versão antiga da nova em dois segundos (teste qualitativo explicitamente marcado como tal).

## Desempenho

- Reutilizar `Ui.setTextIfChanged`; atualizar dados da viagem <=1 Hz, ECO/indicador <=1 vez/20s se necessário; desenho leve com caches; sem alocação por frame, sem recompor tela inteira a cada tick.
- Capturar `dumpsys meminfo` e `gfxinfo` no AVD com antes/depois e comparar, sem afirmar que AVD representa a Mali-400 real. Testes de hardware são etapa futura.
- Nunca mudar `aaengine`, `audiodsp`, `NwdTxGuard`, rotas de câmera de ré/volante sem necessidade e regressões explícitas.

## Critério de decisão do Opus

O agente gráfico apresenta 2 **variações dentro da proposta** por screenshots AVD (não só desenho), e Opus seleciona uma após medir legibilidade e baixo custo. O pacote não exige esperar aprovação do usuário para desenvolver; mas não publicar visual final como homologado para carro sem apreciação da captura pelo proprietário.
