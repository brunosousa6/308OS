# Central 308 · Fase 1B offline em modo esteira

> **Histórico (2026-12-04):** substituído por `docs/DIRETRIZES_ESTEIRA.md`; estado em `docs/STATE_MATRIX.md`.

**Destino:** Claude Code na raiz do repositório 308 OS  
**Base:** prompt “308 OS — FASE 1B” e `STATUS(5).md`, de 27/11/2026 às 13h15  
**Objetivo desta execução:** entregar código, análises reproduzíveis, testes, APK e documentação a partir dos dados já coletados. O trabalho na central física segue pausado. Android Auto por cabo atende ao objetivo. O usuário já possui um Carlinkit Mini Ultra anunciado como “Carplay Android Auto Sem Fio 2025”. Segundo o usuário, o Mini Ultra já estava plugado na central durante o acesso do Claude que gerou a coleta.

## Avaliação do prompt original

O prompt aproveita o que já foi coletado e preserva os ADRs. A principal mudança é transformar frentes amplas em entregas que podem ser implementadas e verificadas separadamente, com dependências e critérios de conclusão explícitos.

| Ponto | Ajuste nesta versão |
| --- | --- |
| NWD | Inventariar os 28 APKs e aprofundar os componentes relevantes. Um manifesto, uma referência no código e uma observação do carro têm pesos diferentes. |
| Integridade da coleta | Corrigir o falso “OK” logo no início, em paralelo ao inventário NWD. Recuperar a conexão e concluir a transferência são eventos distintos. |
| Backup | Implementar a política SHA-1 de origem/destino + SHA-256 local como opção testada. A escolha operacional D1 segue pendente. Registrar escopo e capacidade de recuperação em campos distintos. |
| Android Auto | Começar pela coleta já realizada com o Mini Ultra plugado e identificar o receptor existente. Manter Android Auto direto por cabo como opção válida. Wireless nativo fica como pesquisa secundária. |
| USB | Distinguir central como host para projeção e central como periférico para ADB no PC. A tentativa anterior com cabo A–A e `sys.usb.state=mtp,adb` não resolve a primeira questão. |
| Shell e Digital Twin | Evoluir o que existe, com um cenário ponta a ponta, o flavor `eval` sem HOME e controles que respeitam as capacidades reais de cada fonte. |
| Kernel e ROM | Preservar D → A → C do ADR-001. Tratar a GPU como um entre vários riscos de port. Validar formatos e metadados com imagens artificiais. |

## 0. Comece nesta sessão

1. Leia `CLAUDE.md`, `STATUS.md`, `TASKS.md`, `ROADMAP.md`, `SESSION_HANDOFF.md`, `NEXT_CONNECTION.md` e os ADRs 001–005. Use o grafo existente do Graphify para localizar pontos de entrada. Se o estado atual divergir do snapshot, confirme no repositório antes de mudar o plano.
2. Confira a árvore Git, HEAD, modificações do usuário, espaço livre, ferramentas locais e entradas sob `diagnostics/session_20261127_121524_full/`. Preserve alterações do usuário e isole diffs se necessário. Use os comandos de teste e interfaces reais do projeto. O snapshot registra 77 GB livres, ferramentas jadx/apktool e linhas de base de 70 testes Python, 111 PowerShell e 31 Android JVM. Meça de novo.
3. Atualize o backlog com os lotes abaixo, ou vincule IDs equivalentes. Em seguida inicie E1 e E2. Uma entrada, dependência ou ferramenta ausente bloqueia somente a etapa que depende dela. Se os diagnósticos estiverem ausentes, procure no checkout e nos diretórios locais já indicados pelo projeto, avance com fixtures existentes e registre a cobertura real.
4. Use os agentes já configurados. Haiku pode fazer inventários e conferências repetitivas. Sonnet pode trabalhar em NWD, toolkit e Android. Opus ou o agente principal coordena arquitetura, revisa os diffs e resolve divergências. Delegue com arquivos ou worktrees separados e integre sequencialmente. Se um modelo ou agente estiver indisponível, execute com o disponível e registre o desvio. Use Graphify, RTK, Context Mode e Superpowers quando reduzirem trabalho. Confira diffs e falhas em saída integral quando houver truncamento. Preserve permissões e hooks.
5. Em cada lote, localize o código existente, implemente, rode a verificação específica, revise o diff, corrija, atualize os registros e faça um commit local coerente. Continue direto para o próximo item disponível. Em limite de sessão, grave HEAD, testes, arquivos, bloqueios e a primeira ação de retomada no handoff.

