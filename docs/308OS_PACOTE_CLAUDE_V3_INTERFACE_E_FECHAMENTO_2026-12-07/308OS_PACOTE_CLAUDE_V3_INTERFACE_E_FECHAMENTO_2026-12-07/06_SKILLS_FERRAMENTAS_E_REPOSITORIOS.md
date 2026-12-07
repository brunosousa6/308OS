# Skills, ferramentas e repositórios — rodada V3

**Pesquisa:** 07/12/2026. **Projeto:** `brunosousa6/308OS`. **Base examinada:** `c3c0155ec207bb8475184ba84f7733df869a63a0`.

Este arquivo define quais recursos usar para implementar e verificar a interface no ambiente existente: Windows no desenvolvimento, Java/Views no aplicativo e Android 7.1/API25, 1024×600/160dpi, na central Allwinner T3. A distribuição de modelos, esforço e permissões está em [02_AGENTES_E_ESFORCO.md](02_AGENTES_E_ESFORCO.md); este documento não a substitui.

**Nenhuma ferramenta foi instalada ou executada e nenhum dispositivo foi acessado durante esta pesquisa.** As compatibilidades abaixo são declaradas pela documentação ou confirmadas por leitura de código. Um piloto executado pelo Claude será uma evidência nova, que deverá ser registrada como tal.

## 1. Decisão de adoção

O caminho obrigatório é **emulador API25 + APK real + capturas PNG + revisão visual**, pela rota de laboratório examinada na seção 4. Há duas novidades opcionais, ambas limitadas ao desenvolvimento: OpenATX uiautomator2 para navegação e inspeção, e Pixelmatch para comparação de imagens. A indisponibilidade delas não dispensa as capturas obrigatórias nem autoriza outro canal de ADB.

| Recurso | Decisão | Aplicação concreta |
|---|---|---|
| ADB e Android Emulator existentes | **Adotar** | Executar o aplicativo Java real em API25 e obter capturas pela rota de laboratório revisada; hierarquia quando houver mecanismo permitido. |
| Skills locais `308os-*`, RTK, Graphify, Caveman e Superpowers | **Adotar conforme tarefa** | Retomada, execução econômica, análise de impacto, correção e verificação; usos definidos na seção 2. |
| OpenATX `uiautomator2` 3.10.0 e sua skill | **Piloto opcional, condicionado ao transporte** | Navegação por seletores somente se existir canal de laboratório permitido e revisado. Sem isso, registrar **piloto não adotado**. |
| Pixelmatch 8.0.0 | **Opcional** | Comparar PNGs no PC, com Node compatível já disponível e teste inicial no Windows. |
| Anthropic `frontend-design` | **Referência seletiva** | Revisar hierarquia, nomes e redação; não exige instalação nem mudança de tecnologia. |
| Maestro atual | **Fora desta rodada** | A documentação consultada lista suporte a APIs a partir de 29, sem comprovação para API25. |
| Appium UiAutomator2 atual | **Fora desta rodada** | Driver a partir de 6 exige API26. A cadeia legada adicionaria trabalho sem benefício suficiente nesta etapa. |
| Roborazzi | **Fora desta rodada** | Pode testar Views, mas a orientação de Native Graphics recomenda API28+; não substitui evidência no API25. |

Nenhum desses recursos deve acrescentar dependências ao APK do 308 OS. O auxiliar do OpenATX, se usado, fica exclusivamente no emulador de ensaio. Não atualizar globalmente Python, Node, JDK, Gradle, Claude Code, plugins ou configuração do computador para cumprir uma lista de ferramentas.

## 2. Skills e recursos que o projeto já utiliza

Ler a instrução da skill antes de aplicá-la. Registrar uso concreto no retorno da tarefa; disponibilidade não equivale a utilização. A ausência de uma integração deve produzir um substituto explícito, sem simular comandos ou inventar resultados.

