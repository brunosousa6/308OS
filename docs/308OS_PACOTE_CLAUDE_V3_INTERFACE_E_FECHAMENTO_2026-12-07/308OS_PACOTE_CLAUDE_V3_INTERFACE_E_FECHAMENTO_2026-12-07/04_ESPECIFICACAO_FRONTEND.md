# 04 — Especificação de front-end V3

Base examinada: `c3c0155ec207bb8475184ba84f7733df869a63a0`, 0.7.1-alpha vc29. Data: 07/12/2026. Esta especificação orienta a implementação; a revisão que a originou foi de código, sem executar o APK nem testar a central. Destino: Java Views/API25, 1024×600 mdpi, T3/2 GB. As capturas antigas em `docs/architecture/screenshots` não aprovam o novo layout. A tela antiga `SplitScreen`/rota `splitmedia` não é o AA dividido real: este usa `AutoScreen` + `AaTripColumn`.

## 1. Execute com este contrato

| Tarefa | Agente | Modelo/esforço configurado | Responsabilidade |
|---|---|---|---|
| V3-06 | U0 | Sonnet / low | Base visual, contraste, nomes, rotas e compatibilidade do tema |
| V3-07 | U1 | Sonnet / low | Home e apresentação dos estados |
| V3-08 | U1 | Sonnet / low | Minhas viagens, histórico e apresentação Trip A/B |
| V3-09 | U2 | Sonnet / medium | Comportamento e interface do Android Auto |
| V3-10 | U3 | Sonnet / low | Categorias de Ajustes e preservação das permissões de edição |
| V3-11 | U3 | Sonnet / low | Resumo de som e acesso aos ajustes existentes |

U1 executa V3-07/08 sequencialmente; U3 executa V3-10/11 sequencialmente. O principal integra arquivos compartilhados. Leia a configuração completa de agentes do pacote; registrar modelo/esforço aplicado não equivale a presumir suporte pelo nome do modelo.

### 1.1 Preserve o produto e limite a mudança

Entregar uma interface em que o usuário encontre viagem atual, histórico, áudio e Android Auto sem entender NWD/OBD/processos. Preservar foto do Peugeot, leão, cores, dia/noite, perfis, importação/exportação do tema, campos configuráveis, alertas e ausência honesta de dados. Reutilizar cálculos/modelos existentes. Não migrar a Compose/WebView, não adicionar animações pesadas, não alterar banco, coleta OBD/CAN, protocolo AA, geometria do vídeo ou roteamento de áudio para obter a aparência desejada.

O esforço maior é retirar densidade e tornar estados explícitos. Não trocar toda a aparência aprovada. Nunca preencher espaços com número fictício; fixtures só no ambiente de ensaio, marcadas SIMULADO.

### 1.2 Corrija o contraste dos padrões

Aplique em V3-06 um ajuste pequeno em `ThemeSpec.defaults()`: mantenha o azul noturno `#2EA8FF` e use texto escuro `#0B1220` nos botões de destaque. Não mudar a marca, o leão ou o azul para obter contraste. Os cálculos de referência para pares **opacos** são:

| Par | Contraste aproximado |
|---|---:|
| Texto branco `#FFFFFF` sobre azul noturno `#2EA8FF`, padrão atual | 2,573:1 |
| Texto escuro `#0B1220` sobre o mesmo azul noturno, proposto | 7,276:1 |
| Texto branco `#FFFFFF` sobre azul diurno `#0B63F6`, padrão atual | 5,085:1 |

Use **4,5:1 como alvo mínimo de contraste para informação crítica nos temas padrão**. Verifique cores derivadas, estados desabilitados, transparência e composição sobre o fundo realmente desenhado. A razão do par opaco não certifica um botão com alfa nem um cartão translúcido. Presets que alteram o destaque também precisam da conferência do par resultante.

Preserve cores explicitamente salvas no JSON do usuário. Não migrar uma cor personalizada só porque coincide com a antiga; o novo padrão vale ao criar/restaurar o padrão e para valores ausentes que já usam fallback. O editor pode informar contraste baixo sem sobrescrever a escolha. Registre a distinção entre padrão corrigido e tema personalizado preservado.

