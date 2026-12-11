\# ESPECIFICAÇÃO DE EXECUÇÃO — 308OS COCKPIT V3



\*\*Projeto:\*\* `brunosousa6/308OS`  

\*\*Base de referência:\*\* `8fb5909e64bbfa2f88a7883fecf6457ce7addff9`  

\*\*Versão-alvo sugerida:\*\* 0.14.1-alpha vc43  

\*\*Branch:\*\* `feat/cockpit-v3-aa-media-native-audio`  

\*\*Responsável pela execução:\*\* Claude Code Opus, com agentes Sonnet/Haiku.



\## 0. Contrato de execução



O Claude deve implementar a especificação abaixo, e não produzir um novo plano conceitual.



Regras obrigatórias:



1\. Conferir a `main` antes de trabalhar e criar a branch a partir do HEAD válido. Não perder commits posteriores a `8fb5909`.

2\. Preservar arquitetura, dados reais, compatibilidade Android 7.1/API 25 e a ROM 0.8 instalada.

3\. Não criar uma ROM nova nesta etapa. Entregar um novo APK instalável, testado em emulador, com rollback.

4\. Priorizar o resultado visual e funcional. Não considerar uma mudança concluída apenas porque os testes unitários passaram.

5\. Usar no máximo dois agentes baratos em paralelo. Não usar Codex.

6\. Usar RTK, Caveman, Graphify e Superpowers quando disponíveis e aplicáveis, mantendo economia de tokens.

7\. Não introduzir dados fictícios na produção, não alterar comandos do veículo e não sobrescrever a regulagem nativa do som sem validação.

8\. \*\*A entrega visual final será um emulador com interface gráfica aberta para interação do usuário, não um PDF com capturas.\*\*



\---



\## 1. Redesenho estrutural da Home



\### 1.1. Resultado visual obrigatório



A nova Home terá três colunas, com o carro no centro.



```text

┌───────────────────────────────────────────────────────────────┐

│ 308OS                       19:45                  Status  ⚙  │

├────────────────┬──────────────────────┬───────────────────────┤

│                │                      │                       │

│  VELOCÍMETRO   │     PEUGEOT 308      │  ANDROID AUTO         │

│                │                      │                       │

│     82         │      Imagem 3D       │  \[Capa] Música        │

│    km/h        │      do veículo      │  Artista              │

│                │                      │  ━━━━━━━────  2:34   │

│                │  Portas / faróis     │  ◀   ▶/Ⅱ   ▶          │

│                │  Status real         │                       │

│ ────────────── │                      ├───────────────────────┤

│                │                      │                       │

│   🍃 ECO       │                      │ MINHA VIAGEM          │

│                │                      │                       │

│  +8,4% melhor  │                      │ 8,9 km/L    32,4 km  │

│  que a semana  │                      │ 3,6 L       00:42    │

│                │                      │ R$ 21,50    Detalhes │

├────────────────┴──────────────────────┴───────────────────────┤

│ Início        Carro        Navegação       Mídia        Apps  │

└───────────────────────────────────────────────────────────────┘

```



O desenho representa a composição e a hierarquia, não dimensões finais rígidas.



\### 1.2. Arquivos a modificar



\*\*Arquivo principal:\*\*

`android/app/src/main/java/br/os308/shell/screens/HomeScreen.java`



Componentes existentes a reutilizar:



\- `CarHero.java`

\- `SpeedArcView.java`

\- `EcoLeafView.java`

\- `AaHomeCard.java`

\- `SinceStartCard.java`

\- `HeroProvenance.java`

\- `TripStats.java`



Criar componentes específicos somente quando houver ganho claro de isolamento, por exemplo `CockpitV3Layout.java` e `CockpitVehicleStage.java`.



\### 1.3. Mudança concreta no HomeScreen



Substituir a estrutura atual do método `buildV2()`, que organiza a tela em três faixas horizontais.



Criar um novo construtor `buildV3()` com a seguinte distribuição inicial:



| Área | Largura relativa | Conteúdo |

|---|---:|---|

| Esquerda | 27% | Velocímetro superior + ECO inferior |

| Centro | 40% | Veículo centralizado e estados |

| Direita | 33% | Android Auto superior + Minha viagem inferior |