| Skill ou recurso | Responsável e tarefa | Uso exato | Alternativa quando indisponível |
|---|---|---|---|
| `308os-session-recovery` | Principal, H0 e H1 | Recuperar o estado, comparar a base do pacote com o trabalho atual e deixar um handoff verificável. | Ler estado, histórico Git e documentos de entrega; declarar que o script não foi executado. |
| `308os-agent-orchestration` | Principal | Aplicar donos de arquivos, ondas, limite de agentes e contratos do documento 02. | Executar os mesmos contratos manualmente; não aumentar permissões dos tipos de agente. |
| `308os-token-efficiency` | Todos | Buscar com `rg`, ler trechos, usar diffs e devolver sínteses com caminhos para a evidência completa. | Mesma disciplina diretamente, sem alegar redução medida de tokens. |
| `308os-android-legacy` | Implementadores Android e Q2/V3-13 | Preservar API25, Java/Views, comportamento dos temas e limites do hardware; revisar APIs novas introduzidas. | Conferência manual dos mesmos requisitos e lint existente. |
| `308os-adb-diagnostics` | Q1/V3-12, Q2/V3-13 e H1 | Preservar o contrato dos wrappers e a restrição offline; a skill não concede um canal de captura nem uma exceção de emulador. | Usar apenas mecanismos permitidos; a rota de laboratório da seção 4 exige verificação própria pelo principal. |
| `308os-backup-validation` | Responsável pelo fechamento da atualização e H1 | Examinar consistência, identidade, integridade e ensaio de retorno dos backups. | Verificação documentada dos mesmos pontos; arquivo copiado não é backup aprovado por si só. |
| `308os-nwd-reverse-engineering` | Responsável pela evidência CAN, somente se necessário | Confirmar chamadas e estruturas já relevantes à correção. | Leitura dirigida das fontes existentes; não abrir nova frente de protocolo ou transmissão CAN. |
| RTK | Quem executa comandos | Resumir saídas rotineiras mantendo falhas e código de retorno; guardar logs integrais quando forem evidência. | Limitar saída na origem e salvar o log completo. Não transformar CSV, JSON, bytes ou logs usados para medição. |
| Graphify | Principal e implementadores em arquivos compartilhados | Consultar consumidores e impacto antes de alterar navegação, apresentação e contratos. | `rg`, referências e leitura do código. Não executar `graphify label` nesta rodada. |
| Caveman | Todos, se exposto | Retornos curtos, com feito, teste, limitação e próximo passo. | Escrever concisamente. Não remover ressalvas de qualidade dos dados ou substituir evidência por um “OK”. |
| Superpowers | Implementadores e revisor | Aplicar as skills expostas de depuração sistemática, execução, regressão e verificação antes de concluir. | Seguir o fluxo de hipótese, reprodução, reparo mínimo e verificação; não inventar nomes de skills instaladas. |
| Context Mode | Apenas onde já estiver ativo | Usar o mecanismo de leitura e pesquisa previsto pelos hooks existentes. | Mecanismo permitido pelo ambiente; não desativar hooks para obter outra ferramenta. |

