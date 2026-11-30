# 308 OS — Instruções para construir o firmware de nova geração

Abra este arquivo no Claude Code com o repositório Central 308 como diretório de trabalho. Use `308_OS_Proposta_de_Firmware.pdf` como referência visual e `STATUS.md` como referência do estado atual. Comece a executar as etapas offline nesta sessão e avance até o próximo bloqueio real.

## Missão

Construir um firmware próprio para a central K2001N do Peugeot 308, com o Shell como interface principal, computador de bordo priorizando a rede CAN, Android Auto acessível por botão e navegação offline que possa dividir a tela com dados do carro. Preserve o funcionamento de câmera de ré, volante, rádio, Bluetooth, áudio, microfone e ciclo de ignição.

**Android 10/API 29 é o primeiro alvo do port.** Avalie Android 11 ou superior se houver fonte, kernel e suporte demonstrável para esta placa e seus periféricos. Registre a decisão com referência ao BSP, à compatibilidade e ao custo de manter o firmware. O Android 7.1.1 atual é a referência de regressão e o caminho de recuperação do projeto. A imagem 7.1 alfa também permite amadurecer a interface enquanto o port avança.

A entrega vai do build reproduzível até a validação de bancada. Prossiga sem depender da central nas tarefas que aceitam build, emulador, análise de arquivos e replay. Cite por nome a primeira dependência que exigir acesso físico ou autorização.

## 1. Fixe a referência da placa

Leia primeiro `AGENTS.md`, `CLAUDE.md`, `STATUS.md`, `NEXT_CONNECTION.md`, os ADRs 001, 004 e 010, o plano de recuperação e os relatórios de hardware, firmware e NWD. Use o histórico recente para resolver contradições nas tabelas antigas. Localize a receita da 7.1 alfa, os manifests de backup, o Shell, a Vehicle API e os testes existentes.

| Área | Ponto de partida no status de 30/11/2026 |
| --- | --- |
| Plataforma | Allwinner T3/R40, `sun8iw11p1`, K2001N com firmware NWD. Build `K2001N_LTDZ_S212101.20230220.092923`, Android 7.1.1/API 25, kernel 3.10.65. GPU Mali-400. |
| Placa e armazenamento | Tela-alvo 1024 × 600. eMMC com mapa próprio, 16 partições e `system` de 2 GiB. MapHash observado `43360f21a22b85cf`. Confirmar revisão, RAM, ABI, painel e toque antes de fixar o alvo. |
| Integração automotiva | Configuração Raise para Peugeot 308 2012–2015, `canprovider_raise_fd`. Serviços NWD associados a `ttyS3` para MCU e `ttyS4` para a interface da caixa CAN. A Vehicle API é de leitura. |
| Periféricos | Wi-Fi XR829. GPS zkwAT6558R em `ttyS2`, com laço de CPU observado no serviço. HAL de áudio NWD, rádio FM, módulo Bluetooth dedicado e câmera comandada pela NWD. |
| Projeção | HUR `gb.xxy.hr` instalado. Houve atividade USB/AOA e foco de áudio. Falta provar de ponta a ponta o celular ligado diretamente pelo cabo. O usuário já tem um Carlinkit Mini Ultra. |
| Backup e alfa | O diário mais recente registra 12/12 itens verificados, cópia externa e `firmware/builds/system_308os-7.1-alpha.img` gerada e verificada offline. Boot físico da candidata e recuperação em bancada continuam pendentes. |
| Shell | Home, portas reais e retorno após a ré já observados na central original. Use esses comportamentos como referência para o port. |

Repita verificações somente onde faltarem evidências ou os arquivos locais tiverem mudado. Registre o hash completo dos insumos. Trabalhe em cópias, mantenha dumps e blobs fora do Git e preserve todas as alterações locais do usuário.

## 2. Escolha a base e produza o primeiro build