Reservar espaço para cabeçalho e dock inferior. O miolo deve usar a altura efetivamente disponível em 1024×600, sem depender de rolagem.



\*\*Não reutilizar `applyAaWeights()` como solução de layout para o V3.\*\* O espaço do Android Auto será permanente na coluna direita, com conteúdo adaptativo quando não houver conexão. O restante da Home não deve mudar de tamanho de maneira brusca quando o telefone conectar.



\### 1.4. Coluna esquerda — velocidade e ECO



Velocímetro:



\- Preservar o `SpeedArcView`, mas revisar proporções, espessuras e alinhamento.

\- Velocidade será o número dominante.

\- Suportar 0–199 km/h sem invasão de outras áreas.

\- Animação de atualização amortecida, sem atrasar excessivamente a representação da velocidade real.

\- Com dado vencido, congelar a representação apenas pelo tempo permitido pela política de dados e exibir estado correspondente. Não inventar zero.



ECO:



\- Ficar abaixo do velocímetro.

\- Usar a mesma viagem atual do módulo Viagens.

\- Não criar um segundo motor de consumo.

\- Mostrar estado, percentual comparativo e origem da referência.

\- Exibir motivo específico quando ainda não houver dados suficientes.



\### 1.5. Coluna central — Peugeot 308



Transformar o carro no elemento visual principal.



Reaproveitar `CarHero` e os recursos gráficos existentes antes de importar novos modelos.



Implementar:



\- Veículo centralizado e maior do que na vc42.

\- Sombra suave e profundidade visual.

\- Iluminação ambiente discreta com tonalidade do tema.

\- Estado de portas e faróis apresentado ao redor ou abaixo do veículo, sem obstruí-lo.

\- Animação de transição quando chegar uma mudança real de abertura, iluminação ou travamento.

\- Valor desconhecido não pode assumir visualmente o estado “fechado”.



\*\*Animações do carro:\*\* usar transições de propriedades e pequenas variações de iluminação. Não inventar movimento do veículo, rotação de rodas ou eventos que não correspondam a dados reais.



\### 1.6. Coluna direita — Android Auto e viagem



Parte superior:



\- Mini-player do Android Auto como componente principal.

\- Capa do álbum real, quando recebida.

\- Nome da faixa, artista e origem da mídia, quando conhecida.

\- Barra de progresso, controles anterior/play-pause/próxima.

\- Botões discretos de expandir e dividir.

\- Estado conectado, pausado, sem mídia e desconectado.



Parte inferior:



\- \*\*Minha viagem\*\*, e não Trip A/B.

\- Consumo médio, distância, litros, duração e custo parcial conhecido.

\- Dados derivados da mesma viagem persistida usada na tela Viagens.

\- Informação de origem/qualidade reduzida a uma linha curta.

\- Toque no card abre os detalhes completos.



Quando o Android Auto estiver desconectado, o card superior apresenta estado e ação de conexão. A coluna não deve exibir uma área grande e vazia.



\### 1.7. Critério de aceite



A nova Home deve apresentar mudança estrutural inequívoca em relação à página 1 do book vc42:



\- carro central;

\- velocidade/ECO à esquerda;

\- Android Auto/viagem à direita;

\- nenhum card redundante de navegação ou rádio competindo na Home;

\- conteúdo principal integralmente visível em 1024×600.



\*\*Não aceitar apenas trocar pesos e cores do layout anterior.\*\*



\---



\## 2. Novo ECO vetorial e animado



\### 2.1. Situação atual



`EcoLeafView.java` já utiliza `Canvas`, `Path` e `ValueAnimator`. Portanto, a tarefa não é simplesmente criar um ícone vetorial: é \*\*reprojetar o desenho e o comportamento da animação\*\*.



\### 2.2. Implementação



Revisar `EcoLeafView.java`.



Requisitos:



\- Forma de folha mais orgânica, simétrica no aspecto visual e sem deformação.

\- Escala uniforme baseada na menor dimensão disponível.

\- Contorno antialias com nervura central legível.

\- Sem distorção por mudança de proporção do card.

\- Animação somente em mudanças de estado ou de valor apresentado.

\- Duração sugerida: 250–350 ms.