### Limites da execução

Trabalhe no checkout local, com arquivos, fixtures, fontes públicas e emulador local. Qualquer ADB usado em testes reais de UI deve ter como alvo explícito o serial da instância de emulador iniciada para o projeto, confirmado antes do uso. Se houver dúvida sobre o alvo, use testes JVM e registre o bloqueio do emulador. Os scripts da central ficam em simulação com transporte falso ou fixtures nesta fase. Mantenha a guarda compartilhada Python/PowerShell e a Vehicle API somente leitura.

Mantenha a central fora desta execução. `adb connect`, testes de rede na central, comandos em hardware físico, UART, escrita CAN/MCU, instalação na central, mudanças de Wi-Fi, flash, recuperação física e testes com telefone/dongle ficam para outra sessão autorizada. A informação de que o Mini Ultra estava plugado permite priorizar os dados já coletados. Pesquisa de interfaces proprietárias serve à compatibilidade e observação passiva. Preserve autenticação, assinatura e licenciamento. Use fontes públicas sem enviar diagnósticos, APKs, firmware, identificadores ou material proprietário. Guarde dumps e decompilados em pastas ignoradas pelo Git. Revise o estágio antes de cada commit. Sem push, alterações globais ou downloads grandes de AOSP nesta rodada.

### Fatos de partida e limites de evidência

- O status registra K2001N NWD, identificação T3/sun8iw11p1, Android 7.1.1/API 25, kernel 3.10.65 e firmware `K2001N_LTDZ_S212101.20230220.092923`. Também registra acesso via adbd root, SELinux desabilitado e XR829. Sempre cite o artefato local ao promover uma informação a fato técnico do relatório.
- A sessão registra 28 APKs, 159/160 arquivos de plataforma, `config.gz`, 16 partições eMMC e MapHash `43360f21a22b85cf`. Esse hash é histórico e deverá ser reconfirmado em futura sessão física. Busque a identidade do arquivo de plataforma faltante no manifesto da coleta.
- O script 10 observou vínculo provável de `com.nwd.kernel.setting` com `ttyS3` e `com.nwd.can.setting` com `ttyS4`. As funções MCU/CAN atribuídas às portas são inferências. O código pode trazer caminhos alternativos ou suporte genérico a diferentes placas e veículos.
- Para alegações técnicas use **observado na coleta**, **encontrado estaticamente**, **inferido**, **testado com dados simulados** ou **pendente de validação física**. Um mesmo recurso pode ter evidências de tipos diferentes.

## 1. Esteira e entregas

| Ordem | Lote | Dependência | Entrega verificável |
| --- | --- | --- | --- |
| P0 | E1 · NWD e APKs | Diagnósticos locais | Inventário com cobertura por APK, catálogo JSON e relatório com referências verificáveis |
| P0 | E2 · Coleta e backup | Fixtures e scripts existentes | Regressão do falso “OK” corrigida e políticas de verificação testadas em simulação |
| P1 | E3 · Kernel, USB e BSP | Arquivos de plataforma, E1 onde houver cruzamento | Matriz de componentes e fila objetiva de verificação |
| P1 | E4 · Digital Twin | Vehicle API atual | Replay determinístico com testes e um cenário completo no Shell |
| P1 | E5 · Android Auto por USB e Mini Ultra | E1 para inventário, E3 para evidência USB | Matriz por modo/variante, adaptador de estados no Shell e roteiro de verificação |
| P2 | E6 · Áudio e Shell | E4 para demo, E5 para os estados de projeção | APK `eval`, testes, galeria do emulador e matriz de capacidades de áudio |
| P3 | E7 · ROM e recuperação | Ferramentas existentes ou fixtures | Ciclo de laboratório e plano de recuperação atualizado |

