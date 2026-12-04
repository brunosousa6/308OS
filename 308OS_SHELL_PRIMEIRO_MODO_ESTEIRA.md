# 308 OS — Shell primeiro, otimização do Android depois

> **Histórico (2026-12-04):** substituído por `docs/DIRETRIZES_ESTEIRA.md`; estado em `docs/STATE_MATRIX.md`.

**Instruções executáveis para Claude Code · Modo esteira**  
**Base:** STATUS(6).md, de 27/11/2026, e decisões mais recentes do usuário.  
**Raiz:** `C:\308OS`  
**Prioridade:** finalizar o Shell no PC; somente após aprovação, preparar e otimizar o Android original; depois instalar e validar o launcher.

## 1. Missão e mudança de estratégia

Você é o arquiteto responsável pelo 308 OS. Execute as tarefas locais de ponta a ponta: código, testes, build, revisão visual e documentação. Não entregue apenas propostas.

A direção escolhida pelo usuário é **Shell-first**: manter o Android original da K2001N NWD, usar o 308 OS Shell como launcher personalizado e evitar a complexidade de uma ROM própria nesta fase. A engenharia reversa, firmware e recuperação permanecem como frentes de suporte, não como objetivos que atrasem a entrega do Shell.

Sequência obrigatória:

1. **Agora:** finalizar e demonstrar o Shell offline, sem conexão física.
2. **Depois, com autorização:** conectar, inventariar e proteger a central; estabelecer baseline e backup.
3. **Depois, com plano aprovado:** limpar e otimizar o Android original de forma reversível e medir os resultados.
4. **Depois da otimização validada:** instalar o flavor `eval`, validar hardware e sinais, corrigir o Shell conforme necessário.
5. **Após aceite específico:** instalar o flavor `launcher` e selecionar como HOME padrão, preservando o launcher original e a reversão.
6. Evoluir dados reais, áudio e projeção em ciclos posteriores; custom ROM é backlog, não compromisso desta entrega.

Este documento não autoriza conexão, escrita, limpeza, instalação ou alteração de HOME na central agora. A conexão permanece pausada. Não confunda autonomia no repositório com autorização para modificar o veículo ou o Android. Se concluir todas as tarefas offline, pare no gate G7 e entregue o handoff; não tente avançar sozinho para hardware.

## 2. Reconciliação do status e baseline (P0)

Leia `CLAUDE.md`, `STATUS.md`, `TASKS.md`, `SESSION_HANDOFF.md`, `NEXT_CONNECTION.md`, ROADMAP, ADR-001 a 005 e documentação técnica pertinente. O estado atual do Git e os artefatos locais são a fonte operacional de verdade; o snapshot é referência, não garantia de estado atual.

| Área | Evidência do STATUS(6) | Decisão |
|---|---|---|
| Hardware | T3 sun8iw11p1, ARMv7, Android 7.1.1/API 25, Mali-400/GLES 2.0, kernel 3.10.65 | Java, Views nativas, Canvas 2D, dependências mínimas (ADR-003) |
| Shell | 12 telas, progresso declarado 75%, flavors eval/launcher, tema dia/noite e `308os.theme/1` | Prioridade exclusiva de produto nesta etapa |
| Galeria | `diagnostics/gallery_20261127_v2/`, 27 imagens, AVD API 36 x86_64, 1024×600@160 dpi, PSS 53,7 MB e heap 11,1 MB | Baseline de laboratório, não benchmark físico |
| Testes | Diário mais recente: JVM 78/78, Python 180 OK; PowerShell 171/171 em entrada anterior | Executar e reconciliar com resumo desatualizado (31/31, 70/70, 111/111) |
| Vehicle API | Replay, OBD e Digital Twin Python/Java, qualidades de dados, NWD bloqueado | Reutilizar; simulação explícita até validação física |
| NWD | 28 APKs processados: 9 completos, 19 parciais; 3.178 quadros MCU estruturalmente validados, incluindo 34 injeções EMU | Não repetir lote inteiro. Extrair só evidência necessária ao Shell e plano de preservação de serviços |
| Projeção | HUR 8.2 (`gb.xxy.hr`) instalado; Carlinkit Mini Ultra já estava conectado segundo usuário | Integração por receptor existente, sem afirmar projeção confirmada |
| Áudio | EQ por sessão; sessão 0 experimental desativada; controles de chip indisponíveis | Preservar recursos e mostrar limitações honestamente |
| Backup | 16 partições, MapHash histórico `43360f21a22b85cf`, só SHA-1 na central, sem recuperação comprovada | Gate futuro antes de limpeza/instalação |