\- Respeitar `Motion.light()` e animações desabilitadas no sistema.

\- Não criar objetos gráficos a cada chamada de `onDraw()`.



\### 2.3. Estados



| Estado | Aparência | Texto |

|---|---|---|

| Melhor que a semana | Verde com folha preenchida | `8,4% melhor` |

| Na média | Azul/neutro | `Na sua média` |

| Pior que a semana | Âmbar, sem alarmismo | `6,2% pior` |

| Sem referência | Contorno neutro | `Formando sua média` |

| Viagem insuficiente | Contorno neutro | `Aguardando 2 km` ou motivo real |



A cor não substitui o texto. O delta percentual deve ser calculado a partir do consumo da viagem e da referência semanal comparável.



Preservar as políticas já existentes em `EcoWeekly.java`, `DailyEconomy.java` e `EcoPolicy.java`, exceto se um teste reproduzível comprovar defeito.



\### 2.4. Testes



Criar cenários que exercitem a \*\*avaliação real da regra\*\*, não apenas estados forçados:



\- viagem melhor;

\- viagem equivalente;

\- viagem pior;

\- primeira viagem;

\- semana insuficiente;

\- marcha lenta;

\- dados vencidos;

\- dados simulados comparados somente a dados simulados.



Cada cenário deverá demonstrar o cálculo, o estado selecionado e o desenho correspondente.



\---



\## 3. Android Auto com capa real e mini-player animado



\### 3.1. Descoberta técnica



O campo de capa já existe no código de protocolo:



`android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/protocol/proto/MediaPlayback.java`



O `MediaMetaData` possui `album\_art`, além de título, artista, álbum e duração.



O parser:



`android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapMediaPlayback.kt`



já entrega a mensagem de metadados.



\*\*A perda ocorre depois\*\*, em:



`android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt`



O método `wireMedia()` aproveita texto e duração, mas descarta a capa.



\### 3.2. Alteração exigida



Implementar o fluxo:



```text

Telefone / Android Auto

&#x20;       ↓

MediaMetaData.album\_art

&#x20;       ↓

AapMediaPlayback

&#x20;       ↓

AaEngineService

&#x20;       ↓

Cache de capa validada e reduzida

&#x20;       ↓

Callback do processo :aa

&#x20;       ↓

EmbeddedAaProjection

&#x20;       ↓

AaHomeCard

```



Modificar:



\- `AaEngineService.kt`

\- `IAaEngineCallback.aidl`

\- `AndroidAaEngine.java`

\- `EmbeddedAaProjection.java`

\- `AaHomeCard.java`



\### 3.3. Contrato de transporte



Não transmitir imagens grandes diretamente em cada callback Binder.



Estratégia definida:



1\. Verificar `hasAlbumArt()` e tamanho dos bytes.

2\. Rejeitar conteúdo excessivo ou inválido.

3\. Decodificar fora da thread principal.

4\. Produzir miniatura limitada, sugerida em até 256×256.

5\. Salvar no cache privado compartilhado pelos processos do próprio aplicativo, com identificador seguro e gravação atômica.

6\. Acrescentar método de notificação de capa \*\*ao final\*\* da interface AIDL, preservando a ordem dos métodos existentes.

7\. Incrementar e testar a versão do contrato se necessário.

8\. No Shell, carregar a miniatura de maneira assíncrona.

9\. Invalidar capas antigas na mudança de faixa ou no fim da sessão.

10\. Limitar a quantidade de arquivos no cache.



Se o telefone não enviar capa, mostrar placeholder elegante. Não buscar imagens aleatórias na internet nem reaproveitar uma capa antiga como se fosse da faixa atual.



\### 3.4. Animações do player



Implementar no `AaHomeCard`:



\- \*Crossfade\* suave ao trocar a capa.

\- Atualização visual da barra de progresso durante reprodução, usando a posição e o estado reais.

\- Transição do botão play/pause.

\- Pequeno indicador de reprodução animado, opcional.

\- Transição suave entre conectado, sem mídia e reproduzindo.



O indicador animado pode representar o estado de reprodução, mas \*\*não deve se apresentar como medidor real de frequências\*\*, a menos que exista telemetria de áudio para sustentá-lo.