Use **64 dp como piso interno de área de toque**, elevando para **76 dp onde couber**. A referência oficial de Android Automotive recomenda 76×76 dp; não chamar o piso interno de 64 dp de conformidade completa. Rótulos secundários de uso diário podem partir de 18–20sp, números de 32–40sp e qualidade relevante de 18sp, sujeitos à validação de leitura. São metas para esta central, não declaração de conformidade automotiva integral.

## 2. Padronize vocabulário e navegação — V3-06

### Contrato de nomes

| Conceito | Nome de UI | ID de rota existente preservado |
|---|---|---|
| Painel com dados atuais | Painel | `bordo` |
| Estado físico do carro | Veículo | `trip` |
| Viagens registradas pelo app | Minhas viagens | `history` |
| Viagem registrada em andamento | Viagem atual | `history`, subestado atual |
| Contadores originais | Trip A / Trip B, com cabeçalho Computador original | extrair apresentação atual sem mudar a fonte |
| Reprodução de arquivos | Arquivos | `player` |
| Telefone Bluetooth | Telefone | `bluetooth` |
| Ajustes de áudio | Som | `eq` |
| Mapa offline existente | Mapa | `nav` |
| Projeção do telefone | Android Auto | `auto` |

Um nome por conceito em `SegmentBar`, `Shortcuts`, títulos, botões e acessibilidade. Eliminar a distinção ambígua Viagem/Viagens para dois painéis diferentes. Não mudar IDs internos para acompanhar nomes.

### Implemente a navegação padrão

Para perfis **sem `theme_json` salvo**, a barra principal passa a Início | Viagens | Mapa | Mídia | Carro. Os IDs são `home`, `history`, `nav`, `music`, `trip`; permitir `history` em `ThemeSpec.TAB_IDS` e no editor, sem elevar MAX_TABS. Apps continua acessível por seu atalho/entrada e pode continuar na barra personalizada. A engrenagem permanece fixa.

Para **tema explicitamente salvo**, preservar lista e ordem de abas. Não regravar um JSON personalizado porque se parece com o padrão antigo. Apenas permitir a nova opção Viagens no editor. A Home mantém acesso direto a Minhas viagens mesmo quando essa aba não está na barra.

`tabFor(history)` deve selecionar a aba `history` quando existir, com fallback para Carro em temas antigos. Associe `auto` à aba Mapa quando ela existir; preserve uma aba Auto explicitamente configurada e use Início como fallback quando necessário. Não mudar a regra de levantar a projeção por causa da seleção de aba.

Carro tem acesso a Painel, Veículo, Computador original e Mais. Motor/Gráficos/Manutenção/Diagnóstico/Dados brutos permanecem acessíveis em Mais e pelos IDs antigos. O principal deve decidir uma única composição de rotas e fornecer a tabela ao implementador antes da edição de `MainActivity`/`SegmentBar`; nenhuma função existente desaparece.

Em Minhas viagens, usar uma única linha de navegação: Atual | Histórico | Resumos. Trip A/B passam a uma apresentação própria sob Carro → Computador original; extrair/reutilizar o painel atual de `HistoryScreen`, mantendo leitura de Raise e rótulos de idade. Evitar dois contadores de Minha viagem ou dois repositórios. Preservar `HistoryScreen.requestCurrent()` e o acesso da Home.

### Cuidado com a ação de reset

`BordoScreen` hoje chama `BoardFeed.resetTrip()` no botão Zerar viagem. Esse método fecha `BoardModel.recorder()` e limpa `KEY_TRIP`; o tipo é **TripRecorder legado**, não MyTripRecorder. Não unir essa ação a Encerrar Minha viagem. Mover para opções secundárias com nome **Reiniciar percurso do painel**, mantendo o efeito existente e explicando seu alcance. Trip A/B continuam somente leitura. Encerrar Minha viagem permanece uma ação distinta, junto à viagem atual, com rótulo de escopo claro.

## 3. Simplifique a Home — V3-07

Manter imagem/identidade, perfil e tema. Ordem de importância visual: alerta vigente; viagem atual; mídia/AA em uso; informação resumida do carro; atalhos.