Inspecionar Git status/diff integral, preservar alterações não commitadas, verificar se redesign v2 já foi integrado. Não resetar trabalho do usuário/agentes. Mapear componentes com Graphify e busca local. Rodar baseline local: Python, PowerShell com fixtures/simulação, Gradle JVM, lint, build eval. Localizar wrapper e tarefas existentes (`testEvalDebugUnitTest`, `assembleEvalDebug`, `lintEvalDebug` são conhecidas no snapshot). Registrar contagem, skips, falhas, versão, commit e hashes. Atualizar STATUS/TASKS/HANDOFF com dados efetivamente comprovados; não duplicar tarefas já executadas.

**ADB nesta etapa:** somente emulador explicitamente selecionado, com alvo e identidade conferidos, por exemplo `adb -s emulator-5554` se este for o AVD correto. Não usar ADB genérico nem `adb connect`, sondar rede, ou modificar guarda. Não instalar dependências globais, alterar hooks ou publicar repositório sem autorização aplicável.

## 3. Produto e identidade visual

Interface premium, automotiva, legível em 1024×600 (alvo de laboratório, resolução física pendente), com grafite/azul escuro, realces azuis discretos, âmbar nos alertas, verde somente em estados comprovados e tema dia legível. Evitar excesso de neon, repetição de logos e fontes pequenas. Manter controles grandes, barra inferior de cinco abas existente e hierarquia consistente. Evitar que animações distraiam o condutor.

### 3.1. Home: carro realista somente decorativo (P0)

Os arquivos já foram salvos pelo usuário em:

```text
C:\308OS\assets_local\marca\carro_card.png
C:\308OS\assets_local\marca\carro_fechado.png
C:\308OS\assets_local\marca\logo.png
```

Inspecionar canal alpha, dimensões, contorno e qualidade; usuário informou imagens sem fundo, mas validar localmente. Não sobrescrever originais. Escolher melhor imagem para a Home, corrigir halo em derivados, manter proporção e sombra suave. Foto não recebe animação de portas, faróis, sensores ou callouts; somente estética. Alertas ficam em widgets separados e no popup. Logo local aplicado com moderação, incluindo pipeline de bootanimation apenas como arquivo gerado no PC (não instalar bootanimation).

Empacotar assets locais de modo reproduzível, offline, sem caminho Windows em runtime. Manter marca e fotos fora do Git conforme política existente, inclusive derivados; não distribuir publicamente APK com material de marca sem aprovação. Fallback neutro se assets faltarem. Preservar tema editável e funções Home: mídia, navegação, Android Auto, status e métricas. Nunca mostrar dados decorativos como se fossem reais.

### 3.2. Veículo vetorial interativo, sem 3D (P0)

Implementar/evoluir `VehicleInteractiveView` ou componente equivalente já existente, em Java com Canvas/Path/Paint/Matrix/gradientes compatíveis com API 25. Não usar Filament, Unity, Three.js, GLB ou WebView adicional nesta entrega. A vista superior deve ser reconhecível como Peugeot 308 Active 1.6 2015 brasileiro, T7 facelift, cinco portas, branco, aro 16. Usar fotos como referência, não como sprites funcionais.

- Desenhar carroceria, capô, para-choques, teto, vidros, retrovisores, quatro rodas, quatro portas, tampa traseira, faróis e lanternas em camadas. Gradientes suaves, contornos refinados, escala uniforme, frente para cima.
- Cada porta tem geometria e pivô independente na dobradiça. Transformação local com save/restore de Canvas, abertura indicativa de 45–55°, destaque âmbar. Permitir combinações simultâneas. Tampa e capô com animação 2D própria; não fingir ângulo físico medido ou 3D.
- Camadas de iluminação para estados comprovados/simulados. Sensores em arcos por setor; somente exibir distâncias métricas se houver fonte validada, caso contrário representar níveis conhecidos. Dados ausentes nunca significam ausência de obstáculo.
- Reutilizar o mesmo renderer em Carro, Diagnóstico, Estacionamento e popup; alterar escala e camadas, não duplicar regras. Foto realista apenas Home. Vista lateral/frontal/traseira ou isométrica 2D opcional após concluir vista superior.
- Cache de Paths/Paints, evitar alocações e trabalho permanente em `onDraw`, invalidar apenas quando necessário. Usar lifecycle e animações nativas; não criar uma thread por componente.

