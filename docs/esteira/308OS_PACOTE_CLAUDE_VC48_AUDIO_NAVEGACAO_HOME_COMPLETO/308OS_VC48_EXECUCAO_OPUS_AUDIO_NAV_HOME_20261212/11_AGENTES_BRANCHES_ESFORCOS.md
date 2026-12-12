# 11 — Esteira de agentes, divisão e custos de raciocínio

## Arquiteto / integrador obrigatório

**Claude Code principal = Opus**. É responsável por revisar o repositório, fechar contratos entre agentes, decidir integração local, revisar branches, testes, commits e o pacote final. **Não usar Codex**, nem como agente default. Execução delegada **Sonnet/Haiku** conforme complexidade. Máximo de **2 agentes executores simultâneos**.

## Tarefas e ordem

| ID | Executor | Esforço | Arquivos sob posse (responsabilidade exclusiva durante execução) | Depende | Saída |
|---|---|---|---|---|---|
| T00 | Opus | médio | somente documentação de arquitetura/contratos | — | contratos, HEAD, risco e branch |
| T01 | Haiku | baixo | `docs/research/*`, `docs/field/*` novos | T00 | mapa de defaults NWD / fontes de nav |
| T02 | Sonnet | alto | `media/NativeAudioBootPolicy.java`, `media/NativeAudioBootPrefs.java`, `NativeAudioStateRepository.java`, testes audio | T00 | simulação de reboot + backup não sobrescrito |
| T03 | Sonnet | alto | `media/NativeAudioBootCoordinator.java`, `NwdMediaControl.java`, `MainActivity.java` (somente ponto A) | T02 | monitor seguro, sem writer duplicado |
| T04 | Sonnet | médio | `screens/EqScreen.java`, UI de som, teste UI som | T03 | confirmação de perfil nativo e toggle OFF |
| T05 | Sonnet | alto | `aaengine/AapNavigationHelper.kt`, `AaSessionListener.kt`, `AaEngineService.kt`, AIDL, `AndroidAaEngine.java`, `EmbeddedAaProjection.java` | T00 | eventos tipados NAV e regressão AA |
| T06 | Sonnet | médio | `navigation/*` novas classes e testes puros | T00 | política TTL, fonte e estados |
| T07 | Sonnet | médio-alto | `widget/CockpitVehicleStage.java`, `widget/NavigationArrowView.java`, `screens/CockpitV3Layout.java`, `screens/HomeScreen.java` | T05,T06 | seta funcional na Home |
| T08 | Sonnet | médio | `screens/NavScreen.java`, `core/Apps.java`, Waze docs/tests | T05 | abrir/retomar projeção sem prometer radar |
| T09 | Sonnet | médio | investigação NWD (somente docs), scripts read-only | T01 | causa física e necessidade ROM |
| T10 | Haiku | baixo | tests/fixtures próprios, relatórios, scripts de emulação | T04,T07,T08 | smoke+repro scripts |
| T11 | Opus | alto | merge/integrar TODOS após liberar posse; docs/release | T02..T10 | testes, APK candidato, matriz gates |

### Sequência real (evitar conflito)

1. **Opus T00**: verificar HEAD, congelar especificações, criar worktrees separadas, fazer snapshot de baseline e scripts. 
2. **T01 (Haiku) e T06 (Sonnet)** em paralelo: descobertas read-only/política NAV.
3. **T02 (Sonnet) e T05 (Sonnet)** em paralelo: áudio repo + AA pipeline, arquivos independentes.
4. **T03 (Sonnet) e T07 (Sonnet)** em paralelo **somente depois que AIDL + políticas estiverem integrados**. Conflito potencial em `MainActivity`/`HomeScreen` controlado por posse; T07 não edita MainActivity.
5. **T04 (Sonnet) e T08 (Sonnet)** paralelos, em arquivos distintos.
6. **T09 + T10** auditoria/QA e Opus T11 no final.

**Nota:** não iniciar um agente cujo contrato depende de código ainda não estabilizado. Em dependência incompatível, Opus integra primeiro, depois abre outro agente.

## Modelos de esforço

- **Haiku / baixo:** localizar referências, comparar documentação, extrair assinaturas, montar relatório e testes de sanidade simples. Sem alterar arquitetura ou lógica de segurança.
- **Sonnet / médio:** políticas puras, roteamento UI, modelos imutáveis, fixtures e testes.
- **Sonnet / alto:** persistência + boot + concorrência + AIDL + lifecycle Android, testes de falha.
- **Opus / alto apenas nas decisões difíceis:** integração final de audio native, critérios de boot seguro, AIDL, revisão de impacto, regressão e release.

Preferir diffs pequenos e commits por gate; não pedir agentes para reler todo o repositório. Escopo de cada agente deve ser limitado aos diretórios especificados. Claude decide se usa `rtk`/Caveman/Graphify/Superpowers instaladas, com demonstração de utilização no log só quando aplicável; não prometer instalação de ferramentas inexistentes.

## Contratos entre agentes (antes da escrita)

### Áudio
`NativeAudioBootPolicy.evaluate(Input) -> Decision` (imutável, sem Android); `NativeAudioBootPrefs` separado de `nwd_native_prev`; `NativeAudioBootCoordinator.startWhenLauncherReady()` com idempotência e registros, sem `new Thread()` por onCreate.

### Navegação
`NavigationSnapshot` imutável + enum de manobra estável; `NavigationUiPolicy.render(snapshot, nowElapsed)` puro; `EmbeddedAaProjection.navigationUi()`/`navigationSnapshot()`; atualização/limpeza de sessão. Agente T07 só consome contrato, não altera AIDL.

### UI
`CockpitV3Layout` mantém referências existentes; `CockpitVehicleStage.setNavigation(NavigationUiState)`; `NavigationArrowView` puro visual, sem fontes de dados internamente. Sem rear callback em instância estática.

### Release
`MODELOS/matriz_tarefas.json` define regras de dep/branch; cada agente escreve um `RELATORIOS/AGENTE_<ID>_RESULTADO.md` curto com commits, testes, riscos e fatos pendentes de campo.

## Revisão do Opus

- Checar **não duplicação de lógica**: um repositorio áudio e um modelo nav, sem refazer DSP ou Waze por scraping.
- Diferenças em `MainActivity`, `AndroidAaEngine`, `AaEngineService` exigem revisão Opus.
- Falha do build/CI bloqueia release; nunca silenciar lint com `@Suppress` genérico para passar.
- Se agente descobrir que o atual EQ hardware não pode ser restaurado por tx6, registrar limitação; não estender allowlist arbitrariamente sem provas.
- Se Waze não fornecer alerta de câmera, aceitar `não disponível` sem inventar feed.