- Minha viagem deve mostrar distância e duração com leitura direta e abrir Atual em um toque. Disponibilizar Histórico em no máximo dois toques a partir da Home.
- A média da viagem continua vindo do mesmo `TripPresenter` e do mesmo registro da tela de viagem. Se a média já aparecer nas quatro métricas configuradas, não criar uma segunda média com outra origem para preencher um cartão.
- Colocar estado curto junto ao número relevante: por exemplo Estimada + Parcial. Horário, retenção, fonte e explicação detalhada ficam ao abrir a viagem.
- Enquanto há AA ativo, usar o cartão AA para a mídia do telefone e a instrução de navegação disponível. Preservar o comportamento de reduzir/esconder os cartões redundantes. A foto não precisa sumir, mas sua área deve ceder antes de esconder qualidade/ações.
- Estado de bloqueio por ré/chamada em linha própria quando necessário. Não concatenar o motivo ao fim de uma linha com ellipsis depois de conectado/minimizado.
- Sem viagem: Aguardando início da viagem e valores `—`; sem combustível: média `—` + Sem dados de consumo. Não usar zero como ausência.
- Manter aviso de simulação e sinais desconhecidos. O card decorativo não vira evidência de portas fechadas.

Metas: números principais 32–40sp; rótulos secundários de uso diário em torno de 18–20sp no tamanho padrão; qualidade relevante ≥18sp. Conferir o tamanho realmente renderizado e os alvos descritos em 1.2. A geometria final deve ser calculada a partir da área real, com prioridade de conteúdo, sem comprimir fonte crítica para manter decoração. Não copiar cegamente as alturas atuais: o cartão Minha viagem tem só 64 dp e seu estado tem 12sp na base.

## 4. Organize Minhas viagens e histórico — V3-08

### Dois eixos explícitos de qualidade

Usar as propriedades existentes de `TripPresenter.MyTripView`/`MyTrip` para separar:

1. **Base do consumo:** Medido / Estimado / Medido + estimado / Sem dado.
2. **Cobertura:** Completa / Parcial / Desconhecida (legado).

Atualidade é outra dimensão: sem leitura recente em dado vivo não deve ser confundido com a idade normal de uma viagem histórica encerrada. SIMULADO permanece explícito, por cima das classificações de qualidade. Nunca derivar selo verde apenas de `avgMark==OK` nem converter LEGACY em completo. Quando a média ainda não é utilizável, exibir a causa curta, sem inventar média ou cobertura aprovada. Manter números, arredondamento e regras de custo atuais; esta rodada de UI não reabre fórmulas.

### Viagem atual

Primeira área: distância, duração e consumo médio, com os dois estados de qualidade. Um quarto indicador só se couber sem comprometer leitura. Litros, movimento/parado, velocidade média, custo, cobertura/retidos e fonte ficam em Detalhes. Preço do combustível e regra de encerramento sem ignição vão para Ajustes → Viagens, não junto aos números do painel.

Encerrar viagem é uma ação secundária de escopo explícito. Abrir essa tela não altera o gravador nem o marco inicial. A ação não pode zerar Trip A/B.

### Lista

Cada item: data/horário; distância e duração; média; selos de qualidade. Evitar três parágrafos em 16/13/11sp. Linha tocável ≥64 dp de altura, normalmente 88–112dp por causa das duas linhas; não forçar quantidade fixa de viagens visíveis. Detalhe conserva todas as informações técnicas relevantes e gráfico. Custo ausente continua `—`, não R$0,00. Preservar posição da lista quando os mesmos registros forem atualizados.

Erro de gravação/leitura é aviso visível no topo, independente da lista. Histórico vazio e histórico ilegível não podem compartilhar a mesma mensagem. CSV/resumos e IDs permanecem iguais.

## 5. Torne o Android Auto previsível — V3-09

### Comportamento

Conectar manual e autoconectar respeitam a preferência Minimizado/Dividido/Tela cheia. `AaModeController.onManualSessionStart()` atualmente converte MINIMIZED em FULL; remover essa surpresa. **Abrir** e **Dividir** são as ações explícitas para exibir a projeção. Aplicar estratégia antes do handshake como hoje. Preferência para a próxima conexão e modo da sessão atual continuam separados, com rótulos curtos: Ao conectar / Agora.