A animação deve parar quando a Home sair de primeiro plano, a faixa pausar ou o modo leve estiver ativo.



\### 3.5. Critério de aceite



Testar com metadados completos, sem capa, imagem inválida, mudança rápida de músicas, pausa, desconexão, reconexão e morte/recriação do processo `:aa`.



A capa deve corresponder à música correta e não provocar travamentos, estouro de memória ou vazamento de imagens de sessões anteriores.



\---



\## 4. Android Auto dividido mostrando Minha viagem



\### 4.1. Não modificar a tela errada



A tela dividida do motor Android Auto é construída por:



`android/app/src/main/java/br/os308/shell/screens/AutoScreen.java`



com a coluna:



`android/app/src/main/java/br/os308/shell/widget/AaTripColumn.java`



\*\*Não confundir com `SplitScreen.java`\*\*, que implementa outra composição de navegação.



\### 4.2. Alterar a seleção padrão



Hoje `AaTripColumn` interpreta:



\- `bordo`: Computador original;

\- `viagem`: Minha viagem;

\- `motor`: dados OBD.



A preferência é mantida por `Prefs.java`, através de `aa\_tc\_view`.



Alterar o padrão do dividido para \*\*`viagem`\*\* e criar migração controlada da preferência antiga. Manter a possibilidade de selecionar Computador original e Motor manualmente.



\### 4.3. Expandir Minha viagem



Hoje essa modalidade mostra basicamente distância, média e duração.



Criar uma apresentação compacta baseada em `TripStats.current()`:



| Campo | Regra |

|---|---|

| Consumo médio | km/L da viagem atual |

| Distância | km acumulados da mesma viagem |

| Combustível | litros conhecidos ou estimados, identificados corretamente |

| Tempo | duração da viagem |

| Custo parcial | só se houver preço conhecido |

| ECO | estado calculado a partir da mesma referência da Home |

| Autonomia | informação secundária, somente quando disponível |



Criar um modelo de apresentação compartilhado — por exemplo, `TripNowUiModel` e `TripNowPresenter` — consumido pela Home e pela coluna do AA.



\*\*Não criar dois cálculos de viagem.\*\* Reutilizar `MyTripRecorder`, `TripStats`, `CalibrationLedger` e `EcoWeekly`.



\### 4.4. Interface



A coluna lateral deve ter três blocos visuais compactos:



1\. Consumo e ECO.

2\. Distância e duração.

3\. Litros e custo parcial.



Manter botões para expandir, minimizar e inverter os lados.



A interface precisa caber junto à superfície de projeção, sem cobrir o mapa nem prejudicar o tamanho dos controles.



\### 4.5. Testes obrigatórios



\- Entrada direta no modo dividido.

\- Mudança minimizado → dividido → tela cheia → dividido.

\- Viagem iniciada antes da conexão.

\- Viagem encerrada durante sessão AA.

\- Ausência de preço.

\- OBD temporariamente desconectado.

\- Ré e chamada telefônica.

\- Troca de orientação/inversão da coluna.

\- Reconexão sem duplicar dados de viagem.



\---



\## 5. Áudio nativo — implementação real, não apenas UI



\### 5.1. Objetivo



O objetivo não é criar outro equalizador no 308OS.



É permitir que o aplicativo \*\*leia, salve, aplique e confirme os ajustes do caminho nativo de áudio da NWD\*\*, respeitando o sistema original e o conjunto instalado no Peugeot.



\### 5.2. Inventário técnico obrigatório



Investigar, nesta ordem, o material que o projeto já possui:



\- `com.nwd.audioset`;

\- `com.nwd.setting.service`;

\- `McuAudioManager`;

\- `SettingFeature`;

\- `NwdMediaControl.java`;

\- `NwdMediaBinderLink.java`;

\- `NwdMediaGuard.java`;

\- `NwdEqBaseline.java`;

\- `NwdEqReference.java`;

\- `audio.primary.t3.so`;

\- arquivos de política de áudio, mixer e configuração de efeitos da ROM.



\*\*Questão técnica a responder:\*\* onde os controles do equalizador nativo são realmente aplicados e qual é o caminho efetivo de sinal para FM, Bluetooth, Android Auto e player local?



\### 5.3. O que já sabemos do código