Repositórios de referência já combinados: [RTK](https://github.com/rtk-ai/rtk), [Graphify](https://github.com/Graphify-Labs/graphify), [Caveman](https://github.com/JuliusBrussee/caveman) e [Superpowers](https://github.com/obra/superpowers). Nesta rodada, reutilizar as instalações existentes; não fazer atualização em massa nem introduzir requisitos novos dessas ferramentas na central.

## 3. Q1/V3-12: automação visual e piloto OpenATX

**Dono:** Q1, tipo toolkit, Sonnet/low. **Q2**, Android/medium, cuida exclusivamente das fixtures e da integração de ensaio API25 em V3-13. **H1**, tipo `test-runner`, Haiku/low quando suportado, executa somente os roteiros permitidos e relata resultados; `log-analyzer` apenas lê resultados. Q1 não recebe uma exceção implícita à definição do agente.

### Identidade e compatibilidade examinadas

O projeto [openatx/uiautomator2](https://github.com/openatx/uiautomator2) fornece biblioteca Python, CLI `u2cli` e uma skill em `skills/uiautomator2/SKILL.md`. A release selecionada é **3.10.0**; sua tag aponta para **`23714fcc4a26dec6005761709fd87b4d522b4e8c`**. A licença é **MIT**, confirmada no repositório.

O README declara Android 5.0+ e Python 3.8+. O servidor declara `minSdkVersion 21`, compatível nominalmente com API25. O workflow do projeto inclui Windows 2022/Python 3.11. Essa leitura sustenta um piloto, mas não comprova funcionamento na instalação do Bruno nem na central NWD.

**OpenATX uiautomator2 não é o Appium UiAutomator2 Driver.** São projetos e cadeias de instalação diferentes. Não substituir um pelo outro por semelhança de nome.

### Piloto delimitado

1. Verificar o transporte antes de instalar ou conectar: **OpenATX usa ADB internamente e não passa automaticamente por `Adb308.psm1` ou `toolkit/device.py`**. A rota existente de emulador não autoriza toda ferramenta externa. Q1 apresenta a análise; o principal confirma se há canal permitido e revisado para as operações efetivas do auxiliar. Não editar a definição do agente, desativar hooks ou afrouxar guardas para liberar uma operação negada. Se não couber no contrato, registrar **piloto não adotado** e continuar pela captura da seção 4.
2. Somente após essa verificação, identificar o emulador e confirmar serial, API25, resolução, densidade e pacote. Preparar ambiente Python isolado; fixar `uiautomator2==3.10.0` e registrar Python e dependências resolvidas.
3. Ler a skill no commit fixado. Se incorporá-la, copiar somente a pasta necessária, registrar origem e licença e versioná-la. Não usar `latest`.
4. Um executor com permissão para esse canal realiza Home → Minhas viagens → voltar, confirma estado por seletores e produz captura e árvore.
5. Se funcionar, aplicar aos cenários definidos. Falha de transporte, compatibilidade ou necessidade de mudanças globais encerra o piloto com motivo registrado. Não migrar o ambiente para encaixar a ferramenta.

**O serial deve ser obrigatório em toda chamada.** A skill genérica recomenda `-s` principalmente quando há vários dispositivos; a regra deste projeto é mais restrita porque a etapa é offline e pode haver outros aparelhos conectados. Não usar conexão implícita, serial vazio ou fallback para o primeiro dispositivo. Um alvo físico ou desconhecido deve interromper a operação específica.

Preferir `resource-id`, `contentDescription` e seletores estáveis. IDs e descrições necessários ao teste devem ser integrados pelo dono Android, com revisão, sem alterar valores ou fontes de dados. Coordenadas fixas só cabem quando não há alternativa semântica, com resolução registrada e validação posterior do resultado.

### Efeitos que o executor precisa conhecer

O OpenATX usa um auxiliar `u2.apk` enviado ao dispositivo e um serviço de automação. Algumas operações de entrada de texto podem instalar ou ativar o IME incluído. Isso **não é uma inspeção passiva**. Nesta rodada, limitar todo uso ao emulador de ensaio; manter o serviço local no endereço de loopback padrão.

Ler ou instalar a skill não autoriza `shell`, `app-stop`, `app-clear`, desinstalação, mudanças de teclado ou qualquer ação na central. As permissões e guardas do projeto continuam valendo. Eventual limpeza de uma fixture do emulador deve ser explícita e isolada do banco ou das preferências reais.

O dump comprimido do CLI serve para navegação econômica. Guardar a árvore completa quando a versão comprimida omitir informação necessária à evidência. Canvas e vídeo projetado podem não expor conteúdo semântico: árvore vazia ou incompleta não comprova ausência visual, e screenshot não comprova interação funcional do AA.

### Fontes fixadas

- [README e requisitos](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/README.md)
- [Skill uiautomator2](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/skills/uiautomator2/SKILL.md)
- [Servidor e minSDK](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/server/app/build.gradle)
- [Dependências e CLI](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/pyproject.toml)
- [Workflow Windows](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/.github/workflows/main.yml)
- [Licença MIT](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/LICENSE)

## 4. Captura canônica e identidade da evidência

Usar **PNG sem compressão com perda**. No OpenATX selecionado, `screenshot()` usa JPEG de qualidade 80 por padrão, mesmo quando a imagem depois recebe extensão `.png`. O código oferece `quality=None` para captura PNG sem essa passagem por JPEG. [Implementação examinada](https://github.com/openatx/uiautomator2/blob/23714fcc4a26dec6005761709fd87b4d522b4e8c/uiautomator2/__init__.py).

### Rota existente e parte ainda a implementar

No SHA examinado, [`scripts/avd_rom_sim.ps1`](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/scripts/avd_rom_sim.ps1) documenta um laboratório separado do guard da central: calcula `emulator-<porta>`, recusa identificadores `k2001`, `t3-` e `sun8i` e exige `ro.kernel.qemu=1`. [`docs/TEST_PLAN.md`](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/docs/TEST_PLAN.md), seção “Emulador (interface)”, já prevê captura por `adb exec-out screencap -p` nesse AVD. Isso é uma rota de laboratório documentada, **não uma autorização geral para Q1 chamar ADB diretamente**.

A captura binária ainda não está implementada nesse script: `Invoke-Emu` usa `Out-String`, adequado a texto e inadequado a PNG. Nos wrappers da central, `screencap` e `uiautomator` estão fora da allowlist. `Invoke-308StreamToFile` preserva bytes, mas também verifica essa lista; chamá-lo não torna esses comandos permitidos. Fontes: [`Adb308.psm1`](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/scripts/lib/Adb308.psm1) e [`toolkit/device.py`](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/toolkit/device.py).

**Rota proposta para a captura obrigatória:** Q1 prepara um patch mínimo de captura no laboratório existente. O principal verifica a exceção de laboratório documentada, revisa e integra o patch e executa ou cede a execução a quem já tiver permissão para esse canal. O patch deve:

- Exigir serial explícito `emulator-...`, conferir identidade de emulador e API25 antes de capturar e recusar serial vazio, físico, IP ou identidade inconclusiva. Sem seleção automática ou descoberta da central.
- Acrescentar uma operação exclusiva de captura com argumentos fixos de `exec-out screencap -p` e destino local validado. Ela não deve aceitar shell genérico nem executar `Create`, `Apply`, `root`, `remount`, reboot ou alterações de sistema.
- Copiar stdout binário diretamente para arquivo, separando stderr; não usar `Invoke-Emu`, `Out-String`, transformação textual ou redirecionamento `>` de PowerShell antigo para o PNG. Verificar término, assinatura PNG, dimensões e hash; imagem inválida é coleta falha.
- Preservar as definições de agentes e as guardas da central. Não exportar funções privadas do wrapper nem acessar seus métodos internos para executar comandos recusados. Verificar o patch com transporte falso e os casos de alvo recusado antes do uso permitido no AVD.

O nome da opção nova e o comando final só entram no roteiro executável depois da integração; **nenhuma opção de captura pronta é prometida aqui**. Caso o principal encontre impedimento de instrução ou permissão, concluir o patch revisável e registrar a captura como pendente, sem substituir evidência real por um resultado simulado. A documentação oficial do [ADB](https://developer.android.com/tools/adb#screencap) sustenta o formato de captura, não a permissão de execução do projeto.

Cada conjunto de capturas deve ter manifesto contendo: commit, versão/variante do APK, cenário, origem simulada dos dados, serial de ensaio, SDK, resolução, densidade, tema, escala de fonte, idioma, identidade dos assets e método de captura. Guardar imagem original, árvore quando disponível e resultado das verificações. Tratar ausência de imagem ou arquivo inválido como falha de coleta, nunca como tela aprovada.

O arquivo existente [`tools/ui_emulator/index.html`](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/tools/ui_emulator/index.html) é uma simulação HTML identificada como 0.6.0. Pode apoiar uma conversa de composição, mas não renderiza as Views Java atuais. Capturas dele não atendem ao aceite de API25, dos controles reais ou da geometria da projeção.

## 5. Pixelmatch: comparação opcional no PC

A versão selecionada de [mapbox/pixelmatch](https://github.com/mapbox/pixelmatch) é **8.0.0**, licença **ISC**. A tag anotada `v8.0.0` resolve para o commit **`bddb61314b2db3ad7e6f1ec57b38bf2dbae81184`**. O pacote fornece comparação de pixels e CLI para PNG; a distribuição NPM depende de `pngjs`. Não afirmar que a instalação inteira não possui dependências.

O CI dessa versão usa Node 20 em Ubuntu. Se houver Node compatível no PC, Q1 pode instalar o pacote em uma pasta local de ferramentas, com versão exata e lockfile, e executar um smoke no Windows. Não instalar no Android, não acrescentar ao Gradle e não atualizar o Node global só para esta etapa. Sem ambiente compatível, entregar revisão manual das capturas e registrar a ferramenta como não utilizada.

O smoke deve distinguir imagens iguais, imagens alteradas e dimensões incompatíveis. Não presumir que a execução sem erro de shell significa igualdade; conferir o contrato do CLI ou usar a API para produzir relatório explícito.

Para comparar o aplicativo:

1. Usar capturas do mesmo ambiente, cenário, fonte, resolução, tema e assets. Fixar dados e relógios pelos mecanismos de ensaio de Q2.
2. Gerar referência, imagem atual e diferença. Uma mudança de design produz diferenças intencionais; o revisor examina e aprova a nova referência.
3. Fixar a tolerância antes da comparação. `threshold` representa diferença de cor por pixel, não porcentagem da tela. Registrar dimensões e quantidade de pixels divergentes.
4. Mascarar apenas regiões inevitavelmente voláteis, com lista explícita. Nunca mascarar número, qualidade, aviso ou controle sob avaliação.
5. Não atualizar a referência automaticamente para passar. Não aumentar tolerância após uma falha sem diagnosticar a diferença.
6. Complementar a imagem com inspeção de textos, limites e alvos de toque. Duas capturas idênticas podem conter o mesmo erro; diferença visual também não prova falha funcional.

Fontes fixadas: [README](https://github.com/mapbox/pixelmatch/blob/bddb61314b2db3ad7e6f1ec57b38bf2dbae81184/README.md), [package.json](https://github.com/mapbox/pixelmatch/blob/bddb61314b2db3ad7e6f1ec57b38bf2dbae81184/package.json), [licença](https://github.com/mapbox/pixelmatch/blob/bddb61314b2db3ad7e6f1ec57b38bf2dbae81184/LICENSE) e [CI Node 20](https://github.com/mapbox/pixelmatch/blob/bddb61314b2db3ad7e6f1ec57b38bf2dbae81184/.github/workflows/node.yml).

## 6. Referências examinadas e recursos adiados

### Frontend Design da Anthropic

A [skill oficial](https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md) foi lida. Seus princípios de nomes coerentes, ações explícitas, hierarquia e autocrítica são úteis. Outras partes tratam de CSS, escolhas tipográficas e diferenciação estética de páginas web. Usá-la como referência limitada, sob a especificação do 308 OS, sem instalação obrigatória. Ela não justifica trocar a identidade aprovada, inventar conteúdo, criar outro hero, acrescentar animações ou migrar para React/WebView.

### Maestro

O [QuickStart oficial](https://docs.maestro.dev/get-started/quickstart) consultado lista APIs 29, 30, 31, 33 e 34, e recomenda uma imagem mais recente. Não há nessa documentação comprovação para API25. Por isso, não selecionar Maestro nesta rodada nem subir a API do teste para acomodá-lo. A decisão não afirma incompatibilidade de toda versão histórica possível.

### Appium UiAutomator2 Driver

A [matriz oficial](https://appium.github.io/appium-uiautomator2-driver/latest/getting-started/) informa API26 como mínimo a partir do driver 6.0.0. A faixa 2.0.0–5.0.7 admite API21+, mas tem relações específicas com versões do Appium. Investigar e fixar essa cadeia legada seria outra tarefa. Evitar instalar o driver atual sem pin e descobrir a incompatibilidade durante a validação do APK.

### Roborazzi

O [projeto](https://github.com/takahirom/roborazzi) é Apache-2.0 e suporta Android Views, além de outras integrações. Não o classificar como exclusivo de Compose. Sua FAQ de imagens incorretas recomenda API28+ para Native Graphics e alerta diferenças entre ambientes de renderização. Pode ser útil futuramente para componentes, mas não substitui a renderização real API25 nem comprova vídeo e toque do AA nesta rodada.

## 7. Modelo, esforço e comprovação de execução

Aplicar a distribuição definida no documento 02. A documentação atual do Claude Code aceita `model` e `effort` na definição do subagente; esforço por invocação de subagente não fork exige **v2.1.292 ou posterior**. O painel `/tasks` mostra modelo e esforço configurado em versões compatíveis, recurso documentado a partir da **v2.1.242**. [Fonte oficial](https://code.claude.com/docs/en/sub-agents#choose-an-effort-level).

A variável `CLAUDE_CODE_EFFORT_LEVEL`, quando definida, prevalece sobre configurações individuais. Registrar essa precedência se afetar a sessão; não declarar esforços diferentes por agente sem evidência. Aliases `haiku`, `sonnet` e `opus` podem resolver para versões diferentes conforme instalação e provedor. Guardar o modelo efetivo informado pelo runtime. [Configuração oficial](https://code.claude.com/docs/en/model-config).

`tools/agent_models.py` continua útil para conferir modelo, mas não comprova sozinho o esforço. Se o cliente ou modelo não suportar o nível solicitado, escrever **não suportado/padrão** e seguir com o modelo econômico apropriado. Não introduzir modelo experimental, modo especial, atualização global ou alteração de permissões para cumprir a tabela.

## 8. Entrega exigida de Q1 e execução de H1

Q1 deve entregar o patch/roteiro reutilizável de captura para revisão do principal, a verificação de alvo, a decisão documentada sobre o piloto OpenATX e, se adotado, o comparador Pixelmatch. Q2 entrega somente a preparação de cenários e fixtures do app no emulador em V3-13, respeitando seu contrato Android. H1 executa comandos definidos apenas quando seu contrato permitir o canal; nos demais casos, o principal executa e H1 analisa os resultados. Não modificar referências ou tolerâncias durante a coleta.

O fechamento registra, para cada recurso: **selecionado, instalado, executado, resultado, versão, alvo e limitação**. Também registra a alternativa usada quando uma ferramenta opcional não foi adotada. O objetivo é produzir evidência visual atual do aplicativo e reduzir trabalho repetitivo; a lista de ferramentas, por si só, não constitui avanço ou aceite.