## 4. Popup de portas e alertas — prioridade máxima (P0)

Criar overlay dentro do root do Shell (por exemplo FrameLayout), reutilizando o carro vetorial. Card central sobe de baixo para o centro com fade/scale suave, fundo levemente escurecido sem blur pesado, título e identificação das aberturas, porta animada em âmbar. Proposta inicial: entrada 200–250 ms, porta 300–400 ms, saída 180–220 ms. Ajustar visualmente no emulador.

Exemplo: **Porta do motorista aberta**. Quando outra porta abrir, atualizar o mesmo popup e destacar ambas. Ao fechar parcialmente, manter indicação das restantes. Fechar automaticamente quando todas as aberturas que acionaram o aviso estiverem confirmadas fechadas e nenhuma nova abertura válida existir; se outros campos estiverem desconhecidos, não declarar que tudo está fechado. Se houver perda de comunicação, mostrar indisponibilidade em vez de falsa normalização. Permitir recolher manualmente para banner persistente.

| Contexto | Comportamento |
|---|---|
| Shell em primeiro plano, veículo parado confirmado, ré inativa confirmada | Popup central animado |
| Movimento ou velocidade desconhecida | Banner compacto não modal |
| Ré ativa, câmera de ré ativa ou estado de ré não confiável | Nunca encobrir câmera; postergar modal; banner apenas em área segura |
| Android Auto/HUR ou outro aplicativo em primeiro plano | Não sobrepor app externo, não abrir Activity à força; reavaliar ao voltar ao Shell |
| Perda de sinal/stale | Mostrar indisponibilidade, não manter alerta confirmado fictício |
| Background/suspensão | Cancelar animações/callbacks, reavaliar snapshot no retorno |

O popup é global **entre telas do Shell**. Não pedir SYSTEM_ALERT_WINDOW, AccessibilityService ou root para desenhar sobre apps externos. Não interferir na câmera original nem criar sons adicionais nesta versão.

Implementar controlador desacoplado do renderer (`VehicleAlertController` ou equivalente). Estados sugeridos: HIDDEN, EXPANDED, COMPACT, DEFERRED. Entrada: snapshot imutável, qualidade, timestamp e contexto da UI. Saída: estado visual e conjunto de itens abertos. Debounce inicial ~200 ms e confirmação de fechamento ~500 ms, testáveis com relógio controlado. Sem empilhar dialogs, repetir alerta por frame ou perder estado ao trocar de tela. Ao trocar provider, limpar estados anteriores; não transportar simulação para modo real. Na retomada, avaliar snapshot atual em vez de depender só de bordas de subida.

## 5. Telemetria, simulador e Digital Twin (P0)

Reutilizar `VehicleStateProvider`, `TwinReplayProvider` e schema `308os.twin-scenario/1` existentes; nomes são indicativos, evite duplicação. Campos com valor, origem, timestamp e qualidade `valid`, `stale`, `unavailable`, `no_data`. Zero é dado válido. Para portas, OPEN/CLOSED apenas com evidência válida; demais condições UNKNOWN. Sem fonte real validada, default indisponível, não simulado ocultamente.

Criar painel restrito a debug/eval que permita abrir/fechar portas individuais e todas, tampa/capô, faróis/setas, velocidade, RPM, ré, sensores, perda de comunicação, stale e reset. Alimentar a mesma API usada em produção; label SIMULADO persistente, inclusive no popup e nas capturas. Não acionar hardware. Painel desativado no launcher normal.

Estender cenários determinísticos e testes: `door_single`, `door_multiple`, `door_bounce`, `door_moving`, `door_reverse`, `door_stale`, `door_resume`, `projection_external`, `parking_partial`. Preservar cenários anteriores e paridade Python/Java. Testar troca de fonte, múltiplas aberturas, desconhecido parcial, retomada, modo compacto, eventos duplicados e nenhuma sobreposição externa.

