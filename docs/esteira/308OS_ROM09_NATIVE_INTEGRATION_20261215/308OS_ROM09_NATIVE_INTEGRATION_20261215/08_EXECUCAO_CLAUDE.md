# Esteira Claude Code — Executor, nao arquiteto de produto

## Modo de operacao

Claude Opus = integrador/arquitetura de software e de risco; Sonnet executa codigo limitado; Haiku executa inventario/documentacao/testes simples. **Maximo dois agentes em paralelo.** Nao usar Codex sem pedido. Nao gastar tokens com reunioes de planejamento, surveys genericas, nem reimplementar o Cockpit V3. Aplicar skills/agentes disponiveis no ambiente com leitura de instrucoes locais. Trabalhar com branch, commits atomicos e checklists. Nao dizer que trabalha em background.

## Etapa 0 — Baseline

1. `git fetch`, inspecionar `main`, ler `STATUS.md`, `SESSION_HANDOFF.md` e auditoria desta pasta.
2. Criar branch `feat/rom09-native-integration-bt-audio` e congelar HEAD no registro.
3. Corrigir CI Python vermelho do HEAD sem mascarar testes, ajustar frozen-paths com justificativa de cada alteracao. Preservar Android e PowerShell verdes.
4. Gerar inventario offline de pacotes/daemons, hashes, caminhos e dependencias da base original. Sem escrita no carro.

## Etapa 1 — Contratos

- Opus define `ConnectionState`, `AudioCapability`, `AudioRouteState`, `NativeBackendStatus`, `SafeActionGate` com modelos puros e testes.
- UI de Conexoes usa o mesmo estado dos servicos; sem credenciais de root no app.
- Audio: uma unica politica por fonte e um unico coordenador de boot. `EqScreen` pode encapsular o motor existente, nao duplicar `NativeAudioBootCoordinator`.

## Etapa 2 — Engenharia reversa paralela

**Agente Sonnet BT:** `gocsdk_xr829` ARM32, `ATST19`, tabela de SPP e socket/fd, contrato de patch. Sem codigo que escreva na central. Entregar `BT_ROOT_CAUSE.md`, testes reproduziveis e mapa de binario original.

**Agente Sonnet Audio:** `com.nwd.audioset` e `com.nwd.setting.service` (manifest, receivers, services, activities), chip PT2313/Android DSP por fonte, perfil de usuario e componentes seguros de UI. Sem mudar audio do hardware sem gate.

Opus integra a conclusao antes de autorizar patch de firmware. Haiku so entra apos uma vaga livre.

## Etapa 3 — Interfaces 308OS

1. Implementar `ConnectionDashboardPresenter`, remodelar `BluetoothScreen.java`; manter pareamento nativo como fallback com rotulo honesto.
2. Transformar `EqScreen.java` em 308 Audio: hardware nativo, loudness, BassBoost digital e perfil, status da fonte e retorno. Manter NWD app oculto no fluxo normal, instalado no sistema.
3. Testes de Android API25, AVD grafico clicavel com fixtures claramente SIMULADAS; sem corrida de redesenho.
4. Compatibilidade com radio, AA e transporte OBD, tratamento de chamadas/re.

## Etapa 4 — Firmware laboratorio

- Adicionar `rom/make_recipe_09.py`, `rom/build_09.sh`, `rom/negative_control_09.sh`, `rom/ota/stage_09.py`, testando originais.
- Se o patch BT for possivel, criar operacao allowlisted com hash de entrada/saida exatos e prova de nao alterar outras dependencias; caso contrario nao modificar `gocsdk_xr829`.
- Integrar APK com versionCode >= vc50 e assinatura compativel; nao usar APK de emulador nem modificar chave sem estrategia de migracao.
- Gerar `compat` e, condicionalmente, `native` com manifests SHA; diff check e e2fsck.

## Etapa 5 — Campo e liberacao

- Preparar testes/carros na garagem sem flash automatico; usuario autoriza os gates fisicos separadamente.
- Quando todos os gates e retorno forem comprovados, montar candidata de ROM 0.9 e solicitar aprovacao de instalacao. **Nunca executar flash automaticamente.**

## Estrutura de commits sugerida

- `test(rom09): baseline green and frozen-paths audit`
- `feat(bt): typed connection states and diagnostic events`
- `feat(audio): 308 Audio frontend with capability-gated controls`
- `test(bt): reproduce spp1->spp0 stale socket`
- `feat(rom09): guarded system binary replacement plan` (somente depois de RE)
- `test(rom09): adversarial image/check/recovery gates`
- `docs(rom09): field plan, evidence, release candidate status`

## Entrega de cada agente

Diff limitado a paths designados, testes verde, evidencias `CONFIRMADO`/`PROVAVEL`/`SIMULADO`, risco, proximo gate e commit SHA. Se falhar um gate, interromper a promocao, nao editar requisitos para chamar de sucesso.