E1 e E2 correm em paralelo. E3, E4 e a pesquisa pública de E5 podem começar assim que suas entradas locais estiverem disponíveis. Integre E5 e E6 no mesmo app sem editar em paralelo os mesmos arquivos. Ao identificar um bloqueio real, marque dependência, evidência e próxima ação, e siga na fila.

### E1 · Inventário e engenharia reversa NWD

- Descubra como executar `nwd-re` no checkout. Rode um piloto com um APK e preserve a configuração que funcionar. Use JADX, apktool e o APK Inspector existente conforme necessário. Processe o restante em lotes pequenos, com tempo limitado por APK, progresso reaproveitável e registro de falhas. Inclua hashes locais, caminho relativo, versão das ferramentas, sucesso/parcial/falha por etapa e um índice de entradas analisadas. Use os SHA-1 da sessão para cruzamento onde existirem.
- No catálogo JSON versionado por esquema, inclua pacote/versão, componentes de manifesto e estado exportado quando determinável, permissões, shared UID, dependências de framework e outros apps, intents, AIDL/Binder, ABI/JNI, bibliotecas nativas e referências a `/dev`. Registre origem por APK, arquivo/classe/método ou biblioteca, símbolo e localizador verificável. Mantenha saídas reproduzíveis e compacte apenas os relatórios compartilháveis.
- Aprofunde `com.nwd.kernel.setting`, `com.nwd.can.setting` e os componentes de rádio, áudio, BT/Wi-Fi e projeção. Mapeie chamadas Java → serviço/JNI → nó ou driver somente onde houver evidência. Procure sinais de velocidade, RPM, temperatura, combustível, portas, iluminação, volante, ré, ACC e volume. Use análise estática local de ELF (por exemplo, readelf/objdump/strings), quando disponível. Registre lacunas de bibliotecas e símbolos e preserve os originais.
- Se houver estrutura de dados de telemetria sustentada por amostras ou referências convergentes, implemente decodificação passiva de arquivos em E4. Atualize `NWD_REVERSE_ENGINEERING.md`. Termine com o total encontrado, processado e efetivamente analisado, incluindo itens parciais e ausentes.

### E2 · Coleta confiável e política de backup

- Reproduza a falha em simulação: transferência interrompida, conexão restabelecida e arquivo obrigatório ainda ausente/incompleto. Identifique o ponto de entrada que produz o falso “OK”. Corrija a agregação da etapa pela verificação de cada artefato esperado e não pelo estado final da conexão. Se o retry entregar um arquivo completo e verificado, classifique como sucesso recuperado. Cubra retry esgotado, tamanho errado, hash divergente e manifesto incompleto com fixtures.
- Revise scripts 07/08 e plano de backup. Reutilize o verificador existente. Disponibilize em simulação a política proposta com tamanho em bytes, SHA-1 coletado na origem e calculado localmente, SHA-256 local para armazenamento e manifesto com proveniência. SHA-1 aqui verifica igualdade durante a transferência. Quando viável, prepare a opção de duas leituras independentes para partições críticas e compare os hashes locais. Preserve a política padrão atual enquanto D1 estiver pendente.
- Registre por partição o status da leitura, verificação, inclusão no lote e motivo de exclusão. Registre por backup a cobertura do escopo declarado e, separadamente, o status da recuperação. Revise o lote de partições pequenas, o lote `system` e as exclusões do mapa de 16 partições, com atenção a `metadata`, `private` e regiões de boot fora da lista by-name se houver evidência. Preserve a proteção dos dados pessoais. Regenere o roteiro da próxima conexão com o mapa reconfirmado e gates D1–D6 visíveis.

### E3 · Kernel, USB e BSP

- Cruze `config.gz`, arquivos de plataforma, propriedades, módulos, logs e device tree quando coletado. Mapeie ABI, gráficos/vídeo, touch, armazenamento, boot, UART, USB host/periférico, BT/Wi-Fi, energia e áudio. Em `HARDWARE.md` e `KERNEL_RESEARCH.md`, registre para cada componente a evidência, dependência proprietária, necessidade de preservar/adaptar/substituir, status e teste faltante.
- Para USB, procure evidências do controlador e seus papéis host/device, declaração de feature, modo por porta quando documentado, suporte a AOA no fluxo aplicável e observações prévias de enumeração. Separe o que o sistema declara do que o conector exposto efetivamente faz. A porta USB de projeção pode ser distinta da porta OTG usada para ADB/FEL. Não repita a ligação A–A entre hosts.
- Preserve ADR-001: D, Android original nesta etapa; A, ROM 7.1 própria após recuperação comprovada; C, AOSP 10/11 em pesquisa. Mantenha B como alternativa de estudo se já estiver no ADR. Corrija afirmações categóricas sobre Android mais recente baseadas só na Mali-400. Liste requisitos de boot, GPU/HAL, codec, áudio, touch, USB e integrações proprietárias.