Consumo sempre em **km/L**, conversão única se a origem for L/100 km positiva. Sem dado válido, mostrar `—`; parado/denominador inválido não vira infinito. Média acumulada por distância e combustível quando disponíveis. Não inventar PIDs, ações CAN/MCU ou sinais de sensores. NWD continua bloqueado até evidência e revisão ADR-004; nesta fase basta preparar interfaces puras e fixtures. OBD não é garantia de portas/TPMS.

## 6. Fechar todas as telas do Shell (P1)

| Tela | Critério de produto |
|---|---|
| Início | Hero PNG local, cards funcionais e popup separado |
| Carro/computador de bordo | Veículo 2D, abas veículo/viagem/alertas, métricas e qualidade |
| Navegação | Integração real quando disponível, sem rota fictícia |
| Música | MediaSession existente, controles, motivo de indisponibilidade |
| Equalizador | Presets, EQ por sessão; controle de chip indisponível até prova |
| Android Auto | Abrir receptor existente, estado honesto, sem conexão fictícia |
| Ajustes | Tema dia/noite, editor, importação/exportação/restaurar, fonte de dados |
| Diagnóstico | Sinais, qualidade, origem, alertas, sem “tudo OK” sem evidência |
| Tela dividida | Widgets compartilhados; não prometer embutir apps externos sem capacidade |
| Apps | Atalhos para apps disponíveis, falhas tratadas |
| Notificações | Histórico de alertas, origem/timestamp, sem duplicação |
| Configurações rápidas | Controles efetivamente suportados, restrições de rede preservadas |

Estacionamento é subfluxo reutilizável, não nova aba obrigatória. Preservar HUR/Carlinkit, áudio, navegação, Bluetooth e câmera original. Para Android Auto, reaproveitar `ProjectionBackend`, abertura de `gb.xxy.hr` via intenção existente. AOA/VehiConn é evidência provável, não confirmação do dongle ou da projeção; a causa registrada do encerramento do HUR é ProcessManager em varreduras de energia segundo revisão mais recente, não assumir troca de fonte. Preparar teste futuro cabo/dongle e retomada. Não mudar políticas NWD agora. Sem sessão de áudio válida, não fingir efeito de EQ. Manter sessão 0 experimental desabilitada.

Evoluir `308os.theme/1` com compatibilidade, testar tema inválido e fallback. Manter interface de veículo independente de eventual renderização 3D futura, mas não desenvolver 3D agora.

## 7. Compatibilidade, testes, galeria e pacote de entrega

Usar Java/Views/API 25 sem AndroidX obrigatório, respeitando ADR-003. Verificar chamadas de API com lint e guardas de versão. Se AVD API 25 local existir, testá-lo separadamente; se não, registrar limitação e propor instalação apenas se necessária/autorizada. API 36 x86_64 não valida ARMv7, GPU Mali-400, NWD nem desempenho térmico. Não instalar toolchain grande só para esta fase.

Metas propostas no emulador comparável: PSS até ~65 MB em estado estável (baseline 53,7 MB), heap Java até ~20 MB (baseline 11,1 MB), animações >=30 FPS quando medíveis, 60 FPS desejável no hardware se suportado. Não são limites já validados. Investigar regressões e justificar com números; priorizar fluidez, baixa alocação, startup rápido, sem polling desnecessário, sem renderização contínua quando ocioso. Registrar tamanho do APK com assets e sem assets. Não sacrificar qualidade ou mentir sobre métricas.

Executar baseline e suites após alterações: Python, PowerShell guard/redação/backup em simulação, JVM, lint e builds eval/launcher locais. Flavor eval sem categoria HOME, sem permissões novas não aprovadas; launcher com HOME somente onde esperado. Auditar ambos manifestos e dependências; não instalar em central física. Testar 100 ciclos de popup/aberturas e 10 ciclos suspensão/retomada quando ferramentas permitirem, documentar o que efetivamente executou. Verificar offline, assets ausentes, tema, troca de tela/provider, MediaSession ausente, receptor ausente, dados stale/unknown e retorno de atividade.

Gerar galeria v3 (ou próximo índice livre) com capturas reais das 12 telas, Home dia/noite, veículo fechado/portas independentes, múltiplas aberturas, popup em Home/Música/Tela dividida, compacto, estacionamento, indisponibilidade e painel SIMULADO. Capturar sequência/ vídeo do popup se ferramenta disponível. Guardar manifesto com ambiente, commit, APK hash e fonte de dados. Fazer revisão visual efetiva, corrigir cortes, halos, desalinhamento, contraste e legibilidade. Mockups de IA são referência, não prova de implementação.

