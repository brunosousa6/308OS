# 09 — Waze minimizado: que parte é executável e o que NÃO tem API confirmada

## Objetivo de produto

O motorista quer: usar o Cockpit V3 como Home, manter os **alertas de voz do Waze**, ver uma **seta de próxima manobra acima do carro** e receber aviso de radar quando a origem realmente o informar.

**Dividir o problema em 3 capacidades independentes:**

A. Áudio de alertas do Waze em background no telefone pelo motor AA — verificar na central.
B. Próxima manobra/rota via fluxo de cluster NAV do Android Auto — já existe protocolo no projeto; implementar a seta.
C. Câmera/radar específico como evento estruturado — **não comprovado na API/protocolo disponível**; investigar sem inventar.

## P1 — Waze no Android Auto do telefone

`Prefs.aaMode()` já é `MINIMIZED` por padrão. A sessão `:aa` mantém mídia/nav vivos em estratégia surfaceless, dependendo do modo e do backend. Não é a mesma coisa que abrir automaticamente o app Waze no telefone.

**Fluxo funcional recomendado:**
1. Usuário conecta AA.
2. Toca Navegação no dock (a vc45+ já abre AA dividido quando há sessão ativa).
3. Seleciona Waze na tela de projeção do telefone e inicia navegação quando desejar.
4. Toca Minimizar / Início no 308OS. AA continua conectado; a Home mostra o novo indicador de manobra e o player.
5. Confirmar em campo se o aviso de radar/velocidade que o Waze gera **soa de fato** com a projeção minimizada. Se não, diagnosticar a rota/foco do áudio do AA (não inventar um som próprio no 308OS).

Testes de áudio obrigatórios: mensagem de rota, aviso próprio do Waze, faixa de música simultânea, chamada entrante, ré, mudança AA minimizado/dividido/cheio, desbloqueio do telefone, reconnect e mudança de fonte NWD.

## P2 — Waze instalado nativamente na central

`Apps.WAZE = "com.waze"`; `NavScreen.java` já tem botão Waze. Se instalado no Android da central:

- permitir abrir Waze por ação explícita do motorista (`Apps.launch`) e retornar ao Home manualmente;
- Waze local pode ter regras diferentes de manter GPS/voz em segundo plano; teste verdadeiro, não prometer sem evidência;
- se o app postar notificações de navegação **neste mesmo Android**, `NotificationService` existente pode observar somente após permissão do usuário; é recurso exploratório opt-in e **não equivale** a acessar Waze no telefone por AA.
- não usar Accessibility scraping, interceptação de tráfego proprietário, banco privado, patch do app do Waze, root de telefone ou chave de API inventada.

## P3 — Radar: contrato estrito de proveniência

Não há no `IAaEngineCallback.onNavigation(action, meters, road)` parâmetro de radar. O protobuf `NavigationStatus.java` consultado contém manobras e status; não há contrato identificado nesta auditoria para eventos individuais de câmeras.

A API oficial Waze Deep Links abre cliente/rota; **não fornece feed de radares** (ver `https://developers.google.com/waze/deeplinks`). Feeds públicos de parceiros do Waze são voltados a envio de incidentes/obras à plataforma, não à leitura de alertas pessoais do app.

Somente exibir badge `Radar a X m` se TODO contrato abaixo existir:

1. **evento explícito** de radar de fonte concreta e autorizada;
2. tipo, coordenada/posição ou distância, timestamp e identificador de evento verificáveis;
3. validade temporal e geográfica, sem extrapolação cega;
4. teste com evento REAL (não apenas fixture); privacidade e falhas tratados;
5. não substituir o aviso sonoro original, não prejudicar direção.

Se não for possível obter evento, a UI mostra **somente orientação de rota** e informação neutra `Avisos do Waze pelo áudio do Android Auto`. Jamais gerar badges de câmera por proximidade de uma seta, velocidade do carro ou texto genérico da notificação.

## P4 — experimentos permitidos (sem violar APIs)

- Registrar logs do motor AA dos tipos de mensagens NAV recebidos, com dados pessoais redigidos.
- Se aparecer campo desconhecido, analisar somente esquema protobuf/documentação, em ambiente offline, e classificar como candidato.
- Observar notificações da **central** de `com.waze` (apenas se estiver instalado localmente, listener ativo e usuário autorizou). Salvar metadados sintéticos/anonimizados; não capturar destinos reais por padrão.
- Experimentar Waze ativo no AA e minimizado, sem usar API nova, anotando se a voz continua. Esta é a comprovação mais importante para o usuário.

## P5 — UX do card no Cockpit

Com navegação ativa e Waze emitindo eventos de manobra:

- seta/rua/distância acima do carro;
- card AA da direita mantém capa/player;
- pequeno ícone de navegação em execução pode indicar `AA · navegação` (não rotular como Waze se a origem não informa nome da app);
- se alerta individual não é acessível, não criar contagem/câmera decorativa;
- ao tocar seta, `host.setAaMode(AaMode.SPLIT)` (respeitar ré/chamada/estado), mesma sessão.

## P6 — matriz de teste

| Cenário | Esperado |
|---|---|
| AA ligado, sem Waze/sem rota | Home normal, sem seta |
| Waze com rota, AA minimizado | seta se AA enviar manobra; aviso de voz testado no carro |
| Waze com mapa sem rota | não supor próxima manobra; áudio pode ou não ocorrer |
| Google Maps com rota, AA minimizado | seta também funciona, fonte genérica AA |
| Waze no telefone, `NotificationService` da central ligado | NÃO afirmar que notificações do telefone estão disponíveis |
| Waze local instalado, permissão notif ausente | não tentar ler notificações |
| Waze local instalado, notif permitida e real | observar apenas o conteúdo efetivamente emitido no Android local |
| Chamada ou ré | navegação e mídia seguem política NWD/AA de suspensão; overlay some se houver bloqueio |
| Evento radar ausente | nunca desenhar `Radar` |
| Evento câmera de fixture SIMULADA | pode desenhar `SIMULADO` somente em eval, nunca produção |

## P7 — fontes públicas que orientam a implementação

- Waze: `https://developers.google.com/waze/deeplinks` — links, não alertas.
- Car navigation: `https://developer.android.com/training/cars/apps/navigation` — publicação de TBT, status de navegação, integração cluster.
- NotificationListenerService: `https://developer.android.com/reference/android/service/notification/NotificationListenerService` — eventos do **dispositivo que executa o listener**.

**Conclusão operacional:** entregar a seta + som do Waze minimizado quando suportado pelo AA; o ícone de radar é um candidato de pesquisa, sem prometer funcionalidade inexistente.