Minimizar preserva sessão/áudio. Desconectar encerra. Inverter muda lado e mantém o modo. Alterar preferência não derruba nem muda a sessão atual. Ré/chamada mantêm seus gates existentes, e recusa mostra motivo em área que não é cortada. Nada aqui aprova mudança de suspensão/protocolo.

### Tela de conexão

Exibir telefone/USB, estado, Conectar/Desconectar, Agora e Ao conectar. Seletores de backend, notas de processo `:aa`, datas de validação, Open Headunit/API e logs vão para Avançado/Diagnóstico. O backend salvo não é trocado ao reorganizar a tela.

### Coluna dividida

Preservar proporção 65/35, crop/fit atual, transformação de toque e um único dono da Surface. Esta rodada reorganiza a coluna e não renegocia resolução do protocolo.

- Uma seleção de conteúdo no cabeçalho, em vez de três abas estreitas permanentes: Minha viagem / Computador / Motor. Preservar `aa_tc_view` (`viagem`,`bordo`,`motor`), os valores gravados e o fallback atual `bordo`; mudar o conteúdo somente por ação explícita do usuário.
- Para Minha viagem, mostrar **três métricas**: Distância, Duração, Consumo médio. Qualidade em área legível própria, vinculada à média. Litros, cobertura numérica e velocidade média ficam na tela completa.
- Para Computador, priorizar Velocidade, Consumo médio de origem explicitada e Autonomia. Manter fonte/atualidade em cada métrica, pois podem ser diferentes. Se a origem for viagem local estimada, não rotular como Trip A.
- Para Motor, priorizar RPM, temperatura e tensão. Os demais dados continuam em Motor completo. OBD pausado por chamada não vira falha.
- Cabeçalho com seleção de conteúdo e Inverter. Rodapé com Expandir e Minimizar. Área de toque ≥64 dp nas ações e no seletor/inverter; buscar 76 dp quando a composição comportar. Em aproximadamente 349px de coluna, duas ações no rodapé são mais realistas que três textos longos.
- Referência de orçamento em conteúdo de cerca de 472dp: cabeçalho 64 + três linhas 76 + qualidade 48 + rodapé 64 + intervalos ≈36 = 440dp. Recalcular com bounds reais; não supor 600dp livres. O modo FULL esconde o chrome; SPLIT hoje conserva as barras do Shell.
- Rótulos 18–20sp e valores 32–36sp; permitir quebra controlada em duas linhas do rótulo, manter número/unidade legíveis. Remover repetição Minha viagem de cada linha. Se houver limitação, retirar informação secundária antes de diminuir fontes/selos.

FULL: Dividir/Minimizar têm alvos reais ≥64×64 dp, buscando 76×76 dp, contraste estável e descrição acessível. Não assumir que aumentar só o desenho aumenta o alvo, nem deixar `alpha=0.7` diminuir a leitura obrigatória. A camada do Shell só captura toque nos alvos declarados. O evento consumido por Dividir/Minimizar não pode também disparar um botão do AA por baixo; fora desses alvos, o AA continua recebendo toque. Se usar TouchDelegate para hitbox maior, provar ausência de interseção com vizinhos. A posição dos controles sobre o vídeo precisa ser conferida na sessão real de AA: a fixture não prova ausência de conflito com botões projetados pelo telefone. Não redimensionar o vídeo/protocolo de improviso para acomodá-los.

## 6. Organize Ajustes e som — V3-10/11

Página inicial de Ajustes com categorias: Aparência; Conexões; Viagens; Som; Configurações originais; Avançado. Cada categoria abre uma seção coerente; preservar todas as preferências e respectivos escopos por perfil. Protocolos ATDPN/09/07/0A, logs CAN, VE e backend AA ficam em Avançado. Configurações originais mostra os nomes já corretos; não voltar a prometer Hora do carro quando a entrada abre Hora da central Android.

**Gatilho de integração obrigatório:** `DriveMode.screenBlocked` hoje reconhece apenas `settings` e `theme`. Toda rota nova de edição criada pela categorização deve herdar o bloqueio existente; manter acessíveis os dados/controles que já eram permitidos. Reutilizar o contrato de direção; não inferir parado a partir de velocidade ausente para liberar configurações.