| Gate local | Aceite |
|---|---|
| G0 | Baseline e repositório reconciliados |
| G1 | Home com assets locais e fallback, tema preservado |
| G2 | Veículo vetorial reutilizável e portas independentes |
| G3 | Popup animado seguro, contexto e lifecycle corretos |
| G4 | Simulador/Twin, qualidade de dados e paridade |
| G5 | 12 telas revisadas, funcionalidades preservadas |
| G6 | Testes, lint, builds eval/launcher e auditoria dos manifestos |
| G7 | Galeria, relatório, hashes, handoff e planos futuros prontos |

**Após G7, parar antes de tocar na central.** Entregar um APK eval e candidato launcher locais, mas não afirmar “pronto para uso no carro” sem testes físicos. Dados reais, HUR, câmera e comportamento HOME ainda precisam de aceite físico.

## 8. Preparar a futura conexão e limpeza (documentação somente agora)

Criar ou atualizar `docs/ANDROID_OPTIMIZATION_PLAN.md` e alinhar `NEXT_CONNECTION.md`, sem executar comandos na central. Separar as futuras autorizações: (H1) reconectar e ler; (H2) backup e política de verificação; (H3) aplicar plano de otimização revisado; (H4) instalar eval; (H5) instalar/selecionar launcher. Nenhum gate físico é aprovado apenas por existir neste documento.

### 8.1. Conexão, inventário e proteção — antes de qualquer alteração

Quando o usuário voltar a autorizar, confirmar alvo, versão, identidade, alimentação estável, acesso ADB e mapa de partições atual pela guarda existente. O IP 192.168.1.127 e MapHash `43360f21a22b85cf` são históricos, não credenciais fixas. Se divergir, parar e investigar. Não usar cabo A-A novamente sem confirmar porta OTG e ligação compatível. Evitar descarga da bateria e manter o veículo estacionado, em condições seguras; nunca manter motor ligado em local fechado.

Usar primeiro a coleta somente leitura e scripts existentes. Registrar inventário de pacotes com versão, caminho, UID, flags, enabled state por usuário, serviços/receivers, apps padrão, launcher, teclado, áudio, câmera, HUR, Bluetooth, Wi-Fi, NWD e dependências. Registrar espaço, RAM/PSS, processos, CPU, temperatura quando disponível, inicialização/retomada, uso em repouso e estabilidade. Redigir identificadores/dados pessoais e manter originais sensíveis localmente.

Resolver D1/D2 com o usuário antes da cópia: central só tem SHA-1; proposta é comparar SHA-1 da origem ao SHA-1 do arquivo recebido, registrar SHA-256 local e tamanho, e repetir leitura das regiões críticas estáveis quando viável. Usar opções existentes `-HashPolicy sha1-origin+sha256`, `-Batch small-critical|system`, `-DoubleRead` e `-AcceptHashPolicy` apenas conforme sintaxe e autorização verificadas. Não inventar comando ou flexibilizar guarda. Backup crítico (~280 MB) e system (~2 GB) são escopos distintos; avaliar lacunas `alog`, `mmcblk0boot0/1`, `mmcblk0p3`, partições mutáveis e dados pessoais excluídos. `carconfig` rw pode sofrer mutação; divergências não são sucesso. Política/escopo aceitos e verificação de bytes não equivalem a restauração comprovada. Não declarar recuperável sem teste/evidência de recuperação. Documentar cobertura, hash, resultado e lacunas; se faltar proteção suficiente para uma alteração proposta, não aplicá-la.

### 8.2. Plano de limpeza específico para a central

A meta é liberar recursos e reduzir processos realmente inúteis, não transformar o Android por remoção indiscriminada de pacotes. Usar inventário real, APKs coletados, documentação NWD e dependências observadas. Nesta etapa offline, produzir somente o modelo de inventário e checklist; a lista exata de candidatos depende da leitura atual.