1. **Procure um BSP verificável.** Priorize código-fonte ou pacote OEM com revisão de placa, versão do MCU, memória, pinagem, painel, toque, Wi-Fi, boot e partições compatíveis. O relato de API 29 para a K2001Q S212701 é uma pista de pesquisa. Antes de considerar qualquer pacote, inventarie seu conteúdo offline e compare a identidade completa da placa, ABI, kernel, metadados, assinaturas, esquema de imagem, dependências e caminho de restauração. Valide versão pela plataforma e APIs, além das propriedades exibidas.
2. **Se houver BSP exato, monte o alvo específico no repo.** Separe configuração do produto, kernel, definição de hardware e componentes do fornecedor. Preserve a configuração original do MCU e da Raise. Fixe tags, commits e ferramentas. Documente como cada imagem é montada e qual esquema de partições o build pressupõe.
3. **Sem BSP exato, inicie o port AOSP 10.** Use o suporte upstream do R40 como referência para kernel e hardware. Monte o alvo a partir da placa real. GSI pressupõe uma interface de fornecedor compatível com Treble. Emulador e placas de desenvolvimento servem para validar componentes do Android, sem representar a K2001N. Faça boot de bancada em meio alternativo quando a placa oferecer um caminho comprovadamente reversível.
4. **Faça uma matriz de reaproveitamento.** Para cada driver, HAL, serviço ou APK, registre origem, licença e possibilidade de redistribuição, ABI e bibliotecas, interfaces de kernel, device nodes, Binder/HIDL quando aplicável, permissões, assinatura, teste e substituto. Classifique por componente como reaproveitar, adaptar ou substituir. A chave de plataforma NWD difere da chave AOSP. App privilegiado e permissão de assinatura são requisitos distintos. Mantenha SELinux enforcing na candidata a uso.
5. **Valide em ordem de dependência.** Comece por boot, console/logs e armazenamento. Prossiga com tela, toque, composição e decodificação de vídeo, USB host, Wi-Fi, GPS, áudio, microfone, FM, Bluetooth, ACC, MCU, Raise e câmera. Avalie DRM/Mesa Lima para a Mali-400 se a trilha de kernel permitir. Meça consumo de CPU do GNSS com localização ativa e compare com a referência. Verifique espaço real antes de sincronizar AOSP e estime build e cache para a branch escolhida.

Entregue cedo o que conseguiu executar, rotulado pelo alvo real. Um build AOSP de emulador, um boot Linux no SoC e um build com suporte específico ao carro são resultados diferentes.

## 3. Implemente a experiência do 308 OS

### Interface e operação do carro

- Shell como HOME após boot e retorno de ACC. Reuse o tema e os controles atuais. Use as imagens locais do 308 branco com teto panorâmico e rodas cinza-escuro, temas dia/noite, controles grandes, barra inferior e atalhos para Carro, Navegação e Android Auto. Preserve a animação de boot do projeto quando compatível.
- Ao abrir uma porta, mostre aviso central com o nome e uma ilustração 2D que destaque a abertura. Valide as quatro portas e o porta-malas separadamente. Apresente estado desconhecido após perda do sinal. Valide a iluminação conforme a granularidade realmente disponível.
- Dê prioridade à câmera de ré em qualquer tela, inclusive na projeção. Restaure a tela anterior ao sair da ré. Teste teclas do volante, volume, ACC, retomada de áudio e seleção de fonte conforme o hardware.
- Integre mídia, frequência FM e título/artista do Bluetooth pelos caminhos NWD já demonstrados. Na falha de uma integração, preserve o acesso ao app da fonte. Ofereça ajustes de áudio conforme a capacidade da fonte. Exponha graves, médios, agudos, balanço, fader e presets quando houver controle comprovado. Valide o efeito audível por fonte. Use EQ de sessão apenas em mídia compatível.

### Computador de bordo, CAN primeiro

1. Reuse a 308 Vehicle API. Complete uma tabela por sinal, com origem Raise/NWD, estado, unidade, atualização e teste real. Valide velocidade, rotação, temperatura externa e do motor, iluminação, portas, ré e sensores onde houver suporte. Investigue `TripInfo` no provider Raise em uso. Cruze callbacks e observações passivas com Trip A/B, distância, velocidade média, consumo e autonomia do painel. A existência de um campo na análise estática exige validação no carro.
2. Para cada lacuna comprovada, use o adaptador OBD-II Bluetooth que o usuário já possui. Confirme compatibilidade de pareamento e perfil Bluetooth da central, inclusive simultaneamente com HUR e áudio. Descubra os PIDs suportados e use consultas diagnósticas de leitura, com polling limitado e reconexão. Priorize RPM e temperatura do líquido de arrefecimento quando ausentes na Raise. A regra da Vehicle API é leitura, sem transmitir comandos de controle no CAN, alterar parâmetros de ECUs ou apagar códigos.
3. Selecione a fonte por métrica. Mostre CAN, OBD-II ou Estimado, com marcação para dado vencido. Exiba consumo em km/L. Converta L/100 km apenas quando positivo e válido. Para estimar pelo OBD-II, exija velocidade e vazão válidas. Em marcha lenta, leitura vencida ou cálculo inválido, mostre “—” em km/L. Autonomia e médias estimadas só entram com base validada. Trip local, se implementado, tem identidade própria e é independente do reset no painel original. Mostre simulação com rótulo visível e nunca como dado real.

### Mapas offline e tela dividida

- Faça **Mapa local + Carro** dentro do Shell. Layout inicial de aproximadamente 2/3 para o mapa e 1/3 para a telemetria, com opções de tela cheia. Use Mapsforge como candidato e mapas locais de Curitiba e região. Inclua atribuição de dados, importação por região e teste sem internet e sem projeção.
- Implemente mapa e posição primeiro. Para navegação completa offline, integre e teste separadamente busca de endereços, cálculo de rota, instruções e recálculo. Registre quais recursos funcionam offline e quais pacotes são necessários. Meça primeira localização, fluidez e uso de memória na central.