Som abre um resumo: fonte tocando, processamento do app (ativo/desligado/não confirmado), controle disponível. Só traduzir estados que a telemetria realmente comprova. Bluetooth/FM mostram que ajustes são da central, com botão Abrir som da central; não apresentar um slider do DSP do app como efetivo nessa rota.

O Audio Studio completo permanece acessível em Ajustes avançados de som; não apagar presets/gráfico/paramétrico/hardware/A-B. A/B de bypass não é zerar equalizador da central. Restauração do EQ continua usando a proteção do backend. Status de áudio desconhecido é desconhecido, não Som original garantido. Simplificar nomes na camada de apresentação, mantendo estados técnicos para diagnóstico.

## 7. Respeite donos e contratos de integração

| Frente | Dono | Arquivos | Dependências |
|---|---|---|---|
| V3-06 — contrato visual/navegação | U0 + principal | `MainActivity`, `SegmentBar`, `Shortcuts`, `ThemeSpec`, `ThemeEditorScreen`, `Prefs`, `DriveMode`, `Ui` | primeiro, com exclusividade de escrita |
| V3-07/08 — Home/viagens | U1 | `HomeScreen`, `HistoryScreen`, apresentação TripA/B extraída, `TripPresenter` se precisar de selos estruturados, `BordoScreen` rótulos | após congelar nomes/rotas; não mexer em modelos/banco |
| V3-09 — AA | U2 | `AaModeController`, `AutoScreen`, `AaTripColumn`, `AaHomeCard`; patches para `MainActivity`/`Prefs` integrados pelo dono | coordenar `TripPresenter`; não editar áudio/protocolo fora do contrato |
| V3-10/11 — Ajustes/som | U3 | `SettingsScreen`, páginas de categoria, `EqScreen`, `SourcePane`/apresentação SourceStatus | herdar gates; mudanças de backend EQ pertencem ao agente de correções |
| Capturas/revisão | agente diferente dos autores | harness visual de ensaio e evidências | commit congelado com todas as telas |

Não colocar dois agentes em `MainActivity`/`Prefs`/`TripPresenter`/`Ui` ao mesmo tempo. Agentes podem entregar patch isolado a quem possui o arquivo. Não duplicar presenter por tela para fugir da dependência.

## 8. Valide os riscos e registre a evidência

### Testes que valem a pena

1. Regressão da conexão manual: três preferências, início manual/automático, troca Agora sem alterar Ao conectar, gate de ré/chamada e minimizar sem encerrar sessão. Usar os testes puros de controlador/gate existentes; não depender só de screenshot.
2. Contrato da qualidade compartilhada: estimado+completo; estimado+parcial; medido+parcial; legado; ausência; média ainda indisponível; retidos separados. Conferir mesmas propriedades/valores em Home/viagem/coluna; não recalcular para cada layout.
3. Compatibilidade de tema e rotas: perfil sem JSON usa novo padrão; tema salvo conserva abas; `history` é permitido no editor; atalhos antigos abrem o mesmo destino; telas de edição novas continuam bloqueadas pelo modo de condução existente.
4. Renderização real Android e bounds dos controles; não criar teste unitário para cada nome/borda/cor.

### Capturas e critérios de aceite

Execute as **20 capturas** definidas na matriz visual do documento **05** e no respectivo registro do documento **10**. Não duplicar aqui a matriz nem exigir todo produto cartesiano de telas, temas, escalas e estados. Ela cobre os 17 casos dirigidos de referência e acrescenta Trip A antiga, Trip B com leitura incompleta e Home com tema personalizado. Em Trip A/B, “incompleta” significa campos/leituras ausentes ou vencidos; não aplicar automaticamente a classificação de cobertura de combustível de Minha viagem ao computador original.

Acrescente uma captura apenas para resolver um defeito específico encontrado. Não usar imagens da versão antiga como aceite da V3.

Cada evidência: SHA do código, versão/APK/hash, flavor/pacote, API, resolução/densidade, fonte do tema, perfil, escala do tema e fonte Android, modo dia/noite, cenário, estado SIMULADO, arquivo PNG, resultado e limitação.

Executar no emulador API25 já existente e com dados de laboratório isolados. Validar serial/emulador antes de comandos. O projeto usa `br.os308.shell.vehicle.A4Instrumentation` como runner de ensaio de banco; criar/selecionar explicitamente runner visual próprio, sem trocar silenciosamente o teste de persistência nem executar limpeza de dados de produção. As fixtures não podem mudar dados do pacote launcher instalado nem entrar no APK de produção como um atalho sem proteção. Se for reutilizado `.eval`, manter a simulação inequívoca.