### E4 · Digital Twin que reaproveita a Vehicle API

- Evolua os providers e fixtures simulados existentes em Python/Java. Comece por um percurso curto e reproduzível que apareça no Shell, incluindo partida, movimento, parada e perda/retomada de comunicação. Depois complete cenários de rodovia, ré, desligamento e dados inválidos. Cubra velocidade, RPM, temperaturas, combustível, consumo, hodômetro, portas, faróis, ACC, ré e comandos do volante. Volume e conexão de projeção podem ser eventos adjacentes, sem forçar dependências no contrato de telemetria.
- Reuse replay OBD e estruturas de domínio. Defina formato versionado, relógio relativo, unidades, origem, qualidade e distinção entre zero, indisponível e desatualizado. Use fixtures compartilhadas para paridade onde houver código em Java e Python. Teste ordenação de eventos, dados inválidos, desconexão, retomada e indicação permanente de simulação. Prepare record/replay a partir de eventos fornecidos localmente, com redação para futuros logs reais.
- Mantenha o provider NWD físico bloqueado. Se a evidência ainda for insuficiente, entregue a infraestrutura genérica de replay e documente o contrato de ingestão futuro. Atualize `VEHICLE_API.md`.

### E5 · Procurar o Mini Ultra na coleta existente e preparar Android Auto por USB

**Ponto de partida:** o Mini Ultra estava fisicamente plugado durante o acesso, segundo o usuário. A informação dá prioridade à análise da coleta existente. Enumeração USB, acionamento do receptor, pareamento e projeção são etapas a confirmar individualmente. Android Auto direto por cabo também atende ao objetivo.

1. Comece este levantamento em paralelo ao piloto do lote E1. Inventarie quais arquivos realmente existem em `diagnostics/session_20261127_121524_full/`. Procure em logs já coletados, saída de USB/serviços, lista de pacotes e registros da plataforma. Busque eventos de conexão e enumeração USB, VID:PID, nome de produto, caminho da porta e horário. Cruze com filtros USB dos APKs, eventos de abertura de app, logs do receptor e registros de mídia/Bluetooth quando disponíveis. Evite atribuir um VID:PID genérico ao Mini Ultra sem evidência adicional.
2. Registre em `ANDROID_AUTO.md` qual é o maior estágio sustentado pelos arquivos: plugado segundo o usuário → enumerado → associado a receptor → telefone pareado → projeção iniciada. Cite arquivo, trecho ou horário e grau de confiança. Diferencie app instalado de app acionado pelo dongle. Se a coleta não contiver registros suficientes, marque a lacuna e indique o dado exato a capturar depois. Continue a análise offline dos APKs e dos modos cabeados.

| Caminho | O que procurar offline | Condição para a futura prova física |
| --- | --- | --- |
| Telefone → USB → central | Receptor de projeção instalado ou alternativa compatível com API 25, ABI e USB host. Verifique manifests, filtros USB e pistas de codec, áudio e licenciamento. | Porta de dados em modo host, cabo de dados, receptor disponível e projeção cabeada comprovada. |
| Telefone → BT/Wi-Fi → Mini Ultra → USB → central | Identificar a variante pelo código exato da etiqueta, caixa ou comprovante quando disponível. Cruzar manual e receptor cabeado exigido. Mini Ultra “2025” é nome comercial insuficiente. | Receptor e protocolo cabeado exigidos pelo SKU. A página do Mini Ultra1 menciona CarPlay/Android Auto e a especificação dá destaque a CarPlay com fio. O Mini Ultra 6 especifica CarPlay com fio. Confirmar pelo SKU e manual. |
| Central Android + AutoKit e dongle aftermarket | Verificar se há AutoKit e quais dispositivos ela documenta. CCPA/CCPM/AutoKit Pro são linhas citadas pela fabricante. A presença de AutoKit no firmware não comprova suporte ao Mini Ultra. | A validação usa o dongle correto e uma porta USB host. Manter como referência, sem compra. |
| Telefone → Wi-Fi → central sem dongle | Faixas do rádio, modos de rede, Bluetooth e receptor. A Allwinner lista o XR829 em 2,4 GHz. O Google requer telefone com Wi-Fi de 5 GHz e central compatível para projeção sem fio. | Evidência de hardware compatível para o caminho nativo ou teste específico de uma solução alternativa. Gasto baixo nesta frente. |

