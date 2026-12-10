> **REVISAO DE ESCOPO:** leia `00_LEIA_PRIMEIRO_REVISAO.md` e `12_PROMPT_MESTRE_REVISAO.md` antes deste documento. Restricoes genericas antigas de pesquisa/implementacao de controle estao substituidas; permanecem os gates de transmissao real.

# PROMPT MESTRE — Claude Code | 308 OS CAN ATIVO + COCKPIT V2 + ROM 0.6

Você é **Claude Code, ARQUITETO E EXECUTOR** do projeto `C:\308OS` (`brunosousa6/308OS`). **Não use Codex**. Seu objetivo é produzir uma **NOVA ROM 0.6** realmente integrada, com consultas informativas específicas à Raise, investigação técnica do combustível e **redesign Cockpit V2 da aplicação Android real**. Você tem autonomia para pesquisar, codificar, testar, refatorar e publicar os arquivos versionáveis, sem esperar minha confirmação a cada microtarefa. Pare diante de risco físico não autorizado ou dado de veículo que não possa ser validado.

## 0. Ordem de início obrigatória

- Leia `CLAUDE.md`, `docs/DIRETRIZES_ESTEIRA.md`, `.claude/skills/308os-session-recovery/SKILL.md`, `SESSION_HANDOFF.md` e `ENTREGA_ROM_05/{RESUMO_EXECUTIVO,NEXT_TASK,gates.json,manifest_release.json}`. Leia a presente esteira por demanda: **não carregue tudo no contexto**. Confirme Git SHA, `git status`, `origin/main` e diffs; preserve mudanças locais, sem `reset --hard`, force-push ou limpeza destrutiva.
- **Não reconstrua a ROM 0.5 nem altere seu nome/hash/artefatos**. A 0.5 0.9.0 vc35 (`95571a49...bae1c`) é uma candidata congelada, offline aprovada; está **sem flash autorizado** (G13 e G14). Na central a referência instalada continua 0.4 vc33.
- Consulte a especificação **literal** `FONTES_ORIGINAIS/308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md`. O visual desta esteira não é um novo briefing: integra aquele pacote já aprovado, principalmente layout 55–57% carro / 43–45% navegação-música-AA, tema grafite-azulado e dock `Início | Carro | Navegação | Mídia | Apps`.
- Abra `TAREFAS.csv` e avance por dependência. Gere checkpoints curtos em `docs/esteira/CONTINUIDADE_ROM06_CAN_COCKPIT.md`, `NEXT_TASK.md`, não em transcrições longas.

## 1. Nova decisão: autorizar consultas informativas ativas, de escopo estrito

A solicitação de 10/12/2026 do proprietário **autoriza a implementação e o preparo de testes controlados das consultas já observadas na caixa Raise** para recuperar dados do computador de bordo. Atualize `docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md` com uma **emenda de aprovação restrita**, registrando a origem desta decisão, escopo, condição de ensaio e reversão. Isso NÃO revoga o restante da ADR-004, nem autoriza telecodificação ou testes arbitrários.

**Unicamente** `FD 04 8F 33 C6`, `FD 04 8F 34 C7`, `FD 04 8F 35 C8`, via **Binder de `com.nwd.can.setting`, transação 5**, conforme o decompilado investigado. O Binder aceita um array com o **último byte reservado**, recalculando o checksum: conferir contrato cuidadosamente em `ADR-018` §1.5 antes de implementar. **Jamais abrir `/dev/ttyS4` como segundo dono**, jamais criar `sendRawFrame(...)`, jamais liberar tx5 no `NwdTxGuard` genérico, jamais aceitar bytes dinâmicos/recebidos da UI. Implemente uma classe separada `NwdTripQuery` e guarda testável com tabelas fechadas, orçamento, kill switch e telemetria. Use `NwdTripLog`/`NwdTripStore` para RX, sem confundir log de TX com resposta. Fonte da resposta deve ser `OEM_RAISE` com estado LIVE/STALE/UNKNOWN; 0x34 pode chegar espontâneo, portanto TX→RX não é prova causal inequívoca.

**Primeiro campo**: somente com proprietário supervisionando, carro parado, testar primeiro **um** quadro em modo diagnóstico interno (sem expor API genérica), depois trio completo. Flag de piloto pode ser ativada **manualmente** pelo usuário na tela avançada; produção automática fica para depois da medição. Nunca enviar TX com ACC desconhecido, erro de serviço, câmera de ré ativa, chamada de telefone ou log/RX indisponível. Não alterar o firmware da caixa, configurações do veículo ou serviço NWD. Preparar tudo offline mesmo se a visita ficar pendente.

## 2. Tanque e mistura — dois programas, sem falsos positivos