Fixture do AA pode desenhar um padrão/placeholder marcado SIMULADO dentro da geometria de produção para julgar coluna, barras e alvos. Isso não prova vídeo decodificado, transformação real do toque, som, reconexão, USB ou mudança de modo na mesma sessão. Esses itens ficam no roteiro da central.

Critérios objetivos: sem sobreposição; nenhum número/unidade/qualidade crítica com ellipsis; ações principais dentro dos bounds e com alvos mínimos; cor nunca é o único sinal de parcial/ausente; texto longo de música pode ser cortado com detalhe acessível; navegação selecionada coerente; erro de persistência visível; configuração personalizada preservada. Conferir fonte 1.2 sem ignorar `p.fontScale` ao chamar `setTextSize` diretamente.

No carro, com o veículo parado: Home real, fonte/nativo, toques de borda AA, minimizado→dividido→invertido→FULL→minimizado na mesma sessão USB, ré/chamada, leitura sob luz diurna e noturna. Só afirmar essas validações depois de executadas.

## 9. Consulte as fontes primárias

Arquivos examinados na base pinada acima:

- [Navegação e geometria do Shell](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/MainActivity.java): registro de telas, barras, `tabFor`, conexão manual e troca de modo.
- [Subabas](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/widget/SegmentBar.java): nomes Viagem/Viagens e grupo Carro.
- [Tema padrão](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/core/ThemeSpec.java): cores, whitelist, padrão de abas, marca e escala.
- [Persistência do tema](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/core/ThemeStore.java): `theme_json` salvo versus padrão.
- [Atalhos](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/core/Shortcuts.java): nomes e IDs persistidos.
- [Modo de condução](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/core/DriveMode.java): bloqueio restrito a `settings`/`theme` na base.
- [Home](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/HomeScreen.java): Minha viagem, elipse e composição dos cartões.
- [Viagens](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/HistoryScreen.java): Trip A/B, lista, qualidade, erros e controles de configuração.
- [Presenter de viagens](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/widget/TripPresenter.java): estimativa, parcialidade, legado, cobertura e retenção.
- [Controlador AA](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/projection/AaModeController.java): transição manual MINIMIZED→FULL.
- [Tela AA](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/AutoScreen.java): 65/35, controles 40dp/alfa0,7 e preferência versus modo atual.
- [Coluna AA](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/widget/AaTripColumn.java): três abas, seis linhas, texto 11sp e preferências.
- [Cartão AA](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/widget/AaHomeCard.java): motivo de bloqueio concatenado em linha com elipse.
- [Ajustes](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/SettingsScreen.java): preferências e entradas nativas.
- [Som](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/EqScreen.java): Audio Studio e controles de hardware.
- [Estado do áudio](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/screens/audio/SourceStatus.java): evidência do processamento por fonte.
- [Reset do painel](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/vehicle/BoardFeed.java): escopo do reset local e fechamento do gravador legado.
- [Modelo do painel](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/vehicle/BoardModel.java): tipo `TripRecorder`, distinto de `MyTripRecorder`.
- [Configuração Android](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/build.gradle): API25, `.eval`, SIM_PANEL e runner A4Instrumentation.

Referências de ergonomia: [princípios visuais do Google](https://developers.google.com/cars/design/design-foundations/visual-principles), [dimensionamento de alvos](https://developers.google.com/cars/design/automotive-os/design-system/sizing) e [tipografia automotiva](https://developers.google.com/cars/design/automotive-os/design-system/typography). Adaptar com evidência à central, sem alegar homologação ou conformidade integral.

## 10. Limites desta revisão

Os fatos de implementação desta especificação foram confrontados com arquivos do HEAD indicado; os contrastes acima são cálculos de referência dos pares opacos do tema. Nenhum layout novo foi desenhado/renderizado por esta revisão; as medidas propostas são critérios de projeto a validar, não medições do resultado. Nenhum aparelho foi acessado, nenhum APK foi compilado/instalado, nenhum dado real foi alterado.