Criar matriz por pacote/ajuste: nome exato, versão/caminho, função, origem da evidência, dependências, RAM/CPU/espaço mensurados, benefício esperado, risco, estado original, alteração proposta, procedimento de reversão, testes de validação e decisão APROVADO/RECUSADO/PENDENTE. Nome parecido ou app aparentemente inútil não é evidência suficiente.

Classificar:

| Grupo | Tratamento |
|---|---|
| Core Android, framework/SystemUI, launcher original, PackageInstaller, configurações, providers essenciais, teclado, armazenamento, rede e ADB | Preservar; não desativar nem remover |
| 28 APKs NWD e componentes associados, MCU/CAN, serviços de boot/energia, câmera de ré, comandos de volante, rádio e áudio | Preservar por padrão; dependências críticas, mesmo quando UI parece desnecessária |
| HUR, Carlinkit e componentes USB/projeção, navegação, mídia e Bluetooth | Preservar; validar antes/depois |
| Apps de terceiros comprovadamente dispensáveis | Candidatos a desativação reversível, individualmente e só após aprovação |
| Apps desconhecidos, duplicados ou serviços vendor | Investigar; não desativar sem evidência e aprovação específica |

Preferir desativação por usuário, **se suportada e reversível no Android 7.1 específico**, a desinstalação. Antes de propor ação, verificar comportamento do gerenciador de pacotes e registrar estado original e mecanismo exato para restaurá-lo. Desativar app não garante liberar espaço em disco; distinguir redução de processos/RAM de recuperação de armazenamento. Remoção de downloads temporários/cache somente com escopo explícito, comprovação de que são descartáveis e aprovação; nunca apagar dados de app, contas, mapas offline ou configurações por suposição. Não limpar dados do launcher original.

Não usar `pm uninstall --user`, exclusão de APKs, debloat em massa, remount de system, alteração de build.prop, governor, zRAM, LMK, SELinux, serviços/init, bootloader, MCU, firmware, partições, permissões amplas ou listas genéricas de otimização. Não desativar Wi-Fi/ADB durante sessão. Não contornar a guarda: se ação reversível exigir escrita ainda proibida, preparar mudança específica e auditada na política, sujeita a autorização explícita; manter deny-by-default e testes negativos. A autorização de leitura/backup não autoriza escrita.

### 8.3. Execução futura por lotes pequenos

Após backup/escopo aceitos e aprovação da matriz: criar snapshot de configurações/estados necessários, aplicar um item ou pequeno lote homogêneo, reavaliar processos e espaço, testar funcionalidades essenciais e registrar diff. Se falhar, reverter o lote imediatamente pelo procedimento previamente aprovado; não avançar até estabilidade. Reboot somente se necessário, seguro e autorizado, com plano de reconexão. Medir baseline e pós-otimização nas mesmas condições (tela, conectividade, tempo desde boot, mídia, carga), com várias amostras. Sem ganhos mensuráveis, não manter ajuste arriscado. Não prometer aumento percentual de desempenho sem medir.

Checklist antes/depois: boot/retomada de ACC, ADB/rede, HOME original, rádio/áudio/volume/mudo, volante, ré/câmera original e saída da ré, Bluetooth, USB, HUR/Carlinkit, navegação, mídia, portas e sensores disponíveis, desligamento e ausência de crashes. Fazer testes físicos estacionado, com assistência quando necessário, sem operar menus ao dirigir. Se qualquer função crítica regredir, rollback, registrar e parar. Entregar relatório com cada alteração, ganho real, reversão e pendências antes de instalar o Shell.

## 9. Instalação futura e ativação do launcher (somente após otimização)