- Busque ZLink, TLink, AutoKit e outros receptores pelos manifests, serviços, filtros de USB, dependências e configurações, incluindo apps de sistema presentes na sessão. Se houver candidato, registre versão, ABI, requisitos, forma suportada de integração e o que permanece desconhecido. Se faltar receptor, avalie Headunit Reloaded como candidato comercial: a descrição pública prevê USB e Wi-Fi, mas a compatibilidade efetiva com API 25, ABI, hardware e versão do telefone precisa de comprovação. OpenAuto/AASDK são referências GPLv3, com foco em Raspberry Pi/Linux/Windows para OpenAuto. Verifique o estado e o histórico upstream antes de sugerir reaproveitamento. Sem instalação ou adaptação de pilha proprietária nesta rodada.
- Em `ANDROID_AUTO.md`, deixe a matriz com produto/versão, fonte, API/ABI, caminho de USB, requisitos de vídeo/áudio, custo/licença, evidência de manutenção e próximo teste. No Shell, reaproveite a tela atual e acrescente uma interface de projeção com estado indisponível e backend simulado. Teste conexão, falha, desconexão e retorno. Identifique o modo simulado na tela. Aceite abertura de receptor externo apenas por interface pública/disponível e com evidência, com fallback para indisponível. A tela nativa do 308 OS pode preparar o acesso à projeção. Composição do vídeo de Android Auto em janela requer suporte do receptor e fica sem promessa.
- No `NEXT_CONNECTION.md`, prepare roteiro de bancada com o carro parado: anotar SKU, porta e configuração encontrados, observar a central com o Mini Ultra na mesma porta e comparar com o adaptador removido e reconectado. Se a coleta já indicar um receptor compatível, tentar primeiro reproduzir esse fluxo. Caso contrário, testar telefone com cabo de dados e receptor já disponível, e testar o Mini Ultra quando o requisito cabeado da variante estiver satisfeito. Para qualquer fluxo que iniciar projeção, verificar imagem/toque, áudio/microfone, retorno da câmera de ré, estabilidade, reconexão e retorno após ACC. LED indica alimentação. Instalação de app ou alteração de configuração na central aguarda autorização específica.

### E6 · Áudio e Shell

- Preserve Java, Views em código, sem AndroidX, API 25, 1024×600 e flavor `eval` sem HOME. Evolua as telas existentes em dia/noite, incluindo dashboard, falhas/transições, mídia, áudio e projeção. Reaproveite MediaSession para o que a sessão expõe, mantenha a interface simples em movimento e use representação local ou licenciada do Peugeot 308 branco 2015 se disponível. Mantenha mapas e música com estados honestos de disponibilidade.
- Em `AUDIO_SYSTEM.md`, cruze as referências a tef6851, si4754, tda7703 e pt2313, sem assumir componentes instalados. Documente capacidade por fonte: EQ, presets, graves/agudos, loudness, balance/fader, ganho, filtros e proteção contra clipping. Implemente apenas o que a camada e os testes sustentarem: presets, indicação de capacidade, áudio de sessão controlada pelo app quando disponível e simulação identificada. O EQ associado a um ID de sessão atua no caminho correspondente; anexar efeitos à sessão global 0 é depreciado. Não exponha controles de FM, Spotify, projeção ou DSP externo como funcionais sem evidência. Registre o conjunto TS400, Audiophonic KN650 e JBL Club 522F como contexto de integração.
- Rode testes JVM, lint e build do `eval` pelos alvos existentes. Confirme pelo manifesto mesclado que o flavor não se registra como HOME. No emulador isolado, valide as telas a 1024×600 e capture galeria real, com caminho, SHA-256 do APK, configuração do AVD e resultado da navegação. Cubra projeção simulada, mídia ausente, perda de telemetria e dia/noite. Use o baseline de 53 MB PSS e 13,7 MB de heap como referência comparativa se a configuração for equivalente. Se faltar AVD/API 25, registre exatamente qual ambiente foi usado e o que faltou.