### Android Auto

- Botão em Home e na navegação principal. Meta de experiência é celular diretamente no USB e projeção iniciada pelo Shell. Teste primeiro HUR com cabo de dados, sem o dongle. Android Auto é projeção do telefone e precisa de um receptor compatível. Só classifique como receptor integrado ao firmware se houver implementação verificável, funcionamento e direito de distribuição. Deixe o HUR como opção instalável pelo proprietário se a licença não autorizar empacotá-lo.
- Teste o Mini Ultra separadamente, com SKU real e receptor com fio compatível. Registre o que estabelece vídeo, som e microfone. Detecção AOA e foco de áudio são evidências parciais. Se houver opção Wi-Fi funcional, valide como modo adicional.
- Para **Android Auto + Carro**, teste multi-janela com HUR redimensionável e uma atividade própria do painel, no tamanho real. Valide vídeo, coordenadas de toque, foco de áudio, microfone, comandos do volante, reconexão e retorno após a ré. Se o modo dividido falhar, o botão abre o HUR em tela cheia e a interface mantém o caminho para o painel Carro no retorno ao Shell.

## 4. Valide, empacote e registre a passagem seguinte

| Etapa | Evidência de conclusão |
| --- | --- |
| Offline | Build fixado por versão, suítes existentes executadas, lint e testes de consumo, perda de dados e mudança de fonte. Galeria em 1024 × 600 com Home, aviso de porta, painel, mapa dividido e Android Auto dividido identificado como conceito se ainda pendente. |
| Recuperação | Confirmar integridade do backup e acesso físico ao recovery pelo procedimento do repo. Verificar USB e disponibilidade das imagens fora da central. Registrar caminhos e condições de recuperação antes de propor gravação. |
| Bancada na placa | Com autorização, validar boot, múltiplos ciclos de ACC, tela, toque, ré e retorno, volante, áudio, FM, Bluetooth, microfone, GPS, USB, Wi-Fi e retomada. Comparar com a 7.1 original e registrar falhas por periférico. Testar CAN e OBD por sinal, rotas offline e projeção direta. |
| Candidata | Entregar versão API/kernel, matriz de compatibilidade, comandos de build, hashes SHA-256, imagens identificadas pelo destino e formato, roteiro de restauração e lacunas verificadas. Câmera, áudio, ACC e recuperação exigem evidência na placa para recomendar uso diário. |

Siga o ADR-010 e os procedimentos existentes. Trabalhe em bancada ou com o veículo parado para testes físicos. A preparação do firmware autoriza código, builds e testes offline. Para cada gravação, apresente antes a imagem, a partição, o hash, a evidência de recuperação e peça autorização expressa. Preserve bootloader, recovery, firmware do MCU e configuração CAN até existir justificativa técnica, recuperação comprovada e liberação específica. Use a camada ADB do projeto com as permissões existentes.

No fim de cada sessão, atualize `STATUS.md` com commits, testes, evidências e um próximo passo executável. Registre por item **validado na K2001N**, **validado em ambiente de teste**, **candidato** ou **bloqueado**, com a evidência correspondente. Preserve a 7.1 como referência de comparação e concentre a trilha de versão nova em atingir o primeiro boot de bancada.

**Comece agora:** confira os insumos, rode os testes existentes e abra a trilha Android 10 no repo. Escreva a matriz de hardware com base nos arquivos coletados, selecione a estratégia de build com evidência e prepare o primeiro alvo compilável. Em paralelo ao trabalho de plataforma, avance no contrato da Vehicle API e no mapa local dividido usando replay e emulador.

## Referências técnicas

- [AOSP — requisitos de build](https://source.android.com/docs/setup/start/requirements)
- [AOSP — Treble, VINTF e imagem de sistema compartilhada](https://source.android.com/docs/core/architecture/partitions/shared-system-image)
- [Linux upstream — Allwinner R40](https://code.googlesource.com/linux/torvalds/linux/+/refs/heads/master/arch/arm/boot/dts/allwinner/sun8i-r40.dtsi)
- [Mesa Lima — Mali-400](https://docs.mesa3d.org/drivers/lima.html)
- [AOSP — multi-janela](https://source.android.com/docs/core/display/multi-window)
- [Google — Android Auto por USB](https://support.google.com/androidauto/answer/6348019?hl=pt-BR)
- [Headunit Reloaded](https://play.google.com/store/apps/details?id=gb.xxy.hr)
- [Carlinkit — Mini Ultra1](https://www.carlinkit.com/ultra1)
- [Mapsforge](https://github.com/mapsforge/mapsforge) e [licença do OpenStreetMap](https://www.openstreetmap.org/copyright)