O projeto possui comandos nativos para `SettingFeature`:



\- transação 6: ajustes de áudio como graves, médios, agudos, fader, balance, loudness e preset;

\- transação 31: bandas DSP dentro do intervalo já admitido pelo guarda.



O `NwdMediaControl` também lê valores de `Settings.System`.



Entretanto, \*\*não está comprovado que esses comandos correspondam às 31 frequências do perfil fornecido ou ao equalizador de 32 bandas exibido na central\*\*.



Investigar essa correspondência. Não aplicar a curva de 31 pontos sobre dez controles ou três controles de tonalidade por interpolação arbitrária.



\### 5.4. Implementar um monitor real do áudio nativo



Criar uma camada de leitura, como `NativeAudioStateRepository`, que exponha:



\- fonte atual;

\- equalizador/preset;

\- graves, médios e agudos;

\- loudness;

\- balance e fader;

\- bandas DSP realmente disponíveis;

\- timestamp da última leitura;

\- suporte por controle;

\- resultado de leitura após aplicação.



Essa camada deve distinguir:



\- valor solicitado;

\- valor aceito pelo serviço;

\- valor publicado de volta;

\- efeito acústico efetivamente confirmado.



\*\*Um valor gravado em Settings não prova sozinho que o hardware alterou o som.\*\*



\### 5.5. Perfil do proprietário



A regulagem fornecida anteriormente deve continuar armazenada como referência completa, sem inventar a 32ª banda.



O novo sistema deve oferecer dois conceitos diferentes:



\*\*Perfil de referência acústica:\*\* a curva original de 31 pontos, com recomendações de HPF, loudness desligado, balance central e fader levemente dianteiro.



\*\*Perfil nativo capturado:\*\* os valores efetivos que a central consegue ler e restaurar.



Esse segundo perfil será criado lendo o ajuste real que já está configurado na NWD.



Nome sugerido na interface: \*\*Meu som — Peugeot 308\*\*.



\### 5.6. Aplicação real do perfil



Implementar a sequência:



1\. Ler o estado nativo atual.

2\. Verificar compatibilidade do hardware.

3\. Salvar uma cópia persistente para restauração.

4\. Montar os comandos somente para os controles comprovadamente suportados.

5\. Aplicar pelo serviço nativo, sem escrever diretamente em `Settings.System` como atalho.

6\. Respeitar limites, intervalos entre comandos e as proteções de `NwdMediaGuard`.

7\. Ler os valores de volta.

8\. Apresentar resultado por controle: aplicado, recusado ou não confirmado.

9\. Testar o efeito audível com o usuário, em volume controlado.

10\. Habilitar a reaplicação automática somente após validação completa e autorização explícita.



O botão \*\*Restaurar som anterior\*\* deve permanecer disponível.



Nenhuma mudança automática deve ocorrer no boot até essa cadeia estar comprovada.



\### 5.7. Quando descer para HAL/driver



Se o serviço NWD não oferecer o processamento necessário, investigar o caminho abaixo:



```text

Aplicativo de mídia / Android Auto / Rádio

&#x20;                 ↓

&#x20;       AudioFlinger ou rota NWD

&#x20;                 ↓

&#x20;           Audio HAL T3

&#x20;                 ↓

&#x20;        Mixer / codec / I²S

&#x20;                 ↓

&#x20;      Processador nativo / MCU

&#x20;                 ↓

&#x20;            Saídas RCA

&#x20;                 ↓

&#x20;         Taramps TS 400x4

```



A investigação deve produzir uma matriz mostrando quais fontes passam por cada estágio.



Não modificar drivers do kernel, registradores I²C, módulos ou bibliotecas HAL diretamente no veículo nesta primeira entrega.



Qualquer alteração de firmware para o áudio deve ser um trabalho separado, com imagem original preservada, testes em bancada, rollback e validação do caminho de chamadas, ré e navegação.



\### 5.8. Critério de sucesso do áudio



Não basta apresentar “perfil aplicado”.



É necessário comprovar que:



\- o ajuste é lido;

\- os comandos são aceitos;

\- o estado é refletido pelo serviço;

\- o efeito existe no som de verdade;

\- a regulagem sobrevive ou é restaurada corretamente após reinício;