### E7 · ROM Builder e recuperação de laboratório

- Reaproveite Firmware Explorer, ROM Builder e Recovery Manager. Faça ciclo inventariar → extrair → modificar → reconstruir → comparar com arquivos artificiais pequenos, nos formatos suportados. Diferencie boot/recovery, sparse, ext4 e contêiner IMAGEWTY. Priorize inspeção e comparação quando ferramentas de edição faltarem. Para formatos que o builder reconstrói, teste manifesto, permissões, UID/GID, symlinks, xattrs e contextos SELinux quando o ambiente suportar. Registre assinaturas e checksums existentes sem substituir chaves nem alegar boot validado.
- Modele overlays para launcher, bootanimation, assets e apps próprios, preservando a lista de componentes originais obrigatórios. Em `ROM_BUILD_PLAN.md` e `RECOVERY_PLAN.md`, documente FEL como recurso da família de SoCs Allwinner dependente de acesso a USB OTG e da placa. O laboratório entrega fixtures e resultados reproduzíveis. Imagens reais, validação de boot e flash ficam fora desta execução.

## 2. Fechamento e retomada

- Rode os testes existentes das áreas afetadas, a suíte da guarda nas duas linguagens, build/lint Android e `git diff --check`. Revise que binários proprietários, dumps e identificadores estejam fora dos commits. Compare resultados ao baseline medido.
- Atualize `STATUS.md`, `TASKS.md`, `SESSION_HANDOFF.md` e `NEXT_CONNECTION.md` conforme as entregas. Deixe a sequência futura: identificação e mapa → backup crítico → `system` → verificação → observação de eventos → avaliação de projeção e do APK em etapas com o escopo autorizado. Mantenha D1–D6 rastreáveis.
- No resumo final, entregue uma tabela com lote, resultado, evidência/teste, artefato e commit. Inclua APK e galeria se gerados, total de APKs analisados, bloqueios concretos e o primeiro passo de retomada. Encerre quando todos os lotes offline viáveis tiverem uma entrega validada e os demais tiverem motivo e dependência registrados.

## Referências públicas consultadas

- Requisitos oficiais de projeção por cabo e sem fio. [Google Android Auto](https://support.google.com/androidauto/answer/6348019?hl=pt-BR)
- Capacidades XR829 declaradas pelo fabricante. [Allwinner XR Series](https://www.allwinnertech.com/index.php?c=product&id=134)
- Variantes e requisitos cabeados por produto. [Carlinkit Mini Ultra1](https://www.carlinkit.com/ultra1) · [Mini Ultra 6](https://www.carlinkit.com/mini_ultra_6) · [CCPA e AutoKit](https://www.carlinkit.com/ccpa)
- Papéis e capacidades da interface USB, e seleção explícita de destino no ADB. [USB host/accessory](https://developer.android.com/develop/connectivity/usb) · [ADB](https://developer.android.com/tools/adb)
- Opções de receptor e referências para pesquisa. [Headunit Reloaded](https://play.google.com/store/apps/details?id=gb.xxy.hr) · [OpenAuto](https://github.com/f1xpl/openauto) · [AASDK](https://github.com/f1xpl/aasdk)
- Efeitos por sessão, formatos de laboratório e ferramentas Allwinner. [Android AudioEffect](https://developer.android.com/reference/android/media/audiofx/AudioEffect) · [AOSP libsparse](https://android.googlesource.com/platform/system/core/+/refs/heads/main/libsparse/) · [sunxi-tools](https://github.com/linux-sunxi/sunxi-tools)

**Inicie agora pela inspeção do repositório e pelo piloto de `nwd-re`, com a regressão de coleta em paralelo. Avance pelos lotes até fechar o que for executável offline.**