1. Confirmar aceite do plano de otimização e da estabilidade do Android original. Revalidar backup/estado do alvo e hashes dos APKs locais, compatibilidade API 25/ARMv7, assinatura, permissões e espaço.
2. Solicitar aprovação específica do flavor `eval` (sem HOME). Instalar como app comum, preservando launcher original e acesso às configurações. A instalação é escrita, ainda que reversível. Preparar desinstalação exclusiva do app próprio e retorno antes de executar. Nunca conceder permissões indiscriminadamente.
3. Validar visual, toque, legibilidade dia/noite, PSS/heap, FPS, startup, funcionamento offline, retorno de câmera, projeção HUR/Carlinkit, mídia e EQ; comparar com emulador e corrigir regressões localmente. Não declarar Android Auto sem fio confirmado até teste real. Verificar boot/ACC e comportamento após suspensão.
4. Usar script 10 `-Snapshot` e procedimentos passivos existentes para observar portas, ré, volante, volume e iluminação, individualmente, com evidência temporal. `ttyS3`/`ttyS4`, broadcasts e CarInfo/Binder são candidatos; sem escrever UART/CAN, injetar EMU, usar `request(byte[])`, `sendCanData`, `ACTION_INJECT_KEY` ou `EMU_SEND_DATA_TO_MCU`. Manter ADR-004; qualquer acesso a Binder/exported service exige revisão específica. Não confiar em broadcast sem validação de origem. Diferenciar evidência estática, observada e validada fisicamente. Não usar 34 quadros EMU injetados como evidência de telemetria real. Só habilitar fonte passiva após validação e revisão autorizada. Sem dados reais, UI indisponível, sem falhas ou alertas falsos.
5. Solicitar aceite separado para instalar flavor `launcher` e selecionar como HOME pela via suportada do Android. Confirmar relação entre application IDs/assinaturas dos flavors para não sobrescrever app indevidamente. Manter original instalado e caminho documentado para voltar ao HOME antigo; não desabilitar original. Verificar escolha de HOME, acesso a Ajustes, botão Home/Back, retorno da câmera e HUR, reinício e retomada. Se não houver retorno seguro, adiar seleção como padrão. Se algo falhar, restaurar launcher original pela via previamente validada e remover apenas o app próprio se autorizado.
6. Registrar aceite físico e checklist final. Não fazer instalação silenciosa, alteração de bootanimation, ROM ou outras modificações nesta sequência. Custom ROM só em iniciativa futura com justificativa técnica e recuperação comprovada.

## 10. Esteira multiagente, escopo e entregáveis

Usar agentes existentes e confirmar disponibilidade real: Opus arquiteto/revisor, Sonnet implementação Android e revisão, Haiku inventário/test-runner/documentação mecânica. Delegar por arquivos/componentes sem concorrência no mesmo código. Usar Graphify e busca direcionada; RTK/Context Mode com filtros sem perda, revisar diff e falhas Gradle completos. Não instalar skills globais nem alterar hooks; reconciliar ADR-005 com autorização histórica. Checkpoints pequenos, sem push remoto não autorizado.

Onda A: baseline e contratos de estado. Onda B: Home/assets e renderer 2D em paralelo. Onda C: popup/controlador/Twin. Onda D: integração das 12 telas, testes, galeria e performance. Onda E: revisão independente, correções, builds e handoff. Em paralelo, só preparação documental da otimização e revisão NWD útil aos sinais/preservação de serviços, sem repetir engenharia reversa inteira. Suspender ROM Builder, AOSP, downloads pesados e pesquisa que não desbloqueie o Shell. Não alterar ADR-001/004 para relaxar gates; registrar a nova prioridade no roadmap, sem declarar aprovação de ROM ou escrita.

Entregar ao usuário:

- Resultado dos gates G0–G7 com PASS/FAIL/BLOCKED/NOT RUN e evidência; lista de commits/arquivos modificados.
- APKs eval e launcher candidatos, SHA-256, tamanho, minSdk, IDs, manifesto/permissões e instruções de laboratório.
- Galeria de telas reais e sequência do popup; métricas antes/depois e ambiente de teste; limitações de API/ARM/GPU.
- Resultado das suítes e regressões; `STATUS.md`, `TASKS.md`, `SESSION_HANDOFF.md`, `NEXT_CONNECTION.md`, roadmap e documentação atualizados.
- `ANDROID_OPTIMIZATION_PLAN.md` com modelo de matriz, proteção, teste, rollback e gates de autorização; lista de sinais pendentes e D1–D6, sem afirmar que inventário/limpeza/backup novos foram executados.
- Decisões autônomas, diferenças dos mockups, bloqueios e próximos passos físicos. Se limite de uso/tokens interromper a execução, salvar handoff seguro e continuar a partir do último gate posteriormente; não mascarar pendências.

**Definição de pronto local:** Shell premium demonstrável, Home realista decorativa, veículo 2D funcional, popup animado, simulador, 12 telas revisadas, builds e testes reproduzíveis, plano de preparação do Android documentado. Conexão, otimização, instalação e launcher padrão ficam para solicitação posterior do usuário. Não tocar na central agora.