\- FM, Bluetooth, Android Auto e player local mantêm funcionamento;

\- não há equalização dupla não intencional.



Se o hardware não suportar aplicar o perfil de 31 pontos diretamente, registrar a limitação e entregar um perfil nativo efetivamente capturado e restaurável. Não declarar sucesso de EQ completo sem essa capacidade.



\---



\## 6. Emulador clicável como entrega visual



\### 6.1. Mudança no processo



O fluxo anterior terminava em um book PDF.



O novo fluxo será:



```text

Código → Compilação → Testes → AVD com interface gráfica

&#x20;                                ↓

&#x20;                        Usuário navega

&#x20;                                ↓

&#x20;                      Correções aprovadas

&#x20;                                ↓

&#x20;                     APK candidato vc43

```



O book pode ser produzido como registro complementar, mas não como substituto da navegação.



\### 6.2. Ferramentas existentes



Reaproveitar:



\- `scripts/avd\_rom\_sim.ps1`;

\- `tools/ui\_probe\_run.py`;

\- `Visual25Instrumentation.java`;

\- `docs/r2/REPRODUCAO\_AVD\_R2.md`.



O script atual `avd\_rom\_sim.ps1 -Start` usa `-no-window`. Isso não atende ao pedido de emulação clicável.



Criar `scripts/avd\_clickable.ps1` para iniciar o AVD \*\*com janela gráfica\*\*, instalar o APK de avaliação e abrir o launcher.



O script deverá:



1\. Validar que o alvo é exclusivamente um emulador Android.

2\. Iniciar o AVD API 25 em 1024×600 e 160 dpi.

3\. Não usar `-no-window`.

4\. Instalar a variante de avaliação correspondente ao código atualizado.

5\. Abrir a Home V3.

6\. Permitir alternar cenários simulados pelo próprio aplicativo.

7\. Não encerrar o AVD ao terminar os testes automatizados.

8\. Mostrar no terminal o nome do AVD, a versão, o commit e o APK instalado.



Se a sessão do Claude não possuir acesso à área de trabalho gráfica, o agente deverá registrar essa limitação em vez de afirmar que entregou um emulador clicável.



\### 6.3. Cenários selecionáveis



Criar um menu de demonstração restrito ao build de avaliação:



\- Home sem Android Auto;

\- Android Auto com capa real de fixture;

\- Android Auto sem capa;

\- reproduzindo;

\- pausado;

\- velocidade zero;

\- velocidade de três dígitos;

\- ECO melhor, normal e pior;

\- viagem em andamento;

\- viagem sem preço;

\- dados CAN/OBD vencidos;

\- split AA com Minha viagem;

\- modo leve, sem animações.



Esses cenários devem estar visualmente identificados como \*\*SIMULADO\*\* e jamais gravar no banco real.



\### 6.4. Verificação de geometria



Reforçar `VisualProbe` e `ui\_probe\_run.py`.



Uma captura só passa quando:



\- o APK é o esperado;

\- a instrumentação passou;

\- a sonda de geometria foi realmente executada;

\- não existem controles críticos cortados;

\- não existem sobreposições;

\- todos os elementos interativos primários têm tamanho adequado para toque;

\- não há texto essencial oculto por elipse;

\- não houve reutilização acidental da mesma captura em cenários distintos.



A aprovação automática não substitui a navegação visual feita pelo usuário.



\---



\## 7. Animações e desempenho



\*\*Plataforma-alvo:\*\* Android 7.1, Allwinner T3, Mali-400, 1024×600.



Animações permitidas:



\- transições de posição e opacidade;

\- atualizações suaves de indicadores;

\- crossfade de capas;

\- resposta visual aos comandos de mídia;

\- microanimação do ECO;

\- transições leves de estados do carro.



Evitar:



\- sombras dinâmicas pesadas;

\- vários efeitos de desfoque simultâneos;

\- renderização gráfica contínua quando os valores não mudam;

\- objetos criados dentro de `onDraw()`;

\- animações infinitas em telas fora de primeiro plano;

\- redesenhar toda a Home a cada resposta OBD.



Executar testes de CPU, memória e fluidez no AVD, mantendo uma validação separada para o hardware físico. O emulador não representa fielmente o desempenho da Mali-400.