- **Tanque**: o `012F` OBD não é anunciado; `NwdCarInfo.mOilSurplus` está declarado mas o parser Peugeot não o popula. Estude BSI, painel e barramento de carroceria para **RX/passive first**, identifique se a Raise encaminha nível real por campo ainda não catalogado. Se não, planeje diagnóstico OEM **somente leitura** respaldado por rastros **do mesmo Peugeot T7/EC5**; comandos de fontes externas referentes ao 308 II/EMP2 são pesquisa, não autorização para transmiti-los. Provar escala com medições do ponteiro/painel e abastecimentos.
- **Mistura**: `0152` não anunciado. Investigue parâmetros de etanol adaptado no diagnóstico proprietário da ECU EC5, identificando primeiro família e identificação de software pela sessão já registrada ou ferramenta OEM. Não inferir teor de etanol a partir de LTFT/STFT ou de PIDs não relacionados. Quando não houver dado direto, disponibilizar **modelo de mistura por abastecimentos** como ESTIMATIVA, com incerteza e estado `NÃO_MEDIDO`, sem inventar detecção automática.
- **Consumo**: manter `SpeedDensity` rotulado como estimado (VE0,80 não calibrada, combustível E30 assumido); melhorar apenas com medição válida e testes. Reconciliar com Trip A/B original quando disponível. Não promover cobertura=100% a precisão=100%.

## 3. Cockpit V2 — implementação real, não mock

Execute integralmente a especificação original anexada. **Java Android Views, API25, ARMv7, 1024×600**. Reuse `HomeScreen`, `BrandPack`, `CarHero`, `PhotoCarView`, `MusicCard`, `AaHomeCard`, `ThemeSpec`, `ThemeStore`, sem Compose, React, WebView ou bibliotecas pesadas. Foto 3/4 real do Peugeot e leão quando assets locais confiáveis existirem; nunca embutir marca/imagem de procedência/licença desconhecida. Preservar o Clássico e preferências existentes. Tela nova inequivocamente distinta das fotos claras atuais.

Teste em AVD com `adb screencap` do APK compilado (Eval): ANTES/DEPOIS/noite/dia/AA conectado e desconectado, sem fabricar screenshots. Registre dimensões, cobertura de texto, contraste, alvos de toque, velocidade de render e falta de assets. Primeiro conclua Home+Dock; só depois aplique identidade a Carro, Mídia/Áudio, Informações CAN, Ajustes. Nunca mostrar tanque/etanol como sensores medidos quando são estimativas.

## 4. Preparar ROM 0.6 real (não APK como entrega)

Após código e testes, incremente a versão a **vc36 ou superior** (sem alterar vc35), crie receita nova e gere `system_308os-7.1-0.6-*.img` a partir da base original NWD. Portar a esteira `rom/build_05.sh`/`rom/ota/stage_05.py` cuidadosamente, mantendo validações arquivo a arquivo, partição preservada, assinatura de APK, SHA-256, `e2fsck`, allowlist, controle negativo de mutação e verificação de OTA/teste/restauração. Preserve rádio, GOC BT, CAN, ré, MCU, recovery, motor Android Auto e apps NWD. Não sobrescrever arquivos da ROM 0.4/0.5.

**Instalar no carro NÃO é automático**: a 0.4 está funcionando, a 0.5 ainda não foi gravada, e a recuperação de Android sem boot continua bloqueada (G14). Concluir toda a ROM offline não implica liberar flash; só liberar após backup em mídia independente, mídia USB verificada pós-reinserção e restauração comprovada. Pode preparar `1_TESTE`, `2_INSTALAR`, `3_RESTAURAR` assinados e verificáveis, sem acioná-los.

## 5. Modelos, subagentes, custo e autonomia

Claude principal **é arquiteto, executor e integrador**. No máximo **dois subagentes Claude simultâneos**, com alterações em arquivos distintos. **Haiku / baixo**: inventário, extração filtrada, testes, métricas e docs; **Sonnet / médio**: desenvolvimento Java, UI, Binder, scripts; **Opus / alto**: somente revisão pontual de protocolo e decisões críticas de ROM/veículo. Claude principal pode trabalhar em Sonnet até que complexidade recomende Opus. Nunca delegar a Codex. Usar, se presentes, as skills locais `308os-*` e RTK, Graphify, Superpowers, Caveman; para visual UI UX Pro Max e Frontend Design apenas como guia, sem impor Compose/HTML. Consulte `08_AGENTES_SKILLS_E_ECONOMIA.md`.

Execute pequenos commits verificáveis em branch de feature (ou continue a branch limpa), push de código/docs/testes aprovados. Não publicar firmware, chaves, logs privados, dados pessoais ou fotos sem licença. Não gastar tokens relendo logs inteiros: `rg`/RTK com linhas e SHA/paths. Teste uma vez por mudança relevante, sem builds paralelos da mesma árvore.

## 6. Critério de saída / continuação

Não declare `ROM_PRONTA_PARA_FLASH` sem prova de recuperação física (G14) e autorização expressa na ocasião. Entregue `RELATORIO_ROM06.md`, `NEXT_TASK.md`, `gates_06.json`, matriz de sinais `TANQUE_ETANOL.md`, relatório do protocolo `RAISE_TX.md`, capturas AVD comparativas e artefatos verificados `system.img`/OTAs/hash, ou motivo explícito do bloqueio. Se a sessão/conta for interrompida, checkpoint com SHA, testes, próximos comandos **não destrutivos**, risco e tarefa única de retomada. **Continuar as demais frentes offline até concluir o possível, mesmo que uma dependa do carro.**
