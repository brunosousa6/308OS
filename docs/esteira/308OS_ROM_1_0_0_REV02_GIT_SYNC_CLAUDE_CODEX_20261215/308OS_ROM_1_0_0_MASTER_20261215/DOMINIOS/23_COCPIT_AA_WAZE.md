> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Cockpit definitivo, Android Auto/Waze, seta, ECO e UI

### Nao refazer componentes existentes
`HomeScreen`, `CockpitV3Layout`, `CockpitVehicleStage`, `AaHomeCard`, `NavigationUiPolicy`, `AaEngineService`, `AapNavigation`, `AaTripColumn`, `AutoScreen` ja implementam o grosso. Versao 1.0 = polimento + confiabilidade.

### Contrato UX 1024x600
Esquerda: velocidade e ECO trafego (verde/amarelo/vermelho relativo ao historico) com texto explicando comparacao. Centro: Peugeot grande; seta de rota acima do carro, apenas com dados AA frescos; abertura/luz sem visual falso. Direita: card now-playing com album real e controles; card viagem com distancia/consumo/custo; tabs AA dividida e modo minimizado. Navegacao tem prioridade discreta sobre musica, sem tapar re.

### Sem dados falsos
AA fornece manobra/direcao/road/exit pela callback rica; Waze radar especifico NAO tem evento comprovado no protocolo. Preservar alerta sonoro e nao criar placa de radar inventada. Rota encerrou => seta some, TTL vencido => some; velocidade CAN/OBD vencida => `--`, nao manter numero como atual.

### Ajustes concretos
- Cortes de texto do card Aberturas/roda pe; AVD clicar real com font-scale 1.0 e 1.15; verificacao de botao >=48 dp; linha de viagem sem overflow.
- Reentrada na Home nao reinicia AAP a cada toque. Dock 'Navegacao' abre AA sem tomar USB do motor incorporado.
- Camera de re nunca espera layout/AA; prioridade absoluta; chamada HFP interrompe som de navegacao se SDK atual aplica.
- Escurecer UI/noite com base em eventos de iluminacao CONFIRMADOS (sem dependencias de sensores ausentes). Animacoes do ECO e seta leves, sem loop constante.

### Testes
Tela cheia, dividida e minimizada 30min, Waze rota real com varias manobras, chamada durante curva e re durante app AA, desconectar USB em fundo, player da capa mudar e AA sem capa, AVD 1024x600, screenshots validados por humano.