\---



\## 8. Organização dos agentes



| Agente | Modelo | Responsabilidade | Esforço |

|---|---|---|---|

| Principal | Opus | Integrar decisões já definidas, revisar código, testes e commits | Alto |

| A | Sonnet | Home V3, carro central e novo velocímetro | Alto |

| B | Sonnet | Android Auto, capa real e mini-player | Alto |

| C | Sonnet | AA dividido com Minha viagem | Médio |

| D | Sonnet | Engenharia reversa e implementação do som nativo | Alto |

| E | Sonnet | ECO vetorial e estados | Médio |

| F | Haiku | Emulador clicável, scripts e QA visual | Médio |



\### Sequência para evitar conflitos



\*\*Etapa 1 — contratos técnicos:\*\* Opus define as interfaces compartilhadas, sem alterar os requisitos do produto.



\*\*Etapa 2 — execução paralela:\*\* agentes B e D trabalham em arquivos independentes. Agente C pode iniciar depois de estabilizado o contrato de viagem.



\*\*Etapa 3 — interface:\*\* agente A integra o mini-player pronto e monta a Home V3. Agente E entrega o componente ECO para integração.



\*\*Etapa 4 — testes e emulação:\*\* agente F prepara o AVD com janela. Opus executa os testes funcionais e integra os resultados.



\*\*Etapa 5 — entrega:\*\* produzir APK candidato, abrir emulador clicável e documentar o que depende de validação na central.



Não permitir dois agentes editando `HomeScreen.java` ou `AaHomeCard.java` simultaneamente.



\---



\## 9. Gates de aprovação



| Gate | Aprovação exigida |

|---|---|

| G1 — Home | Carro central, velocidade/ECO à esquerda e AA/viagem à direita |

| G2 — ECO | Nova geometria vetorial, transições corretas e cálculo real aprovado |

| G3 — AA mídia | Capa recebida quando disponível, progresso e controles funcionais |

| G4 — AA dividido | Minha viagem é padrão e todas as métricas vêm da viagem real |

| G5 — Layout | Sem cortes ou sobreposições críticas em 1024×600 |

| G6 — Áudio | Mapeamento da rota nativa, leitura e prova de aplicação; limitações documentadas |

| G7 — Regressão | CAN, OBD, viagens, Android Auto, rádio e Bluetooth preservados |

| G8 — Emulador | Janela gráfica aberta e navegável pelo usuário |

| G9 — Release | CI verde, APK identificado, SHA-256 e procedimento de rollback |



O gate de áudio deve registrar separadamente o que passou em software e o que foi comprovado no hardware. Se a investigação identificar necessidade de alterar HAL/ROM, documentar isso como etapa própria, sem confundir com a conclusão do APK.



\---



\## 10. Entrega final obrigatória



O Claude deverá entregar:



\- Código implementado e commitado na branch de trabalho.

\- Relatório por gate: aprovado, falhou ou depende de campo.

\- APK de avaliação e APK candidato da versão seguinte.

\- Hashes SHA-256 e identificação do commit.

\- Emulador API 25 aberto com a Home V3 para navegação manual.

\- Testes automatizados e resultados de geometria.

\- Matriz do caminho de áudio real por fonte.

\- Estado de implementação do perfil nativo, incluindo prova de leitura/aplicação quando disponível.

\- Procedimento de instalação e rollback para a ROM 0.8.



\*\*Não entregar apenas documentação, screenshots ou book.\*\*



A aprovação do produto dependerá da interface funcionando de forma convincente no emulador e, posteriormente, da verificação dos recursos físicos na central.



\---



\## 11. Restrições finais



Não apagar histórico de viagens. Não modificar o comportamento de comandos CAN do veículo. Não alterar o tratamento de ré, chamadas ou estados críticos para ganhar espaço visual.



Não sobrescrever o equalizador que o proprietário já configurou na NWD.



Não declarar o áudio definitivo se apenas uma tela mudou ou se somente `Settings.System` refletiu comandos sem comprovação do efeito.



Não gerar uma nova ROM sem necessidade demonstrada.



\*\*A finalidade desta esteira é transformar a experiência do 308OS e concluir integrações reais — não aumentar a quantidade de telas ou documentação.\*\*

